package com.sky.wallapp

import java.time.LocalDate

/** Which wallpapers the auto wallpaper chooses from. */
enum class AutoSource { FAVORITES, INTERESTS, POPULAR }

/** Chooses what the auto wallpaper sets next. Plain Kotlin so it runs in JVM tests. */
object AutoWallpaperPicker {

    /** Day & night: dark wallpapers are used from [NIGHT_START]:00 until [DAY_START]:00. */
    const val DAY_START = 7
    const val NIGHT_START = 19

    private val DARK_CATEGORIES = setOf("dark", "amoled", "black", "space", "city_night", "neon", "cyberpunk")

    fun isNight(hour: Int): Boolean = hour >= NIGHT_START || hour < DAY_START

    fun isDark(category: String): Boolean = category.lowercase() in DARK_CATEGORIES

    /** What [chosen] means right now: with nothing saved or no interests picked it's [AutoSource.POPULAR]. */
    fun effectiveSource(chosen: AutoSource, hasFavorites: Boolean, hasInterests: Boolean): AutoSource = when {
        chosen == AutoSource.FAVORITES && !hasFavorites -> AutoSource.POPULAR
        chosen == AutoSource.INTERESTS && !hasInterests -> AutoSource.POPULAR
        else -> chosen
    }

    /**
     * Keeps the dark (at [night]) or the light ones; everything when none match, so a wallpaper
     * is always found. [night] null: day & night is off.
     */
    fun <T> matchTime(items: List<T>, night: Boolean?, category: (T) -> String): List<T> {
        if (night == null) return items
        return items.filter { isDark(category(it)) == night }.ifEmpty { items }
    }

    /**
     * Popular portrait wallpapers, from [interests] only when given, in an order that changes with
     * [date] and leaves out [recent] ones (unless nothing else is left).
     */
    fun discover(
        records: List<Wallpaper>,
        interests: Set<String>,
        night: Boolean?,
        recent: Collection<String>,
        date: LocalDate
    ): List<Wallpaper> {
        val liked = if (interests.isEmpty()) records else records.filter { it.category in interests }.ifEmpty { records }
        val pool = WallpaperOfTheDay.pool(matchTime(liked, night) { it.category })
        val skip = recent.toSet()
        return pool.filter { it.key !in skip }.ifEmpty { pool }
            .sortedBy { WallpaperOfTheDay.hash("auto|$date|${it.key}") }
    }
}
