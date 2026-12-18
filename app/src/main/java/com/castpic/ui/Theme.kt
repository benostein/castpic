package com.castpic.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

private val colours = darkColorScheme(
    primary = Color(0xFF64B5F6),
    background = Color.Black,
    surface = Color(0xFF111111),
)

@Composable
fun CastPicTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = colours, content = content)
}
