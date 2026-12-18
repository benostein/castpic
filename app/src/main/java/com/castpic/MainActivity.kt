package com.castpic

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.appcompat.app.AppCompatActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalContext
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.LifecycleResumeEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.castpic.cast.CastController
import com.castpic.ui.CastPicTheme
import com.castpic.ui.GalleryScreen
import com.castpic.ui.GalleryViewModel
import com.castpic.ui.MediaAccess
import com.castpic.ui.GalleryEntries
import com.castpic.ui.PhotoViewer
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Rect
import kotlinx.coroutines.launch

// AppCompatActivity (a FragmentActivity) because the Cast device picker is a DialogFragment.
class MainActivity : AppCompatActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        val cast = CastController.get(this)
        setContent {
            CastPicTheme { CastPicApp(cast) }
        }
    }
}

@Composable
private fun CastPicApp(cast: CastController, vm: GalleryViewModel = viewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val photos by vm.photos.collectAsStateWithLifecycle()
    val albums by vm.albums.collectAsStateWithLifecycle()
    val album by vm.album.collectAsStateWithLifecycle()
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val castingTo by cast.deviceName.collectAsStateWithLifecycle()
    val castingPhotoId by cast.castingPhotoId.collectAsStateWithLifecycle()

    var access by remember { mutableStateOf(mediaAccess(context)) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        access = mediaAccess(context)
        if (access != MediaAccess.None) vm.refresh()
    }
    LifecycleResumeEffect(Unit) {
        access = mediaAccess(context)
        if (access != MediaAccess.None) vm.refresh()
        onPauseOrDispose {}
    }
    LaunchedEffect(Unit) {
        if (access == MediaAccess.None) permissionLauncher.launch(mediaPermissions())
    }

    val entries = remember(photos) { GalleryEntries.build(photos) }
    val gridState = rememberLazyGridState()
    val cellBounds = remember { HashMap<Long, Rect>() }
    var viewerStart by remember { mutableStateOf<Int?>(null) }
    var viewerPhotoId by remember { mutableStateOf<Long?>(null) }
    val castingPhoto = remember(photos, castingPhotoId) { photos.firstOrNull { it.id == castingPhotoId } }

    fun visibleCell(photoId: Long): Rect? =
        if (gridState.layoutInfo.visibleItemsInfo.any { it.key == photoId }) cellBounds[photoId] else null

    fun open(index: Int) {
        if (index !in photos.indices) return
        viewerPhotoId = photos[index].id
        viewerStart = index
    }

    Box(Modifier.fillMaxSize()) {
        GalleryScreen(
            entries = entries,
            loaded = loaded,
            albums = albums,
            selectedAlbum = album,
            onSelectAlbum = vm::selectAlbum,
            access = access,
            onRequestAccess = { permissionLauncher.launch(mediaPermissions()) },
            castingTo = castingTo,
            castingPhoto = castingPhoto,
            hiddenPhotoId = if (viewerStart != null) viewerPhotoId else null,
            gridState = gridState,
            cellBounds = cellBounds,
            onOpen = ::open,
            onOpenCasting = { castingPhoto?.let { open(photos.indexOf(it)) } },
            onStopCasting = cast::stop,
        )

        viewerStart?.let { start ->
            PhotoViewer(
                photos = photos,
                startIndex = start,
                cast = cast,
                castingTo = castingTo,
                cellBounds = ::visibleCell,
                onPageSettled = { index ->
                    val photo = photos.getOrNull(index) ?: return@PhotoViewer
                    viewerPhotoId = photo.id
                    // Keep the photo's grid cell on screen behind the viewer, so closing can land on it.
                    val entryIndex = entries.entryIndexOf(photo.id) ?: return@PhotoViewer
                    val visible = gridState.layoutInfo.visibleItemsInfo
                    val columns = (visible.maxOfOrNull { it.column } ?: 0) + 1
                    val first = visible.firstOrNull()?.index ?: 0
                    val last = visible.lastOrNull()?.index ?: 0
                    if (entryIndex < first + columns || entryIndex > last - columns) {
                        scope.launch { gridState.scrollToItem((entryIndex - columns * 2).coerceAtLeast(0)) }
                    }
                },
                onClosed = { viewerStart = null },
            )
        }
    }
}

private fun mediaPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED)
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun mediaAccess(context: android.content.Context): MediaAccess {
    fun granted(p: String) = ContextCompat.checkSelfPermission(context, p) == PackageManager.PERMISSION_GRANTED
    return when {
        Build.VERSION.SDK_INT >= 33 && granted(Manifest.permission.READ_MEDIA_IMAGES) -> MediaAccess.Full
        Build.VERSION.SDK_INT >= 34 && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> MediaAccess.Partial
        Build.VERSION.SDK_INT < 33 && granted(Manifest.permission.READ_EXTERNAL_STORAGE) -> MediaAccess.Full
        else -> MediaAccess.None
    }
}
