package com.sky.wallapp

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ColorFilter
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import androidx.core.graphics.createBitmap
import kotlin.math.ceil
import kotlin.math.roundToInt

/** Blur and dim for a wallpaper, so icons and the clock stay readable over a busy picture. */
object WallpaperEffects {

    /** Blurred copies are this tall at most: a blur hides the missing detail and stays fast. */
    private const val WORK_HEIGHT = 720
    private const val MAX_RADIUS = 22
    private const val MAX_DIM = 0.75f

    /** Blur radius on the working copy for a 0–100 slider; 0 is off. Squared: finer steps at the light end. */
    fun blurRadius(percent: Int): Int {
        val amount = percent.coerceIn(0, 100) / 100f
        return ceil(amount * amount * MAX_RADIUS).toInt()
    }

    /** How much of the light is left for a 0–100 slider; never fully black. */
    fun brightness(dimPercent: Int): Float = 1f - dimPercent.coerceIn(0, 100) / 100f * MAX_DIM

    /** The working size for a [w] x [h] picture, same shape and never larger. */
    fun workSize(w: Int, h: Int): Pair<Int, Int> {
        val scale = minOf(1f, WORK_HEIGHT.toFloat() / h)
        return (w * scale).roundToInt().coerceAtLeast(1) to (h * scale).roundToInt().coerceAtLeast(1)
    }

    fun dimFilter(dimPercent: Int): ColorFilter? {
        if (dimPercent <= 0) return null
        val light = brightness(dimPercent)
        return ColorMatrixColorFilter(ColorMatrix().apply { setScale(light, light, light, 1f) })
    }

    /** A smaller, blurred copy of all of [source]. Slow: call off the main thread. */
    fun blurred(source: Bitmap, radius: Int): Bitmap {
        val (w, h) = workSize(source.width, source.height)
        // Halve step by step: one big jump would skip pixels and leave speckles
        var small = source
        while (small.width > w || small.height > h) {
            small = scaled(small, maxOf(w, small.width / 2), maxOf(h, small.height / 2))
        }
        val pixels = IntArray(w * h)
        small.getPixels(pixels, 0, w, 0, 0, w, h)
        BoxBlur.blur(pixels, w, h, radius)
        return createBitmap(w, h).apply { setPixels(pixels, 0, w, 0, 0, w, h) }
    }

    /** The [crop] of [picture] drawn at [outW] x [outH], dimmed. */
    fun render(picture: Bitmap, crop: CropMath.Crop, outW: Int, outH: Int, dimPercent: Int): Bitmap {
        val matrix = Matrix().apply {
            setTranslate(-crop.left, -crop.top)
            postScale(outW / crop.width, outH / crop.height)
        }
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply { colorFilter = dimFilter(dimPercent) }
        return createBitmap(outW, outH).also { Canvas(it).drawBitmap(picture, matrix, paint) }
    }

    private fun scaled(source: Bitmap, w: Int, h: Int): Bitmap =
        createBitmap(w, h).also {
            Canvas(it).drawBitmap(source, null, Rect(0, 0, w, h), Paint(Paint.FILTER_BITMAP_FLAG))
        }
}
