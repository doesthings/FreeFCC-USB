package com.freefcc.n1

/** What one apply attempt heard back, summed over every sender pass. */
internal data class ApplyCounts(
    val replies: Int,
    val ok: Int,
    val rejected: Int,
    val looseOnly: Int,
    val radioOk: Int,
    val radioRejected: Int,
    val acceptedRadioKeys: Set<Int>,
    val failedWrites: Int = 0
)

/**
 * Turns reply counts into the one verdict the UI shows.
 *
 * A full FCC burst addresses several subsystems. Not every one of them answers
 * on every aircraft: a camera, gimbal or flight-controller target can reject a
 * write while the radio region commands are accepted. Counting those replies
 * against the apply made a working switch look like a warning.
 *
 * The verdict therefore keys off the region commands themselves. A rejection
 * from any other command is still logged, but it does not downgrade the result.
 */
internal object VerdictPolicy {

    private fun key(cmdSet: Int, cmdId: Int): Int = (cmdSet shl 8) or cmdId

    /**
     * The commands that carry the region switch:
     * - 06:72 RADIO set/commit region descriptor
     * - 09:27 SDR force-FCC register
     * - 07:30 Wi-Fi country code (AU)
     * - 06:8C RADIO band parameters
     * - 51:04 WLM single-command radio switch
     */
    val RADIO_KEYS: Set<Int> = setOf(
        key(0x06, 0x72),
        key(0x09, 0x27),
        key(0x07, 0x30),
        key(0x06, 0x8C),
        key(0x51, 0x04)
    )

    fun name(key: Int): String =
        "%02X:%02X".format((key shr 8) and 0xFF, key and 0xFF)

    fun judge(c: ApplyCounts): Pair<Verdict, String> {
        val acceptedRadio = c.acceptedRadioKeys
            .filter { it in RADIO_KEYS }
            .sorted()
            .joinToString(", ") { name(it) }
        return when {
            c.failedWrites > 0 ->
                Verdict.ERROR to "Incomplete USB transfer: ${c.failedWrites} failed writes. Region unconfirmed."

            c.replies == 0 && c.looseOnly == 0 ->
                Verdict.WARN to "Frames were written, but the aircraft sent no replies. Check the drone is powered and linked, then open DJI Fly → Transmission."

            c.replies == 0 ->
                Verdict.WARN to "Replies came back but could not be matched to the frames sent. Check DJI Fly → Transmission."

            c.radioOk > 0 && c.radioRejected > 0 ->
                Verdict.WARN to "Mixed radio replies: $acceptedRadio accepted, but a radio command was also rejected. Region unconfirmed. Check Transmission."

            c.ok + c.rejected == 0 ->
                Verdict.WARN to "Replies contained no status code. Region unconfirmed."

            c.radioOk > 0 -> {
                val extra = if (c.rejected > 0) {
                    " ${c.rejected} replies from other targets were rejected; they are not part of the region switch."
                } else {
                    ""
                }
                Verdict.OK to "Radio region commands accepted ($acceptedRadio).$extra Check DJI Fly → Transmission."
            }

            c.radioRejected > 0 ->
                Verdict.WARN to "The radio region commands were rejected; ${c.ok} other command(s) were accepted. This firmware may block the change."

            c.rejected == c.replies ->
                Verdict.ERROR to "The aircraft rejected every command (${c.rejected} rejections). This firmware may block the change."

            c.rejected > 0 ->
                Verdict.WARN to "${c.ok} accepted, ${c.rejected} rejected; none of the radio region commands returned a status. Check Transmission."

            else ->
                Verdict.WARN to "${c.ok} accepted; none of the radio region commands returned a status. Check Transmission."
        }
    }
}
