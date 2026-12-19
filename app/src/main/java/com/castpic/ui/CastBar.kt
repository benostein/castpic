package com.castpic.ui

import androidx.compose.animation.animateColor
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateDp
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.core.updateTransition
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Close
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.mediarouter.app.MediaRouteButton
import coil3.compose.AsyncImage
import com.castpic.R
import com.castpic.gallery.MediaThumb
import com.castpic.gallery.Photo
import com.google.android.gms.cast.framework.CastButtonFactory
import com.google.android.gms.cast.framework.CastState

/** Total height the bar needs at the bottom of the screen (bar + margins), excluding the nav bar. */
val CastBarSpace = 96.dp

private val FabSize = 56.dp
private val BarHeight = 64.dp

/**
 * One control for casting. Disconnected: a rounded-square button that opens the Cast device
 * picker. Connected: it springs out to a full-width bar showing what's on the TV, with a
 * button to stop. Pulses while connecting.
 */
@Composable
fun CastBar(
    castState: Int,
    deviceName: String?,
    photo: Photo?,
    onOpenPhoto: () -> Unit,
    onStop: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val connected = deviceName != null
    // Keep showing the last name while the bar collapses.
    val lastName = remember { mutableStateOf("") }
    if (deviceName != null) lastName.value = deviceName

    // The system's Cast device picker belongs to MediaRouteButton; we keep an invisible one
    // and click it from our own button.
    val routeButton = remember { mutableStateOf<MediaRouteButton?>(null) }

    BoxWithConstraints(modifier.fillMaxWidth().navigationBarsPadding().padding(16.dp)) {
        val fullWidth = maxWidth.coerceAtMost(480.dp)
        val transition = updateTransition(connected, label = "castBar")
        val springy = spring<androidx.compose.ui.unit.Dp>(dampingRatio = 0.78f, stiffness = 380f)
        val width by transition.animateDp({ springy }, label = "width") { if (it) fullWidth else FabSize }
        val height by transition.animateDp({ springy }, label = "height") { if (it) BarHeight else FabSize }
        val corner by transition.animateDp({ springy }, label = "corner") { if (it) 22.dp else 18.dp }
        val colour by transition.animateColor({ tween(250) }, label = "colour") {
            if (it) MaterialTheme.colorScheme.surfaceContainer else Accent
        }
        val barAlpha by transition.animateFloat(
            { if (targetState) tween(220, delayMillis = 130) else tween(100) },
            label = "barAlpha",
        ) { if (it) 1f else 0f }
        val iconAlpha by transition.animateFloat(
            { if (targetState) tween(100) else tween(200, delayMillis = 150) },
            label = "iconAlpha",
        ) { if (it) 0f else 1f }

        val pulse = rememberInfiniteTransition(label = "connecting")
        val pulseAlpha by pulse.animateFloat(
            initialValue = 1f,
            targetValue = 0.35f,
            animationSpec = infiniteRepeatable(tween(650), RepeatMode.Reverse),
            label = "pulse",
        )
        val connecting = castState == CastState.CONNECTING

        Surface(
            shape = RoundedCornerShape(corner),
            color = colour,
            shadowElevation = 6.dp,
            modifier = Modifier.align(Alignment.BottomEnd).size(width, height),
        ) {
            Box {
                AndroidView(
                    factory = { ctx ->
                        MediaRouteButton(ctx).also {
                            CastButtonFactory.setUpMediaRouteButton(ctx, it)
                            it.setAlwaysVisible(true)
                            routeButton.value = it
                        }
                    },
                    modifier = Modifier.size(1.dp).alpha(0f),
                )
                if (iconAlpha > 0f) {
                    Box(
                        contentAlignment = Alignment.Center,
                        modifier = Modifier
                            .fillMaxSize()
                            .clickable(enabled = !connected) { routeButton.value?.performClick() },
                    ) {
                        Icon(
                            painterResource(R.drawable.ic_cast),
                            contentDescription = "Cast to TV",
                            tint = OnAccent,
                            modifier = Modifier
                                .size(24.dp)
                                .graphicsLayer { alpha = iconAlpha * if (connecting) pulseAlpha else 1f },
                        )
                    }
                }
                if (barAlpha > 0f) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        modifier = Modifier
                            .align(Alignment.CenterEnd)
                            .requiredWidth(fullWidth)
                            .graphicsLayer { alpha = barAlpha }
                            .clickable(enabled = connected && photo != null, onClick = onOpenPhoto)
                            .padding(start = 10.dp, end = 4.dp),
                    ) {
                        // Content, not a control: the photo on the TV, or a plain "connected" glyph.
                        // (A filled accent square here looked like the button you'd just pressed.)
                        Box(contentAlignment = Alignment.Center, modifier = Modifier.size(44.dp)) {
                            if (photo != null) {
                                AsyncImage(
                                    model = MediaThumb(photo.id, photo.uri),
                                    contentDescription = null,
                                    contentScale = ContentScale.Crop,
                                    modifier = Modifier.fillMaxSize().clip(RoundedCornerShape(10.dp)),
                                )
                            } else {
                                Icon(
                                    painterResource(R.drawable.ic_cast_connected),
                                    contentDescription = null,
                                    tint = Accent,
                                    modifier = Modifier.size(26.dp),
                                )
                            }
                        }
                        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
                            Text(
                                lastName.value,
                                style = MaterialTheme.typography.titleSmall,
                                color = Color.White,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                when {
                                    photo == null -> "Open a photo or video to display it"
                                    photo.isVideo -> "Playing on TV"
                                    else -> "Showing on TV"
                                },
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                        IconButton(onClick = onStop, enabled = connected) {
                            Icon(Icons.Filled.Close, contentDescription = "Stop casting", tint = Color.White)
                        }
                    }
                }
            }
        }
    }
}
