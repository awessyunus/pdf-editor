package com.folioedit.app.pdf

import com.folioedit.app.model.PdfVisualRect
import com.tom_roush.pdfbox.pdmodel.common.PDRectangle
import org.junit.Assert.assertEquals
import org.junit.Test

class PdfCoordinateMapperTest {

    @Test
    fun topLeftToBottomLeftRect_convertsYAxisAccurately() {
        val pageHeight = 792f
        val rect = PdfVisualRect(left = 50f, top = 100f, width = 200f, height = 40f)
        val bl = PdfCoordinateMapper.topLeftToBottomLeftRect(rect, pageHeight)

        assertEquals(50f, bl.x, 0.001f)
        assertEquals(792f - 140f, bl.y, 0.001f)
        assertEquals(200f, bl.width, 0.001f)
        assertEquals(40f, bl.height, 0.001f)
    }

    @Test
    fun visualBottomLeftToPageMatrix_handlesAllRotations() {
        val crop = PDRectangle(10f, 20f, 600f, 800f)

        // 0 degrees: (0,0) -> (10,20)
        val m0 = PdfCoordinateMapper.visualBottomLeftToPageMatrix(crop, 0)
        val p0 = PdfCoordinateMapper.applyMatrix(m0, 0f, 0f)
        assertEquals(10f, p0.x, 0.01f)
        assertEquals(20f, p0.y, 0.01f)

        // 90 degrees CW: visual (0,0) -> unrotated bottom-right (610, 20)
        val m90 = PdfCoordinateMapper.visualBottomLeftToPageMatrix(crop, 90)
        val p90Origin = PdfCoordinateMapper.applyMatrix(m90, 0f, 0f)
        assertEquals(610f, p90Origin.x, 0.01f)
        assertEquals(20f, p90Origin.y, 0.01f)

        // 180 degrees: visual (0,0) -> unrotated top-right (610, 820)
        val m180 = PdfCoordinateMapper.visualBottomLeftToPageMatrix(crop, 180)
        val p180Origin = PdfCoordinateMapper.applyMatrix(m180, 0f, 0f)
        assertEquals(610f, p180Origin.x, 0.01f)
        assertEquals(820f, p180Origin.y, 0.01f)

        // 270 degrees CW: visual (0,0) -> unrotated top-left (10, 820)
        val m270 = PdfCoordinateMapper.visualBottomLeftToPageMatrix(crop, 270)
        val p270Origin = PdfCoordinateMapper.applyMatrix(m270, 0f, 0f)
        assertEquals(10f, p270Origin.x, 0.01f)
        assertEquals(820f, p270Origin.y, 0.01f)
    }

    @Test
    fun canvasZoomPanRoundTrip_preservesPdfCoordinates() {
        val origX = 184.5f
        val origY = 312.25f

        val screen = PdfCoordinateMapper.pdfVisualToCanvas(
            pdfX = origX,
            pdfY = origY,
            basePageLeftPx = 120f,
            basePageTopPx = 48f,
            pointsToBasePx = 1.65f,
            zoom = 2.4f,
            panX = -85f,
            panY = 142f,
            viewportCenterX = 640f,
            viewportCenterY = 400f
        )

        val roundTrip = PdfCoordinateMapper.canvasToPdfVisual(
            screenX = screen.x,
            screenY = screen.y,
            basePageLeftPx = 120f,
            basePageTopPx = 48f,
            pointsToBasePx = 1.65f,
            zoom = 2.4f,
            panX = -85f,
            panY = 142f,
            viewportCenterX = 640f,
            viewportCenterY = 400f
        )

        assertEquals(origX, roundTrip.x, 0.01f)
        assertEquals(origY, roundTrip.y, 0.01f)
    }
}
