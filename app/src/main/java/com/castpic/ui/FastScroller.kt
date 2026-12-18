package com.castpic.ui

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.drop
import kotlin.math.roundToInt

/**
 * Draggable thumb on the right edge for jumping through a long grid, with a bubble
 * showing the month you're dragging past. Appears while scrolling, fades after a pause.
 *
 * Position and grid index use one mapping both ways (index = fraction x scrollable items),
 * so grabbing the thumb doesn't move the grid.
 *
 * @param labelAt month label for a grid item index.
 */
@Composable
fun FastScroller(
    gridState: LazyGridState,
    itemCount: Int,
    labelAt: (Int) -> String,
    modifier: Modifier = Modifier,
) {
    if (itemCount < MIN_ITEMS) return

    val density = LocalDensity.current
    val haptics = LocalHapticFeedback.current
    val currentLabelAt by rememberUpdatedState(labelAt)
    val thumbHeight = 52.dp
    val thumbHeightPx = with(density) { thumbHeight.toPx() }

    var dragging by remember { mutableStateOf(false) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var dragScrollable by remember { mutableIntStateOf(1) }
    var visible by remember { mutableStateOf(false) }

    // Items you can scroll past before the last screenful.
    val scrollable by remember(gridState) {
        derivedStateOf {
            val info = gridState.layoutInfo
            (info.totalItemsCount - info.visibleItemsInfo.size).coerceAtLeast(1)
        }
    }
    val fraction by remember(gridState) {
        derivedStateOf {
            if (dragging) dragFraction else (gridState.firstVisibleItemIndex.toFloat() / scrollable).coerceIn(0f, 1f)
        }
    }
    // Only changes when the month changes, so the bubble doesn't recompose every frame.
    val label by remember(gridState) {
        derivedStateOf { currentLabelAt((fraction * scrollable).roundToInt()) }
    }

    // Show while scrolling or dragging; hide a moment after both stop.
    LaunchedEffect(gridState) {
        snapshotFlow { gridState.isScrollInProgress || dragging }.collectLatest { active ->
            if (active) visible = true else { delay(1500); visible = false }
        }
    }
    // Jump the grid while dragging. drop(1): touching without moving doesn't scroll.
    LaunchedEffect(dragging) {
        if (!dragging) return@LaunchedEffect
        snapshotFlow { (dragFraction * dragScrollable).roundToInt() }
            .distinctUntilChanged()
            .drop(1)
            .collect { gridState.scrollToItem(it) }
    }
    // A light tick each time the bubble's month changes while dragging.
    LaunchedEffect(Unit) {
        snapshotFlow { label }.drop(1).collect { if (dragging) haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove) }
    }

    val alpha by animateFloatAsState(if (visible) 1f else 0f, tween(if (visible) 150 else 400), label = "scroller")

    BoxWithConstraints(modifier.fillMaxHeight()) {
        val trackPx = (constraints.maxHeight - thumbHeightPx).coerceAtLeast(1f)

        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier
                .align(Alignment.TopEnd)
                // Read the position in the layout phase only: no recomposition while scrolling.
                .offset { IntOffset(0, (fraction * trackPx).roundToInt()) }
                .graphicsLayer { this.alpha = alpha },
        ) {
            AnimatedVisibility(
                visible = dragging,
                enter = fadeIn(tween(120)) + scaleIn(initialScale = 0.9f, transformOrigin = TransformOrigin(1f, 0.5f)),
                exit = fadeOut(tween(200)) + scaleOut(targetScale = 0.9f),
            ) {
                Text(
                    label,
                    style = MaterialTheme.typography.titleSmall,
                    color = Color.Black,
                    modifier = Modifier
                        .padding(end = 12.dp)
                        .background(OnAccent, RoundedCornerShape(20.dp))
                        .padding(horizontal = 16.dp, vertical = 10.dp),
                )
            }
            // Wide invisible hit area around a slim visible thumb.
            Box(
                contentAlignment = Alignment.CenterEnd,
                modifier = Modifier
                    .size(width = 40.dp, height = thumbHeight)
                    .pointerInput(visible, trackPx) {
                        if (!visible) return@pointerInput
                        detectVerticalDragGestures(
                            onDragStart = {
                                dragScrollable = scrollable
                                dragFraction = (gridState.firstVisibleItemIndex.toFloat() / dragScrollable).coerceIn(0f, 1f)
                                dragging = true
                            },
                            onDragEnd = { dragging = false },
                            onDragCancel = { dragging = false },
                            onVerticalDrag = { change, dy ->
                                change.consume()
                                dragFraction = (dragFraction + dy / trackPx).coerceIn(0f, 1f)
                            },
                        )
                    },
            ) {
                Box(
                    Modifier
                        .padding(end = 4.dp)
                        .size(width = if (dragging) 8.dp else 6.dp, height = thumbHeight - 8.dp)
                        .border(1.dp, Color.Black.copy(alpha = 0.25f), RoundedCornerShape(4.dp))
                        .background(if (dragging) Accent else Color.White.copy(alpha = 0.92f), RoundedCornerShape(4.dp)),
                )
            }
        }
    }
}

private const val MIN_ITEMS = 120
