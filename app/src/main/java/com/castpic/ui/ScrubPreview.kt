package com.castpic.ui

import android.content.Context
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.util.Log
import android.util.LruCache
import androidx.annotation.OptIn
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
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
 * A muted second player that only ever seeks, drawing the scrub preview straight into the card.
 *
 * ExoPlayer's scrubbing mode keeps one decoder running and carries on from where it is, where
 * MediaMetadataRetriever started a decoder and decoded from the last keyframe for every frame,
 * which on a video with sparse keyframes (WhatsApp: one every 10s) was slow and laggy.
 * Reads the file on the phone, so it works while casting too. Audio is switched off entirely.
 *
 * The player only exists while scrubbing (created on the first seek, released a little after the
 * last), so it doesn't hold a second hardware decoder that the main player may need.
 */
@OptIn(UnstableApi::class)
class ScrubPlayer(private val context: Context, private val uri: Uri) : Player.Listener {
    var player by mutableStateOf<ExoPlayer?>(null)
        private set

    /** The device couldn't run a second decoder (or this video); fall back to [FrameGrabber]. */
    var failed by mutableStateOf(false)
        private set

    private fun create(): ExoPlayer = ExoPlayer.Builder(context).build().also {
        it.addListener(this)
        it.trackSelectionParameters = it.trackSelectionParameters.buildUpon()
            .setTrackTypeDisabled(C.TRACK_TYPE_AUDIO, true)
            .build()
        it.volume = 0f
        it.setScrubbingModeEnabled(true)
        it.setMediaItem(MediaItem.fromUri(uri))
        it.playWhenReady = false
        it.prepare()
        player = it
    }

    override fun onPlayerError(error: PlaybackException) {
        Log.w("ScrubPlayer", "Preview player failed; using single frames", error)
        failed = true
        release()
    }

    fun seekTo(positionMs: Long) {
        if (!failed) (player ?: create()).seekTo(positionMs)
    }

    /** Frees the decoder. The next [seekTo] starts a new player. */
    fun release() {
        val p = player ?: return
        player = null
        p.removeListener(this)
        p.release()
    }
}

@Composable
fun rememberScrubPlayer(uri: Uri): ScrubPlayer {
    val context = LocalContext.current.applicationContext
    val scrubber = remember(uri) { ScrubPlayer(context, uri) }
    DisposableEffect(scrubber) { onDispose { scrubber.release() } }
    return scrubber
}

/**
 * Fallback for [ScrubPlayer]: single frames from the video file on the phone. Works while casting too,
 * as the phone still has the file.
 *
 * Frames are exact (OPTION_CLOSEST), not the nearest keyframe: WhatsApp videos can have a
 * keyframe only every 10s, so keyframes alone left the preview stuck on the first and last
 * frame. An exact frame costs decoding forward from the keyframe before it, so [prefetch]
 * fills in an even spread up front and [nearestCached] covers the gap while one decodes.
 *
 * One retriever per video, opened on first use and reused. Calls run one at a time on its own
 * thread; a caller that's cancelled while waiting never runs.
 */
class FrameGrabber(private val context: Context, private val uri: Uri) {
    private val executor = Executors.newSingleThreadExecutor()
    private val dispatcher = executor.asCoroutineDispatcher()
    private val cache = object : LruCache<Long, ImageBitmap>(CACHE_BYTES) {
        override fun sizeOf(key: Long, value: ImageBitmap) = value.width * value.height * 4
    }

    // Only touched on the executor's thread.
    private var retriever: MediaMetadataRetriever? = null
    private var unusable = false
    @Volatile private var released = false

    /** The frame at [positionMs], fitted within [maxWidth] x [maxHeight] px. */
    suspend fun frameAt(positionMs: Long, maxWidth: Int, maxHeight: Int): ImageBitmap? {
        cache.get(positionMs)?.let { return it }
        return withContext(dispatcher) {
            if (released || unusable) return@withContext null
            cache.get(positionMs)?.let { return@withContext it }
            try {
                val r = retriever ?: MediaMetadataRetriever().also {
                    it.setDataSource(context, uri)
                    retriever = it
                }
                r.getScaledFrameAtTime(positionMs * 1000, MediaMetadataRetriever.OPTION_CLOSEST, maxWidth, maxHeight)
                    ?.asImageBitmap()
                    ?.also { cache.put(positionMs, it) }
            } catch (e: Exception) {
                Log.w("FrameGrabber", "No preview frames for $uri", e)
                unusable = true
                null
            }
        }
    }

    /** The already-decoded frame closest to [positionMs], to show while the exact one decodes. */
    fun nearestCached(positionMs: Long): Pair<Long, ImageBitmap>? =
        cache.snapshot().minByOrNull { (ms, _) -> kotlin.math.abs(ms - positionMs) }?.toPair()

    /** Decodes [PREFETCH_COUNT] frames spread across the video, coarsest spacing first. */
    suspend fun prefetch(durationMs: Long, maxWidth: Int, maxHeight: Int) {
        for (fraction in prefetchOrder(PREFETCH_COUNT)) {
            if (released) return
            frameAt(previewBucketMs((fraction * durationMs).toLong(), durationMs), maxWidth, maxHeight)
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

    private companion object {
        const val PREFETCH_COUNT = 32
        const val CACHE_BYTES = 24 * 1024 * 1024
    }
}

/**
 * Fractions 0..1 at [count] even steps, ordered so each pass halves the gaps: 0, 1, 1/2, 1/4,
 * 3/4, ... A scrub soon after opening finds a frame near anywhere.
 */
fun prefetchOrder(count: Int): List<Float> {
    if (count < 2) return listOf(0f)
    val steps = count - 1
    val order = mutableListOf(0, steps)
    val seen = order.toMutableSet()
    var stride = steps
    while (stride > 1) {
        val half = stride / 2
        var i = half
        while (i < steps) {
            if (seen.add(i)) order += i
            i += stride
        }
        stride = half
    }
    (0..steps).filter { seen.add(it) }.forEach { order += it }
    return order.map { it.toFloat() / steps }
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
@OptIn(UnstableApi::class)
@Composable
fun ScrubPreviewCard(player: Player?, frame: ImageBitmap?, positionMs: Long, aspectRatio: Float, modifier: Modifier = Modifier) {
    val shape = RoundedCornerShape(10.dp)
    Column(modifier, horizontalAlignment = Alignment.CenterHorizontally) {
        Box(
            Modifier
                .size(previewSize(aspectRatio))
                .clip(shape)
                .background(Color.Black)
                .border(1.dp, Color.White.copy(alpha = 0.25f), shape),
        ) {
            if (player != null) {
                // TextureView, as a SurfaceView ignores the card's clip and fade.
                PlayerSurface(player = player, surfaceType = SURFACE_TYPE_TEXTURE_VIEW, modifier = Modifier.matchParentSize())
            } else if (frame != null) {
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
