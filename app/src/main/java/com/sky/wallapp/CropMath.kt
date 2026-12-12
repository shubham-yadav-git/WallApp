package com.sky.wallapp

import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

/**
 * Pan/zoom maths for the wallpaper preview ([CropImageView]): the image is drawn at `scale`,
 * offset by (tx, ty), and must always cover the screen-shaped viewport. Plain Kotlin so it
 * runs in JVM tests.
 */
object CropMath {

    /** How far in the user can zoom, relative to the cover scale. */
    const val MAX_ZOOM = 3f

    /** A rectangle in source-bitmap pixels. */
    data class Crop(val left: Float, val top: Float, val right: Float, val bottom: Float) {
        val width: Float get() = right - left
        val height: Float get() = bottom - top
    }

    /** Smallest scale at which a [bitmapW]×[bitmapH] image fills the whole viewport. */
    fun coverScale(viewW: Int, viewH: Int, bitmapW: Int, bitmapH: Int): Float =
        max(viewW.toFloat() / bitmapW.coerceAtLeast(1), viewH.toFloat() / bitmapH.coerceAtLeast(1))

    /**
     * The largest [screenW]:[screenH]-shaped frame that fits a [windowW]×[windowH] window, so
     * what is framed in landscape, split screen or on a tablet keeps the screen's shape.
     */
    fun screenShapedFrame(windowW: Int, windowH: Int, screenW: Int, screenH: Int): Pair<Int, Int> {
        if (windowW <= 0 || windowH <= 0 || screenW <= 0 || screenH <= 0) return windowW to windowH
        val scale = min(windowW.toFloat() / screenW, windowH.toFloat() / screenH)
        return (screenW * scale).roundToInt().coerceAtMost(windowW) to (screenH * scale).roundToInt().coerceAtMost(windowH)
    }

    fun clampScale(scale: Float, cover: Float): Float = scale.coerceIn(cover, cover * MAX_ZOOM)

    /**
     * Keeps a [scaledSize]-long image edge-to-edge over a [viewSize]-long viewport: the offset
     * stays between `viewSize - scaledSize` and 0 (centred if the image is somehow smaller).
     */
    fun clampOffset(offset: Float, scaledSize: Float, viewSize: Float): Float =
        if (scaledSize <= viewSize) (viewSize - scaledSize) / 2f else offset.coerceIn(viewSize - scaledSize, 0f)

    /** The part of the bitmap visible in the viewport, clamped to the bitmap's bounds. */
    fun visibleCrop(
        scale: Float,
        tx: Float,
        ty: Float,
        viewW: Int,
        viewH: Int,
        bitmapW: Int,
        bitmapH: Int
    ): Crop {
        val left = (-tx / scale).coerceIn(0f, bitmapW.toFloat())
        val top = (-ty / scale).coerceIn(0f, bitmapH.toFloat())
        val right = ((viewW - tx) / scale).coerceIn(left, bitmapW.toFloat())
        val bottom = ((viewH - ty) / scale).coerceIn(top, bitmapH.toFloat())
        return Crop(left, top, right, bottom)
    }
}
