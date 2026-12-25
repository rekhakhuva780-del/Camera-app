package com.procam.studio.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable

private val ProCamDarkColorScheme = darkColorScheme(
    primary = ProAmber,
    onPrimary = CameraBlack,
    secondary = TextPrimary,
    onSecondary = CameraBlack,
    background = CameraBlack,
    onBackground = TextPrimary,
    surface = SurfaceDark,
    onSurface = TextPrimary,
    surfaceVariant = SurfaceElevated,
    onSurfaceVariant = TextSecondary,
    error = ProRed,
    onError = TextPrimary
)

@Composable
fun ProCamStudioTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = ProCamDarkColorScheme,
        content = content
    )
}
