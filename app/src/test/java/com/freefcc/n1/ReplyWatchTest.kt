package com.freefcc.n1

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ReplyWatchTest {

    private fun request(seq: Int, set: Int, id: Int) =
        DumplBuilder.buildFrameWithSeq(DumplFrame(0x82, 0x20, set, id, 0x06, ByteArray(3)), seq)

    private fun reply(seq: Int, set: Int, id: Int, code: Int?, from: Int = 0x09, cmdType: Int = 0x80): DumlPacket {
        val payload = if (code == null) ByteArray(0) else byteArrayOf(code.toByte(), 0x00)
        val raw = DumplBuilder.buildFrameWithSeq(DumplFrame(from, cmdType, set, id, 0x82, payload), seq)
        return DumlPacket(raw, null)
    }

    @Test
    fun `counts exact replies and splits ok from rejected`() {
        val w = ReplyWatch()
        w.arm()
        w.expect(request(200, 0x06, 0x72))
        w.expect(request(201, 0x09, 0x27))
        w.expect(request(202, 0x03, 0xF9))
        assertNotNull(w.offer(reply(200, 0x06, 0x72, 0x00)))
        assertNotNull(w.offer(reply(201, 0x09, 0x27, 0xE0, from = 0x03)))
        assertNotNull(w.offer(reply(202, 0x03, 0xF9, null)))
        val s = w.collect(0)
        assertEquals(3, s.exact)
        assertEquals(1, s.ok)
        assertEquals(1, s.rejected)
        assertEquals(setOf(0x03, 0x09), s.responders)
        assertEquals(mapOf(0xE0 to 1), s.rejectCodes)
        assertEquals(setOf((0x06 shl 8) or 0x72), s.acceptedKeys)
        assertEquals(setOf((0x09 shl 8) or 0x27), s.rejectedKeys)
        assertTrue(s.describe().startsWith("3 replies (1 ok, 1 rejected, 1 without status)"))
    }

    @Test
    fun `empty radio response is not an acknowledgement`() {
        val watch = ReplyWatch()
        watch.arm()
        watch.expect(request(42, 6, 0x72))
        watch.offer(reply(42, 6, 0x72, null))
        val result = watch.collect(0)
        assertTrue(result.acceptedKeys.isEmpty())
        assertTrue(result.rejectedKeys.isEmpty())
        assertEquals(1, result.exact)
    }

    @Test
    fun `a request answered twice is counted once`() {
        val w = ReplyWatch()
        w.arm()
        w.expect(request(300, 0x06, 0x72))
        w.offer(reply(300, 0x06, 0x72, 0))
        assertNull("duplicate is ignored", w.offer(reply(300, 0x06, 0x72, 0, from = 0x06)))
        val s = w.collect(0)
        assertEquals(1, s.exact)
        assertEquals("duplicate must not show up as unmatched", 0, s.looseOnly)
    }

    @Test
    fun `a late reply to the previous pass is not counted in the next one`() {
        val w = ReplyWatch()
        w.arm()
        w.expect(request(700, 0x06, 0x72))
        w.collect(0)
        w.arm()
        w.expect(request(701, 0x06, 0x72))
        assertNull(w.offer(reply(700, 0x06, 0x72, 0)))
        w.offer(reply(701, 0x06, 0x72, 0))
        val s = w.collect(0)
        assertEquals(1, s.exact)
        assertEquals(0, s.looseOnly)
    }

    @Test
    fun `same command with another sequence number is loose, not exact`() {
        val w = ReplyWatch()
        w.arm()
        w.expect(request(400, 0x00, 0x00))
        // e.g. a late answer to the bootstrap, which uses the same cmdSet/cmdId
        w.offer(reply(12, 0x00, 0x00, 0))
        val s = w.collect(0)
        assertEquals(0, s.exact)
        assertEquals(1, s.looseOnly)
        assertEquals("0 matched replies, 1 by command only", s.describe())
    }

    @Test
    fun `ignores requests, unrelated replies, and anything while disarmed`() {
        val w = ReplyWatch()
        w.expect(request(500, 0x06, 0x72))
        assertNull("not armed yet", w.offer(reply(500, 0x06, 0x72, 0)))
        w.arm()
        w.expect(request(501, 0x06, 0x72))
        assertNull("request, not a reply", w.offer(reply(501, 0x06, 0x72, 0, cmdType = 0x40)))
        assertNull("telemetry", w.offer(reply(9999, 0x01, 0x23, 0)))
        val s = w.collect(0)
        assertEquals(0, s.exact)
        assertEquals("0 replies", s.describe())
        assertNull("disarmed after collect", w.offer(reply(501, 0x06, 0x72, 0)))
    }

    @Test
    fun `arm resets the previous pass`() {
        val w = ReplyWatch()
        w.arm()
        w.expect(request(600, 0x06, 0x72))
        w.offer(reply(600, 0x06, 0x72, 0))
        w.collect(0)
        w.arm()
        // The old request is no longer expected.
        w.offer(reply(600, 0x06, 0x72, 0))
        assertEquals(0, w.collect(0).exact)
    }
}
