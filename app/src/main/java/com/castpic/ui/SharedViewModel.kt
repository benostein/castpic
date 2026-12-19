package com.castpic.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.castpic.gallery.Photo
import com.castpic.gallery.SharedMedia
import com.castpic.gallery.SharedMediaLoader
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

/**
 * One share (or "Open with") into the app.
 * @param key unique per share, even across process restarts, so the UI opens each one once.
 * @param photos the items, or null while they're still being read.
 */
class SharedBatch(val key: Long, val photos: List<Photo>?)

/**
 * Items shared into the app from elsewhere. Held in memory only: the read grant dies with the
 * activity anyway, and losing them to process death is fine.
 */
class SharedViewModel(app: Application) : AndroidViewModel(app) {

    private val loader = SharedMediaLoader(app)
    private val _batch = MutableStateFlow<SharedBatch?>(null)
    /** The latest share, or null if there hasn't been one. */
    val batch: StateFlow<SharedBatch?> = _batch.asStateFlow()

    private var job: Job? = null

    fun open(shared: SharedMedia) {
        job?.cancel()
        val key = SystemClock.elapsedRealtimeNanos()
        _batch.value = SharedBatch(key, null)
        job = viewModelScope.launch { _batch.value = SharedBatch(key, loader.load(shared)) }
    }
}
