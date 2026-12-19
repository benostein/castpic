package com.castpic.ui

import android.app.Application
import android.os.Build
import android.provider.MediaStore
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.castpic.gallery.MediaStoreRepository
import com.castpic.gallery.Photo
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flowOn
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

class GalleryViewModel(app: Application, private val saved: SavedStateHandle) : AndroidViewModel(app) {

    private val repository = MediaStoreRepository(app)
    /** Null until the first query finishes. */
    private val allPhotos = MutableStateFlow<List<Photo>?>(null)

    /** Selected album, or null for all photos. Survives the app being killed in the background. */
    val album: StateFlow<String?> = saved.getStateFlow(KEY_ALBUM, null)

    /** Album names with photo counts, biggest first. */
    val albums: StateFlow<List<Pair<String, Int>>> = allPhotos
        .map { photos ->
            photos.orEmpty().groupingBy { it.album }.eachCount().toList().sortedByDescending { it.second } }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    /** Filtered photos and their grid rows, built off the main thread. */
    val gallery: StateFlow<GalleryEntries> = combine(allPhotos, album) { photos, album ->
        when {
            photos == null -> GalleryEntries.EMPTY
            album == null -> GalleryEntries.build(photos)
            else -> GalleryEntries.build(photos.filter { it.album == album })
        }
    }
        .flowOn(Dispatchers.Default)
        .stateIn(viewModelScope, SharingStarted.Eagerly, GalleryEntries.EMPTY)

    private var refreshJob: Job? = null
    private var loadedVersion: Pair<Long, Int>? = null

    /**
     * Reloads the gallery. Cheap when nothing changed: skips the query if MediaStore's
     * generation number is the same as last time, unless [force] (e.g. access was changed).
     */
    fun refresh(force: Boolean = false) {
        refreshJob?.cancel()
        refreshJob = viewModelScope.launch {
            // Generation catches additions and edits; the count catches deletions.
            val version = withContext(Dispatchers.IO) { mediaGeneration()?.let { it to repository.countPhotos() } }
            if (!force && allPhotos.value != null && version != null && version == loadedVersion) return@launch
            val photos = repository.loadPhotos()
            val changed = withContext(Dispatchers.Default) { photos != allPhotos.value }
            if (changed) allPhotos.value = photos
            loadedVersion = version
            val selected = album.value
            if (selected != null && photos.none { it.album == selected }) selectAlbum(null)
        }
    }

    fun selectAlbum(name: String?) {
        saved[KEY_ALBUM] = name
    }

    private fun mediaGeneration(): Long? =
        if (Build.VERSION.SDK_INT >= 30) MediaStore.getGeneration(getApplication(), MediaStore.VOLUME_EXTERNAL_PRIMARY) else null

    private companion object {
        const val KEY_ALBUM = "album"
    }
}
