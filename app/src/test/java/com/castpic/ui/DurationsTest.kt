package com.castpic.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class DurationsTest {
    @Test
    fun seconds() = assertEquals("0:42", formatDuration(42_000))

    @Test
    fun `rounds to the nearest second`() = assertEquals("0:03", formatDuration(2_600))

    @Test
    fun minutes() = assertEquals("12:05", formatDuration(725_000))

    @Test
    fun hours() = assertEquals("1:02:05", formatDuration(3_725_000))

    @Test
    fun negative() = assertEquals("0:00", formatDuration(-5))
}
