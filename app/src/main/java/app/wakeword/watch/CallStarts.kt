package app.wakeword.watch

/**
 * Says when a call has just begun. Claude can drop and re-post its notification during a call,
 * so a gap shorter than [settleMillis] counts as the same call.
 */
class CallStarts(private val settleMillis: Long = 10_000) {
    private var inCall = false
    private var endedAt: Long? = null

    fun update(nowInCall: Boolean, atMillis: Long): Boolean {
        val wasInCall = inCall
        inCall = nowInCall
        if (wasInCall && !nowInCall) endedAt = atMillis
        if (wasInCall || !nowInCall) return false
        return endedAt?.let { atMillis - it >= settleMillis } ?: true
    }
}
