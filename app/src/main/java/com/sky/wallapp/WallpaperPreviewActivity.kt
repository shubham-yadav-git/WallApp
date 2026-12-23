package com.sky.wallapp

import android.app.Activity
import android.app.WallpaperManager
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import android.os.Bundle
import android.util.DisplayMetrics
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.widget.FrameLayout
import android.widget.LinearLayout
import android.widget.Toast
import androidx.activity.enableEdgeToEdge
import androidx.appcompat.app.AppCompatActivity
import androidx.core.content.edit
import androidx.core.graphics.scale
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.isVisible
import androidx.core.view.updateLayoutParams
import androidx.core.view.updatePadding
import androidx.lifecycle.lifecycleScope
import com.bumptech.glide.Glide
import com.bumptech.glide.load.DecodeFormat
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy
import com.google.firebase.analytics.FirebaseAnalytics
import com.sky.wallapp.databinding.ActivityWallpaperPreviewBinding
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import kotlin.math.max
import kotlin.math.roundToInt

/**
 * Set as wallpaper: shows the wallpaper exactly as the screen will, under a stand-in lock or home
 * screen. In Fill screen the user frames it (pinch, drag, double-tap) and that crop is set as is;
 * Fit whole image and Scrolling show and set what [WallpaperApplier] prepares for those modes.
 * Blur and Dim ([WallpaperEffects]) work in every mode; they start at none for each wallpaper.
 */
class WallpaperPreviewActivity : AppCompatActivity() {

    private enum class Mode { FILL, FIT, SCROLL }

    private lateinit var binding: ActivityWallpaperPreviewBinding
    private lateinit var analyticsTracker: AnalyticsTracker

    private var source: Bitmap? = null
    /** The sharp picture for the current mode: [source] or the prepared Fit / Scrolling bitmap. */
    private var base: Bitmap? = null
    /** What the crop view shows: [base], or its blurred copy with [shownRadius]. */
    private var shown: Bitmap? = null
    private var shownRadius = 0
    private var blurJob: Job? = null
    private var blur = 0
    private var dim = 0
    private var mode = Mode.FILL
    private var applying = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        binding = ActivityWallpaperPreviewBinding.inflate(layoutInflater)
        setContentView(binding.root)
        analyticsTracker = AnalyticsTracker(FirebaseAnalytics.getInstance(this))

        mode = savedInstanceState?.getString(STATE_MODE)?.let { runCatching { Mode.valueOf(it) }.getOrNull() }
            ?: savedMode()
        blur = savedInstanceState?.getInt(STATE_BLUR) ?: 0
        dim = savedInstanceState?.getInt(STATE_DIM) ?: 0
        applyInsets()
        fitFrameToScreenShape()
        buildHomeDock()
        setupControls()
        loadSource()
    }

    override fun onSaveInstanceState(outState: Bundle) {
        super.onSaveInstanceState(outState)
        outState.putString(STATE_MODE, mode.name)
        outState.putInt(STATE_BLUR, blur)
        outState.putInt(STATE_DIM, dim)
    }

    // ── Setup ───────────────────────────────────────────────────────────────────

    private fun applyInsets() {
        val topPadding = binding.topControls.paddingTop
        val lockTop = binding.lockOverlay.paddingTop
        val dateTop = (binding.homeDate.layoutParams as FrameLayout.LayoutParams).topMargin
        val dockBottom = binding.homeDock.paddingBottom
        ViewCompat.setOnApplyWindowInsetsListener(binding.root) { _, insets ->
            val bars = insets.getInsets(WindowInsetsCompat.Type.systemBars())
            binding.topControls.updatePadding(top = topPadding + bars.top)
            binding.lockOverlay.updatePadding(top = lockTop + bars.top)
            binding.homeDate.updateLayoutParams<FrameLayout.LayoutParams> { topMargin = dateTop + bars.top }
            binding.homeDock.updatePadding(bottom = dockBottom + bars.bottom)
            binding.bottomControls.updateLayoutParams<FrameLayout.LayoutParams> {
                bottomMargin = resources.getDimensionPixelSize(R.dimen.pin_gutter) * 2 + bars.bottom
            }
            insets
        }
        ViewCompat.requestApplyInsets(binding.root)
    }

    /** Keeps the framing area the screen's shape, so a crop made in any window isn't stretched. */
    private fun fitFrameToScreenShape() {
        binding.root.addOnLayoutChangeListener { _, left, top, right, bottom, _, _, _, _ ->
            val (screenW, screenH) = screenSize()
            val (w, h) = CropMath.screenShapedFrame(right - left, bottom - top, screenW, screenH)
            val params = binding.frame.layoutParams
            if (params.width != w || params.height != h) {
                params.width = w
                params.height = h
                binding.frame.post { binding.frame.layoutParams = params }
            }
        }
    }

    /** A row of apps above a dock and a search bar: generic frosted circles, no real apps. */
    private fun buildHomeDock() {
        val density = resources.displayMetrics.density
        fun px(dp: Int) = (dp * density).roundToInt()
        repeat(DOCK_ROWS) { index ->
            val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
            repeat(DOCK_ICONS) {
                // Each icon centred in an equal-width cell
                val cell = FrameLayout(this)
                cell.addView(View(this).apply { setBackgroundResource(R.drawable.preview_app_icon) },
                    FrameLayout.LayoutParams(px(ICON_DP), px(ICON_DP), Gravity.CENTER))
                row.addView(cell, LinearLayout.LayoutParams(0, px(ICON_DP), 1f))
            }
            binding.homeDock.addView(row, LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(ICON_DP)).apply {
                if (index > 0) topMargin = px(DOCK_ROW_GAP_DP)
            })
        }
        binding.homeDock.alpha = 0f // shown while the controls are hidden
        binding.homeDock.addView(View(this).apply { setBackgroundResource(R.drawable.preview_search_bar) },
            LinearLayout.LayoutParams(LinearLayout.LayoutParams.MATCH_PARENT, px(SEARCH_BAR_DP)).apply {
                topMargin = px(DOCK_ROW_GAP_DP)
            })
    }

    private fun setupControls() {
        binding.btnBack.setOnClickListener { finish() }
        binding.cropView.onTap = ::toggleControls

        binding.screenGroup.setOnCheckedStateChangeListener { _, ids ->
            val home = R.id.chip_home in ids
            binding.homeOverlay.isVisible = home
            binding.lockOverlay.isVisible = !home
        }

        when (mode) {
            Mode.FILL -> binding.chipFill.isChecked = true
            Mode.FIT -> binding.chipFit.isChecked = true
            Mode.SCROLL -> binding.chipScroll.isChecked = true
        }
        binding.modeGroup.setOnCheckedStateChangeListener { _, ids ->
            mode = when {
                R.id.chip_fit in ids -> Mode.FIT
                R.id.chip_scroll in ids -> Mode.SCROLL
                else -> Mode.FILL
            }
            showMode()
        }

        binding.sliderBlur.value = blur.toFloat()
        binding.sliderBlur.addOnChangeListener { _, value, _ ->
            blur = value.roundToInt()
            updateBlur()
        }
        binding.sliderDim.value = dim.toFloat()
        binding.sliderDim.addOnChangeListener { _, value, _ ->
            dim = value.roundToInt()
            binding.cropView.colorFilter = WallpaperEffects.dimFilter(dim)
        }
        binding.cropView.colorFilter = WallpaperEffects.dimFilter(dim)

        binding.btnSetHome.setOnClickListener { apply(WallpaperManager.FLAG_SYSTEM, "set_wallpaper_home", R.string.wallpaper_home_success) }
        binding.btnSetLock.setOnClickListener { apply(WallpaperManager.FLAG_LOCK, "set_wallpaper_lock", R.string.wallpaper_lock_success) }
        binding.btnSetBoth.setOnClickListener { apply(null, "set_wallpaper_both", R.string.wallpaper_both_success) }
        setButtonsEnabled(false)
    }

    /** Controls and the home dock swap places: the dock would otherwise show through the panel. */
    private fun toggleControls() {
        val show = !binding.bottomControls.isVisible
        binding.homeDock.animate().alpha(if (show) 0f else 1f).setDuration(150).start()
        listOf(binding.topControls, binding.bottomControls).forEach { view ->
            view.animate().cancel()
            if (show) {
                view.alpha = 0f
                view.isVisible = true
                view.animate().alpha(1f).setDuration(150).start()
            } else {
                view.animate().alpha(0f).setDuration(150).withEndAction { view.isVisible = false }.start()
            }
        }
    }

    // ── Image ───────────────────────────────────────────────────────────────────

    private fun loadSource() {
        val url = intent.getStringExtra(EXTRA_URL) ?: return finish()
        val (screenW, screenH) = screenSize()
        lifecycleScope.launch {
            val bitmap = withContext(Dispatchers.IO) {
                runCatching {
                    // Room to zoom in a little without going soft; RGB_565 halves the memory
                    Glide.with(applicationContext).asBitmap().load(url)
                        .format(DecodeFormat.PREFER_RGB_565)
                        .disallowHardwareConfig() // its pixels are read and redrawn here
                        .downsample(DownsampleStrategy.CENTER_OUTSIDE)
                        .submit((screenW * SOURCE_HEADROOM).roundToInt(), (screenH * SOURCE_HEADROOM).roundToInt())
                        .get()
                }.getOrNull()
            }
            binding.progress.isVisible = false
            if (bitmap == null) {
                Toast.makeText(this@WallpaperPreviewActivity, R.string.preview_load_failed, Toast.LENGTH_SHORT).show()
                finish()
                return@launch
            }
            source = bitmap
            showMode()
            setButtonsEnabled(true)
        }
    }

    /** Fill screen: the source to frame. Fit / Scrolling: exactly what will be set, not movable. */
    private fun showMode() {
        val bitmap = source ?: return
        binding.hint.setText(if (mode == Mode.FILL) R.string.preview_hint_fill else R.string.preview_hint_fixed)
        binding.cropView.croppable = mode == Mode.FILL
        val picture = when (mode) {
            Mode.FILL -> bitmap
            Mode.FIT -> WallpaperApplier.preview(this, bitmap, WallpaperApplier.DisplayMode.FIXED)
            Mode.SCROLL -> WallpaperApplier.preview(this, bitmap, WallpaperApplier.DisplayMode.SCROLLABLE)
        }
        // The previous bitmap isn't recycled here: a blur may still be reading it
        base = picture
        shown = picture
        shownRadius = 0
        binding.cropView.setImageBitmap(picture)
        updateBlur()
    }

    /** Catches the picture up with the slider, one blur at a time (skipping values passed over). */
    private fun updateBlur() {
        if (blurJob?.isActive == true) return // it picks up the new value itself
        blurJob = lifecycleScope.launch {
            while (true) {
                val picture = base ?: return@launch
                val radius = WallpaperEffects.blurRadius(blur)
                if (radius == shownRadius) return@launch
                val result = if (radius == 0) picture else withContext(Dispatchers.Default) {
                    WallpaperEffects.blurred(picture, radius)
                }
                if (picture !== base) continue // the mode changed meanwhile
                shown = result
                shownRadius = radius
                binding.cropView.swapImage(result)
            }
        }
    }

    // ── Apply ───────────────────────────────────────────────────────────────────

    private fun apply(targetFlag: Int?, analyticsEvent: String, success: Int) {
        if (source == null || applying) return
        applying = true
        setButtonsEnabled(false)
        binding.progress.isVisible = true
        val (screenW, screenH) = screenSize()
        val chosen = mode
        saveMode(chosen)
        Toast.makeText(this, R.string.wallpaper_setting, Toast.LENGTH_SHORT).show()
        lifecycleScope.launch {
            blurJob?.join() // so what is set is what the sliders say
            val sharp = base
            val picture = shown
            val dimmed = dim
            val blurred = shownRadius > 0
            val plain = !blurred && dimmed == 0
            val crop = binding.cropView.visibleCrop()
            val result = withContext(Dispatchers.Default) {
                runCatching {
                    checkNotNull(sharp)
                    checkNotNull(picture)
                    if (chosen == Mode.FILL) {
                        checkNotNull(crop)
                        val framed = if (plain) cropToScreen(picture, crop, screenW, screenH)
                            else WallpaperEffects.render(picture, crop, screenW, screenH, dimmed)
                        try {
                            WallpaperApplier.applyFitted(applicationContext, framed, targetFlag)
                        } finally {
                            if (framed !== picture) framed.recycle()
                        }
                    } else {
                        WallpaperApplier.saveDisplayMode(
                            applicationContext,
                            if (chosen == Mode.FIT) WallpaperApplier.DisplayMode.FIXED else WallpaperApplier.DisplayMode.SCROLLABLE
                        )
                        val whole = CropMath.Crop(0f, 0f, picture.width.toFloat(), picture.height.toFloat())
                        val finished = if (plain) sharp
                            else WallpaperEffects.render(picture, whole, sharp.width, sharp.height, dimmed)
                        WallpaperApplier.applyFitted(applicationContext, finished, targetFlag)
                    }
                }
            }
            applying = false
            binding.progress.isVisible = false
            setButtonsEnabled(true)
            if (result.isSuccess) {
                haptic(success = true)
                analyticsTracker.logEvent(analyticsEvent, mapOf("item_id" to intent.getStringExtra(EXTRA_KEY), "mode" to chosen.name.lowercase(),
                    "effect" to effectName(blurred, dimmed > 0)))
                Toast.makeText(this@WallpaperPreviewActivity, success, Toast.LENGTH_SHORT).show()
                setResult(Activity.RESULT_OK)
                finish()
            } else {
                haptic(success = false)
                analyticsTracker.logEvent("set_wallpaper_failed", mapOf("error" to result.exceptionOrNull()?.message))
                Toast.makeText(this@WallpaperPreviewActivity, R.string.set_wallpaper_failed, Toast.LENGTH_SHORT).show()
            }
        }
    }

    private fun effectName(blurred: Boolean, dimmed: Boolean) = when {
        blurred && dimmed -> "blur_dim"
        blurred -> "blur"
        dimmed -> "dim"
        else -> "none"
    }

    /** The framed part of [bitmap], scaled to exactly the screen's pixels. */
    private fun cropToScreen(bitmap: Bitmap, crop: CropMath.Crop, screenW: Int, screenH: Int): Bitmap {
        val left = crop.left.roundToInt().coerceIn(0, bitmap.width - 1)
        val top = crop.top.roundToInt().coerceIn(0, bitmap.height - 1)
        val width = crop.width.roundToInt().coerceIn(1, bitmap.width - left)
        val height = crop.height.roundToInt().coerceIn(1, bitmap.height - top)
        val cut = Bitmap.createBitmap(bitmap, left, top, width, height)
        if (cut.width == screenW && cut.height == screenH) return cut
        return cut.scale(screenW, screenH).also { if (it !== cut && cut !== bitmap) cut.recycle() }
    }

    // ── Helpers ─────────────────────────────────────────────────────────────────

    /** The whole physical screen (portrait), which is what the wallpaper covers. */
    private fun screenSize(): Pair<Int, Int> {
        val (a, b) = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            windowManager.maximumWindowMetrics.bounds.let { it.width() to it.height() }
        } else {
            val metrics = DisplayMetrics()
            @Suppress("DEPRECATION")
            windowManager.defaultDisplay.getRealMetrics(metrics)
            metrics.widthPixels to metrics.heightPixels
        }
        return minOf(a, b).coerceAtLeast(1) to max(a, b).coerceAtLeast(1)
    }

    private fun setButtonsEnabled(enabled: Boolean) {
        listOf(binding.btnSetHome, binding.btnSetLock, binding.btnSetBoth).forEach { it.isEnabled = enabled }
    }

    private fun haptic(success: Boolean) {
        val constant = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            if (success) HapticFeedbackConstants.CONFIRM else HapticFeedbackConstants.REJECT
        } else {
            HapticFeedbackConstants.CONTEXT_CLICK
        }
        binding.root.performHapticFeedback(constant)
    }

    private fun savedMode(): Mode {
        val raw = getSharedPreferences(PREFS, MODE_PRIVATE).getString(KEY_MODE, null)
        return raw?.let { runCatching { Mode.valueOf(it) }.getOrNull() } ?: Mode.FILL
    }

    private fun saveMode(mode: Mode) {
        getSharedPreferences(PREFS, MODE_PRIVATE).edit { putString(KEY_MODE, mode.name) }
    }

    companion object {
        private const val EXTRA_URL = "preview_url"
        private const val EXTRA_KEY = "preview_key"
        private const val STATE_MODE = "preview_mode"
        private const val STATE_BLUR = "preview_blur"
        private const val STATE_DIM = "preview_dim"
        private const val PREFS = "wallpaper_preview"
        private const val KEY_MODE = "mode"

        private const val SOURCE_HEADROOM = 1.5f
        private const val DOCK_ICONS = 4
        private const val ICON_DP = 56
        private const val DOCK_ROWS = 2
        private const val DOCK_ROW_GAP_DP = 20
        private const val SEARCH_BAR_DP = 52

        fun intent(context: Context, url: String, key: String): Intent =
            Intent(context, WallpaperPreviewActivity::class.java)
                .putExtra(EXTRA_URL, url)
                .putExtra(EXTRA_KEY, key)
    }
}
