package com.castpic.gallery

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.location.Address
import android.location.Geocoder
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.os.Build
import android.provider.MediaStore
import android.provider.OpenableColumns
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.exifinterface.media.ExifInterface
import com.castpic.ui.InfoFormat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/** What the info sheet shows beyond what [Photo] already has. Any field may be missing. */
data class MediaDetails(
    val fileName: String? = null,
    val sizeBytes: Long? = null,
    val make: String? = null,
    val model: String? = null,
    val fNumber: Double? = null,
    val exposureSeconds: Double? = null,
    val iso: Int? = null,
    val focalMm: Double? = null,
    val latLng: Pair<Double, Double>? = null,
)

/** True on Android 10+ when GPS metadata is hidden from us until the user allows "media location". */
fun needsMediaLocationPermission(context: Context): Boolean =
    Build.VERSION.SDK_INT >= 29 &&
        ContextCompat.checkSelfPermission(context, Manifest.permission.ACCESS_MEDIA_LOCATION) != PackageManager.PERMISSION_GRANTED

/**
 * Reads file name, size, and camera and location metadata for [photo]. Works for any readable
 * content URI: the name and size columns are the generic OpenableColumns ones.
 */
suspend fun loadMediaDetails(context: Context, photo: Photo): MediaDetails = withContext(Dispatchers.IO) {
    val resolver = context.contentResolver
    var details = MediaDetails()
    runCatching {
        resolver.query(photo.uri, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE), null, null, null)?.use { c ->
            if (c.moveToFirst()) {
                details = details.copy(
                    fileName = c.getString(0),
                    sizeBytes = if (c.isNull(1)) null else c.getLong(1).takeIf { it > 0 },
                )
            }
        }
    }.onFailure { Log.w(TAG, "Couldn't query ${photo.uri}", it) }

    // Android 10+ strips location from what we read unless we ask for the original.
    val source = if (Build.VERSION.SDK_INT >= 29 && !needsMediaLocationPermission(context) && isMediaStore(photo.uri)) {
        runCatching { MediaStore.setRequireOriginal(photo.uri) }.getOrDefault(photo.uri)
    } else {
        photo.uri
    }

    if (photo.isVideo) {
        runCatching {
            MediaMetadataRetriever().apply {
                try {
                    setDataSource(context, source)
                    val location = InfoFormat.parseIso6709(extractMetadata(MediaMetadataRetriever.METADATA_KEY_LOCATION))
                    details = details.copy(latLng = location)
                } finally {
                    release()
                }
            }
        }.onFailure { Log.w(TAG, "Couldn't read video metadata", it) }
    } else {
        // The original can be refused even with the permission (e.g. another app's pending file).
        fun open(uri: Uri) = resolver.openInputStream(uri) ?: error("No stream for $uri")
        runCatching {
            runCatching { open(source) }.getOrElse { open(photo.uri) }.use { stream ->
                val exif = ExifInterface(stream)
                details = details.copy(
                    make = exif.getAttribute(ExifInterface.TAG_MAKE),
                    model = exif.getAttribute(ExifInterface.TAG_MODEL),
                    fNumber = exif.double(ExifInterface.TAG_F_NUMBER),
                    exposureSeconds = exif.double(ExifInterface.TAG_EXPOSURE_TIME),
                    iso = exif.getAttributeInt(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY, 0).takeIf { it > 0 },
                    // The 35mm equivalent is what people compare ("26mm"); the real one is tiny on phones.
                    focalMm = exif.getAttributeInt(ExifInterface.TAG_FOCAL_LENGTH_IN_35MM_FILM, 0).takeIf { it > 0 }?.toDouble()
                        ?: exif.double(ExifInterface.TAG_FOCAL_LENGTH),
                    latLng = exif.latLong?.let { (lat, lng) -> (lat to lng).takeIf { lat != 0.0 || lng != 0.0 } },
                )
            }
        }.onFailure { Log.w(TAG, "Couldn't read EXIF", it) }
    }
    details
}

/**
 * A short place name ("Shoreditch, London") for a location, or null if there's no geocoder,
 * no network, or it takes too long. Coordinates are shown meanwhile, so this is a nicety.
 */
suspend fun placeName(context: Context, lat: Double, lng: Double): String? {
    if (!Geocoder.isPresent()) return null
    val geocoder = Geocoder(context)
    val address = withTimeoutOrNull(4000) {
        if (Build.VERSION.SDK_INT >= 33) {
            suspendCancellableCoroutine { cont ->
                geocoder.getFromLocation(lat, lng, 1, object : Geocoder.GeocodeListener {
                    override fun onGeocode(addresses: MutableList<Address>) = cont.resume(addresses.firstOrNull())
                    override fun onError(errorMessage: String?) = cont.resume(null)
                })
            }
        } else {
            withContext(Dispatchers.IO) {
                @Suppress("DEPRECATION")
                runCatching { geocoder.getFromLocation(lat, lng, 1)?.firstOrNull() }.getOrNull()
            }
        }
    } ?: return null
    val parts = listOfNotNull(address.subLocality ?: address.locality, address.locality ?: address.adminArea, address.countryName)
        .filter { it.isNotBlank() }
        .distinct()
        .take(2)
    return parts.takeIf { it.isNotEmpty() }?.joinToString(", ")
}

/** True for items the system gallery owns, which we can delete and read originals of. */
fun isMediaStore(uri: Uri): Boolean = uri.authority == MediaStore.AUTHORITY

private fun ExifInterface.double(tag: String): Double? =
    getAttributeDouble(tag, -1.0).takeIf { it > 0 }

private const val TAG = "MediaDetails"
