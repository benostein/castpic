package com.castpic.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.castpic.gallery.MediaStoreRepository
import com.castpic.gallery.Photo
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

class GalleryViewModel(app: Application) : AndroidViewModel(app) {

    private val repository = MediaStoreRepository(app)
    private val allPhotos = MutableStateFlow<List<Photo>>(emptyList())

    private val _album = MutableStateFlow<String?>(null)
    /** Selected album, or null for all photos. */
    val album: StateFlow<String?> = _album.asStateFlow()

    /** Album names with photo counts, biggest first. */
    val albums: StateFlow<List<Pair<String, Int>>> = allPhotos
        .map { photos -> photos.groupingBy { it.album }.eachCount().toList().sortedByDescending { it.second } }
        .stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    val photos: StateFlow<List<Photo>> = combine(allPhotos, _album) { photos, album ->
        if (album == null) photos else photos.filter { it.album == album }
    }.stateIn(viewModelScope, SharingStarted.Eagerly, emptyList())

    private val _loaded = MutableStateFlow(false)
    val loaded: StateFlow<Boolean> = _loaded.asStateFlow()

    fun refresh() {
        viewModelScope.launch {
            allPhotos.value = repository.loadPhotos()
            _loaded.value = true
            if (_album.value != null && allPhotos.value.none { it.album == _album.value }) _album.value = null
        }
    }

    fun selectAlbum(name: String?) {
        _album.value = name
    }
}
