package com.procam.studio.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import com.procam.studio.settings.AppThemeOption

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

private val ProCamAmoledColorScheme = darkColorScheme(
    primary = ProAmber,
    onPrimary = CameraBlack,
    secondary = TextPrimary,
    onSecondary = CameraBlack,
    background = Color(0xFF000000),
    onBackground = TextPrimary,
    surface = Color(0xFF080808),
    onSurface = TextPrimary,
    surfaceVariant = Color(0xFF141414),
    onSurfaceVariant = TextSecondary,
    error = ProRed,
    onError = TextPrimary
)

private val ProCamLightColorScheme = lightColorScheme(
    primary = Color(0xFFD99B00),
    onPrimary = Color.White,
    secondary = Color(0xFF1E2229),
    onSecondary = Color.White,
    background = Color(0xFFF5F6F8),
    onBackground = Color(0xFF121418),
    surface = Color(0xFFFFFFFF),
    onSurface = Color(0xFF121418),
    surfaceVariant = Color(0xFFE7E9EE),
    onSurfaceVariant = Color(0xFF525866),
    error = ProRed,
    onError = Color.White
)

@Composable
fun ProCamStudioTheme(
    themeOption: AppThemeOption = AppThemeOption.DARK_DSLR,
    content: @Composable () -> Unit
) {
    val colorScheme = when (themeOption) {
        AppThemeOption.DARK_DSLR -> ProCamDarkColorScheme
        AppThemeOption.AMOLED -> ProCamAmoledColorScheme
        AppThemeOption.LIGHT -> ProCamLightColorScheme
    }

    MaterialTheme(
        colorScheme = colorScheme,
        content = content
    )
}
