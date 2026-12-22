package com.sky.wallapp

import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoWallpaperPickerTest {

    private val date = LocalDate.of(2026, 12, 23)

    private fun wallpaper(category: String, id: String) = Wallpaper(
        id = id, category = category, categoryName = category, title = id, search = null,
        image = "https://example.com/$id.jpg", cloudinaryUrl = null, width = 1000, height = 2000, score = 1
    )

    private val records = listOf("nature", "cars", "amoled", "space").flatMap { c -> (1..10).map { wallpaper(c, "$c$it") } }

    private fun discover(
        interests: Set<String> = emptySet(), night: Boolean? = null, recent: List<String> = emptyList(), on: LocalDate = date
    ) = AutoWallpaperPicker.discover(records, interests, night, recent, on)

    @Test fun `night runs from seven in the evening to seven in the morning`() {
        assertEquals((0..6) + (19..23), (0..23).filter(AutoWallpaperPicker::isNight))
    }

    @Test fun `nothing saved or picked falls back to popular`() {
        assertEquals(AutoSource.POPULAR, AutoWallpaperPicker.effectiveSource(AutoSource.FAVORITES, false, true))
        assertEquals(AutoSource.POPULAR, AutoWallpaperPicker.effectiveSource(AutoSource.INTERESTS, true, false))
        assertEquals(AutoSource.FAVORITES, AutoWallpaperPicker.effectiveSource(AutoSource.FAVORITES, true, false))
    }

    @Test fun `interests limit the choice`() {
        assertEquals(setOf("cars"), discover(interests = setOf("cars")).map { it.category }.toSet())
    }

    @Test fun `interests no longer in the catalogue still give wallpapers`() {
        assertEquals(records.size, discover(interests = setOf("removed")).size)
    }

    @Test fun `dark at night and light by day`() {
        assertEquals(setOf("amoled", "space"), discover(night = true).map { it.category }.toSet())
        assertEquals(setOf("nature", "cars"), discover(night = false).map { it.category }.toSet())
    }

    @Test fun `light interests are still used at night when nothing dark matches`() {
        assertEquals(setOf("nature"), discover(interests = setOf("nature"), night = true).map { it.category }.toSet())
    }

    @Test fun `recent ones are left out until nothing else is left`() {
        val first = discover().first().key
        assertFalse(discover(recent = listOf(first)).any { it.key == first })
        assertEquals(records.size, discover(recent = records.map { it.key }).size)
    }

    @Test fun `order is stable within a day and changes between days`() {
        assertEquals(discover(), discover())
        assertNotEquals(discover(), discover(on = date.plusDays(1)))
    }

    @Test fun `next switch is at seven, morning or evening`() {
        fun until(hour: Int, minute: Int = 0) = AutoWallpaperManager.delayUntilSwitch(date.atTime(hour, minute))
        assertEquals(Duration.ofHours(1), until(6))
        assertEquals(Duration.ofHours(12), until(7))
        assertEquals(Duration.ofMinutes(30), until(18, 30))
        assertEquals(Duration.ofHours(8), until(23))
        assertTrue(AutoWallpaperManager.delayUntilSwitch(LocalDateTime.of(2026, 12, 31, 19, 0)) == Duration.ofHours(12))
    }
}
