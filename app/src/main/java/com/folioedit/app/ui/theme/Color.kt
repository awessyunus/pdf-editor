package com.folioedit.app.ui.theme

import androidx.compose.ui.graphics.Color

// Light editorial palette — warm low-glare paper neutrals & slate ink
val LightCanvasSurround = Color(0xFFEBE9E3)
val LightSurface = Color(0xFFF8F7F4)
val LightSurfaceContainerLow = Color(0xFFF3F1EC)
val LightSurfaceContainer = Color(0xFFECE9E2)
val LightSurfaceContainerHigh = Color(0xFFE4E0D7)
val LightHairline = Color(0xFFD6D2C9)
val LightInkPrimary = Color(0xFF1C1B19)
val LightInkSecondary = Color(0xFF5F5C55)
val LightAccentPrimary = Color(0xFF2B4C62)
val LightAccentContainer = Color(0xFFD9E5EE)
val LightAccentSecondary = Color(0xFFA85436)
val LightError = Color(0xFFB3261E)

// Dark editorial palette — deep matte charcoal so white PDF pages pop cleanly
val DarkCanvasSurround = Color(0xFF131518)
val DarkSurface = Color(0xFF1B1D21)
val DarkSurfaceContainerLow = Color(0xFF202328)
val DarkSurfaceContainer = Color(0xFF262A30)
val DarkSurfaceContainerHigh = Color(0xFF2E333B)
val DarkHairline = Color(0xFF353A44)
val DarkInkPrimary = Color(0xFFEAE8E3)
val DarkInkSecondary = Color(0xFFA2A09A)
val DarkAccentPrimary = Color(0xFF8AB4D0)
val DarkAccentContainer = Color(0xFF233949)
val DarkAccentSecondary = Color(0xFFD88869)
val DarkError = Color(0xFFF2B8B5)

// Curated editorial ink & annotation swatch presets
val EditorialTextColors: List<Int> = listOf(
    0xFF1C1B19.toInt(), // Charcoal Ink
    0xFF2B4C62.toInt(), // Slate Blue
    0xFF5A564E.toInt(), // Warm Stone
    0xFF8E3B2E.toInt(), // Terracotta Red
    0xFF2F5E4E.toInt(), // Forest Ink
    0xFF4A3D6E.toInt()  // Deep Plum
)

val EditorialHighlightColors: List<Int> = listOf(
    0xFFF7D96F.toInt(), // Warm Paper Yellow
    0xFFA7D7B8.toInt(), // Soft Sage
    0xFFA6CBE8.toInt(), // Pale Sky
    0xFFF2B5A0.toInt(), // Peach Coral
    0xFFD5BEF0.toInt()  // Muted Lavender
)

val EditorialShapeColors: List<Int> = listOf(
    0xFF141517.toInt(), // Matte Redaction Black
    0xFFF3F0E9.toInt(), // Parchment Callout
    0xFFDCE6EC.toInt(), // Soft Slate Fill
    0xFFEAE4D8.toInt(), // Warm Sand
    0xFF2B4C62.toInt(), // Deep Slate
    0xFFFFFFFF.toInt()  // Pure White Mask
)
