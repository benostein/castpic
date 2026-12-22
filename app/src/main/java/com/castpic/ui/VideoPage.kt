package com.castpic.ui

import android.content.Context
import android.net.Uri
import android.os.SystemClock
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameMillis
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.VideoSize
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.ui.compose.PlayerSurface
import androidx.media3.ui.compose.SURFACE_TYPE_TEXTURE_VIEW
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.castpic.R
import com.castpic.cast.CastController
import com.castpic.cast.RemoteVideo
import com.castpic.gallery.Photo
import kotlinx.coroutines.delay
import kotlin.math.abs
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.conflate
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.map
import kotlin.math.roundToInt
import me.saket.telephoto.ExperimentalTelephotoApi
import me.saket.telephoto.flick.FlickToDismiss
import me.saket.telephoto.flick.FlickToDismissState

/**
 * A video in the viewer. Plays on the phone, or while casting, shows a still frame and
 * drives playback on the TV with the same controls. Only the settled page plays.
 *
 * @param poster still frame shown until playback starts (and while casting).
 */
@androidx.annotation.OptIn(UnstableApi::class)
@OptIn(ExperimentalTelephotoApi::class)
@Composable
fun VideoPage(
    photo: Photo,
    poster: ImageRequest,
    active: Boolean,
    casting: Boolean,
    cast: CastController,
    flick: FlickToDismissState,
    controlsVisible: Boolean,
    onTap: () -> Unit,
) {
    val local = if (active && !casting) rememberLocalPlayback(photo.uri) else null
    val remote = if (active && casting) {
        val state by cast.remoteVideo.collectAsStateWithLifecycle()
        val mine = state?.takeIf { it.id == photo.id }
        remember(mine) { RemotePlayback(cast, photo.id, mine) }
    } else {
        null
    }
    val scrubber = if (active) rememberScrubPlayer(photo.uri) else null
    val tap by rememberUpdatedState(onTap)

    Box(Modifier.fillMaxSize()) {
        FlickToDismiss(state = flick, enabled = active) {
            Box(
                Modifier
                    .fillMaxSize()
                    .graphicsLayer {
                        val s = dragScale(flick.offsetFraction)
                        scaleX = s
                        scaleY = s
                    }
                    .pointerInput(Unit) { detectTapGestures(onTap = { tap() }) },
            ) {
                AsyncImage(model = poster, contentDescription = null, contentScale = ContentScale.Fit, modifier = Modifier.fillMaxSize())
                if (local != null) {
                    // TextureView, as a SurfaceView ignores the drag-to-dismiss scaling.
                    PlayerSurface(
                        player = local.player,
                        surfaceType = SURFACE_TYPE_TEXTURE_VIEW,
                        modifier = Modifier
                            .align(Alignment.Center)
                            .aspectRatio(local.aspectRatio ?: photo.aspectRatio)
                            .graphicsLayer { alpha = if (local.showingFrame) 1f else 0f },
                    )
                }
            }
        }
        val playback = local ?: remote
        if (playback != null && scrubber != null) {
            VideoControls(
                playback,
                scrubber,
                uri = photo.uri,
                aspectRatio = local?.aspectRatio ?: photo.aspectRatio,
                visible = controlsVisible,
                fade = { flickFade(flick.offsetFraction) },
            )
        }
    }
}

/** What the controls drive: the phone's own player or the TV. */
@Stable
private interface VideoPlayback {
    /** Wants to play; it may still be buffering. */
    val playing: Boolean
    val durationMs: Long
    /** Why it can't play, if it can't. */
    val problem: String?
    /** Not snapshot state, so poll it. */
    fun positionMs(): Long
    fun togglePlay()
    fun seekTo(positionMs: Long)
}

private class LocalPlayback(context: Context, uri: Uri) : VideoPlayback, Player.Listener {
    val player: ExoPlayer = ExoPlayer.Builder(context)
        .setAudioAttributes(
            AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
            /* handleAudioFocus = */ true,
        )
        .build()

    override var playing by mutableStateOf(true)
    override var durationMs by mutableLongStateOf(0L)
    override var problem by mutableStateOf<String?>(null)
    /** Width / height of the decoded video, once known. Fixes up MediaStore's guess. */
    var aspectRatio by mutableStateOf<Float?>(null)
    /** False until the first frame is drawn, so the poster shows instead of a black box. */
    var showingFrame by mutableStateOf(false)

    init {
        player.addListener(this)
        player.setMediaItem(MediaItem.fromUri(uri))
        player.playWhenReady = true
        player.prepare()
    }

    private fun refresh() {
        playing = player.playWhenReady && player.playbackState != Player.STATE_ENDED
        if (player.duration != C.TIME_UNSET) durationMs = player.duration
    }

    override fun onPlayWhenReadyChanged(playWhenReady: Boolean, reason: Int) = refresh()
    override fun onPlaybackStateChanged(playbackState: Int) = refresh()
    override fun onRenderedFirstFrame() {
        showingFrame = true
    }

    override fun onVideoSizeChanged(videoSize: VideoSize) {
        if (videoSize.width > 0 && videoSize.height > 0) {
            aspectRatio = videoSize.width * videoSize.pixelWidthHeightRatio / videoSize.height
        }
    }

    override fun onPlayerError(error: PlaybackException) {
        problem = "Can't play this video"
        playing = false
    }

    override fun positionMs() = player.currentPosition

    override fun togglePlay() = when {
        player.playbackState == Player.STATE_ENDED -> {
            player.seekTo(0)
            player.play()
        }
        player.playWhenReady -> player.pause()
        else -> player.play()
    }

    override fun seekTo(positionMs: Long) = player.seekTo(positionMs)

    fun release() {
        player.removeListener(this)
        player.release()
    }
}

@Composable
private fun rememberLocalPlayback(uri: Uri): LocalPlayback {
    val context = LocalContext.current
    val playback = remember(uri) { LocalPlayback(context, uri) }
    DisposableEffect(playback) { onDispose { playback.release() } }
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { playback.player.pause() }
    return playback
}

/** A snapshot of the TV's playback; a new one is made for each report. */
private class RemotePlayback(
    private val cast: CastController,
    private val id: Long,
    private val state: RemoteVideo?,
) : VideoPlayback {
    override val playing get() = state?.playing == true
    override val durationMs get() = state?.durationMs ?: 0L
    override val problem get() = when {
        state?.preparing != null -> "Getting this ready for the TV… ${(state.preparing * 100).toInt()}%"
        state?.failed == true -> "The TV can't play this video, so it's showing a still"
        else -> null
    }
    override fun positionMs() = state?.positionAt(SystemClock.elapsedRealtime()) ?: 0L

    // A video that has ended starts again from the top when played.
    override fun togglePlay() = if (playing) cast.pause(id) else cast.play(id)

    override fun seekTo(positionMs: Long) = cast.seekTo(id, positionMs)
}

/**
 * Where to draw the playhead [elapsedMs] after it was at [shownMs], given the player now says
 * [targetMs]. It runs on at real speed and eases out small differences rather than stepping
 * (the TV's reports arrive a little late, so they'd pull it back each time). It never goes
 * backwards by itself; a big difference, like a seek, jumps straight there.
 */
internal fun smoothPosition(shownMs: Long, targetMs: Long, elapsedMs: Long): Long {
    val advanced = shownMs + elapsedMs
    val error = targetMs - advanced
    if (error > SNAP_MS || error < -SNAP_MS) return targetMs
    return maxOf(shownMs, advanced + error / 8)
}

private const val SNAP_MS = 1000L

@Composable
private fun VideoControls(
    playback: VideoPlayback,
    scrubber: ScrubPlayer,
    uri: Uri,
    aspectRatio: Float,
    visible: Boolean,
    fade: () -> Float,
) {
    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(150), label = "videoControls")
    // RemotePlayback is replaced on every report from the TV; keep the same loop and position.
    val current by rememberUpdatedState(playback)
    val showing by rememberUpdatedState(visible)
    var position by remember { mutableLongStateOf(playback.positionMs()) }
    // While dragging the scrubber: where it is, as a fraction of the video.
    var scrub by remember { mutableStateOf<Float?>(null) }
    // Last scrub position, so the preview keeps its place while fading out.
    var lastScrub by remember { mutableFloatStateOf(0f) }
    var frame by remember { mutableStateOf<ImageBitmap?>(null) }
    // The slider's bounds within these controls, to put the preview above its thumb.
    var sliderBounds by remember { mutableStateOf(Rect.Zero) }
    var origin by remember { mutableStateOf(Offset.Zero) }

    LaunchedEffect(Unit) {
        var last = withFrameMillis { it }
        while (true) {
            if (current.playing && showing) {
                // Every frame, so the scrubber glides rather than steps.
                val now = withFrameMillis { it }
                val p = smoothPosition(position, current.positionMs(), now - last)
                val d = current.durationMs
                position = if (d > 0) p.coerceAtMost(d) else p
                last = now
            } else {
                position = current.positionMs()
                delay(200)
                last = withFrameMillis { it }
            }
        }
    }
    val duration = playback.durationMs
    val density = LocalDensity.current
    val framePx = with(density) { previewSize(aspectRatio).let { it.width.roundToPx() to it.height.roundToPx() } }
    // The preview player follows the thumb; scrubbing mode copes with a seek per frame.
    LaunchedEffect(scrubber, duration) {
        if (duration <= 0) return@LaunchedEffect
        snapshotFlow { scrub }
            .filterNotNull()
            .map { (it * duration).toLong() }
            .distinctUntilChanged()
            .collect { scrubber.seekTo(it) }
    }
    // Free the preview's decoder once scrubbing has stopped for a while.
    LaunchedEffect(scrubber) {
        snapshotFlow { scrub != null }.collectLatest { scrubbing ->
            if (!scrubbing) {
                delay(SCRUB_RELEASE_MS)
                scrubber.release()
            }
        }
    }
    // Single decoded frames, only if the preview player couldn't run.
    val frames = if (scrubber.failed) rememberFrameGrabber(uri) else null
    LaunchedEffect(frames, duration) {
        if (frames == null || duration <= 0) return@LaunchedEffect
        // A spread of frames in the background, so the first scrub has something everywhere.
        launch {
            delay(PREFETCH_DELAY_MS)
            frames.prefetch(duration, framePx.first, framePx.second)
        }
        // A frame only replaces one further from the thumb. Decodes finish after the finger has
        // moved on, and the nearest cached frame can be further off than the one showing, so
        // taking every frame as it came flashed stale ones. (Both run on the main thread.)
        var frameMs = -1L
        var targetMs = 0L
        fun offer(at: Long, bitmap: ImageBitmap) {
            if (frameMs >= 0 && abs(at - targetMs) > abs(frameMs - targetMs)) return
            frame = bitmap
            frameMs = at
        }
        // One decode at a time, then on to the newest position, skipping any in between.
        // Not collectLatest: a drag moves faster than a decode, so it would discard every frame.
        snapshotFlow { scrub }
            .filterNotNull()
            .map { previewBucketMs((it * duration).toLong(), duration) }
            .distinctUntilChanged()
            // Whatever's nearest at once, so the card never sits empty while a frame decodes.
            .onEach { ms ->
                targetMs = ms
                frames.nearestCached(ms)?.let { (at, bitmap) -> offer(at, bitmap) }
            }
            .conflate()
            .collect { ms -> frames.frameAt(ms, framePx.first, framePx.second)?.let { offer(ms, it) } }
    }
    val previewAlpha by animateFloatAsState(if (scrub != null) 1f else 0f, tween(if (scrub != null) 90 else 160), label = "scrubPreview")

    // Not composed at all once faded out, so the hidden buttons don't swallow taps on the video.
    if (alpha == 0f) return

    val problem = playback.problem
    // They sit outside the drag-to-dismiss, so they fade out as it starts rather than stay put.
    Box(
        Modifier
            .fillMaxSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            .graphicsLayer { this.alpha = alpha * fade() },
    ) {
        if (problem == null) {
            IconButton(
                onClick = playback::togglePlay,
                enabled = visible,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(72.dp)
                    .background(Color.Black.copy(alpha = 0.4f), CircleShape),
            ) {
                Icon(
                    painterResource(if (playback.playing) R.drawable.ic_pause else R.drawable.ic_play),
                    contentDescription = if (playback.playing) "Pause" else "Play",
                    tint = Color.White,
                    modifier = Modifier.size(36.dp),
                )
            }
        }
        Column(
            Modifier
                .align(Alignment.BottomCenter)
                .fillMaxWidth()
                .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.6f))))
                .navigationBarsPadding()
                .padding(horizontal = 16.dp, vertical = 12.dp),
        ) {
            if (problem != null) {
                Text(problem, style = MaterialTheme.typography.bodyMedium, color = Color.White)
            } else {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    val shown = scrub?.let { (it * duration).toLong() } ?: position
                    Text(formatDuration(shown), style = MaterialTheme.typography.labelMedium, color = Color.White)
                    // Not tied to `visible`: the controls stop composing once faded, and a slider
                    // that styles itself as disabled turned white as they faded out.
                    CastSlider(
                        value = scrub ?: if (duration > 0) (position.toFloat() / duration).coerceIn(0f, 1f) else 0f,
                        onValueChange = {
                            scrub = it
                            lastScrub = it
                        },
                        onValueChangeFinished = {
                            scrub?.let {
                                val ms = (it * duration).toLong()
                                playback.seekTo(ms)
                                position = ms
                            }
                            scrub = null
                        },
                        enabled = duration > 0,
                        modifier = Modifier
                            .weight(1f)
                            .padding(horizontal = 6.dp)
                            .onGloballyPositioned { sliderBounds = it.boundsInRoot() },
                    )
                    Text(formatDuration(duration), style = MaterialTheme.typography.labelMedium, color = Color.White)
                }
            }
        }
        if (previewAlpha > 0f && problem == null) {
            ScrubPreviewCard(
                player = scrubber.player,
                frame = frame,
                positionMs = (lastScrub * duration).toLong(),
                aspectRatio = aspectRatio,
                modifier = Modifier
                    .graphicsLayer { this.alpha = previewAlpha }
                    .layout { measurable, constraints ->
                        val p = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
                        layout(constraints.maxWidth, constraints.maxHeight) {
                            val bounds = sliderBounds.translate(-origin)
                            val inset = SliderInset.toPx()
                            val thumbX = bounds.left + inset + lastScrub * (bounds.width - 2 * inset)
                            val margin = 8.dp.toPx()
                            val x = (thumbX - p.width / 2).coerceIn(margin, (constraints.maxWidth - p.width - margin).coerceAtLeast(margin))
                            // Bottom just clear of the enlarged thumb.
                            val y = bounds.center.y - 20.dp.toPx() - p.height
                            p.place(x.roundToInt(), y.roundToInt())
                        }
                    },
            )
        }
    }
}

/** Lets the video start playing before preview frames compete with it for the decoder. */
private const val PREFETCH_DELAY_MS = 800L
/** How long after a scrub the preview player keeps its decoder, in case the user scrubs again. */
private const val SCRUB_RELEASE_MS = 3000L
