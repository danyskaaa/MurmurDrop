package com.example.voiceflow.ui.settings

import androidx.compose.animation.core.animateIntAsState
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.runtime.remember
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import com.example.voiceflow.ui.drop.dropPress
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.RadioButtonChecked
import androidx.compose.material.icons.outlined.TextFields
import androidx.compose.material.icons.rounded.Check
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import com.example.voiceflow.ui.drop.Drop
import com.example.voiceflow.ui.drop.dropRipple
import com.example.voiceflow.ui.drop.LiquidMorph
import com.example.voiceflow.ui.drop.LiquidReveal
import com.example.voiceflow.ui.drop.DropIcon
import com.example.voiceflow.ui.drop.DropSlider
import com.example.voiceflow.ui.drop.DropText
import com.example.voiceflow.ui.drop.TeardropShape
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin

/** Preset accents for the overlay button and visualizer; null = follow the app theme. */
private val AccentPresets: List<Pair<String, Int?>> = listOf(
    "Theme" to null,
    "Violet" to 0xFF8B7CF6.toInt(),
    "Blue" to 0xFF3D7BFF.toInt(),
    "Cyan" to 0xFF22C3EE.toInt(),
    "Teal" to 0xFF14B8A6.toInt(),
    "Green" to 0xFF22C55E.toInt(),
    "Amber" to 0xFFF59E0B.toInt(),
    "Coral" to 0xFFFF6B6B.toInt(),
    "Pink" to 0xFFEC4899.toInt(),
)

/** Overlay & visualizer: how the bubble adapts, and its accent color (with a live preview). */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun OverlayGroup(selected: Int?, onSelect: (Int?) -> Unit) {
    val themeColor = Drop.colors.accent
    val selectedName = AccentPresets.firstOrNull { it.second == selected }?.first ?: "Custom"
    val accent = selected?.let { Color(it) } ?: themeColor

    val shownAccent by animateColorAsState(accent, tween(320), label = "accent")

    SettingsGroup(title = "Overlay & visualizer") {
        item {
            SettingsRow(
                icon = Icons.Outlined.RadioButtonChecked,
                title = "Adaptive button",
                subtitle = "Mic in text fields, a small dot elsewhere",
            )
        }
        item {
            var expanded by rememberSaveable { mutableStateOf(false) }
            ExpandableRow(
                icon = Icons.Outlined.Palette,
                title = "Accent color",
                subtitle = "$selectedName · mic button and visualizer",
                expanded = expanded,
                onExpandedChange = { expanded = it },
                trailingExtra = { Box(Modifier.size(22.dp).background(shownAccent, TeardropShape)) },
            ) {
                DotPreview(shownAccent, Modifier.fillMaxWidth().height(32.dp))
                Spacer(Modifier.height(4.dp))
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    AccentPresets.forEach { (name, argb) ->
                        val color = argb?.let { Color(it) } ?: themeColor
                        val isSelected = argb == selected
                        // The chosen color settles from a circle into a drop.
                        val corner by animateIntAsState(if (isSelected) 20 else 50, spring(dampingRatio = 0.42f, stiffness = 260f), label = "swatch")
                        val rim by animateDpAsState(if (isSelected) 3.dp else 0.dp, tween(220), label = "rim")
                        val press = remember { MutableInteractionSource() }
                        val shape = RoundedCornerShape(50, corner.coerceIn(0, 50), 50, 50)
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .dropRipple(isSelected, color)
                                .dropPress(press, pressedScale = 0.9f)
                                .clip(shape)
                                .background(color)
                                .border(
                                    width = rim,
                                    color = if (rim > 0.dp) Drop.colors.ink else Color.Transparent,
                                    shape = shape,
                                )
                                .semantics { contentDescription = name }
                                .selectable(isSelected, press, LocalIndication.current, role = Role.RadioButton, onClick = { onSelect(argb) }),
                            contentAlignment = Alignment.Center,
                        ) {
                            val tint = if (color.luminance() > 0.55f) Color.Black else Color.White
                            LiquidMorph(isSelected) { chosen ->
                                Box(Modifier.size(24.dp), contentAlignment = Alignment.Center) {
                                    when {
                                        chosen -> DropIcon(Icons.Rounded.Check, contentDescription = null, tint = tint)
                                        argb == null -> DropIcon(Icons.Outlined.Palette, contentDescription = null, tint = tint, modifier = Modifier.size(18.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Static, crisp dot-matrix sample in the chosen accent (mirrors the overlay's look). */
@Composable
private fun DotPreview(accent: Color, modifier: Modifier) {
    Canvas(modifier) {
        val pitch = 5.dp.toPx()
        val radius = 1.7.dp.toPx()
        val columns = (size.width / pitch).toInt().coerceAtLeast(1)
        val halfRows = ((size.height / 2f) / pitch).toInt().coerceAtLeast(1)
        val mid = size.height / 2f
        val xStart = (size.width - (columns - 1) * pitch) / 2f
        for (c in 0 until columns) {
            val nx = c / (columns - 1f).coerceAtLeast(1f)
            val taper = sin(PI.toFloat() * nx)
            val wave = 0.35f + 0.65f * abs(sin(nx * 9f) * sin(nx * 3.3f + 0.7f))
            val reach = (taper * wave * halfRows).toInt()
            val x = xStart + c * pitch
            for (j in 0..reach) {
                val alpha = 1f - 0.5f * (j / halfRows.toFloat())
                drawCircle(accent, radius, Offset(x, mid - j * pitch), alpha = alpha)
                if (j > 0) drawCircle(accent, radius, Offset(x, mid + j * pitch), alpha = alpha)
            }
        }
    }
}

/** Loud-voice CAPS toggle and, when on, its sensitivity slider. Used inside a [SettingsGroup]. */
@Composable
internal fun LoudCapsRows(
    enabled: Boolean,
    onEnabledChange: (Boolean) -> Unit,
    sensitivity: Float,
    onSensitivityChange: (Float) -> Unit,
) {
    SwitchRow(
        icon = Icons.Outlined.TextFields,
        title = "Loud words in CAPS",
        subtitle = "Words you say noticeably louder are written in ALL CAPS",
        checked = enabled,
        onCheckedChange = onEnabledChange,
    )
    LiquidReveal(enabled) {
        Column(Modifier.fillMaxWidth().padding(start = RowTextInset, end = RowPadding, bottom = 12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                DropText("Sensitivity", style = Drop.type.label, modifier = Modifier.weight(1f))
                DropText(
                    "${(sensitivity * 100).toInt()}%",
                    style = Drop.type.label,
                    color = Drop.colors.accent,
                )
            }
            DropSlider(sensitivity, onSensitivityChange, label = "Sensitivity")
            Row(Modifier.fillMaxWidth()) {
                DropText("Only shouting", style = Drop.type.tiny, color = Drop.colors.inkSoft)
                Spacer(Modifier.weight(1f))
                DropText("Any emphasis", style = Drop.type.tiny, color = Drop.colors.inkSoft)
            }
        }
    }
}
