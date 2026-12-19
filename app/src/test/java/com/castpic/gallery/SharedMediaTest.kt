package com.castpic.gallery

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedMediaTest {
    @Test fun classifiesImagesAndVideos() {
        assertEquals(MediaKind.Image, mediaKind("image/jpeg"))
        assertEquals(MediaKind.Video, mediaKind("video/mp4"))
        assertEquals(MediaKind.Image, mediaKind(" IMAGE/HEIC "))
    }

    @Test fun skipsTypesThatDontSay() {
        // e.g. a FileProvider reporting octet-stream, then a mixed share's */*, then the file name.
        assertEquals(MediaKind.Video, mediaKind("application/octet-stream", "*/*", "video/quicktime"))
        assertEquals(MediaKind.Image, mediaKind(null, "image/*"))
    }

    @Test fun providerTypeWinsOverShareType() {
        assertEquals(MediaKind.Video, mediaKind("video/mp4", "image/*"))
    }

    @Test fun rejectsNonMedia() {
        assertNull(mediaKind("application/pdf", "*/*", null))
        assertNull(mediaKind())
    }

    @Test fun externalIdsAreNegativeAndNeverRepeat() {
        val ids = List(100) { ExternalIds.next() }
        assertTrue(ids.all { it < 0 })
        assertEquals(ids.size, ids.toSet().size)
    }

    @Test fun displaySizeSwapsForQuarterTurns() {
        assertEquals(4000 to 3000, displaySize(4000, 3000, 0))
        assertEquals(3000 to 4000, displaySize(4000, 3000, 90))
        assertEquals(4000 to 3000, displaySize(4000, 3000, 180))
        assertEquals(3000 to 4000, displaySize(4000, 3000, 270))
        assertEquals(3000 to 4000, displaySize(4000, 3000, -90))
    }
}
