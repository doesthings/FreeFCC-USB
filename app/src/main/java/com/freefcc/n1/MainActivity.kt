package com.freefcc.n1

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbDevice
import android.hardware.usb.UsbManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.animation.*
import androidx.compose.animation.core.*
import androidx.compose.foundation.*
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.*
import androidx.compose.material.icons.outlined.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.*
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import kotlinx.coroutines.launch

// ═══════════════════════════════════════════════════════════════════════
// Colors
// ═══════════════════════════════════════════════════════════════════════

private val BgDark = Color(0xFF070A14)
private val BgMid = Color(0xFF0D1220)
private val BgLight = Color(0xFF121830)
private val CardBg = Color(0xFF10162A)
private val CardBorder = Color(0xFF1C2848)
private val Cyan = Color(0xFF4FC3F7)
private val Green = Color(0xFF34D399)
private val Amber = Color(0xFFF59E0B)
private val Red = Color(0xFFEF4444)
private val TextWhite = Color(0xFFF0F4FF)
private val TextGray = Color(0xFF7A85A3)
private val TextDim = Color(0xFF4A5374)

private val BottomNavHeight = 72.dp

// ═══════════════════════════════════════════════════════════════════════
// Activity
// ═══════════════════════════════════════════════════════════════════════

class MainActivity : ComponentActivity() {

    private val viewModel: FccViewModel by viewModels()

    /** Notices the cable being pulled, so the UI never claims a dead link is connected. */
    private val usbDetachReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            when (intent.action) {
                UsbManager.ACTION_USB_ACCESSORY_DETACHED ->
                    viewModel.onUsbDetached(isAccessory = true, deviceName = null)
                UsbManager.ACTION_USB_DEVICE_DETACHED -> {
                    @Suppress("DEPRECATION")
                    val device = intent.getParcelableExtra<UsbDevice>(UsbManager.EXTRA_DEVICE)
                    viewModel.onUsbDetached(isAccessory = false, deviceName = device?.deviceName)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        viewModel.init()

        ContextCompat.registerReceiver(
            this,
            usbDetachReceiver,
            IntentFilter().apply {
                addAction(UsbManager.ACTION_USB_ACCESSORY_DETACHED)
                addAction(UsbManager.ACTION_USB_DEVICE_DETACHED)
            },
            ContextCompat.RECEIVER_NOT_EXPORTED
        )

        setContent {
            MaterialTheme(
                colorScheme = darkColorScheme(
                    primary = Cyan, onPrimary = BgDark,
                    background = BgDark, onBackground = TextWhite,
                    surface = CardBg, onSurface = TextWhite,
                    error = Red, secondary = Green, tertiary = Amber
                )
            ) {
                AppRoot(viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        // launchMode=singleTask: plugging the controller in while the app is
        // already open lands here instead of in onCreate.
        if (intent.action == UsbManager.ACTION_USB_ACCESSORY_ATTACHED) {
            viewModel.onAccessoryAttached()
        }
    }

    override fun onDestroy() {
        try { unregisterReceiver(usbDetachReceiver) } catch (_: IllegalArgumentException) {}
        super.onDestroy()
    }
}

/** Shared page padding: clears the status bar on top and the bottom nav + gesture bar below. */
@Composable
private fun Modifier.pagePadding(): Modifier = this
    .statusBarsPadding()
    .padding(horizontal = 24.dp)
    .padding(top = 24.dp)
    .navigationBarsPadding()
    .padding(bottom = BottomNavHeight + 24.dp)

// ═══════════════════════════════════════════════════════════════════════
// Root layout — 3-page pager (FCC / Log / About)
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun AppRoot(viewModel: FccViewModel) {
    val state by viewModel.state.collectAsStateWithLifecycle()

    // Keep the screen on while the app holds the USB, so the repeat keeps running.
    val view = LocalView.current
    DisposableEffect(state.isConnected) {
        view.keepScreenOn = state.isConnected
        onDispose { view.keepScreenOn = false }
    }

    val pagerState = rememberPagerState(initialPage = 0) { 3 }
    val scope = rememberCoroutineScope()

    val entrance = remember { Animatable(0f) }
    LaunchedEffect(Unit) {
        entrance.animateTo(1f, tween(700, easing = EaseOutCubic))
    }

    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    listOf(BgDark, BgMid, BgDark),
                    startY = 0f,
                    endY = Float.POSITIVE_INFINITY
                )
            )
            .alpha(entrance.value)
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(300.dp)
                .align(Alignment.TopCenter)
                .background(
                    Brush.radialGradient(
                        listOf(Cyan.copy(0.05f), Color.Transparent),
                        center = Offset(0f, 0f),
                        radius = 600f
                    )
                )
        )

        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize(),
            userScrollEnabled = true
        ) { page ->
            when (page) {
                0 -> FccPage(state, viewModel)
                1 -> LogPage(state, viewModel)
                2 -> AboutPage()
            }
        }

        BottomNavBar(
            currentPage = pagerState.currentPage,
            onPageSelected = { index ->
                scope.launch { pagerState.animateScrollToPage(index) }
            },
            modifier = Modifier.align(Alignment.BottomCenter)
        )
    }
}

// ═══════════════════════════════════════════════════════════════════════
// Page 1: FCC — the main control surface
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun FccPage(state: AppState, viewModel: FccViewModel) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .pagePadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        AppHeader(state)
        Spacer(Modifier.height(28.dp))
        ConnectionPill(state)
        Spacer(Modifier.height(28.dp))

        GlowCard {
            ModeBadge(state)
            Spacer(Modifier.height(20.dp))

            when {
                state.isBusy -> {
                    ProgressDisplay(state.busyProgress, state.message)
                }
                state.status == "released" -> {
                    BodyText("USB released. Check Transmission after reconnecting. A command reply cannot confirm the active region.")
                    Spacer(Modifier.height(20.dp))
                    GlowButton("Open DJI Fly", Green) {
                        if (!Launchers.openDjiApp(context)) {
                            android.widget.Toast.makeText(context, "DJI Fly is not installed", android.widget.Toast.LENGTH_SHORT).show()
                        }
                    }
                    Spacer(Modifier.height(12.dp))
                    GlowButton("Reconnect", Cyan, filled = false) { viewModel.connect() }
                }
                !state.isConnected -> {
                    BodyText(
                        "Plug your phone into the TOP USB port of the RC-N1/RC-N2/RC-N3 " +
                        "(the service port) and tap Connect. Close DJI Fly first — it holds " +
                        "the port. Connect keeps retrying for 15s, so you can also tap it " +
                        "first and then close DJI Fly.\n\n" +
                        "Alternatively, plug straight into the drone's USB-C port for " +
                        "direct-to-drone mode."
                    )
                    Spacer(Modifier.height(20.dp))
                    GlowButton("Connect", Cyan, enabled = state.status != "connecting") { viewModel.connect() }
                }
                state.lastApply != null -> {
                    if (state.verdictText.isNotEmpty()) {
                        VerdictLine(state.verdict, state.verdictText)
                        Spacer(Modifier.height(16.dp))
                    }
                    if (state.lastApply.repeatAllowed && state.verdict != Verdict.ERROR) {
                        BodyText("Classic repeats while connected. Release USB to stop repeating and hand back the port.")
                    } else {
                        BodyText("No automatic repeats. Release USB to hand back the port, then check Transmission.")
                    }
                    Spacer(Modifier.height(20.dp))
                    GlowButton("Release USB for DJI Fly", Green) { viewModel.releaseUsb() }
                    Spacer(Modifier.height(12.dp))
                    GlowButton("Apply Classic", Cyan, filled = false) { viewModel.enableFcc() }
                    Spacer(Modifier.height(12.dp))
                    GlowButton("Stop FCC Mode", Red, filled = false) { viewModel.disableFcc() }
                }
                else -> {
                    if (state.message.isNotEmpty()) {
                        BodyText(state.message)
                        Spacer(Modifier.height(20.dp))
                    } else {
                        BodyText("Tap the button below to enable FCC mode.")
                        Spacer(Modifier.height(20.dp))
                    }
                    GlowButton("Enable FCC Mode · Classic", Cyan) { viewModel.enableFcc() }
                    Spacer(Modifier.height(12.dp))
                    GlowButton("Release USB", Cyan, filled = false) { viewModel.releaseUsb() }
                }
            }
        }

        if (state.transportKind != "USB-VCOM" && !state.isBusy) {
            Spacer(Modifier.height(16.dp))
            GlowCard {
                Text("New FW · Beta", color = Amber, fontWeight = FontWeight.SemiBold, fontSize = 16.sp)
                Spacer(Modifier.height(8.dp))
                BodyText("For controllers that stopped working after an update. Uses slower timing, once, without background repeats.")
                Spacer(Modifier.height(12.dp))
                when {
                    state.autoFcc -> BodyText("Turn off Auto-FCC before testing New FW.")
                    state.isConnected -> GlowButton("Apply New FW", Amber, filled = false) {
                        viewModel.enableFcc(UsbMode.NEW_FW)
                    }
                    else -> BodyText("Connect through the controller’s top USB port to try it.")
                }
            }
        }

        Spacer(Modifier.height(16.dp))

        // Auto-FCC toggle
        GlowCard {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.weight(1f)) {
                    Text("Auto-FCC", color = TextWhite, fontSize = 16.sp, fontWeight = FontWeight.SemiBold)
                    Spacer(Modifier.height(4.dp))
                    Text(
                        "Automatically connect and apply Classic. Never selects New FW.",
                        color = TextGray, fontSize = 12.sp, lineHeight = 17.sp
                    )
                }
                Spacer(Modifier.width(16.dp))
                Switch(
                    checked = state.autoFcc,
                    onCheckedChange = { viewModel.toggleAutoFcc() },
                    colors = SwitchDefaults.colors(
                        checkedThumbColor = Cyan,
                        checkedTrackColor = Cyan.copy(0.3f),
                        uncheckedThumbColor = TextGray,
                        uncheckedTrackColor = BgLight
                    )
                )
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// Page 2: Log
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun LogPage(state: AppState, viewModel: FccViewModel) {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .pagePadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        PageTitle("Activity Log", Icons.Outlined.History)
        Spacer(Modifier.height(20.dp))

        BodyText(
            "Filing an issue? Tap Copy report and paste it as text — it has your app " +
            "version, phone, Android version, USB device and every reply the controller sent.",
            TextGray
        )
        Spacer(Modifier.height(16.dp))
        Row(Modifier.fillMaxWidth()) {
            Box(Modifier.weight(1f)) {
                GlowButton("Copy report", Cyan) {
                    Launchers.copyText(context, "FreeFCC USB report", viewModel.buildReport())
                }
            }
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f)) {
                GlowButton("Share", Cyan, filled = false) {
                    Launchers.shareText(context, "FreeFCC USB report", viewModel.buildReport())
                }
            }
        }
        Spacer(Modifier.height(12.dp))
        Row(Modifier.fillMaxWidth()) {
            Box(Modifier.weight(1f)) {
                GlowButton("Report an issue", Amber, filled = false) {
                    Launchers.openUrl(context, Launchers.ISSUES_URL)
                }
            }
            Spacer(Modifier.width(12.dp))
            Box(Modifier.weight(1f)) {
                GlowButton("Clear", TextGray, filled = false) { viewModel.clearLog() }
            }
        }
        Spacer(Modifier.height(20.dp))

        GlowCard {
            if (state.logMessages.isEmpty()) {
                Box(
                    modifier = Modifier.fillMaxWidth().padding(vertical = 48.dp),
                    contentAlignment = Alignment.Center
                ) {
                    BodyText("No activity yet.", TextDim)
                }
            } else {
                Column(
                    Modifier
                        .fillMaxWidth()
                        .heightIn(max = 600.dp)
                        .verticalScroll(rememberScrollState())
                ) {
                    state.logMessages.forEachIndexed { index, entry ->
                        val color = when {
                            entry.contains("No replies", true) ||
                            entry.contains("rejected every", true) ||
                            entry.contains("lost", true) ||
                            entry.contains("disconnected", true) -> Red

                            entry.contains("enabled", true) ||
                            entry.contains("connected", true) ||
                            entry.contains("restored", true) -> Green

                            entry.contains("fail", true) ||
                            entry.contains("error", true) -> Red

                            entry.contains("Enabling", true) ||
                            entry.contains("Disabling", true) ||
                            entry.contains("Loaded", true) -> Amber

                            else -> Cyan.copy(0.6f)
                        }
                        if (index > 0) {
                            Spacer(Modifier.height(2.dp))
                            DividerLine(alpha = 0.3f)
                            Spacer(Modifier.height(2.dp))
                        }
                        Text(
                            entry,
                            color = color,
                            fontSize = 11.sp,
                            fontFamily = FontFamily.Monospace,
                            modifier = Modifier.padding(vertical = 6.dp)
                        )
                    }
                }
            }
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// Page 3: About
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun AboutPage() {
    val context = LocalContext.current
    Column(
        modifier = Modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .pagePadding(),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        PageTitle("About", Icons.Outlined.Info)
        Spacer(Modifier.height(28.dp))

        GlowCard {
            Text("FreeFCC USB", color = TextWhite, fontSize = 20.sp, fontWeight = FontWeight.Black)
            Spacer(Modifier.height(6.dp))
            Text("Open-source FCC unlock for DJI RC-N1 / RC-N2 / RC-N3", color = Cyan, fontSize = 13.sp)
            Spacer(Modifier.height(16.dp))
            BodyText(
                "A free and open-source Android app that unlocks FCC mode on DJI drones " +
                "when using an RC-N1, RC-N2, or RC-N3 controller (the ones without a screen). " +
                "No server. No license. No tracking. Just raw DUMPL commands from a JSON " +
                "profile file.",
                TextGray
            )
        }

        Spacer(Modifier.height(16.dp))

        GlowCard {
            Text("How it works", color = TextWhite, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            BodyText(
                "The app sends DUMPL commands to your DJI controller over the USB cable. " +
                "DUMPL is DJI's internal command protocol. Each command is a small binary " +
                "packet with a magic byte (0x55), a header, a payload, and two CRC checksums. " +
                "The app builds these packets from a JSON profile file you can inspect and edit.",
                TextGray
            )
        }

        Spacer(Modifier.height(16.dp))

        GlowCard {
            Text("Supported", color = TextWhite, fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            BodyText("Controllers:", Cyan.copy(0.8f))
            Spacer(Modifier.height(8.dp))
            val supported = listOf(
                "RC-N1 (USB cabled to phone)",
                "RC-N2 (USB cabled to phone)",
                "RC-N3 (USB cabled to phone)"
            )
            supported.forEach {
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Icon(Icons.Filled.Check, null, tint = Green, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(it, color = TextGray, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(12.dp))
            BodyText("Reported working by users:", Cyan.copy(0.8f))
            Spacer(Modifier.height(8.dp))
            listOf(
                "Lito X1 + RC-N3",
                "Neo 2 + RC-N3 (aircraft 01.00.0700, RC 01.00.0300)"
            ).forEach {
                Row(modifier = Modifier.fillMaxWidth().padding(vertical = 4.dp)) {
                    Icon(Icons.Filled.Check, null, tint = Green, modifier = Modifier.size(16.dp))
                    Spacer(Modifier.width(10.dp))
                    Text(it, color = TextGray, fontSize = 13.sp)
                }
            }
            Spacer(Modifier.height(8.dp))
            BodyText(
                "Results depend on aircraft and controller firmware, and sometimes on the " +
                "phone. DJI Fly resets the region when it reconnects. The full, current " +
                "compatibility list is on GitHub — please add your result either way.",
                TextGray
            )
            Spacer(Modifier.height(16.dp))
            GlowButton("Compatibility list", Cyan, filled = false) {
                Launchers.openUrl(context, Launchers.REPO_URL + "#community-reported-compatibility")
            }
        }

        Spacer(Modifier.height(16.dp))

        GlowCard {
            Text("Disclaimer", color = Red.copy(0.9f), fontSize = 16.sp, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(12.dp))
            BodyText(
                "This software is provided for educational and research purposes only. " +
                "Modifying radio transmission parameters may violate laws in your country. " +
                "You are solely responsible for ensuring your use complies with all applicable " +
                "laws. If you are unsure whether FCC mode is legal where you live, do not use " +
                "this tool.\n\n" +
                "Not affiliated with DJI. Using this tool may void your warranty and DJI " +
                "Care Refresh coverage.",
                TextGray
            )
            Spacer(Modifier.height(16.dp))
            DividerLine()
            Spacer(Modifier.height(16.dp))
            InfoRow("Version", BuildConfig.VERSION_NAME)
            Spacer(Modifier.height(12.dp))
            InfoRow("License", "AGPL-3.0")
            Spacer(Modifier.height(12.dp))
            InfoRow("Protocol", "DUMPL")
            Spacer(Modifier.height(12.dp))
            InfoRow("Transport", "USB AOA / VCOM")
            Spacer(Modifier.height(12.dp))
            InfoRow("Server", "None (fully offline)")
        }
    }
}

// ═══════════════════════════════════════════════════════════════════════
// Shared components
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun AppHeader(state: AppState) {
    val glow = rememberInfiniteTransition(label = "hdr")
    val glowAlpha by glow.animateFloat(
        0.5f, 0.9f,
        infiniteRepeatable(tween(2800, easing = EaseInOutSine), RepeatMode.Reverse),
        label = "hdrGlow"
    )

    Column(horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            contentAlignment = Alignment.Center,
            modifier = Modifier.size(240.dp, 60.dp)
        ) {
            Box(
                Modifier
                    .size(240.dp, 60.dp)
                    .background(
                        Brush.radialGradient(
                            listOf(Cyan.copy(glowAlpha * 0.12f), Color.Transparent),
                            radius = 160f
                        )
                    )
            )
            Text(
                "FreeFCC USB",
                color = Cyan.copy(alpha = glowAlpha),
                fontSize = 28.sp,
                fontWeight = FontWeight.Black,
                letterSpacing = 0.5.sp
            )
        }
        Spacer(Modifier.height(6.dp))
        Text(
            buildString {
                append("v").append(BuildConfig.VERSION_NAME)
                if (state.transportKind.isNotEmpty()) append(" · ${state.transportKind}")
            },
            color = TextDim, fontSize = 11.sp, fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun PageTitle(title: String, icon: androidx.compose.ui.graphics.vector.ImageVector) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Icon(icon, null, tint = Cyan, modifier = Modifier.size(26.dp))
        Spacer(Modifier.width(12.dp))
        Text(title, color = TextWhite, fontSize = 24.sp, fontWeight = FontWeight.Bold)
    }
}

@Composable
private fun ConnectionPill(state: AppState) {
    val (label, color) = when {
        state.status == "connecting" -> "Connecting..." to Amber
        state.isConnected -> "Connected" to Green
        state.status == "error" -> "Error" to Red
        else -> "Disconnected" to TextGray
    }

    val bounce = remember { Animatable(1f) }
    LaunchedEffect(state.isConnected) {
        if (state.isConnected) {
            bounce.snapTo(0.8f)
            bounce.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
        }
    }

    val glowAlpha: Float = if (state.isConnected) {
        val t = rememberInfiniteTransition(label = "pill")
        val a by t.animateFloat(0.1f, 0.25f, infiniteRepeatable(tween(1800), RepeatMode.Reverse), label = "pillGlow")
        a
    } else 0f

    Surface(
        color = color.copy(0.1f),
        shape = CircleShape,
        border = BorderStroke(1.dp, color.copy(0.3f)),
        modifier = Modifier
            .padding(4.dp)
            .scale(bounce.value)
            .drawBehind {
                if (glowAlpha > 0f) {
                    drawCircle(color.copy(glowAlpha), radius = size.maxDimension * 0.75f)
                }
            }
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 24.dp, vertical = 12.dp)
        ) {
            Box(modifier = Modifier.size(8.dp).background(color, CircleShape))
            Spacer(Modifier.width(10.dp))
            Text(label, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold)
        }
    }
}

@Composable
private fun ModeBadge(state: AppState) {
    val mode = state.lastApply
    val active = mode != null && state.verdict == Verdict.OK
    val bgBrush = if (active) {
        Brush.horizontalGradient(listOf(Color(0xFF0A2540), Color(0xFF0E3050), Color(0xFF0A2540)))
    } else {
        Brush.horizontalGradient(listOf(BgLight.copy(0.4f), BgLight.copy(0.2f)))
    }

    val checkScale = remember { Animatable(0f) }
    LaunchedEffect(active) {
        if (active) {
            checkScale.snapTo(0f)
            checkScale.animateTo(1.2f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
            checkScale.animateTo(1f, spring(dampingRatio = Spring.DampingRatioMediumBouncy))
        } else {
            checkScale.snapTo(0f)
        }
    }

    Row(
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(bgBrush)
            .padding(horizontal = 24.dp, vertical = 18.dp)
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text("USB PROFILE", color = TextDim, fontSize = 10.sp, fontWeight = FontWeight.Black, letterSpacing = 2.sp)
            Spacer(Modifier.height(4.dp))
            Text(
                mode?.label ?: "FreeFCC",
                color = if (active) Green else TextWhite,
                fontSize = 30.sp, fontWeight = FontWeight.Black
            )
            Spacer(Modifier.height(4.dp))
            Text(
                when {
                    mode == null -> "Region not measured"
                    state.verdict == Verdict.OK -> "Acknowledged · check Transmission"
                    state.verdict == Verdict.ERROR -> "Failed · check Log"
                    else -> "Region unconfirmed"
                },
                color = if (active) Green.copy(0.7f) else TextGray,
                fontSize = 12.sp
            )
        }
        if (active) {
            Icon(Icons.Filled.CheckCircle, null, tint = Green, modifier = Modifier.size(44.dp).scale(checkScale.value))
        } else {
            Icon(Icons.Outlined.Radio, null, tint = TextDim, modifier = Modifier.size(36.dp))
        }
    }
}

@Composable
private fun ProgressDisplay(progress: Float, label: String) {
    Column(Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
        Text(label, color = Cyan, fontSize = 14.sp, fontWeight = FontWeight.Medium)
        Spacer(Modifier.height(16.dp))
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .height(8.dp)
                .clip(RoundedCornerShape(4.dp))
                .background(BgLight)
        ) {
            Box(
                modifier = Modifier
                    .fillMaxWidth(progress)
                    .height(8.dp)
                    .clip(RoundedCornerShape(4.dp))
                    .background(Brush.horizontalGradient(listOf(Cyan, Green)))
            )
        }
        Spacer(Modifier.height(10.dp))
        Text(
            "${(progress * 100).toInt()}%",
            color = TextGray, fontSize = 12.sp,
            fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Medium
        )
    }
}

@Composable
private fun VerdictLine(verdict: Verdict, text: String) {
    val (color, icon) = when (verdict) {
        Verdict.OK -> Green to Icons.Filled.CheckCircle
        Verdict.WARN -> Amber to Icons.Filled.Warning
        Verdict.ERROR -> Red to Icons.Filled.Error
        Verdict.NONE -> TextGray to Icons.Filled.Info
    }
    Row(
        verticalAlignment = Alignment.Top,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(color.copy(0.08f))
            .border(1.dp, color.copy(0.3f), RoundedCornerShape(12.dp))
            .padding(14.dp)
    ) {
        Icon(icon, null, tint = color, modifier = Modifier.size(20.dp))
        Spacer(Modifier.width(10.dp))
        Text(text, color = color, fontSize = 13.sp, lineHeight = 19.sp)
    }
}

@Composable
private fun BodyText(text: String, color: Color = TextGray) {
    Text(text, color = color, fontSize = 13.sp, lineHeight = 20.sp)
}

@Composable
private fun InfoRow(label: String, value: String, valueColor: Color = TextWhite) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(label, color = TextGray, fontSize = 13.sp)
        Text(value, color = valueColor, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1)
    }
}

@Composable
private fun DividerLine(alpha: Float = 0.5f) {
    Box(modifier = Modifier.fillMaxWidth().height(1.dp).background(CardBorder.copy(alpha)))
}

@Composable
private fun GlowCard(content: @Composable () -> Unit) {
    Surface(
        color = CardBg,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, CardBorder),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(modifier = Modifier.padding(20.dp).fillMaxWidth()) { content() }
    }
}

@Composable
private fun GlowButton(
    text: String,
    color: Color,
    filled: Boolean = true,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Button(
        onClick = onClick,
        enabled = enabled,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (filled) color else Color.Transparent,
            contentColor = if (filled) BgDark else color,
            disabledContainerColor = color.copy(0.2f),
            disabledContentColor = color.copy(0.4f)
        ),
        shape = RoundedCornerShape(12.dp),
        border = when {
            !filled && enabled -> BorderStroke(1.5.dp, color.copy(0.6f))
            filled && enabled -> BorderStroke(1.dp, color.copy(0.3f))
            else -> null
        },
        modifier = Modifier.fillMaxWidth().height(52.dp)
    ) {
        Text(text, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 0.5.sp)
    }
}

// ═══════════════════════════════════════════════════════════════════════
// Bottom navigation bar
// ═══════════════════════════════════════════════════════════════════════

@Composable
private fun BottomNavBar(
    currentPage: Int,
    onPageSelected: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    val tabs = listOf(
        Triple("FCC", Icons.Filled.Wifi, Cyan),
        Triple("Log", Icons.Filled.History, Amber),
        Triple("About", Icons.Filled.Info, Green)
    )

    Surface(
        color = BgDark.copy(0.98f),
        shadowElevation = 8.dp,
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .navigationBarsPadding()
                .height(BottomNavHeight)
                .padding(horizontal = 16.dp),
            horizontalArrangement = Arrangement.SpaceEvenly,
            verticalAlignment = Alignment.CenterVertically
        ) {
            tabs.forEachIndexed { index, (label, icon, color) ->
                val selected = currentPage == index

                Column(
                    horizontalAlignment = Alignment.CenterHorizontally,
                    modifier = Modifier
                        .weight(1f)
                        .clickable { onPageSelected(index) }
                        .padding(vertical = 8.dp)
                ) {
                    Icon(icon, label, tint = if (selected) color else TextDim, modifier = Modifier.size(24.dp))
                    Spacer(Modifier.height(4.dp))
                    Text(
                        label,
                        color = if (selected) color else TextDim,
                        fontSize = 10.sp,
                        fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                        maxLines = 1
                    )
                    Spacer(Modifier.height(4.dp))
                    Box(
                        modifier = Modifier
                            .width(24.dp)
                            .height(3.dp)
                            .clip(RoundedCornerShape(2.dp))
                            .background(if (selected) color else Color.Transparent)
                    )
                }
            }
        }
    }
}