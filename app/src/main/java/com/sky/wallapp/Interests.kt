package com.sky.wallapp

import android.content.Context
import androidx.core.content.edit

/**
 * Categories the visitor picked on the one-time Home card ("Pick a few favourites"). Home's
 * All feed then leans toward them ([mix]); nothing is filtered out. Local to this device.
 */
object Interests {

    private const val PREFS = "interests"
    private const val KEY_SELECTED = "selected"
    private const val KEY_ANSWERED = "answered"

    /** Of every [RATIO] + 1 pins on Home, [RATIO] come from picked categories while they last. */
    const val RATIO = 2

    fun selected(context: Context): Set<String> =
        prefs(context).getStringSet(KEY_SELECTED, null).orEmpty().toSet()

    /** True until the visitor saves or skips the card (and again after [askAgain]). */
    fun shouldAsk(context: Context): Boolean = !prefs(context).getBoolean(KEY_ANSWERED, false)

    fun save(context: Context, categories: Set<String>) = prefs(context).edit {
        putStringSet(KEY_SELECTED, categories.toSet())
        putBoolean(KEY_ANSWERED, true)
    }

    fun skip(context: Context) = prefs(context).edit { putBoolean(KEY_ANSWERED, true) }

    /** Shows the card again (from You → Your interests), with the current picks preselected. */
    fun askAgain(context: Context) = prefs(context).edit { putBoolean(KEY_ANSWERED, false) }

    /**
     * Interleaves [feed]: [RATIO] wallpapers from [preferred] categories, then one from the rest,
     * keeping each group's own order. When either group runs out the other continues alone.
     */
    fun mix(feed: List<Wallpaper>, preferred: Set<String>): List<Wallpaper> {
        if (preferred.isEmpty()) return feed
        val (liked, others) = feed.partition { it.category in preferred }
        if (liked.isEmpty() || others.isEmpty()) return feed
        val out = ArrayList<Wallpaper>(feed.size)
        var l = 0
        var o = 0
        while (l < liked.size || o < others.size) {
            repeat(RATIO) { if (l < liked.size) out += liked[l++] }
            if (o < others.size) out += others[o++]
        }
        return out
    }

    private fun prefs(context: Context) = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
}
