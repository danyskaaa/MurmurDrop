package com.example.voiceflow

import com.example.voiceflow.domain.stats.UsageFormat
import com.example.voiceflow.domain.stats.UsageHistory
import com.example.voiceflow.domain.stats.UsagePeriod
import kotlinx.serialization.json.Json
import org.junit.Assert.assertEquals
import org.junit.Test
import java.time.LocalDate

class UsageStatsTest {
    private val today = LocalDate.of(2026, 12, 3)

    private fun historyOn(vararg daysBack: Long) =
        daysBack.fold(UsageHistory()) { h, back -> h.record(today.minusDays(back), words = 10, seconds = 30) }

    @Test fun recordsIntoDailyBuckets() {
        val h = UsageHistory()
            .record(today, words = 12, seconds = 40)
            .record(today, words = 8, seconds = 20)
            .record(today.minusDays(1), words = 5, seconds = 10)
        val all = h.totals(UsagePeriod.ALL_TIME, today)
        assertEquals(3, all.sessions)
        assertEquals(25, all.words)
        assertEquals(70L, all.seconds)
        assertEquals(2, h.days.size)
    }

    @Test fun thisWeekIsTheRollingSevenDays() {
        val h = historyOn(0, 6, 7, 30)
        val week = h.totals(UsagePeriod.THIS_WEEK, today)
        assertEquals(2, week.sessions) // today and 6 days ago; 7 and 30 days ago are outside
        assertEquals(4, h.totals(UsagePeriod.ALL_TIME, today).sessions)
        val days = h.week(today)
        assertEquals(7, days.size)
        assertEquals(today.minusDays(6), days.first().date)
        assertEquals(today, days.last().date)
    }

    @Test fun currentStreakCountsConsecutiveDays() {
        assertEquals(3, historyOn(0, 1, 2, 4).currentStreak(today))
        // Nothing yet today: a streak through yesterday is still alive.
        assertEquals(2, historyOn(1, 2).currentStreak(today))
        // A whole day missed breaks it.
        assertEquals(0, historyOn(2, 3).currentStreak(today))
        assertEquals(0, UsageHistory().currentStreak(today))
    }

    @Test fun bestStreakIsTheLongestRun() {
        assertEquals(4, historyOn(0, 1, 10, 11, 12, 13, 20).bestStreak())
        assertEquals(0, UsageHistory().bestStreak())
    }

    @Test fun countsWords() {
        assertEquals(0, UsageFormat.countWords("  "))
        assertEquals(7, UsageFormat.countWords("Can we move the standup to 10?"))
        assertEquals(3, UsageFormat.countWords("I'm well-rested, TOMORROW!"))
        assertEquals(2, UsageFormat.countWords("Привет мир"))
    }

    @Test fun formatsDurations() {
        assertEquals("0s", UsageFormat.duration(0))
        assertEquals("42s", UsageFormat.duration(42))
        assertEquals("4m 15s", UsageFormat.duration(255))
        assertEquals("5m", UsageFormat.duration(300))
        assertEquals("1h 12m", UsageFormat.duration(4320))
        assertEquals("2h", UsageFormat.duration(7200))
    }

    @Test fun survivesJsonRoundTrip() {
        val h = historyOn(0, 1, 5)
        val json = Json.encodeToString(UsageHistory.serializer(), h)
        assertEquals(h, Json.decodeFromString(UsageHistory.serializer(), json))
    }
}
