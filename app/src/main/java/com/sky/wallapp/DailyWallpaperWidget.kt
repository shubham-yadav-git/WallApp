package com.sky.wallapp

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.hardware.display.DisplayManager
import android.util.DisplayMetrics
import android.view.Display
import android.view.View
import android.widget.RemoteViews
import android.widget.Toast
import androidx.core.content.edit
import androidx.core.graphics.scale
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import androidx.work.workDataOf
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy
import com.google.firebase.analytics.FirebaseAnalytics
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit
import kotlin.math.roundToInt

/**
 * Home-screen widget: [WallpaperOfTheDay] with its title. Tapping it opens the close-up; "Set"
 * applies it to the home screen. The drawing happens in [DailyWidgetWorker] (network, Glide).
 */
class DailyWallpaperWidget : AppWidgetProvider() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        DailyWidgetWorker.refresh(context)
    }

    override fun onDisabled(context: Context) {
        WorkManager.getInstance(context).cancelUniqueWork(DailyWidgetWorker.MIDNIGHT_WORK)
    }

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == ACTION_SET) {
            Toast.makeText(context, R.string.daily_widget_setting, Toast.LENGTH_SHORT).show()
            DailyWidgetWorker.setWallpaper(context)
        }
    }

    companion object {
        const val ACTION_SET = "com.sky.wallapp.action.SET_DAILY_WALLPAPER"

        fun ids(context: Context): IntArray = AppWidgetManager.getInstance(context)
            .getAppWidgetIds(ComponentName(context, DailyWallpaperWidget::class.java))
    }
}

/** Draws the widget (action "refresh") or sets today's wallpaper from it ("set"). */
class DailyWidgetWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        val today = LocalDate.now()
        val image = WallpaperOfTheDay.pick(WallpaperRepository.records(context), today)
        return when (inputData.getString(KEY_ACTION)) {
            ACTION_SET -> set(context, image)
            else -> {
                render(context, image)
                scheduleMidnight(context)
                Result.success()
            }
        }
    }

    private suspend fun render(context: Context, image: Wallpaper?) {
        val ids = DailyWallpaperWidget.ids(context)
        if (ids.isEmpty()) return
        val views = RemoteViews(context.packageName, R.layout.widget_daily)
        if (image == null) {
            views.setViewVisibility(R.id.widget_empty, View.VISIBLE)
            views.setViewVisibility(R.id.widget_set, View.GONE)
            views.setOnClickPendingIntent(R.id.widget_root, openIntent(context, null))
        } else {
            views.setViewVisibility(R.id.widget_empty, View.GONE)
            views.setViewVisibility(R.id.widget_set, View.VISIBLE)
            views.setTextViewText(R.id.widget_title, image.displayTitle)
            views.setContentDescription(R.id.widget_image, context.getString(R.string.wallpaper_of_the_day_desc, image.displayTitle))
            loadThumb(context, image)?.let { views.setImageViewBitmap(R.id.widget_image, it) }
            views.setOnClickPendingIntent(R.id.widget_root, openIntent(context, image.key))
            views.setOnClickPendingIntent(R.id.widget_set, setIntent(context))
        }
        AppWidgetManager.getInstance(context).updateAppWidget(ids, views)
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit { putString(KEY_SHOWN, image?.key) }
    }

    /** A widget-sized copy: RemoteViews bitmaps are passed by value, so keep it small. */
    private fun loadThumb(context: Context, image: Wallpaper): Bitmap? = runCatching {
        Glide.with(context).asBitmap().load(ImageUrls.largeUrl(image))
            .downsample(DownsampleStrategy.CENTER_OUTSIDE)
            .submit(THUMB_PX, THUMB_PX)
            .get()
    }.getOrNull()

    private fun set(context: Context, image: Wallpaper?): Result {
        val analytics = AnalyticsTracker(FirebaseAnalytics.getInstance(context))
        val url = image?.let(ImageUrls::originalUrl) ?: return Result.success()
        return try {
            val metrics = context.resources.displayMetrics
            val bitmap = Glide.with(context).asBitmap().load(url)
                .downsample(DownsampleStrategy.CENTER_OUTSIDE)
                .submit((metrics.widthPixels * 1.5f).toInt(), metrics.heightPixels)
                .get()
            // One tap, no framing step: fill the screen with the centred crop (the preview's default)
            val (screenW, screenH) = screenSize(context)
            val filled = centreFill(bitmap, screenW, screenH)
            WallpaperApplier.applyFitted(context, filled, android.app.WallpaperManager.FLAG_SYSTEM)
            analytics.logEvent("set_wallpaper_home", mapOf("item_id" to image.key, "source" to "widget"))
            Result.success()
        } catch (e: Exception) {
            analytics.logEvent("set_wallpaper_failed", mapOf("error" to e.message, "source" to "widget"))
            if (runAttemptCount >= 2) Result.failure() else Result.retry()
        }
    }

    /** The physical screen, portrait (the wallpaper covers all of it). */
    private fun screenSize(context: Context): Pair<Int, Int> {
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

    private fun openIntent(context: Context, key: String?): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            key?.let {
                putExtra(MainActivity.EXTRA_OPEN_WALLPAPER_KEY, it)
                putExtra(MainActivity.EXTRA_OPEN_SOURCE, MainActivity.SOURCE_WIDGET)
            }
        }
        return PendingIntent.getActivity(context, REQUEST_OPEN, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    private fun setIntent(context: Context): PendingIntent {
        val intent = Intent(context, DailyWallpaperWidget::class.java).setAction(DailyWallpaperWidget.ACTION_SET)
        return PendingIntent.getBroadcast(context, REQUEST_SET, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE)
    }

    /** Redraws just after the next local midnight, when the day's pick changes. */
    private fun scheduleMidnight(context: Context) {
        val now = LocalDateTime.now()
        val delay = Duration.between(now, now.toLocalDate().plusDays(1).atStartOfDay().plusMinutes(1))
        val request = OneTimeWorkRequestBuilder<DailyWidgetWorker>()
            .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
            .setInputData(workDataOf(KEY_ACTION to ACTION_REFRESH))
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(MIDNIGHT_WORK, ExistingWorkPolicy.REPLACE, request)
    }

    companion object {
        const val MIDNIGHT_WORK = "daily_widget_midnight"
        private const val REFRESH_WORK = "daily_widget_refresh"
        private const val SET_WORK = "daily_widget_set"
        private const val KEY_ACTION = "action"
        private const val ACTION_REFRESH = "refresh"
        private const val ACTION_SET = "set"
        private const val THUMB_PX = 720
        private const val PREFS = "daily_widget"
        private const val KEY_SHOWN = "shown_key"
        private const val REQUEST_OPEN = 1
        private const val REQUEST_SET = 2

        fun refresh(context: Context) {
            val request = OneTimeWorkRequestBuilder<DailyWidgetWorker>()
                .setInputData(workDataOf(KEY_ACTION to ACTION_REFRESH))
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(REFRESH_WORK, ExistingWorkPolicy.REPLACE, request)
        }

        /**
         * Redraws widgets that don't show [todaysKey] yet (added before the feed was cached, or
         * the app was opened before the midnight refresh ran).
         */
        fun refreshIfStale(context: Context, todaysKey: String?) {
            if (todaysKey == null || DailyWallpaperWidget.ids(context).isEmpty()) return
            val shown = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString(KEY_SHOWN, null)
            if (shown != todaysKey) refresh(context)
        }

        fun setWallpaper(context: Context) {
            val request = OneTimeWorkRequestBuilder<DailyWidgetWorker>()
                .setInputData(workDataOf(KEY_ACTION to ACTION_SET))
                .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
                .build()
            WorkManager.getInstance(context).enqueueUniqueWork(SET_WORK, ExistingWorkPolicy.KEEP, request)
        }
    }
}
