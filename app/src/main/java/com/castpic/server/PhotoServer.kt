package com.castpic.server

import android.content.Context
import android.content.res.AssetFileDescriptor
import android.graphics.Bitmap
import android.graphics.ImageDecoder
import android.media.MediaMetadataRetriever
import android.net.ConnectivityManager
import android.net.LinkProperties
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.util.Log
import android.util.LruCache
import com.castpic.gallery.Photo
import fi.iki.elonen.NanoHTTPD
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import java.util.concurrent.CompletableFuture
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Serves gallery photos and videos to the Chromecast over the LAN.
 *
 * - Only items the app has just cast (and their neighbours) can be fetched, behind a
 *   per-session random token, on the LAN interface only.
 * - Each photo comes as a resized JPEG in two sizes: [PhotoSize.Standard] for a fast first
 *   frame on a 1080p TV, and [PhotoSize.High] which the TV fetches only once you zoom in far
 *   enough to need it. For a video, the JPEG is a still frame (the poster).
 * - Videos are streamed as-is with HTTP Range support, so the TV can seek.
 */
class PhotoServer(context: Context) {

    enum class PhotoSize(val maxEdge: Int, val quality: Int, val path: String) {
        Standard(1920, 85, "s"),
        High(3840, 85, "h"),
        Chunk(2560, 85, "c"),
    }

    private val context = context.applicationContext
    private val connectivity = this.context.getSystemService(ConnectivityManager::class.java)

    @Volatile private var token = newToken()
    @Volatile private var lanIp: String? = null
    private var httpd: Httpd? = null
    private var networkCallback: ConnectivityManager.NetworkCallback? = null

    /**
     * Recently cast items by id, newest last. Only these can be fetched. Kept whole because
     * shared items aren't in MediaStore, so their URIs can't be rebuilt from the id.
     */
    private val allowed = LinkedHashMap<Long, Photo>()
    /** Converted copies of videos the TV can't decode, served in place of the originals. */
    private val converted = ConcurrentHashMap<Long, File>()
    /** Ids the TV has actually requested, so we can tell "blocked" apart from "failed". */
    private val requested = ConcurrentHashMap.newKeySet<Long>()
    /** Encodes in progress, so concurrent requests for one photo share the work. */
    private val inFlight = ConcurrentHashMap<String, CompletableFuture<ByteArray>>()

    // Kept across sessions: reconnecting shouldn't re-encode everything.
    private val cache = object : LruCache<String, ByteArray>(64 * 1024 * 1024) {
        override fun sizeOf(key: String, value: ByteArray) = value.size
    }

    @Synchronized
    fun start() {
        if (httpd != null) return
        token = newToken()
        lanIp = NetworkUtils.localIpv4(context)
        startHttpd()
        registerNetworkCallback()
    }

    @Synchronized
    fun stop() {
        networkCallback?.let { runCatching { connectivity.unregisterNetworkCallback(it) } }
        networkCallback = null
        httpd?.stop()
        httpd = null
        synchronized(allowed) { allowed.clear() }
        requested.clear()
        converted.clear()
    }

    /** Lets the TV fetch these items (the one being shown plus neighbours to preload). */
    fun allow(items: Collection<Photo>) = synchronized(allowed) {
        items.forEach { allowed.remove(it.id); allowed[it.id] = it }
        while (allowed.size > MAX_ALLOWED) allowed.remove(allowed.keys.first())
    }

    /** Stops serving everything until the next [allow]. */
    fun disallowAll() {
        synchronized(allowed) { allowed.clear() }
        converted.clear()
    }

    private fun allowedItem(id: Long): Photo? = synchronized(allowed) { allowed[id] }

    private fun isVideo(id: Long): Boolean? = allowedItem(id)?.isVideo

    fun wasRequested(photoId: Long) = photoId in requested

    /** Serve [file] (an H.264 conversion) instead of video [id]'s original. */
    fun useConverted(id: Long, file: File) {
        converted[id] = file
    }

    /** Converted files the TV may still fetch, which mustn't be evicted from the cache. */
    fun convertedFiles(): Set<File> = converted.values.toSet()

    /** URL the Chromecast can fetch, or null if the server isn't running or there's no LAN. */
    fun urlFor(photoId: Long, size: PhotoSize = PhotoSize.Standard): String? {
        val port = httpd?.listeningPort?.takeIf { it > 0 } ?: return null
        val ip = lanIp ?: return null
        return "http://$ip:$port/p/$token/${size.path}/$photoId.jpg"
    }

    /** Streaming URL for a video, or null if the server isn't running or there's no LAN. */
    fun videoUrlFor(videoId: Long): String? {
        val port = httpd?.listeningPort?.takeIf { it > 0 } ?: return null
        val ip = lanIp ?: return null
        return "http://$ip:$port/v/$token/$videoId"
    }

    /**
     * Decodes a gallery photo (EXIF rotation applied), or a still frame of a video, and
     * re-encodes it as a JPEG. The id must have been [allow]ed.
     */
    fun encode(photoId: Long, size: PhotoSize): ByteArray {
        val key = "$photoId/${size.name}"
        cache.get(key)?.let { return it }
        val mine = CompletableFuture<ByteArray>()
        val existing = inFlight.putIfAbsent(key, mine)
        if (existing != null) return existing.get()
        try {
            val bytes = decodeAndCompress(photoId, size)
            cache.put(key, bytes)
            mine.complete(bytes)
            return bytes
        } catch (e: Throwable) {
            mine.completeExceptionally(e)
            throw e
        } finally {
            inFlight.remove(key)
        }
    }

    private fun decodeAndCompress(photoId: Long, size: PhotoSize): ByteArray {
        val item = allowedItem(photoId) ?: error("Photo $photoId isn't allowed")
        val bitmap = if (item.isVideo) videoFrame(item.uri, size) else decodePhoto(item.uri, size)
        return ByteArrayOutputStream().use { out ->
            bitmap.compress(Bitmap.CompressFormat.JPEG, size.quality, out)
            bitmap.recycle()
            out.toByteArray()
        }
    }

    private fun decodePhoto(uri: Uri, size: PhotoSize): Bitmap {
        val source = ImageDecoder.createSource(context.contentResolver, uri)
        return ImageDecoder.decodeBitmap(source) { decoder, info, _ ->
            val w = info.size.width
            val h = info.size.height
            val scale = min(1f, size.maxEdge / max(w, h).toFloat())
            if (scale < 1f) {
                decoder.setTargetSize(
                    (w * scale).roundToInt().coerceAtLeast(1),
                    (h * scale).roundToInt().coerceAtLeast(1),
                )
            }
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        }
    }

    /** A representative frame (the one the system picks for thumbnails), rotation applied. */
    private fun videoFrame(uri: Uri, size: PhotoSize): Bitmap {
        val retriever = MediaMetadataRetriever()
        try {
            retriever.setDataSource(context, uri)
            return retriever.getScaledFrameAtTime(-1, MediaMetadataRetriever.OPTION_CLOSEST_SYNC, size.maxEdge, size.maxEdge)
                ?: error("No frame in video $uri")
        } finally {
            retriever.release()
        }
    }

    private fun startHttpd() {
        val ip = lanIp
        // Bind to the LAN address only, not mobile data or other interfaces.
        httpd = Httpd(ip).also { it.start(NanoHTTPD.SOCKET_READ_TIMEOUT, true) }
        Log.i(TAG, "Photo server on ${ip ?: "all interfaces"}:${httpd?.listeningPort}")
    }

    /** Follows Wi-Fi address changes; the server is rebound so new URLs work. */
    private fun registerNetworkCallback() {
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onLinkPropertiesChanged(network: Network, linkProperties: LinkProperties) = refreshIp()
            override fun onLost(network: Network) = refreshIp()
        }
        val request = NetworkRequest.Builder()
            .addTransportType(NetworkCapabilities.TRANSPORT_WIFI)
            .addTransportType(NetworkCapabilities.TRANSPORT_ETHERNET)
            .build()
        runCatching { connectivity.registerNetworkCallback(request, callback) }
            .onSuccess { networkCallback = callback }
    }

    @Synchronized
    private fun refreshIp() {
        if (httpd == null) return
        val ip = NetworkUtils.localIpv4(context)
        if (ip == lanIp) return
        Log.i(TAG, "LAN address changed: $lanIp -> $ip")
        lanIp = ip
        httpd?.stop()
        startHttpd()
    }

    private inner class Httpd(hostname: String?) : NanoHTTPD(hostname, 0) {
        // Ids can be negative: items shared in from other apps (see Photo.isExternal).
        private val path = Regex("^/p/([0-9a-f]+)/([shc])/(-?\\d+)\\.jpg$")
        private val videoPath = Regex("^/v/([0-9a-f]+)/(-?\\d+)$")

        override fun serve(session: IHTTPSession): Response {
            if (session.method == Method.OPTIONS) {
                return newFixedLengthResponse(Response.Status.NO_CONTENT, MIME_PLAINTEXT, "").withPna()
            }
            videoPath.matchEntire(session.uri)?.let { match ->
                if (match.groupValues[1] != token) return forbidden()
                val id = match.groupValues[2].toLong()
                if (isVideo(id) != true) return forbidden()
                requested += id
                return serveVideo(id, session.headers["range"])
            }
            val match = path.matchEntire(session.uri)
            if (match == null || match.groupValues[1] != token) return forbidden()
            val id = match.groupValues[3].toLong()
            if (isVideo(id) == null) return forbidden()
            val size = PhotoSize.entries.first { it.path == match.groupValues[2] }
            requested += id
            return try {
                val bytes = encode(id, size)
                newFixedLengthResponse(Response.Status.OK, "image/jpeg", ByteArrayInputStream(bytes), bytes.size.toLong())
                    .withPna()
                    .apply { addHeader("Cache-Control", "private, max-age=3600") }
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to serve photo $id", e)
                notFound()
            }
        }

        /** Streams the original file. The TV asks for byte ranges as it plays and seeks. */
        private fun serveVideo(id: Long, rangeHeader: String?): Response {
            val uri = allowedItem(id)?.uri ?: return forbidden()
            val file = converted[id]
            val afd = try {
                if (file != null) {
                    AssetFileDescriptor(ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY), 0, file.length())
                } else {
                    context.contentResolver.openAssetFileDescriptor(uri, "r")
                }
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't open video $id", e)
                null
            } ?: return notFound()
            val length = afd.length.takeIf { it >= 0 } ?: afd.parcelFileDescriptor.statSize
            val mime = if (file != null) "video/mp4" else context.contentResolver.getType(uri) ?: "video/mp4"
            val range = HttpRange.parse(rangeHeader, length)
            val stream = afd.createInputStream() // closes afd when NanoHTTPD closes the response
            return try {
                var toSkip = range?.first ?: 0L
                while (toSkip > 0) {
                    val skipped = stream.skip(toSkip)
                    if (skipped <= 0) error("Couldn't seek video $id")
                    toSkip -= skipped
                }
                val response = if (range == null) {
                    newFixedLengthResponse(Response.Status.OK, mime, stream, length)
                } else {
                    newFixedLengthResponse(Response.Status.PARTIAL_CONTENT, mime, stream, range.last - range.first + 1)
                        .apply { addHeader("Content-Range", "bytes ${range.first}-${range.last}/$length") }
                }
                response.withPna().apply {
                    addHeader("Accept-Ranges", "bytes")
                    addHeader("Cache-Control", "private, max-age=3600")
                }
            } catch (e: Throwable) {
                Log.w(TAG, "Failed to serve video $id", e)
                runCatching { stream.close() }
                notFound()
            }
        }

        private fun notFound() = newFixedLengthResponse(Response.Status.NOT_FOUND, MIME_PLAINTEXT, "Not found")

        private fun forbidden() = newFixedLengthResponse(Response.Status.FORBIDDEN, MIME_PLAINTEXT, "Forbidden")

        // Chrome's Private Network Access check: HTTPS receiver page -> LAN address.
        // <img> and <video> loads aren't CORS requests, so no Allow-Origin is needed.
        private fun Response.withPna() = apply { addHeader("Access-Control-Allow-Private-Network", "true") }
    }

    companion object {
        private const val TAG = "PhotoServer"
        private const val MAX_ALLOWED = 12

        private fun newToken() = UUID.randomUUID().toString().replace("-", "")
    }
}
