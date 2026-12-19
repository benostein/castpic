package com.castpic.cast

/**
 * Messages on the custom Cast channel. Kept as hand-built JSON so it's testable on the JVM
 * without Android's org.json stubs.
 */
object Protocol {
    const val NAMESPACE = "urn:x-cast:com.castpic.view"

    /** Raw bytes per chunk. Base64 makes this ~60KB, under Cast's 64KB message limit. */
    const val CHUNK_BYTES = 45_000

    /**
     * @param url 1080p-friendly version shown first.
     * @param hiUrl full-resolution version the TV fetches once zoomed in far enough.
     * @param dir swipe direction for the TV's transition: 1 next, -1 previous, 0 jump.
     */
    fun load(id: Long, url: String, hiUrl: String, preload: List<String>, dir: Int = 0): String =
        """{"type":"load","id":$id,"url":${str(url)},"hiUrl":${str(hiUrl)},""" +
            """"preload":[${preload.joinToString(",") { str(it) }}],"dir":$dir}"""

    /**
     * Play a video on the TV. It starts playing as soon as it can.
     * @param poster still frame shown while the video buffers.
     */
    fun video(id: Long, url: String, poster: String, dir: Int = 0): String =
        """{"type":"video","id":$id,"url":${str(url)},"poster":${str(poster)},"dir":$dir}"""

    fun play(id: Long): String = """{"type":"play","id":$id}"""

    fun pause(id: Long): String = """{"type":"pause","id":$id}"""

    fun seek(id: Long, positionMs: Long): String = """{"type":"seek","id":$id,"t":$positionMs}"""

    /** Asks the receiver which video codecs it can decode; it replies with `caps`. */
    fun hello(): String = """{"type":"hello"}"""

    /** Nothing to show any more: the TV goes back to its splash. */
    fun clear(): String = """{"type":"clear"}"""

    /** Conversion progress for video [id], 0 to 1, shown as a line on the TV. */
    fun progress(id: Long, fraction: Float): String = """{"type":"progress","id":$id,"p":$fraction}"""

    /** Hides the TV's progress line for video [id]: the conversion failed, so the still stays. */
    fun progressFailed(id: Long): String = progress(id, -1f)

    fun view(id: Long, v: Viewport): String =
        """{"type":"view","id":$id,"scale":${v.scale},"cx":${v.cx},"cy":${v.cy},"px":${v.px},"py":${v.py}}"""

    fun chunk(id: Long, index: Int, count: Int, base64: String, dir: Int = 0): String =
        """{"type":"chunk","id":$id,"i":$index,"n":$count,"dir":$dir,"data":${str(base64)}}"""

    internal fun str(s: String): String = buildString(s.length + 2) {
        append('"')
        for (c in s) {
            when (c) {
                '"' -> append("\\\"")
                '\\' -> append("\\\\")
                '\n' -> append("\\n")
                '\r' -> append("\\r")
                '\t' -> append("\\t")
                else -> if (c < ' ') append("\\u%04x".format(c.code)) else append(c)
            }
        }
        append('"')
    }
}
