package com.freefcc.n1

/**
 * Matches replies coming back from the controller to the frames we just sent.
 *
 * A DUML reply carries the same sequence number as the request it answers,
 * so a reply is counted as *exact* only when both its sequence number and its
 * cmdSet/cmdId match a frame from the current pass. That keeps telemetry, a
 * late answer to the bootstrap, or a reply to the previous pass from being
 * mistaken for the aircraft accepting this one.
 *
 * Replies whose command matches but whose sequence number was never sent by
 * us are still counted, separately, as *loose* — some relays may renumber
 * frames, and we would rather show that than hide it. A second answer to a
 * request already counted, or a late answer to an earlier pass, is ignored.
 *
 * The first payload byte of a reply is the result code: 0 means the command
 * was accepted, anything else means it was refused.
 *
 * [offer] is called from the USB reader thread, everything else from the
 * sending thread.
 */
class ReplyWatch {

    data class Summary(
        val exact: Int,
        val ok: Int,
        val rejected: Int,
        val looseOnly: Int,
        val responders: Set<Int>,
        val rejectCodes: Map<Int, Int>,
        /** cmdSet/cmdId keys that answered OK in this pass. */
        val acceptedKeys: Set<Int>,
        /** cmdSet/cmdId keys that answered with a non-zero result code. */
        val rejectedKeys: Set<Int>
    ) {
        fun describe(): String {
            if (exact == 0 && looseOnly == 0) return "0 replies"
            if (exact == 0) return "0 matched replies, $looseOnly by command only"
            return buildString {
                append("$exact repl${if (exact == 1) "y" else "ies"} ($ok ok, $rejected rejected")
                val missing = exact - ok - rejected
                if (missing > 0) append(", $missing without status")
                append(')')
                if (responders.isNotEmpty()) {
                    append(" from ")
                    append(responders.sorted().joinToString(",") { "%02X".format(it) })
                }
                if (rejectCodes.isNotEmpty()) {
                    append(", codes ")
                    append(rejectCodes.entries.sortedBy { it.key }.joinToString(",") { "%02X×%d".format(it.key, it.value) })
                }
                if (looseOnly > 0) append(", +$looseOnly unmatched")
            }
        }
    }

    private val lock = Any()
    private val expected = HashMap<Int, Int>()   // seq -> cmd key
    /** Every seq sent recently, across passes, so stragglers are not miscounted. */
    private val sentSeqs = LinkedHashSet<Int>()
    private val keys = HashSet<Int>()
    private val responders = HashSet<Int>()
    private val rejectCodes = HashMap<Int, Int>()
    private val acceptedKeys = HashSet<Int>()
    private val rejectedKeys = HashSet<Int>()
    private var armed = false
    private var exact = 0
    private var ok = 0
    private var rejected = 0
    private var loose = 0

    /** Starts a fresh pass. */
    fun arm() = synchronized(lock) {
        expected.clear(); keys.clear(); responders.clear(); rejectCodes.clear()
        acceptedKeys.clear(); rejectedKeys.clear()
        exact = 0; ok = 0; rejected = 0; loose = 0
        armed = true
    }

    /** Registers a wire-ready DUML frame (no envelope) we are about to send. */
    fun expect(frame: ByteArray) {
        if (frame.size < 13) return
        val seq = (frame[6].toInt() and 0xFF) or ((frame[7].toInt() and 0xFF) shl 8)
        val key = ((frame[9].toInt() and 0xFF) shl 8) or (frame[10].toInt() and 0xFF)
        synchronized(lock) {
            expected[seq] = key
            keys.add(key)
            sentSeqs.add(seq)
            while (sentSeqs.size > MAX_REMEMBERED) sentSeqs.remove(sentSeqs.first())
        }
    }

    /**
     * Offers a received reply. Returns a one-line description if it answered
     * something we sent in this pass, null otherwise.
     */
    fun offer(p: DumlPacket): String? {
        if (!p.isResponse) return null
        val code = if (p.raw.size > 13) p.raw[11].toInt() and 0xFF else null
        val kind: String
        synchronized(lock) {
            if (!armed) return null
            val key = p.key
            if (expected[p.seq] == key) {
                // Count each request once, even if more than one device answers.
                expected.remove(p.seq)
                exact++
                responders.add(p.sender)
                kind = when (code) {
                    null -> "N/A"
                    0 -> {
                        ok++
                        acceptedKeys.add(key)
                        "OK "
                    }
                    else -> {
                        rejected++
                        rejectedKeys.add(key)
                        rejectCodes[code] = (rejectCodes[code] ?: 0) + 1
                        "REJ"
                    }
                }
            } else if (p.seq in sentSeqs) {
                // Duplicate answer, or a late one to an earlier pass.
                return null
            } else if (key in keys) {
                loose++
                kind = "~  "
            } else {
                return null
            }
        }
        val hex = p.payload.take(16).joinToString(" ") { "%02X".format(it) }
        return "%s %02X→%02X seq=%d set=%02X id=%02X%s".format(
            kind, p.sender, p.dst, p.seq, p.cmdSet, p.cmdId, if (hex.isNotEmpty()) " [$hex]" else ""
        )
    }

    /** Waits [windowMs] for late replies, then returns what came back and disarms. */
    fun collect(windowMs: Int): Summary {
        try {
            Thread.sleep(windowMs.toLong().coerceAtLeast(50L))
        } catch (_: InterruptedException) {
            Thread.currentThread().interrupt()
        }
        return synchronized(lock) {
            armed = false
            Summary(
                exact, ok, rejected, loose,
                responders.toSet(), rejectCodes.toMap(),
                acceptedKeys.toSet(), rejectedKeys.toSet()
            )
        }
    }

    private companion object {
        const val MAX_REMEMBERED = 512
    }
}
