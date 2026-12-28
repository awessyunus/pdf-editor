package com.folioedit.app.pdf

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class AutoFontResolverTest {

    private val simulatedSystemFonts = AutoFontResolver.parseSystemFontEntries(
        listOf(
            "/system/fonts/Roboto-Thin.ttf" to "Roboto-Thin.ttf",
            "/system/fonts/Roboto-Light.ttf" to "Roboto-Light.ttf",
            "/system/fonts/Roboto-LightItalic.ttf" to "Roboto-LightItalic.ttf",
            "/system/fonts/Roboto-Regular.ttf" to "Roboto-Regular.ttf",
            "/system/fonts/Roboto-Medium.ttf" to "Roboto-Medium.ttf",
            "/system/fonts/Roboto-Bold.ttf" to "Roboto-Bold.ttf",
            "/system/fonts/NotoSerif-Regular.ttf" to "NotoSerif-Regular.ttf",
            "/system/fonts/NotoSerif-Bold.ttf" to "NotoSerif-Bold.ttf"
        )
    )

    @Test
    fun matchFontTarget_mapsCommonPdfFontsToBundledMetricCompatibleTtfs() {
        val arialReg = AutoFontResolver.matchFontTarget(
            cleanFamilyName = "Arial",
            rawPdfFontName = "ArialMT",
            numericWeight = 400,
            isItalic = false,
            isSerif = false,
            isMonospace = false,
            availableSystemFonts = simulatedSystemFonts
        )
        assertEquals(
            AutoFontResolver.MatchedFontTarget.BundledAsset("fonts/Arimo-Regular.ttf", "Arimo", 400, false),
            arialReg
        )

        val timesBoldItalic = AutoFontResolver.matchFontTarget(
            cleanFamilyName = "Times New Roman",
            rawPdfFontName = "TimesNewRomanPS-BoldItalicMT",
            numericWeight = 700,
            isItalic = true,
            isSerif = true,
            isMonospace = false,
            availableSystemFonts = simulatedSystemFonts
        )
        assertEquals(
            AutoFontResolver.MatchedFontTarget.BundledAsset("fonts/Tinos-BoldItalic.ttf", "Tinos", 700, true),
            timesBoldItalic
        )

        val calibriBold = AutoFontResolver.matchFontTarget(
            cleanFamilyName = "Calibri",
            rawPdfFontName = "ABCDEF+Calibri-Bold",
            numericWeight = 700,
            isItalic = false,
            isSerif = false,
            isMonospace = false,
            availableSystemFonts = simulatedSystemFonts
        )
        assertEquals(
            AutoFontResolver.MatchedFontTarget.BundledAsset("fonts/Carlito-Bold.ttf", "Carlito", 700, false),
            calibriBold
        )

        val cambriaItalic = AutoFontResolver.matchFontTarget(
            cleanFamilyName = "Cambria",
            rawPdfFontName = "Cambria-Italic",
            numericWeight = 400,
            isItalic = true,
            isSerif = true,
            isMonospace = false,
            availableSystemFonts = simulatedSystemFonts
        )
        assertEquals(
            AutoFontResolver.MatchedFontTarget.BundledAsset("fonts/Caladea-Italic.ttf", "Caladea", 400, true),
            cambriaItalic
        )

        val consolas = AutoFontResolver.matchFontTarget(
            cleanFamilyName = "Consolas",
            rawPdfFontName = "Consolas",
            numericWeight = 400,
            isItalic = false,
            isSerif = false,
            isMonospace = true,
            availableSystemFonts = simulatedSystemFonts
        )
        assertEquals(
            AutoFontResolver.MatchedFontTarget.BundledAsset("fonts/Cousine-Regular.ttf", "Cousine", 400, false),
            consolas
        )
    }

    @Test
    fun matchFontTarget_preservesLightAndMediumWeightsViaSystemFonts() {
        val calibriLight = AutoFontResolver.matchFontTarget(
            cleanFamilyName = "Calibri",
            rawPdfFontName = "KLMNOP+Calibri-Light",
            numericWeight = 300,
            isItalic = false,
            isSerif = false,
            isMonospace = false,
            availableSystemFonts = simulatedSystemFonts
        )
        assertTrue(calibriLight is AutoFontResolver.MatchedFontTarget.SystemTtf)
        assertEquals("/system/fonts/Roboto-Light.ttf", (calibriLight as AutoFontResolver.MatchedFontTarget.SystemTtf).filePath)
        assertEquals(300, calibriLight.embeddedWeight)

        val sansMedium = AutoFontResolver.matchFontTarget(
            cleanFamilyName = "Helvetica",
            rawPdfFontName = "Helvetica-Medium",
            numericWeight = 500,
            isItalic = false,
            isSerif = false,
            isMonospace = false,
            availableSystemFonts = simulatedSystemFonts
        )
        assertTrue(sansMedium is AutoFontResolver.MatchedFontTarget.SystemTtf)
        assertEquals("/system/fonts/Roboto-Medium.ttf", (sansMedium as AutoFontResolver.MatchedFontTarget.SystemTtf).filePath)
        assertEquals(500, sansMedium.embeddedWeight)
    }

    @Test
    fun bundledAssetsFonts_areValidTrueTypeBinaries() {
        val fontsDir = listOf(
            File("src/main/assets/fonts"),
            File("app/src/main/assets/fonts")
        ).firstOrNull { it.isDirectory }
        assertTrue("Expected bundled fonts directory under src/main/assets/fonts", fontsDir != null)
        val expected = listOf(
            "Arimo-Regular.ttf", "Arimo-Bold.ttf", "Arimo-Italic.ttf", "Arimo-BoldItalic.ttf",
            "Tinos-Regular.ttf", "Tinos-Bold.ttf", "Tinos-Italic.ttf", "Tinos-BoldItalic.ttf",
            "Cousine-Regular.ttf", "Cousine-Bold.ttf", "Cousine-Italic.ttf", "Cousine-BoldItalic.ttf",
            "Carlito-Regular.ttf", "Carlito-Bold.ttf", "Carlito-Italic.ttf", "Carlito-BoldItalic.ttf",
            "Caladea-Regular.ttf", "Caladea-Bold.ttf", "Caladea-Italic.ttf", "Caladea-BoldItalic.ttf"
        )
        for (name in expected) {
            val file = File(fontsDir, name)
            assertTrue("Missing font asset: $name", file.exists())
            assertTrue("Font asset unexpectedly small: $name", file.length() > 20_000L)
            val header = file.inputStream().use { stream ->
                val buf = ByteArray(4)
                stream.read(buf)
                buf
            }
            assertTrue("Invalid TrueType magic header in $name", PdfTypographyExtractor.isValidTrueTypeHeader(header))
        }
    }
}
