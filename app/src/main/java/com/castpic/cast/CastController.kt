package com.castpic.cast

import android.content.Context
import android.os.SystemClock
import android.util.Base64
import android.util.Log
import com.castpic.gallery.Photo
import com.castpic.server.PhotoServer
import com.castpic.server.PhotoServer.PhotoSize
import androidx.mediarouter.media.MediaRouteSelector
import com.google.android.gms.cast.Cast
import com.google.android.gms.cast.framework.CastState
import com.google.android.gms.cast.framework.CastStateListener
import com.google.android.gms.cast.framework.CastContext
import com.google.android.gms.cast.framework.CastSession
import com.google.android.gms.cast.framework.SessionManagerListener
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.launch
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import org.json.JSONObject
import kotlin.coroutines.resume

/**
 * Owns the Cast session: tells the receiver which photo or video to show, mirrors the
 * zoom/pan of photos and relays play/pause/seek for videos.
 *
 * Images normally go over the local HTTP server. If the receiver reports that it can't
 * load one (e.g. mixed-content blocking), we switch to sending JPEG chunks over the
 * Cast channel for the rest of the session. Videos can't go that way, so the TV then
 * shows a still frame of them instead, as it does for videos it can't decode.
 */
class CastController private constructor(context: Context) {

    private val app = context.applicationContext
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val server = PhotoServer(app)
    private val castContext: CastContext? = try {
        @Suppress("DEPRECATION")
        CastContext.getSharedInstance(app)
    } catch (e: Exception) {
        Log.e(TAG, "Cast unavailable (no Play services?)", e)
        null
    }

    private val _deviceName = MutableStateFlow<String?>(null)
    /** Friendly name of the connected Chromecast, or null when not casting. */
    val deviceName: StateFlow<String?> = _deviceName.asStateFlow()

    private val _castState = MutableStateFlow(castContext?.castState ?: CastState.NO_DEVICES_AVAILABLE)
    /** One of [CastState]: no devices, not connected, connecting, connected. */
    val castState: StateFlow<Int> = _castState.asStateFlow()

    private val _castingPhotoId = MutableStateFlow<Long?>(null)
    /** Photo currently on the TV, or null. */
    val castingPhotoId: StateFlow<Long?> = _castingPhotoId.asStateFlow()

    private val _remoteVideo = MutableStateFlow<RemoteVideo?>(null)
    /** Playback on the TV when the item there is a video, else null. */
    val remoteVideo: StateFlow<RemoteVideo?> = _remoteVideo.asStateFlow()

    private val _volume = MutableStateFlow(0f)
    /** The TV's volume, 0 to 1. */
    val volume: StateFlow<Float> = _volume.asStateFlow()

    private val volumeListener = object : Cast.Listener() {
        override fun onVolumeChanged() {
            session?.let { _volume.value = it.volume.toFloat() }
        }
    }

    private var session: CastSession? = null
    private var current: LoadRequest? = null
    private var lastView: ViewUpdate? = null
    private var useChunks = false
    private var chunkJob: Job? = null

    /** Latest view; the collector below sends at most ~30 per second and always the newest. */
    private val pendingView = MutableStateFlow<ViewUpdate?>(null)

    private data class LoadRequest(val item: Photo, val neighbours: List<Photo>, val dir: Int) {
        val id get() = item.id
    }
    private data class ViewUpdate(val id: Long, val viewport: Viewport)

    init {
        castContext?.addCastStateListener(CastStateListener { _castState.value = it })
        castContext?.sessionManager?.addSessionManagerListener(SessionListener(), CastSession::class.java)
        castContext?.sessionManager?.currentCastSession?.takeIf { it.isConnected }?.let(::attach)

        scope.launch {
            pendingView.filterNotNull().collect { update ->
                if (update.id == current?.id) {
                    send(Protocol.view(update.id, update.viewport))
                    lastView = update
                }
                delay(VIEW_INTERVAL_MS)
            }
        }
    }

    val isCasting: Boolean get() = session?.isConnected == true

    /** Which devices can run our receiver, for discovering them with MediaRouter. Null without Cast. */
    val routeSelector: MediaRouteSelector? get() = castContext?.mergedSelector

    /**
     * Show [item] on the TV and let it preload the neighbouring photos. Resets zoom to fit;
     * videos start playing.
     * @param dir 1 if the user swiped to the next item, -1 for previous, 0 otherwise.
     */
    fun show(item: Photo, neighbours: List<Photo> = emptyList(), dir: Int = 0) {
        if (current?.id == item.id) return
        current = LoadRequest(item, neighbours, dir)
        lastView = null
        _remoteVideo.value = if (item.isVideo) RemoteVideo(item.id, SystemClock.elapsedRealtime()) else null
        if (isCasting) _castingPhotoId.value = item.id
        sendCurrent()
    }

    fun play(videoId: Long) = control(videoId, Protocol.play(videoId)) { it.copy(playing = true) }

    fun pause(videoId: Long) = control(videoId, Protocol.pause(videoId)) { it.copy(playing = false) }

    fun seekTo(videoId: Long, positionMs: Long) =
        control(videoId, Protocol.seek(videoId, positionMs)) { it.copy(positionMs = positionMs) }

    /** Sends a playback command and updates the state straight away; the TV's next report confirms it. */
    private inline fun control(videoId: Long, json: String, optimistic: (RemoteVideo) -> RemoteVideo) {
        val state = _remoteVideo.value?.takeIf { it.id == videoId && !it.failed } ?: return
        send(json)
        val now = SystemClock.elapsedRealtime()
        _remoteVideo.value = optimistic(state.copy(positionMs = state.positionAt(now), measuredAt = now))
    }

    fun stop() {
        castContext?.sessionManager?.endCurrentSession(true)
    }

    private var volumeTarget = 0.0
    private var volumeChangedAt = 0L

    /** Steps the TV's volume up or down, e.g. from the phone's volume buttons. */
    fun stepVolume(up: Boolean) {
        val s = session?.takeIf { it.isConnected } ?: return
        // The session's volume lags behind while a change is in flight, so a held button
        // builds on the last value we asked for rather than re-reading a stale one.
        val recent = SystemClock.elapsedRealtime() - volumeChangedAt < VOLUME_SETTLE_MS
        val from = if (recent) volumeTarget else s.volume
        setVolume((from + if (up) VOLUME_STEP else -VOLUME_STEP).toFloat(), unmute = up)
    }

    /** Sets the TV's volume, 0 to 1. */
    fun setVolume(level: Float, unmute: Boolean = true) {
        val s = session?.takeIf { it.isConnected } ?: return
        volumeTarget = level.toDouble().coerceIn(0.0, 1.0)
        volumeChangedAt = SystemClock.elapsedRealtime()
        _volume.value = volumeTarget.toFloat()
        try {
            if (unmute && s.isMute) s.setMute(false)
            s.setVolume(volumeTarget)
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't change the TV's volume", e)
        }
    }

    fun updateView(photoId: Long, viewport: Viewport) {
        pendingView.value = ViewUpdate(photoId, viewport)
    }

    private fun sendCurrent() {
        val req = current ?: return
        if (!isCasting) return
        chunkJob?.cancel()
        server.allow(listOf(req.item) + req.neighbours)
        if (useChunks) {
            // A video's still frame goes the same way; the video itself is too big.
            if (req.item.isVideo) markVideoFailed(req.id)
            chunkJob = scope.launch { sendChunked(req.id, req.dir) }
            return
        }
        val url = server.urlFor(req.id, PhotoSize.Standard)
        val hiUrl = server.urlFor(req.id, PhotoSize.High)
        val videoUrl = server.videoUrlFor(req.id)
        if (url == null || hiUrl == null || videoUrl == null) {
            // Usually a brief Wi-Fi hiccup; the next photo will try again.
            Log.w(TAG, "No LAN address for the photo server right now")
            return
        }
        if (req.item.isVideo && _remoteVideo.value?.failed != true) {
            send(Protocol.video(req.id, videoUrl, url, req.dir))
            return
        }
        // Photos, and still frames of videos the TV couldn't play. Only photos are preloaded.
        val preload = req.neighbours.filterNot { it.isVideo }.mapNotNull { server.urlFor(it.id) }
        send(Protocol.load(req.id, url, hiUrl, preload, req.dir))
        lastView?.let { send(Protocol.view(it.id, it.viewport)) }
    }

    private fun markVideoFailed(id: Long) {
        val state = _remoteVideo.value?.takeIf { it.id == id } ?: return
        _remoteVideo.value = state.copy(playing = false, failed = true)
    }

    private suspend fun sendChunked(id: Long, dir: Int) {
        val bytes = try {
            withContext(Dispatchers.IO) { server.encode(id, PhotoSize.Chunk) }
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't encode photo $id", e)
            return
        }
        val count = (bytes.size + Protocol.CHUNK_BYTES - 1) / Protocol.CHUNK_BYTES
        for (i in 0 until count) {
            val start = i * Protocol.CHUNK_BYTES
            val end = minOf(bytes.size, start + Protocol.CHUNK_BYTES)
            val b64 = Base64.encodeToString(bytes, start, end - start, Base64.NO_WRAP)
            if (!sendAndAwait(Protocol.chunk(id, i, count, b64, dir))) return
        }
        lastView?.takeIf { it.id == id }?.let { send(Protocol.view(it.id, it.viewport)) }
    }

    private fun send(json: String) {
        val s = session?.takeIf { it.isConnected } ?: return
        try {
            s.sendMessage(Protocol.NAMESPACE, json)
        } catch (e: Exception) {
            Log.w(TAG, "sendMessage failed", e)
        }
    }

    /** Sends and waits for the Cast SDK to accept it, so big transfers don't flood the socket. */
    private suspend fun sendAndAwait(json: String): Boolean {
        val s = session?.takeIf { it.isConnected } ?: return false
        return suspendCancellableCoroutine { cont ->
            try {
                s.sendMessage(Protocol.NAMESPACE, json).setResultCallback { status ->
                    if (cont.isActive) cont.resume(status.isSuccess)
                }
            } catch (e: Exception) {
                Log.w(TAG, "sendMessage failed", e)
                if (cont.isActive) cont.resume(false)
            }
        }
    }

    private fun onReceiverMessage(message: String) {
        val json = try { JSONObject(message) } catch (e: Exception) { return }
        val id = json.optLong("id", -1)
        val req = current
        when (json.optString("type")) {
            "error" -> if (req != null && id == req.id && !useChunks) {
                if (server.wasRequested(id)) {
                    // The TV reached us, so HTTP works; this item itself failed (deleted, odd format,
                    // or a video codec the TV can't decode). Show a video's still frame instead.
                    if (req.item.isVideo && _remoteVideo.value?.failed == false) {
                        Log.w(TAG, "Receiver couldn't play video $id; showing a still frame")
                        markVideoFailed(id)
                        sendCurrent()
                    } else {
                        Log.w(TAG, "Receiver couldn't show $id; skipping it")
                    }
                } else {
                    Log.w(TAG, "Receiver couldn't reach the phone over HTTP, switching to Cast channel transfer")
                    useChunks = true
                    sendCurrent()
                }
            }
            "loaded" -> Log.d(TAG, "Receiver showing $id")
            "status" -> {
                val state = _remoteVideo.value?.takeIf { it.id == id && !it.failed } ?: return
                _remoteVideo.value = state.copy(
                    positionMs = json.optLong("t", state.positionMs),
                    durationMs = json.optLong("d", state.durationMs),
                    playing = json.optBoolean("playing", state.playing),
                    measuredAt = SystemClock.elapsedRealtime(),
                )
            }
        }
    }

    private fun attach(s: CastSession) {
        session = s
        _deviceName.value = s.castDevice?.friendlyName ?: "Chromecast"
        server.start()
        _volume.value = runCatching { s.volume.toFloat() }.getOrDefault(0f)
        s.removeCastListener(volumeListener) // attach runs again when a session resumes
        s.addCastListener(volumeListener)
        try {
            s.setMessageReceivedCallbacks(Protocol.NAMESPACE) { _, _, message ->
                scope.launch { onReceiverMessage(message) }
            }
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't register message callback", e)
        }
        sendCurrent()
    }

    private fun detach() {
        chunkJob?.cancel()
        session?.let { s ->
            runCatching { s.removeMessageReceivedCallbacks(Protocol.NAMESPACE) }
            s.removeCastListener(volumeListener)
        }
        session = null
        _deviceName.value = null
        _castingPhotoId.value = null
        _remoteVideo.value = null
        useChunks = false
        current = null
        lastView = null
        server.stop()
    }

    private inner class SessionListener : SessionManagerListener<CastSession> {
        override fun onSessionStarted(session: CastSession, sessionId: String) = attach(session)
        override fun onSessionResumed(session: CastSession, wasSuspended: Boolean) = attach(session)
        override fun onSessionEnded(session: CastSession, error: Int) = detach()
        override fun onSessionStartFailed(session: CastSession, error: Int) = detach()
        override fun onSessionResumeFailed(session: CastSession, error: Int) = detach()
        override fun onSessionSuspended(session: CastSession, reason: Int) {}
        override fun onSessionStarting(session: CastSession) {}
        override fun onSessionEnding(session: CastSession) {}
        override fun onSessionResuming(session: CastSession, sessionId: String) {}
    }

    companion object {
        private const val TAG = "CastController"
        private const val VIEW_INTERVAL_MS = 33L
        private const val VOLUME_STEP = 0.05
        private const val VOLUME_SETTLE_MS = 1000L

        @Volatile private var instance: CastController? = null

        fun get(context: Context): CastController =
            instance ?: synchronized(this) { instance ?: CastController(context).also { instance = it } }
    }
}
