package com.sky.wallapp

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WallpaperEffectsTest {

    private fun grey(level: Int) = (0xFF shl 24) or (level shl 16) or (level shl 8) or level
    private fun level(pixel: Int) = pixel and 0xFF

    @Test
    fun `slider ends map to none and full`() {
        assertEquals(0, WallpaperEffects.blurRadius(0))
        assertEquals(1, WallpaperEffects.blurRadius(1))
        assertEquals(6, WallpaperEffects.blurRadius(50))
        assertEquals(22, WallpaperEffects.blurRadius(100))
        assertEquals(1f, WallpaperEffects.brightness(0), 0f)
        assertEquals(0.25f, WallpaperEffects.brightness(100), 0.001f)
    }

    @Test
    fun `working copy keeps the shape and never grows`() {
        assertEquals(324 to 720, WallpaperEffects.workSize(1620, 3600))
        assertEquals(1280 to 720, WallpaperEffects.workSize(3840, 2160))
        assertEquals(300 to 400, WallpaperEffects.workSize(300, 400))
    }

    @Test
    fun `a flat colour stays the same and radius zero does nothing`() {
        val flat = IntArray(12 * 7) { grey(90) }
        BoxBlur.blur(flat, 12, 7, 20) // wider than the picture
        assertTrue(flat.all { it == grey(90) })

        val dots = IntArray(9) { grey(it * 20) }
        val same = dots.clone()
        BoxBlur.blur(same, 3, 3, 0)
        assertArrayEquals(dots, same)
    }

    @Test
    fun `a bright dot spreads evenly in every direction`() {
        val size = 21
        val pixels = IntArray(size * size) { grey(0) }
        val middle = size / 2
        pixels[middle * size + middle] = grey(255)
        BoxBlur.blur(pixels, size, size, 1)
        val centre = level(pixels[middle * size + middle])
        val right = level(pixels[middle * size + middle + 1])
        assertTrue(centre in 1..254)
        assertTrue(right in 1..centre)
        assertEquals(right, level(pixels[middle * size + middle - 1]))
        assertEquals(right.toFloat(), level(pixels[(middle + 1) * size + middle]).toFloat(), 1f) // rounding
        assertEquals(0, level(pixels[0]))
    }
}
