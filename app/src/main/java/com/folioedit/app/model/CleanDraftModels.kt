package com.folioedit.app.model

/**
 * Configuration for exporting a Clean Draft back into a cleanly typeset multi-page PDF.
 */
data class CleanDraftExportConfig(
    val title: String = "Untitled Draft",
    val fontFamily: FontFamilyOption = FontFamilyOption.SERIF,
    val bodyFontSizePt: Float = 11.5f,
    val marginPt: Float = 64f,
    val lineSpacingMultiplier: Float = 1.45f,
    val includePageNumbers: Boolean = true
)

data class CleanDraftState(
    val documentTitle: String = "",
    val draftText: String = "",
    val isDirty: Boolean = false,
    val config: CleanDraftExportConfig = CleanDraftExportConfig()
) {
    val wordCount: Int
        get() = draftText
            .trim()
            .takeIf { it.isNotEmpty() }
            ?.split(Regex("\\s+"))
            ?.size ?: 0

    val estimatedPages: Int
        get() = ((wordCount / 360) + 1).coerceAtLeast(1)
}
