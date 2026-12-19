package com.castpic.cast

import kotlin.math.roundToInt

/**
 * What part of a photo is on screen, independent of screen size and aspect ratio.
 *
 * @param scale zoom relative to "fit whole photo on screen" (1 = fit).
 * @param cx horizontal centre of the visible area, as a fraction of image width (0..1).
 * @param cy vertical centre of the visible area, as a fraction of image height (0..1).
 * @param px how far the view is panned across, from 0 (at the left edge) to 1 (at the right
 *   edge): the share of the hidden width that lies to the left. 0.5 when nothing is hidden.
 * @param py the same vertically, 0 at the top edge and 1 at the bottom.
 *
 * The TV places its own view by [px]/[py] rather than the centre. A portrait phone and a
 * landscape TV see different amounts of the photo at the same scale, so matching centres
 * leaves the TV short of an edge the phone is showing. Matching the pan position keeps
 * edges together: panned to the bottom on the phone means panned to the bottom on the TV.
 */
data class Viewport(
    val scale: Float,
    val cx: Float,
    val cy: Float,
    val px: Float,
    val py: Float,
) {
    companion object {
        val FIT = Viewport(1f, 0.5f, 0.5f, 0.5f, 0.5f)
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
        val px = panPosition(left, width, viewportWidth)
        val py = panPosition(top, height, viewportHeight)

        return Viewport(scale.round(3), cx.round(4), cy.round(4), px.round(4), py.round(4))
    }

    /** Share of the image's hidden length that lies before the viewport, or 0.5 if none is hidden. */
    private fun panPosition(start: Float, length: Float, viewportLength: Float): Float {
        val hiddenBefore = (-start).coerceAtLeast(0f)
        val hiddenAfter = (start + length - viewportLength).coerceAtLeast(0f)
        val hidden = hiddenBefore + hiddenAfter
        return if (hidden < 1f) 0.5f else hiddenBefore / hidden
    }

    private fun Float.round(decimals: Int): Float {
        var factor = 1f
        repeat(decimals) { factor *= 10f }
        return (this * factor).roundToInt() / factor
    }
}
