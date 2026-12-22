package com.sky.wallapp

import android.content.Context
import androidx.core.content.edit
import androidx.work.BackoffPolicy
import androidx.work.Constraints
import androidx.work.ExistingWorkPolicy
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf
import java.time.Duration
import java.time.LocalDateTime
import java.util.concurrent.TimeUnit

/** Settings, rotation and scheduling of the auto wallpaper; [DailyWallpaperWorker] does the work. */
object AutoWallpaperManager {

    /** Which screens the auto wallpaper changes. */
    enum class Target { HOME, LOCK, BOTH }

    data class Settings(
        val source: AutoSource = AutoSource.FAVORITES,
        val target: Target = Target.HOME,
        /** Light wallpapers by day, dark ones by night: changes twice a day. */
        val dayNight: Boolean = false
    )

    private const val PREFS_NAME = "auto_wallpaper_prefs"
    private const val KEY_ENABLED = "enabled"
    private const val KEY_LAST_KEY = "last_wallpaper_key"
    private const val WORK_NAME = "daily_auto_wallpaper"
    private const val RUN_NOW_WORK_NAME = "daily_auto_wallpaper_run_now"
    private const val KEY_SOURCE = "source"
    private const val KEY_TARGET = "target"
    private const val KEY_DAY_NIGHT = "day_night"
    private const val KEY_RECENT = "recent_keys"
    private const val KEY_OFFERED = "offered"
    private const val RECENT_MAX = 40
    internal const val INPUT_FORCE = "force"
    /** How many wallpapers one run may go through when images turn out to be gone. */
    private const val MAX_KEYS_PER_RUN = 5

    fun isEnabled(context: Context): Boolean {
        return prefs(context).getBoolean(KEY_ENABLED, false)
    }

    fun settings(context: Context): Settings {
        val prefs = prefs(context)
        val defaults = Settings()
        return Settings(
            source = enumOr(prefs.getString(KEY_SOURCE, null), defaults.source),
            target = enumOr(prefs.getString(KEY_TARGET, null), defaults.target),
            dayNight = prefs.getBoolean(KEY_DAY_NIGHT, defaults.dayNight)
        )
    }

    private inline fun <reified T : Enum<T>> enumOr(name: String?, default: T): T =
        enumValues<T>().firstOrNull { it.name == name } ?: default

    /** Turns it on with [settings] (or applies changed ones) and sets a first wallpaper right away. */
    fun enable(context: Context, settings: Settings) {
        prefs(context).edit {
            putBoolean(KEY_ENABLED, true)
            putString(KEY_SOURCE, settings.source.name)
            putString(KEY_TARGET, settings.target.name)
            putBoolean(KEY_DAY_NIGHT, settings.dayNight)
        }
        schedule(context, ExistingPeriodicWorkPolicy.CANCEL_AND_REENQUEUE)
        runNow(context)
    }

    /** True once: after the visitor first sets a wallpaper by hand (and auto wallpaper is off). */
    fun shouldOffer(context: Context): Boolean {
        val prefs = prefs(context)
        if (isEnabled(context) || prefs.getBoolean(KEY_OFFERED, false)) return false
        prefs.edit { putBoolean(KEY_OFFERED, true) }
        return true
    }

    fun disable(context: Context) {
        prefs(context).edit { putBoolean(KEY_ENABLED, false) }
        WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
    }

    fun ensureScheduledIfEnabled(context: Context) {
        if (isEnabled(context)) {
            schedule(context, ExistingPeriodicWorkPolicy.KEEP)
        }
    }

    /** Sets the next wallpaper now, also when auto wallpaper is off (the Quick Settings tile). */
    fun runNow(context: Context) {
        val request = OneTimeWorkRequestBuilder<DailyWallpaperWorker>()
            .setConstraints(defaultConstraints())
            .setInputData(workDataOf(INPUT_FORCE to true))
            .setBackoffCriteria(BackoffPolicy.LINEAR, 15, TimeUnit.MINUTES)
            .build()

        WorkManager.getInstance(context).enqueueUniqueWork(
            RUN_NOW_WORK_NAME,
            ExistingWorkPolicy.REPLACE,
            request
        )
    }

    /** Wallpapers to try on this run, best first, and the source they really came from. */
    suspend fun candidates(context: Context, now: LocalDateTime = LocalDateTime.now()): Pair<AutoSource, List<Wallpaper>> {
        val settings = settings(context)
        val favorites = SavedRepository.state.value.favorites.map { it.key }
        val interests = Interests.selected(context)
        val night = if (settings.dayNight) AutoWallpaperPicker.isNight(now.hour) else null
        val source = AutoWallpaperPicker.effectiveSource(settings.source, favorites.isNotEmpty(), interests.isNotEmpty())
        if (source == AutoSource.FAVORITES) {
            val matching = AutoWallpaperPicker.matchTime(favorites, night) { it.substringBeforeLast('/') }
            // The last one applied may be from the other half of the day: step on from there
            val order = rotation(favorites, prefs(context).getString(KEY_LAST_KEY, null)).filter { it in matching.toSet() }
            return source to order.take(MAX_KEYS_PER_RUN).map { key ->
                WallpaperRepository.lookup(context, key) ?: missing(key)
            }
        }
        val picks = AutoWallpaperPicker.discover(
            records = WallpaperRepository.records(context),
            interests = if (source == AutoSource.INTERESTS) interests else emptySet(),
            night = night,
            recent = recentKeys(context),
            date = now.toLocalDate()
        )
        return source to picks.take(MAX_KEYS_PER_RUN)
    }

    /** Stands in for a favourite that's no longer in the catalogue; it has no image, so it's skipped. */
    private fun missing(key: String): Wallpaper {
        val (category, id) = Wallpaper.splitKey(key) ?: ("" to key)
        return Wallpaper(id, category, category, null, null, null, null)
    }

    private fun recentKeys(context: Context): List<String> =
        prefs(context).getString(KEY_RECENT, null).orEmpty().split('\n').filter { it.isNotEmpty() }

    /** [keys] in the order they come up after [last]; from the first when [last] is unknown or removed. */
    internal fun rotation(keys: List<String>, last: String?): List<String> {
        if (keys.isEmpty()) return emptyList()
        val start = (keys.indexOf(last) + 1) % keys.size
        return keys.drop(start) + keys.take(start)
    }

    /** Moves the rotation past [key], whether it was applied or had to be skipped. */
    fun markApplied(context: Context, key: String) {
        val recent = (listOf(key) + recentKeys(context)).distinct().take(RECENT_MAX)
        prefs(context).edit {
            putString(KEY_RECENT, recent.joinToString("\n"))
            // Only favourites take part in the rotation; anything else would restart it
            if (SavedRepository.state.value.favorites.any { it.key == key }) putString(KEY_LAST_KEY, key)
        }
    }

    /** Once a day, or at [AutoWallpaperPicker.DAY_START] and [AutoWallpaperPicker.NIGHT_START]. */
    private fun schedule(context: Context, policy: ExistingPeriodicWorkPolicy) {
        val dayNight = settings(context).dayNight
        val delay = if (dayNight) delayUntilSwitch(LocalDateTime.now()) else Duration.ofDays(1)
        val request = PeriodicWorkRequestBuilder<DailyWallpaperWorker>(if (dayNight) 12L else 24L, TimeUnit.HOURS)
            .setInitialDelay(delay.toMillis(), TimeUnit.MILLISECONDS)
            .setConstraints(defaultConstraints())
            .setBackoffCriteria(BackoffPolicy.LINEAR, 30, TimeUnit.MINUTES)
            .build()

        WorkManager.getInstance(context).enqueueUniquePeriodicWork(WORK_NAME, policy, request)
    }

    /** Time from [now] until it next turns day or night. */
    internal fun delayUntilSwitch(now: LocalDateTime): Duration {
        val today = now.toLocalDate()
        val next = listOf(
            today.atTime(AutoWallpaperPicker.DAY_START, 0),
            today.atTime(AutoWallpaperPicker.NIGHT_START, 0),
            today.plusDays(1).atTime(AutoWallpaperPicker.DAY_START, 0)
        ).first { it.isAfter(now) }
        return Duration.between(now, next)
    }

    private fun defaultConstraints(): Constraints {
        return Constraints.Builder()
            .setRequiredNetworkType(NetworkType.CONNECTED)
            .build()
    }

    private fun prefs(context: Context) =
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
}

