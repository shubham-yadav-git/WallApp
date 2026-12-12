package com.sky.wallapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CropMathTest {

    private val viewW = 1080
    private val viewH = 2400

    @Test
    fun coverScaleFillsTheTighterSide() {
        // Landscape 4000×3000 on a portrait screen: height decides
        assertEquals(2400f / 3000f, CropMath.coverScale(viewW, viewH, 4000, 3000), 1e-6f)
        // Tall 1000×4000: width decides
        assertEquals(1080f / 1000f, CropMath.coverScale(viewW, viewH, 1000, 4000), 1e-6f)
    }

    @Test
    fun unzoomedCentredImageGivesCentredScreenShapedCrop() {
        val (bw, bh) = 4000 to 3000
        val scale = CropMath.coverScale(viewW, viewH, bw, bh)
        val tx = CropMath.clampOffset((viewW - bw * scale) / 2f, bw * scale, viewW.toFloat())
        val ty = CropMath.clampOffset(0f, bh * scale, viewH.toFloat())
        val crop = CropMath.visibleCrop(scale, tx, ty, viewW, viewH, bw, bh)

        assertEquals(0f, crop.top, 1e-3f)
        assertEquals(bh.toFloat(), crop.bottom, 1e-3f)
        assertEquals(bw / 2f, (crop.left + crop.right) / 2f, 1e-2f)
        assertEquals(viewW.toFloat() / viewH, crop.width / crop.height, 1e-4f)
    }

    @Test
    fun zoomedAndPannedToTheEdgeStopsAtTheBitmapEdge() {
        val (bw, bh) = 3000 to 4000
        val scale = CropMath.clampScale(CropMath.coverScale(viewW, viewH, bw, bh) * 2f, CropMath.coverScale(viewW, viewH, bw, bh))
        // Try to drag far past the right/bottom edge
        val tx = CropMath.clampOffset(-1_000_000f, bw * scale, viewW.toFloat())
        val ty = CropMath.clampOffset(-1_000_000f, bh * scale, viewH.toFloat())
        val crop = CropMath.visibleCrop(scale, tx, ty, viewW, viewH, bw, bh)

        assertEquals(bw.toFloat(), crop.right, 1e-2f)
        assertEquals(bh.toFloat(), crop.bottom, 1e-2f)
        assertEquals(viewW.toFloat() / viewH, crop.width / crop.height, 1e-4f)
    }

    @Test
    fun scaleIsHeldBetweenCoverAndMaxZoom() {
        val cover = 0.5f
        assertEquals(cover, CropMath.clampScale(0.1f, cover), 0f)
        assertEquals(cover * CropMath.MAX_ZOOM, CropMath.clampScale(100f, cover), 0f)
    }

    @Test
    fun cropNeverLeavesTheBitmap() {
        // Even with offsets that were never clamped
        listOf(-5000f to -5000f, 300f to 300f, 0f to -100_000f).forEach { (tx, ty) ->
            val crop = CropMath.visibleCrop(1f, tx, ty, viewW, viewH, 2000, 3000)
            assertTrue(crop.left >= 0f && crop.top >= 0f)
            assertTrue(crop.right <= 2000f && crop.bottom <= 3000f)
            assertTrue(crop.width >= 0f && crop.height >= 0f)
        }
    }

    @Test
    fun fullScreenWindowFramesTheWholeWindow() {
        assertEquals(viewW to viewH, CropMath.screenShapedFrame(viewW, viewH, viewW, viewH))
    }

    @Test
    fun landscapeWindowGetsAPortraitFrameOfTheScreensShape() {
        val (w, h) = CropMath.screenShapedFrame(2400, 1080, viewW, viewH)
        assertEquals(1080, h)
        assertEquals(viewW.toFloat() / viewH, w.toFloat() / h, 0.002f)
        assertTrue(w <= 2400)
    }

    @Test
    fun cropFromAScreenShapedFrameKeepsTheScreensShape() {
        // Split screen: a short, wide window
        val (fw, fh) = CropMath.screenShapedFrame(1080, 1100, viewW, viewH)
        val (bw, bh) = 3000 to 2000
        val scale = CropMath.coverScale(fw, fh, bw, bh)
        val tx = CropMath.clampOffset((fw - bw * scale) / 2f, bw * scale, fw.toFloat())
        val ty = CropMath.clampOffset(0f, bh * scale, fh.toFloat())
        val crop = CropMath.visibleCrop(scale, tx, ty, fw, fh, bw, bh)
        assertEquals(viewW.toFloat() / viewH, crop.width / crop.height, 0.005f)
    }
}
