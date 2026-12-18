package com.castpic.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

/** Brand coral from the logo. */
val Coral = Color(0xFFFF6A45)
val Cream = Color(0xFFFFF4E6)

private val colours = darkColorScheme(
    primary = Coral,
    onPrimary = Cream,
    background = Color.Black,
    surface = Color(0xFF161616),
    surfaceContainer = Color(0xFF1F1F1F),
    onSurface = Color(0xFFF2F2F2),
    onSurfaceVariant = Color(0xFFA8A8A8),
)

@Composable
fun CastPicTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colours, content = content)
}
