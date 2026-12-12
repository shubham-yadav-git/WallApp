package com.sky.wallapp

import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.Duration
import java.time.LocalDateTime

class DailyNotificationTest {

    @Test
    fun beforeNineWaitsUntilNineToday() {
        val now = LocalDateTime.of(2026, 12, 13, 7, 30)
        assertEquals(Duration.ofMinutes(90), DailyNotification.delayUntilNext(now))
    }

    @Test
    fun atOrAfterNineWaitsUntilNineTomorrow() {
        assertEquals(Duration.ofHours(24), DailyNotification.delayUntilNext(LocalDateTime.of(2026, 12, 13, 9, 0)))
        assertEquals(Duration.ofHours(15), DailyNotification.delayUntilNext(LocalDateTime.of(2026, 12, 13, 18, 0)))
    }

    @Test
    fun crossesMonthAndYearEnds() {
        val now = LocalDateTime.of(2026, 12, 31, 23, 0)
        assertEquals(Duration.ofHours(10), DailyNotification.delayUntilNext(now))
    }
}
