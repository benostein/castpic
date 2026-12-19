package com.castpic.cast

import android.content.Context
import android.media.MediaExtractor
import android.media.MediaFormat
import android.os.Handler
import android.os.Looper
import android.util.Log
import androidx.annotation.OptIn
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.effect.Presentation
import androidx.media3.transformer.Composition
import androidx.media3.transformer.EditedMediaItem
import androidx.media3.transformer.EditedMediaItemSequence
import androidx.media3.transformer.Effects
import androidx.media3.transformer.ExportException
import androidx.media3.transformer.ExportResult
import androidx.media3.transformer.ProgressHolder
import androidx.media3.transformer.Transformer
import com.castpic.gallery.Photo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.coroutines.resume

/**
 * Converts videos the TV can't decode (HEVC from Pixel cameras, on older Chromecasts) into
 * H.264 MP4 the TV can: at most 1080p, HDR tone-mapped to SDR. Uses the phone's hardware
 * encoder via Media3 Transformer. Results are cached, so each video converts only once.
 */
@OptIn(UnstableApi::class)
class TvTranscoder(context: Context, private val inUse: () -> Set<File> = { emptySet() }) {

    private val app = context.applicationContext
    private val dir = File(app.cacheDir, "tv-video")

    /** MIME type of the video's video track, e.g. "video/hevc", or null if it can't be read. */
    suspend fun videoMime(item: Photo): String? = withContext(Dispatchers.IO) {
        val extractor = MediaExtractor()
        try {
            extractor.setDataSource(app, item.uri, null)
            (0 until extractor.trackCount)
                .mapNotNull { extractor.getTrackFormat(it).getString(MediaFormat.KEY_MIME) }
                .firstOrNull { it.startsWith("video/") }
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't read video track of ${item.uri}", e)
            null
        } finally {
            extractor.release()
        }
    }

    /** A converted copy from earlier, if there is one. */
    suspend fun cached(item: Photo): File? = withContext(Dispatchers.IO) {
        outputFor(item)?.takeIf { it.exists() }?.also { it.setLastModified(System.currentTimeMillis()) }
    }

    /**
     * Converts [item], calling [onProgress] (0 to 1, on the main thread) as it goes.
     * Returns the converted file, or null if it failed. Cancelling stops the conversion.
     */
    suspend fun convert(item: Photo, onProgress: (Float) -> Unit): File? {
        val out = withContext(Dispatchers.IO) { outputFor(item)?.also { dir.mkdirs() } } ?: return null
        if (out.exists()) return out
        // Written beside the result and renamed when complete, so a half-done file is never served.
        val part = File(dir, out.nameWithoutExtension + PART_SUFFIX)
        try {
            val ok = withContext(Dispatchers.Main) { export(item, part, onProgress) }
            return withContext(Dispatchers.IO) {
                if (!ok || !part.renameTo(out)) return@withContext null
                evictOldest(keep = inUse() + out)
                out.takeIf { it.exists() }
            }
        } finally {
            // Also runs when cancelled, so abandoned conversions don't pile up.
            withContext(NonCancellable + Dispatchers.IO) { part.delete() }
        }
    }

    /** Runs on the main thread: Transformer wants a Looper thread and calls back on it. */
    private suspend fun export(item: Photo, output: File, onProgress: (Float) -> Unit): Boolean = coroutineScope {
        val transformer = Transformer.Builder(app)
            .setVideoMimeType(MimeTypes.VIDEO_H264)
            .build()
        val ticker = launch {
            val holder = ProgressHolder()
            while (true) {
                delay(PROGRESS_INTERVAL_MS)
                if (transformer.getProgress(holder) == Transformer.PROGRESS_STATE_AVAILABLE) onProgress(holder.progress / 100f)
            }
        }
        try {
            suspendCancellableCoroutine { cont ->
                transformer.addListener(object : Transformer.Listener {
                    override fun onCompleted(composition: Composition, exportResult: ExportResult) {
                        if (cont.isActive) cont.resume(true)
                    }

                    override fun onError(composition: Composition, exportResult: ExportResult, exportException: ExportException) {
                        Log.w(TAG, "Couldn't convert ${item.uri}", exportException)
                        if (cont.isActive) cont.resume(false)
                    }
                })
                // Transformer must be cancelled on the thread it was started on.
                cont.invokeOnCancellation { mainHandler.post { transformer.cancel() } }
                transformer.start(composition(item), output.path)
            }
        } finally {
            ticker.cancel()
        }
    }

    private fun composition(item: Photo): Composition {
        // Older Chromecasts top out at 1080p, and a smaller file converts and streams faster.
        val effects = if (minOf(item.width, item.height) > MAX_SHORT_SIDE) {
            Effects(emptyList(), listOf(Presentation.createForShortSide(MAX_SHORT_SIDE)))
        } else {
            Effects.EMPTY
        }
        val edited = EditedMediaItem.Builder(MediaItem.fromUri(item.uri)).setEffects(effects).build()
        return Composition.Builder(EditedMediaItemSequence.Builder(edited).build())
            // HDR video (common from recent phones) would look washed out on an SDR-only TV.
            .setHdrMode(Composition.HDR_MODE_TONE_MAP_HDR_TO_SDR_USING_OPEN_GL)
            .build()
    }

    /** Named by the source's URI and size, so an edited video converts again. Null if unreadable. */
    private fun outputFor(item: Photo): File? {
        val length = try {
            app.contentResolver.openAssetFileDescriptor(item.uri, "r")?.use { afd ->
                afd.length.takeIf { it >= 0 } ?: afd.parcelFileDescriptor.statSize
            }
        } catch (e: Exception) {
            null
        } ?: return null
        val key = Integer.toHexString(item.uri.toString().hashCode()) + "-" + length
        return File(dir, "$key.mp4")
    }

    /**
     * Keeps the cache under [MAX_CACHE_BYTES], dropping the least recently used first. Files in
     * [keep] (just converted, or still being served) count towards the total but stay.
     * Leftover partial files from conversions that never finished are removed.
     */
    private fun evictOldest(keep: Set<File>) {
        val all = dir.listFiles() ?: return
        val stale = System.currentTimeMillis() - STALE_PART_MS
        all.filter { it.name.endsWith(PART_SUFFIX) && it.lastModified() < stale }.forEach { it.delete() }
        val files = all.filter { it.name.endsWith(".mp4") && !it.name.endsWith(PART_SUFFIX) }
        var total = files.filter { it in keep }.sumOf { it.length() }
        for (f in files.filterNot { it in keep }.sortedByDescending { it.lastModified() }) {
            total += f.length()
            if (total > MAX_CACHE_BYTES) f.delete()
        }
    }

    private companion object {
        const val TAG = "TvTranscoder"
        const val MAX_SHORT_SIDE = 1080
        const val PROGRESS_INTERVAL_MS = 250L
        const val MAX_CACHE_BYTES = 1L shl 30 // 1GB
        const val PART_SUFFIX = ".part.mp4"
        /** A partial file this old belongs to a conversion that was killed with the app. */
        const val STALE_PART_MS = 60 * 60 * 1000L
        val mainHandler = Handler(Looper.getMainLooper())
    }
}
