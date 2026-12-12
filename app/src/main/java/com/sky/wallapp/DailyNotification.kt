package com.sky.wallapp

import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.graphics.Bitmap
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.edit
import androidx.work.CoroutineWorker
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.bumptech.glide.Glide
import com.bumptech.glide.load.resource.bitmap.DownsampleStrategy
import com.google.firebase.analytics.FirebaseAnalytics
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/**
 * Opt-in morning notification with [WallpaperOfTheDay] (off by default; You → Wallpaper of the
 * day). One WorkManager job a day, each scheduling the next for [HOUR]:00 local time.
 */
object DailyNotification {

    const val CHANNEL_ID = "daily_wallpaper"
    const val HOUR = 9
    private const val WORK = "daily_notification"
    private const val PREFS = "daily_notification"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_OFFERED = "offered"
    private const val NOTIFICATION_ID = 9001

    fun isEnabled(context: Context) = prefs(context).getBoolean(KEY_ENABLED, false)

    fun enable(context: Context) {
        prefs(context).edit { putBoolean(KEY_ENABLED, true) }
        scheduleNext(context)
    }

    fun disable(context: Context) {
        prefs(context).edit { putBoolean(KEY_ENABLED, false) }
        WorkManager.getInstance(context).cancelUniqueWork(WORK)
    }

    fun ensureScheduledIfEnabled(context: Context) {
        if (isEnabled(context)) scheduleNext(context, ExistingWorkPolicy.KEEP)
    }

    /** True once: the first time the visitor opens the Wallpaper of the Day (and it's off). */
    fun shouldOffer(context: Context): Boolean {
        val prefs = prefs(context)
        if (isEnabled(context) || prefs.getBoolean(KEY_OFFERED, false)) return false
        prefs.edit { putBoolean(KEY_OFFERED, true) }
        return true
    }

    /** Time from [now] until the next [hour]:00 (today if it's still before it, else tomorrow). */
    fun delayUntilNext(now: LocalDateTime, hour: Int = HOUR): Duration {
        val today = now.toLocalDate().atTime(LocalTime.of(hour, 0))
        val next = if (now.isBefore(today)) today else today.plusDays(1)
        return Duration.between(now, next)
    }

    fun createChannel(context: Context) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
        val channel = NotificationChannel(
            CHANNEL_ID,
            context.getString(R.string.wallpaper_of_the_day),
            NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = context.getString(R.string.daily_notification_channel_desc) }
        context.getSystemService(NotificationManager::class.java)?.createNotificationChannel(channel)
    }

    internal fun scheduleNext(context: Context, policy: ExistingWorkPolicy = ExistingWorkPolicy.REPLACE) {
        val request = OneTimeWorkRequestBuilder<DailyNotificationWorker>()
            .setInitialDelay(delayUntilNext(LocalDateTime.now()).toMillis(), TimeUnit.MILLISECONDS)
            .build()
        WorkManager.getInstance(context).enqueueUniqueWork(WORK, policy, request)
    }

    internal fun post(context: Context, image: Wallpaper, picture: Bitmap?) {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_OPEN_WALLPAPER_KEY, image.key)
            putExtra(MainActivity.EXTRA_OPEN_SOURCE, MainActivity.SOURCE_DAILY_NOTIFICATION)
        }
        val pending = PendingIntent.getActivity(
            context, NOTIFICATION_ID, intent, PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val builder = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_notification)
            .setContentTitle(context.getString(R.string.wallpaper_of_the_day))
            .setContentText(image.displayTitle)
            .setContentIntent(pending)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
        if (picture != null) {
            builder.setLargeIcon(picture)
                .setStyle(NotificationCompat.BigPictureStyle().bigPicture(picture).bigLargeIcon(null as Bitmap?))
        }
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, builder.build())
        } catch (_: SecurityException) {
            // Notification permission revoked since it was turned on: nothing to show
        }
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}

/** Posts today's wallpaper (if still enabled), then schedules tomorrow's. */
class DailyNotificationWorker(appContext: Context, params: WorkerParameters) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val context = applicationContext
        if (!DailyNotification.isEnabled(context)) return Result.success()
        val image = WallpaperOfTheDay.pick(WallpaperRepository.records(context), LocalDate.now())
        if (image != null) {
            val picture = runCatching {
                Glide.with(context).asBitmap().load(ImageUrls.largeUrl(image))
                    .downsample(DownsampleStrategy.CENTER_OUTSIDE)
                    .submit(PICTURE_PX, PICTURE_PX / 2)
                    .get()
            }.getOrNull()
            DailyNotification.post(context, image, picture)
            AnalyticsTracker(FirebaseAnalytics.getInstance(context))
                .logEvent("daily_notification_shown", mapOf("item_id" to image.key))
        }
        DailyNotification.scheduleNext(context)
        return Result.success()
    }

    private companion object {
        const val PICTURE_PX = 1024
    }
}
