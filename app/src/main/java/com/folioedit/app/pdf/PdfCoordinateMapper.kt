package com.folioedit.app.pdf

import com.folioedit.app.model.PdfVisualRect
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import com.tom_roush.pdfbox.util.Matrix

/**
 * Pure coordinate-mapping utilities converting accurately between:
 * 1. Android / Canvas screen pixels (top-left origin, zoom & pan transform applied)
 * 2. PDF visual page points (72 DPI, top-left origin, post-rotation visual orientation)
 * 3. PDF bottom-left visual coordinates (72 DPI, bottom-left origin)
 * 4. Raw PDF page user-space via CTM [Matrix] accounting for cropBox offsets and /Rotate
 */
object PdfCoordinateMapper {

    data class PointF2(val x: Float, val y: Float)

    data class VisualPageDimensions(
        val widthPt: Float,
        val heightPt: Float,
        val normalizedRotation: Int
    )

    fun normalizeRotation(rotationDegrees: Int): Int {
        val mod = ((rotationDegrees % 360) + 360) % 360
        return when (mod) {
            90, 180, 270 -> mod
            else -> 0
        }
    }

    fun visualDimensions(cropBox: PDRectangle, rotationDegrees: Int): VisualPageDimensions {
        val rot = normalizeRotation(rotationDegrees)
        return if (rot == 90 || rot == 270) {
            VisualPageDimensions(cropBox.height, cropBox.width, rot)
        } else {
            VisualPageDimensions(cropBox.width, cropBox.height, rot)
        }
    }

    /**
     * Converts a top-left visual point (x, y) on a page of [visualHeightPt] into
     * bottom-left visual PDF coordinates (x, yBottom).
     */
    fun topLeftToBottomLeftPoint(
        visualX: Float,
        visualY: Float,
        visualHeightPt: Float
    ): PointF2 = PointF2(
        x = visualX,
        y = visualHeightPt - visualY
    )

    /**
     * Converts a top-left visual rectangle into a bottom-left visual rectangle (x, yBottom, w, h).
     */
    fun topLeftToBottomLeftRect(
        rect: PdfVisualRect,
        visualHeightPt: Float
    ): BottomLeftRect = BottomLeftRect(
        x = rect.left,
        y = visualHeightPt - rect.bottom,
        width = rect.width,
        height = rect.height
    )

    data class BottomLeftRect(
        val x: Float,
        val y: Float,
        val width: Float,
        val height: Float
    )

    /**
     * Builds the PDF transformation matrix that maps visual bottom-left coordinates
     * `[0..visualWidth] x [0..visualHeight]` into the unrotated PDF page's `cropBox`
     * user space, cleanly handling `/Rotate` of 0, 90, 180, or 270 degrees.
     */
    fun visualBottomLeftToPageMatrix(
        cropBox: PDRectangle,
        rotationDegrees: Int
    ): Matrix {
        val llx = cropBox.lowerLeftX
        val lly = cropBox.lowerLeftY
        val cw = cropBox.width
        val ch = cropBox.height
        return when (normalizeRotation(rotationDegrees)) {
            90 -> Matrix(0f, 1f, -1f, 0f, llx + cw, lly)
            180 -> Matrix(-1f, 0f, 0f, -1f, llx + cw, lly + ch)
            270 -> Matrix(0f, -1f, 1f, 0f, llx, lly + ch)
            else -> Matrix(1f, 0f, 0f, 1f, llx, lly)
        }
    }

    /**
     * Pure Kotlin 2D affine point transformation using PDFBox [Matrix] coefficients
     * (`x' = a*x + c*y + e`, `y' = b*x + d*y + f`), avoiding Android `PointF` runtime stubs in JVM tests.
     */
    fun applyMatrix(matrix: Matrix, x: Float, y: Float): PointF2 {
        val tx = x * matrix.scaleX + y * matrix.shearX + matrix.translateX
        val ty = x * matrix.shearY + y * matrix.scaleY + matrix.translateY
        return PointF2(tx, ty)
    }

    /**
     * Maps a point in PDF visual coordinates (top-left origin, in points)
     * to screen/canvas pixel coordinates given the rendered page origin, base scale, zoom, and pan.
     */
    fun pdfVisualToCanvas(
        pdfX: Float,
        pdfY: Float,
        basePageLeftPx: Float,
        basePageTopPx: Float,
        pointsToBasePx: Float,
        zoom: Float,
        panX: Float,
        panY: Float,
        viewportCenterX: Float,
        viewportCenterY: Float
    ): PointF2 {
        val unzoomedX = basePageLeftPx + pdfX * pointsToBasePx
        val unzoomedY = basePageTopPx + pdfY * pointsToBasePx
        val screenX = (unzoomedX - viewportCenterX) * zoom + viewportCenterX + panX
        val screenY = (unzoomedY - viewportCenterY) * zoom + viewportCenterY + panY
        return PointF2(screenX, screenY)
    }

    /**
     * Inverse of [pdfVisualToCanvas]: maps a touch/pointer screen coordinate back
     * into PDF visual page coordinates (top-left origin, in points).
     */
    fun canvasToPdfVisual(
        screenX: Float,
        screenY: Float,
        basePageLeftPx: Float,
        basePageTopPx: Float,
        pointsToBasePx: Float,
        zoom: Float,
        panX: Float,
        panY: Float,
        viewportCenterX: Float,
        viewportCenterY: Float
    ): PointF2 {
        val safeZoom = zoom.coerceAtLeast(0.01f)
        val safeScale = pointsToBasePx.coerceAtLeast(0.0001f)
        val unzoomedX = (screenX - panX - viewportCenterX) / safeZoom + viewportCenterX
        val unzoomedY = (screenY - panY - viewportCenterY) / safeZoom + viewportCenterY
        return PointF2(
            x = (unzoomedX - basePageLeftPx) / safeScale,
            y = (unzoomedY - basePageTopPx) / safeScale
        )
    }
}
