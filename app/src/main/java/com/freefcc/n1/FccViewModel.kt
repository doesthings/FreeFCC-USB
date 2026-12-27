package com.freefcc.n1

import android.app.Application
import android.content.Context
import android.os.Build
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.text.SimpleDateFormat
import java.util.ArrayDeque
import java.util.Date
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean

/** How confident we are that the last apply actually landed. */
enum class Verdict { NONE, OK, WARN, ERROR }

data class AppState(
    val status: String = "idle",
    val message: String = "",
    val transportName: String = "",
    val isConnected: Boolean = false,
    val lastApply: UsbMode? = null,
    val isBusy: Boolean = false,
    val busyProgress: Float = 0f,
    val transportKind: String = "",
    val autoFcc: Boolean = false,
    val verdict: Verdict = Verdict.NONE,
    val verdictText: String = "",
    val logMessages: List<String> = emptyList()
)

/**
 * Manages all app state and business logic.
 *
 * Connection flow on the RC's TOP port:
 * 1. Open the AOA accessory
 * 2. Start the TX / RX / keepalive threads (see [AccessoryTransport])
 * 3. Send the bootstrap handshake
 * 4. Send the FCC profile wrapped in RCLink envelopes, and count the replies
 */
class FccViewModel(private val app: Application) : AndroidViewModel(app) {

    private val _state = MutableStateFlow(AppState())
    val state: StateFlow<AppState> = _state.asStateFlow()

    @Volatile
    private var transport: DumplTransport? = null
    private val prefs = app.getSharedPreferences("freefcc_n1", Context.MODE_PRIVATE)

    /**
     * Held for the whole of every burst (apply, repeat cycle, CE restore).
     * Each burst has to land inside the service-mode window on its own; two
     * of them interleaving on the wire would break both.
     */
    private val sendLock = Any()

    private val connecting = AtomicBoolean(false)
    private val busy = AtomicBoolean(false)
    private val autoPending = AtomicBoolean(false)
    private var initialized = false

    /** Set once the ViewModel is gone; late connects must not grab the port. */
    @Volatile
    private var cleared = false

    /** Matches replies to the frames we just sent. */
    private val replyWatch = ReplyWatch()

    /** Every reply line, kept for the diagnostic report but not the on-screen log. */
    private val replyLog = ArrayDeque<String>()

    /** The pass that got answered last time, re-used by the repeat service. */
    @Volatile
    private var preferredSender: Int = SENDER_CAPTURE

    @Volatile
    private var fccRepeatThread: Thread? = null

    companion object {
        /**
         * Sender byte from the captured sequence — device 2, index 4. The
         * broadest set of field reports come from builds using this.
         */
        const val SENDER_CAPTURE = 0x82

        /**
         * Sender byte on network 0 — what bootstrap and keepalive use, and what
         * builds that worked on Lito X1 + RC-N3 used for the profile too.
         */
        const val SENDER_NET0 = 0x02

        /** Sender byte for the single-command WLM radio switch. */
        const val SENDER_WLM = 0xA2

        /** How long Connect keeps looking for a free USB port. */
        const val CONNECT_TIMEOUT_MS = 15_000L

        const val MAX_LOG_LINES = 500
        const val MAX_REPLY_LINES = 400
    }

    /** One self-contained attempt at switching the radio. */
    private data class Pass(val label: String, val sender: Int)

    // ── Lifecycle ────────────────────────────────────────────────────────

    /** Safe to call from every Activity.onCreate — only the first call does anything. */
    fun init() {
        if (initialized) return
        initialized = true
        val autoEnabled = prefs.getBoolean("auto_fcc", false)
        update { copy(status = "disconnected", autoFcc = autoEnabled) }
        log("FreeFCC USB ${BuildConfig.VERSION_NAME} on ${Build.MANUFACTURER} ${Build.MODEL}, Android ${Build.VERSION.RELEASE}")

        if (autoEnabled) {
            log("Auto-FCC enabled — connecting and applying...")
            autoConnectAndApply()
        }
    }

    override fun onCleared() {
        cleared = true
        stopFccRepeat()
        val t = transport
        transport = null
        try { t?.close() } catch (_: Exception) {}
        super.onCleared()
    }

    fun toggleAutoFcc() {
        val newValue = !_state.value.autoFcc
        prefs.edit().putBoolean("auto_fcc", newValue).apply()
        update { copy(autoFcc = newValue) }
        log(if (newValue) "Auto-FCC enabled" else "Auto-FCC disabled")
    }

    /** The controller was plugged in while the app was already open. */
    fun onAccessoryAttached() {
        if (transport != null || connecting.get() || autoPending.get()) return
        if (_state.value.autoFcc) {
            log("Controller plugged in — Auto-FCC applying")
            autoConnectAndApply()
        } else {
            log("Controller plugged in — tap Connect")
        }
    }

    /**
     * Android reported a USB accessory or device going away. Only acts if it
     * is the one we are using — a hub or another device detaching must not
     * drop the link.
     */
    fun onUsbDetached(isAccessory: Boolean, deviceName: String?) {
        val t = transport ?: return
        val ours = when (t) {
            is AccessoryTransport -> isAccessory
            is VcomTransport -> !isAccessory && (deviceName == null || deviceName == t.deviceName)
            else -> false
        }
        if (ours) handleLinkLost(t, "USB disconnected")
    }

    /** Tears down [t] if it is still the current link; a stale notification is ignored. */
    private fun handleLinkLost(t: DumplTransport, reason: String) {
        if (transport !== t) return
        stopFccRepeat()
        transport = null
        try { t.close() } catch (_: Exception) {}
        update {
            copy(
                status = "disconnected",
                lastApply = null,
                isConnected = false,
                isBusy = false,
                transportKind = "",
                transportName = "",
                message = "$reason. Plug the phone back in and tap Connect."
            )
        }
        log("$reason — link closed")
    }

    // ── Connect ──────────────────────────────────────────────────────────

    private fun autoConnectAndApply() {
        if (!autoPending.compareAndSet(false, true)) return
        runOnIO {
            try { autoConnectAndApplyInner() } finally { autoPending.set(false) }
        }
    }

    private suspend fun autoConnectAndApplyInner() {
        run {
            delay(1000)
            update { copy(status = "connecting", message = "Auto-connecting...") }
            if (!connectInternal()) {
                if (transport == null) {
                    log("Auto-FCC: controller not found")
                    update { copy(status = "disconnected", message = "Controller not found. Make sure DJI Fly is closed and the phone is connected to the TOP USB port.") }
                }
                return
            }
            log("Auto-FCC: connected")
            update { copy(status = "connected", isConnected = true, message = "Connected. Auto-applying FCC...") }
            val link = transport ?: return
            delay(500)
            if (transport !== link || !_state.value.autoFcc || !busy.compareAndSet(false, true)) return
            try { runApply(link, UsbMode.CLASSIC, auto = true) } finally { busy.set(false) }
        }
    }

    fun connect() {
        if (connecting.get()) return
        update { copy(status = "connecting", message = "Connecting to controller...") }
        log("Connecting to controller...")
        log("Make sure DJI Fly is closed and the phone is plugged into the TOP USB port.")
        runOnIO {
            if (connectInternal()) {
                log("Connected")
                update { copy(status = "connected", message = "Connected. Choose an FCC profile.", isConnected = true,
                    lastApply = null, verdict = Verdict.NONE, verdictText = "") }
            } else if (transport == null) {
                update { copy(status = "disconnected", message = "Controller not found. Close DJI Fly, plug into the TOP USB port, then tap Connect.", isConnected = false) }
                log("Connection failed — no DJI USB accessory or device detected")
            }
        }
    }

    /**
     * Opens the AOA accessory on the TOP port (or a VCOM device), starts the
     * transport threads and sends the bootstrap handshake.
     */
    private fun connectInternal(): Boolean {
        if (transport?.isOpen == true) return true
        if (!connecting.compareAndSet(false, true)) return false
        try {
            // A stale, dead transport from before must not linger.
            transport?.let { try { it.close() } catch (_: Exception) {} }
            transport = null

            // The accessory is exclusive, so while DJI Fly holds it this returns
            // nothing. Rather than failing immediately, keep looking for a few
            // seconds — that way the user can background or close DJI Fly after
            // tapping Connect and the app picks the port up the moment it frees.
            val deadline = System.currentTimeMillis() + CONNECT_TIMEOUT_MS
            var announced = false
            var firstAttempt = true
            while (true) {
                // Only the first attempt may raise the USB permission dialog, or the
                // retry loop would put one on screen every 500ms.
                val askPermission = firstAttempt
                firstAttempt = false

                // Try AOA first (phone plugged into RC's USB port)
                val accessory = AccessoryTransport.open(app, askPermission)
                if (accessory != null) {
                    attach(accessory, "USB-AOA")
                    if (transport !== accessory) return false
                    sendBootstrap()
                    log("Connected via AOA (RC USB port)")
                    log(accessory.details)
                    log("Bootstrap handshake sent")
                    return true
                }

                // Try VCOM (phone plugged directly into drone's USB-C port)
                val vcom = VcomTransport.open(app, askPermission)
                if (vcom != null) {
                    attach(vcom, "USB-VCOM")
                    if (transport !== vcom) return false
                    log("Connected via VCOM (drone USB port)")
                    log(vcom.details)
                    if (!vcom.isRecognizedDji) {
                        log("Warning: device did not match DJI's vendor ID — this may not be the drone")
                    }
                    log("Direct USB connection — Classic only")
                    return true
                }

                if (cleared || System.currentTimeMillis() >= deadline) return false
                if (!announced) {
                    announced = true
                    log("Port busy or not ready — retrying for ${CONNECT_TIMEOUT_MS / 1000}s")
                    log("If DJI Fly is holding the port, close it now")
                }
                sleepQuietly(500)
            }
        } finally {
            connecting.set(false)
        }
    }

    private fun attach(t: DumplTransport, kind: String) {
        t.rxListener = { packet -> if (transport === t) onPacket(packet) }
        t.onClosed = { handleLinkLost(t, "USB link lost") }
        // Publish before starting the threads, so a link that dies at once is
        // still torn down by onClosed instead of being reported as connected.
        transport = t
        t.open()
        if (cleared) {
            transport = null
            try { t.close() } catch (_: Exception) {}
            return
        }
        update { copy(transportName = t.name, transportKind = kind) }
    }

    /**
     * Sends the 2-frame bootstrap handshake that the DJI controller sends immediately
     * after opening the AOA accessory.
     *
     * Frame 1: CONN_BOOTSTRAP_3100 — dst=0x1F, payload={0x00,0x00,0x01}
     * Frame 2: CONN_BOOTSTRAP_0000 — dst=0x00, payload={0x00,0x00,0x01}
     *
     * Both frames use src=0x02 (mobile app), cmd_type=0x40 (request expecting ACK).
     * The RC-N1 requires this handshake before accepting any DUMPL commands.
     */
    private fun sendBootstrap() {
        val t = transport ?: return
        val builder = DumplBuilder()
        val payload = byteArrayOf(0x00, 0x00, 0x01)

        val frame1 = builder.buildFrame(DumplFrame(0x02, 0x40, 0x00, 0x00, 0x1F, payload))
        t.write(wrapRclink(frame1))

        val frame2 = builder.buildFrame(DumplFrame(0x02, 0x40, 0x00, 0x00, 0x00, payload))
        t.write(wrapRclink(frame2))
    }

    // ── Apply ────────────────────────────────────────────────────────────

    fun enableFcc(mode: UsbMode = UsbMode.CLASSIC) {
        val link = transport ?: return
        if (!isControllerReachable() || autoPending.get()) return
        if (mode == UsbMode.NEW_FW && (link !is AccessoryTransport || _state.value.autoFcc)) return
        if (!busy.compareAndSet(false, true)) return
        // The repeat thread must not fire mid-apply. A repeat pass already in
        // flight finishes first — runApply waits for sendLock.
        stopFccRepeat()
        runOnIO {
            try { runApply(link, mode, auto = false) } finally { busy.set(false) }
        }
    }

    private fun runApply(t: DumplTransport, mode: UsbMode, auto: Boolean) {
        if (transport !== t) return
        val message = if (auto) "Auto-FCC: ${mode.label}" else "Sending ${mode.label} profile…"
        update {
            copy(
                status = "applying", isBusy = true, busyProgress = 0f,
                message = message, lastApply = null, verdict = Verdict.NONE, verdictText = ""
            )
        }
        log(message)
        val result = synchronized(sendLock) {
            if (transport === t) applyLocked(t, mode) else null
        }
        if (transport !== t) {
            // Released or unplugged mid-apply: that path already set the state.
            log("Apply interrupted — the USB link went away")
            return
        }
        if (result == null) {
            update { copy(status = "connected", message = "FCC apply failed — the USB writes did not go through. Reconnect and try again.", isBusy = false, busyProgress = 0f) }
            log("FCC apply failed — writes failed")
            return
        }
        val (verdict, text) = VerdictPolicy.judge(result)
        update {
            copy(
                status = "apply_complete",
                message = text,
                lastApply = mode,
                isBusy = false,
                busyProgress = 1f,
                isConnected = true,
                verdict = verdict,
                verdictText = text
            )
        }
        log("${mode.label} — $text")
        if (mode.repeatAllowed && verdict != Verdict.ERROR && transport === t) {
            log("Repeating every few seconds while connected")
            startFccRepeat(t)
        } else {
            log("No background repeat")
        }
    }

    /**
     * Unlocks the flight controller for parameter writes. Sent once per pass —
     * sending it before every FLYCONTROLLER frame, each with its own settle
     * delay, stretched the burst far past the service-mode window.
     */
    private fun sendAssistantUnlock(t: DumplTransport, sender: Int): Boolean {
        val unlock = DumplBuilder().buildFrame(
            DumplFrame(sender, 0x40, 0x03, 0xDF, 0x03, byteArrayOf(0x01, 0x00, 0x00, 0x00))
        )
        val sent = t.send(unlock)
        sleepFully(60)
        return sent
    }

    /**
     * Sends one self-contained pass of the profile: profile frame 1 opens
     * service mode, frame 21 closes it, and everything in between has to land
     * inside that window. At 30ms per frame a pass takes about 0.65s.
     *
     * A pass is never cut short: stopping between frames 1 and 21 would leave
     * the aircraft in service mode. An interrupt is remembered and re-raised
     * once the pass is done, and the spacing is kept the whole way through.
     *
     * Count failed submissions, but still finish the current round on a live link.
     */
    private fun sendPass(
        t: DumplTransport,
        profile: ProfileLoader.Profile,
        sender: Int,
        mode: UsbMode,
        onFrameSent: ((ByteArray) -> Unit)? = null
    ): Int {
        var failures = 0
        if (mode == UsbMode.CLASSIC && !sendAssistantUnlock(t, sender)) failures++
        for (round in 0 until profile.rounds) {
            for (def in profile.frameDefs) {
                if (!t.isOpen) return failures + 1
                val frame = ProfileLoader.buildFrame(def, sender, profile.cmdType)
                onFrameSent?.invoke(frame)
                if (!t.send(frame)) failures++
                sleepFully(profile.interFrameDelay)
            }
            if (transport !== t) break
            sleepFully(profile.interRoundDelay)
        }
        return failures
    }

    /** Both USB senders are retained. New FW sends only the profile, without Classic extras. */
    private fun applyLocked(t: DumplTransport, mode: UsbMode): ApplyCounts? {
        val profile = try {
            mode.profile(ProfileLoader.load(app, "fcc.json"))
        } catch (e: Exception) {
            log("Failed to load FCC profile: ${e.message}")
            return null
        }

        val passes = listOf(
            Pass("profile@%02X".format(SENDER_CAPTURE), SENDER_CAPTURE),
            Pass("profile@%02X".format(SENDER_NET0), SENDER_NET0)
        )

        val classic = mode == UsbMode.CLASSIC
        val totalSends = passes.size * profile.rounds * profile.frameDefs.size + if (classic) 1 else 0
        var sent = 0
        var failedWrites = 0
        var bestSender = SENDER_CAPTURE
        var bestOk = -1
        var replies = 0
        var ok = 0
        var rejected = 0
        var looseOnly = 0
        var radioOk = 0
        var radioRejected = 0
        val acceptedRadioKeys = LinkedHashSet<Int>()

        log("${mode.label}: ${passes.size} USB paths × ${profile.rounds} rounds, " +
            "${profile.interFrameDelay}ms/frame, ${profile.interRoundDelay}ms/round, ${profile.readWindowMs}ms reply window")

        fun track(frame: ByteArray) {
            replyWatch.expect(frame)
            sent++
            _state.update { it.copy(busyProgress = sent.toFloat() / totalSends) }
        }

        fun collect(label: String): ReplyWatch.Summary {
            val s = replyWatch.collect(profile.readWindowMs)
            log("$label: ${s.describe()}")
            replies += s.exact; ok += s.ok; rejected += s.rejected; looseOnly += s.looseOnly
            val passAccepted = s.acceptedKeys.filter { it in VerdictPolicy.RADIO_KEYS }
            val passRejected = s.rejectedKeys.filter { it in VerdictPolicy.RADIO_KEYS }
            radioOk += passAccepted.size
            radioRejected += passRejected.size
            acceptedRadioKeys += passAccepted
            if (passAccepted.isNotEmpty()) {
                log("$label: radio region accepted — ${passAccepted.sorted().joinToString { VerdictPolicy.name(it) }}")
            }
            if (passRejected.isNotEmpty()) {
                log("$label: radio region rejected — ${passRejected.sorted().joinToString { VerdictPolicy.name(it) }}")
            }
            return s
        }

        for (pass in passes) {
            if (transport !== t || !t.isOpen) return null
            replyWatch.arm()
            failedWrites += sendPass(t, profile, pass.sender, mode, ::track)
            val s = collect(pass.label)
            // Prefer the path the aircraft said yes to; fall back to any reply.
            val score = if (s.exact > 0) s.ok * 1000 + s.exact else s.looseOnly
            if (score > bestOk) {
                bestOk = score
                bestSender = pass.sender
            }
        }

        if (classic && transport === t && t.isOpen) {
            replyWatch.arm()
            val wlm = DumplBuilder().buildFrame(DumplFrame(SENDER_WLM, 0x40, 0x51, 0x04, 0xEE, ByteArray(0)))
            track(wlm)
            if (!t.send(wlm)) failedWrites++
            collect("WLM 0x51/04")
            preferredSender = bestSender
            if (bestOk > 0) log("Best path: sender %02X".format(bestSender))
        }
        return ApplyCounts(replies, ok, rejected, looseOnly, radioOk, radioRejected, acceptedRadioKeys, failedWrites)
    }

    /**
     * Sleeps the full [ms] even if interrupted, then restores the interrupt
     * flag. Used inside a burst, where the spacing is load-bearing.
     */
    private fun sleepFully(ms: Long) {
        if (ms <= 0) return
        val end = System.nanoTime() + ms * 1_000_000
        var interrupted = false
        while (true) {
            val left = (end - System.nanoTime()) / 1_000_000
            if (left <= 0) break
            try { Thread.sleep(left) } catch (_: InterruptedException) { interrupted = true }
        }
        if (interrupted) Thread.currentThread().interrupt()
    }

    private fun sleepQuietly(ms: Long) {
        if (ms <= 0) return
        try {
            Thread.sleep(ms)
        } catch (_: InterruptedException) {
            // Keep the flag set so a cancelled repeat pass unwinds promptly.
            Thread.currentThread().interrupt()
        }
    }

    /**
     * Re-sends the winning pass on an interval so the radio goes back to FCC
     * after something resets it. Two resets get reported: DJI Fly reconnecting,
     * and the drone dropping back to CE the moment it sets its home point on
     * GPS lock. Re-applying is the known remedy for both, so this does it
     * automatically for as long as the app holds the USB.
     */
    private fun startFccRepeat(t: DumplTransport) {
        stopFccRepeat()
        fccRepeatThread = Thread({
            val profile = try {
                ProfileLoader.load(app, "fcc.json")
            } catch (_: Exception) { return@Thread }

            while (_state.value.lastApply == UsbMode.CLASSIC && transport === t && t.isOpen) {
                try { Thread.sleep(profile.repeatIntervalMs) } catch (_: InterruptedException) { break }
                if (_state.value.lastApply != UsbMode.CLASSIC || transport !== t || Thread.currentThread().isInterrupted) break

                synchronized(sendLock) {
                    if (Thread.currentThread().isInterrupted) return@synchronized
                    sendPass(t, profile, preferredSender, UsbMode.CLASSIC)
                    if (Thread.currentThread().isInterrupted) return@synchronized
                    // Same shape as apply: WLM last.
                    val wlm = DumplBuilder().buildFrame(
                        DumplFrame(SENDER_WLM, 0x40, 0x51, 0x04, 0xEE, ByteArray(0))
                    )
                    t.send(wlm)
                }
            }
        }, "FCC-Repeat").apply { isDaemon = true; start() }
    }

    private fun stopFccRepeat() {
        val th = fccRepeatThread
        fccRepeatThread = null
        th?.interrupt()
    }

    /**
     * Closes the USB transport without touching the FCC state.
     *
     * The AOA accessory is exclusive: while this app holds it, DJI Fly cannot
     * connect to the controller. This hands the port over without unplugging
     * the cable — the radio keeps whatever region was last applied.
     */
    fun releaseUsb() {
        stopFccRepeat()
        val t = transport
        transport = null
        update { copy(isConnected = false, isBusy = false) }
        runOnIO {
            // Let a burst already on the wire reach frame 21 before closing.
            synchronized(sendLock) { try { t?.close() } catch (_: Exception) {} }
        }
        update {
            copy(
                status = "released",
                isConnected = false,
                isBusy = false,
                transportKind = "",
                transportName = "",
                message = "USB released. Open DJI Fly now and check the Transmission tab."
            )
        }
        log("USB released — DJI Fly can connect now")
        log("Repeat stopped. If the radio flips back to CE, reconnect and re-apply.")
    }

    fun disableFcc() {
        if (!isControllerReachable()) return
        if (!busy.compareAndSet(false, true)) return
        stopFccRepeat()
        update { copy(status = "restoring", isBusy = true, busyProgress = 0f, message = "Restoring CE mode...") }
        log("Restoring CE mode...")
        val t0 = transport
        runOnIO {
            try { restoreCe(t0) } finally { busy.set(false) }
        }
    }

    private fun restoreCe(t0: DumplTransport?) {
        run {
            val ok = synchronized(sendLock) {
                val t = transport ?: return@synchronized false
                val profile = try {
                    ProfileLoader.load(app, "ce_restore.json")
                } catch (e: Exception) {
                    log("Failed to load CE profile: ${e.message}")
                    return@synchronized false
                }
                var anySuccess = false
                // Restore on both sender bytes for the same reason apply sweeps both.
                for (sender in listOf(profile.sender, SENDER_NET0)) {
                    for (def in profile.frameDefs) {
                        val frame = ProfileLoader.buildFrame(def, sender, profile.cmdType)
                        if (t.send(frame)) anySuccess = true
                        sleepFully(profile.interFrameDelay)
                    }
                }
                anySuccess
            }
            if (t0 == null || transport !== t0) {
                log("CE restore interrupted — the USB link went away")
                return
            }
            if (ok) {
                update { copy(status = "connected", message = "CE restore sent", lastApply = null, isBusy = false, verdict = Verdict.NONE, verdictText = "") }
                log("CE restore sent")
            } else {
                update { copy(status = "connected", message = "CE restore failed", isBusy = false) }
                log("CE restore failed")
            }
        }
    }

    private fun isControllerReachable(): Boolean {
        if (_state.value.isConnected && transport != null) return true
        log("Connect to the controller first")
        return false
    }

    // ── Replies ──────────────────────────────────────────────────────────

    private fun onPacket(p: DumlPacket) {
        // The controller streams telemetry continuously; only replies to
        // frames we just sent are interesting.
        if (!p.isResponse) return
        val line = replyWatch.offer(p) ?: return
        synchronized(replyLog) {
            replyLog.addLast("${timestamp()} $line")
            while (replyLog.size > MAX_REPLY_LINES) replyLog.removeFirst()
        }
    }

    // ── Diagnostics ──────────────────────────────────────────────────────

    /** Plain-text report for bug reports: device info, the log, and every reply. */
    fun buildReport(): String = buildString {
        val s = _state.value
        appendLine("FreeFCC USB diagnostic report")
        appendLine("App: ${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})")
        appendLine("Phone: ${Build.MANUFACTURER} ${Build.MODEL} (${Build.DEVICE})")
        appendLine("Android: ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT}), build ${Build.DISPLAY}")
        appendLine("Link: ${transport?.details ?: s.transportName.ifEmpty { "not connected" }}")
        appendLine("State: ${s.status}, last attempt=${s.lastApply?.label ?: "none"}, Auto-FCC=${s.autoFcc}")
        if (s.verdictText.isNotEmpty()) appendLine("Verdict: ${s.verdict} — ${s.verdictText}")
        appendLine()
        appendLine("── Log (oldest first) ──")
        s.logMessages.asReversed().forEach { appendLine(it) }
        val replies = synchronized(replyLog) { replyLog.toList() }
        if (replies.isNotEmpty()) {
            appendLine()
            appendLine("── Replies ──")
            replies.forEach { appendLine(it) }
        }
    }

    fun clearLog() {
        synchronized(replyLog) { replyLog.clear() }
        update { copy(logMessages = emptyList()) }
    }

    private fun update(block: AppState.() -> AppState) {
        _state.update { it.block() }
    }

    private fun timestamp(): String = SimpleDateFormat("HH:mm:ss.SSS", Locale.US).format(Date())

    private fun log(message: String) {
        val time = SimpleDateFormat("HH:mm:ss", Locale.US).format(Date())
        val entry = "[$time] $message"
        update { copy(logMessages = (listOf(entry) + logMessages).take(MAX_LOG_LINES)) }
    }

    private fun runOnIO(block: suspend () -> Unit) {
        viewModelScope.launch(Dispatchers.IO) { block() }
    }
}
