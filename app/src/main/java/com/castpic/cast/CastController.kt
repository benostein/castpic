package com.castpic.cast

import android.content.Context
import android.util.Base64
import android.util.Log
import com.castpic.server.PhotoServer
import com.castpic.server.PhotoServer.PhotoSize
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
 * Owns the Cast session: tells the receiver which photo to show and mirrors the zoom/pan.
 *
 * Images normally go over the local HTTP server. If the receiver reports that it can't
 * load one (e.g. mixed-content blocking), we switch to sending JPEG chunks over the
 * Cast channel for the rest of the session.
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

    private var session: CastSession? = null
    private var current: LoadRequest? = null
    private var lastView: ViewUpdate? = null
    private var useChunks = false
    private var chunkJob: Job? = null

    /** Latest view; the collector below sends at most ~30 per second and always the newest. */
    private val pendingView = MutableStateFlow<ViewUpdate?>(null)

    private data class LoadRequest(val id: Long, val preloadIds: List<Long>, val dir: Int)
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

    /**
     * Show [photoId] on the TV and let it preload the neighbours. Resets zoom to fit.
     * @param dir 1 if the user swiped to the next photo, -1 for previous, 0 otherwise.
     */
    fun show(photoId: Long, preloadIds: List<Long> = emptyList(), dir: Int = 0) {
        if (current?.id == photoId) return
        current = LoadRequest(photoId, preloadIds, dir)
        lastView = null
        if (isCasting) _castingPhotoId.value = photoId
        sendCurrent()
    }

    fun stop() {
        castContext?.sessionManager?.endCurrentSession(true)
    }

    fun updateView(photoId: Long, viewport: Viewport) {
        pendingView.value = ViewUpdate(photoId, viewport)
    }

    private fun sendCurrent() {
        val req = current ?: return
        if (!isCasting) return
        chunkJob?.cancel()
        server.allow(listOf(req.id) + req.preloadIds)
        if (useChunks) {
            chunkJob = scope.launch { sendChunked(req.id, req.dir) }
        } else {
            val url = server.urlFor(req.id, PhotoSize.Standard)
            val hiUrl = server.urlFor(req.id, PhotoSize.High)
            if (url == null || hiUrl == null) {
                // Usually a brief Wi-Fi hiccup; the next photo will try again.
                Log.w(TAG, "No LAN address for the photo server right now")
                return
            }
            send(Protocol.load(req.id, url, hiUrl, req.preloadIds.mapNotNull { server.urlFor(it) }, req.dir))
        }
        lastView?.let { send(Protocol.view(it.id, it.viewport)) }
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
        when (json.optString("type")) {
            "error" -> if (id == current?.id && !useChunks) {
                if (server.wasRequested(id)) {
                    // The TV reached us, so HTTP works; this photo itself failed (deleted, odd format).
                    Log.w(TAG, "Receiver couldn't show photo $id; skipping it")
                } else {
                    Log.w(TAG, "Receiver couldn't reach the phone over HTTP, switching to Cast channel transfer")
                    useChunks = true
                    sendCurrent()
                }
            }
            "loaded" -> Log.d(TAG, "Receiver showing $id")
        }
    }

    private fun attach(s: CastSession) {
        session = s
        _deviceName.value = s.castDevice?.friendlyName ?: "Chromecast"
        server.start()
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
        session?.let { s -> runCatching { s.removeMessageReceivedCallbacks(Protocol.NAMESPACE) } }
        session = null
        _deviceName.value = null
        _castingPhotoId.value = null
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

        @Volatile private var instance: CastController? = null

        fun get(context: Context): CastController =
            instance ?: synchronized(this) { instance ?: CastController(context).also { instance = it } }
    }
}
