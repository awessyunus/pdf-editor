package com.folioedit.app.pdf

import com.folioedit.app.model.PdfFontMetadata
import com.tom_roush.pdfbox.cos.COSDictionary
import com.tom_roush.pdfbox.pdmodel.font.PDFontDescriptor
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class PdfTypographyExtractorTest {

    @Test
    fun parseCleanFontName_stripsSubsetPrefixesAndPostScriptSuffixes() {
        val calibriLight = PdfTypographyExtractor.parseCleanFontName("KLMNOP+Calibri-Light")
        assertEquals("Calibri Light", calibriLight.cleanFullName)
        assertEquals("Calibri", calibriLight.cleanFamilyName)

        val times = PdfTypographyExtractor.parseCleanFontName("TimesNewRomanPSMT")
        assertEquals("Times New Roman", times.cleanFullName)
        assertEquals("Times New Roman", times.cleanFamilyName)

        val timesBoldItalic = PdfTypographyExtractor.parseCleanFontName("ABCDEF+TimesNewRomanPS-BoldItalicMT")
        assertEquals("Times New Roman Bold Italic", timesBoldItalic.cleanFullName)
        assertEquals("Times New Roman", timesBoldItalic.cleanFamilyName)

        val arial = PdfTypographyExtractor.parseCleanFontName("ArialMT")
        assertEquals("Arial", arial.cleanFullName)
        assertEquals("Arial", arial.cleanFamilyName)
    }

    @Test
    fun detectWeightAndStyle_preservesExactNumericWeightsAndFauxBold() {
        val light = PdfTypographyExtractor.detectWeightAndStyle("KLMNOP+Calibri-Light", descriptor = null)
        assertEquals(300, light.numericWeight)
        assertFalse(light.isItalic)
        assertFalse(light.isFauxBold)

        val mediumItalic = PdfTypographyExtractor.detectWeightAndStyle("XYZABC+Roboto-MediumItalic", descriptor = null)
        assertEquals(500, mediumItalic.numericWeight)
        assertTrue(mediumItalic.isItalic)

        val semiBold = PdfTypographyExtractor.detectWeightAndStyle("Inter-SemiBold", descriptor = null)
        assertEquals(600, semiBold.numericWeight)

        val descriptorOnly = PDFontDescriptor(COSDictionary()).apply {
            fontWeight = 300f
            isItalic = true
            isSerif = true
        }
        val fromDesc = PdfTypographyExtractor.detectWeightAndStyle("CustomDocFont", descriptor = descriptorOnly)
        assertEquals(300, fromDesc.numericWeight)
        assertTrue(fromDesc.isItalic)
        assertTrue(fromDesc.isSerif)

        val fauxBold = PdfTypographyExtractor.detectWeightAndStyle(
            rawFontName = "ArialMT",
            descriptor = null,
            isStrokeFauxBold = true,
            strokeWidthPt = 0.5f
        )
        assertEquals(700, fauxBold.numericWeight)
        assertTrue(fauxBold.isFauxBold)
    }

    @Test
    fun formatAutoLabel_formatsHumanReadableBadge() {
        val meta = PdfFontMetadata(
            rawPdfFontName = "KLMNOP+Calibri-Light",
            cleanFontName = "Calibri Light",
            cleanFamilyName = "Calibri",
            numericWeight = 300,
            isItalic = false,
            renderedFontSizePt = 11f
        )
        assertEquals("Auto: Calibri · Light · 11pt", meta.formatAutoLabel())
    }
}
