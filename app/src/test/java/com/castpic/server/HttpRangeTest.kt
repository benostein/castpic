package com.castpic.server

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HttpRangeTest {

    @Test
    fun `open-ended range`() = assertEquals(0L..999L, HttpRange.parse("bytes=0-", 1000))

    @Test
    fun `bounded range`() = assertEquals(100L..199L, HttpRange.parse("bytes=100-199", 1000))

    @Test
    fun `end past the file is clamped`() = assertEquals(900L..999L, HttpRange.parse("bytes=900-5000", 1000))

    @Test
    fun suffix() = assertEquals(800L..999L, HttpRange.parse("bytes=-200", 1000))

    @Test
    fun `suffix longer than the file`() = assertEquals(0L..999L, HttpRange.parse("bytes=-5000", 1000))

    @Test
    fun `no header`() = assertNull(HttpRange.parse(null, 1000))

    @Test
    fun `start past the end`() = assertNull(HttpRange.parse("bytes=1000-", 1000))

    @Test
    fun `multiple ranges are ignored`() = assertNull(HttpRange.parse("bytes=0-1,5-9", 1000))

    @Test
    fun `backwards range`() = assertNull(HttpRange.parse("bytes=500-100", 1000))
}
