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
)

class MediaStoreRepository(context: Context) {

    private val resolver = context.applicationContext.contentResolver

    /** All images the app can see, newest first. */
    suspend fun loadPhotos(): List<Photo> = withContext(Dispatchers.IO) {
        val collection = MediaStore.Images.Media.EXTERNAL_CONTENT_URI
        val projection = arrayOf(
            MediaStore.Images.Media._ID,
            MediaStore.Images.Media.DATE_TAKEN,
            MediaStore.Images.Media.DATE_ADDED,
            MediaStore.Images.Media.BUCKET_DISPLAY_NAME,
        )
        val photos = ArrayList<Photo>()
        resolver.query(collection, projection, null, null, null)?.use { c ->
            val idCol = c.getColumnIndexOrThrow(MediaStore.Images.Media._ID)
            val takenCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_TAKEN)
            val addedCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.DATE_ADDED)
            val bucketCol = c.getColumnIndexOrThrow(MediaStore.Images.Media.BUCKET_DISPLAY_NAME)
            while (c.moveToNext()) {
                val id = c.getLong(idCol)
                val taken = c.getLong(takenCol).takeIf { it > 0 } ?: (c.getLong(addedCol) * 1000)
                photos += Photo(
                    id = id,
                    uri = ContentUris.withAppendedId(collection, id),
                    takenAtMillis = taken,
                    album = c.getString(bucketCol) ?: "Other",
                )
            }
        }
        photos.sortByDescending { it.takenAtMillis }
        photos
    }
}
