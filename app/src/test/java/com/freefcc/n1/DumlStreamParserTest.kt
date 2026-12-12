package com.freefcc.n1

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DumlStreamParserTest {

    private fun frame(seq: Int, payload: ByteArray = byteArrayOf(0, 1, 2), cmdType: Int = 0x80, set: Int = 0x06, id: Int = 0x72) =
        DumplBuilder.buildFrameWithSeq(DumplFrame(0x09, cmdType, set, id, 0x02, payload), seq)

    @Test
    fun `parses a bare frame`() {
        val f = frame(10)
        val out = DumlStreamParser().feed(f)
        assertEquals(1, out.size)
        assertArrayEquals(f, out[0].raw)
        assertNull(out[0].route)
        assertEquals(10, out[0].seq)
        assertEquals(0x06, out[0].cmdSet)
        assertEquals(0x72, out[0].cmdId)
        assertTrue(out[0].isResponse)
    }

    @Test
    fun `parses an rclink envelope and keeps its route`() {
        val f = frame(11)
        val out = DumlStreamParser().feed(wrapRclink(f, byteArrayOf(0x12, 0x34)))
        assertEquals(1, out.size)
        assertArrayEquals(f, out[0].raw)
        assertArrayEquals(byteArrayOf(0x12, 0x34), out[0].route)
    }

    @Test
    fun `splits several frames delivered in one read`() {
        val a = frame(1); val b = frame(2); val c = frame(3)
        val stream = wrapRclink(a) + b + wrapRclink(c)
        val out = DumlStreamParser().feed(stream)
        assertEquals(listOf(1, 2, 3), out.map { it.seq })
    }

    @Test
    fun `reassembles a frame split across reads at every boundary`() {
        val stream = wrapRclink(frame(7, ByteArray(40) { it.toByte() })) + frame(8)
        for (cut in 1 until stream.size) {
            val p = DumlStreamParser()
            val first = p.feed(stream.copyOfRange(0, cut))
            val second = p.feed(stream.copyOfRange(cut, stream.size))
            assertEquals("cut at $cut", listOf(7, 8), (first + second).map { it.seq })
        }
    }

    @Test
    fun `byte by byte feeding yields every frame`() {
        val frames = (0 until 20).map { frame(100 + it, ByteArray(it) { i -> (i * 3).toByte() }) }
        val stream = frames.foldIndexed(ByteArray(0)) { i, acc, f -> acc + if (i % 2 == 0) wrapRclink(f) else f }
        val p = DumlStreamParser()
        val out = ArrayList<DumlPacket>()
        for (b in stream) out += p.feed(byteArrayOf(b))
        assertEquals((100 until 120).toList(), out.map { it.seq })
    }

    @Test
    fun `skips garbage and corrupted frames and recovers`() {
        val good1 = frame(1)
        val bad = frame(2).also { it[it.size - 1] = (it[it.size - 1].toInt() xor 0xFF).toByte() }
        val good2 = frame(3)
        val noise = byteArrayOf(0x00, 0x55, 0x13, 0x77, 0x55, 0xCC.toByte(), 0x01)
        val out = DumlStreamParser().feed(noise + good1 + bad + noise + wrapRclink(good2))
        assertEquals(listOf(1, 3), out.map { it.seq })
    }

    @Test
    fun `a bogus envelope length does not stall the stream`() {
        // Envelope header claiming 500 bytes, followed by a real frame.
        val fake = byteArrayOf(0x55, 0xCC.toByte(), 0x49, 0x57, 0xF4.toByte(), 0x01, 0, 0)
        val good = frame(42)
        val out = DumlStreamParser().feed(fake + good)
        assertEquals(listOf(42), out.map { it.seq })
    }

    @Test
    fun `buffer stays bounded on endless noise`() {
        val p = DumlStreamParser(maxBuffered = 4096)
        val noise = ByteArray(1000) { 0x55 }
        repeat(100) { p.feed(noise) }
        // Still works afterwards.
        val out = p.feed(frame(5))
        assertEquals(listOf(5), out.map { it.seq })
    }

    @Test
    fun `payload excludes header and crc`() {
        val payload = byteArrayOf(0x00, 0x11, 0x22)
        val out = DumlStreamParser().feed(frame(9, payload))
        assertArrayEquals(payload, out[0].payload)
    }
}
