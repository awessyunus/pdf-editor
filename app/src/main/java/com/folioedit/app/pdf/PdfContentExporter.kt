package com.folioedit.app.pdf

import android.graphics.BitmapFactory
import com.folioedit.app.model.AddedImageElement
import com.folioedit.app.model.AddedTextBox
import com.folioedit.app.model.AnnotationElement
import com.folioedit.app.model.AnnotationKind
import com.folioedit.app.model.CleanDraftExportConfig
import com.folioedit.app.model.DocumentEditSnapshot
import com.folioedit.app.model.FontFamilyOption
import com.folioedit.app.model.PageEdits
import com.folioedit.app.model.PdfFontMetadata
import com.folioedit.app.model.PdfVisualRect
import com.folioedit.app.model.ShapeElement
import com.folioedit.app.model.ShapeKind
import com.folioedit.app.model.TextAlignmentOption
import com.folioedit.app.model.TextBlockEdit
import com.folioedit.app.model.TextStyleSpec
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import com.tom_roush.pdfbox.pdmodel.graphics.image.LosslessFactory
import com.tom_roush.pdfbox.pdmodel.graphics.state.PDExtendedGraphicsState
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs

/**
 * Writes pending edits cleanly into a valid PDF file via PDFBox [PDPageContentStream],
 * using [AutoFontResolver] to preserve exact original PDF fonts (Priority 1) or embed
 * metric-matched / weight-matched TrueType fonts via `PDType0Font.load` (Priority 2),
 * tightening the background erase rectangle to the exact glyph ascent/descent box.
 */
class PdfContentExporter(
    private val autoFontResolver: AutoFontResolver? = null
) {

    /**
     * Applies [snapshot] onto [sourcePdfFile] and writes the resulting PDF to [destinationPdfFile].
     */
    suspend fun exportEditedPdf(
        sourcePdfFile: File,
        destinationPdfFile: File,
        snapshot: DocumentEditSnapshot
    ) = withContext(Dispatchers.IO) {
        val tempFile = File(destinationPdfFile.parentFile, "${destinationPdfFile.name}.tmp")
        PDDocument.load(sourcePdfFile).use { document ->
            val exportFontCache = mutableMapOf<String, PDType0Font>()
            for ((pageIndex, pageEdits) in snapshot.pageEdits) {
                if (pageEdits.isEmpty) continue
                if (pageIndex !in 0 until document.numberOfPages) continue
                val page = document.getPage(pageIndex)
                applyPageEdits(document, page, pageEdits, exportFontCache)
            }
            document.save(tempFile)
        }
        if (destinationPdfFile.exists()) {
            destinationPdfFile.delete()
        }
        if (!tempFile.renameTo(destinationPdfFile)) {
            tempFile.copyTo(destinationPdfFile, overwrite = true)
            tempFile.delete()
        }
    }

    /**
     * Exports a Clean Draft text document into a freshly typeset, cleanly formatted multi-page PDF.
     */
    suspend fun exportCleanDraftPdf(
        draftText: String,
        config: CleanDraftExportConfig,
        destinationPdfFile: File
    ) = withContext(Dispatchers.IO) {
        val tempFile = File(destinationPdfFile.parentFile, "${destinationPdfFile.name}.tmp")
        val pageRect = PDRectangle.LETTER // 612 x 792 pt
        val margin = config.marginPt.coerceIn(36f, 108f)
        val contentWidth = pageRect.width - margin * 2f

        val regularFont = resolveFont(config.fontFamily, isBold = false, isItalic = false)
        val boldFont = resolveFont(config.fontFamily, isBold = true, isItalic = false)
        val italicFont = resolveFont(config.fontFamily, isBold = false, isItalic = true)

        PDDocument().use { document ->
            var page = PDPage(pageRect)
            document.addPage(page)
            var stream = PDPageContentStream(document, page)
            var cursorY = pageRect.height - margin

            fun startNewPage() {
                stream.close()
                page = PDPage(pageRect)
                document.addPage(page)
                stream = PDPageContentStream(document, page)
                cursorY = pageRect.height - margin
            }

            fun ensureSpace(neededPt: Float) {
                val bottomLimit = margin + if (config.includePageNumbers) 22f else 0f
                if (cursorY - neededPt < bottomLimit) {
                    startNewPage()
                }
            }

            // Document title header if non-empty
            val cleanTitle = config.title.trim()
            if (cleanTitle.isNotEmpty()) {
                val titleSize = (config.bodyFontSizePt * 1.75f).coerceIn(18f, 26f)
                val titleLines = wrapTextToWidth(cleanTitle, boldFont, titleSize, contentWidth, isUnicodeFont = false)
                stream.setNonStrokingColor(28, 28, 26)
                for (line in titleLines) {
                    ensureSpace(titleSize * 1.3f)
                    cursorY -= titleSize
                    stream.beginText()
                    stream.setFont(boldFont, titleSize)
                    stream.newLineAtOffset(margin, cursorY)
                    stream.showText(sanitizeForFont(line, boldFont, isUnicodeFont = false))
                    stream.endText()
                    cursorY -= titleSize * 0.35f
                }
                cursorY -= 4f
                stream.setStrokingColor(209, 204, 196)
                stream.setLineWidth(0.75f)
                stream.moveTo(margin, cursorY)
                stream.lineTo(pageRect.width - margin, cursorY)
                stream.stroke()
                cursorY -= 20f
            }

            val paragraphs = draftText
                .replace("\r\n", "\n")
                .split(Regex("\n{2,}"))
                .map { it.trim() }
                .filter { it.isNotEmpty() }

            for (rawPara in paragraphs) {
                when {
                    rawPara == "---" || rawPara == "***" -> {
                        if (cursorY < pageRect.height - margin - 60f) {
                            startNewPage()
                        }
                    }

                    rawPara.startsWith("# ") -> {
                        val heading = rawPara.removePrefix("# ").trim()
                        val hSize = (config.bodyFontSizePt * 1.45f).coerceIn(15f, 22f)
                        val lines = wrapTextToWidth(heading, boldFont, hSize, contentWidth, isUnicodeFont = false)
                        cursorY -= 8f
                        stream.setNonStrokingColor(28, 28, 26)
                        for (line in lines) {
                            ensureSpace(hSize * 1.35f)
                            cursorY -= hSize
                            stream.beginText()
                            stream.setFont(boldFont, hSize)
                            stream.newLineAtOffset(margin, cursorY)
                            stream.showText(sanitizeForFont(line, boldFont, isUnicodeFont = false))
                            stream.endText()
                            cursorY -= hSize * 0.35f
                        }
                        cursorY -= 6f
                    }

                    rawPara.startsWith("## ") -> {
                        val heading = rawPara.removePrefix("## ").trim()
                        val hSize = (config.bodyFontSizePt * 1.22f).coerceIn(13f, 18f)
                        val lines = wrapTextToWidth(heading, boldFont, hSize, contentWidth, isUnicodeFont = false)
                        cursorY -= 6f
                        stream.setNonStrokingColor(41, 56, 71)
                        for (line in lines) {
                            ensureSpace(hSize * 1.35f)
                            cursorY -= hSize
                            stream.beginText()
                            stream.setFont(boldFont, hSize)
                            stream.newLineAtOffset(margin, cursorY)
                            stream.showText(sanitizeForFont(line, boldFont, isUnicodeFont = false))
                            stream.endText()
                            cursorY -= hSize * 0.32f
                        }
                        cursorY -= 4f
                    }

                    rawPara.startsWith("> ") -> {
                        val quote = rawPara.lines().joinToString(" ") { it.removePrefix("> ").trim() }
                        val qSize = config.bodyFontSizePt
                        val lineStep = qSize * config.lineSpacingMultiplier
                        val lines = wrapTextToWidth(quote, italicFont, qSize, contentWidth - 20f, isUnicodeFont = false)
                        val blockHeight = lines.size * lineStep + 12f
                        ensureSpace(blockHeight)

                        val boxTop = cursorY
                        stream.setNonStrokingColor(242, 240, 235)
                        stream.addRect(margin, boxTop - blockHeight, contentWidth, blockHeight)
                        stream.fill()
                        stream.setNonStrokingColor(59, 92, 120)
                        stream.addRect(margin, boxTop - blockHeight, 3f, blockHeight)
                        stream.fill()

                        cursorY -= 8f
                        stream.setNonStrokingColor(56, 56, 51)
                        for (line in lines) {
                            cursorY -= qSize
                            stream.beginText()
                            stream.setFont(italicFont, qSize)
                            stream.newLineAtOffset(margin + 14f, cursorY)
                            stream.showText(sanitizeForFont(line, italicFont, isUnicodeFont = false))
                            stream.endText()
                            cursorY -= (lineStep - qSize)
                        }
                        cursorY = boxTop - blockHeight - 12f
                    }

                    else -> {
                        val bodySize = config.bodyFontSizePt
                        val lineStep = bodySize * config.lineSpacingMultiplier
                        val joined = rawPara.lines().joinToString(" ") { it.trim() }
                        val lines = wrapTextToWidth(joined, regularFont, bodySize, contentWidth, isUnicodeFont = false)
                        stream.setNonStrokingColor(36, 36, 33)
                        for (line in lines) {
                            ensureSpace(lineStep)
                            cursorY -= bodySize
                            stream.beginText()
                            stream.setFont(regularFont, bodySize)
                            stream.newLineAtOffset(margin, cursorY)
                            stream.showText(sanitizeForFont(line, regularFont, isUnicodeFont = false))
                            stream.endText()
                            cursorY -= (lineStep - bodySize)
                        }
                        cursorY -= bodySize * 0.65f
                    }
                }
            }
            stream.close()

            if (config.includePageNumbers) {
                val total = document.numberOfPages
                for (i in 0 until total) {
                    val p = document.getPage(i)
                    PDPageContentStream(document, p, PDPageContentStream.AppendMode.APPEND, true, true).use { footer ->
                        val label = "${i + 1} / $total"
                        val fSize = 9.5f
                        val labelW = safeStringWidth(regularFont, label, fSize, isUnicodeFont = false)
                        footer.setNonStrokingColor(122, 120, 115)
                        footer.beginText()
                        footer.setFont(regularFont, fSize)
                        footer.newLineAtOffset((pageRect.width - labelW) * 0.5f, margin * 0.52f)
                        footer.showText(label)
                        footer.endText()
                    }
                }
            }

            document.save(tempFile)
        }

        if (destinationPdfFile.exists()) {
            destinationPdfFile.delete()
        }
        if (!tempFile.renameTo(destinationPdfFile)) {
            tempFile.copyTo(destinationPdfFile, overwrite = true)
            tempFile.delete()
        }
    }

    private fun applyPageEdits(
        document: PDDocument,
        page: PDPage,
        edits: PageEdits,
        exportFontCache: MutableMap<String, PDType0Font>
    ) {
        val cropBox = page.cropBox
        val visualDims = PdfCoordinateMapper.visualDimensions(cropBox, page.rotation)
        val visualToPageMatrix = PdfCoordinateMapper.visualBottomLeftToPageMatrix(cropBox, page.rotation)

        PDPageContentStream(
            document,
            page,
            PDPageContentStream.AppendMode.APPEND,
            true,
            true
        ).use { stream ->
            stream.saveGraphicsState()
            stream.transform(visualToPageMatrix)

            // 1. Highlights & Underlines
            for (annotation in edits.annotations) {
                drawAnnotation(stream, annotation, visualDims.heightPt)
            }

            // 2. Inserted images
            for (imageEl in edits.addedImages) {
                drawImage(document, stream, imageEl, visualDims.heightPt)
            }

            // 3. Shapes & Redaction boxes
            for (shape in edits.shapes) {
                drawShape(stream, shape, visualDims.heightPt)
            }

            // 4. Edited existing text blocks (tight glyph ascent/descent mask + auto-matched font)
            for (textEdit in edits.textEdits.values) {
                drawTextBlockEdit(document, page, stream, textEdit, visualDims.heightPt, exportFontCache)
            }

            // 5. Newly added text boxes
            for (textBox in edits.addedTextBoxes) {
                drawAddedTextBox(document, page, stream, textBox, visualDims.heightPt, exportFontCache)
            }

            stream.restoreGraphicsState()
        }
    }

    private fun drawTextBlockEdit(
        document: PDDocument,
        page: PDPage,
        stream: PDPageContentStream,
        edit: TextBlockEdit,
        visualHeightPt: Float,
        exportFontCache: MutableMap<String, PDType0Font>
    ) {
        // Tightened background erase rectangle matching exact glyph ascent/descent bounds
        // so nearby underlines, horizontal rules, and table borders stay completely intact.
        val maskBl = PdfCoordinateMapper.topLeftToBottomLeftRect(edit.tightMaskBounds, visualHeightPt)

        stream.saveGraphicsState()
        setNonStrokingArgb(stream, edit.sampledBackgroundArgb)
        stream.addRect(maskBl.x, maskBl.y, maskBl.width, maskBl.height)
        stream.fill()
        stream.restoreGraphicsState()

        if (edit.editedText.isEmpty()) return

        val resolved = autoFontResolver?.resolveForPdfExport(
            document = document,
            page = page,
            metadata = edit.originalTypography,
            editedText = edit.editedText,
            style = edit.style,
            exportFontCache = exportFontCache
        ) ?: AutoFontResolver.ResolvedPdfFont.StandardFallback(
            resolveFont(edit.style.fontFamily, edit.style.fontWeight >= 650, edit.style.isItalic)
        )

        val wasMovedOrResized = abs(edit.editedBounds.left - edit.originalBounds.left) > 1.5f ||
            abs(edit.editedBounds.top - edit.originalBounds.top) > 1.5f

        val typography = edit.originalTypography
        val exactStartX = if (!wasMovedOrResized && typography.exactLeftPt > 0f) {
            typography.exactLeftPt
        } else {
            edit.editedBounds.left
        }
        val exactFirstBaselineY = if (!wasMovedOrResized && typography.exactBaselineYPt > 0f) {
            typography.exactBaselineYPt
        } else {
            edit.editedBounds.top + edit.style.fontSizePt * 0.88f
        }
        val sizeRatio = (edit.style.fontSizePt / typography.renderedFontSizePt.coerceAtLeast(4f)).coerceIn(0.4f, 4f)
        val exactLeading = (typography.lineSpacingPt * sizeRatio).coerceAtLeast(edit.style.fontSizePt * 1.12f)

        val layoutBounds = PdfVisualRect(
            left = exactStartX,
            top = edit.editedBounds.top,
            width = edit.editedBounds.width.coerceAtLeast(edit.tightMaskBounds.width),
            height = edit.editedBounds.height
        )

        drawResolvedWrappedText(
            stream = stream,
            text = edit.editedText,
            bounds = layoutBounds,
            firstBaselineVisualY = exactFirstBaselineY,
            lineSpacingPt = exactLeading,
            style = edit.style,
            resolvedFont = resolved,
            visualHeightPt = visualHeightPt
        )
    }

    private fun drawAddedTextBox(
        document: PDDocument,
        page: PDPage,
        stream: PDPageContentStream,
        textBox: AddedTextBox,
        visualHeightPt: Float,
        exportFontCache: MutableMap<String, PDType0Font>
    ) {
        val bg = textBox.backgroundArgb
        if (bg != null) {
            val alpha = (bg ushr 24) and 0xFF
            if (alpha > 0) {
                val bl = PdfCoordinateMapper.topLeftToBottomLeftRect(textBox.bounds, visualHeightPt)
                stream.saveGraphicsState()
                applyAlpha(stream, alpha / 255f)
                setNonStrokingArgb(stream, bg)
                stream.addRect(bl.x, bl.y, bl.width, bl.height)
                stream.fill()
                stream.restoreGraphicsState()
            }
        }

        if (textBox.text.isEmpty()) return

        val innerRect = PdfVisualRect(
            left = textBox.bounds.left + 4f,
            top = textBox.bounds.top + 3f,
            width = (textBox.bounds.width - 8f).coerceAtLeast(12f),
            height = (textBox.bounds.height - 6f).coerceAtLeast(12f)
        )

        val resolved = autoFontResolver?.resolveForPdfExport(
            document = document,
            page = page,
            metadata = null,
            editedText = textBox.text,
            style = textBox.style,
            exportFontCache = exportFontCache
        ) ?: AutoFontResolver.ResolvedPdfFont.StandardFallback(
            resolveFont(textBox.style.fontFamily, textBox.style.fontWeight >= 650, textBox.style.isItalic)
        )

        drawResolvedWrappedText(
            stream = stream,
            text = textBox.text,
            bounds = innerRect,
            firstBaselineVisualY = innerRect.top + textBox.style.fontSizePt * 0.90f,
            lineSpacingPt = textBox.style.fontSizePt * 1.28f,
            style = textBox.style,
            resolvedFont = resolved,
            visualHeightPt = visualHeightPt
        )
    }

    private fun drawResolvedWrappedText(
        stream: PDPageContentStream,
        text: String,
        bounds: PdfVisualRect,
        firstBaselineVisualY: Float,
        lineSpacingPt: Float,
        style: TextStyleSpec,
        resolvedFont: AutoFontResolver.ResolvedPdfFont,
        visualHeightPt: Float
    ) {
        val font = resolvedFont.font
        val isUnicode = resolvedFont.isUnicodeCapable
        val fontSize = style.fontSizePt.coerceIn(5f, 120f)
        val hzScale = style.horizontalScalingPercent.coerceIn(50f, 160f)
        val effectiveWrapWidth = (bounds.width / (hzScale / 100f)).coerceAtLeast(fontSize * 2f)
        val lines = wrapTextToWidth(text, font, fontSize, effectiveWrapWidth, isUnicodeFont = isUnicode)

        stream.saveGraphicsState()
        setNonStrokingArgb(stream, style.colorArgb)

        // Reproduce faux-bold stroke rendering mode when preserving the exact original PDFont
        if (resolvedFont is AutoFontResolver.ResolvedPdfFont.ExactOriginal && resolvedFont.isFauxBold) {
            stream.setRenderingMode(resolvedFont.renderingMode)
            setStrokingArgb(stream, style.colorArgb)
            stream.setLineWidth(resolvedFont.strokeWidthPt.coerceIn(0.15f, 2.5f))
        } else {
            stream.setRenderingMode(RenderingMode.FILL)
        }

        var baselineVisualY = firstBaselineVisualY

        for (line in lines) {
            val safeLine = sanitizeForFont(line, font, isUnicodeFont = isUnicode)
            val lineWidth = safeStringWidth(font, safeLine, fontSize, isUnicodeFont = isUnicode) * (hzScale / 100f)
            val x = when (style.alignment) {
                TextAlignmentOption.LEFT -> bounds.left
                TextAlignmentOption.CENTER -> bounds.left + ((bounds.width - lineWidth) * 0.5f).coerceAtLeast(0f)
                TextAlignmentOption.RIGHT -> bounds.left + (bounds.width - lineWidth).coerceAtLeast(0f)
            }
            val blPoint = PdfCoordinateMapper.topLeftToBottomLeftPoint(x, baselineVisualY, visualHeightPt)

            stream.beginText()
            stream.setFont(font, fontSize)
            if (abs(hzScale - 100f) > 0.5f) {
                stream.setHorizontalScaling(hzScale)
            }
            stream.newLineAtOffset(blPoint.x, blPoint.y)
            stream.showText(safeLine)
            stream.endText()

            baselineVisualY += lineSpacingPt
        }

        stream.restoreGraphicsState()
    }

    private fun drawImage(
        document: PDDocument,
        stream: PDPageContentStream,
        imageEl: AddedImageElement,
        visualHeightPt: Float
    ) {
        val file = File(imageEl.imageFilePath)
        if (!file.exists()) return
        val bitmap = BitmapFactory.decodeFile(file.absolutePath) ?: return
        try {
            val pdImage = LosslessFactory.createFromImage(document, bitmap)
            val bl = PdfCoordinateMapper.topLeftToBottomLeftRect(imageEl.bounds, visualHeightPt)
            stream.saveGraphicsState()
            if (imageEl.opacity < 0.99f) {
                applyAlpha(stream, imageEl.opacity.coerceIn(0.05f, 1f))
            }
            stream.drawImage(pdImage, bl.x, bl.y, bl.width, bl.height)
            stream.restoreGraphicsState()
        } finally {
            bitmap.recycle()
        }
    }

    private fun drawShape(
        stream: PDPageContentStream,
        shape: ShapeElement,
        visualHeightPt: Float
    ) {
        val bl = PdfCoordinateMapper.topLeftToBottomLeftRect(shape.bounds, visualHeightPt)
        stream.saveGraphicsState()
        applyAlpha(stream, shape.opacity.coerceIn(0.05f, 1f))
        when (shape.kind) {
            ShapeKind.REDACTION -> {
                setNonStrokingArgb(stream, shape.fillArgb)
                stream.addRect(bl.x, bl.y, bl.width, bl.height)
                stream.fill()
            }

            ShapeKind.FILLED_BOX -> {
                setNonStrokingArgb(stream, shape.fillArgb)
                setStrokingArgb(stream, shape.strokeArgb)
                stream.setLineWidth(shape.strokeWidthPt.coerceIn(0.5f, 12f))
                stream.addRect(bl.x, bl.y, bl.width, bl.height)
                stream.fillAndStroke()
            }

            ShapeKind.OUTLINE_BOX -> {
                setStrokingArgb(stream, shape.strokeArgb)
                stream.setLineWidth(shape.strokeWidthPt.coerceIn(0.5f, 12f))
                stream.addRect(bl.x, bl.y, bl.width, bl.height)
                stream.stroke()
            }
        }
        stream.restoreGraphicsState()
    }

    private fun drawAnnotation(
        stream: PDPageContentStream,
        annotation: AnnotationElement,
        visualHeightPt: Float
    ) {
        val bl = PdfCoordinateMapper.topLeftToBottomLeftRect(annotation.bounds, visualHeightPt)
        stream.saveGraphicsState()
        when (annotation.kind) {
            AnnotationKind.HIGHLIGHT -> {
                applyAlpha(stream, annotation.opacity.coerceIn(0.15f, 0.7f))
                setNonStrokingArgb(stream, annotation.colorArgb)
                stream.addRect(bl.x, bl.y, bl.width, bl.height)
                stream.fill()
            }

            AnnotationKind.UNDERLINE -> {
                applyAlpha(stream, annotation.opacity.coerceIn(0.4f, 1f))
                setStrokingArgb(stream, annotation.colorArgb)
                stream.setLineWidth(2.0f)
                stream.moveTo(bl.x, bl.y + 1.5f)
                stream.lineTo(bl.x + bl.width, bl.y + 1.5f)
                stream.stroke()
            }
        }
        stream.restoreGraphicsState()
    }

    private fun applyAlpha(stream: PDPageContentStream, alpha: Float) {
        val gs = PDExtendedGraphicsState().apply {
            nonStrokingAlphaConstant = alpha
            strokingAlphaConstant = alpha
        }
        stream.setGraphicsStateParameters(gs)
    }

    private fun setNonStrokingArgb(stream: PDPageContentStream, argb: Int) {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        stream.setNonStrokingColor(r, g, b)
    }

    private fun setStrokingArgb(stream: PDPageContentStream, argb: Int) {
        val r = (argb shr 16) and 0xFF
        val g = (argb shr 8) and 0xFF
        val b = argb and 0xFF
        stream.setStrokingColor(r, g, b)
    }

    companion object {
        fun resolveFont(
            family: FontFamilyOption,
            isBold: Boolean,
            isItalic: Boolean
        ): PDFont = when (family) {
            FontFamilyOption.SANS -> when {
                isBold && isItalic -> PDType1Font.HELVETICA_BOLD_OBLIQUE
                isBold -> PDType1Font.HELVETICA_BOLD
                isItalic -> PDType1Font.HELVETICA_OBLIQUE
                else -> PDType1Font.HELVETICA
            }

            FontFamilyOption.SERIF -> when {
                isBold && isItalic -> PDType1Font.TIMES_BOLD_ITALIC
                isBold -> PDType1Font.TIMES_BOLD
                isItalic -> PDType1Font.TIMES_ITALIC
                else -> PDType1Font.TIMES_ROMAN
            }

            FontFamilyOption.MONOSPACE -> when {
                isBold && isItalic -> PDType1Font.COURIER_BOLD_OBLIQUE
                isBold -> PDType1Font.COURIER_BOLD
                isItalic -> PDType1Font.COURIER_OBLIQUE
                else -> PDType1Font.COURIER
            }
        }

        fun wrapTextToWidth(
            text: String,
            font: PDFont,
            fontSizePt: Float,
            maxWidthPt: Float,
            isUnicodeFont: Boolean = false
        ): List<String> {
            val effectiveMaxWidth = maxWidthPt.coerceAtLeast(fontSizePt * 2f)
            val result = mutableListOf<String>()
            val paragraphs = text.replace("\r\n", "\n").split("\n")

            for (paragraph in paragraphs) {
                if (paragraph.isBlank()) {
                    result.add("")
                    continue
                }
                val words = paragraph.split(Regex("\\s+")).filter { it.isNotEmpty() }
                var currentLine = StringBuilder()

                for (word in words) {
                    val candidate = if (currentLine.isEmpty()) word else "$currentLine $word"
                    val candidateWidth = safeStringWidth(font, candidate, fontSizePt, isUnicodeFont)
                    if (candidateWidth <= effectiveMaxWidth) {
                        currentLine = StringBuilder(candidate)
                    } else {
                        if (currentLine.isNotEmpty()) {
                            result.add(currentLine.toString())
                            currentLine = StringBuilder()
                        }
                        if (safeStringWidth(font, word, fontSizePt, isUnicodeFont) <= effectiveMaxWidth) {
                            currentLine.append(word)
                        } else {
                            var chunk = StringBuilder()
                            for (ch in word) {
                                val next = chunk.toString() + ch
                                if (chunk.isNotEmpty() && safeStringWidth(font, next, fontSizePt, isUnicodeFont) > effectiveMaxWidth) {
                                    result.add(chunk.toString())
                                    chunk = StringBuilder().append(ch)
                                } else {
                                    chunk.append(ch)
                                }
                            }
                            currentLine = chunk
                        }
                    }
                }
                if (currentLine.isNotEmpty()) {
                    result.add(currentLine.toString())
                }
            }
            return result
        }

        fun safeStringWidth(
            font: PDFont,
            text: String,
            fontSizePt: Float,
            isUnicodeFont: Boolean = false
        ): Float {
            val safe = sanitizeForFont(text, font, isUnicodeFont)
            return try {
                font.getStringWidth(safe) / 1000f * fontSizePt
            } catch (_: Throwable) {
                safe.length * fontSizePt * 0.52f
            }
        }

        fun sanitizeForFont(input: String, font: PDFont, isUnicodeFont: Boolean): String {
            if (!isUnicodeFont) {
                return sanitizeForType1Font(input, font)
            }
            val normalized = input.replace('\t', ' ').replace('\u00A0', ' ')
            val sb = StringBuilder(normalized.length)
            for (ch in normalized) {
                if (ch.code < 32) continue
                val s = ch.toString()
                val ok = try {
                    font.encode(s)
                    true
                } catch (_: Throwable) {
                    false
                }
                if (ok) sb.append(ch) else sb.append(' ')
            }
            return sb.toString()
        }

        fun sanitizeForType1Font(input: String, font: PDFont): String {
            val normalized = input
                .replace('\u2018', '\'')
                .replace('\u2019', '\'')
                .replace('\u201C', '"')
                .replace('\u201D', '"')
                .replace('\u2013', '-')
                .replace('\u2014', '-')
                .replace('\u2026', '.')
                .replace('\u00A0', ' ')
                .replace('\t', ' ')

            val sb = StringBuilder(normalized.length)
            for (ch in normalized) {
                if (ch.code < 32) continue
                val s = ch.toString()
                val encodable = try {
                    font.encode(s)
                    true
                } catch (_: Throwable) {
                    false
                }
                if (encodable) {
                    sb.append(ch)
                } else {
                    sb.append('?')
                }
            }
            return sb.toString()
        }
    }
}
