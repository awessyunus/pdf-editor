package com.folioedit.app.pdf

import android.content.Context
import android.graphics.Paint
import android.graphics.Typeface
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import com.folioedit.app.model.FontFamilyOption
import com.folioedit.app.model.PdfFontMetadata
import com.folioedit.app.model.TextStyleSpec
import com.tom_roush.pdfbox.cos.COSName
import com.tom_roush.pdfbox.pdmodel.PDDocument
import com.tom_roush.pdfbox.pdmodel.PDPage
import com.tom_roush.pdfbox.pdmodel.font.PDFont
import com.tom_roush.pdfbox.pdmodel.font.PDSimpleFont
import com.tom_roush.pdfbox.pdmodel.font.PDType0Font
import com.tom_roush.pdfbox.pdmodel.graphics.state.RenderingMode
import java.io.File
import java.io.FileInputStream
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.abs

/**
 * Automatically matches detected PDF typography to:
 * 1. Live Compose inline editor fonts (embedded PDF `fontFile2` -> bundled ChromeOS metric-compatible
 *    TTF in `assets/fonts/` or weight-matched `/system/fonts/` TTF).
 * 2. PDFBox export fonts (Priority 1: exact original page `PDFont` when it can encode all edited
 *    glyphs -> Priority 2: metric-matched embedded TTF via `PDType0Font.load` -> Priority 3: fallback).
 */
class AutoFontResolver(private val context: Context) {

    data class SystemFontEntry(
        val filePath: String,
        val fileName: String,
        val isSerif: Boolean,
        val isMonospace: Boolean,
        val weight: Int,
        val isItalic: Boolean
    )

    sealed interface MatchedFontTarget {
        val cacheKey: String
        val familyLabel: String
        val embeddedWeight: Int
        val embeddedItalic: Boolean

        data class BundledAsset(
            val assetPath: String,
            override val familyLabel: String,
            override val embeddedWeight: Int,
            override val embeddedItalic: Boolean
        ) : MatchedFontTarget {
            override val cacheKey: String get() = "asset:$assetPath"
        }

        data class SystemTtf(
            val filePath: String,
            override val familyLabel: String,
            override val embeddedWeight: Int,
            override val embeddedItalic: Boolean
        ) : MatchedFontTarget {
            override val cacheKey: String get() = "sys:$filePath"
        }
    }

    data class ResolvedComposeFont(
        val fontFamily: FontFamily,
        val fontWeight: FontWeight,
        val fontStyle: FontStyle,
        val sourceDescription: String
    )

    sealed interface ResolvedPdfFont {
        val font: PDFont
        val isUnicodeCapable: Boolean

        data class ExactOriginal(
            override val font: PDFont,
            val renderingMode: RenderingMode,
            val strokeWidthPt: Float,
            val isFauxBold: Boolean
        ) : ResolvedPdfFont {
            override val isUnicodeCapable: Boolean = true
        }

        data class EmbeddedTtf(
            override val font: PDType0Font,
            val sourceName: String
        ) : ResolvedPdfFont {
            override val isUnicodeCapable: Boolean = true
        }

        data class StandardFallback(
            override val font: PDFont
        ) : ResolvedPdfFont {
            override val isUnicodeCapable: Boolean = false
        }
    }

    private val typefaceCache = ConcurrentHashMap<String, Typeface>()
    private val systemFonts: List<SystemFontEntry> by lazy { scanSystemFonts() }

    /**
     * Resolves the exact Compose [FontFamily], [FontWeight], and [FontStyle] to use in the live
     * inline text editor for a detected PDF text block or manually styled text box.
     */
    fun resolveForCompose(
        metadata: PdfFontMetadata?,
        textToRender: String,
        style: TextStyleSpec
    ): ResolvedComposeFont {
        val targetWeight = style.fontWeight.coerceIn(100, 900)
        val targetItalic = style.isItalic

        // Priority 1: Usable embedded TrueType font extracted directly from the PDF's fontFile2
        if (style.matchOriginalFont && metadata != null && !metadata.extractedEmbeddedTtfPath.isNullOrBlank()) {
            val weightMatchesOriginal = abs(targetWeight - metadata.numericWeight) <= 75
            val italicMatchesOriginal = targetItalic == metadata.isItalic
            if (weightMatchesOriginal && italicMatchesOriginal) {
                val embeddedTf = loadFileTypeface(metadata.extractedEmbeddedTtfPath)
                if (embeddedTf != null && typefaceSupportsText(embeddedTf, textToRender)) {
                    return ResolvedComposeFont(
                        fontFamily = FontFamily(androidx.compose.ui.text.font.Typeface(embeddedTf)),
                        fontWeight = FontWeight.Normal,
                        fontStyle = FontStyle.Normal,
                        sourceDescription = "Exact Embedded PDF Font"
                    )
                }
            }
        }

        // Priority 2: Bundled metric-compatible TTF or weight-matched /system/fonts/ TTF
        val effectiveFamilyName = if (style.matchOriginalFont && metadata != null) {
            metadata.cleanFamilyName
        } else {
            when (style.fontFamily) {
                FontFamilyOption.SANS -> "Arial"
                FontFamilyOption.SERIF -> "Times New Roman"
                FontFamilyOption.MONOSPACE -> "Courier New"
            }
        }
        val effectiveRawName = if (style.matchOriginalFont && metadata != null) metadata.rawPdfFontName else effectiveFamilyName
        val effectiveSerif = if (style.matchOriginalFont && metadata != null) metadata.isSerif else style.fontFamily == FontFamilyOption.SERIF
        val effectiveMono = if (style.matchOriginalFont && metadata != null) metadata.isMonospace else style.fontFamily == FontFamilyOption.MONOSPACE

        val target = matchFontTarget(
            cleanFamilyName = effectiveFamilyName,
            rawPdfFontName = effectiveRawName,
            numericWeight = targetWeight,
            isItalic = targetItalic,
            isSerif = effectiveSerif,
            isMonospace = effectiveMono,
            availableSystemFonts = systemFonts
        )

        val loadedTypeface = when (target) {
            is MatchedFontTarget.BundledAsset -> loadAssetTypeface(target.assetPath)
            is MatchedFontTarget.SystemTtf -> loadFileTypeface(target.filePath)
        }

        if (loadedTypeface != null) {
            // Avoid double-bolding or double-italicizing when the TTF itself already carries that weight/italic
            val composeWeight = if (abs(target.embeddedWeight - targetWeight) <= 75) {
                FontWeight.Normal
            } else {
                FontWeight(targetWeight)
            }
            val composeStyle = if (target.embeddedItalic == targetItalic) {
                FontStyle.Normal
            } else if (targetItalic) {
                FontStyle.Italic
            } else {
                FontStyle.Normal
            }
            return ResolvedComposeFont(
                fontFamily = FontFamily(androidx.compose.ui.text.font.Typeface(loadedTypeface)),
                fontWeight = composeWeight,
                fontStyle = composeStyle,
                sourceDescription = "Matched via ${target.familyLabel}"
            )
        }

        // Fallback to platform Compose family with exact numeric FontWeight
        val fallbackFamily = when {
            effectiveMono -> FontFamily.Monospace
            effectiveSerif -> FontFamily.Serif
            else -> FontFamily.SansSerif
        }
        return ResolvedComposeFont(
            fontFamily = fallbackFamily,
            fontWeight = FontWeight(targetWeight),
            fontStyle = if (targetItalic) FontStyle.Italic else FontStyle.Normal,
            sourceDescription = "System Fallback"
        )
    }

    /**
     * Resolves the best [PDFont] to write updated text back into [document] on [page].
     *
     * Priority 1: Exact original [PDFont] from [page] resources if it encodes every glyph cleanly.
     * Priority 2: Auto-matched TrueType font from `assets/fonts/` or `/system/fonts/` embedded via `PDType0Font.load`.
     * Priority 3: Standard PDF Type1 fallback.
     */
    fun resolveForPdfExport(
        document: PDDocument,
        page: PDPage,
        metadata: PdfFontMetadata?,
        editedText: String,
        style: TextStyleSpec,
        exportFontCache: MutableMap<String, PDType0Font>
    ): ResolvedPdfFont {
        val targetWeight = style.fontWeight.coerceIn(100, 900)
        val targetItalic = style.isItalic

        // Priority 1: Exact original page PDFont (only when matching original font & weight/italic unchanged)
        if (style.matchOriginalFont && metadata != null) {
            val weightUnchanged = abs(targetWeight - metadata.numericWeight) <= 75
            val italicUnchanged = targetItalic == metadata.isItalic
            if (weightUnchanged && italicUnchanged) {
                val originalFont = findOriginalPageFont(page, metadata)
                if (originalFont != null && canPdfFontEncodeAllChars(originalFont, editedText)) {
                    val mode = safeRenderingModeFromInt(metadata.renderingModeInt)
                    return ResolvedPdfFont.ExactOriginal(
                        font = originalFont,
                        renderingMode = mode,
                        strokeWidthPt = metadata.strokeWidthPt,
                        isFauxBold = metadata.isFauxBold
                    )
                }
            }
        }

        // Priority 2: Metric-matched bundled TTF or weight-matched system TTF embedded via PDType0Font.load
        val effectiveFamilyName = if (style.matchOriginalFont && metadata != null) {
            metadata.cleanFamilyName
        } else {
            when (style.fontFamily) {
                FontFamilyOption.SANS -> "Arial"
                FontFamilyOption.SERIF -> "Times New Roman"
                FontFamilyOption.MONOSPACE -> "Courier New"
            }
        }
        val effectiveRawName = if (style.matchOriginalFont && metadata != null) metadata.rawPdfFontName else effectiveFamilyName
        val effectiveSerif = if (style.matchOriginalFont && metadata != null) metadata.isSerif else style.fontFamily == FontFamilyOption.SERIF
        val effectiveMono = if (style.matchOriginalFont && metadata != null) metadata.isMonospace else style.fontFamily == FontFamilyOption.MONOSPACE

        val target = matchFontTarget(
            cleanFamilyName = effectiveFamilyName,
            rawPdfFontName = effectiveRawName,
            numericWeight = targetWeight,
            isItalic = targetItalic,
            isSerif = effectiveSerif,
            isMonospace = effectiveMono,
            availableSystemFonts = systemFonts
        )

        val cachedEmbedded = exportFontCache[target.cacheKey]
        if (cachedEmbedded != null) {
            return ResolvedPdfFont.EmbeddedTtf(cachedEmbedded, target.familyLabel)
        }

        val loadedEmbedded = loadPdfType0Font(document, target)
        if (loadedEmbedded != null) {
            exportFontCache[target.cacheKey] = loadedEmbedded
            return ResolvedPdfFont.EmbeddedTtf(loadedEmbedded, target.familyLabel)
        }

        // Priority 3: Standard Type1 fallback
        val fallback = PdfContentExporter.resolveFont(
            family = when {
                effectiveMono -> FontFamilyOption.MONOSPACE
                effectiveSerif -> FontFamilyOption.SERIF
                else -> FontFamilyOption.SANS
            },
            isBold = targetWeight >= 650,
            isItalic = targetItalic
        )
        return ResolvedPdfFont.StandardFallback(fallback)
    }

    private fun findOriginalPageFont(page: PDPage, metadata: PdfFontMetadata): PDFont? {
        val resources = page.resources ?: return null
        val resourceName = metadata.fontResourceName
        if (!resourceName.isNullOrBlank()) {
            try {
                val direct = resources.getFont(COSName.getPDFName(resourceName))
                if (direct != null) return direct
            } catch (_: Throwable) {
            }
        }
        if (metadata.rawPdfFontName.isNotBlank()) {
            for (name in resources.fontNames) {
                try {
                    val f = resources.getFont(name) ?: continue
                    if (f.name == metadata.rawPdfFontName) return f
                } catch (_: Throwable) {
                }
            }
        }
        return null
    }

    private fun loadPdfType0Font(document: PDDocument, target: MatchedFontTarget): PDType0Font? {
        return try {
            when (target) {
                is MatchedFontTarget.BundledAsset -> {
                    context.assets.open(target.assetPath).use { input ->
                        PDType0Font.load(document, input, true)
                    }
                }

                is MatchedFontTarget.SystemTtf -> {
                    val file = File(target.filePath)
                    if (!file.exists()) return null
                    FileInputStream(file).use { input ->
                        PDType0Font.load(document, input, true)
                    }
                }
            }
        } catch (_: Throwable) {
            null
        }
    }

    private fun loadAssetTypeface(assetPath: String): Typeface? {
        val key = "asset:$assetPath"
        typefaceCache[key]?.let { return it }
        return try {
            val tf = Typeface.createFromAsset(context.assets, assetPath)
            typefaceCache[key] = tf
            tf
        } catch (_: Throwable) {
            null
        }
    }

    private fun loadFileTypeface(filePath: String): Typeface? {
        val key = "file:$filePath"
        typefaceCache[key]?.let { return it }
        return try {
            val file = File(filePath)
            if (!file.exists() || file.length() < 1024L) return null
            val tf = Typeface.createFromFile(file)
            typefaceCache[key] = tf
            tf
        } catch (_: Throwable) {
            null
        }
    }

    private fun typefaceSupportsText(typeface: Typeface, text: String): Boolean {
        if (text.isBlank()) return true
        val paint = Paint().apply { this.typeface = typeface }
        var i = 0
        while (i < text.length) {
            val cp = text.codePointAt(i)
            val count = Character.charCount(cp)
            if (!Character.isWhitespace(cp) && !Character.isISOControl(cp)) {
                val glyphStr = text.substring(i, i + count)
                if (!paint.hasGlyph(glyphStr)) return false
            }
            i += count
        }
        return true
    }

    private fun scanSystemFonts(): List<SystemFontEntry> {
        val dir = File("/system/fonts")
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        val files = dir.listFiles { f -> f.isFile && f.name.endsWith(".ttf", ignoreCase = true) } ?: return emptyList()
        return parseSystemFontEntries(files.map { it.absolutePath to it.name })
    }

    companion object {

        internal enum class MetricFamily(val prefix: String, val displayName: String) {
            ARIMO("Arimo", "Arimo"),
            TINOS("Tinos", "Tinos"),
            COUSINE("Cousine", "Cousine"),
            CARLITO("Carlito", "Carlito"),
            CALADEA("Caladea", "Caladea")
        }

        /**
         * Parses `/system/fonts/` filenames into weight-indexed [SystemFontEntry] descriptors
         * so Light (`300`), Medium (`500`), and SemiBold (`600`) weights stay accurate.
         */
        fun parseSystemFontEntries(pathsAndNames: List<Pair<String, String>>): List<SystemFontEntry> {
            val entries = mutableListOf<SystemFontEntry>()
            for ((path, name) in pathsAndNames) {
                val lower = name.lowercase()
                val isRobotoOrSans = lower.startsWith("roboto-") ||
                    lower.startsWith("notosans-") ||
                    lower.startsWith("googlesans")
                val isNotoSerif = lower.startsWith("notoserif-")
                val isMono = lower.contains("mono")

                if (!isRobotoOrSans && !isNotoSerif && !isMono) continue
                // Skip condensed/variable fonts when static weights are preferred
                if (lower.contains("condensed") || lower.contains("[")) continue

                val isItalic = lower.contains("italic") || lower.contains("oblique")
                val weight = when {
                    lower.contains("thin") -> 100
                    lower.contains("extralight") || lower.contains("ultralight") -> 200
                    lower.contains("light") -> 300
                    lower.contains("semibold") || lower.contains("demibold") -> 600
                    lower.contains("extrabold") || lower.contains("ultrabold") -> 800
                    lower.contains("black") -> 900
                    lower.contains("medium") -> 500
                    lower.contains("bold") -> 700
                    else -> 400
                }

                entries.add(
                    SystemFontEntry(
                        filePath = path,
                        fileName = name,
                        isSerif = isNotoSerif,
                        isMonospace = isMono,
                        weight = weight,
                        isItalic = isItalic
                    )
                )
            }
            return entries
        }

        /**
         * Pure, JVM-testable font-matching rules mapping cleaned PDF font names + exact numeric
         * weight (`100`–`900`) + italic flag to the best bundled metric-compatible TTF in
         * `assets/fonts/` or weight-matched `/system/fonts/` TTF.
         */
        fun matchFontTarget(
            cleanFamilyName: String,
            rawPdfFontName: String,
            numericWeight: Int,
            isItalic: Boolean,
            isSerif: Boolean,
            isMonospace: Boolean,
            availableSystemFonts: List<SystemFontEntry> = emptyList()
        ): MatchedFontTarget {
            val combined = "$cleanFamilyName $rawPdfFontName".lowercase()
            val metricFamily = when {
                combined.contains("calibri") || combined.contains("carlito") -> MetricFamily.CARLITO
                combined.contains("cambria") || combined.contains("georgia") || combined.contains("caladea") -> MetricFamily.CALADEA
                combined.contains("courier") || combined.contains("consolas") || combined.contains("cousine") ||
                    combined.contains("liberationmono") || combined.contains("liberation mono") ||
                    combined.contains("nimbusmono") || isMonospace -> MetricFamily.COUSINE
                combined.contains("times") || combined.contains("tinos") ||
                    combined.contains("liberationserif") || combined.contains("liberation serif") ||
                    combined.contains("nimbusrom") || combined.contains("nimbus roman") -> MetricFamily.TINOS
                combined.contains("arial") || combined.contains("helvetica") || combined.contains("arimo") ||
                    combined.contains("liberationsans") || combined.contains("liberation sans") ||
                    combined.contains("nimbussan") || combined.contains("nimbus sans") -> MetricFamily.ARIMO
                isSerif -> MetricFamily.TINOS
                else -> MetricFamily.ARIMO
            }

            // Preserve Thin/Light (<=350), Medium (451..550), and SemiBold (551..649) stroke weights
            // using /system/fonts/ when available so thin/medium text never turns thick or faux-bold.
            val needsIntermediateWeight = numericWeight <= 350 || numericWeight in 451..649
            if (needsIntermediateWeight && !isMonospace && availableSystemFonts.isNotEmpty()) {
                val wantSerif = metricFamily == MetricFamily.TINOS || metricFamily == MetricFamily.CALADEA || isSerif
                val candidates = availableSystemFonts.filter { entry ->
                    entry.isMonospace == false && entry.isSerif == wantSerif
                }
                val exactStyleMatch = candidates
                    .filter { it.isItalic == isItalic }
                    .minByOrNull { abs(it.weight - numericWeight) }
                    ?.takeIf { abs(it.weight - numericWeight) <= 60 }
                    ?: candidates
                        .minByOrNull { abs(it.weight - numericWeight) + if (it.isItalic == isItalic) 0 else 40 }
                        ?.takeIf { abs(it.weight - numericWeight) <= 60 }

                if (exactStyleMatch != null) {
                    val weightLabel = PdfFontMetadata.weightNameFor(exactStyleMatch.weight)
                    val baseName = exactStyleMatch.fileName.substringBefore("-").substringBefore(".")
                    return MatchedFontTarget.SystemTtf(
                        filePath = exactStyleMatch.filePath,
                        familyLabel = "$baseName $weightLabel",
                        embeddedWeight = exactStyleMatch.weight,
                        embeddedItalic = exactStyleMatch.isItalic
                    )
                }
            }

            val useBoldVariant = numericWeight >= 650
            val suffix = when {
                useBoldVariant && isItalic -> "BoldItalic"
                useBoldVariant -> "Bold"
                isItalic -> "Italic"
                else -> "Regular"
            }
            val assetPath = "fonts/${metricFamily.prefix}-$suffix.ttf"
            return MatchedFontTarget.BundledAsset(
                assetPath = assetPath,
                familyLabel = metricFamily.displayName,
                embeddedWeight = if (useBoldVariant) 700 else 400,
                embeddedItalic = isItalic
            )
        }

        /**
         * Verifies whether [font] from the original PDF can encode EVERY character in [text]
         * cleanly without throwing or producing `.notdef` / zero-width missing glyphs.
         */
        fun canPdfFontEncodeAllChars(font: PDFont, text: String): Boolean {
            if (text.isEmpty()) return true
            val normalized = text.replace("\r\n", "\n")
            for (ch in normalized) {
                if (ch == '\n' || ch == '\r') continue
                val s = ch.toString()
                val encoded = try {
                    font.encode(s)
                } catch (_: Throwable) {
                    return false
                }
                if (encoded == null || encoded.isEmpty()) return false

                if (!ch.isWhitespace()) {
                    // Reject subset fonts that map characters to glyph 0 (.notdef) or 0 width
                    val width = try {
                        font.getStringWidth(s)
                    } catch (_: Throwable) {
                        return false
                    }
                    if (width <= 0.1f) return false

                    if (font is PDType0Font) {
                        // Two-byte CID 0x0000 indicates missing glyph (.notdef) in Identity-H subset
                        if (encoded.all { it.toInt() == 0 }) return false
                    } else if (font is PDSimpleFont) {
                        val code = encoded[0].toInt() and 0xFF
                        val glyphName = font.encoding?.getName(code)
                        if (glyphName == null || glyphName == ".notdef") return false
                    }
                }
            }
            return true
        }

        fun safeRenderingModeFromInt(modeInt: Int): RenderingMode {
            return try {
                RenderingMode.fromInt(modeInt)
            } catch (_: Throwable) {
                RenderingMode.FILL
            }
        }
    }
}
