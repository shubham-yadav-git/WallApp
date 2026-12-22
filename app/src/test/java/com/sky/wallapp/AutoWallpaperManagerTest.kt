package com.sky.wallapp

import com.bumptech.glide.load.HttpException
import java.io.IOException
import java.util.concurrent.ExecutionException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

class AutoWallpaperManagerTest {

    private val keys = listOf("a/1", "b/2", "c/3")

    @Test fun `rotation walks through every favourite and wraps round`() {
        var last: String? = null
        val applied = (1..4).map { AutoWallpaperManager.rotation(keys, last).first().also { last = it } }
        assertEquals(listOf("a/1", "b/2", "c/3", "a/1"), applied)
    }

    @Test fun `rotation lists the others after the next one, each once`() {
        assertEquals(listOf("c/3", "a/1", "b/2"), AutoWallpaperManager.rotation(keys, "b/2"))
        assertEquals(listOf("a/1"), AutoWallpaperManager.rotation(listOf("a/1"), "a/1"))
    }

    @Test fun `unknown last key starts from the newest`() {
        assertEquals("a/1", AutoWallpaperManager.rotation(listOf("a/1", "b/2"), "gone/9").first())
        assertTrue(AutoWallpaperManager.rotation(emptyList(), "a/1").isEmpty())
    }

    @Test fun `only a missing image is skipped without retrying`() {
        assertTrue(DailyWallpaperWorker.isImageGone(HttpException(404)))
        assertTrue(DailyWallpaperWorker.isImageGone(HttpException(410)))
        assertFalse(DailyWallpaperWorker.isImageGone(HttpException(503)))
        assertFalse(DailyWallpaperWorker.isImageGone(IOException("offline")))
    }

    @Test fun `root cause is unwrapped`() {
        val cause = IOException("offline")
        assertSame(cause, DailyWallpaperWorker.rootCause(ExecutionException(cause)))
        assertSame(cause, DailyWallpaperWorker.rootCause(cause))
    }
}
