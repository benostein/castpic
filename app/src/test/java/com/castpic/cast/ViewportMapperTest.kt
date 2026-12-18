package com.castpic.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class ViewportMapperTest {

    private fun assertViewport(expected: Viewport, actual: Viewport?) {
        requireNotNull(actual)
        assertEquals("scale", expected.scale, actual.scale, 0.001f)
        assertEquals("cx", expected.cx, actual.cx, 0.001f)
        assertEquals("cy", expected.cy, actual.cy, 0.001f)
    }

    @Test
    fun `landscape photo fitted on portrait phone is FIT`() {
        // 1000x2000 phone, 4:3 photo fitted to width: 1000x750, centred vertically
        val v = ViewportMapper.fromBounds(0f, 625f, 1000f, 750f, 1000f, 2000f)
        assertViewport(Viewport.FIT, v)
    }

    @Test
    fun `portrait photo fitted on portrait phone is FIT`() {
        // 1000x2000 phone, 3:4 photo fitted to... width is limiting: 1000x1333
        val v = ViewportMapper.fromBounds(0f, 333.5f, 1000f, 1333f, 1000f, 2000f)
        assertViewport(Viewport.FIT, v)
    }

    @Test
    fun `tall photo limited by height is FIT`() {
        // 1:4 photo on 1000x2000 phone: 500x2000 centred horizontally
        val v = ViewportMapper.fromBounds(250f, 0f, 500f, 2000f, 1000f, 2000f)
        assertViewport(Viewport.FIT, v)
    }

    @Test
    fun `zoomed 2x on centre`() {
        // 4:3 photo at 2x on 1000x2000 phone: 2000x1500, centred
        val v = ViewportMapper.fromBounds(-500f, 250f, 2000f, 1500f, 1000f, 2000f)
        assertViewport(Viewport(2f, 0.5f, 0.5f), v)
    }

    @Test
    fun `zoomed 4x panned to top left corner`() {
        // 4000x3000 drawn at (0,0): screen centre (500,1000) is at 0.125, 0.333 of the image
        val v = ViewportMapper.fromBounds(0f, 0f, 4000f, 3000f, 1000f, 2000f)
        assertViewport(Viewport(4f, 0.125f, 0.3333f), v)
    }

    @Test
    fun `zoomed 4x panned to bottom right corner`() {
        val v = ViewportMapper.fromBounds(-3000f, -1000f, 4000f, 3000f, 1000f, 2000f)
        assertViewport(Viewport(4f, 0.875f, 0.6667f), v)
    }

    @Test
    fun `landscape phone uses height as fit limit`() {
        // 2000x1000 phone, 4:3 photo fitted by height: 1333x1000, zoom 3x -> 4000x3000
        val v = ViewportMapper.fromBounds(-1000f, -1000f, 4000f, 3000f, 2000f, 1000f)
        assertViewport(Viewport(3f, 0.5f, 0.5f), v)
    }

    @Test
    fun `scale below fit is clamped to 1`() {
        val v = ViewportMapper.fromBounds(100f, 700f, 800f, 600f, 1000f, 2000f)
        assertEquals(1f, v!!.scale, 0f)
    }

    @Test
    fun `unknown sizes give null`() {
        assertNull(ViewportMapper.fromBounds(0f, 0f, 0f, 0f, 1000f, 2000f))
        assertNull(ViewportMapper.fromBounds(0f, 0f, 100f, 100f, 0f, 0f))
    }
}
