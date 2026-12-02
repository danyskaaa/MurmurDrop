package com.example.voiceflow.ui.settings

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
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
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import com.example.voiceflow.domain.stats.DayPoint
import com.example.voiceflow.domain.stats.UsageFormat
import com.example.voiceflow.domain.stats.UsageHistory
import com.example.voiceflow.domain.stats.UsagePeriod
import java.time.LocalDate
import java.time.format.TextStyle
import java.util.Locale

/**
 * Local usage statistics: words, recording time and streak, for All time or This week (the rolling
 * last 7 days, with a per-day breakdown). Everything is computed from on-device data.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun UsageCard(history: UsageHistory, modifier: Modifier = Modifier) {
    var period by rememberSaveable { mutableStateOf(UsagePeriod.ALL_TIME) }
    val today = remember(history) { LocalDate.now() } // refreshes after each new session
    val totals = history.totals(period, today)
    val streak = history.currentStreak(today)
    val best = history.bestStreak()

    Surface(shape = RoundedCornerShape(28.dp), color = cardColor(), modifier = modifier.fillMaxWidth()) {
        Column(Modifier.padding(start = 20.dp, end = 20.dp, top = 18.dp, bottom = 20.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Your dictation",
                    style = MaterialTheme.typography.titleMedium,
                    modifier = Modifier.weight(1f),
                )
                SingleChoiceSegmentedButtonRow {
                    UsagePeriod.entries.forEachIndexed { index, option ->
                        SegmentedButton(
                            selected = period == option,
                            onClick = { period = option },
                            shape = SegmentedButtonDefaults.itemShape(index, UsagePeriod.entries.size),
                            icon = {},
                            label = { Text(if (option == UsagePeriod.ALL_TIME) "All time" else "This week") },
                        )
                    }
                }
            }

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
                enter = expandVertically() + fadeIn(),
                exit = shrinkVertically() + fadeOut(),
            ) {
                WeekBars(history.week(today), today, Modifier.padding(top = 20.dp))
            }

            if (totals.sessions == 0) {
                Spacer(Modifier.height(12.dp))
                Text(
                    text = if (period == UsagePeriod.THIS_WEEK && history.days.isNotEmpty()) {
                        "No dictation in the last 7 days."
                    } else {
                        "Finish a dictation with ✓ to start counting. Stats stay on this phone."
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                )
            }
        }
    }
}

@Composable
private fun Metric(value: String, label: String, modifier: Modifier = Modifier) {
    Column(modifier.semantics(mergeDescendants = true) {}) {
        Text(
            value,
            style = MaterialTheme.typography.headlineSmall,
            fontWeight = FontWeight.SemiBold,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
        )
        Text(label, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1)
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
            val fraction by animateFloatAsState(point.usage.words / max.toFloat(), label = "bar")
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
                        point.usage.sessions == 0 -> MaterialTheme.colorScheme.surfaceVariant
                        isToday -> MaterialTheme.colorScheme.primary
                        else -> MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)
                    }
                    Box(
                        Modifier
                            .width(22.dp)
                            // Empty days keep a small stub so the week still reads as seven days.
                            .fillMaxHeight(if (point.usage.sessions == 0) 0.06f else 0.1f + 0.9f * fraction)
                            .background(barColor, RoundedCornerShape(8.dp)),
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    dayName.take(2),
                    style = MaterialTheme.typography.labelSmall,
                    color = if (isToday) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    fontWeight = if (isToday) FontWeight.SemiBold else FontWeight.Normal,
                )
            }
        }
    }
}
