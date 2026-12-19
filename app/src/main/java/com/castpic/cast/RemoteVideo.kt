package com.castpic.cast

/**
 * Playback state of the video on the TV, as last reported by the receiver.
 * @param measuredAt `SystemClock.elapsedRealtime()` when [positionMs] was true.
 * @param failed the TV couldn't play it and shows a still frame instead.
 * @param preparing while the phone converts it into something the TV can decode: progress, 0 to 1.
 */
data class RemoteVideo(
    val id: Long,
    val measuredAt: Long,
    val positionMs: Long = 0,
    val durationMs: Long = 0,
    val playing: Boolean = false,
    val failed: Boolean = false,
    val preparing: Float? = null,
) {
    /** Position now, assuming it kept playing since the last report. */
    fun positionAt(now: Long): Long {
        if (!playing) return positionMs
        val p = positionMs + (now - measuredAt)
        return if (durationMs > 0) p.coerceAtMost(durationMs) else p
    }
}
