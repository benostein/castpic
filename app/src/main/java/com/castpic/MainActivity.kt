package com.castpic

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.KeyEvent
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
import com.castpic.ui.PhotoViewer
import com.castpic.ui.CastBarSpace
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.unit.toSize
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.unit.dp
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

    // While casting, the volume buttons control the TV, as in Google Photos. Android doesn't
    // route them there itself for a custom receiver session.
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val up = when (event.keyCode) {
            KeyEvent.KEYCODE_VOLUME_UP -> true
            KeyEvent.KEYCODE_VOLUME_DOWN -> false
            else -> return super.dispatchKeyEvent(event)
        }
        val cast = CastController.get(this)
        if (!cast.isCasting) return super.dispatchKeyEvent(event)
        if (event.action == KeyEvent.ACTION_DOWN) cast.stepVolume(up)
        return true
    }
}

@Composable
private fun CastPicApp(cast: CastController, vm: GalleryViewModel = viewModel()) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val gallery by vm.gallery.collectAsStateWithLifecycle()
    val albums by vm.albums.collectAsStateWithLifecycle()
    val album by vm.album.collectAsStateWithLifecycle()
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val castState by cast.castState.collectAsStateWithLifecycle()
    val castingTo by cast.deviceName.collectAsStateWithLifecycle()
    val castingPhotoId by cast.castingPhotoId.collectAsStateWithLifecycle()
    val photos = gallery.photos

    var access by remember { mutableStateOf(mediaAccess(context)) }
    val permissionLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) {
        access = mediaAccess(context)
        if (access != MediaAccess.None) vm.refresh(force = true)
    }
    LifecycleResumeEffect(Unit) {
        access = mediaAccess(context)
        if (access != MediaAccess.None) vm.refresh()
        onPauseOrDispose {}
    }
    LaunchedEffect(Unit) {
        // Also asks once more anyone who granted photos before videos were supported.
        if (access == MediaAccess.None || missingVideoAccess(context)) permissionLauncher.launch(mediaPermissions())
    }

    val gridState = rememberLazyGridState()
    // Open photo (follows swipes). Saved so the viewer survives the activity being recreated.
    var viewerPhotoId by rememberSaveable { mutableStateOf<Long?>(null) }
    val castingPhoto = remember(photos, castingPhotoId) { photos.firstOrNull { it.id == castingPhotoId } }

    /** On-screen bounds of a photo's grid cell, or null if it's scrolled out of view. */
    fun visibleCell(photoId: Long): Rect? {
        val info = gridState.layoutInfo
        val item = info.visibleItemsInfo.firstOrNull { it.key == photoId } ?: return null
        // Item offsets start after the top content padding; viewportStartOffset is minus that padding.
        return Rect(
            Offset(item.offset.x.toFloat(), (item.offset.y - info.viewportStartOffset).toFloat()),
            item.size.toSize(),
        )
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        // The part of the grid not covered by the top bar, the Cast bar or system bars.
        val density = LocalDensity.current
        val visibleTop = WindowInsets.statusBars.getTop(density) + with(density) { 64.dp.toPx() }
        val visibleBottom = constraints.maxHeight - WindowInsets.navigationBars.getBottom(density) -
            with(density) { CastBarSpace.toPx() }

        GalleryScreen(
            entries = gallery,
            loaded = loaded,
            albums = albums,
            selectedAlbum = album,
            onSelectAlbum = vm::selectAlbum,
            access = access,
            onRequestAccess = { permissionLauncher.launch(mediaPermissions()) },
            castState = castState,
            castingTo = castingTo,
            castingPhoto = castingPhoto,
            hiddenPhotoId = viewerPhotoId,
            gridState = gridState,
            onOpen = { viewerPhotoId = it },
            onOpenCasting = { castingPhoto?.let { viewerPhotoId = it.id } },
        )

        // Leaves composition on close, so each open starts fresh (with its open animation).
        // initialPhotoId only matters on open; later id changes come from the viewer's own swipes.
        val openId = viewerPhotoId
        if (openId != null) {
                PhotoViewer(
                    photos = photos,
                    initialPhotoId = openId,
                    cast = cast,
                    castingTo = castingTo,
                    cellBounds = ::visibleCell,
                    onPageSettled = { photo ->
                        viewerPhotoId = photo.id
                        // Keep this photo's grid cell on screen behind the viewer so closing can
                        // land on it, moving the grid as little as possible.
                        val entryIndex = gallery.entryIndexOf(photo.id) ?: return@PhotoViewer
                        val cell = visibleCell(photo.id)
                        scope.launch {
                            when {
                                cell == null -> {
                                    val cellHeight = gridState.layoutInfo.visibleItemsInfo
                                        .firstOrNull { it.key is Long }?.size?.height ?: 0
                                    gridState.scrollToItem(entryIndex)
                                    gridState.scrollBy(-((visibleBottom - visibleTop) - cellHeight) / 2f)
                                }
                                cell.top < visibleTop -> gridState.scrollBy(cell.top - visibleTop)
                                cell.bottom > visibleBottom -> gridState.scrollBy(cell.bottom - visibleBottom)
                            }
                        }
                    },
                    // Binned items drop out of MediaStore's queries; reload so the grid loses them too.
                    onDeleted = { vm.refresh(force = true) },
                    onClosed = { viewerPhotoId = null },
                )
        }
    }
}

private fun mediaPermissions(): Array<String> = when {
    Build.VERSION.SDK_INT >= 34 -> arrayOf(
        Manifest.permission.READ_MEDIA_IMAGES,
        Manifest.permission.READ_MEDIA_VIDEO,
        Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED,
    )
    Build.VERSION.SDK_INT >= 33 -> arrayOf(Manifest.permission.READ_MEDIA_IMAGES, Manifest.permission.READ_MEDIA_VIDEO)
    else -> arrayOf(Manifest.permission.READ_EXTERNAL_STORAGE)
}

private fun granted(context: android.content.Context, permission: String) =
    ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

/** Full photo access from before the app asked for videos too (Android 13+ splits them). */
private fun missingVideoAccess(context: android.content.Context) =
    Build.VERSION.SDK_INT >= 33 &&
        granted(context, Manifest.permission.READ_MEDIA_IMAGES) &&
        !granted(context, Manifest.permission.READ_MEDIA_VIDEO)

private fun mediaAccess(context: android.content.Context): MediaAccess {
    fun granted(p: String) = granted(context, p)
    return when {
        Build.VERSION.SDK_INT >= 33 && (granted(Manifest.permission.READ_MEDIA_IMAGES) || granted(Manifest.permission.READ_MEDIA_VIDEO)) ->
            MediaAccess.Full
        Build.VERSION.SDK_INT >= 34 && granted(Manifest.permission.READ_MEDIA_VISUAL_USER_SELECTED) -> MediaAccess.Partial
        Build.VERSION.SDK_INT < 33 && granted(Manifest.permission.READ_EXTERNAL_STORAGE) -> MediaAccess.Full
        else -> MediaAccess.None
    }
}
