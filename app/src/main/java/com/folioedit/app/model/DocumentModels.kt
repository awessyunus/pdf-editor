package com.folioedit.app.model

import kotlinx.serialization.Serializable
import java.util.UUID

enum class ThemeMode {
    SYSTEM,
    LIGHT,
    DARK;

    fun next(): ThemeMode = when (this) {
        SYSTEM -> LIGHT
        LIGHT -> DARK
        DARK -> SYSTEM
    }
}

enum class WorkspaceMode {
    EDITOR,
    CLEAN_DRAFT,
    PAGE_ORGANIZER
}

enum class EditorTool {
    HAND,
    EDIT_TEXT,
    ADD_TEXT,
    ADD_IMAGE,
    REDACT_SHAPE,
    HIGHLIGHT,
    UNDERLINE
}

enum class FontFamilyOption(val displayName: String) {
    SANS("Sans"),
    SERIF("Serif"),
    MONOSPACE("Mono")
}

enum class TextAlignmentOption(val displayName: String) {
    LEFT("Left"),
    CENTER("Center"),
    RIGHT("Right")
}

enum class ShapeKind(val displayName: String) {
    REDACTION("Redaction"),
    FILLED_BOX("Filled Box"),
    OUTLINE_BOX("Outline Box")
}

enum class AnnotationKind(val displayName: String) {
    HIGHLIGHT("Highlight"),
    UNDERLINE("Underline")
}

/**
 * Rectangle expressed in PDF visual points (72 DPI) using top-left origin
 * matching Android's PdfRenderer coordinate space for the displayed page orientation.
 */
data class PdfVisualRect(
    val left: Float,
    val top: Float,
    val width: Float,
    val height: Float
) {
    val right: Float get() = left + width
    val bottom: Float get() = top + height

    fun contains(x: Float, y: Float, padding: Float = 0f): Boolean {
        return x >= left - padding &&
            x <= right + padding &&
            y >= top - padding &&
            y <= bottom + padding
    }

    fun clampedTo(pageWidth: Float, pageHeight: Float, minSize: Float = 16f): PdfVisualRect {
        val clampedW = width.coerceIn(minSize, pageWidth.coerceAtLeast(minSize))
        val clampedH = height.coerceIn(minSize, pageHeight.coerceAtLeast(minSize))
        val clampedL = left.coerceIn(0f, (pageWidth - clampedW).coerceAtLeast(0f))
        val clampedT = top.coerceIn(0f, (pageHeight - clampedH).coerceAtLeast(0f))
        return PdfVisualRect(clampedL, clampedT, clampedW, clampedH)
    }
}

/**
 * Complete per-block typography metadata captured directly from PDF resources,
 * `PDFontDescriptor`, `TextPosition.textMatrix`, and `PDGraphicsState`.
 */
data class PdfFontMetadata(
    val rawPdfFontName: String = "",
    val cleanFontName: String = "Sans",
    val cleanFamilyName: String = "Sans",
    val fontResourceName: String? = null,
    val extractedEmbeddedTtfPath: String? = null,
    val numericWeight: Int = 400,
    val isItalic: Boolean = false,
    val isSerif: Boolean = false,
    val isMonospace: Boolean = false,
    val isFauxBold: Boolean = false,
    val renderingModeInt: Int = 0,
    val strokeWidthPt: Float = 0f,
    val horizontalScalingPercent: Float = 100f,
    val renderedFontSizePt: Float = 12f,
    val colorArgb: Int = 0xFF1C1B19.toInt(),
    val exactLeftPt: Float = 0f,
    val exactBaselineYPt: Float = 0f,
    val lineSpacingPt: Float = 15.6f,
    val ascentPt: Float = 9.6f,
    val descentPt: Float = 2.6f
) {
    val weightLabel: String
        get() = weightNameFor(numericWeight)

    fun formatAutoLabel(currentSizePt: Float = renderedFontSizePt, currentWeight: Int = numericWeight, currentItalic: Boolean = isItalic): String {
        val sizeStr = if (kotlin.math.abs(currentSizePt - kotlin.math.round(currentSizePt)) < 0.15f) {
            "${kotlin.math.round(currentSizePt).toInt()}pt"
        } else {
            String.format(java.util.Locale.US, "%.1fpt", currentSizePt)
        }
        val styleParts = buildList {
            add(weightNameFor(currentWeight))
            if (currentItalic) add("Italic")
        }.joinToString(" ")
        return "Auto: $cleanFamilyName · $styleParts · $sizeStr"
    }

    companion object {
        fun weightNameFor(weight: Int): String = when {
            weight <= 150 -> "Thin"
            weight <= 250 -> "ExtraLight"
            weight <= 350 -> "Light"
            weight <= 450 -> "Regular"
            weight <= 550 -> "Medium"
            weight <= 650 -> "SemiBold"
            weight <= 750 -> "Bold"
            weight <= 850 -> "ExtraBold"
            else -> "Black"
        }
    }
}

data class TextStyleSpec(
    val fontFamily: FontFamilyOption = FontFamilyOption.SANS,
    val fontSizePt: Float = 12f,
    val fontWeight: Int = 400,
    val isBold: Boolean = fontWeight >= 650,
    val isItalic: Boolean = false,
    val colorArgb: Int = 0xFF1C1B19.toInt(),
    val alignment: TextAlignmentOption = TextAlignmentOption.LEFT,
    val matchOriginalFont: Boolean = false,
    val horizontalScalingPercent: Float = 100f
) {
    fun withWeight(weight: Int): TextStyleSpec {
        val clamped = weight.coerceIn(100, 900)
        return copy(fontWeight = clamped, isBold = clamped >= 650)
    }

    fun withBoldToggled(): TextStyleSpec {
        val nextWeight = if (fontWeight >= 650) 400 else 700
        return copy(fontWeight = nextWeight, isBold = nextWeight >= 650)
    }
}

/**
 * A text block detected on a PDF page by [com.folioedit.app.pdf.PdfTypographyExtractor].
 */
data class DetectedTextBlock(
    val id: String,
    val pageIndex: Int,
    val originalText: String,
    val bounds: PdfVisualRect,
    val tightGlyphBounds: PdfVisualRect = bounds,
    val baselineY: Float,
    val inferredStyle: TextStyleSpec,
    val typography: PdfFontMetadata = PdfFontMetadata(
        renderedFontSizePt = inferredStyle.fontSizePt,
        numericWeight = inferredStyle.fontWeight,
        isItalic = inferredStyle.isItalic,
        isSerif = inferredStyle.fontFamily == FontFamilyOption.SERIF,
        isMonospace = inferredStyle.fontFamily == FontFamilyOption.MONOSPACE,
        colorArgb = inferredStyle.colorArgb,
        exactLeftPt = bounds.left,
        exactBaselineYPt = baselineY,
        lineSpacingPt = inferredStyle.fontSizePt * 1.32f
    ),
    val lineHeightPt: Float
)

/**
 * User edits applied over an existing detected PDF text block.
 * On export, [tightMaskBounds] is masked with [sampledBackgroundArgb] before writing [editedText].
 */
data class TextBlockEdit(
    val blockId: String,
    val originalBounds: PdfVisualRect,
    val tightMaskBounds: PdfVisualRect = originalBounds,
    val editedBounds: PdfVisualRect,
    val originalText: String,
    val editedText: String,
    val style: TextStyleSpec,
    val originalTypography: PdfFontMetadata = PdfFontMetadata(
        renderedFontSizePt = style.fontSizePt,
        numericWeight = style.fontWeight,
        isItalic = style.isItalic,
        colorArgb = style.colorArgb,
        exactLeftPt = originalBounds.left,
        exactBaselineYPt = originalBounds.top + style.fontSizePt * 0.9f
    ),
    val sampledBackgroundArgb: Int = 0xFFFFFFFF.toInt()
)

/**
 * Newly inserted movable, resizable text box placed on a page.
 */
data class AddedTextBox(
    val id: String = UUID.randomUUID().toString(),
    val pageIndex: Int,
    val bounds: PdfVisualRect,
    val text: String = "New text",
    val style: TextStyleSpec = TextStyleSpec(fontSizePt = 13f),
    val backgroundArgb: Int? = null
)

/**
 * Image inserted from the tablet gallery onto a page.
 */
data class AddedImageElement(
    val id: String = UUID.randomUUID().toString(),
    val pageIndex: Int,
    val bounds: PdfVisualRect,
    val imageFilePath: String,
    val opacity: Float = 1f
)

/**
 * Shape or redaction box placed on a page.
 */
data class ShapeElement(
    val id: String = UUID.randomUUID().toString(),
    val pageIndex: Int,
    val bounds: PdfVisualRect,
    val kind: ShapeKind = ShapeKind.REDACTION,
    val fillArgb: Int = 0xFF141517.toInt(),
    val strokeArgb: Int = 0xFF263849.toInt(),
    val strokeWidthPt: Float = 1.5f,
    val opacity: Float = 1f
)

/**
 * Clean highlight or underline annotation placed on a page.
 */
data class AnnotationElement(
    val id: String = UUID.randomUUID().toString(),
    val pageIndex: Int,
    val bounds: PdfVisualRect,
    val kind: AnnotationKind = AnnotationKind.HIGHLIGHT,
    val colorArgb: Int = 0xFFF7D96F.toInt(),
    val opacity: Float = 0.42f
)

sealed interface SelectedElement {
    val pageIndex: Int
    val id: String

    data class ExistingText(override val pageIndex: Int, override val id: String) : SelectedElement
    data class NewTextBox(override val pageIndex: Int, override val id: String) : SelectedElement
    data class Image(override val pageIndex: Int, override val id: String) : SelectedElement
    data class Shape(override val pageIndex: Int, override val id: String) : SelectedElement
    data class Annotation(override val pageIndex: Int, override val id: String) : SelectedElement
}

/**
 * All pending edits on a single PDF page.
 */
data class PageEdits(
    val textEdits: Map<String, TextBlockEdit> = emptyMap(),
    val addedTextBoxes: List<AddedTextBox> = emptyList(),
    val addedImages: List<AddedImageElement> = emptyList(),
    val shapes: List<ShapeElement> = emptyList(),
    val annotations: List<AnnotationElement> = emptyList()
) {
    val isEmpty: Boolean
        get() = textEdits.isEmpty() &&
            addedTextBoxes.isEmpty() &&
            addedImages.isEmpty() &&
            shapes.isEmpty() &&
            annotations.isEmpty()
}

/**
 * Immutable snapshot of all edits across the open document for Undo/Redo history.
 */
data class DocumentEditSnapshot(
    val pageEdits: Map<Int, PageEdits> = emptyMap()
) {
    val hasAnyEdits: Boolean
        get() = pageEdits.values.any { !it.isEmpty }

    fun editsForPage(pageIndex: Int): PageEdits = pageEdits[pageIndex] ?: PageEdits()

    fun updatePage(pageIndex: Int, transform: (PageEdits) -> PageEdits): DocumentEditSnapshot {
        val current = editsForPage(pageIndex)
        val updated = transform(current)
        val nextMap = pageEdits.toMutableMap()
        if (updated.isEmpty) {
            nextMap.remove(pageIndex)
        } else {
            nextMap[pageIndex] = updated
        }
        return copy(pageEdits = nextMap)
    }
}

data class PageMetadata(
    val index: Int,
    val visualWidthPt: Float,
    val visualHeightPt: Float,
    val rotationDegrees: Int
)

@Serializable
data class RecentDocument(
    val id: String,
    val title: String,
    val uriString: String? = null,
    val localFilePath: String? = null,
    val lastModifiedMillis: Long,
    val pageCount: Int,
    val isSample: Boolean = false
)

data class OpenDocumentInfo(
    val id: String,
    val title: String,
    val sourceUriString: String?,
    val workingFilePath: String,
    val isSample: Boolean,
    val pages: List<PageMetadata>,
    val revision: Int = 0
) {
    val pageCount: Int get() = pages.size
}
