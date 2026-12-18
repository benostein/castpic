package com.castpic.server

import android.content.ContentUris
import android.content.Context
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.provider.MediaStore
import android.util.Log
import android.util.LruCache
import fi.iki.elonen.NanoHTTPD
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.util.UUID
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Serves gallery photos to the Chromecast over the LAN as resized JPEGs.
 * URLs carry a random token so other devices on the network can't browse the gallery.
 */
class PhotoServer(context: Context) {

    private val context = context.applicationContext
    private val token = UUID.randomUUID().toString().replace("-", "")
    private var httpd: Httpd? = null

    private val cache = object : LruCache<String, ByteArray>(48 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ByteArray) = value.size
    }

    @Synchronized
    fun start() {
        if (httpd != null) return
        httpd = Httpd().also { it.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true) }
        Log.i(TAG, "Photo server listening on port ${httpd?.listeningPort}")
    }

    @Synchronized
    fun stop() {
        httpd?.stop()
        httpd = null
        cache.evictAll()
    }

    /** URL the Chromecast can fetch, or null if the server isn't running or there's no LAN. */
    fun urlFor(photoId: Long): String? {
        val port = httpd?.listeningPort?.takeIf { it > 0 } ?: return null
        val ip = NetworkUtils.localIpv4(context) ?: return null
        return "http://$ip:$port/p/$token/$photoId.jpg"
    }

    /** Decodes a gallery photo (EXIF rotation applied) and re-encodes it as a JPEG. */
    fun encode(photoId: Long, maxEdge: Int = MAX_EDGE, quality: Int = 90): ByteArray {
        val key = "$photoId/$maxEdge/$quality"
        cache.get(key)?.let { return it }

        val uri = ContentUris.withAppendedId(MediaStore.Images.Media.EXTERNAL_CONTENT_URI, photoId)
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        val bitmap = ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val scale = min(1f, maxEdge / max(w, h).toFloat())
            if (scale < 1f) {
                decoder.setTargetSize(
                    (w * scale).roundToInt().coerceAtLeast(1),
                    (h * scale).roundToInt().coerceAtLeast(1),
                )
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
        val bytes = ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, quality, out)
            bitmap.recycle()
            out.toByteArray()
        }
        cache.put(key, bytes)
        return bytes
    }

    private inner class Httpd : NanoHTTPD(0) {
        private val path = Regex("^/p/([0-9a-f]+)/(\\d+)\\.jpg$")

        override fun serve(session: IHTTPSession): Response {
            if (session.method == Method.OPTIONS) {
                return newFixedLengthResponse(Response.Status.NO_CONTENT, MIME_PLAINTEXT, "").withCors()
            }
            val match = path.matchEntire(session.uri)
            if (match == null || match.groupValues[1] != token) {
                return newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Forbidden")
            }
            val id = match.groupValues[2].toLong()
            return try {
                val bytes = encode(id)
                newFixedLengthResponse(Response.Status.OK, "image/jpeg", ByteArrayInputStream(bytes), bytes.size.toLong())
                    .withCors()
                    .apply { addHeader("Cache-Control", "private, max-age=3600") }
            } catch (e: Exception) {
                Log.w(TAG, "Failed to serve photo $id", e)
                newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")
            }
        }

        private fun Response.withCors() = apply {
            addHeader("Access-Control-Allow-Origin", "*")
            addHeader("Access-Control-Allow-Methods", "GET, OPTIONS")
            addHeader("Access-Control-Allow-Headers", "*")
            // Chrome's Private Network Access check: HTTPS receiver page -> LAN address
            addHeader("Access-Control-Allow-Private-Network", "true")
        }
    }

    companion object {
        private const val TAG = "PhotoServer"

        /** Long edge cap, so 4K TVs stay sharp when zoomed in. */
        const val MAX_EDGE = 3840
    }
}
