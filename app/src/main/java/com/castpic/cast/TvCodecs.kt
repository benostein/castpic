package com.castpic.cast

/**
 * Video codecs the TV says it can decode, beyond H.264 and VP8, which every Chromecast can.
 * Older Chromecasts can't decode HEVC, which Pixel and many other phones record in.
 */
data class TvCodecs(val hevc: Boolean = false, val vp9: Boolean = false, val av1: Boolean = false) {

    /** Whether the TV can play a video whose track has this MediaFormat MIME type. */
    fun canPlay(videoMime: String?): Boolean = when (videoMime) {
        null -> true // couldn't tell; let the TV try, and fall back to a still if it fails
        "video/avc", "video/x-vnd.on2.vp8" -> true
        "video/hevc" -> hevc
        "video/x-vnd.on2.vp9" -> vp9
        "video/av01" -> av1
        // Dolby Vision, MPEG-4 Part 2, H.263 and the like: convert rather than gamble.
        else -> false
    }

    companion object {
        /** What to assume if the receiver doesn't say (an older receiver page). */
        val H264_ONLY = TvCodecs()
    }
}
