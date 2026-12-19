package com.castpic.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import android.text.format.DateFormat
import androidx.annotation.DrawableRes
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.castpic.R
import com.castpic.gallery.MediaDetails
import com.castpic.gallery.Photo
import com.castpic.gallery.loadMediaDetails
import com.castpic.gallery.placeName
import java.util.Date
import java.util.Locale

/** When, what, where: the photo's date, file, album, camera settings and place. */
@Composable
fun InfoSheet(photo: Photo, onDismiss: () -> Unit) {
    val context = LocalContext.current
    val details by produceState<MediaDetails?>(null, photo.id) { value = loadMediaDetails(context, photo) }
    val latLng = details?.latLng
    val place by produceState<String?>(null, latLng) { value = latLng?.let { (lat, lng) -> placeName(context, lat, lng) } }

    val (day, time) = remember(photo.takenAtMillis) {
        val date = Date(photo.takenAtMillis)
        val locale = Locale.getDefault()
        val dayFormat = java.text.SimpleDateFormat(DateFormat.getBestDateTimePattern(locale, "EEEEdMMMMyyyy"), locale)
        dayFormat.format(date) to DateFormat.getTimeFormat(context).format(date)
    }

    CastSheetFrame(onDismiss) {
        Text(day, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Color.White)
        Text(
            time,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(bottom = 12.dp),
        )
        val d = details ?: MediaDetails()
        val fileFacts = listOfNotNull(
            photo.durationMs.takeIf { photo.isVideo && it > 0 }?.let(::formatDuration),
            InfoFormat.dimensions(photo.width, photo.height, megapixels = !photo.isVideo),
            d.sizeBytes?.let { InfoFormat.fileSize(it) },
        ).joinToString(" · ")
        InfoRow(
            if (photo.isVideo) R.drawable.ic_videocam else R.drawable.ic_image,
            d.fileName ?: if (photo.isVideo) "Video" else "Photo",
            fileFacts.ifEmpty { null },
        )
        InfoRow(R.drawable.ic_folder, photo.album, "Album")
        InfoFormat.camera(d.make, d.model)?.let { camera ->
            InfoRow(R.drawable.ic_camera, camera, InfoFormat.exposure(d.fNumber, d.exposureSeconds, d.iso, d.focalMm))
        }
        latLng?.let { (lat, lng) ->
            val coords = InfoFormat.coordinates(lat, lng)
            InfoRow(R.drawable.ic_place, place ?: coords, if (place != null) coords else null) {
                // Pin at the spot rather than just centring the map there.
                val geo = Uri.parse("geo:$lat,$lng?q=$lat,$lng")
                try {
                    context.startActivity(Intent(Intent.ACTION_VIEW, geo))
                } catch (_: ActivityNotFoundException) {
                    // No maps app; the coordinates are on screen anyway.
                }
            }
        }
    }
}

@Composable
internal fun InfoRow(@DrawableRes icon: Int, title: String, subtitle: String?, onClick: (() -> Unit)? = null) {
    InfoRow(painterResource(icon), title, subtitle, onClick)
}

/** A sheet row: icon, title and optional grey subtitle. Tappable when [onClick] is set. No icon keeps the indent. */
@Composable
internal fun InfoRow(icon: Painter?, title: String, subtitle: String?, onClick: (() -> Unit)? = null) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .then(if (onClick != null) Modifier.clickable(onClick = onClick) else Modifier)
            .padding(horizontal = 8.dp, vertical = 12.dp),
    ) {
        if (icon != null) Icon(icon, contentDescription = null, tint = Color.White) else Spacer(Modifier.size(24.dp))
        Column(Modifier.weight(1f).padding(start = 20.dp)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium,
                color = Color.White,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
            )
            subtitle?.let {
                Text(it, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
    }
}
