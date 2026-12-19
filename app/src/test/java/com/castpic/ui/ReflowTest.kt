package com.castpic.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class ReflowTest {
    @Test
    fun joinsHardWrappedLinesWithinParagraphs() {
        assertEquals("one two three\n\nfour", reflow("one two\n  three\n\nfour\n"))
    }

    @Test
    fun dropsRulesAndHandlesWindowsLineEndings() {
        assertEquals("Title\n\nBody text", reflow("-----\r\nTitle\r\n-----\r\n\r\nBody\r\ntext\r\n"))
    }
}
