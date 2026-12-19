package com.castpic.cast

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class TvCodecsTest {
    @Test
    fun `H264 plays everywhere, HEVC only where reported`() {
        assertTrue(TvCodecs.H264_ONLY.canPlay("video/avc"))
        assertFalse(TvCodecs.H264_ONLY.canPlay("video/hevc"))
        assertTrue(TvCodecs(hevc = true).canPlay("video/hevc"))
    }

    @Test
    fun `unknown codecs are converted, an unreadable file is tried as is`() {
        assertFalse(TvCodecs(hevc = true, vp9 = true, av1 = true).canPlay("video/dolby-vision"))
        assertTrue(TvCodecs.H264_ONLY.canPlay(null))
    }

    @Test
    fun `hello and progress messages`() {
        assertEquals("""{"type":"hello"}""", Protocol.hello())
        assertEquals("""{"type":"progress","id":-3,"p":0.5}""", Protocol.progress(-3, 0.5f))
    }
}
