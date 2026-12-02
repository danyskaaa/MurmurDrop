package com.example.voiceflow.domain.stats

import kotlinx.serialization.Serializable
import java.time.LocalDate

/** One calendar day (local device time) of completed dictation sessions. */
@Serializable
data class DayUsage(
    val sessions: Int = 0,
    val words: Int = 0,
    val seconds: Long = 0,
)

/** Totals for a period. */
data class UsageTotals(val sessions: Int, val words: Int, val seconds: Long)

/** A day in the weekly breakdown, oldest first. */
data class DayPoint(val date: LocalDate, val usage: DayUsage)

enum class UsagePeriod { ALL_TIME, THIS_WEEK }

/**
 * Local usage history: daily buckets keyed by epoch day. Only completed sessions (transcribed and
 * delivered) are recorded; cancelled recordings never reach it. Pure logic, unit-tested.
 */
@Serializable
data class UsageHistory(val days: Map<Long, DayUsage> = emptyMap()) {

    fun record(day: LocalDate, words: Int, seconds: Long): UsageHistory {
        val key = day.toEpochDay()
        val old = days[key] ?: DayUsage()
        val new = DayUsage(
            sessions = old.sessions + 1,
            words = old.words + words.coerceAtLeast(0),
            seconds = old.seconds + seconds.coerceAtLeast(0),
        )
        return copy(days = days + (key to new))
    }

    /** All time, or the rolling 7 days ending today ("This week"). */
    fun totals(period: UsagePeriod, today: LocalDate): UsageTotals {
        val selected = when (period) {
            UsagePeriod.ALL_TIME -> days.values
            UsagePeriod.THIS_WEEK -> week(today).map { it.usage }
        }
        return UsageTotals(
            sessions = selected.sumOf { it.sessions },
            words = selected.sumOf { it.words },
            seconds = selected.sumOf { it.seconds },
        )
    }

    /** The last 7 days ending today, oldest first, with empty days included. */
    fun week(today: LocalDate): List<DayPoint> =
        (6 downTo 0).map { back ->
            val date = today.minusDays(back.toLong())
            DayPoint(date, days[date.toEpochDay()] ?: DayUsage())
        }

    /**
     * Consecutive active days ending today. If today has no session yet, a streak that ran through
     * yesterday still counts (it's only broken once a whole day passes without dictation).
     */
    fun currentStreak(today: LocalDate): Int {
        var day = today.toEpochDay()
        if (!isActive(day)) day -= 1
        var streak = 0
        while (isActive(day)) {
            streak++
            day--
        }
        return streak
    }

    /** Longest run of consecutive active days ever. */
    fun bestStreak(): Int {
        var best = 0
        var run = 0
        var previous: Long? = null
        for (day in days.filterValues { it.sessions > 0 }.keys.sorted()) {
            run = if (previous != null && day == previous + 1) run + 1 else 1
            best = maxOf(best, run)
            previous = day
        }
        return best
    }

    private fun isActive(epochDay: Long) = (days[epochDay]?.sessions ?: 0) > 0
}

object UsageFormat {
    private val wordPattern = Regex("""[\p{L}\p{N}]+(?:['’\-][\p{L}\p{N}]+)*""")

    /** Words in [text]: runs of letters/digits, keeping contractions and hyphenated words whole. */
    fun countWords(text: String): Int = wordPattern.findAll(text).count()

    /** `42s`, `4m 15s`, `1h 12m`. */
    fun duration(totalSeconds: Long): String {
        val s = totalSeconds.coerceAtLeast(0)
        val hours = s / 3600
        val minutes = (s % 3600) / 60
        val seconds = s % 60
        return when {
            hours > 0 -> if (minutes > 0) "${hours}h ${minutes}m" else "${hours}h"
            minutes > 0 -> if (seconds > 0) "${minutes}m ${seconds}s" else "${minutes}m"
            else -> "${seconds}s"
        }
    }

    /** `1,234` style grouping without depending on the device locale's digits. */
    fun count(n: Int): String = "%,d".format(java.util.Locale.US, n)
}
