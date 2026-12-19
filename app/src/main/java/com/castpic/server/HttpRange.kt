package com.castpic.server

/** Parses the single-range `Range` headers browsers send when streaming video. */
object HttpRange {
    private val pattern = Regex("""^bytes=(\d*)-(\d*)$""")

    /**
     * The inclusive byte range to send for a file of [length] bytes, or null to send the whole
     * file (no header, multiple ranges, or one we can't satisfy; servers may ignore Range).
     */
    fun parse(header: String?, length: Long): LongRange? {
        if (header == null || length <= 0) return null
        val m = pattern.matchEntire(header.trim()) ?: return null
        val (a, b) = m.destructured
        val range = when {
            a.isEmpty() && b.isEmpty() -> return null
            // "bytes=-500": the last 500 bytes.
            a.isEmpty() -> (length - (b.toLongOrNull() ?: return null)).coerceAtLeast(0)..length - 1
            else -> {
                val start = a.toLongOrNull() ?: return null
                val end = if (b.isEmpty()) length - 1 else (b.toLongOrNull() ?: return null).coerceAtMost(length - 1)
                start..end
            }
        }
        return range.takeIf { it.first in 0..<length && it.last >= it.first }
    }
}
