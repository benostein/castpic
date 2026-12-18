package com.castpic.cast

import org.junit.Assert.assertEquals
import org.junit.Test

class ProtocolTest {

    @Test
    fun load() {
        assertEquals(
            """{"type":"load","id":7,"url":"http://10.0.0.2:1234/p/t/s/7.jpg","hiUrl":"h","preload":["a","b"],"dir":1}""",
            Protocol.load(7, "http://10.0.0.2:1234/p/t/s/7.jpg", "h", listOf("a", "b"), dir = 1),
        )
    }

    @Test
    fun `load without preload`() {
        assertEquals("""{"type":"load","id":1,"url":"u","hiUrl":"h","preload":[],"dir":0}""", Protocol.load(1, "u", "h", emptyList()))
    }

    @Test
    fun view() {
        assertEquals(
            """{"type":"view","id":3,"scale":2.5,"cx":0.25,"cy":0.75}""",
            Protocol.view(3, Viewport(2.5f, 0.25f, 0.75f)),
        )
    }

    @Test
    fun chunk() {
        assertEquals(
            """{"type":"chunk","id":9,"i":0,"n":2,"dir":-1,"data":"QUJD"}""",
            Protocol.chunk(9, 0, 2, "QUJD", dir = -1),
        )
    }

    @Test
    fun `strings are escaped`() {
        assertEquals("\"a\\\"b\\\\c\\n\\u0001\"", Protocol.str("a\"b\\c\n\u0001"))
    }
}
