package com.moodify.app.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.DayOfWeek
import java.time.ZoneOffset
import java.time.ZonedDateTime

class WeeklyRecapTest {
    private val utc = ZoneOffset.UTC
    // Sunday 6 December 2026, noon UTC.
    private val now = ZonedDateTime.of(2026, 12, 6, 12, 0, 0, 0, utc).toInstant().toEpochMilli()
    private val day = 24 * 60 * 60 * 1000L

    private fun t(id: String, artist: String, seconds: Int = 240) = Track(id = id, title = id, artist = artist, durationSeconds = seconds)

    @Test
    fun countsOnlyTheLastSevenDays() {
        val entries = listOf(
            t("a", "Arijit Singh") to now - 1 * day,
            t("a", "Arijit Singh") to now - 2 * day,
            t("b", "Arijit Singh, Shilpa Rao") to now - 2 * day,
            t("c", "Diljit Dosanjh") to now - 3 * day,
            t("d", "AP Dhillon") to now - 6 * day,
            t("old", "Nobody") to now - 8 * day,
        )
        val recap = WeeklyRecap.build(entries, now, utc)
        assertEquals(5, recap.plays)
        assertEquals(4, recap.songs)
        assertEquals(20, recap.minutes) // 5 plays × 4 minutes
        assertEquals("a", recap.topSongs.first().first.id)
        assertEquals(2, recap.topSongs.first().second)
        assertEquals("Arijit Singh" to 3, recap.topArtists.first())
        assertEquals(4, recap.activeDays)
        assertEquals(DayOfWeek.FRIDAY, recap.busiestDay) // two plays on 4 December
        assertTrue(recap.isWorthShowing)
    }

    @Test
    fun comparesWithTheWeekBefore() {
        val thisWeek = (1..6).map { t("s$it", "A", 300) to now - it * day / 2 }
        val lastWeek = (1..3).map { t("p$it", "A", 300) to now - 8 * day - it * day / 2 }
        val recap = WeeklyRecap.build(thisWeek + lastWeek, now, utc)
        assertEquals(30, recap.minutes)
        assertEquals(100, recap.changePercent) // 30 minutes against 15
        assertNull(WeeklyRecap.build(thisWeek, now, utc).changePercent)
    }

    @Test
    fun aQuietWeekIsNotWorthAShareCard() {
        val recap = WeeklyRecap.build(listOf(t("a", "A") to now - day, t("b", "B", 0) to now - day), now, utc)
        assertFalse(recap.isWorthShowing)
        assertNull(recap.busiestDay)
        assertEquals(7, recap.minutes) // 4 min + an unknown length counted as 3
    }
}
