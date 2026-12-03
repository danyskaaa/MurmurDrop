package com.example.voiceflow.ui.drop

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.focusable
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsFocusedAsState
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.ProgressBarRangeInfo
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.progressBarRangeInfo
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.setProgress
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.VisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.example.voiceflow.ui.overlay.setLobed

@Composable
private fun inkOr(color: Color): Color = when {
    color != Color.Unspecified -> color
    LocalInk.current != Color.Unspecified -> LocalInk.current
    else -> Drop.colors.ink
}

@Composable
fun DropText(
    text: String,
    modifier: Modifier = Modifier,
    style: TextStyle = Drop.type.body,
    color: Color = Color.Unspecified,
    fontWeight: FontWeight? = null,
    textAlign: TextAlign = TextAlign.Unspecified,
    maxLines: Int = Int.MAX_VALUE,
    overflow: TextOverflow = TextOverflow.Clip,
) {
    BasicText(
        text = text,
        modifier = modifier,
        style = style.merge(TextStyle(color = inkOr(color), fontWeight = fontWeight, textAlign = textAlign)),
        maxLines = maxLines,
        overflow = overflow,
    )
}

/** 24dp unless [modifier] sets a size. */
@Composable
fun DropIcon(icon: ImageVector, contentDescription: String?, modifier: Modifier = Modifier, tint: Color = Color.Unspecified) {
    Image(icon, contentDescription, modifier = modifier, colorFilter = ColorFilter.tint(inkOr(tint)))
}

// --- Buttons ---

enum class DropButtonKind { Filled, Soft, Outline, Quiet }

@Composable
fun DropButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: DropButtonKind = DropButtonKind.Filled,
    enabled: Boolean = true,
    content: @Composable RowScope.() -> Unit,
) {
    val c = Drop.colors
    val interaction = remember { MutableInteractionSource() }
    val ink = when (kind) {
        DropButtonKind.Filled -> c.onWash
        DropButtonKind.Soft -> c.onWash
        else -> c.accent
    }
    Row(
        modifier
            .dropPress(interaction, pressedScale = 0.95f)
            .graphicsLayer { alpha = if (enabled) 1f else 0.4f }
            .clip(DropPillShape)
            .then(
                when (kind) {
                    DropButtonKind.Filled -> Modifier.waterBody(DropPillShape, c.accent, 0.22f, 0.4f, c.isLight)
                    DropButtonKind.Soft -> Modifier.waterBody(DropPillShape, c.accent, 0.1f, 0.2f, c.isLight)
                    DropButtonKind.Outline -> Modifier.waterBody(DropPillShape, c.accent, 0.03f, 0.08f, c.isLight).border(1.dp, c.accent.copy(alpha = 0.3f), DropPillShape)
                    DropButtonKind.Quiet -> Modifier
                },
            )
            .clickable(interaction, LocalIndication.current, enabled, role = Role.Button, onClick = onClick)
            .heightIn(min = 48.dp)
            .padding(horizontal = if (kind == DropButtonKind.Quiet) 14.dp else 20.dp, vertical = 8.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CompositionLocalProvider(LocalInk provides ink) { content() }
    }
}

@Composable
fun DropButton(
    text: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    kind: DropButtonKind = DropButtonKind.Filled,
    enabled: Boolean = true,
) = DropButton(onClick, modifier, kind, enabled) { DropText(text, style = Drop.type.label, maxLines = 1) }

@Composable
fun DropIconButton(onClick: () -> Unit, modifier: Modifier = Modifier, color: Color = Color.Transparent, content: @Composable BoxScope.() -> Unit) {
    val interaction = remember { MutableInteractionSource() }
    Box(
        modifier
            .size(48.dp)
            .dropPress(interaction, pressedScale = 0.9f)
            .clip(TeardropShape)
            .background(color)
            .clickable(interaction, LocalIndication.current, role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

// --- Switches and choices ---

/** Indicator only (the row toggles): a drop that stretches as it runs along its channel. */
@Composable
fun DropSwitch(checked: Boolean, enabled: Boolean = true) {
    val c = Drop.colors
    // The two ends travel on different springs, so the drop stretches and gathers again.
    val fast = spring<Float>(dampingRatio = 0.9f, stiffness = 700f)
    val slow = spring<Float>(dampingRatio = 0.75f, stiffness = 260f)
    val target = if (checked) 1f else 0f
    val start = animateFloatAsState(target, if (checked) slow else fast, label = "start")
    val end = animateFloatAsState(target, if (checked) fast else slow, label = "end")
    val channel = remember { Path() }
    val edge by animateColorAsState(if (checked) c.accent.copy(alpha = 0.8f) else c.inkSoft.copy(alpha = 0.6f), tween(220), label = "edge")
    val thumb by animateColorAsState(if (checked) c.onAccent else c.inkSoft, tween(220), label = "thumb")
    Canvas(Modifier.size(54.dp, 32.dp).graphicsLayer { alpha = if (enabled) 1f else 0.4f }) {
        val r = size.height / 2f
        drawRoundRect(c.well, cornerRadius = CornerRadius(r))
        // Water follows the drop in and drains behind it, with a bulging front.
        val fill = end.value.coerceIn(0f, 1f)
        if (fill > 0f) {
            channel.rewind()
            channel.addRoundRect(RoundRect(0f, 0f, size.width, size.height, CornerRadius(r)))
            val bulge = r * 0.8f * kotlin.math.sin(fill * kotlin.math.PI.toFloat())
            val front = size.width * fill - bulge / 2f
            clipPath(channel) {
                drawRect(c.accent, alpha = 0.62f, size = Size(front.coerceAtLeast(0f), size.height))
                if (bulge > 0.5f) clipRect(left = front.coerceAtLeast(0f)) { drawOval(c.accent, Offset(front - bulge, 0f), Size(bulge * 2f, size.height), alpha = 0.62f) }
            }
        }
        val line = 1.5.dp.toPx()
        drawRoundRect(
            edge,
            topLeft = Offset(line / 2, line / 2),
            size = Size(size.width - line, size.height - line),
            cornerRadius = CornerRadius(r - line / 2),
            style = androidx.compose.ui.graphics.drawscope.Stroke(line),
        )
        val d = 20.dp.toPx()
        val inset = (size.height - d) / 2f
        val travel = size.width - 2 * inset - d
        val left = inset + travel * start.value
        val right = inset + d + travel * end.value
        val pulled = 0.28f * kotlin.math.abs(end.value - start.value).coerceAtMost(1f) // thinner while stretched
        drawRoundRect(
            thumb,
            topLeft = Offset(minOf(left, right - d * 0.6f), inset + d * pulled / 2f),
            size = Size((right - left).coerceAtLeast(d * 0.6f), d * (1f - pulled)),
            cornerRadius = CornerRadius(d / 2f),
        )
    }
}

/** Indicator only (the row selects): an empty ring that fills into a drop. */
@Composable
fun DropRadio(selected: Boolean) {
    val c = Drop.colors
    val fill = animateFloatAsState(if (selected) 1f else 0f, spring(dampingRatio = 0.45f, stiffness = 300f), label = "fill")
    Canvas(Modifier.size(22.dp).dropRipple(selected, c.accent)) {
        val ring = TeardropShape.createOutline(size, layoutDirection, this)
        drawOutline(ring, if (selected) c.accent else c.inkSoft, style = androidx.compose.ui.graphics.drawscope.Stroke(1.8.dp.toPx()))
        val s = size * (0.58f * fill.value.coerceAtLeast(0f))
        if (s.width > 0.5f) {
            translate((size.width - s.width) / 2f, (size.height - s.height) / 2f) {
                drawOutline(TeardropShape.createOutline(s, layoutDirection, this), c.accent)
            }
        }
    }
}

/** A channel of options; the water blob flows to the selected one. */
@Composable
fun DropSwitcher(options: List<String>, selected: Int, onSelect: (Int) -> Unit, modifier: Modifier = Modifier) {
    val c = Drop.colors
    val flow = rememberFlow(selected)
    val landing = rememberLanding(selected)
    val path = remember { Path() }
    Row(
        modifier
            .width(IntrinsicSize.Max)
            .clip(DropPillShape)
            .background(c.well)
            .padding(4.dp)
            .drawBehind {
                val w = size.width / options.size
                drawLanding(landing.value, Offset((selected + 0.5f) * w, size.height / 2f), w, c.accent)
                // Overshoot is stopped by the channel's ends: the blob squashes against them.
                path.setFlowBlob(
                    Rect((flow.from * w).coerceAtLeast(0f), 0f, ((flow.to + 1f) * w).coerceAtMost(size.width), size.height),
                    vertical = false,
                    radius = size.height * 0.5f,
                    tip = size.height * 0.26f,
                    stretch = flow.stretch,
                    waist = size.height * 0.26f,
                    ripple = 2.5.dp.toPx(),
                    phase = (flow.from + flow.to) * 4f,
                )
                drawPath(path, Brush.verticalGradient(listOf(c.accent.copy(alpha = 0.22f), c.accent.copy(alpha = 0.4f))))
                drawPath(path, c.accent, alpha = 0.25f, style = androidx.compose.ui.graphics.drawscope.Stroke(1.dp.toPx()))
            }
            .selectableGroup(),
    ) {
        options.forEachIndexed { i, option ->
            val ink by animateColorAsState(if (i == selected) c.onWash else c.inkSoft, tween(180), label = "ink")
            Box(
                Modifier
                    .weight(1f)
                    .clip(DropPillShape)
                    .selectable(selected = i == selected, role = Role.RadioButton, onClick = { onSelect(i) })
                    .heightIn(min = 40.dp)
                    .padding(horizontal = 12.dp, vertical = 6.dp),
                contentAlignment = Alignment.Center,
            ) { DropText(option, style = Drop.type.label, color = ink, textAlign = TextAlign.Center, maxLines = 1) }
        }
    }
}

@Composable
fun DropChip(text: String, modifier: Modifier = Modifier) {
    val c = Drop.colors
    DropText(
        text,
        style = Drop.type.small,
        color = c.onWash,
        modifier = modifier.clip(DropPillShape).waterBody(DropPillShape, c.accent, 0.12f, 0.2f, c.isLight).padding(horizontal = 12.dp, vertical = 6.dp),
    )
}

/** 0..1. Water fills the channel up to the drop. */
@Composable
fun DropSlider(value: Float, onValueChange: (Float) -> Unit, label: String, modifier: Modifier = Modifier) {
    val c = Drop.colors
    val change by rememberUpdatedState(onValueChange)
    Canvas(
        modifier
            .fillMaxWidth()
            .height(48.dp)
            .semantics {
                contentDescription = label
                progressBarRangeInfo = ProgressBarRangeInfo(value, 0f..1f)
                setProgress { change(it.coerceIn(0f, 1f)); true }
            }
            .focusable()
            .pointerInput(Unit) {
                val pad = 12.dp.toPx()
                fun at(x: Float) = change(((x - pad) / (size.width - 2 * pad)).coerceIn(0f, 1f))
                detectTapGestures { at(it.x) }
            }
            .pointerInput(Unit) {
                val pad = 12.dp.toPx()
                detectHorizontalDragGestures { p, _ ->
                    p.consume()
                    change(((p.position.x - pad) / (size.width - 2 * pad)).coerceIn(0f, 1f))
                }
            },
    ) {
        val pad = 12.dp.toPx()
        val h = 12.dp.toPx()
        val y = size.height / 2f + 5.dp.toPx()
        val x = pad + (size.width - 2 * pad) * value.coerceIn(0f, 1f)
        drawRoundRect(c.well, Offset(0f, y - h / 2), Size(size.width, h), CornerRadius(h / 2))
        drawRoundRect(clearWater(c.accent), Offset(0f, y - h / 2), Size(x, h), CornerRadius(h / 2))
        val drop = Size(26.dp.toPx(), 36.dp.toPx())
        val path = Path().apply { setDrop(drop) }
        translate(x - drop.width / 2, y - drop.height * 0.64f) {
            drawPath(path, waterBrush(c.accent))
            drawPath(path, c.card, style = androidx.compose.ui.graphics.drawscope.Stroke(2.dp.toPx()))
        }
    }
}

// --- Text field ---

/** A well of still water: caption above, text inside, a blue rim while focused. */
@Composable
fun DropField(
    value: String,
    onValueChange: (String) -> Unit,
    modifier: Modifier = Modifier,
    label: String? = null,
    placeholder: String? = null,
    helper: String? = null,
    helperColor: Color = Color.Unspecified,
    isError: Boolean = false,
    singleLine: Boolean = false,
    minLines: Int = 1,
    maxLines: Int = if (singleLine) 1 else 6,
    description: String? = label,
    visualTransformation: VisualTransformation = VisualTransformation.None,
    keyboardOptions: KeyboardOptions = KeyboardOptions.Default,
    trailing: (@Composable () -> Unit)? = null,
) {
    val c = Drop.colors
    val interaction = remember { MutableInteractionSource() }
    val focused by interaction.collectIsFocusedAsState()
    val rim by animateColorAsState(
        if (isError) c.danger else if (focused) c.accent else c.inkSoft.copy(alpha = 0.35f),
        tween(200),
        label = "rim",
    )
    Column(modifier.fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
        if (label != null) {
            DropText(
                label,
                style = Drop.type.label,
                color = if (isError) c.danger else c.inkSoft,
                modifier = Modifier.padding(start = 6.dp).clearAndSetSemantics {}, // the field carries it
            )
        }
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            modifier = Modifier
                .fillMaxWidth()
                .then(if (description != null) Modifier.semantics { contentDescription = description } else Modifier),
            textStyle = Drop.type.body.copy(color = c.ink),
            cursorBrush = SolidColor(c.accent),
            singleLine = singleLine,
            minLines = minLines,
            maxLines = maxLines,
            visualTransformation = visualTransformation,
            keyboardOptions = keyboardOptions,
            interactionSource = interaction,
            decorationBox = { field ->
                Row(
                    Modifier
                        .clip(FieldShape)
                        .background(Brush.verticalGradient(listOf(c.well, c.well.copy(alpha = c.well.alpha * 0.7f))))
                        .border(if (focused) 2.dp else 1.dp, rim, FieldShape)
                        .heightIn(min = 54.dp)
                        .padding(start = 18.dp, end = if (trailing != null) 4.dp else 18.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Box(Modifier.weight(1f).padding(vertical = 14.dp)) {
                        if (value.isEmpty() && placeholder != null) {
                            DropText(placeholder, color = c.inkSoft, modifier = Modifier.clearAndSetSemantics {})
                        }
                        field()
                    }
                    trailing?.invoke()
                }
            },
        )
        if (helper != null) {
            DropText(
                helper,
                style = Drop.type.small,
                color = if (isError) c.danger else if (helperColor != Color.Unspecified) helperColor else c.inkSoft,
                modifier = Modifier.padding(horizontal = 6.dp),
            )
        }
    }
}

/** Small spinning star, the overlay's processing shape. */
@Composable
fun DropSpinner(size: Dp, color: Color) {
    val turn = rememberInfiniteTransition(label = "spinner").animateFloat(
        0f, 360f, infiniteRepeatable(tween(2400, easing = LinearEasing)), label = "turn",
    )
    val path = remember { Path() }
    Canvas(Modifier.size(size).graphicsLayer { rotationZ = turn.value }) {
        path.setLobed(this.size, lobes = 9, depth = 0.1f, phase = 0f)
        drawPath(path, color)
    }
}
