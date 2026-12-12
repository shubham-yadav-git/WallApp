package com.sky.wallapp

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate

class WallpaperOfTheDayTest {

    private fun wallpaper(id: String, score: Int = 1, width: Int = 1000, height: Int = 1500) = Wallpaper(
        id = id, category = "nature", categoryName = "Nature", title = id, search = null,
        image = "https://images.pexels.com/photos/$id.jpeg", cloudinaryUrl = null,
        width = width, height = height, score = score
    )

    private val day = LocalDate.of(2026, 12, 12)
    private val records = (1..50).map { wallpaper("id$it", score = it) }

    @Test
    fun sameDayGivesTheSamePickWhateverTheOrder() {
        assertEquals(WallpaperOfTheDay.pick(records, day), WallpaperOfTheDay.pick(records.shuffled(), day))
    }

    @Test
    fun picksChangeFromDayToDay() {
        val picks = (0L until 30L).map { WallpaperOfTheDay.pick(records, day.plusDays(it))?.key }.toSet()
        assertTrue("only ${picks.size} distinct picks in 30 days", picks.size >= 15)
    }

    @Test
    fun newUnscoredWallpapersDontChangeTodaysPick() {
        val before = WallpaperOfTheDay.pick(records, day)
        val after = WallpaperOfTheDay.pick(records + wallpaper("brand-new", score = 0), day)
        assertEquals(before, after)
    }

    @Test
    fun landscapeWallpapersAreLeftOut() {
        val landscape = (1..10).map { wallpaper("wide$it", score = 1000, width = 3000, height = 2000) }
        val pick = WallpaperOfTheDay.pick(landscape + wallpaper("tall", score = 1), day)
        assertEquals("nature/tall", pick?.key)
    }

    @Test
    fun poolKeepsOnlyTheMostPopular() {
        val many = (1..1000).map { wallpaper("p$it", score = it) }
        val pool = WallpaperOfTheDay.pool(many)
        assertEquals(WallpaperOfTheDay.POOL_SIZE, pool.size)
        assertTrue(pool.all { it.score > 1000 - WallpaperOfTheDay.POOL_SIZE })
    }

    @Test
    fun unscoredFeedStillHasAPick() {
        assertEquals(true, WallpaperOfTheDay.pick((1..5).map { wallpaper("u$it", score = 0) }, day) != null)
    }

    @Test
    fun nothingToPickFromGivesNull() {
        assertNull(WallpaperOfTheDay.pick(emptyList(), day))
    }
}
