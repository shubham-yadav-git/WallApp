package com.sky.wallapp

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.hardware.display.DisplayManager
import android.os.Build
import android.util.DisplayMetrics
import android.view.Display
import androidx.core.content.edit
import androidx.core.graphics.scale
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt

object WallpaperApplier {

    enum class DisplayMode {
        FIXED,
        SCROLLABLE
    }

    private const val PREFS_NAME = "wallpaper_display_prefs"
    private const val KEY_DISPLAY_MODE = "display_mode"

    fun applyBitmap(
        context: Context,
        sourceBitmap: Bitmap,
        targetFlag: Int? = null,
        displayMode: DisplayMode = getSavedDisplayMode(context)
    ) {
        val preparedBitmap = prepareBitmapForWallpaper(context, sourceBitmap, displayMode)
        val wallpaperManager = WallpaperManager.getInstance(context)

        runCatching {
            wallpaperManager.suggestDesiredDimensions(preparedBitmap.width, preparedBitmap.height)
        }

        try {
            if (targetFlag != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
                wallpaperManager.setBitmap(preparedBitmap, null, true, targetFlag)
            } else {
                wallpaperManager.setBitmap(preparedBitmap)
            }
        } finally {
            // If we created a new bitmap (composed), recycle it to free memory early
            if (preparedBitmap != sourceBitmap) {
                preparedBitmap.recycle()
            }
        }
    }

    /**
     * Sets a bitmap that is already exactly the screen (a crop from the preview), skipping the
     * fit/compose step so it isn't letterboxed again when display metrics leave out a bar.
     */
    fun applyFitted(context: Context, bitmap: Bitmap, targetFlag: Int? = null) {
        val wallpaperManager = WallpaperManager.getInstance(context)
        runCatching { wallpaperManager.suggestDesiredDimensions(bitmap.width, bitmap.height) }
        if (targetFlag != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.N) {
            wallpaperManager.setBitmap(bitmap, null, true, targetFlag)
        } else {
            wallpaperManager.setBitmap(bitmap)
        }
    }

    /** Fills the whole screen with the centred part of [bitmap], without bars (no framing step). */
    fun applyFilled(context: Context, bitmap: Bitmap, targetFlag: Int? = null) {
        val (screenW, screenH) = screenSize(context)
        applyFitted(context, centreFill(bitmap, screenW, screenH), targetFlag)
    }

    /** The physical screen, portrait (the wallpaper covers all of it). */
    fun screenSize(context: Context): Pair<Int, Int> {
        val metrics = DisplayMetrics()
        @Suppress("DEPRECATION")
        context.getSystemService(DisplayManager::class.java).getDisplay(Display.DEFAULT_DISPLAY).getRealMetrics(metrics)
        return minOf(metrics.widthPixels, metrics.heightPixels) to maxOf(metrics.widthPixels, metrics.heightPixels)
    }

    private fun centreFill(bitmap: Bitmap, screenW: Int, screenH: Int): Bitmap {
        val scale = CropMath.coverScale(screenW, screenH, bitmap.width, bitmap.height)
        val crop = CropMath.visibleCrop(
            scale, (screenW - bitmap.width * scale) / 2f, (screenH - bitmap.height * scale) / 2f,
            screenW, screenH, bitmap.width, bitmap.height
        )
        val left = crop.left.roundToInt().coerceIn(0, bitmap.width - 1)
        val top = crop.top.roundToInt().coerceIn(0, bitmap.height - 1)
        val cut = Bitmap.createBitmap(
            bitmap, left, top,
            crop.width.roundToInt().coerceIn(1, bitmap.width - left),
            crop.height.roundToInt().coerceIn(1, bitmap.height - top)
        )
        return cut.scale(screenW, screenH)
    }

    /** What [applyBitmap] would set for [displayMode], for the preview screen to show. */
    fun preview(context: Context, sourceBitmap: Bitmap, displayMode: DisplayMode): Bitmap =
        prepareBitmapForWallpaper(context, sourceBitmap, displayMode)

    fun getSavedDisplayMode(context: Context): DisplayMode {
        val raw = context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .getString(KEY_DISPLAY_MODE, DisplayMode.FIXED.name)
        return runCatching { DisplayMode.valueOf(raw ?: DisplayMode.FIXED.name) }
            .getOrDefault(DisplayMode.FIXED)
    }

    fun saveDisplayMode(context: Context, displayMode: DisplayMode) {
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
            .edit { putString(KEY_DISPLAY_MODE, displayMode.name) }
    }

    private fun prepareBitmapForWallpaper(
        context: Context,
        sourceBitmap: Bitmap,
        displayMode: DisplayMode
    ): Bitmap {
        val metrics = context.resources.displayMetrics
        val wallpaperManager = WallpaperManager.getInstance(context)
        val screenWidth = metrics.widthPixels.coerceAtLeast(1)
        val targetHeight = metrics.heightPixels.coerceAtLeast(1)
        val targetWidth = when (displayMode) {
            DisplayMode.FIXED -> screenWidth
            DisplayMode.SCROLLABLE -> max(
                (screenWidth * 1.25f).roundToInt(),
                min(
                    wallpaperManager.desiredMinimumWidth.coerceAtLeast(screenWidth),
                    (screenWidth * 1.4f).roundToInt()
                )
            )
        }

        if (sourceBitmap.width == targetWidth && sourceBitmap.height == targetHeight) {
            return sourceBitmap
        }

        return createComposedFitBitmap(sourceBitmap, targetWidth, targetHeight)
    }

    private fun createComposedFitBitmap(
        sourceBitmap: Bitmap,
        targetWidth: Int,
        targetHeight: Int
    ): Bitmap {
        // Use RGB_565 to halve memory usage (wallpapers don't need alpha channel)
        val output = Bitmap.createBitmap(targetWidth, targetHeight, Bitmap.Config.RGB_565)
        val canvas = Canvas(output)

        // Subtle fill layer to avoid harsh bars when source aspect differs from target.
        drawCenterCrop(
            canvas = canvas,
            bitmap = sourceBitmap,
            targetWidth = targetWidth,
            targetHeight = targetHeight,
            alpha = 145
        )
        drawFitCenter(canvas, sourceBitmap, targetWidth, targetHeight)
        return output
    }

    private fun drawCenterCrop(
        canvas: Canvas,
        bitmap: Bitmap,
        targetWidth: Int,
        targetHeight: Int,
        alpha: Int
    ) {
        val scale = max(
            targetWidth.toFloat() / bitmap.width.toFloat(),
            targetHeight.toFloat() / bitmap.height.toFloat()
        )

        val scaledWidth = (bitmap.width * scale).roundToInt()
        val scaledHeight = (bitmap.height * scale).roundToInt()
        val left = ((targetWidth - scaledWidth) / 2f)
        val top = ((targetHeight - scaledHeight) / 2f)

        val destRect = RectF(left, top, left + scaledWidth, top + scaledHeight)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG).apply {
            this.alpha = alpha
        }
        canvas.drawBitmap(bitmap, null, destRect, paint)
    }

    private fun drawFitCenter(
        canvas: Canvas,
        bitmap: Bitmap,
        targetWidth: Int,
        targetHeight: Int
    ) {
        val scale = min(
            targetWidth.toFloat() / bitmap.width.toFloat(),
            targetHeight.toFloat() / bitmap.height.toFloat()
        )

        val drawWidth = (bitmap.width * scale).roundToInt().coerceAtLeast(1)
        val drawHeight = (bitmap.height * scale).roundToInt().coerceAtLeast(1)
        val left = ((targetWidth - drawWidth) / 2).coerceAtLeast(0)
        val top = ((targetHeight - drawHeight) / 2).coerceAtLeast(0)

        val srcRect = Rect(0, 0, bitmap.width, bitmap.height)
        val destRect = Rect(left, top, left + drawWidth, top + drawHeight)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG or Paint.FILTER_BITMAP_FLAG)
        canvas.drawBitmap(bitmap, srcRect, destRect, paint)
    }
}
