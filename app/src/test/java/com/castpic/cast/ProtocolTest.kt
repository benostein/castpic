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
            """{"type":"view","id":3,"scale":2.5,"cx":0.25,"cy":0.75,"px":0.0,"py":1.0}""",
            Protocol.view(3, Viewport(2.5f, 0.25f, 0.75f, 0f, 1f)),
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
    fun video() {
        assertEquals(
            """{"type":"video","id":4,"url":"http://h/v/t/4","poster":"p","dir":-1}""",
            Protocol.video(4, "http://h/v/t/4", "p", dir = -1),
        )
    }

    @Test
    fun `playback controls`() {
        assertEquals("""{"type":"play","id":4}""", Protocol.play(4))
        assertEquals("""{"type":"pause","id":4}""", Protocol.pause(4))
        assertEquals("""{"type":"seek","id":4,"t":61500}""", Protocol.seek(4, 61_500))
    }

    @Test
    fun `session and progress messages`() {
        assertEquals("""{"type":"hello"}""", Protocol.hello())
        assertEquals("""{"type":"clear"}""", Protocol.clear())
        assertEquals("""{"type":"progress","id":4,"p":0.5}""", Protocol.progress(4, 0.5f))
        assertEquals("""{"type":"progress","id":4,"p":-1.0}""", Protocol.progressFailed(4))
    }

    @Test
    fun `strings are escaped`() {
        assertEquals("\"a\\\"b\\\\c\\n\\u0001\"", Protocol.str("a\"b\\c\n\u0001"))
    }
}
