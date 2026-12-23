package com.sky.wallapp

import android.app.WallpaperManager
import android.content.Context
import android.graphics.Bitmap
import android.util.Log
import androidx.work.CoroutineWorker
import androidx.work.WorkerParameters
import com.bumptech.glide.Glide
import com.bumptech.glide.load.HttpException
import com.bumptech.glide.load.engine.GlideException
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy
import com.google.firebase.analytics.FirebaseAnalytics
import java.util.concurrent.ExecutionException
import java.util.concurrent.TimeUnit
import kotlin.coroutines.cancellation.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/**
 * Sets the next auto wallpaper: from favourites, interests or what's popular, on the screens the
 * visitor chose ([AutoWallpaperManager.Settings]). Also run once by "Change wallpaper now".
 *
 * A wallpaper whose image is gone is skipped at once and the next one is tried. Anything else
 * (offline, timeout) is retried later; after the last attempt the rotation moves on, so one bad
 * image can't block it for good. `auto_wallpaper_failed` is logged once per run, when it gives up.
 */
class DailyWallpaperWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    private val analyticsTracker = AnalyticsTracker(FirebaseAnalytics.getInstance(appContext))

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val context = applicationContext
        val forced = inputData.getBoolean(AutoWallpaperManager.INPUT_FORCE, false)
        if (!forced && !AutoWallpaperManager.isEnabled(context)) return@withContext Result.success()

        val wallpaperManager = WallpaperManager.getInstance(context)
        if (!wallpaperManager.isWallpaperSupported || !wallpaperManager.isSetWallpaperAllowed) {
            skipped("not_allowed")
            return@withContext Result.success()
        }

        SavedRepository.init(context)
        val (source, images) = AutoWallpaperManager.candidates(context)
        if (images.isEmpty()) {
            skipped("nothing_to_show") // the catalogue hasn't been downloaded yet
            return@withContext Result.success()
        }

        val flag = when (AutoWallpaperManager.settings(context).target) {
            AutoWallpaperManager.Target.HOME -> WallpaperManager.FLAG_SYSTEM
            AutoWallpaperManager.Target.LOCK -> WallpaperManager.FLAG_LOCK
            AutoWallpaperManager.Target.BOTH -> null
        }
        for (image in images) {
            val key = image.key
            try {
                val url = ImageUrls.originalUrl(image)
                if (url == null) {
                    AutoWallpaperManager.markApplied(context, key)
                    skipped("missing_image")
                    continue
                }
                val bitmap = loadBitmap(context, url)
                WallpaperApplier.applyFilled(context, bitmap, flag)
                AutoWallpaperManager.markApplied(context, key)
                analyticsTracker.logEvent("auto_wallpaper_applied", mapOf("item_id" to key, "source" to source.name.lowercase(), "trigger" to if (forced) "now" else "schedule"))
                return@withContext Result.success()
            } catch (e: CancellationException) {
                throw e // stopped by the system or turned off: not a failure
            } catch (e: Exception) {
                val cause = rootCause(e)
                Log.w(TAG, "Couldn't apply $key (attempt $runAttemptCount)", e)
                if (isImageGone(cause)) {
                    AutoWallpaperManager.markApplied(context, key)
                    skipped("image_gone")
                    continue
                }
                if (runAttemptCount < MAX_RETRIES) return@withContext Result.retry()

                AutoWallpaperManager.markApplied(context, key)
                analyticsTracker.logEvent(
                    "auto_wallpaper_failed",
                    mapOf("item_id" to key, "error" to "${cause.javaClass.simpleName}: ${cause.message}")
                )
                return@withContext Result.failure()
            }
        }
        Result.success() // everything tried was gone; the next run carries on after them
    }

    private fun loadBitmap(context: Context, url: String): Bitmap {
        val (screenW, screenH) = WallpaperApplier.screenSize(context)
        return Glide.with(context)
            .asBitmap()
            .load(url)
            .downsample(DownsampleStrategy.CENTER_OUTSIDE)
            .submit(screenW, screenH)
            .get(LOAD_TIMEOUT_S, TimeUnit.SECONDS)
    }

    private fun skipped(reason: String) =
        analyticsTracker.logEvent("auto_wallpaper_skipped", mapOf("reason" to reason))

    internal companion object {
        private const val TAG = "DailyWallpaperWorker"
        private const val MAX_RETRIES = 3
        private const val LOAD_TIMEOUT_S = 90L

        /** What actually went wrong: Glide wraps it in "Failed to load resource". */
        fun rootCause(error: Throwable): Throwable {
            val inner = if (error is ExecutionException) error.cause ?: error else error
            return (inner as? GlideException)?.rootCauses?.firstOrNull() ?: inner
        }

        /** The server says the image doesn't exist, so trying again won't help. */
        fun isImageGone(cause: Throwable): Boolean =
            cause is HttpException && (cause.statusCode == 404 || cause.statusCode == 410)
    }
}
