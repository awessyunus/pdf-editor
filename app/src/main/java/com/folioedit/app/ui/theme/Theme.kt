package com.folioedit.app.ui.theme

import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color
import com.folioedit.app.model.ThemeMode

@Immutable
data class FolioWorkspacePalette(
    val canvasSurround: Color,
    val hairlineBorder: Color,
    val pageBorder: Color,
    val dashedTextOutline: Color,
    val selectionAccent: Color
)

val LocalFolioWorkspacePalette = staticCompositionLocalOf {
    FolioWorkspacePalette(
        canvasSurround = LightCanvasSurround,
        hairlineBorder = LightHairline,
        pageBorder = Color(0xFFD0CCC2),
        dashedTextOutline = Color(0xFF2B4C62),
        selectionAccent = Color(0xFF2B4C62)
    )
}

private val FolioLightColorScheme = lightColorScheme(
    primary = LightAccentPrimary,
    onPrimary = Color.White,
    primaryContainer = LightAccentContainer,
    onPrimaryContainer = Color(0xFF152936),
    secondary = LightAccentSecondary,
    onSecondary = Color.White,
    secondaryContainer = Color(0xFFF4DFD6),
    onSecondaryContainer = Color(0xFF421C0E),
    background = LightCanvasSurround,
    onBackground = LightInkPrimary,
    surface = LightSurface,
    onSurface = LightInkPrimary,
    surfaceVariant = LightSurfaceContainer,
    onSurfaceVariant = LightInkSecondary,
    surfaceContainerLowest = Color.White,
    surfaceContainerLow = LightSurfaceContainerLow,
    surfaceContainer = LightSurfaceContainer,
    surfaceContainerHigh = LightSurfaceContainerHigh,
    outline = LightHairline,
    outlineVariant = Color(0xFFE2DFD7),
    error = LightError
)

private val FolioDarkColorScheme = darkColorScheme(
    primary = DarkAccentPrimary,
    onPrimary = Color(0xFF112330),
    primaryContainer = DarkAccentContainer,
    onPrimaryContainer = Color(0xFFD6E8F5),
    secondary = DarkAccentSecondary,
    onSecondary = Color(0xFF3A180B),
    secondaryContainer = Color(0xFF4F2B1E),
    onSecondaryContainer = Color(0xFFF6D9CC),
    background = DarkCanvasSurround,
    onBackground = DarkInkPrimary,
    surface = DarkSurface,
    onSurface = DarkInkPrimary,
    surfaceVariant = DarkSurfaceContainer,
    onSurfaceVariant = DarkInkSecondary,
    surfaceContainerLowest = Color(0xFF16181C),
    surfaceContainerLow = DarkSurfaceContainerLow,
    surfaceContainer = DarkSurfaceContainer,
    surfaceContainerHigh = DarkSurfaceContainerHigh,
    outline = DarkHairline,
    outlineVariant = Color(0xFF2A2E36),
    error = DarkError
)

@Composable
fun FolioEditTheme(
    themeMode: ThemeMode,
    content: @Composable () -> Unit
) {
    val isDark = when (themeMode) {
        ThemeMode.LIGHT -> false
        ThemeMode.DARK -> true
        ThemeMode.SYSTEM -> isSystemInDarkTheme()
    }

    val colorScheme = if (isDark) FolioDarkColorScheme else FolioLightColorScheme
    val workspacePalette = if (isDark) {
        FolioWorkspacePalette(
            canvasSurround = DarkCanvasSurround,
            hairlineBorder = DarkHairline,
            pageBorder = Color(0xFF3E434D),
            dashedTextOutline = Color(0xFF4F87AE),
            selectionAccent = Color(0xFF6BA3C8)
        )
    } else {
        FolioWorkspacePalette(
            canvasSurround = LightCanvasSurround,
            hairlineBorder = LightHairline,
            pageBorder = Color(0xFFD0CCC2),
            dashedTextOutline = Color(0xFF2B4C62),
            selectionAccent = Color(0xFF2B4C62)
        )
    }

    CompositionLocalProvider(LocalFolioWorkspacePalette provides workspacePalette) {
        MaterialTheme(
            colorScheme = colorScheme,
            typography = FolioEditTypography,
            content = content
        )
    }
}
