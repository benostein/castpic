package com.castpic.ui

import java.util.Locale
import kotlin.math.abs
import kotlin.math.roundToLong

/** Text for the info sheet. Pure Kotlin so it can be unit tested on the JVM. */
object InfoFormat {

    /** "843 KB", "2.4 MB", "12 MB". Decimal units, like Android's own file size formatter. */
    fun fileSize(bytes: Long, locale: Locale = Locale.getDefault()): String {
        if (bytes < 1000) return "$bytes B"
        val units = listOf("KB", "MB", "GB", "TB")
        var value = bytes / 1000.0
        var unit = 0
        while (value >= 999.95 && unit < units.lastIndex) {
            value /= 1000
            unit++
        }
        // One decimal for small numbers, where it carries meaning.
        val number = if (value < 10) String.format(locale, "%.1f", value) else value.roundToLong().toString()
        return "$number ${units[unit]}"
    }

    /** "4032 × 3024 · 12.2 MP", megapixels for photos only. Null when MediaStore doesn't know. */
    fun dimensions(width: Int, height: Int, megapixels: Boolean, locale: Locale = Locale.getDefault()): String? {
        if (width <= 0 || height <= 0) return null
        val size = "$width × $height"
        if (!megapixels) return size
        val mp = width.toLong() * height / 1_000_000.0
        return if (mp < 0.1) size else "$size · ${String.format(locale, "%.1f", mp)} MP"
    }

    /** "Google Pixel 8", without repeating the make when the model already includes it. */
    fun camera(make: String?, model: String?): String? {
        val m = make?.trim().orEmpty()
        val mo = model?.trim().orEmpty()
        return when {
            mo.isEmpty() -> m.ifEmpty { null }
            m.isEmpty() || mo.startsWith(m, ignoreCase = true) -> mo
            else -> "${m.replaceFirstChar { it.titlecase(Locale.ROOT) }} $mo"
        }
    }

    /**
     * "f/1.8 · 1/120s · ISO 100 · 26mm", leaving out whatever the camera didn't record.
     * Null when there's nothing at all.
     */
    fun exposure(fNumber: Double?, exposureSeconds: Double?, iso: Int?, focalMm: Double?, locale: Locale = Locale.getDefault()): String? {
        val parts = listOfNotNull(
            fNumber?.takeIf { it > 0 }?.let { "f/" + String.format(locale, "%.1f", it) },
            exposureSeconds?.takeIf { it > 0 }?.let { shutter(it, locale) },
            iso?.takeIf { it > 0 }?.let { "ISO $it" },
            focalMm?.takeIf { it > 0 }?.let { trimmed(it, locale) + "mm" },
        )
        return parts.takeIf { it.isNotEmpty() }?.joinToString(" · ")
    }

    /** "1/120s" for fast shutters, "0.5s" or "2s" for slow ones. */
    fun shutter(seconds: Double, locale: Locale = Locale.getDefault()): String =
        if (seconds < 0.5) "1/${(1 / seconds).roundToLong()}s" else trimmed(seconds, locale) + "s"

    /** "51.5074° N, 0.1278° W". */
    fun coordinates(lat: Double, lng: Double, locale: Locale = Locale.getDefault()): String {
        val ns = if (lat >= 0) "N" else "S"
        val ew = if (lng >= 0) "E" else "W"
        return String.format(locale, "%.4f° %s, %.4f° %s", abs(lat), ns, abs(lng), ew)
    }

    /**
     * Location as videos store it (ISO 6709), e.g. "+51.5074-000.1278/" or "+51.5074-000.1278+012.3/".
     * Returns latitude and longitude, or null if it doesn't parse.
     */
    fun parseIso6709(value: String?): Pair<Double, Double>? {
        val match = value?.let { ISO_6709.find(it.trim()) } ?: return null
        val lat = match.groupValues[1].toDoubleOrNull() ?: return null
        val lng = match.groupValues[2].toDoubleOrNull() ?: return null
        if (abs(lat) > 90 || abs(lng) > 180 || (lat == 0.0 && lng == 0.0)) return null
        return lat to lng
    }

    private val ISO_6709 = Regex("""^([+-]\d+(?:\.\d+)?)([+-]\d+(?:\.\d+)?)""")

    /** Up to one decimal, dropping a trailing ".0": 26.0 -> "26", 6.86 -> "6.9". */
    private fun trimmed(value: Double, locale: Locale): String {
        val rounded = (value * 10).roundToLong()
        return if (rounded % 10 == 0L) (rounded / 10).toString() else String.format(locale, "%.1f", rounded / 10.0)
    }
}
