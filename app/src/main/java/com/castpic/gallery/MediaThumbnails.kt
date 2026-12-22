package com.castpic.gallery

import android.net.Uri
import android.os.Build
import android.util.Size
import androidx.annotation.RequiresApi
import coil3.ImageLoader
import coil3.asImage
import coil3.decode.DataSource
import coil3.fetch.FetchResult
import coil3.fetch.Fetcher
import coil3.fetch.ImageFetchResult
import coil3.key.Keyer
import coil3.request.Options
import coil3.toCoilUri

/**
 * Grid thumbnail for a gallery photo. Loaded through [ContentResolver.loadThumbnail], which
 * reuses the system's cached thumbnails instead of decoding the full photo, so a fast
 * scroll through thousands of photos fills in quickly.
 */
data class MediaThumb(val id: Long, val uri: Uri)

/** Fixed size so every cell shares one cache entry per photo. Cells are ~360px on a Pixel 7 Pro. */
private const val THUMB_PX = 384

class MediaThumbFetcher(private val data: MediaThumb, private val options: Options) : Fetcher {
    @RequiresApi(Build.VERSION_CODES.Q)
    override suspend fun fetch(): FetchResult {
        val bitmap = options.context.contentResolver.loadThumbnail(data.uri, Size(THUMB_PX, THUMB_PX), null)
        return ImageFetchResult(image = bitmap.asImage(), isSampled = true, dataSource = DataSource.DISK)
    }

    class Factory : Fetcher.Factory<MediaThumb> {
        override fun create(data: MediaThumb, options: Options, imageLoader: ImageLoader): Fetcher? =
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                MediaThumbFetcher(data, options)
            } else {
                // No loadThumbnail on Android 9: let Coil decode the file itself, sized to the cell.
                imageLoader.components.newFetcher(data.uri.toCoilUri(), options, imageLoader)?.first
            }
    }
}

class MediaThumbKeyer : Keyer<MediaThumb> {
    override fun key(data: MediaThumb, options: Options) = thumbKey(data.id)
}

/** Memory-cache key for a grid thumbnail, also used as the placeholder when opening a photo. */
fun thumbKey(photoId: Long) = "thumb:$photoId"
