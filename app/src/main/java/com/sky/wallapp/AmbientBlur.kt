package com.sky.wallapp

import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.ColorMatrix
import android.graphics.ColorMatrixColorFilter
import android.graphics.Paint
import android.graphics.Rect
import com.bumptech.glide.load.engine.bitmap_recycle.BitmapPool
import com.bumptech.glide.load.resource.bitmap.BitmapTransformation
import java.nio.ByteBuffer
import java.security.MessageDigest
import kotlin.math.roundToInt

/**
 * The close-up's ambient background (website `.closeup-ambient`: `blur(70px) saturate(1.5)` at
 * [opacity] over the page). Blurs a ≤96px copy once on Glide's thread and blends it over
 * [background], so the result is opaque: crossfading two of them never shows the page through,
 * and nothing is re-blurred while the screen scrolls (no RenderEffect, works on every API level).
 */
class AmbientBlur(private val background: Int, private val opacity: Float) : BitmapTransformation() {

    override fun transform(pool: BitmapPool, toTransform: Bitmap, outWidth: Int, outHeight: Int): Bitmap {
        val scale = minOf(1f, ImageUrls.AMBIENT_WIDTH.toFloat() / toTransform.width)
        val w = (toTransform.width * scale).roundToInt().coerceAtLeast(1)
        val h = (toTransform.height * scale).roundToInt().coerceAtLeast(1)
        val out = pool.get(w, h, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.FILTER_BITMAP_FLAG).apply {
            colorFilter = ColorMatrixColorFilter(ColorMatrix().apply { setSaturation(SATURATION) })
        }
        Canvas(out).drawBitmap(toTransform, null, Rect(0, 0, w, h), paint)

        val pixels = IntArray(w * h)
        out.getPixels(pixels, 0, w, 0, 0, w, h)
        BoxBlur.blur(pixels, w, h, (w * BLUR_FRACTION).roundToInt().coerceAtLeast(1))
        blendOver(pixels)
        out.setPixels(pixels, 0, w, 0, 0, w, h)
        return out
    }

    private fun blendOver(pixels: IntArray) {
        val keep = 1f - opacity
        val bgR = Color.red(background) * keep
        val bgG = Color.green(background) * keep
        val bgB = Color.blue(background) * keep
        for (i in pixels.indices) {
            val p = pixels[i]
            pixels[i] = Color.rgb(
                (bgR + Color.red(p) * opacity).roundToInt(),
                (bgG + Color.green(p) * opacity).roundToInt(),
                (bgB + Color.blue(p) * opacity).roundToInt()
            )
        }
    }

    override fun equals(other: Any?) =
        other is AmbientBlur && other.background == background && other.opacity == opacity

    override fun hashCode() = 31 * background + opacity.hashCode()

    override fun updateDiskCacheKey(messageDigest: MessageDigest) {
        messageDigest.update(ID)
        messageDigest.update(ByteBuffer.allocate(8).putInt(background).putFloat(opacity).array())
    }

    private companion object {
        val ID = "com.sky.wallapp.AmbientBlur.v1".toByteArray()
        const val SATURATION = 1.5f
        const val BLUR_FRACTION = 0.07f // of the width, ~ the website's 70px on a full-size image
    }
}
