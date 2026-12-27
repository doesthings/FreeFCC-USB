package com.freefcc.n1

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VerdictPolicyTest {

    private fun counts(
        replies: Int = 1,
        ok: Int = 1,
        rejected: Int = 0,
        looseOnly: Int = 0,
        radioOk: Int = 0,
        radioRejected: Int = 0,
        acceptedRadioKeys: Set<Int> = emptySet()
    ) = ApplyCounts(replies, ok, rejected, looseOnly, radioOk, radioRejected, acceptedRadioKeys)

    @Test
    fun `mixed radio acknowledgements from Neo 2 are not success`() {
        val (verdict, text) = VerdictPolicy.judge(
            counts(replies = 15, ok = 9, rejected = 6, radioOk = 2, radioRejected = 1,
                acceptedRadioKeys = setOf(0x0672, 0x0927))
        )
        assertEquals(Verdict.WARN, verdict)
        assertTrue(text.contains("06:72"))
        assertTrue(text.contains("09:27"))
        assertTrue(text.contains("unconfirmed"))
    }

    @Test
    fun `a partial USB write takes precedence over accepted replies`() {
        val result = counts(radioOk = 1, acceptedRadioKeys = setOf(0x0672)).copy(failedWrites = 1)
        assertEquals(Verdict.ERROR, VerdictPolicy.judge(result).first)
    }

    @Test
    fun `radio frame accepted with unrelated rejects is OK`() {
        val (verdict, text) = VerdictPolicy.judge(
            counts(
                replies = 17, ok = 7, rejected = 10,
                radioOk = 2,
                acceptedRadioKeys = setOf(
                    (0x06 shl 8) or 0x72,
                    (0x09 shl 8) or 0x27
                )
            )
        )
        assertEquals(Verdict.OK, verdict)
        assertTrue(text.contains("06:72"))
        assertTrue(text.contains("09:27"))
        assertTrue(text.contains("not part of the region switch"))
    }

    @Test
    fun `radio frame rejected while other commands accepted is WARN`() {
        val (verdict, text) = VerdictPolicy.judge(
            counts(replies = 5, ok = 4, rejected = 1, radioRejected = 1)
        )
        assertEquals(Verdict.WARN, verdict)
        assertTrue(text.contains("radio region commands were rejected"))
    }

    @Test
    fun `every reply rejected is ERROR`() {
        val (verdict, _) = VerdictPolicy.judge(counts(replies = 5, ok = 0, rejected = 5))
        assertEquals(Verdict.ERROR, verdict)
    }

    @Test
    fun `no replies at all is WARN, not ERROR`() {
        // The writes went through; the controller simply did not relay replies.
        val (verdict, text) = VerdictPolicy.judge(counts(replies = 0, ok = 0, rejected = 0))
        assertEquals(Verdict.WARN, verdict)
        assertTrue(text.contains("sent no replies"))
    }

    @Test
    fun `loose replies only is WARN`() {
        val (verdict, text) = VerdictPolicy.judge(counts(replies = 0, ok = 0, looseOnly = 3))
        assertEquals(Verdict.WARN, verdict)
        assertTrue(text.contains("could not be matched"))
    }

    @Test
    fun `accepted unrelated commands only is WARN`() {
        val (verdict, text) = VerdictPolicy.judge(counts(replies = 4, ok = 4))
        assertEquals(Verdict.WARN, verdict)
        assertTrue(text.contains("none of the radio region commands"))
    }

    @Test
    fun `radio key names are readable`() {
        assertEquals("06:72", VerdictPolicy.name((0x06 shl 8) or 0x72))
        assertEquals("51:04", VerdictPolicy.name((0x51 shl 8) or 0x04))
    }
}
