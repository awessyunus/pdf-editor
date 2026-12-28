package com.folioedit.app.pdf

import com.folioedit.app.model.DetectedTextBlock
import com.folioedit.app.model.FontFamilyOption
import com.folioedit.app.model.PdfFontMetadata
import com.folioedit.app.model.PdfVisualRect
import com.folioedit.app.model.TextAlignmentOption
import com.folioedit.app.model.TextStyleSpec
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDFontDescriptor
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.FileOutputStream
import java.io.StringWriter
import java.util.IdentityHashMap
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Automatic PDF Typography Detection Engine.
 *
 * Subclasses [PDFTextStripper] and hooks [processTextPosition] to capture exact live PDF graphics
 * state per glyph: original [PDFont] resource reference, subset-stripped clean font name, true
 * rendered font size from `TextPosition.textMatrix` + CTM, exact numeric weight (`100`–`900`) from
 * `PDFontDescriptor` (`fontWeight`, `stemV`, `isForceBold`, `isItalic`, `isSerif`, `isFixedPitch`)
 * + name keywords + faux-bold rendering mode, RGB non-stroking color, horizontal scaling (`Tz`),
 * exact baseline/ascent/descent geometry, and any embedded TrueType stream (`fontFile2`).
 */
class PdfTypographyExtractor(
    private val extractedFontsCacheDir: File? = null
) {

    internal data class CapturedGlyph(
        val unicode: String,
        val left: Float,
        val right: Float,
        val tightTop: Float,
        val tightBottom: Float,
        val baselineY: Float,
        val ascentPt: Float,
        val descentPt: Float,
        val renderedFontSizePt: Float,
        val rawFontName: String,
        val fontResourceName: String?,
        val extractedEmbeddedTtfPath: String?,
        val numericWeight: Int,
        val isItalic: Boolean,
        val isSerif: Boolean,
        val isMonospace: Boolean,
        val isFauxBold: Boolean,
        val renderingModeInt: Int,
        val strokeWidthPt: Float,
        val horizontalScalingPercent: Float,
        val colorArgb: Int
    )

    internal data class RawTypographyLine(
        val text: String,
        val left: Float,
        val right: Float,
        val tightTop: Float,
        val tightBottom: Float,
        val baselineY: Float,
        val ascentPt: Float,
        val descentPt: Float,
        val renderedFontSizePt: Float,
        val rawFontName: String,
        val fontResourceName: String?,
        val extractedEmbeddedTtfPath: String?,
        val numericWeight: Int,
        val isItalic: Boolean,
        val isSerif: Boolean,
        val isMonospace: Boolean,
        val isFauxBold: Boolean,
        val renderingModeInt: Int,
        val strokeWidthPt: Float,
        val horizontalScalingPercent: Float,
        val colorArgb: Int
    ) {
        val width: Float get() = (right - left).coerceAtLeast(1f)
    }

    private inner class TypographyStripper(
        page: PDPage
    ) : PDFTextStripper() {

        private val fontResourceByIdentity = IdentityHashMap<PDFont, String>()
        private val fontResourceByName = mutableMapOf<String, String>()
        private val extractedTtfPathByFont = IdentityHashMap<PDFont, String?>()

        private val glyphMetaByPosition = IdentityHashMap<TextPosition, CapturedGlyph>()
        val capturedLines = mutableListOf<RawTypographyLine>()

        init {
            sortByPosition = true
            indexPageFonts(page)
        }

        private fun indexPageFonts(page: PDPage) {
            val resources = page.resources ?: return
            for (cosName in resources.fontNames) {
                try {
                    val font = resources.getFont(cosName) ?: continue
                    fontResourceByIdentity[font] = cosName.name
                    val rawName = font.name.orEmpty()
                    if (rawName.isNotEmpty() && !fontResourceByName.containsKey(rawName)) {
                        fontResourceByName[rawName] = cosName.name
                    }
                    extractedTtfPathByFont[font] = extractEmbeddedTrueTypeIfPresent(font)
                } catch (_: Throwable) {
                }
            }
        }

        override fun processTextPosition(text: TextPosition) {
            try {
                val gs = graphicsState
                val textState = gs.textState
                val font = text.font
                val descriptor = font?.fontDescriptor
                val rawFontName = font?.name.orEmpty()

                val renderedSizePt = computeTrueRenderedFontSize(
                    text = text,
                    ctm = gs.currentTransformationMatrix
                )

                val renderingMode = textState.renderingMode ?: RenderingMode.FILL
                val renderingModeInt = renderingMode.intValue()
                val isStrokeBoldMode = renderingMode == RenderingMode.FILL_STROKE ||
                    renderingMode == RenderingMode.FILL_STROKE_CLIP ||
                    renderingMode == RenderingMode.STROKE
                val strokeWidth = if (isStrokeBoldMode) gs.lineWidth else 0f

                val horizontalScaling = computeHorizontalScalingPercent(
                    text = text,
                    tzPercent = textState.horizontalScaling
                )

                val colorArgb = extractNonStrokingArgb(gs)

                val weightInfo = detectWeightAndStyle(
                    rawFontName = rawFontName,
                    descriptor = descriptor,
                    isStrokeFauxBold = isStrokeBoldMode,
                    strokeWidthPt = strokeWidth
                )

                val baseline = text.yDirAdj
                val (ascentPt, descentPt) = computeExactAscentDescent(
                    text = text,
                    descriptor = descriptor,
                    renderedSizePt = renderedSizePt
                )

                val gx = text.xDirAdj
                val gw = text.widthDirAdj.coerceAtLeast(0.4f)
                val tightTop = (baseline - ascentPt).coerceAtLeast(0f)
                val tightBottom = baseline + descentPt

                val resName = font?.let { fontResourceByIdentity[it] ?: fontResourceByName[rawFontName] }
                val embeddedTtfPath = font?.let { extractedTtfPathByFont[it] }

                glyphMetaByPosition[text] = CapturedGlyph(
                    unicode = text.unicode.orEmpty(),
                    left = gx,
                    right = gx + gw,
                    tightTop = tightTop,
                    tightBottom = tightBottom,
                    baselineY = baseline,
                    ascentPt = ascentPt,
                    descentPt = descentPt,
                    renderedFontSizePt = renderedSizePt,
                    rawFontName = rawFontName,
                    fontResourceName = resName,
                    extractedEmbeddedTtfPath = embeddedTtfPath,
                    numericWeight = weightInfo.numericWeight,
                    isItalic = weightInfo.isItalic,
                    isSerif = weightInfo.isSerif,
                    isMonospace = weightInfo.isMonospace,
                    isFauxBold = weightInfo.isFauxBold,
                    renderingModeInt = renderingModeInt,
                    strokeWidthPt = strokeWidth,
                    horizontalScalingPercent = horizontalScaling,
                    colorArgb = colorArgb
                )
            } catch (_: Throwable) {
            }
            super.processTextPosition(text)
        }

        override fun writeString(text: String, textPositions: List<TextPosition>) {
            val trimmed = text.trim()
            if (trimmed.isEmpty() || textPositions.isEmpty()) {
                super.writeString(text, textPositions)
                return
            }

            val visiblePositions = textPositions.filter { !it.unicode.isNullOrBlank() }
            val activePositions = if (visiblePositions.isNotEmpty()) visiblePositions else textPositions
            val captured = activePositions.mapNotNull { glyphMetaByPosition[it] }

            if (captured.isNotEmpty()) {
                val minLeft = captured.minOf { it.left }
                val maxRight = captured.maxOf { it.right }
                val minTop = captured.minOf { it.tightTop }
                val maxBottom = captured.maxOf { it.tightBottom }
                val avgBaseline = captured.map { it.baselineY }.average().toFloat()
                val avgAscent = captured.map { it.ascentPt }.average().toFloat()
                val avgDescent = captured.map { it.descentPt }.average().toFloat()
                val avgSize = captured.map { it.renderedFontSizePt }.average().toFloat().coerceIn(5f, 120f)
                val avgScale = captured.map { it.horizontalScalingPercent }.average().toFloat().coerceIn(50f, 160f)

                // Pick dominant glyph style across the run
                val dominant = captured
                    .groupingBy { Triple(it.rawFontName, it.numericWeight, it.colorArgb) }
                    .eachCount()
                    .maxByOrNull { it.value }
                    ?.key

                val rep = captured.firstOrNull {
                    Triple(it.rawFontName, it.numericWeight, it.colorArgb) == dominant
                } ?: captured.first()

                capturedLines.add(
                    RawTypographyLine(
                        text = trimmed,
                        left = minLeft,
                        right = maxRight,
                        tightTop = minTop,
                        tightBottom = maxBottom,
                        baselineY = avgBaseline,
                        ascentPt = avgAscent,
                        descentPt = avgDescent,
                        renderedFontSizePt = avgSize,
                        rawFontName = rep.rawFontName,
                        fontResourceName = rep.fontResourceName,
                        extractedEmbeddedTtfPath = rep.extractedEmbeddedTtfPath,
                        numericWeight = rep.numericWeight,
                        isItalic = rep.isItalic,
                        isSerif = rep.isSerif,
                        isMonospace = rep.isMonospace,
                        isFauxBold = rep.isFauxBold,
                        renderingModeInt = rep.renderingModeInt,
                        strokeWidthPt = rep.strokeWidthPt,
                        horizontalScalingPercent = avgScale,
                        colorArgb = rep.colorArgb
                    )
                )
            }

            super.writeString(text, textPositions)
        }
    }

    /**
     * Extracts editable text blocks with complete typography metadata on a single 0-indexed page.
     */
    suspend fun extractBlocksForPage(
        pdfFilePath: String,
        pageIndex: Int
    ): List<DetectedTextBlock> = withContext(Dispatchers.IO) {
        val file = File(pdfFilePath)
        if (!file.exists()) return@withContext emptyList()

        PDDocument.load(file).use { document ->
            if (pageIndex !in 0 until document.numberOfPages) return@withContext emptyList()
            val page = document.getPage(pageIndex)
            val visualDims = PdfCoordinateMapper.visualDimensions(page.cropBox, page.rotation)

            val stripper = TypographyStripper(page).apply {
                startPage = pageIndex + 1
                endPage = pageIndex + 1
            }
            stripper.writeText(document, StringWriter())

            groupLinesIntoBlocks(
                lines = stripper.capturedLines,
                pageIndex = pageIndex,
                pageWidthPt = visualDims.widthPt,
                pageHeightPt = visualDims.heightPt
            )
        }
    }

    /**
     * Extracts clean, readable full-document prose for the distraction-free Clean Draft workspace.
     */
    suspend fun extractCleanDraftText(pdfFilePath: String): String = withContext(Dispatchers.IO) {
        val file = File(pdfFilePath)
        if (!file.exists()) return@withContext ""

        PDDocument.load(file).use { document ->
            val sections = mutableListOf<String>()
            for (pageIndex in 0 until document.numberOfPages) {
                val page = document.getPage(pageIndex)
                val visualDims = PdfCoordinateMapper.visualDimensions(page.cropBox, page.rotation)
                val stripper = TypographyStripper(page).apply {
                    startPage = pageIndex + 1
                    endPage = pageIndex + 1
                }
                stripper.writeText(document, StringWriter())
                val blocks = groupLinesIntoBlocks(
                    lines = stripper.capturedLines,
                    pageIndex = pageIndex,
                    pageWidthPt = visualDims.widthPt,
                    pageHeightPt = visualDims.heightPt
                )
                val pageText = blocks.joinToString("\n\n") { block ->
                    val prefix = when {
                        block.typography.renderedFontSizePt >= 16f && block.typography.numericWeight >= 600 -> "# "
                        block.typography.renderedFontSizePt >= 13.5f && block.typography.numericWeight >= 600 -> "## "
                        else -> ""
                    }
                    prefix + block.originalText
                }
                if (pageText.isNotBlank()) {
                    sections.add(pageText)
                }
            }
            sections.joinToString("\n\n---\n\n")
        }
    }

    internal fun groupLinesIntoBlocks(
        lines: List<RawTypographyLine>,
        pageIndex: Int,
        pageWidthPt: Float,
        pageHeightPt: Float
    ): List<DetectedTextBlock> {
        if (lines.isEmpty()) return emptyList()

        // Step 1: Merge fragments sitting on the same horizontal visual baseline
        val sorted = lines.sortedWith(compareBy<RawTypographyLine> { it.baselineY }.thenBy { it.left })
        val mergedHorizontal = mutableListOf<RawTypographyLine>()

        for (line in sorted) {
            val prev = mergedHorizontal.lastOrNull()
            val sameBaseline = prev != null &&
                abs(line.baselineY - prev.baselineY) <= max(prev.renderedFontSizePt, line.renderedFontSizePt) * 0.42f
            val closeHorizontally = prev != null &&
                (line.left - prev.right) <= max(prev.renderedFontSizePt, line.renderedFontSizePt) * 2.2f &&
                line.left >= prev.left - 4f
            val similarSize = prev != null &&
                abs(line.renderedFontSizePt - prev.renderedFontSizePt) <= max(prev.renderedFontSizePt, line.renderedFontSizePt) * 0.22f
            val sameColor = prev != null && prev.colorArgb == line.colorArgb

            if (prev != null && sameBaseline && closeHorizontally && similarSize && sameColor) {
                val gap = line.left - prev.right
                val separator = if (gap > prev.renderedFontSizePt * 0.16f && !prev.text.endsWith(" ")) " " else ""
                mergedHorizontal[mergedHorizontal.lastIndex] = prev.copy(
                    text = prev.text + separator + line.text,
                    left = min(prev.left, line.left),
                    right = max(prev.right, line.right),
                    tightTop = min(prev.tightTop, line.tightTop),
                    tightBottom = max(prev.tightBottom, line.tightBottom),
                    baselineY = (prev.baselineY + line.baselineY) * 0.5f,
                    ascentPt = max(prev.ascentPt, line.ascentPt),
                    descentPt = max(prev.descentPt, line.descentPt),
                    renderedFontSizePt = (prev.renderedFontSizePt + line.renderedFontSizePt) * 0.5f
                )
            } else {
                mergedHorizontal.add(line)
            }
        }

        // Step 2: Group adjacent vertical lines with matching typography & alignment into blocks
        val grouped = mutableListOf<MutableList<RawTypographyLine>>()
        for (line in mergedHorizontal) {
            val currentGroup = grouped.lastOrNull()
            if (currentGroup != null && shouldMergeIntoParagraph(currentGroup.last(), line)) {
                currentGroup.add(line)
            } else {
                grouped.add(mutableListOf(line))
            }
        }

        // Step 3: Materialize DetectedTextBlock instances with both generous tap bounds & tight erase bounds
        return grouped.mapIndexed { idx, group ->
            val first = group.first()
            val minLeft = group.minOf { it.left }.coerceIn(0f, pageWidthPt)
            val minTop = group.minOf { it.tightTop }.coerceIn(0f, pageHeightPt)
            val maxRight = group.maxOf { it.right }.coerceIn(minLeft + 4f, pageWidthPt)
            val maxBottom = group.maxOf { it.tightBottom }.coerceIn(minTop + 4f, pageHeightPt)

            val avgFontSize = group.map { it.renderedFontSizePt }.average().toFloat().coerceIn(5f, 120f)
            val avgAscent = group.map { it.ascentPt }.average().toFloat().coerceAtLeast(avgFontSize * 0.72f)
            val avgDescent = group.map { it.descentPt }.average().toFloat().coerceAtLeast(avgFontSize * 0.18f)
            val combinedText = group.joinToString("\n") { it.text }
            val lineSpacing = if (group.size > 1) {
                group.zipWithNext { a, b -> (b.baselineY - a.baselineY).coerceAtLeast(avgFontSize * 1.05f) }
                    .average()
                    .toFloat()
            } else {
                avgFontSize * 1.28f
            }

            // Tight glyph erase rectangle (preserves adjacent underlines, rules, and borders)
            val tightPadH = 0.7f
            val tightPadV = 0.5f
            val tightLeft = (minLeft - tightPadH).coerceAtLeast(0f)
            val tightTop = (minTop - tightPadV).coerceAtLeast(0f)
            val tightW = ((maxRight + tightPadH) - tightLeft).coerceAtMost(pageWidthPt - tightLeft)
            val tightH = ((maxBottom + tightPadV) - tightTop).coerceAtMost(pageHeightPt - tightTop)
            val tightRect = PdfVisualRect(tightLeft, tightTop, tightW, tightH)

            // Slightly padded interactive editor bounds for comfortable tapping & typing
            val uiPadH = 2.0f
            val uiPadV = 1.5f
            val uiLeft = (minLeft - uiPadH).coerceAtLeast(0f)
            val uiTop = (minTop - uiPadV).coerceAtLeast(0f)
            val uiW = ((maxRight + uiPadH) - uiLeft).coerceAtMost(pageWidthPt - uiLeft)
            val uiH = ((maxBottom + uiPadV) - uiTop).coerceAtMost(pageHeightPt - uiTop)
            val uiRect = PdfVisualRect(uiLeft, uiTop, uiW, uiH)

            val alignment = inferAlignment(group, pageWidthPt)
            val cleanInfo = parseCleanFontName(first.rawFontName)

            val fallbackFamily = when {
                first.isMonospace -> FontFamilyOption.MONOSPACE
                first.isSerif -> FontFamilyOption.SERIF
                else -> FontFamilyOption.SANS
            }

            val typography = PdfFontMetadata(
                rawPdfFontName = first.rawFontName,
                cleanFontName = cleanInfo.cleanFullName,
                cleanFamilyName = cleanInfo.cleanFamilyName,
                fontResourceName = first.fontResourceName,
                extractedEmbeddedTtfPath = first.extractedEmbeddedTtfPath,
                numericWeight = first.numericWeight,
                isItalic = first.isItalic,
                isSerif = first.isSerif,
                isMonospace = first.isMonospace,
                isFauxBold = first.isFauxBold,
                renderingModeInt = first.renderingModeInt,
                strokeWidthPt = first.strokeWidthPt,
                horizontalScalingPercent = first.horizontalScalingPercent,
                renderedFontSizePt = avgFontSize,
                colorArgb = first.colorArgb,
                exactLeftPt = minLeft,
                exactBaselineYPt = first.baselineY,
                lineSpacingPt = lineSpacing,
                ascentPt = avgAscent,
                descentPt = avgDescent
            )

            val style = TextStyleSpec(
                fontFamily = fallbackFamily,
                fontSizePt = avgFontSize,
                fontWeight = first.numericWeight,
                isBold = first.numericWeight >= 650,
                isItalic = first.isItalic,
                colorArgb = first.colorArgb,
                alignment = alignment,
                matchOriginalFont = true,
                horizontalScalingPercent = first.horizontalScalingPercent
            )

            DetectedTextBlock(
                id = "p${pageIndex}_b${idx}",
                pageIndex = pageIndex,
                originalText = combinedText,
                bounds = uiRect,
                tightGlyphBounds = tightRect,
                baselineY = first.baselineY,
                inferredStyle = style,
                typography = typography,
                lineHeightPt = lineSpacing
            )
        }
    }

    private fun shouldMergeIntoParagraph(prev: RawTypographyLine, next: RawTypographyLine): Boolean {
        val avgSize = (prev.renderedFontSizePt + next.renderedFontSizePt) * 0.5f
        if (abs(prev.renderedFontSizePt - next.renderedFontSizePt) > avgSize * 0.14f) return false
        if (prev.numericWeight != next.numericWeight) return false
        if (prev.isItalic != next.isItalic) return false
        if (prev.colorArgb != next.colorArgb) return false

        val famA = parseCleanFontName(prev.rawFontName).cleanFamilyName
        val famB = parseCleanFontName(next.rawFontName).cleanFamilyName
        if (!famA.equals(famB, ignoreCase = true)) return false

        val baselineGap = next.baselineY - prev.baselineY
        if (baselineGap <= 0f || baselineGap > avgSize * 1.85f) return false

        val leftDiff = abs(prev.left - next.left)
        val centerPrev = (prev.left + prev.right) * 0.5f
        val centerNext = (next.left + next.right) * 0.5f
        val centerDiff = abs(centerPrev - centerNext)
        val horizontalOverlap = min(prev.right, next.right) > max(prev.left, next.left)

        return horizontalOverlap && (leftDiff <= avgSize * 1.8f || centerDiff <= avgSize * 1.2f)
    }

    private fun inferAlignment(group: List<RawTypographyLine>, pageWidthPt: Float): TextAlignmentOption {
        if (group.isEmpty() || pageWidthPt <= 0f) return TextAlignmentOption.LEFT
        val first = group.first()
        val pageCenter = pageWidthPt * 0.5f
        val lineCenter = (first.left + first.right) * 0.5f
        val leftMargin = first.left
        val rightMargin = pageWidthPt - first.right

        return when {
            group.size == 1 && abs(lineCenter - pageCenter) <= 18f && leftMargin > 90f && rightMargin > 90f ->
                TextAlignmentOption.CENTER
            group.size > 1 && group.all { abs(((it.left + it.right) * 0.5f) - pageCenter) <= 16f } &&
                group.any { abs(it.left - first.left) > 8f } ->
                TextAlignmentOption.CENTER
            rightMargin < 80f && leftMargin > pageWidthPt * 0.45f ->
                TextAlignmentOption.RIGHT
            else -> TextAlignmentOption.LEFT
        }
    }

    private fun extractEmbeddedTrueTypeIfPresent(font: PDFont): String? {
        val dir = extractedFontsCacheDir ?: return null
        val fontFile2 = font.fontDescriptor?.fontFile2 ?: return null
        return try {
            val bytes = fontFile2.createInputStream().use { it.readBytes() }
            if (bytes.size < 1024 || !isValidTrueTypeHeader(bytes)) return null
            dir.mkdirs()
            val hash = "${font.name.orEmpty()}_${bytes.size}_${bytes.contentHashCode()}".hashCode().toUInt().toString(16)
            val outFile = File(dir, "embedded_$hash.ttf")
            if (!outFile.exists() || outFile.length() != bytes.size.toLong()) {
                FileOutputStream(outFile).use { it.write(bytes) }
            }
            outFile.absolutePath
        } catch (_: Throwable) {
            null
        }
    }

    companion object {
        internal data class CleanFontNameResult(
            val cleanFullName: String,
            val cleanFamilyName: String
        )

        internal data class WeightAndStyleInfo(
            val numericWeight: Int,
            val isItalic: Boolean,
            val isSerif: Boolean,
            val isMonospace: Boolean,
            val isFauxBold: Boolean
        )

        private val SUBSET_PREFIX_REGEX = Regex("^[A-Z]{6}\\+")
        private val CAMEL_SPLIT_REGEX = Regex("(?<=[a-z])(?=[A-Z])")
        private val STYLE_SUFFIX_REGEX = Regex(
            "(?i)(?:[-_,\\s]+)?(ExtraLight|UltraLight|SemiBold|DemiBold|ExtraBold|UltraBold|BoldItalic|BoldOblique|LightItalic|MediumItalic|Thin|Light|Book|Regular|Roman|Normal|Medium|Demi|Bold|Heavy|Black|Italic|Oblique|Condensed|Narrow)+$"
        )

        /**
         * Strips 6-letter PDF subset prefixes (`KLMNOP+`) and PostScript suffixes (`PSMT`, `MT`, `PS`)
         * to produce a clean human-readable font name and base family name.
         *
         * Examples:
         * - `KLMNOP+Calibri-Light` -> full=`Calibri Light`, family=`Calibri`
         * - `TimesNewRomanPSMT` -> full=`Times New Roman`, family=`Times New Roman`
         * - `TimesNewRomanPS-BoldItalicMT` -> full=`Times New Roman Bold Italic`, family=`Times New Roman`
         * - `ArialMT` -> full=`Arial`, family=`Arial`
         */
        fun parseCleanFontName(rawPdfFontName: String): CleanFontNameResult {
            val trimmed = rawPdfFontName.trim()
            if (trimmed.isEmpty()) return CleanFontNameResult("Sans", "Sans")

            // 1. Strip 6-letter subset tag (e.g. ABCDEF+Calibri-Light)
            var cleaned = SUBSET_PREFIX_REGEX.replaceFirst(trimmed, "")

            // 2. Strip trailing PostScript/Monotype suffixes
            cleaned = cleaned
                .replace(Regex("PSMT$", RegexOption.IGNORE_CASE), "")
                .replace(Regex("MT$", RegexOption.IGNORE_CASE), "")
                .replace(Regex("PS(?=[-_,\\s]|$)", RegexOption.IGNORE_CASE), "")

            // 3. Split separators and camelCase into readable words
            val spaced = cleaned
                .replace(",", " ")
                .replace("_", " ")
                .replace("-", " ")
                .replace(CAMEL_SPLIT_REGEX, " ")
                .replace(Regex("\\s+"), " ")
                .trim()

            // Normalize known canonical aliases
            val normalizedFull = normalizeCanonicalAliases(spaced)

            // Derive clean family name without trailing weight/italic descriptors
            var family = normalizedFull
            repeat(3) {
                val stripped = STYLE_SUFFIX_REGEX.replace(family, "").trim()
                if (stripped.isNotEmpty() && stripped != family) {
                    family = stripped
                }
            }
            if (family.isEmpty()) family = normalizedFull

            return CleanFontNameResult(
                cleanFullName = normalizedFull.ifEmpty { "Sans" },
                cleanFamilyName = family.ifEmpty { "Sans" }
            )
        }

        private fun normalizeCanonicalAliases(spaced: String): String {
            val lower = spaced.lowercase()
            return when {
                lower.startsWith("times new roman") -> spaced
                lower.startsWith("times roman") -> spaced.replaceFirst(Regex("(?i)^times roman"), "Times New Roman")
                lower.startsWith("times ") -> spaced.replaceFirst(Regex("(?i)^times"), "Times New Roman")
                lower == "times" -> "Times New Roman"
                lower.startsWith("nimbus rom") -> spaced.replaceFirst(Regex("(?i)^nimbus rom[^ ]*"), "Times New Roman")
                lower.startsWith("nimbus san") -> spaced.replaceFirst(Regex("(?i)^nimbus san[^ ]*"), "Helvetica")
                lower.startsWith("courier new") -> spaced
                lower.startsWith("courier") -> spaced.replaceFirst(Regex("(?i)^courier"), "Courier New")
                else -> spaced
            }
        }

        /**
         * Determines exact numeric font weight (`100`–`900`), italic, serif, monospace, and faux-bold
         * using `PDFontDescriptor` (`fontWeight`, `stemV`, `isForceBold`, `isItalic`, `isSerif`,
         * `isFixedPitch`), name weight keywords, and `RenderingMode`.
         */
        fun detectWeightAndStyle(
            rawFontName: String,
            descriptor: PDFontDescriptor?,
            isStrokeFauxBold: Boolean = false,
            strokeWidthPt: Float = 0f
        ): WeightAndStyleInfo {
            val cleaned = SUBSET_PREFIX_REGEX.replaceFirst(rawFontName.trim(), "")
            val lower = cleaned.lowercase()

            // 1. Explicit weight keywords in font name (highest precision)
            val nameWeight: Int? = when {
                lower.contains("hairline") || lower.contains("thin") -> 100
                lower.contains("extralight") || lower.contains("ultralight") || lower.contains("xlight") -> 200
                lower.contains("light") -> 300
                lower.contains("semibold") || lower.contains("demibold") || Regex("\\bdemi\\b|demi(?=[-_\\s]|$)").containsMatchIn(lower) -> 600
                lower.contains("extrabold") || lower.contains("ultrabold") || lower.contains("heavy") -> 800
                lower.contains("black") -> 900
                lower.contains("medium") -> 500
                lower.contains("bold") -> 700
                lower.contains("book") || lower.contains("regular") || lower.contains("roman") || lower.contains("normal") -> 400
                else -> null
            }

            // 2. Descriptor fontWeight (OS/2 usWeightClass, typically 100..900)
            val descriptorWeight: Int? = descriptor?.fontWeight
                ?.takeIf { it >= 50f && it <= 1000f }
                ?.let { ((it / 100f).roundToInt() * 100).coerceIn(100, 900) }

            // 3. Descriptor stemV stroke-thickness heuristic
            val stemWeight: Int? = descriptor?.stemV
                ?.takeIf { it > 1f }
                ?.let { stemV ->
                    when {
                        stemV <= 42f -> 200
                        stemV <= 62f -> 300
                        stemV <= 95f -> 400
                        stemV <= 118f -> 500
                        stemV <= 138f -> 600
                        stemV <= 175f -> 700
                        else -> 800
                    }
                }

            var resolvedWeight = nameWeight ?: descriptorWeight ?: stemWeight ?: 400
            val forceBold = descriptor?.isForceBold == true
            val isFauxBold = isStrokeFauxBold || (forceBold && resolvedWeight < 650)

            if (isStrokeFauxBold && resolvedWeight < 600) {
                resolvedWeight = if (strokeWidthPt > 0.35f) 700 else 600
            } else if (forceBold && resolvedWeight < 650) {
                resolvedWeight = 700
            }

            val isItalic = (descriptor?.isItalic == true) ||
                ((descriptor?.italicAngle ?: 0f) != 0f) ||
                lower.contains("italic") ||
                lower.contains("oblique") ||
                lower.contains("slant")

            val isMonospace = (descriptor?.isFixedPitch == true) ||
                lower.contains("courier") ||
                lower.contains("cousine") ||
                lower.contains("consolas") ||
                lower.contains("mono") ||
                lower.contains("menlo") ||
                lower.contains("monaco") ||
                lower.contains("inconsolata") ||
                lower.contains("code")

            val isSerif = !isMonospace && (
                (descriptor?.isSerif == true) ||
                    lower.contains("times") ||
                    lower.contains("tinos") ||
                    lower.contains("cambria") ||
                    lower.contains("caladea") ||
                    lower.contains("georgia") ||
                    lower.contains("serif") ||
                    lower.contains("garamond") ||
                    lower.contains("palatino") ||
                    lower.contains("baskerville") ||
                    lower.contains("roman")
                )

            return WeightAndStyleInfo(
                numericWeight = resolvedWeight,
                isItalic = isItalic,
                isSerif = isSerif,
                isMonospace = isMonospace,
                isFauxBold = isFauxBold
            )
        }

        /**
         * Computes the true rendered font size in PDF points from `TextPosition.textMatrix`
         * (which in PDFBox 2.0 is `textRenderingMatrix = fontParams * Tm * CTM`) with CTM fallback.
         */
        internal fun computeTrueRenderedFontSize(
            text: TextPosition,
            ctm: com.tom_roush.pdfbox.util.Matrix?
        ): Float {
            val tm = text.textMatrix
            if (tm != null) {
                // Vertical basis vector magnitude of text rendering matrix (handles 0/90/180/270 rotations)
                val renderedVertical = hypot(tm.shearX.toDouble(), tm.scaleY.toDouble()).toFloat()
                if (renderedVertical in 2f..240f) {
                    return renderedVertical
                }
            }
            val ptSize = text.fontSizeInPt
            if (ptSize in 2f..240f) return ptSize
            val ctmScale = ctm?.let { hypot(it.shearX.toDouble(), it.scaleY.toDouble()).toFloat() }?.takeIf { it > 0.01f } ?: 1f
            val fallback = text.fontSize * ctmScale
            return if (fallback in 2f..240f) fallback else 12f
        }

        private fun computeHorizontalScalingPercent(
            text: TextPosition,
            tzPercent: Float
        ): Float {
            val tz = tzPercent.takeIf { it in 40f..200f } ?: 100f
            val tm = text.textMatrix ?: return tz
            val vScale = hypot(tm.shearX.toDouble(), tm.scaleY.toDouble()).toFloat()
            val hScale = hypot(tm.scaleX.toDouble(), tm.shearY.toDouble()).toFloat()
            if (vScale > 0.5f && hScale > 0.5f) {
                val matrixRatioPct = (hScale / vScale) * 100f
                if (abs(matrixRatioPct - 100f) > 2.5f && matrixRatioPct in 50f..160f) {
                    return matrixRatioPct
                }
            }
            return tz
        }

        private fun extractNonStrokingArgb(gs: com.tom_roush.pdfbox.pdmodel.graphics.state.PDGraphicsState): Int {
            return try {
                val pdColor = gs.nonStrokingColor ?: return 0xFF1C1B19.toInt()
                val rgb24 = pdColor.toRGB()
                0xFF000000.toInt() or (rgb24 and 0x00FFFFFF)
            } catch (_: Throwable) {
                0xFF1C1B19.toInt()
            }
        }

        private fun computeExactAscentDescent(
            text: TextPosition,
            descriptor: PDFontDescriptor?,
            renderedSizePt: Float
        ): Pair<Float, Float> {
            val descAscent = descriptor?.ascent
                ?.takeIf { it in 400f..1300f }
                ?.let { (it / 1000f) * renderedSizePt }
            val descDescent = descriptor?.descent
                ?.takeIf { abs(it) in 100f..500f }
                ?.let { (abs(it) / 1000f) * renderedSizePt }

            val glyphH = text.heightDir.takeIf { it > 0.5f } ?: (renderedSizePt * 0.72f)
            val ascent = (descAscent ?: max(glyphH * 1.04f, renderedSizePt * 0.78f))
                .coerceIn(renderedSizePt * 0.68f, renderedSizePt * 1.15f)
            val descent = (descDescent ?: (renderedSizePt * 0.22f))
                .coerceIn(renderedSizePt * 0.14f, renderedSizePt * 0.36f)
            return ascent to descent
        }

        fun isValidTrueTypeHeader(bytes: ByteArray): Boolean {
            if (bytes.size < 4) return false
            val b0 = bytes[0].toInt() and 0xFF
            val b1 = bytes[1].toInt() and 0xFF
            val b2 = bytes[2].toInt() and 0xFF
            val b3 = bytes[3].toInt() and 0xFF
            val isTtf = (b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00)
            val isTrue = (b0 == 't'.code && b1 == 'r'.code && b2 == 'u'.code && b3 == 'e'.code)
            val isOtto = (b0 == 'O'.code && b1 == 'T'.code && b2 == 'T'.code && b3 == 'O'.code)
            return isTtf || isTrue || isOtto
        }
    }
}
