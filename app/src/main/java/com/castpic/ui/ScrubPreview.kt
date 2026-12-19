package com.castpic.ui

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.asCoroutineDispatcher
import kotlinx.coroutines.withContext
import java.util.concurrent.Executors

/**
 * Small frames from a video file on the phone, for the scrub preview. Works while casting too,
 * as the phone still has the file.
 *
 * One retriever per video, opened on first use and reused. Calls run one at a time on its own
 * thread; a caller that's cancelled while waiting (a newer position came in) never runs.
 */
class FrameGrabber(private val context: Context, private val uri: Uri) {
    private val executor = Executors.newSingleThreadExecutor()
    private val dispatcher = executor.asCoroutineDispatcher()
    private val cache = LruCache<Long, ImageBitmap>(48)

    // Only touched on the executor's thread.
    private var retriever: MediaMetadataRetriever? = null
    private var unusable = false
    @Volatile private var released = false

    /** Frame nearest a keyframe at or around [positionMs], fitted within [maxWidth] x [maxHeight] px. */
    suspend fun frameAt(positionMs: Long, maxWidth: Int, maxHeight: Int): ImageBitmap? {
        cache.get(positionMs)?.let { return it }
        return withContext(dispatcher) {
            if (released || unusable) return@withContext null
            try {
                val r = retriever ?: MediaMetadataRetriever().also {
                    it.setDataSource(context, uri)
                    retriever = it
                }
                r.getScaledFrameAtTime(positionMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, maxWidth, maxHeight)
                    ?.asImageBitmap()
                    ?.also { cache.put(positionMs, it) }
            } catch (e: Exception) {
                Log.w("FrameGrabber", "No preview frames for $uri", e)
                unusable = true
                null
            }
        }
    }

    fun release() {
        released = true
        // Queued behind any frame in progress, so the retriever isn't freed mid-call.
        executor.execute {
            retriever?.release()
            retriever = null
        }
        executor.shutdown()
        cache.evictAll()
    }
}

@Composable
fun rememberFrameGrabber(uri: Uri): FrameGrabber {
    val context = LocalContext.current.applicationContext
    val grabber = remember(uri) { FrameGrabber(context, uri) }
    DisposableEffect(grabber) { onDispose { grabber.release() } }
    return grabber
}

/**
 * Scrub positions rounded so nearby drags share a frame: about 200 steps across the video,
 * between 0.1s and 1s apart. Keyframes are usually further apart than that anyway.
 */
fun previewBucketMs(positionMs: Long, durationMs: Long): Long {
    val step = (durationMs / 200).coerceIn(100, 1000)
    return (positionMs + step / 2) / step * step
}

/** Size of the preview frame: 160dp wide, or for portrait videos 180dp tall. */
fun previewSize(aspectRatio: Float): DpSize {
    val a = aspectRatio.coerceIn(0.4f, 2.5f)
    return if (a >= 1f) DpSize(160.dp, 160.dp / a) else DpSize(180.dp * a, 180.dp)
}

/** The frame and its timestamp, shown above the scrubber's thumb while dragging. */
@Composable
fun ScrubPreviewCard(frame: ImageBitmap?, positionMs: Long, aspectRatio: Float, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(10.dp)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(previewSize(aspectRatio))
                .clip(shape)
                .background(Color.Black)
                .border(1.dp, Color.White.copy(alpha = 0.25f), shape),
        ) {
            if (frame != null) {
                Image(frame, contentDescription = null, contentScale = ContentScale.Crop, modifier = Modifier.matchParentSize())
            }
        }
        Text(
            formatDuration(positionMs),
            style = MaterialTheme.typography.labelMedium,
            color = Color.White,
            modifier = Modifier
                .padding(top = 6.dp)
                .background(Color.Black.copy(alpha = 0.6f), RoundedCornerShape(50))
                .padding(horizontal = 8.dp, vertical = 2.dp),
        )
    }
}
