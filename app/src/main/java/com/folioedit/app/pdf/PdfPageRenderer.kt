package com.folioedit.app.pdf

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import android.os.ParcelFileDescriptor
import android.util.LruCache
import com.folioedit.app.model.PageMetadata
import com.folioedit.app.model.PdfVisualRect
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * Thread-safe wrapper around Android's [PdfRenderer] providing crisp high-DPI page bitmaps,
 * cached thumbnails, and local page background color sampling for clean text masking.
 */
class PdfPageRenderer {
    private val renderMutex = Mutex()
    private var fileDescriptor: ParcelFileDescriptor? = null
    private var renderer: PdfRenderer? = null
    private var openFilePath: String? = null
    private var openRevision: Int = -1

    private val pageBitmapCache = object : LruCache<String, Bitmap>(MAX_PAGE_CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    private val thumbnailCache = object : LruCache<String, Bitmap>(MAX_THUMB_CACHE_KB) {
        override fun sizeOf(key: String, value: Bitmap): Int = value.byteCount / 1024
    }

    suspend fun openDocument(filePath: String, revision: Int): List<PageMetadata> =
        withContext(Dispatchers.IO) {
            renderMutex.withLock {
                closeLocked()
                val file = File(filePath)
                require(file.exists()) { "PDF file does not exist: $filePath" }
                val pfd = ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
                val pdfRenderer = PdfRenderer(pfd)
                fileDescriptor = pfd
                renderer = pdfRenderer
                openFilePath = filePath
                openRevision = revision
                pageBitmapCache.evictAll()
                thumbnailCache.evictAll()

                List(pdfRenderer.pageCount) { index ->
                    pdfRenderer.openPage(index).use { page ->
                        PageMetadata(
                            index = index,
                            visualWidthPt = page.width.toFloat(),
                            visualHeightPt = page.height.toFloat(),
                            rotationDegrees = 0
                        )
                    }
                }
            }
        }

    /**
     * Renders [pageIndex] at high DPI suitable for crisp tablet reading and zooming.
     * [targetLongEdgePx] caps memory usage while remaining sharp on high-density tablets.
     */
    suspend fun renderPage(
        pageIndex: Int,
        targetLongEdgePx: Int = 2048
    ): Bitmap? = withContext(Dispatchers.IO) {
        val clampedEdge = targetLongEdgePx.coerceIn(720, 3200)
        val cacheKey = "${openFilePath}_${openRevision}_p${pageIndex}_${clampedEdge}"
        pageBitmapCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return@withContext cached
        }

        renderMutex.withLock {
            val activeRenderer = renderer ?: return@withLock null
            if (pageIndex !in 0 until activeRenderer.pageCount) return@withLock null

            pageBitmapCache.get(cacheKey)?.let { cached ->
                if (!cached.isRecycled) return@withLock cached
            }

            activeRenderer.openPage(pageIndex).use { page ->
                val pageW = page.width.coerceAtLeast(1)
                val pageH = page.height.coerceAtLeast(1)
                val scale = clampedEdge.toFloat() / maxOf(pageW, pageH).toFloat()
                val bmpW = (pageW * scale).roundToInt().coerceAtLeast(1)
                val bmpH = (pageH * scale).roundToInt().coerceAtLeast(1)

                val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                Canvas(bitmap).drawColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                pageBitmapCache.put(cacheKey, bitmap)
                bitmap
            }
        }
    }

    suspend fun renderThumbnail(
        pageIndex: Int,
        maxDimensionPx: Int = 340
    ): Bitmap? = withContext(Dispatchers.IO) {
        val cacheKey = "${openFilePath}_${openRevision}_t${pageIndex}_${maxDimensionPx}"
        thumbnailCache.get(cacheKey)?.let { cached ->
            if (!cached.isRecycled) return@withContext cached
        }

        renderMutex.withLock {
            val activeRenderer = renderer ?: return@withLock null
            if (pageIndex !in 0 until activeRenderer.pageCount) return@withLock null

            thumbnailCache.get(cacheKey)?.let { cached ->
                if (!cached.isRecycled) return@withLock cached
            }

            activeRenderer.openPage(pageIndex).use { page ->
                val pageW = page.width.coerceAtLeast(1)
                val pageH = page.height.coerceAtLeast(1)
                val scale = maxDimensionPx.toFloat() / maxOf(pageW, pageH).toFloat()
                val bmpW = (pageW * scale).roundToInt().coerceAtLeast(1)
                val bmpH = (pageH * scale).roundToInt().coerceAtLeast(1)

                val bitmap = Bitmap.createBitmap(bmpW, bmpH, Bitmap.Config.ARGB_8888)
                Canvas(bitmap).drawColor(Color.WHITE)
                page.render(bitmap, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                thumbnailCache.put(cacheKey, bitmap)
                bitmap
            }
        }
    }

    /**
     * Samples the local page background color immediately outside the perimeter of [bounds]
     * on the rendered page bitmap so masking replaced text blends cleanly into callouts or shaded boxes.
     * Falls back cleanly to crisp page white (#FFFFFF) when pixels are ambiguous or near-white.
     */
    suspend fun sampleLocalBackgroundColor(
        pageIndex: Int,
        bounds: PdfVisualRect,
        pageWidthPt: Float,
        pageHeightPt: Float
    ): Int = withContext(Dispatchers.IO) {
        val bitmap = renderPage(pageIndex, targetLongEdgePx = 1400) ?: return@withContext Color.WHITE
        if (bitmap.isRecycled || pageWidthPt <= 0f || pageHeightPt <= 0f) return@withContext Color.WHITE

        val scaleX = bitmap.width / pageWidthPt
        val scaleY = bitmap.height / pageHeightPt

        val padPx = 2
        val leftPx = (bounds.left * scaleX).roundToInt().coerceIn(0, bitmap.width - 1)
        val rightPx = (bounds.right * scaleX).roundToInt().coerceIn(0, bitmap.width - 1)
        val topPx = (bounds.top * scaleY).roundToInt().coerceIn(0, bitmap.height - 1)
        val bottomPx = (bounds.bottom * scaleY).roundToInt().coerceIn(0, bitmap.height - 1)

        val samplePixels = mutableListOf<Int>()
        val topSampleY = (topPx - padPx).coerceAtLeast(0)
        val bottomSampleY = (bottomPx + padPx).coerceAtMost(bitmap.height - 1)
        val leftSampleX = (leftPx - padPx).coerceAtLeast(0)
        val rightSampleX = (rightPx + padPx).coerceAtMost(bitmap.width - 1)

        val steps = 10
        for (i in 0..steps) {
            val t = i.toFloat() / steps
            val sx = (leftPx + (rightPx - leftPx) * t).roundToInt().coerceIn(0, bitmap.width - 1)
            val sy = (topPx + (bottomPx - topPx) * t).roundToInt().coerceIn(0, bitmap.height - 1)
            samplePixels.add(bitmap.getPixel(sx, topSampleY))
            samplePixels.add(bitmap.getPixel(sx, bottomSampleY))
            samplePixels.add(bitmap.getPixel(leftSampleX, sy))
            samplePixels.add(bitmap.getPixel(rightSampleX, sy))
        }

        // Prefer lighter perimeter pixels so adjacent dark underlines, borders, or text strokes are ignored
        val lightPixels = samplePixels.filter { pixel ->
            val lum = (Color.red(pixel) * 299 + Color.green(pixel) * 587 + Color.blue(pixel) * 114) / 1000
            lum >= 180
        }
        val candidates = if (lightPixels.size >= 4) lightPixels else samplePixels
        if (candidates.isEmpty()) return@withContext Color.WHITE

        val medianR = candidates.map { Color.red(it) }.sorted()[candidates.size / 2]
        val medianG = candidates.map { Color.green(it) }.sorted()[candidates.size / 2]
        val medianB = candidates.map { Color.blue(it) }.sorted()[candidates.size / 2]

        // Snap near-white surfaces to pure white so masks blend invisibly on standard white pages
        if (medianR >= 246 && medianG >= 246 && medianB >= 246 &&
            abs(medianR - medianG) <= 5 && abs(medianG - medianB) <= 5
        ) {
            Color.WHITE
        } else {
            Color.rgb(medianR, medianG, medianB)
        }
    }

    suspend fun close() = withContext(Dispatchers.IO) {
        renderMutex.withLock {
            closeLocked()
        }
    }

    private fun closeLocked() {
        pageBitmapCache.evictAll()
        thumbnailCache.evictAll()
        try {
            renderer?.close()
        } catch (_: Throwable) {
        }
        try {
            fileDescriptor?.close()
        } catch (_: Throwable) {
        }
        renderer = null
        fileDescriptor = null
        openFilePath = null
        openRevision = -1
    }

    companion object {
        private const val MAX_PAGE_CACHE_KB = 48 * 1024 // 48 MB high-DPI page cache
        private const val MAX_THUMB_CACHE_KB = 12 * 1024 // 12 MB thumbnail cache
    }
}
