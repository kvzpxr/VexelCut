package com.vexelcut.editor.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color

object VexelColors {
    val Background = Color(0xFF0B0B0F)
    val Surface = Color(0xFF14141C)
    val SurfaceElevated = Color(0xFF1D1D28)
    val SurfaceHighlight = Color(0xFF282838)
    val Border = Color(0xFF2E2E42)

    val Accent = Color(0xFF00E5FF)       // CapCut-style vibrant cyan
    val AccentDark = Color(0xFF00A8BF)
    val Secondary = Color(0xFFFF2E63)    // Energetic coral-pink accent
    val Success = Color(0xFF2EE59D)
    val Warning = Color(0xFFFFC857)
    val Danger = Color(0xFFFF4D6D)

    val TextPrimary = Color(0xFFF5F7FA)
    val TextSecondary = Color(0xFFA0A6B8)
    val TextMuted = Color(0xFF686E82)

    val TrackVideo = Color(0xFF1E3A5F)
    val TrackText = Color(0xFF5C3A21)
    val TrackAudio = Color(0xFF1F4D3A)
}

private val VexelDarkColorScheme = darkColorScheme(
    primary = VexelColors.Accent,
    onPrimary = Color(0xFF001F24),
    secondary = VexelColors.Secondary,
    onSecondary = Color.White,
    background = VexelColors.Background,
    onBackground = VexelColors.TextPrimary,
    surface = VexelColors.Surface,
    onSurface = VexelColors.TextPrimary,
    surfaceVariant = VexelColors.SurfaceElevated,
    onSurfaceVariant = VexelColors.TextSecondary,
    outline = VexelColors.Border,
    error = VexelColors.Danger
)

@Composable
fun VexelCutTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = VexelDarkColorScheme,
        content = content
    )
}
