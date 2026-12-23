package com.sky.wallapp

import android.animation.ValueAnimator
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Matrix
import android.util.AttributeSet
import android.view.GestureDetector
import android.view.MotionEvent
import android.view.ScaleGestureDetector
import android.view.animation.DecelerateInterpolator
import androidx.appcompat.widget.AppCompatImageView

/**
 * Full-screen wallpaper framing: pinch to zoom, drag to move, double-tap to zoom in or back out.
 * The image always covers the view (no bars); [visibleCrop] is what ends up on the screen.
 * Gestures are off while [croppable] is false (Fit / Scrolling previews show a prepared bitmap).
 */
class CropImageView @JvmOverloads constructor(
    context: Context,
    attrs: AttributeSet? = null
) : AppCompatImageView(context, attrs) {

    /** Called on a single tap that isn't part of a double-tap (shows/hides the controls). */
    var onTap: (() -> Unit)? = null

    var croppable = true
        set(value) {
            field = value
            zoomAnimator?.cancel()
            reset()
        }

    private var bitmap: Bitmap? = null
    private var scale = 1f
    private var tx = 0f
    private var ty = 0f
    private var zoomAnimator: ValueAnimator? = null
    private val drawMatrix = Matrix()

    private val scaleDetector = ScaleGestureDetector(context, object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
        override fun onScale(detector: ScaleGestureDetector): Boolean {
            zoomTo(scale * detector.scaleFactor, detector.focusX, detector.focusY)
            return true
        }
    })

    private val gestureDetector = GestureDetector(context, object : GestureDetector.SimpleOnGestureListener() {
        override fun onDown(e: MotionEvent): Boolean = true

        override fun onScroll(e1: MotionEvent?, e2: MotionEvent, distanceX: Float, distanceY: Float): Boolean {
            if (!croppable) return false
            moveTo(tx - distanceX, ty - distanceY)
            return true
        }

        override fun onDoubleTap(e: MotionEvent): Boolean {
            if (!croppable) return false
            val cover = coverScale()
            val target = if (scale > cover * 1.05f) cover else cover * DOUBLE_TAP_ZOOM
            animateZoom(target, e.x, e.y)
            return true
        }

        override fun onSingleTapConfirmed(e: MotionEvent): Boolean {
            onTap?.invoke()
            return true
        }
    })

    init {
        scaleType = ScaleType.MATRIX
    }

    override fun setImageBitmap(bm: Bitmap?) {
        bitmap = bm
        super.setImageBitmap(bm)
        reset()
    }

    /** Shows the same picture at another resolution (a blurred copy), keeping the framing. */
    fun swapImage(bm: Bitmap) {
        val old = bitmap
        if (old == null || width == 0 || height == 0) return setImageBitmap(bm)
        zoomAnimator?.cancel()
        val (x, y) = tx to ty
        val shownWidth = old.width * scale
        bitmap = bm
        super.setImageBitmap(bm)
        scale = CropMath.clampScale(shownWidth / bm.width, coverScale())
        moveTo(x, y)
    }

    override fun onSizeChanged(w: Int, h: Int, oldw: Int, oldh: Int) {
        super.onSizeChanged(w, h, oldw, oldh)
        reset()
    }

    override fun onTouchEvent(event: MotionEvent): Boolean {
        if (croppable) scaleDetector.onTouchEvent(event)
        gestureDetector.onTouchEvent(event)
        if (event.actionMasked == MotionEvent.ACTION_UP) performClick()
        return true
    }

    override fun performClick(): Boolean = super.performClick()

    /** The source-bitmap rectangle on screen, or null before a bitmap is laid out. */
    fun visibleCrop(): CropMath.Crop? {
        val bm = bitmap ?: return null
        if (width == 0 || height == 0) return null
        return CropMath.visibleCrop(scale, tx, ty, width, height, bm.width, bm.height)
    }

    /** Back to the centred cover framing. */
    fun reset() {
        val bm = bitmap ?: return
        if (width == 0 || height == 0) return
        scale = coverScale()
        moveTo((width - bm.width * scale) / 2f, (height - bm.height * scale) / 2f)
    }

    private fun coverScale(): Float {
        val bm = bitmap ?: return 1f
        return CropMath.coverScale(width, height, bm.width, bm.height)
    }

    /** Zooms around ([focusX], [focusY]) so the point under the fingers stays put. */
    private fun zoomTo(newScale: Float, focusX: Float, focusY: Float) {
        val clamped = CropMath.clampScale(newScale, coverScale())
        val ratio = clamped / scale
        scale = clamped
        moveTo(focusX - (focusX - tx) * ratio, focusY - (focusY - ty) * ratio)
    }

    private fun animateZoom(target: Float, focusX: Float, focusY: Float) {
        zoomAnimator?.cancel()
        zoomAnimator = ValueAnimator.ofFloat(scale, target).apply {
            duration = 220
            interpolator = DecelerateInterpolator()
            addUpdateListener { zoomTo(it.animatedValue as Float, focusX, focusY) }
            start()
        }
    }

    private fun moveTo(x: Float, y: Float) {
        val bm = bitmap ?: return
        tx = CropMath.clampOffset(x, bm.width * scale, width.toFloat())
        ty = CropMath.clampOffset(y, bm.height * scale, height.toFloat())
        drawMatrix.setScale(scale, scale)
        drawMatrix.postTranslate(tx, ty)
        imageMatrix = drawMatrix
    }

    private companion object {
        const val DOUBLE_TAP_ZOOM = 2f
    }
}
