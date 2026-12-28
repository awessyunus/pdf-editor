package com.folioedit.app.pdf

import com.folioedit.app.model.FontFamilyOption
import com.folioedit.app.model.TextAlignmentOption
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfTextBlockExtractorTest {

    private val extractor = PdfTextBlockExtractor()

    @Test
    fun groupLinesIntoBlocks_mergesParagraphLinesAndSeparatesHeadings() {
        val lines = listOf(
            PdfTextBlockExtractor.RawTextLine(
                text = "1. Executive Overview",
                left = 58f,
                top = 120f,
                right = 240f,
                bottom = 138f,
                baselineY = 134f,
                fontSizePt = 16f,
                fontName = "Helvetica-Bold"
            ),
            PdfTextBlockExtractor.RawTextLine(
                text = "Modern tablet workspaces demand",
                left = 58f,
                top = 152f,
                right = 310f,
                bottom = 165f,
                baselineY = 162f,
                fontSizePt = 11.5f,
                fontName = "Times-Roman"
            ),
            PdfTextBlockExtractor.RawTextLine(
                text = "software that treats typography carefully.",
                left = 58f,
                top = 168f,
                right = 320f,
                bottom = 181f,
                baselineY = 178f,
                fontSizePt = 11.5f,
                fontName = "Times-Roman"
            )
        )

        val blocks = extractor.groupLinesIntoBlocks(
            lines = lines,
            pageIndex = 0,
            pageWidthPt = 612f,
            pageHeightPt = 792f
        )

        assertEquals(2, blocks.size)
        assertEquals("1. Executive Overview", blocks[0].originalText)
        assertEquals(FontFamilyOption.SANS, blocks[0].inferredStyle.fontFamily)
        assertTrue(blocks[0].inferredStyle.isBold)

        assertEquals(
            "Modern tablet workspaces demand\nsoftware that treats typography carefully.",
            blocks[1].originalText
        )
        assertEquals(FontFamilyOption.SERIF, blocks[1].inferredStyle.fontFamily)
    }

    @Test
    fun inferTextStyle_identifiesMonospaceItalic() {
        val style = extractor.inferTextStyle(
            fontName = "ABCDEF+Courier-BoldOblique",
            fontSizePt = 10f,
            alignment = TextAlignmentOption.LEFT
        )
        assertEquals(FontFamilyOption.MONOSPACE, style.fontFamily)
        assertTrue(style.isBold)
        assertTrue(style.isItalic)
    }
}
