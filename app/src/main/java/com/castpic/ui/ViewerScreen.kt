package com.castpic.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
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
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.center
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import coil3.compose.AsyncImage
import coil3.request.ImageRequest
import com.castpic.cast.CastController
import com.castpic.cast.ViewportMapper
import com.castpic.gallery.Photo
import kotlinx.coroutines.launch
import me.saket.telephoto.ExperimentalTelephotoApi
import me.saket.telephoto.flick.FlickToDismiss
import me.saket.telephoto.flick.FlickToDismissState.GestureState
import me.saket.telephoto.flick.rememberFlickToDismissState
import me.saket.telephoto.zoomable.ZoomSpec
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
private fun dragScale(offsetFraction: Float) = 1f - 0.3f * min(1f, abs(offsetFraction) * 1.6f)

/**
 * Full-screen photo pager drawn over the gallery. Opens by growing the tapped thumbnail
 * out of its grid cell, and closes (back, or swipe down) by shrinking back into the cell.
 *
 * @param cellBounds where a photo's grid cell is on screen, or null if it isn't visible.
 */
@OptIn(ExperimentalTelephotoApi::class)
@Composable
fun PhotoViewer(
    photos: List<Photo>,
    startIndex: Int,
    cast: CastController,
    castingTo: String?,
    cellBounds: (Long) -> Rect?,
    onPageSettled: (photoIndex: Int) -> Unit,
    onClosed: () -> Unit,
) {
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val container = Size(constraints.maxWidth.toFloat(), constraints.maxHeight.toFloat())
        val scope = rememberCoroutineScope()
        val pagerState = rememberPagerState(initialPage = startIndex) { photos.size }

        val progress = remember { Animatable(0f) } // 0 = in the grid cell, 1 = full screen
        var phase by remember { mutableStateOf(Phase.Opening) }
        var dragFraction by remember { mutableFloatStateOf(0f) }
        var chromeVisible by remember { mutableStateOf(true) }

        // Endpoints of the grow/shrink animation.
        val openPhoto = photos[startIndex]
        val openCell = remember { cellBounds(openPhoto.id) }
        var closingPhoto by remember { mutableStateOf(openPhoto) }
        var closingFrom by remember { mutableStateOf(Rect.Zero) }
        var closingCell by remember { mutableStateOf<Rect?>(null) }
        var closingBackdrop by remember { mutableFloatStateOf(1f) }

        LaunchedEffect(Unit) {
            progress.animateTo(1f, tween(360, easing = EmphasizedDecelerate))
            phase = Phase.Open
        }

        fun close(from: Rect) {
            if (phase == Phase.Closing) return
            val photo = photos[pagerState.currentPage]
            closingPhoto = photo
            closingFrom = from
            closingCell = cellBounds(photo.id)
            closingBackdrop = backdropAlpha(dragFraction)
            phase = Phase.Closing
            scope.launch {
                progress.snapTo(1f)
                progress.animateTo(0f, tween(320, easing = Emphasized))
                onClosed()
            }
        }

        BackHandler {
            close(fitRect(photos[pagerState.currentPage].aspectRatio, container))
        }

        val castingNow by rememberUpdatedState(castingTo)
        // Show the settled photo on the TV, preloading its neighbours for quick swipes.
        LaunchedEffect(pagerState, photos) {
            var previous: Int? = null
            snapshotFlow { pagerState.settledPage }.collect { page ->
                onPageSettled(page)
                val photo = photos.getOrNull(page) ?: return@collect
                if (castingNow != null) {
                    val neighbours = listOfNotNull(photos.getOrNull(page + 1), photos.getOrNull(page - 1)).map { it.id }
                    val dir = previous?.let { (page - it).sign } ?: 0
                    cast.show(photo.id, neighbours, dir)
                }
                previous = page
            }
        }
        // Casting started while the viewer was open.
        LaunchedEffect(castingTo) {
            if (castingTo == null) return@LaunchedEffect
            val page = pagerState.settledPage
            photos.getOrNull(page)?.let { photo ->
                cast.show(photo.id, listOfNotNull(photos.getOrNull(page + 1), photos.getOrNull(page - 1)).map { it.id })
            }
        }

        val backdrop = when (phase) {
            Phase.Opening -> progress.value
            Phase.Open -> backdropAlpha(dragFraction)
            Phase.Closing -> closingBackdrop * progress.value
        }
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = backdrop }.background(Color.Black))

        HorizontalPager(
            state = pagerState,
            key = { photos[it].id },
            beyondViewportPageCount = 1,
            userScrollEnabled = phase == Phase.Open,
            modifier = Modifier.fillMaxSize().alpha(if (phase == Phase.Open) 1f else 0f),
        ) { page ->
            val photo = photos[page]
            val context = LocalContext.current
            val request = remember(photo.id) {
                ImageRequest.Builder(context).data(photo.uri).placeholderMemoryCacheKey(thumbKey(photo.id)).build()
            }
            val zoomState = rememberZoomableImageState(rememberZoomableState(zoomSpec = ZoomSpec(maxZoomFactor = 10f)))
            val flick = rememberFlickToDismissState(dismissThresholdRatio = 0.1f, rotateOnDrag = false)
            var size by remember { mutableStateOf(IntSize.Zero) }
            val isActive = page == pagerState.settledPage

            if (isActive) {
                LaunchedEffect(flick) {
                    snapshotFlow { flick.offsetFraction }.collect { dragFraction = abs(it) }
                }
                LaunchedEffect(flick) {
                    snapshotFlow { flick.gestureState }.collect { state ->
                        if (state is GestureState.Dismissing) {
                            val from = fitRect(photo.aspectRatio, container)
                                .scaleAround(container.center, dragScale(flick.offsetFraction), flick.offset)
                            close(from)
                        }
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
                enabled = (zoomState.zoomableState.zoomFraction ?: 0f) < 0.01f,
            ) {
                ZoomableAsyncImage(
                    model = request,
                    contentDescription = null,
                    state = zoomState,
                    onClick = { chromeVisible = !chromeVisible },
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
                photo = openPhoto,
                container = container,
                from = openCell,
                to = fitRect(openPhoto.aspectRatio, container),
                progress = progress.value,
            )
            Phase.Closing -> TransitionImage(
                photo = closingPhoto,
                container = container,
                from = closingCell,
                to = closingFrom,
                progress = progress.value,
            )
            Phase.Open -> Unit
        }

        val chromeAlpha by animateFloatAsState(
            if (chromeVisible && phase == Phase.Open) (1f - dragFraction * 5f).coerceIn(0f, 1f) else 0f,
            tween(150),
            label = "chrome",
        )
        IconButton(
            onClick = { close(fitRect(photos[pagerState.currentPage].aspectRatio, container)) },
            enabled = chromeAlpha > 0.5f,
            modifier = Modifier
                .statusBarsPadding()
                .padding(8.dp)
                .alpha(chromeAlpha)
                .background(Color.Black.copy(alpha = 0.35f), CircleShape),
        ) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
        }
    }
}

private fun backdropAlpha(dragFraction: Float) = 1f - min(1f, dragFraction * 2.5f)

/**
 * A centre-cropped image whose bounds interpolate from [from] (the grid cell) to [to].
 * Cropping a box that morphs from a square into the photo's own shape gives the
 * Google Photos "thumbnail grows into the photo" effect. With no grid cell to land on,
 * it shrinks a little and fades instead.
 */
@Composable
private fun TransitionImage(photo: Photo, container: Size, from: Rect?, to: Rect, progress: Float) {
    val context = LocalContext.current
    val density = LocalDensity.current
    val request = remember(photo.id) {
        ImageRequest.Builder(context)
            .data(photo.uri)
            .placeholderMemoryCacheKey(thumbKey(photo.id))
            .size(container.width.roundToInt().coerceAtLeast(1), container.height.roundToInt().coerceAtLeast(1))
            .build()
    }
    val start = from ?: to.scaleAround(to.center, 0.85f)
    val rect = lerp(start, to, progress)
    AsyncImage(
        model = request,
        contentDescription = null,
        contentScale = ContentScale.Crop,
        modifier = Modifier
            .offset { IntOffset(rect.left.roundToInt(), rect.top.roundToInt()) }
            .size(with(density) { rect.width.toDp() }, with(density) { rect.height.toDp() })
            .graphicsLayer { alpha = if (from == null) progress else 1f },
    )
}
