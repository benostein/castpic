package com.castpic.gallery

import java.util.concurrent.atomic.AtomicLong

// Pure helpers for items shared into the app, kept free of Android so they can be unit tested.

enum class MediaKind { Image, Video }

/**
 * Image or video, from the first of [mimeTypes] that says which (the provider's own type first,
 * then the share's, then a guess from the file name). Null if none do, e.g. a shared PDF.
 */
fun mediaKind(vararg mimeTypes: String?): MediaKind? = mimeTypes.firstNotNullOfOrNull { mime ->
    val type = mime?.trim()?.lowercase() ?: return@firstNotNullOfOrNull null
    when {
        type.startsWith("image/") -> MediaKind.Image
        type.startsWith("video/") -> MediaKind.Video
        else -> null
    }
}

/**
 * Ids for external items. MediaStore ids are never negative, so these can't clash with them in
 * grid keys, cache keys or the Cast protocol. Process-wide and never reused, so the photo
 * server's and Coil's caches (keyed by id) can't serve a previous share's image.
 */
object ExternalIds {
    private val next = AtomicLong(-1)

    fun next(): Long = next.getAndDecrement()
}

/** Width and height as displayed, given the stored size and a clockwise rotation in degrees. */
fun displaySize(width: Int, height: Int, rotationDegrees: Int): Pair<Int, Int> =
    if (((rotationDegrees % 360) + 360) % 180 == 90) height to width else width to height
