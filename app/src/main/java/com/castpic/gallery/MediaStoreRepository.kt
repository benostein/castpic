package com.castpic.gallery

import android.content.ContentUris
import android.content.Context
import android.net.Uri
import android.provider.MediaStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class Photo(
    val id: Long,
    val uri: Uri,
    val takenAtMillis: Long,
    val album: String,
    /** Display size with EXIF rotation applied; 0 when MediaStore doesn't know. */
    val width: Int,
    val height: Int,
) {
    val aspectRatio: Float get() = if (width > 0 && height > 0) width.toFloat() / height else 4f / 3f
}

class MediaStoreRepository(context: Context) {

    private val resolver = context.applicationContext.contentResolver

    /** Number of images the app can see. Cheap; used to spot deletions. */
    fun countPhotos(): Int =
        resolver.query(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, arrayOf(MediaStore.Images.Media._ID), null, null, null)
            ?.use { it.count } ?: 0

    /** All images the app can see, newest first. */
    suspend fun loadPhotos(): List<Photo> = withContext(Dispatchers.IO) {
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
            MediaStore.Images.Media.WIDTH,
            MediaStore.Images.Media.HEIGHT,
            MediaStore.Images.Media.ORIENTATION,
        )
        val photos = ArrayList<Photo>()
        resolver.query(collection, projection, null, null, null)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val takenCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
            val addedCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            val bucketCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            val widthCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.WIDTH)
            val heightCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.HEIGHT)
            val orientationCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.ORIENTATION)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val taken = c.getLong(takenCol).takeIf { it > 0 } ?: (c.getLong(addedCol) * 1000)
                val rotated = c.getInt(orientationCol) % 180 != 0
                val w = c.getInt(widthCol)
                val h = c.getInt(heightCol)
                photos += Photo(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    takenAtMillis = taken,
                    album = c.getString(bucketCol) ?: "Other",
                    width = if (rotated) h else w,
                    height = if (rotated) w else h,
                )
            }
        }
        photos.sortByDescending { it.takenAtMillis }
        photos
    }
}
