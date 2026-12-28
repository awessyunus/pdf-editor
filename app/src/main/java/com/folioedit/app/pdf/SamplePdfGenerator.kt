package com.folioedit.app.pdf

import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.PDPageContentStream
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDType1Font
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Programmatically generates a crisp 3-page sample PDF into app storage on first launch
 * using PDFBox, containing styled headings, multi-line body paragraphs, a summary callout box,
 * and a vector graphic so every editing tool can be verified immediately offline.
 */
class SamplePdfGenerator {

    suspend fun ensureSamplePdfExists(destinationFile: File): File = withContext(Dispatchers.IO) {
        if (destinationFile.exists() && destinationFile.length() > 1024L) {
            return@withContext destinationFile
        }
        destinationFile.parentFile?.mkdirs()
        generateSamplePdf(destinationFile)
        destinationFile
    }

    fun generateSamplePdf(destinationFile: File) {
        val pageRect = PDRectangle.LETTER // 612 x 792 pt
        val margin = 58f
        val contentWidth = pageRect.width - margin * 2f

        PDDocument().use { document ->
            buildPageOne(document, pageRect, margin, contentWidth)
            buildPageTwo(document, pageRect, margin, contentWidth)
            buildPageThree(document, pageRect, margin, contentWidth)
            document.save(destinationFile)
        }
    }

    private fun buildPageOne(
        document: PDDocument,
        pageRect: PDRectangle,
        margin: Float,
        contentWidth: Float
    ) {
        val page = PDPage(pageRect)
        document.addPage(page)

        PDPageContentStream(document, page).use { stream ->
            var y = pageRect.height - margin

            // Top eyebrow tag
            drawTextLine(
                stream = stream,
                text = "FOLIOEDIT EDITORIAL BRIEF  |  OFFLINE WORKSPACE SAMPLE",
                font = PDType1Font.HELVETICA_BOLD,
                size = 8.5f,
                x = margin,
                y = y,
                r = 56,
                g = 89,
                b = 117
            )
            y -= 28f

            // Main Title
            drawTextLine(
                stream = stream,
                text = "Designing Calm, High-Precision",
                font = PDType1Font.TIMES_BOLD,
                size = 24f,
                x = margin,
                y = y,
                r = 28,
                g = 28,
                b = 26
            )
            y -= 28f
            drawTextLine(
                stream = stream,
                text = "Document Workflows on Tablets",
                font = PDType1Font.TIMES_BOLD,
                size = 24f,
                x = margin,
                y = y,
                r = 28,
                g = 28,
                b = 26
            )
            y -= 18f

            // Metadata subtitle
            drawTextLine(
                stream = stream,
                text = "Prepared by Studio Architecture Group  -  Revision 2.4  -  Confidential Draft",
                font = PDType1Font.HELVETICA_OBLIQUE,
                size = 10.5f,
                x = margin,
                y = y,
                r = 107,
                g = 105,
                b = 99
            )
            y -= 16f

            // Hairline divider
            stream.setStrokingColor(214, 209, 199)
            stream.setLineWidth(0.8f)
            stream.moveTo(margin, y)
            stream.lineTo(pageRect.width - margin, y)
            stream.stroke()
            y -= 26f

            // Section 1 Heading
            drawTextLine(
                stream = stream,
                text = "1. Executive Overview",
                font = PDType1Font.HELVETICA_BOLD,
                size = 14.5f,
                x = margin,
                y = y,
                r = 38,
                g = 56,
                b = 74
            )
            y -= 20f

            // Multi-line paragraph 1
            y = drawParagraph(
                stream = stream,
                text = "Modern tablet workspaces demand software that treats typography with the same care as print publishing. Rather than cluttering the canvas with floating ribbons, a calm editing environment keeps the page at center stage while offering instant access to precision content tools.",
                font = PDType1Font.TIMES_ROMAN,
                size = 11.5f,
                x = margin,
                startY = y,
                maxWidth = contentWidth,
                leading = 16.5f
            )
            y -= 14f

            // Multi-line paragraph 2
            y = drawParagraph(
                stream = stream,
                text = "Tap Edit Text in the toolbar above to inspect detected paragraphs on this page. Selecting any highlighted region opens an inline editor where you can revise wording, refine font family, adjust size or alignment, and export clean PDF output completely offline.",
                font = PDType1Font.TIMES_ROMAN,
                size = 11.5f,
                x = margin,
                startY = y,
                maxWidth = contentWidth,
                leading = 16.5f
            )
            y -= 22f

            // Summary Callout Box (warm neutral surface + accent stripe)
            val calloutHeight = 114f
            val calloutBottom = y - calloutHeight
            stream.setNonStrokingColor(243, 240, 233) // Warm editorial parchment tint
            stream.addRect(margin, calloutBottom, contentWidth, calloutHeight)
            stream.fill()

            stream.setStrokingColor(217, 209, 196)
            stream.setLineWidth(0.75f)
            stream.addRect(margin, calloutBottom, contentWidth, calloutHeight)
            stream.stroke()

            stream.setNonStrokingColor(46, 87, 112)
            stream.addRect(margin, calloutBottom, 4f, calloutHeight)
            stream.fill()

            var calloutY = y - 22f
            drawTextLine(
                stream = stream,
                text = "KEY SUMMARY CALLOUT",
                font = PDType1Font.HELVETICA_BOLD,
                size = 9.5f,
                x = margin + 18f,
                y = calloutY,
                r = 46,
                g = 87,
                b = 112
            )
            calloutY -= 18f
            drawParagraph(
                stream = stream,
                text = "All document edits remain local on your device. Original text boxes inside shaded callouts like this one are automatically masked using the sampled local surface color so revisions blend naturally into the layout without leaving harsh white patches.",
                font = PDType1Font.HELVETICA,
                size = 10.5f,
                x = margin + 18f,
                startY = calloutY,
                maxWidth = contentWidth - 34f,
                leading = 15.2f,
                r = 46,
                g = 46,
                b = 43
            )

            y = calloutBottom - 28f

            // Section 1.2 Heading
            drawTextLine(
                stream = stream,
                text = "Key Capabilities Included in This Sample",
                font = PDType1Font.HELVETICA_BOLD,
                size = 13f,
                x = margin,
                y = y,
                r = 38,
                g = 56,
                b = 74
            )
            y -= 19f

            drawParagraph(
                stream = stream,
                text = "Try switching to Clean Draft mode to rewrite this brief in a distraction-free prose editor, or open the Page Organizer to reorder, rotate, duplicate, insert blank pages, or merge pages from another local PDF file.",
                font = PDType1Font.TIMES_ROMAN,
                size = 11.5f,
                x = margin,
                startY = y,
                maxWidth = contentWidth,
                leading = 16.5f
            )

            drawFooter(stream, pageRect, margin, "FolioEdit Sample Brief", "Page 1 of 3")
        }
    }

    private fun buildPageTwo(
        document: PDDocument,
        pageRect: PDRectangle,
        margin: Float,
        contentWidth: Float
    ) {
        val page = PDPage(pageRect)
        document.addPage(page)

        PDPageContentStream(document, page).use { stream ->
            var y = pageRect.height - margin

            drawTextLine(
                stream = stream,
                text = "2. Performance & Readability Metrics",
                font = PDType1Font.HELVETICA_BOLD,
                size = 17f,
                x = margin,
                y = y,
                r = 31,
                g = 41,
                b = 54
            )
            y -= 22f

            y = drawParagraph(
                stream = stream,
                text = "High-DPI offline rendering keeps serifs, hairlines, and vector charts sharp across landscape and portrait tablet orientations. Below is a native PDF vector graphic illustrating quarterly editorial throughput across four milestone releases.",
                font = PDType1Font.TIMES_ROMAN,
                size = 11.5f,
                x = margin,
                startY = y,
                maxWidth = contentWidth,
                leading = 16.5f
            )
            y -= 24f

            // Vector Graphic Card Container
            val chartHeight = 250f
            val chartBottom = y - chartHeight
            stream.setNonStrokingColor(250, 249, 248)
            stream.addRect(margin, chartBottom, contentWidth, chartHeight)
            stream.fill()

            stream.setStrokingColor(219, 217, 209)
            stream.setLineWidth(0.8f)
            stream.addRect(margin, chartBottom, contentWidth, chartHeight)
            stream.stroke()

            // Chart Header
            drawTextLine(
                stream = stream,
                text = "Figure 1. Quarterly Document Throughput Index (Vector Graphic)",
                font = PDType1Font.HELVETICA_BOLD,
                size = 10.5f,
                x = margin + 18f,
                y = y - 22f,
                r = 41,
                g = 51,
                b = 61
            )

            // Plot area coordinates
            val plotLeft = margin + 46f
            val plotRight = margin + contentWidth - 26f
            val plotBottom = chartBottom + 44f
            val plotTop = y - 46f
            val plotHeight = plotTop - plotBottom
            val plotWidth = plotRight - plotLeft

            // Horizontal subtle gridlines + Y labels
            val gridSteps = 4
            for (step in 0..gridSteps) {
                val gy = plotBottom + (plotHeight * step / gridSteps)
                stream.setStrokingColor(224, 222, 214)
                stream.setLineWidth(0.6f)
                stream.moveTo(plotLeft, gy)
                stream.lineTo(plotRight, gy)
                stream.stroke()

                drawTextLine(
                    stream = stream,
                    text = "${step * 25}",
                    font = PDType1Font.COURIER,
                    size = 8.5f,
                    x = margin + 18f,
                    y = gy - 3f,
                    r = 115,
                    g = 112,
                    b = 107
                )
            }

            // Bars (Q1..Q4)
            data class BarItem(val label: String, val value: Float, val r: Int, val g: Int, val b: Int)
            val bars = listOf(
                BarItem("Q1", 0.48f, 112, 140, 163),
                BarItem("Q2", 0.64f, 79, 117, 145),
                BarItem("Q3", 0.79f, 56, 94, 122),
                BarItem("Q4", 0.92f, 191, 107, 64)
            )

            val slotWidth = plotWidth / bars.size
            val barWidth = slotWidth * 0.46f
            val trendPoints = mutableListOf<Pair<Float, Float>>()

            bars.forEachIndexed { index, bar ->
                val bx = plotLeft + index * slotWidth + (slotWidth - barWidth) * 0.5f
                val bh = plotHeight * bar.value
                stream.setNonStrokingColor(bar.r, bar.g, bar.b)
                stream.addRect(bx, plotBottom, barWidth, bh)
                stream.fill()

                val centerX = bx + barWidth * 0.5f
                trendPoints.add(centerX to (plotBottom + bh + 6f))

                // Value label above bar
                drawTextLine(
                    stream = stream,
                    text = "${(bar.value * 100).toInt()}%",
                    font = PDType1Font.HELVETICA_BOLD,
                    size = 8.5f,
                    x = centerX - 10f,
                    y = plotBottom + bh + 10f,
                    r = 51,
                    g = 51,
                    b = 48
                )

                // Quarter label below axis
                drawTextLine(
                    stream = stream,
                    text = bar.label,
                    font = PDType1Font.HELVETICA_BOLD,
                    size = 9.5f,
                    x = centerX - 7f,
                    y = plotBottom - 16f,
                    r = 64,
                    g = 64,
                    b = 61
                )
            }

            // Vector trend polyline + square markers
            stream.setStrokingColor(36, 46, 56)
            stream.setLineWidth(1.4f)
            trendPoints.forEachIndexed { idx, (px, py) ->
                if (idx == 0) stream.moveTo(px, py) else stream.lineTo(px, py)
            }
            stream.stroke()

            for ((px, py) in trendPoints) {
                stream.setNonStrokingColor(250, 250, 247)
                stream.addRect(px - 3f, py - 3f, 6f, 6f)
                stream.fill()
                stream.setStrokingColor(36, 46, 56)
                stream.setLineWidth(1.2f)
                stream.addRect(px - 3f, py - 3f, 6f, 6f)
                stream.stroke()
            }

            // Axes
            stream.setStrokingColor(89, 89, 87)
            stream.setLineWidth(1.0f)
            stream.moveTo(plotLeft, plotTop)
            stream.lineTo(plotLeft, plotBottom)
            stream.lineTo(plotRight, plotBottom)
            stream.stroke()

            y = chartBottom - 26f

            // Analytical notes below chart
            drawTextLine(
                stream = stream,
                text = "Observations & Layout Takeaways",
                font = PDType1Font.HELVETICA_BOLD,
                size = 13f,
                x = margin,
                y = y,
                r = 38,
                g = 56,
                b = 74
            )
            y -= 19f

            y = drawParagraph(
                stream = stream,
                text = "Across every release cycle, eliminating modal interruptions improved long-form review completion rates. You can annotate this figure directly using the Highlight, Underline, Shape, Redaction, or Insert Image tools from the top toolbar.",
                font = PDType1Font.TIMES_ROMAN,
                size = 11.5f,
                x = margin,
                startY = y,
                maxWidth = contentWidth,
                leading = 16.5f
            )
            y -= 14f

            drawParagraph(
                stream = stream,
                text = "Monospace callout note: pdf_renderer_dpi = 2048px, export_engine = pdfbox_2_0_27, storage_mode = local_saf_only.",
                font = PDType1Font.COURIER,
                size = 9.8f,
                x = margin,
                startY = y,
                maxWidth = contentWidth,
                leading = 14.5f,
                r = 66,
                g = 69,
                b = 74
            )

            drawFooter(stream, pageRect, margin, "FolioEdit Sample Brief", "Page 2 of 3")
        }
    }

    private fun buildPageThree(
        document: PDDocument,
        pageRect: PDRectangle,
        margin: Float,
        contentWidth: Float
    ) {
        val page = PDPage(pageRect)
        document.addPage(page)

        PDPageContentStream(document, page).use { stream ->
            var y = pageRect.height - margin

            drawTextLine(
                stream = stream,
                text = "3. Editorial Review & Sign-Off",
                font = PDType1Font.HELVETICA_BOLD,
                size = 17f,
                x = margin,
                y = y,
                r = 31,
                g = 41,
                b = 54
            )
            y -= 22f

            y = drawParagraph(
                stream = stream,
                text = "Before finalizing any distribution copy, verify that headings, callout summaries, and page sequencing match the intended reading order. FolioEdit saves changes either back to your chosen document or as an independent copy so archival originals stay untouched.",
                font = PDType1Font.TIMES_ROMAN,
                size = 11.5f,
                x = margin,
                startY = y,
                maxWidth = contentWidth,
                leading = 16.5f
            )
            y -= 18f

            drawTextLine(
                stream = stream,
                text = "Pre-Publication Checklist",
                font = PDType1Font.HELVETICA_BOLD,
                size = 13f,
                x = margin,
                y = y,
                r = 38,
                g = 56,
                b = 74
            )
            y -= 20f

            val items = listOf(
                "1. Confirm inline text edits wrap cleanly within paragraph margins.",
                "2. Mask sensitive client identifiers using the Redaction box tool.",
                "3. Reorder or rotate appendix sheets inside the Page Organizer grid.",
                "4. Export a freshly typeset edition via Clean Draft when heavy rewrites are needed."
            )

            for (item in items) {
                y = drawParagraph(
                    stream = stream,
                    text = item,
                    font = PDType1Font.HELVETICA,
                    size = 11f,
                    x = margin + 10f,
                    startY = y,
                    maxWidth = contentWidth - 10f,
                    leading = 16f
                )
                y -= 8f
            }

            y -= 20f
            // Hairline rule
            stream.setStrokingColor(214, 209, 199)
            stream.setLineWidth(0.75f)
            stream.moveTo(margin, y)
            stream.lineTo(pageRect.width - margin, y)
            stream.stroke()
            y -= 22f

            drawTextLine(
                stream = stream,
                text = "Document Custodian: Editorial Systems Team",
                font = PDType1Font.HELVETICA_BOLD,
                size = 10.5f,
                x = margin,
                y = y,
                r = 46,
                g = 46,
                b = 43
            )
            y -= 16f
            drawTextLine(
                stream = stream,
                text = "Status: Ready for offline review and annotation",
                font = PDType1Font.HELVETICA_OBLIQUE,
                size = 10f,
                x = margin,
                y = y,
                r = 107,
                g = 105,
                b = 99
            )

            drawFooter(stream, pageRect, margin, "FolioEdit Sample Brief", "Page 3 of 3")
        }
    }

    private fun drawTextLine(
        stream: PDPageContentStream,
        text: String,
        font: PDFont,
        size: Float,
        x: Float,
        y: Float,
        r: Int,
        g: Int,
        b: Int
    ) {
        stream.setNonStrokingColor(r, g, b)
        stream.beginText()
        stream.setFont(font, size)
        stream.newLineAtOffset(x, y)
        stream.showText(PdfContentExporter.sanitizeForType1Font(text, font))
        stream.endText()
    }

    private fun drawParagraph(
        stream: PDPageContentStream,
        text: String,
        font: PDFont,
        size: Float,
        x: Float,
        startY: Float,
        maxWidth: Float,
        leading: Float,
        r: Int = 36,
        g: Int = 36,
        b: Int = 33
    ): Float {
        val lines = PdfContentExporter.wrapTextToWidth(text, font, size, maxWidth)
        var y = startY
        stream.setNonStrokingColor(r, g, b)
        for (line in lines) {
            stream.beginText()
            stream.setFont(font, size)
            stream.newLineAtOffset(x, y)
            stream.showText(PdfContentExporter.sanitizeForType1Font(line, font))
            stream.endText()
            y -= leading
        }
        return y
    }

    private fun drawFooter(
        stream: PDPageContentStream,
        pageRect: PDRectangle,
        margin: Float,
        leftText: String,
        rightText: String
    ) {
        val footerY = 34f
        stream.setStrokingColor(224, 222, 214)
        stream.setLineWidth(0.5f)
        stream.moveTo(margin, footerY + 12f)
        stream.lineTo(pageRect.width - margin, footerY + 12f)
        stream.stroke()

        drawTextLine(
            stream = stream,
            text = leftText,
            font = PDType1Font.HELVETICA,
            size = 8.5f,
            x = margin,
            y = footerY,
            r = 128,
            g = 125,
            b = 120
        )

        val rightW = PdfContentExporter.safeStringWidth(PDType1Font.HELVETICA, rightText, 8.5f)
        drawTextLine(
            stream = stream,
            text = rightText,
            font = PDType1Font.HELVETICA,
            size = 8.5f,
            x = pageRect.width - margin - rightW,
            y = footerY,
            r = 128,
            g = 125,
            b = 120
        )
    }
}
