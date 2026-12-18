package com.castpic.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import com.castpic.cast.CastController
import com.castpic.cast.ViewportMapper
import com.castpic.gallery.Photo
import me.saket.telephoto.zoomable.ZoomSpec
import me.saket.telephoto.zoomable.coil3.ZoomableAsyncImage
import me.saket.telephoto.zoomable.rememberZoomableImageState
import me.saket.telephoto.zoomable.rememberZoomableState

@Composable
fun ViewerScreen(
    photos: List<Photo>,
    startIndex: Int,
    cast: CastController,
    castingTo: String?,
    onBack: () -> Unit,
) {
    val pagerState = rememberPagerState(initialPage = startIndex) { photos.size }
    var chromeVisible by rememberSaveable { mutableStateOf(true) }

    // Show the settled photo on the TV, preloading its neighbours for quick swipes.
    LaunchedEffect(pagerState, castingTo, photos) {
        if (castingTo == null) return@LaunchedEffect
        snapshotFlow { pagerState.settledPage }.collect { page ->
            val photo = photos.getOrNull(page) ?: return@collect
            val neighbours = listOfNotNull(photos.getOrNull(page + 1), photos.getOrNull(page - 1)).map { it.id }
            cast.show(photo.id, neighbours)
        }
    }

    Box(Modifier.fillMaxSize().background(Color.Black)) {
        HorizontalPager(
            state = pagerState,
            key = { photos[it].id },
            beyondViewportPageCount = 1,
            modifier = Modifier.fillMaxSize(),
        ) { page ->
            val photo = photos[page]
            val zoomState = rememberZoomableImageState(rememberZoomableState(zoomSpec = ZoomSpec(maxZoomFactor = 10f)))
            var size by remember { mutableStateOf(IntSize.Zero) }
            val isActive = page == pagerState.settledPage

            if (isActive && castingTo != null) {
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

            ZoomableAsyncImage(
                model = photo.uri,
                contentDescription = null,
                state = zoomState,
                onClick = { chromeVisible = !chromeVisible },
                modifier = Modifier.fillMaxSize().onSizeChanged { size = it },
            )
        }

        AnimatedVisibility(visible = chromeVisible, enter = fadeIn(), exit = fadeOut()) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier
                    .fillMaxWidth()
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.7f), Color.Transparent)))
                    .statusBarsPadding()
                    .padding(horizontal = 4.dp, vertical = 4.dp),
            ) {
                IconButton(onClick = onBack) {
                    Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
                Text(
                    castingTo?.let { "Casting to $it" } ?: "",
                    color = MaterialTheme.colorScheme.primary,
                    style = MaterialTheme.typography.bodyMedium,
                    modifier = Modifier.weight(1f),
                )
                CastButton()
            }
        }
    }
}
