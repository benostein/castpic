package com.castpic

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.compose.BackHandler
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
import androidx.compose.runtime.saveable.rememberSaveable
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
import com.castpic.ui.ViewerScreen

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
    val photos by vm.photos.collectAsStateWithLifecycle()
    val albums by vm.albums.collectAsStateWithLifecycle()
    val album by vm.album.collectAsStateWithLifecycle()
    val loaded by vm.loaded.collectAsStateWithLifecycle()
    val castingTo by cast.deviceName.collectAsStateWithLifecycle()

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

    var viewerIndex by rememberSaveable { mutableStateOf<Int?>(null) }
    val index = viewerIndex
    if (index != null && index in photos.indices) {
        BackHandler { viewerIndex = null }
        ViewerScreen(photos = photos, startIndex = index, cast = cast, castingTo = castingTo, onBack = { viewerIndex = null })
    } else {
        GalleryScreen(
            photos = photos,
            loaded = loaded,
            albums = albums,
            selectedAlbum = album,
            onSelectAlbum = vm::selectAlbum,
            access = access,
            onRequestAccess = { permissionLauncher.launch(mediaPermissions()) },
            castingTo = castingTo,
            onOpen = { viewerIndex = it },
        )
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
