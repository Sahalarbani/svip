package com.arbdevai.svip.ui

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

// Skala netral murni (R=G=B), aksen merah solid. Glass hanya di permukaan
// kontrol milik SVIP, bukan di isi YouTube.
val SvipAccent = Color(0xFFE62117)
val SvipBlack = Color(0xFF000000)
val SvipSurface = Color(0xFF121212)
val SvipSurfaceVariant = Color(0xFF242424)

private val SvipDarkColors = darkColorScheme(
    primary = SvipAccent,
    onPrimary = Color.White,
    background = SvipBlack,
    onBackground = Color.White,
    surface = SvipSurface,
    onSurface = Color.White,
    surfaceVariant = SvipSurfaceVariant,
    onSurfaceVariant = Color(0xFFCCCCCC)
)

@Composable
fun SvipTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = SvipDarkColors, content = content)
}
