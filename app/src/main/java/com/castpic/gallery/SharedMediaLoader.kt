package com.castpic.gallery

import android.content.ContentResolver
import android.content.Context
import android.content.Intent
import android.graphics.BitmapFactory
import android.media.ExifInterface
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import android.util.Log
import android.webkit.MimeTypeMap
import androidx.core.content.IntentCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Photos and videos handed to the app by another app: a share, or "Open with". */
class SharedMedia(
    /** Content URIs, in the order they were shared. */
    val uris: List<Uri>,
    /** The intent's MIME type, a fallback for providers that don't report one. */
    val type: String?,
) {
    companion object {
        /** What a share or view intent points at, or null if it isn't one. */
        fun from(intent: Intent): SharedMedia? {
            val uris = when (intent.action) {
                Intent.ACTION_SEND ->
                    listOfNotNull(IntentCompat.getParcelableExtra(intent, Intent.EXTRA_STREAM, Uri::class.java))
                Intent.ACTION_SEND_MULTIPLE ->
                    IntentCompat.getParcelableArrayListExtra(intent, Intent.EXTRA_STREAM, Uri::class.java).orEmpty()
                Intent.ACTION_VIEW -> listOfNotNull(intent.data)
                else -> return null
            }.ifEmpty {
                // Some apps only fill in ClipData (which is also what carries the read grant).
                val clip = intent.clipData ?: return@ifEmpty emptyList()
                (0 until clip.itemCount).mapNotNull { clip.getItemAt(it).uri }
            }
            return SharedMedia(uris.filter { it.scheme == ContentResolver.SCHEME_CONTENT }.distinct(), intent.type)
        }
    }
}

/**
 * Builds [Photo]s from arbitrary content URIs, which are often not in MediaStore (cloud photos,
 * messaging apps' FileProviders). Reads type, size and rotation from the content itself.
 */
class SharedMediaLoader(context: Context) {

    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver

    /** The shared items that are photos or videos and could be read; others are skipped. */
    suspend fun load(shared: SharedMedia): List<Photo> = withContext(Dispatchers.IO) {
        shared.uris.mapNotNull { uri ->
            try {
                load(uri, shared.type)
            } catch (e: Exception) {
                // Typically a SecurityException once the grant is gone, or an unreadable file.
                Log.w(TAG, "Couldn't read shared $uri", e)
                null
            }
        }
    }

    private fun load(uri: Uri, intentType: String?): Photo? {
        val kind = mediaKind(resolver.getType(uri), intentType, guessType(uri)) ?: return null
        val id = ExternalIds.next()
        val now = System.currentTimeMillis()
        return if (kind == MediaKind.Video) {
            val retriever = MediaMetadataRetriever()
            try {
                retriever.setDataSource(appContext, uri)
                fun meta(key: Int) = retriever.extractMetadata(key)?.toLongOrNull() ?: 0
                val (w, h) = displaySize(
                    meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH).toInt(),
                    meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT).toInt(),
                    meta(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION).toInt(),
                )
                Photo(id, uri, now, ALBUM, w, h, isVideo = true, durationMs = meta(MediaMetadataRetriever.METADATA_KEY_DURATION))
            } finally {
                retriever.release()
            }
        } else {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            // decodeStream returns null when only reading bounds, so check the stream, not that.
            val stream = resolver.openInputStream(uri) ?: error("No content")
            stream.use { BitmapFactory.decodeStream(it, null, bounds) }
            if (bounds.outWidth <= 0) error("Not a decodable image")
            val (w, h) = displaySize(bounds.outWidth.coerceAtLeast(0), bounds.outHeight.coerceAtLeast(0), exifRotation(uri))
            Photo(id, uri, now, ALBUM, w, h)
        }
    }

    private fun exifRotation(uri: Uri): Int = runCatching {
        resolver.openInputStream(uri)?.use { stream ->
            when (ExifInterface(stream).getAttributeInt(ExifInterface.TAG_ORIENTATION, ExifInterface.ORIENTATION_NORMAL)) {
                ExifInterface.ORIENTATION_ROTATE_90, ExifInterface.ORIENTATION_TRANSPOSE -> 90
                ExifInterface.ORIENTATION_ROTATE_270, ExifInterface.ORIENTATION_TRANSVERSE -> 270
                else -> 0
            }
        }
    }.getOrNull() ?: 0

    /** MIME type from the file's name, for providers that only say application/octet-stream. */
    private fun guessType(uri: Uri): String? {
        val name = runCatching {
            resolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull() ?: uri.lastPathSegment ?: return null
        val extension = name.substringAfterLast('.', "").lowercase().ifEmpty { return null }
        return MimeTypeMap.getSingleton().getMimeTypeFromExtension(extension)
    }

    private companion object {
        const val TAG = "SharedMediaLoader"
        const val ALBUM = "Shared"
    }
}
