package com.castpic.ui

import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.SingletonImageLoader
import coil3.compose.AsyncImage
import coil3.request.CachePolicy
import coil3.request.ImageRequest
import coil3.size.Precision
import com.castpic.R
import com.castpic.cast.CastController
import com.castpic.cast.ViewportMapper
import com.castpic.gallery.Photo
import com.castpic.gallery.thumbKey
import kotlinx.coroutines.launch
import me.saket.telephoto.ExperimentalTelephotoApi
import me.saket.telephoto.flick.FlickToDismiss
import me.saket.telephoto.flick.FlickToDismissState
import me.saket.telephoto.flick.FlickToDismissState.GestureState
import me.saket.telephoto.flick.rememberFlickToDismissState
import me.saket.telephoto.zoomable.DoubleClickToZoomListener
import me.saket.telephoto.zoomable.ZoomSpec
import androidx.compose.ui.geometry.Offset
import me.saket.telephoto.zoomable.ZoomableState
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState
import kotlin.math.abs
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sign

private enum class Phase { Opening, Open, Closing }

private val EmphasizedDecelerate = CubicBezierEasing(0.05f, 0.7f, 0.1f, 1f)
private val Emphasized = CubicBezierEasing(0.2f, 0f, 0f, 1f)

/** How much the photo shrinks while being dragged down, like Google Photos. */
/** Chrome (back button, video controls) fades out quickly once a dismiss drag starts. */
internal fun flickFade(offsetFraction: Float) = (1f - abs(offsetFraction) * 5f).coerceIn(0f, 1f)

internal fun dragScale(offsetFraction: Float) = 1f - 0.3f * min(1f, abs(offsetFraction) * 1.6f)

private fun backdropAlpha(dragFraction: Float) = 1f - min(1f, abs(dragFraction) * 2.5f)

/**
 * Screen-sized-ish version of a photo for the open/close flight. Decoded at half the screen
 * size (fast, ~2MB) and kept in the memory cache, so closing can start from it instantly.
 */
private fun flightRequest(context: Context, photo: Photo, container: Size) =
    ImageRequest.Builder(context)
        .data(photo.uri)
        .memoryCacheKey("flight:${photo.id}")
        .placeholderMemoryCacheKey(thumbKey(photo.id))
        .size((container.width / 2).roundToInt().coerceAtLeast(1), (container.height / 2).roundToInt().coerceAtLeast(1))
        .precision(Precision.INEXACT)
        .build()

/**
 * Full-screen photo and video pager drawn over the gallery. Opens by growing the tapped thumbnail
 * out of its grid cell, and closes (back, or swipe down) by shrinking back into the cell.
 *
 * @param initialPhotoId photo to open on. Later changes are ignored; the pager owns the position.
 * @param cellBounds where a photo's grid cell is on screen, or null if it isn't visible.
 * @param onDeleted a photo was binned from the viewer; it's dropped from the pager straight away.
 */
@OptIn(ExperimentalTelephotoApi::class)
@Composable
fun PhotoViewer(
    photos: List<Photo>,
    initialPhotoId: Long,
    cast: CastController,
    castingTo: String?,
    cellBounds: (Long) -> Rect?,
    onPageSettled: (Photo) -> Unit,
    onDeleted: (Photo) -> Unit,
    onClosed: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val context = LocalContext.current
        val container = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        // Deleted items vanish at once rather than when the gallery next reloads. The pager is
        // keyed by id, so it stays on the same index: the next item, or the previous if it was last.
        var deletedIds by remember { mutableStateOf(emptySet<Long>()) }
        val shown = remember(photos, deletedIds) { if (deletedIds.isEmpty()) photos else photos.filterNot { it.id in deletedIds } }
        // Effects and callbacks below outlive recompositions; always read the latest values.
        val photosNow by rememberUpdatedState(shown)
        val containerNow by rememberUpdatedState(container)
        val castingNow by rememberUpdatedState(castingTo)

        val scope = rememberCoroutineScope()
        val startIndex = remember { photos.indexOfFirst { it.id == initialPhotoId }.coerceAtLeast(0) }
        val pagerState = rememberPagerState(initialPage = startIndex) { photosNow.size }
        // Like Google Photos, a zoomed-in photo doesn't swipe to the next one; zoom out first.
        var zoomedId by remember { mutableStateOf<Long?>(null) }

        val progress = remember { Animatable(0f) } // 0 = in the grid cell, 1 = full screen
        var phase by remember { mutableStateOf(Phase.Opening) }
        var chromeVisible by remember { mutableStateOf(true) }
        // The settled page's flick state, read during drawing for the backdrop and chrome fades.
        var activeFlick by remember { mutableStateOf<FlickToDismissState?>(null) }

        // Endpoints of the grow/shrink animation.
        val openPhoto = remember { photos.getOrNull(startIndex) }
        val openCell = remember { openPhoto?.let { cellBounds(it.id) } }
        var closingPhoto by remember { mutableStateOf(openPhoto) }
        var closingFrom by remember { mutableStateOf(Rect.Zero) }
        var closingCell by remember { mutableStateOf<Rect?>(null) }
        var closingBackdrop by remember { mutableFloatStateOf(1f) }

        if (shown.isEmpty() || openPhoto == null) {
            LaunchedEffect(Unit) { onClosed() }
            return@BoxWithConstraints
        }

        LaunchedEffect(Unit) {
            progress.animateTo(1f, tween(360, easing = EmphasizedDecelerate))
            phase = Phase.Open
        }

        fun currentPhoto() = photosNow.getOrNull(pagerState.currentPage)

        fun close(from: Rect? = null) {
            if (phase == Phase.Closing) return
            val photo = currentPhoto() ?: return onClosed()
            closingPhoto = photo
            closingFrom = from ?: fitRect(photo.aspectRatio, containerNow)
            closingCell = cellBounds(photo.id)
            closingBackdrop = backdropAlpha(activeFlick?.offsetFraction ?: 0f)
            phase = Phase.Closing
            scope.launch {
                progress.snapTo(1f)
                progress.animateTo(0f, tween(320, easing = Emphasized))
                onClosed()
            }
        }

        BackHandler { close() }

        // Show the settled item on the TV (preloading neighbours) and warm its flight image.
        // Watches the item as well as the index, as a delete changes the item without a swipe.
        LaunchedEffect(pagerState) {
            var previous: Int? = null
            var previousId: Long? = null
            snapshotFlow { pagerState.settledPage to photosNow.getOrNull(pagerState.settledPage)?.id }.collect { (page, id) ->
                val list = photosNow
                val photo = list.getOrNull(page) ?: return@collect
                if (id == previousId) {
                    previous = page // Items were added or removed before it; it's still the same one.
                    return@collect
                }
                previousId = id
                onPageSettled(photo)
                SingletonImageLoader.get(context).enqueue(flightRequest(context, photo, containerNow))
                if (castingNow != null) {
                    val neighbours = listOfNotNull(list.getOrNull(page + 1), list.getOrNull(page - 1))
                    cast.show(photo, neighbours, previous?.let { (page - it).sign } ?: 0)
                }
                previous = page
            }
        }
        // Casting started while the viewer was open.
        LaunchedEffect(castingTo) {
            if (castingTo == null) return@LaunchedEffect
            val page = pagerState.settledPage
            val list = photosNow
            list.getOrNull(page)?.let { photo ->
                cast.show(photo, listOfNotNull(list.getOrNull(page + 1), list.getOrNull(page - 1)))
            }
        }

        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    alpha = when (phase) {
                        Phase.Opening -> progress.value
                        Phase.Open -> backdropAlpha(activeFlick?.offsetFraction ?: 0f)
                        Phase.Closing -> closingBackdrop * progress.value
                    }
                }
                .background(Color.Black),
        )

        HorizontalPager(
            state = pagerState,
            key = { photosNow.getOrNull(it)?.id ?: it },
            beyondViewportPageCount = 1,
            userScrollEnabled = phase == Phase.Open &&
                (zoomedId == null || zoomedId != photosNow.getOrNull(pagerState.settledPage)?.id),
            modifier = Modifier.fillMaxSize().graphicsLayer { alpha = if (phase == Phase.Open) 1f else 0f },
        ) { page ->
            val photo = photosNow.getOrNull(page) ?: return@HorizontalPager
            val request = remember(photo.id) {
                ImageRequest.Builder(context)
                    .data(photo.uri)
                    .placeholderMemoryCacheKey(thumbKey(photo.id))
                    // Full-size images would evict hundreds of grid thumbnails from the memory cache.
                    .memoryCachePolicy(CachePolicy.READ_ONLY)
                    .build()
            }
            val isActive = page == pagerState.settledPage
            // Only the settled page can be flicked away, as only it closes the viewer. A flick on a
            // page still sliding in (a swipe down straight after a swipe across) used to leave
            // that page's photo stranded mid-dismissal, drawn shrunk and offset over its
            // neighbour. A fresh state on each change also drops any drag cut short by the swipe.
            val flick = key(isActive) {
                rememberFlickToDismissState(
                    dismissThresholdRatio = 0.06f,
                    rotateOnDrag = false,
                    rubberBandingSpec = FlickToDismissState.RubberBandingSpec.Disabled,
                )
            }

            if (isActive) {
                LaunchedEffect(flick) {
                    activeFlick = flick
                    snapshotFlow { flick.gestureState }.collect { state ->
                        if (state is GestureState.Dismissing || state is GestureState.Dismissed) {
                            val c = containerNow
                            close(fitRect(photo.aspectRatio, c).scaleAround(c.center, dragScale(flick.offsetFraction), flick.offset))
                        }
                    }
                }
            }

            if (photo.isVideo) {
                VideoPage(
                    photo = photo,
                    poster = request,
                    active = isActive && phase == Phase.Open,
                    casting = castingTo != null,
                    cast = cast,
                    flick = flick,
                    controlsVisible = chromeVisible,
                    onTap = { chromeVisible = !chromeVisible },
                )
                return@HorizontalPager
            }

            val zoomState = rememberZoomableImageState(rememberZoomableState(zoomSpec = ZoomSpec(maxZoomFactor = 10f)))
            var size by remember { mutableStateOf(IntSize.Zero) }
            if (isActive) {
                LaunchedEffect(photo.id, zoomState) {
                    snapshotFlow { (zoomState.zoomableState.zoomFraction ?: 0f) > 0.01f }.collect { zoomed ->
                        if (zoomed) zoomedId = photo.id else if (zoomedId == photo.id) zoomedId = null
                    }
                }
                if (castingTo != null) {
                    LaunchedEffect(photo.id, zoomState) {
                        snapshotFlow { zoomState.zoomableState.transformedContentBounds to size }
                            .collect { (bounds, viewport) ->
                                ViewportMapper.fromBounds(
                                    bounds.left, bounds.top, bounds.width, bounds.height,
                                    viewport.width.toFloat(), viewport.height.toFloat(),
                                )?.let { cast.updateView(photo.id, it) }
                            }
                    }
                }
            }

            FlickToDismiss(
                state = flick,
                enabled = isActive && (zoomState.zoomableState.zoomFraction ?: 0f) < 0.01f,
            ) {
                ZoomableAsyncImage(
                    model = request,
                    contentDescription = null,
                    state = zoomState,
                    onClick = { chromeVisible = !chromeVisible },
                    onDoubleClick = ZoomRelativeToFit,
                    modifier = Modifier
                        .fillMaxSize()
                        .onSizeChanged { size = it }
                        .graphicsLayer {
                            val s = dragScale(flick.offsetFraction)
                            scaleX = s
                            scaleY = s
                        },
                )
            }
        }

        // The image that flies between the grid cell and full screen.
        when (phase) {
            Phase.Opening -> TransitionImage(
                request = remember { flightRequest(context, openPhoto, container) },
                from = openCell,
                to = fitRect(openPhoto.aspectRatio, container),
                progress = { progress.value },
            )
            Phase.Closing -> closingPhoto?.let { photo ->
                TransitionImage(
                    request = remember(photo.id) { flightRequest(context, photo, container) },
                    from = closingCell,
                    to = closingFrom,
                    progress = { progress.value },
                )
            }
            Phase.Open -> Unit
        }

        val chromeBase by animateFloatAsState(if (chromeVisible && phase == Phase.Open) 1f else 0f, tween(150), label = "chrome")
        val chromeEnabled = chromeVisible && phase == Phase.Open
        val chromeFade = Modifier
            .statusBarsPadding()
            .padding(8.dp)
            .graphicsLayer { alpha = chromeBase * flickFade(activeFlick?.offsetFraction ?: 0f) }
        val chip = Modifier.background(Color.Black.copy(alpha = 0.35f), CircleShape)
        IconButton(onClick = { close() }, enabled = chromeEnabled, modifier = chromeFade.then(chip)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
        }
        Row(Modifier.align(Alignment.TopEnd).then(chromeFade), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            ViewerActions(
                photo = shown.getOrNull(pagerState.settledPage),
                enabled = chromeEnabled,
                onDeleted = { photo ->
                    deletedIds = deletedIds + photo.id
                    onDeleted(photo)
                },
            )
            // Device picker, or once connected, the TV's volume and "Stop casting".
            val openCastDialog = rememberCastDialog()
            IconButton(onClick = openCastDialog, enabled = chromeEnabled, modifier = chip) {
                Icon(
                    painterResource(if (castingTo != null) R.drawable.ic_cast_connected else R.drawable.ic_cast),
                    contentDescription = if (castingTo != null) "Casting to $castingTo" else "Cast to TV",
                    tint = Color.White,
                )
            }
        }
    }
}

/**
 * A centre-cropped image whose bounds interpolate from [from] (the grid cell) to [to].
 * Cropping a box that morphs from a square into the photo's own shape gives the
 * Google Photos "thumbnail grows into the photo" effect. With no grid cell to land on,
 * it shrinks a little and fades instead. Position is applied in layout, so the animation
 * doesn't recompose every frame.
 */
@Composable
private fun TransitionImage(request: ImageRequest, from: Rect?, to: Rect, progress: () -> Float) {
    val start = from ?: to.scaleAround(to.center, 0.85f)
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .layout { measurable, constraints ->
                val rect = lerp(start, to, progress())
                val w = rect.width.roundToInt().coerceAtLeast(1)
                val h = rect.height.roundToInt().coerceAtLeast(1)
                val placeable = measurable.measure(Constraints.fixed(w, h))
                layout(constraints.maxWidth, constraints.maxHeight) {
                    placeable.place(rect.left.roundToInt(), rect.top.roundToInt())
                }
            }
            .graphicsLayer { alpha = if (from == null) progress() else 1f },
    )
}

/**
 * Double-tap zooms to [FACTOR]x of fit-to-screen, or back out if already zoomed.
 *
 * Not telephoto's cycle(maxZoomFactor): that factor is relative to the image's own pixels, so
 * a 50MP photo (fitted at ~0.13x) zoomed in far further than a small one, and an image already
 * shown above that size didn't zoom at all.
 */
private object ZoomRelativeToFit : DoubleClickToZoomListener {
    private const val FACTOR = 2.5f

    override suspend fun onDoubleClick(state: ZoomableState, centroid: Offset) {
        val transformation = state.contentTransformation
        if (!transformation.isSpecified) return
        if ((state.zoomFraction ?: 0f) > 0.01f) {
            state.resetZoom()
            return
        }
        val fit = transformation.scaleMetadata.initialScale
        state.zoomTo(zoomFactor = maxOf(fit.scaleX, fit.scaleY) * FACTOR, centroid = centroid)
    }
}
