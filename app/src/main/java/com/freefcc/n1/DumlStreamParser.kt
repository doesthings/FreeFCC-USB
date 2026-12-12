package com.freefcc.n1

/**
 * One validated DUML frame pulled off the USB stream.
 *
 * @property raw   The complete DUML frame (starting at 0x55, CRCs included)
 * @property route The RCLink route bytes the frame arrived under, or null if
 *                 it came in bare (VCOM, or an un-enveloped AOA write)
 */
class DumlPacket(val raw: ByteArray, val route: ByteArray?) {
    val sender: Int get() = raw[4].toInt() and 0xFF
    val dst: Int get() = raw[5].toInt() and 0xFF
    val seq: Int get() = (raw[6].toInt() and 0xFF) or ((raw[7].toInt() and 0xFF) shl 8)
    val cmdType: Int get() = raw[8].toInt() and 0xFF
    val cmdSet: Int get() = raw[9].toInt() and 0xFF
    val cmdId: Int get() = raw[10].toInt() and 0xFF
    val isResponse: Boolean get() = (cmdType and 0x80) != 0
    val payload: ByteArray get() = raw.copyOfRange(11, raw.size - 2)

    /** cmdSet/cmdId packed into one int, the key used for response matching. */
    val key: Int get() = (cmdSet shl 8) or cmdId
}

/**
 * Splits a raw USB byte stream into validated DUML frames.
 *
 * A single USB read can hold several frames back to back, or end halfway
 * through one, and the controller interleaves telemetry with replies to our
 * commands. Looking only at the start of each read — which is what the
 * diagnostics used to do — misses most replies. This parser buffers across
 * reads and understands both framings the controller uses:
 *
 *   RCLink envelope: 55 CC r0 r1 <len LE32> <DUML frame of len bytes>
 *   Bare DUML:       55 <len lo> <len hi | ver> <crc8> ... <crc16>
 *
 * Every frame is CRC-checked before it is emitted. On garbage the parser
 * drops a single byte and re-scans for the next 0x55, so it always recovers.
 *
 * Not thread-safe: feed it from one reader thread.
 */
class DumlStreamParser(private val maxBuffered: Int = 64 * 1024) {

    private var buf = ByteArray(8192)
    private var count = 0

    /** Appends [length] bytes from [data] and returns every complete frame now available. */
    fun feed(data: ByteArray, offset: Int = 0, length: Int = data.size): List<DumlPacket> {
        if (length <= 0) return emptyList()
        ensureCapacity(count + length)
        System.arraycopy(data, offset, buf, count, length)
        count += length

        val out = ArrayList<DumlPacket>(4)
        var pos = 0
        while (pos < count) {
            if (buf[pos] != MAGIC) { pos++; continue }
            when (val r = tryParseAt(pos, out)) {
                NEED_MORE -> break
                else -> pos += r
            }
        }
        consume(pos)

        // A stream that never produces a valid frame must not grow forever.
        if (count > maxBuffered) consume(count - maxBuffered / 2)
        return out
    }

    /** Drops everything buffered. Call on reconnect. */
    fun reset() { count = 0 }

    /**
     * Tries to parse a frame starting at [pos] (where buf[pos] == 0x55).
     * Returns the number of bytes to advance — the frame length on success,
     * 1 on garbage — or [NEED_MORE] if the frame is not complete yet.
     */
    private fun tryParseAt(pos: Int, out: MutableList<DumlPacket>): Int {
        val avail = count - pos
        if (avail < 2) return NEED_MORE

        if (buf[pos + 1] == RCLINK_MAGIC) {
            if (avail < 8) return NEED_MORE
            val len = (buf[pos + 4].toInt() and 0xFF) or
                ((buf[pos + 5].toInt() and 0xFF) shl 8) or
                ((buf[pos + 6].toInt() and 0xFF) shl 16) or
                ((buf[pos + 7].toInt() and 0xFF) shl 24)
            if (len in MIN_FRAME..MAX_FRAME) {
                if (avail < 8 + len) {
                    // Only wait if the inner bytes so far still look like a frame;
                    // otherwise a bogus length would stall the stream.
                    if (avail >= 12 && !headerLooksValid(pos + 8, len)) return 1
                    return NEED_MORE
                }
                if (isValidFrame(pos + 8, len)) {
                    val route = byteArrayOf(buf[pos + 2], buf[pos + 3])
                    out.add(DumlPacket(buf.copyOfRange(pos + 8, pos + 8 + len), route))
                    return 8 + len
                }
            }
            // Not a valid envelope. 0xCC is also a legal length byte for a bare
            // DUML frame, so fall through and try that before giving up.
        }

        if (avail < 4) return NEED_MORE
        val len = (buf[pos + 1].toInt() and 0xFF) or ((buf[pos + 2].toInt() and 0x03) shl 8)
        if (len < MIN_FRAME || !headerCrcOk(pos)) return 1
        if (avail < len) return NEED_MORE
        if (!DumplBuilder.verifyCrc16At(buf, pos, len)) return 1
        out.add(DumlPacket(buf.copyOfRange(pos, pos + len), null))
        return len
    }

    private fun headerCrcOk(pos: Int): Boolean =
        DumplBuilder.crc8(buf, pos, 3) == (buf[pos + 3].toInt() and 0xFF)

    /** True if the 4-byte DUML header at [pos] is intact and declares [len]. */
    private fun headerLooksValid(pos: Int, len: Int): Boolean {
        if (buf[pos] != MAGIC) return false
        val declared = (buf[pos + 1].toInt() and 0xFF) or ((buf[pos + 2].toInt() and 0x03) shl 8)
        return declared == len && headerCrcOk(pos)
    }

    private fun isValidFrame(pos: Int, len: Int): Boolean =
        headerLooksValid(pos, len) && DumplBuilder.verifyCrc16At(buf, pos, len)

    private fun consume(n: Int) {
        if (n <= 0) return
        if (n >= count) { count = 0; return }
        System.arraycopy(buf, n, buf, 0, count - n)
        count -= n
    }

    private fun ensureCapacity(needed: Int) {
        if (needed <= buf.size) return
        var size = buf.size
        while (size < needed) size *= 2
        buf = buf.copyOf(size)
    }

    private companion object {
        const val MAGIC: Byte = 0x55
        const val RCLINK_MAGIC: Byte = 0xCC.toByte()
        const val MIN_FRAME = 13
        const val MAX_FRAME = 1023
        const val NEED_MORE = -1
    }
}
