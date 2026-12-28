package com.folioedit.app.pdf

import com.folioedit.app.model.DetectedTextBlock
import com.folioedit.app.model.FontFamilyOption
import com.folioedit.app.model.PdfVisualRect
import com.folioedit.app.model.TextAlignmentOption
import com.folioedit.app.model.TextStyleSpec
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.text.PDFTextStripper
import com.tom_roush.pdfbox.text.TextPosition
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.StringWriter
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.min

/**
 * Custom [PDFTextStripper] subclass that records exact character positions, font metrics,
 * and bounding boxes in visual PDF coordinate space, then groups lines into editable text blocks.
 */
class PdfTextBlockExtractor {

    internal data class RawTextLine(
        val text: String,
        val left: Float,
        val top: Float,
        val right: Float,
        val bottom: Float,
        val baselineY: Float,
        val fontSizePt: Float,
        val fontName: String
    ) {
        val height: Float get() = (bottom - top).coerceAtLeast(fontSizePt)
        val width: Float get() = (right - left).coerceAtLeast(1f)
    }

    private class PositioningStripper : PDFTextStripper() {
        val capturedLines = mutableListOf<RawTextLine>()

        init {
            sortByPosition = true
        }

        override fun writeString(text: String, textPositions: List<TextPosition>) {
            val trimmed = text.trim()
            if (trimmed.isEmpty() || textPositions.isEmpty()) {
                super.writeString(text, textPositions)
                return
            }

            // Filter out leading/trailing whitespace glyphs for accurate visual bounding boxes
            val visibleGlyphs = textPositions.filter { !it.unicode.isNullOrBlank() }
            val glyphs = if (visibleGlyphs.isNotEmpty()) visibleGlyphs else textPositions

            var minLeft = Float.MAX_VALUE
            var maxRight = Float.MIN_VALUE
            var minTop = Float.MAX_VALUE
            var maxBottom = Float.MIN_VALUE
            var fontSizeSum = 0f
            var baselineSum = 0f

            for (pos in glyphs) {
                val gx = pos.xDirAdj
                val gw = pos.widthDirAdj.coerceAtLeast(0.5f)
                val baseline = pos.yDirAdj
                val ptSize = pos.fontSizeInPt.takeIf { it > 1f }
                    ?: pos.heightDir.takeIf { it > 1f }
                    ?: 12f
                val glyphHeight = max(pos.heightDir, ptSize * 0.85f)
                val ascent = glyphHeight * 0.92f
                val descent = ptSize * 0.24f

                val gTop = (baseline - ascent).coerceAtLeast(0f)
                val gBottom = baseline + descent

                minLeft = min(minLeft, gx)
                maxRight = max(maxRight, gx + gw)
                minTop = min(minTop, gTop)
                maxBottom = max(maxBottom, gBottom)
                fontSizeSum += ptSize
                baselineSum += baseline
            }

            val avgFontSize = (fontSizeSum / glyphs.size).coerceIn(6f, 96f)
            val avgBaseline = baselineSum / glyphs.size
            val dominantFontName = glyphs
                .groupingBy { it.font?.name.orEmpty() }
                .eachCount()
                .maxByOrNull { it.value }
                ?.key
                .orEmpty()

            capturedLines.add(
                RawTextLine(
                    text = trimmed,
                    left = minLeft,
                    top = minTop,
                    right = maxRight,
                    bottom = maxBottom,
                    baselineY = avgBaseline,
                    fontSizePt = avgFontSize,
                    fontName = dominantFontName
                )
            )
            super.writeString(text, textPositions)
        }
    }

    /**
     * Extracts editable text blocks on a single 0-indexed page.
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

            val stripper = PositioningStripper().apply {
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
                val stripper = PositioningStripper().apply {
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
                    val prefix = if (block.inferredStyle.fontSizePt >= 16f && block.inferredStyle.isBold) {
                        "# "
                    } else if (block.inferredStyle.fontSizePt >= 13.5f && block.inferredStyle.isBold) {
                        "## "
                    } else {
                        ""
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
        lines: List<RawTextLine>,
        pageIndex: Int,
        pageWidthPt: Float,
        pageHeightPt: Float
    ): List<DetectedTextBlock> {
        if (lines.isEmpty()) return emptyList()

        // Step 1: Merge fragments that sit on the same horizontal visual line
        val sorted = lines.sortedWith(compareBy<RawTextLine> { it.baselineY }.thenBy { it.left })
        val mergedHorizontal = mutableListOf<RawTextLine>()

        for (line in sorted) {
            val prev = mergedHorizontal.lastOrNull()
            val sameBaseline = prev != null &&
                abs(line.baselineY - prev.baselineY) <= max(prev.fontSizePt, line.fontSizePt) * 0.45f
            val closeHorizontally = prev != null &&
                (line.left - prev.right) <= max(prev.fontSizePt, line.fontSizePt) * 2.2f &&
                line.left >= prev.left - 4f
            val similarSize = prev != null &&
                abs(line.fontSizePt - prev.fontSizePt) <= max(prev.fontSizePt, line.fontSizePt) * 0.25f

            if (prev != null && sameBaseline && closeHorizontally && similarSize) {
                val gap = line.left - prev.right
                val separator = if (gap > prev.fontSizePt * 0.16f && !prev.text.endsWith(" ")) " " else ""
                mergedHorizontal[mergedHorizontal.lastIndex] = RawTextLine(
                    text = prev.text + separator + line.text,
                    left = min(prev.left, line.left),
                    top = min(prev.top, line.top),
                    right = max(prev.right, line.right),
                    bottom = max(prev.bottom, line.bottom),
                    baselineY = (prev.baselineY + line.baselineY) * 0.5f,
                    fontSizePt = (prev.fontSizePt + line.fontSizePt) * 0.5f,
                    fontName = prev.fontName.ifEmpty { line.fontName }
                )
            } else {
                mergedHorizontal.add(line)
            }
        }

        // Step 2: Group adjacent vertical lines with matching typography & alignment into editable blocks
        val grouped = mutableListOf<MutableList<RawTextLine>>()
        for (line in mergedHorizontal) {
            val currentGroup = grouped.lastOrNull()
            if (currentGroup != null && shouldMergeIntoParagraph(currentGroup.last(), line)) {
                currentGroup.add(line)
            } else {
                grouped.add(mutableListOf(line))
            }
        }

        // Step 3: Materialize DetectedTextBlock instances with slight generous hit padding
        return grouped.mapIndexed { idx, group ->
            val minLeft = group.minOf { it.left }.coerceIn(0f, pageWidthPt)
            val minTop = group.minOf { it.top }.coerceIn(0f, pageHeightPt)
            val maxRight = group.maxOf { it.right }.coerceIn(minLeft + 4f, pageWidthPt)
            val maxBottom = group.maxOf { it.bottom }.coerceIn(minTop + 4f, pageHeightPt)
            val avgFontSize = group.map { it.fontSizePt }.average().toFloat().coerceIn(7f, 72f)
            val primaryFontName = group.first().fontName
            val combinedText = group.joinToString("\n") { it.text }
            val lineHeight = if (group.size > 1) {
                val deltas = group.zipWithNext { a, b -> (b.baselineY - a.baselineY).coerceAtLeast(avgFontSize * 1.1f) }
                deltas.average().toFloat()
            } else {
                avgFontSize * 1.32f
            }

            val padH = 2.5f
            val padV = 2.0f
            val paddedLeft = (minLeft - padH).coerceAtLeast(0f)
            val paddedTop = (minTop - padV).coerceAtLeast(0f)
            val paddedWidth = ((maxRight + padH) - paddedLeft).coerceAtMost(pageWidthPt - paddedLeft)
            val paddedHeight = ((maxBottom + padV) - paddedTop).coerceAtMost(pageHeightPt - paddedTop)

            val alignment = inferAlignment(group, pageWidthPt)
            val style = inferTextStyle(primaryFontName, avgFontSize, alignment)

            DetectedTextBlock(
                id = "p${pageIndex}_b${idx}",
                pageIndex = pageIndex,
                originalText = combinedText,
                bounds = PdfVisualRect(paddedLeft, paddedTop, paddedWidth, paddedHeight),
                baselineY = group.first().baselineY,
                inferredStyle = style,
                lineHeightPt = lineHeight
            )
        }
    }

    private fun shouldMergeIntoParagraph(prev: RawTextLine, next: RawTextLine): Boolean {
        val avgSize = (prev.fontSizePt + next.fontSizePt) * 0.5f
        val sizeDelta = abs(prev.fontSizePt - next.fontSizePt)
        if (sizeDelta > avgSize * 0.16f) return false

        val styleA = inferTextStyle(prev.fontName, prev.fontSizePt, TextAlignmentOption.LEFT)
        val styleB = inferTextStyle(next.fontName, next.fontSizePt, TextAlignmentOption.LEFT)
        if (styleA.fontFamily != styleB.fontFamily || styleA.isBold != styleB.isBold) return false

        val baselineGap = next.baselineY - prev.baselineY
        if (baselineGap <= 0f || baselineGap > avgSize * 1.85f) return false

        // Left margins align closely, or centers align closely (for centered multi-line headings)
        val leftDiff = abs(prev.left - next.left)
        val centerPrev = (prev.left + prev.right) * 0.5f
        val centerNext = (next.left + next.right) * 0.5f
        val centerDiff = abs(centerPrev - centerNext)
        val horizontalOverlap = min(prev.right, next.right) > max(prev.left, next.left)

        return horizontalOverlap && (leftDiff <= avgSize * 1.8f || centerDiff <= avgSize * 1.2f)
    }

    private fun inferAlignment(group: List<RawTextLine>, pageWidthPt: Float): TextAlignmentOption {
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

    internal fun inferTextStyle(
        fontName: String,
        fontSizePt: Float,
        alignment: TextAlignmentOption
    ): TextStyleSpec {
        val lower = fontName.lowercase()
        val family = when {
            lower.contains("courier") || lower.contains("mono") || lower.contains("consolas") || lower.contains("code") ->
                FontFamilyOption.MONOSPACE
            lower.contains("times") || lower.contains("serif") || lower.contains("georgia") ||
                lower.contains("garamond") || lower.contains("palatino") || lower.contains("cambria") ->
                FontFamilyOption.SERIF
            else -> FontFamilyOption.SANS
        }
        val isBold = lower.contains("bold") || lower.contains("black") || lower.contains("semibold") || lower.contains("demi")
        val isItalic = lower.contains("italic") || lower.contains("oblique") || lower.contains("slant")
        return TextStyleSpec(
            fontFamily = family,
            fontSizePt = fontSizePt,
            isBold = isBold,
            isItalic = isItalic,
            colorArgb = 0xFF1C1B19.toInt(),
            alignment = alignment
        )
    }
}
