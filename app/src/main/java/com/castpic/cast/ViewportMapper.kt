package com.castpic.cast

import kotlin.math.roundToInt

/**
 * What part of a photo is on screen, independent of screen size and aspect ratio.
 *
 * @param scale zoom relative to "fit whole photo on screen" (1 = fit).
 * @param cx horizontal centre of the visible area, as a fraction of image width (0..1).
 * @param cy vertical centre of the visible area, as a fraction of image height (0..1).
 */
data class Viewport(val scale: Float, val cx: Float, val cy: Float) {
    companion object {
        val FIT = Viewport(1f, 0.5f, 0.5f)
    }
}

object ViewportMapper {

    /**
     * Converts where the image is drawn on the phone into a [Viewport].
     *
     * @param left, top, width, height bounds of the drawn (transformed) image, in viewport px.
     * @param viewportWidth, viewportHeight size of the area the image is shown in.
     * @return null when sizes aren't known yet.
     */
    fun fromBounds(
        left: Float,
        top: Float,
        width: Float,
        height: Float,
        viewportWidth: Float,
        viewportHeight: Float,
    ): Viewport? {
        if (width <= 0f || height <= 0f || viewportWidth <= 0f || viewportHeight <= 0f) return null

        val imageAspect = width / height
        val viewportAspect = viewportWidth / viewportHeight
        val fitWidth = if (imageAspect > viewportAspect) viewportWidth else viewportHeight * imageAspect

        // Rubber-banding can briefly dip below fit while pinching out; the TV doesn't need that.
        val scale = (width / fitWidth).coerceAtLeast(1f)
        val cx = ((viewportWidth / 2f - left) / width).coerceIn(0f, 1f)
        val cy = ((viewportHeight / 2f - top) / height).coerceIn(0f, 1f)

        return Viewport(scale.round(3), cx.round(4), cy.round(4))
    }

    private fun Float.round(decimals: Int): Float {
        var factor = 1f
        repeat(decimals) { factor *= 10f }
        return (this * factor).roundToInt() / factor
    }
}
