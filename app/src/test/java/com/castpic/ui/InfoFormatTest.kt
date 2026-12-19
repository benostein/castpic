package com.castpic.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import java.util.Locale

class InfoFormatTest {
    private val uk = Locale.UK

    @Test
    fun `file sizes`() {
        assertEquals("512 B", InfoFormat.fileSize(512, uk))
        assertEquals("843 KB", InfoFormat.fileSize(843_000, uk))
        assertEquals("2.4 MB", InfoFormat.fileSize(2_412_345, uk))
        assertEquals("12 MB", InfoFormat.fileSize(12_400_000, uk))
        assertEquals("1.0 MB", InfoFormat.fileSize(999_999, uk))
        assertEquals("1.2 GB", InfoFormat.fileSize(1_200_000_000, uk))
    }

    @Test
    fun `dimensions with megapixels for photos only`() {
        assertEquals("4032 × 3024 · 12.2 MP", InfoFormat.dimensions(4032, 3024, megapixels = true, locale = uk))
        assertEquals("1920 × 1080", InfoFormat.dimensions(1920, 1080, megapixels = false, locale = uk))
        assertNull(InfoFormat.dimensions(0, 0, megapixels = true, locale = uk))
    }

    @Test
    fun `camera doesn't repeat the make`() {
        assertEquals("Google Pixel 8", InfoFormat.camera("Google", "Pixel 8"))
        assertEquals("Google Pixel 8", InfoFormat.camera("Google", "Google Pixel 8"))
        assertEquals("Samsung SM-S918B", InfoFormat.camera("samsung", "SM-S918B"))
        assertEquals("Canon", InfoFormat.camera("Canon", null))
        assertNull(InfoFormat.camera(" ", null))
    }

    @Test
    fun `full exposure`() = assertEquals(
        "f/1.8 · 1/120s · ISO 100 · 26mm",
        InfoFormat.exposure(1.8, 1 / 120.0, 100, 26.0, uk),
    )

    @Test
    fun `partial exposure`() {
        assertEquals("f/2.0 · 6.9mm", InfoFormat.exposure(2.0, null, null, 6.86, uk))
        assertEquals("ISO 3200", InfoFormat.exposure(null, 0.0, 3200, null, uk))
        assertNull(InfoFormat.exposure(null, null, 0, null, uk))
    }

    @Test
    fun `slow shutters`() {
        assertEquals("0.5s", InfoFormat.shutter(0.5, uk))
        assertEquals("2s", InfoFormat.shutter(2.0, uk))
        assertEquals("1/4s", InfoFormat.shutter(0.25, uk))
    }

    @Test
    fun coordinates() {
        assertEquals("51.5074° N, 0.1278° W", InfoFormat.coordinates(51.50741, -0.12782, uk))
        assertEquals("33.8688° S, 151.2093° E", InfoFormat.coordinates(-33.86882, 151.20929, uk))
    }

    @Test
    fun `video locations`() {
        assertEquals(51.5074 to -0.1278, InfoFormat.parseIso6709("+51.5074-000.1278/"))
        assertEquals(-33.8688 to 151.2093, InfoFormat.parseIso6709("-33.8688+151.2093+012.300/"))
        assertNull(InfoFormat.parseIso6709("+00.0000+000.0000/"))
        assertNull(InfoFormat.parseIso6709("nonsense"))
        assertNull(InfoFormat.parseIso6709(null))
    }
}
