package com.castpic.ui

import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.mediarouter.app.MediaRouteButton
import com.google.android.gms.cast.framework.CastButtonFactory

/**
 * The system Cast dialogs belong to MediaRouteButton: the device picker when disconnected,
 * and when connected, the controller with the TV's volume and "Stop casting". This places an
 * invisible one and returns a function that clicks it, so our own buttons can open them.
 */
@Composable
fun rememberCastDialog(): () -> Unit {
    val button = remember { mutableStateOf<MediaRouteButton?>(null) }
    AndroidView(
        factory = { ctx ->
            MediaRouteButton(ctx).also {
                CastButtonFactory.setUpMediaRouteButton(ctx, it)
                it.setAlwaysVisible(true)
                button.value = it
            }
        },
        modifier = Modifier.size(1.dp).alpha(0f),
    )
    return remember { { button.value?.performClick() } }
}
