package com.castpic.ui

import android.Manifest
import android.app.Activity
import android.app.RecoverableSecurityException
import android.content.ClipData
import android.content.Context
import android.content.Intent
import android.content.IntentSender
import android.content.pm.PackageManager
import android.os.Build
import android.provider.MediaStore
import android.util.Log
import android.widget.Toast
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.ContextCompat
import com.castpic.R
import com.castpic.gallery.Photo
import com.castpic.gallery.isMediaStore
import com.castpic.gallery.needsMediaLocationPermission
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Whether [photo] can be moved to the bin. Only items in the system gallery can; anything
 * shared in from another app isn't ours to delete. The one place to change that rule.
 */
fun canDelete(photo: Photo): Boolean = !photo.isExternal && isMediaStore(photo.uri)

/**
 * Share, info and delete for the viewer's current item, as a pill of buttons for the top bar.
 * Top rather than bottom because videos already have their scrubber along the bottom, and one
 * layout for photos and videos means the buttons never move as you swipe between them.
 *
 * @param onDeleted called once [photo] is in the bin (or gone, before Android 11).
 */
@Composable
fun ViewerActions(photo: Photo?, enabled: Boolean, onDeleted: (Photo) -> Unit, modifier: Modifier = Modifier) {
    val context = LocalContext.current
    var info by remember { mutableStateOf<Photo?>(null) }
    val openInfo = rememberAskForMediaLocation { photo?.let { info = it } }
    val delete = rememberDelete(onDeleted)

    Row(modifier.background(Color.Black.copy(alpha = 0.35f), CircleShape)) {
        IconButton(onClick = { photo?.let { share(context, it) } }, enabled = enabled && photo != null) {
            Icon(painterResource(R.drawable.ic_share), contentDescription = "Share", tint = Color.White)
        }
        IconButton(onClick = openInfo, enabled = enabled && photo != null) {
            Icon(painterResource(R.drawable.ic_info), contentDescription = "Info", tint = Color.White)
        }
        if (photo == null || canDelete(photo)) {
            IconButton(onClick = { photo?.let(delete) }, enabled = enabled && photo != null) {
                Icon(painterResource(R.drawable.ic_delete), contentDescription = if (Build.VERSION.SDK_INT >= 30) "Move to bin" else "Delete", tint = Color.White)
            }
        }
    }

    info?.let { InfoSheet(it, onDismiss = { info = null }) }
}

/** The system share sheet for one photo or video. */
private fun share(context: Context, photo: Photo) {
    val type = context.contentResolver.getType(photo.uri) ?: if (photo.isVideo) "video/*" else "image/*"
    val send = Intent(Intent.ACTION_SEND).apply {
        this.type = type
        putExtra(Intent.EXTRA_STREAM, photo.uri)
        // ClipData carries the read grant through the chooser to whichever app is picked.
        clipData = ClipData.newRawUri(null, photo.uri)
        addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    }
    context.startActivity(Intent.createChooser(send, null))
}

/**
 * Returns a function that runs [open], first asking once ever for media location access on
 * Android 10+ (without it, photos' GPS data reads as empty). Denied just means no place shown.
 */
@Composable
private fun rememberAskForMediaLocation(open: () -> Unit): () -> Unit {
    val context = LocalContext.current
    val openNow by rememberUpdatedState(open)
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { openNow() }
    return remember {
        {
            val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
            if (Build.VERSION.SDK_INT >= 29 && needsMediaLocationPermission(context) && !prefs.getBoolean(KEY_ASKED_LOCATION, false)) {
                prefs.edit().putBoolean(KEY_ASKED_LOCATION, true).apply()
                launcher.launch(Manifest.permission.ACCESS_MEDIA_LOCATION)
            } else {
                openNow()
            }
        }
    }
}

private sealed interface DeleteResult {
    data object Deleted : DeleteResult
    class NeedsConsent(val sender: IntentSender) : DeleteResult
    data object Failed : DeleteResult
}

/** Deletes outright, for Android 9 and 10, which have no bin. */
private suspend fun deleteNow(context: Context, photo: Photo): DeleteResult = withContext(Dispatchers.IO) {
    try {
        if (context.contentResolver.delete(photo.uri, null, null) > 0) DeleteResult.Deleted else DeleteResult.Failed
    } catch (e: SecurityException) {
        // Android 10: deleting another app's photo needs the user's say-so, via a system prompt.
        if (Build.VERSION.SDK_INT >= 29 && e is RecoverableSecurityException) {
            DeleteResult.NeedsConsent(e.userAction.actionIntent.intentSender)
        } else {
            Log.w(TAG, "Delete refused", e)
            DeleteResult.Failed
        }
    }
}

/**
 * Returns a function that moves a photo to the bin. Android 11+ has a system bin with its own
 * confirmation. Older versions delete for good, so we confirm first, and on Android 9 need
 * write access to storage.
 */
@Composable
private fun rememberDelete(onDeleted: (Photo) -> Unit): (Photo) -> Unit {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val onDeletedNow by rememberUpdatedState(onDeleted)
    // Waiting on the system's prompt or a permission; launcher results don't carry it.
    var pending by remember { mutableStateOf<Photo?>(null) }
    var confirming by remember { mutableStateOf<Photo?>(null) }

    fun failed() = Toast.makeText(context, "Couldn't delete that", Toast.LENGTH_SHORT).show()

    val consent = rememberLauncherForActivityResult(ActivityResultContracts.StartIntentSenderForResult()) { result ->
        val photo = pending ?: return@rememberLauncherForActivityResult
        pending = null
        if (result.resultCode != Activity.RESULT_OK) return@rememberLauncherForActivityResult
        if (Build.VERSION.SDK_INT >= 30) {
            onDeletedNow(photo) // The system has binned it.
        } else {
            // Android 10: the user allowed it, so this time the delete goes through.
            scope.launch { if (deleteNow(context, photo) == DeleteResult.Deleted) onDeletedNow(photo) else failed() }
        }
    }

    fun deleteOld(photo: Photo) = scope.launch {
        when (val result = deleteNow(context, photo)) {
            DeleteResult.Deleted -> onDeletedNow(photo)
            is DeleteResult.NeedsConsent -> {
                pending = photo
                consent.launch(IntentSenderRequest.Builder(result.sender).build())
            }
            DeleteResult.Failed -> failed()
        }
    }

    val writeAccess = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        val photo = pending ?: return@rememberLauncherForActivityResult
        pending = null
        if (granted) deleteOld(photo) else failed()
    }

    confirming?.let { photo ->
        val what = if (photo.isVideo) "video" else "photo"
        AlertDialog(
            onDismissRequest = { confirming = null },
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            title = { Text("Delete this $what?", color = Color.White, fontWeight = FontWeight.SemiBold) },
            text = {
                Text(
                    "It'll be deleted from your device for good.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirming = null
                    val canWrite = Build.VERSION.SDK_INT >= 29 || ContextCompat.checkSelfPermission(
                        context, Manifest.permission.WRITE_EXTERNAL_STORAGE,
                    ) == PackageManager.PERMISSION_GRANTED
                    if (canWrite) {
                        deleteOld(photo)
                    } else {
                        pending = photo
                        writeAccess.launch(Manifest.permission.WRITE_EXTERNAL_STORAGE)
                    }
                }) { Text("Delete", color = Accent) }
            },
            dismissButton = {
                TextButton(onClick = { confirming = null }) { Text("Cancel", color = Color.White) }
            },
        )
    }

    return { photo ->
        if (Build.VERSION.SDK_INT >= 30) {
            try {
                val request = MediaStore.createTrashRequest(context.contentResolver, listOf(photo.uri), true)
                pending = photo
                consent.launch(IntentSenderRequest.Builder(request.intentSender).build())
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't ask to bin ${photo.uri}", e)
                failed()
            }
        } else {
            confirming = photo
        }
    }
}

private const val TAG = "ViewerActions"
private const val PREFS = "castpic"
private const val KEY_ASKED_LOCATION = "askedMediaLocation"
