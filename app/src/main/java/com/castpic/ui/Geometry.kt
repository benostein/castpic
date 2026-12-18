package com.castpic.ui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size

/** Where a photo with [aspectRatio] sits when fitted (letterboxed) inside [container]. */
fun fitRect(aspectRatio: Float, container: Size): Rect {
    if (container.width <= 0f || container.height <= 0f) return Rect.Zero
    val containerAspect = container.width / container.height
    val size = if (aspectRatio > containerAspect) {
        Size(container.width, container.width / aspectRatio)
    } else {
        Size(container.height * aspectRatio, container.height)
    }
    return Rect(Offset((container.width - size.width) / 2f, (container.height - size.height) / 2f), size)
}

fun lerp(a: Rect, b: Rect, t: Float) = Rect(
    a.left + (b.left - a.left) * t,
    a.top + (b.top - a.top) * t,
    a.right + (b.right - a.right) * t,
    a.bottom + (b.bottom - a.bottom) * t,
)

/** Scale [rect] by [scale] around [pivot], then move it by [offset]. */
fun Rect.scaleAround(pivot: Offset, scale: Float, offset: Offset = Offset.Zero) = Rect(
    pivot.x + (left - pivot.x) * scale + offset.x,
    pivot.y + (top - pivot.y) * scale + offset.y,
    pivot.x + (right - pivot.x) * scale + offset.x,
    pivot.y + (bottom - pivot.y) * scale + offset.y,
)
