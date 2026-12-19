package com.castpic.gallery

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A gallery item: a photo, or a video when [isVideo]. */
data class Photo(
    val id: Long,
    val uri: Uri,
    val takenAtMillis: Long,
    val album: String,
    /** Display size with rotation applied; 0 when MediaStore doesn't know. */
    val width: Int,
    val height: Int,
    val isVideo: Boolean = false,
    /** Length of a video; 0 for photos. */
    val durationMs: Long = 0,
) {
    val aspectRatio: Float get() = if (width > 0 && height > 0) width.toFloat() / height else 4f / 3f

    /**
     * Shared or opened from another app rather than found in MediaStore. These have negative ids
     * ([ExternalIds]) and no system thumbnail, and can't be deleted or looked up in MediaStore.
     */
    val isExternal: Boolean get() = id < 0
}

class MediaStoreRepository(context: Context) {

    private val resolver = context.applicationContext.contentResolver

    /** Number of photos and videos the app can see. Cheap; used to spot deletions. */
    fun countPhotos(): Int = count(IMAGES) + count(VIDEOS)

    /** All photos and videos the app can see, newest first. */
    suspend fun loadPhotos(): List<Photo> = withContext(Dispatchers.IO) {
        (query(IMAGES, video = false) + query(VIDEOS, video = true)).sortedByDescending { it.takenAtMillis }
    }

    private fun count(collection: Uri): Int =
        resolver.query(collection, arrayOf(MediaStore.MediaColumns._ID), null, null, null)?.use { it.count } ?: 0

    private fun query(collection: Uri, video: Boolean): List<Photo> {
        // Videos only gained an orientation column in Android 10. Before that, MediaStore's
        // width/height for videos may be unrotated; the player corrects the shape once it starts.
        val hasOrientation = !video || Build.VERSION.SDK_INT >= 29
        val projection = buildList {
            add(MediaStore.MediaColumns._ID)
            add(MediaStore.Images.Media.DATE_TAKEN)
            add(MediaStore.MediaColumns.DATE_ADDED)
            add(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            add(MediaStore.MediaColumns.WIDTH)
            add(MediaStore.MediaColumns.HEIGHT)
            if (hasOrientation) add(ORIENTATION)
            if (video) add(MediaStore.Video.Media.DURATION)
        }.toTypedArray()
        val photos = ArrayList<Photo>()
        resolver.query(collection, projection, null, null, null)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns._ID)
            val takenCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
            val addedCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.DATE_ADDED)
            val bucketCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            val widthCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.WIDTH)
            val heightCol = c.getColumnIndexOrThrow(MediaStore.MediaColumns.HEIGHT)
            val orientationCol = if (hasOrientation) c.getColumnIndexOrThrow(ORIENTATION) else -1
            val durationCol = if (video) c.getColumnIndexOrThrow(MediaStore.Video.Media.DURATION) else -1
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val taken = c.getLong(takenCol).takeIf { it > 0 } ?: (c.getLong(addedCol) * 1000)
                val rotated = orientationCol >= 0 && c.getInt(orientationCol) % 180 != 0
                val w = c.getInt(widthCol)
                val h = c.getInt(heightCol)
                photos += Photo(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    takenAtMillis = taken,
                    album = c.getString(bucketCol) ?: "Other",
                    width = if (rotated) h else w,
                    height = if (rotated) w else h,
                    isVideo = video,
                    durationMs = if (durationCol >= 0) c.getLong(durationCol) else 0,
                )
            }
        }
        return photos
    }

    private companion object {
        val IMAGES: Uri = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val VIDEOS: Uri = MediaStore.Video.Media.EXTERNAL_CONTENT_URI
        // Same column name for images and (from Android 10) videos.
        const val ORIENTATION = MediaStore.Images.Media.ORIENTATION
    }
}
