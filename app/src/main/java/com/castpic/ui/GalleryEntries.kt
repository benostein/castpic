package com.castpic.ui

import com.castpic.gallery.Photo
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Grid rows: month headers interleaved with photos. */
sealed interface GridEntry {
    val label: String

    data class Header(override val label: String) : GridEntry
    data class Item(val photoIndex: Int, val photo: Photo, override val label: String) : GridEntry
}

class GalleryEntries(val entries: List<GridEntry>, private val entryIndexByPhotoId: Map<Long, Int>) {
    fun entryIndexOf(photoId: Long): Int? = entryIndexByPhotoId[photoId]

    companion object {
        fun build(photos: List<Photo>): GalleryEntries {
            val format = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
            val entries = ArrayList<GridEntry>(photos.size + 32)
            val byId = HashMap<Long, Int>(photos.size)
            var last: String? = null
            photos.forEachIndexed { index, photo ->
                val label = format.format(Date(photo.takenAtMillis))
                if (label != last) {
                    entries += GridEntry.Header(label)
                    last = label
                }
                byId[photo.id] = entries.size
                entries += GridEntry.Item(index, photo, label)
            }
            return GalleryEntries(entries, byId)
        }
    }
}
