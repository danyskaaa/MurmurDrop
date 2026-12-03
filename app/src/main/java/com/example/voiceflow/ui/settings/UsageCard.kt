package com.example.voiceflow.ui.settings

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.voiceflow.domain.stats.DayPoint
import com.example.voiceflow.domain.stats.UsageFormat
import com.example.voiceflow.domain.stats.UsageHistory
import com.example.voiceflow.domain.stats.UsagePeriod
import com.example.voiceflow.ui.drop.Drop
import com.example.voiceflow.ui.drop.DropCard
import com.example.voiceflow.ui.drop.DropEnter
import com.example.voiceflow.ui.drop.DropExit
import com.example.voiceflow.ui.drop.DropSwitcher
import com.example.voiceflow.ui.drop.DropText
import com.example.voiceflow.ui.drop.settleSpring
import com.example.voiceflow.ui.drop.waterBrush
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * Local usage statistics: words, recording time and streak, for All time or This week (the rolling
 * last 7 days, with a per-day breakdown). Everything is computed from on-device data.
 */
@Composable
fun UsageCard(history: UsageHistory, modifier: Modifier = Modifier) {
    var period by rememberSaveable { mutableStateOf(UsagePeriod.ALL_TIME) }
    val today = remember(history) { LocalDate.now() } // refreshes after each new session
    val totals = history.totals(period, today)
    val streak = history.currentStreak(today)
    val best = history.bestStreak()

    DropCard(modifier) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 20.dp)) {
            DropText("Your dictation", style = Drop.type.heading)
            Spacer(Modifier.height(12.dp))
            DropSwitcher(
                options = UsagePeriod.entries.map { if (it == UsagePeriod.ALL_TIME) "All time" else "This week" },
                selected = UsagePeriod.entries.indexOf(period),
                onSelect = { period = UsagePeriod.entries[it] },
                modifier = Modifier.fillMaxWidth(),
            )

            Spacer(Modifier.height(18.dp))
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Metric(UsageFormat.count(totals.words), "words spoken", Modifier.weight(1f))
                Metric(UsageFormat.duration(totals.seconds), "recorded", Modifier.weight(1f))
                Metric(
                    value = if (streak == 1) "1 day" else "$streak days",
                    label = if (best > streak) "streak · best $best" else "streak",
                    modifier = Modifier.weight(1f),
                )
            }

            AnimatedVisibility(
                visible = period == UsagePeriod.THIS_WEEK,
                enter = DropEnter,
                exit = DropExit,
            ) {
                WeekBars(history.week(today), today, Modifier.padding(top = 20.dp))
            }

            if (totals.sessions == 0) {
                Spacer(Modifier.height(12.dp))
                DropText(
                    text = if (period == UsagePeriod.THIS_WEEK && history.days.isNotEmpty()) {
                        "No dictation in the last 7 days."
                    } else {
                        "Finish a dictation with ✓ to start counting. Stats stay on this phone."
                    },
                    style = Drop.type.note,
                    color = Drop.colors.inkSoft,
                )
            }
        }
    }
}

@Composable
private fun Metric(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        // A changed number drops into place.
        AnimatedContent(
            targetState = value,
            transitionSpec = {
                (fadeIn(tween(180)) + slideInVertically(settleSpring()) { -it / 3 }) togetherWith fadeOut(tween(90)) using
                    SizeTransform(clip = false)
            },
            label = "metric",
        ) { DropText(it, style = Drop.type.figure, maxLines = 1) }
        DropText(label, style = Drop.type.small, color = Drop.colors.inkSoft, maxLines = 1)
    }
}

/** Seven bars (oldest to today), height by words; today in the primary color. */
@Composable
private fun WeekBars(days: List<DayPoint>, today: LocalDate, modifier: Modifier = Modifier) {
    val max = days.maxOf { it.usage.words }.coerceAtLeast(1)
    Row(
        modifier
            .fillMaxWidth()
            .height(112.dp),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        days.forEach { point ->
            val isToday = point.date == today
            val fraction by animateFloatAsState(point.usage.words / max.toFloat(), settleSpring(), label = "bar")
            val dayName = point.date.dayOfWeek.getDisplayName(TextStyle.SHORT, Locale.getDefault())
            Column(
                Modifier
                    .weight(1f)
                    .fillMaxHeight()
                    .clearAndSetSemantics {
                        contentDescription = "$dayName: ${point.usage.words} words, ${UsageFormat.duration(point.usage.seconds)}"
                    },
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.BottomCenter) {
                    val barColor = when {
                        point.usage.sessions == 0 -> Drop.colors.mist
                        isToday -> Drop.colors.accent
                        else -> Drop.colors.accent.copy(alpha = 0.45f)
                    }
                    Box(
                        Modifier
                            .width(22.dp)
                            // Empty days keep a small stub so the week still reads as seven days.
                            .fillMaxHeight(if (point.usage.sessions == 0) 0.06f else (0.1f + 0.9f * fraction).coerceIn(0f, 1f))
                            // A column of water, lighter at its surface.
                            .background(waterBrush(barColor), CircleShape),
                    )
                }
                Spacer(Modifier.height(6.dp))
                DropText(
                    dayName.take(2),
                    style = Drop.type.tiny,
                    color = if (isToday) Drop.colors.accent else Drop.colors.inkSoft,
                    fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}
