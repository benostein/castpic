package com.castpic.ui

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class ScrubberTest {
    @Test
    fun `runs at real speed when on target`() = assertEquals(10_016L, smoothPosition(10_000, 10_016, 16))

    @Test
    fun `eases towards a report that's ahead`() {
        val p = smoothPosition(10_000, 10_216, 16)
        assertTrue(p in 10_017 until 10_216)
    }

    @Test
    fun `holds rather than going back for a late report`() = assertEquals(10_000L, smoothPosition(10_000, 9_700, 16))

    @Test
    fun `jumps to a seek`() = assertEquals(60_000L, smoothPosition(10_000, 60_000, 16))

    @Test
    fun `jumps back to a seek`() = assertEquals(2_000L, smoothPosition(10_000, 2_000, 16))

    @Test
    fun `buckets short videos finely`() = assertEquals(1_300L, previewBucketMs(1_290, 10_000))

    @Test
    fun `buckets long videos to the second`() = assertEquals(65_000L, previewBucketMs(64_600, 3_600_000))

    @Test
    fun `prefetch order covers every step once, halving the gaps`() {
        val order = prefetchOrder(5)
        assertEquals(listOf(0f, 1f, 0.5f, 0.25f, 0.75f), order)
        val big = prefetchOrder(32)
        assertEquals(32, big.size)
        assertEquals(32, big.toSet().size)
        assertEquals(listOf(0f, 1f), big.take(2))
    }
}
