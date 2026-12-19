package com.castpic.ui

import android.content.ActivityNotFoundException
import android.content.Intent
import android.net.Uri
import androidx.annotation.RawRes
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.castpic.BuildConfig
import com.castpic.R

const val PRIVACY_POLICY_URL = "https://benostein.github.io/castpic/privacy/"

/** A licence and what in the app is under it. The full text ships in res/raw. */
private class Licence(val name: String, val covers: String, @RawRes val text: Int)

private val licences = listOf(
    Licence(
        "Apache License 2.0",
        "AndroidX and Jetpack Compose, Media3, MediaRouter, Coil, Telephoto, Kotlin and kotlinx.coroutines",
        R.raw.license_apache2,
    ),
    Licence("BSD 3-Clause License", "NanoHTTPD", R.raw.license_nanohttpd),
    Licence("SIL Open Font License 1.1", "Google Sans font", R.raw.license_ofl),
)

private sealed interface AboutPage {
    data object Main : AboutPage
    data object Licences : AboutPage
    data class Text(val licence: Licence) : AboutPage
}

/** Version, privacy policy and open-source licences. Licences open within the same sheet. */
@Composable
fun AboutSheet(onDismiss: () -> Unit) {
    var page by remember { mutableStateOf<AboutPage>(AboutPage.Main) }
    CastSheetFrame(onDismiss) {
        when (val p = page) {
            AboutPage.Main -> AboutMain(onLicences = { page = AboutPage.Licences })
            AboutPage.Licences -> {
                PageTitle("Open-source licences", onBack = { page = AboutPage.Main })
                licences.forEach { l ->
                    InfoRow(null as Painter?, l.name, l.covers, onClick = { page = AboutPage.Text(l) })
                }
            }
            is AboutPage.Text -> {
                PageTitle(p.licence.name, onBack = { page = AboutPage.Licences })
                LicenceText(p.licence.text)
            }
        }
    }
}

@Composable
private fun AboutMain(onLicences: () -> Unit) {
    val context = LocalContext.current
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 16.dp)) {
        Image(painterResource(R.drawable.ic_logo), contentDescription = null, modifier = Modifier.size(56.dp))
        Column(Modifier.padding(start = 16.dp)) {
            Text("CastPic", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Color.White)
            Text(
                "Version ${BuildConfig.VERSION_NAME}",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
    Text(
        "Cast your photos and videos straight from your phone to your TV, over your own Wi-Fi.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 12.dp),
    )
    InfoRow(R.drawable.ic_lock, "Privacy policy", "What CastPic does with your data") {
        try {
            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(PRIVACY_POLICY_URL)))
        } catch (_: ActivityNotFoundException) {
            // No browser; nothing more we can do.
        }
    }
    InfoRow(R.drawable.ic_folder, "Open-source licences", "Libraries and fonts CastPic is built with", onClick = onLicences)
}

@Composable
private fun PageTitle(title: String, onBack: () -> Unit) {
    Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(bottom = 8.dp)) {
        IconButton(onClick = onBack, modifier = Modifier.padding(end = 4.dp)) {
            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = "Back", tint = Color.White)
        }
        Text(title, style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.SemiBold, color = Color.White)
    }
}

@Composable
private fun LicenceText(@RawRes res: Int) {
    val context = LocalContext.current
    val text = remember(res) { reflow(context.resources.openRawResource(res).bufferedReader().use { it.readText() }) }
    // Capped so the sheet doesn't cover the whole screen; the text scrolls inside it.
    val maxHeight = (LocalConfiguration.current.screenHeightDp * 0.7f).dp
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.heightIn(max = maxHeight).verticalScroll(rememberScrollState()),
    )
}

/** Licence files are hard-wrapped for 80 columns; join each paragraph's lines so they wrap to the screen. Drops ---- rules. */
internal fun reflow(text: String): String =
    text.split(Regex("\n\\s*\n"))
        .map { para -> para.lines().map(String::trim).filter { it.isNotEmpty() && !it.all { c -> c == '-' } }.joinToString(" ") }
        .filter(String::isNotEmpty)
        .joinToString("\n\n")
