package com.castpic.ui

import com.castpic.gallery.Photo
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale

/** Grid rows: month headers interleaved with photos. */
sealed interface GridEntry {
    val label: String

    data class Header(override val label: String) : GridEntry
    data class Item(val photo: Photo, override val label: String) : GridEntry
}

/**
 * The photos currently shown (after album filtering) and the grid rows built from them,
 * kept together so the grid and the viewer always agree on the list.
 *
 * [loaded] is false only for the placeholder before the first query. It travels with the rows
 * rather than as separate state so the screen never sees "loaded, but no rows yet" and flashes
 * the empty state.
 */
class GalleryEntries private constructor(
    val loaded: Boolean,
    val photos: List<Photo>,
    val entries: List<GridEntry>,
    private val entryIndexByPhotoId: Map<Long, Int>,
) {
    fun entryIndexOf(photoId: Long): Int? = entryIndexByPhotoId[photoId]

    companion object {
        val EMPTY = GalleryEntries(false, emptyList(), emptyList(), emptyMap())

        /** Runs off the main thread: ~8,000 photos. Labels are formatted once per month. */
        fun build(photos: List<Photo>): GalleryEntries {
            val format = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
            val calendar = Calendar.getInstance()
            val entries = ArrayList<GridEntry>(photos.size + 64)
            val byId = HashMap<Long, Int>(photos.size * 2)
            var lastMonth = Int.MIN_VALUE
            var label = ""
            for (photo in photos) {
                calendar.timeInMillis = photo.takenAtMillis
                val month = calendar.get(Calendar.YEAR) * 12 + calendar.get(Calendar.MONTH)
                if (month != lastMonth) {
                    label = format.format(Date(photo.takenAtMillis))
                    entries += GridEntry.Header(label)
                    lastMonth = month
                }
                byId[photo.id] = entries.size
                entries += GridEntry.Item(photo, label)
            }
            return GalleryEntries(true, photos, entries, byId)
        }
    }
}
