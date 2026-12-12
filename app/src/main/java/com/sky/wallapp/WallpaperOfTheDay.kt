package com.sky.wallapp

import java.time.LocalDate

/**
 * Wallpaper of the Day: the same pick for everyone on a given date, on the Home hero and the
 * home-screen widget, with no backend. Chosen from the most popular portrait wallpapers by
 * rendezvous hashing (lowest hash of date + key), so feed order and newly added images don't
 * change the day's pick.
 */
object WallpaperOfTheDay {

    /** How many of the most popular portrait wallpapers are in the running each day. */
    const val POOL_SIZE = 300

    fun pick(records: List<Wallpaper>, date: LocalDate): Wallpaper? {
        val pool = pool(records)
        if (pool.isEmpty()) return null
        val day = date.toString()
        return pool.minBy { hash("$day|${it.key}") }
    }

    /** Popular portrait wallpapers (scored ones first); everything portrait when none are scored. */
    internal fun pool(records: List<Wallpaper>): List<Wallpaper> {
        val portrait = records.filter { it.mainUrl != null && (it.width <= 0 || it.height <= 0 || it.height > it.width) }
        val scored = portrait.filter { it.score > 0 }
        val source = scored.ifEmpty { portrait }
        return source.sortedWith(compareByDescending<Wallpaper> { it.score }.thenBy { it.key }).take(POOL_SIZE)
    }

    /**
     * 64-bit FNV-1a, then a SplitMix64 finaliser so dates and keys that differ only in their last
     * characters still land far apart. Stable across runs and devices.
     */
    internal fun hash(text: String): Long {
        var h = -0x340d631b7bdddcdbL
        for (c in text) {
            h = h xor c.code.toLong()
            h *= 0x100000001b3L
        }
        h = (h xor (h ushr 30)) * -0x40a7b892e31b1a47L
        h = (h xor (h ushr 27)) * -0x6b2fb644ecceee15L
        return h xor (h ushr 31)
    }
}
