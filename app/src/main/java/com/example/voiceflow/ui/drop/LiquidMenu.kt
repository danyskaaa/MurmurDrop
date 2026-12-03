package com.example.voiceflow.ui.drop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.SizeTransform
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlin.math.sqrt

/*
 * Menus and option selectors. Heights never overshoot (neighbors would wobble); the elasticity is in
 * the surface and the contents. At rest every wave is exactly zero and nothing is clipped.
 */

private const val HALF_TURN = PI.toFloat()

/** Zero at both ends of a change, 1 in its middle. */
private fun hump(t: Float) = sin(t.coerceIn(0f, 1f) * HALF_TURN)

/** Fold-out content: pours out below what opened it, behind a rolling surface, and is drawn back in. */
@Composable
fun LiquidReveal(visible: Boolean, modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val accent = Drop.colors.accent
    AnimatedVisibility(visible, modifier, enter = EnterTransition.None, exit = ExitTransition.None, label = "reveal") {
        val open = transition.animateFloat(
            transitionSpec = {
                spring(dampingRatio = 1f, stiffness = if (targetState == EnterExitState.Visible) 260f else 420f, visibilityThreshold = 0.0005f)
            },
            label = "open",
        ) { if (it == EnterExitState.Visible) 1f else 0f }
        // The contents arrive a little later and settle like something afloat.
        val afloat = transition.animateFloat(
            transitionSpec = { spring(dampingRatio = if (targetState == EnterExitState.Visible) 0.62f else 1f, stiffness = 210f) },
            label = "afloat",
        ) { if (it == EnterExitState.Visible) 1f else 0f }
        val surface = remember { Path() }
        Box(
            Modifier
                .fillMaxWidth()
                .layout { measurable, constraints ->
                    val placeable = measurable.measure(constraints)
                    layout(placeable.width, (placeable.height * open.value.coerceIn(0f, 1f)).roundToInt()) { placeable.place(0, 0) }
                }
                .graphicsLayer { clip = open.value < 1f } // also keeps hidden rows from taking touches
                .drawWithContent {
                    val p = open.value.coerceIn(0f, 1f)
                    val h = hump(p)
                    if (h < 0.004f) {
                        if (p > 0.5f) drawContent()
                        return@drawWithContent
                    }
                    // This node keeps its full size; the surface follows the revealed height.
                    val shownHeight = size.height * p
                    val amplitude = minOf(10.dp.toPx(), shownHeight / 3f) * h
                    surface.rewind()
                    surface.moveTo(0f, 0f)
                    for (i in 0..WAVES) {
                        val t = i / WAVES.toFloat()
                        surface.lineTo(size.width * t, shownHeight - amplitude * (1f + wave(t, p * 1.1f)))
                    }
                    surface.lineTo(size.width, 0f)
                    surface.close()
                    drawPath(surface, accent, alpha = 0.1f * h)
                    clipPath(surface) { this@drawWithContent.drawContent() }
                    drawPath(surface, accent, alpha = 0.4f * h, style = Stroke(2.dp.toPx()))
                }
                .graphicsLayer {
                    alpha = ((open.value - 0.1f) / 0.6f).coerceIn(0f, 1f)
                    translationY = -14.dp.toPx() * (1f - afloat.value)
                },
        ) { content() }
    }
}

/** Swaps what a selector controls: a wavy front washes the old content away as it uncovers the new. */
@Composable
fun LiquidPane(index: Int, modifier: Modifier = Modifier, content: @Composable (Int) -> Unit) {
    val accent = Drop.colors.accent
    val direction = remember { floatArrayOf(1f) }
    AnimatedContent(
        targetState = index,
        modifier = modifier,
        transitionSpec = {
            direction[0] = if (targetState >= initialState) 1f else -1f
            EnterTransition.None togetherWith ExitTransition.KeepUntilTransitionsFinished using
                SizeTransform(clip = false) { _, _ -> spring(dampingRatio = 1f, stiffness = 300f, visibilityThreshold = IntSize(1, 1)) }
        },
        label = "pane",
    ) { shownIndex ->
        val shown = transition.animateFloat(transitionSpec = { tween(440, easing = FastOutSlowInEasing) }, label = "wash") {
            if (it == EnterExitState.Visible) 1f else 0f
        }
        val entering = transition.targetState == EnterExitState.Visible
        val front = remember { Path() }
        Box(
            Modifier.fillMaxWidth().drawWithContent {
                val s = shown.value
                if (s >= 1f) {
                    drawContent()
                    return@drawWithContent
                }
                if (s <= 0f) return@drawWithContent
                val p = if (entering) s else 1f - s
                val amplitude = 12.dp.toPx() * hump(p)
                val rightwards = direction[0] > 0f
                val x = (size.width + 2 * amplitude) * (if (rightwards) p else 1f - p) - amplitude
                // Keeps the side behind the front when entering, the side ahead of it when leaving.
                val edge = if (rightwards == entering) -size.width else 2 * size.width
                fun at(i: Int) = x + amplitude * wave(i / WAVES.toFloat(), p * 0.9f)
                front.rewind()
                front.moveTo(edge, 0f)
                for (i in 0..WAVES) front.lineTo(at(i), size.height * i / WAVES)
                front.lineTo(edge, size.height)
                front.close()
                clipPath(front) { this@drawWithContent.drawContent() }
                if (entering) {
                    for (i in 0 until WAVES) {
                        drawLine(
                            accent,
                            Offset(at(i), size.height * i / WAVES),
                            Offset(at(i + 1), size.height * (i + 1) / WAVES),
                            strokeWidth = 2.dp.toPx(),
                            alpha = 0.35f * hump(p),
                        )
                    }
                }
            },
        ) { content(shownIndex) }
    }
}

/** A blob's two ends on different springs: it reaches for the next option, then gathers there. */
internal class Flow(private val lead: State<Float>, private val trail: State<Float>) {
    val from get() = minOf(lead.value, trail.value)
    val to get() = maxOf(lead.value, trail.value)
    val stretch get() = (to - from).coerceIn(0f, 1f)
}

@Composable
internal fun rememberFlow(index: Int): Flow {
    val lead = animateFloatAsState(index.toFloat(), spring(dampingRatio = 0.72f, stiffness = 460f), label = "lead")
    val trail = animateFloatAsState(index.toFloat(), spring(dampingRatio = 0.78f, stiffness = 190f), label = "trail")
    return remember(lead, trail) { Flow(lead, trail) }
}

/**
 * The blob: a rounded body with a tighter top-right corner (the drop's tip). Pulled along, it necks
 * down in the middle and its sides ripple. [radius] and [tip] are its corners at rest.
 */
internal fun Path.setFlowBlob(
    box: Rect,
    vertical: Boolean,
    radius: Float,
    tip: Float,
    stretch: Float,
    waist: Float,
    ripple: Float,
    phase: Float,
) {
    rewind()
    val length = if (vertical) box.height else box.width
    val across = if (vertical) box.width else box.height
    if (length <= 1f || across <= 1f) return
    val limit = minOf(length, across) / 2f
    val round = radius.coerceAtMost(limit)
    val point = (tip + (radius - tip) * stretch).coerceAtMost(limit)

    fun corner(d: Float, r: Float): Float =
        if (d >= r) 0f else r - sqrt((r * r - (r - d) * (r - d)).coerceAtLeast(0f))

    // Side 0 is the top (horizontal) or the left (vertical); the tip is at the top right.
    fun inset(d: Float, side: Int): Float {
        val start = if (vertical && side == 1) point else round
        val end = if (!vertical && side == 0) point else round
        val middle = hump(d / length)
        val rippling = ripple * stretch * middle * sin(d / length * 9f - phase + side * 1.9f)
        return maxOf(corner(d, start), corner(length - d, end)) + waist * stretch * middle * middle + rippling
    }

    fun add(i: Int, side: Int, first: Boolean) {
        val t = i / BLOB_COLUMNS.toFloat()
        val d = length * t * t * (3f - 2f * t) // columns crowd at the ends
        val off = inset(d, side).coerceAtMost(across * 0.5f)
        val a = if (side == 0) off else across - off
        val x = box.left + if (vertical) a else d
        val y = box.top + if (vertical) d else a
        if (first) moveTo(x, y) else lineTo(x, y)
    }
    for (i in 0..BLOB_COLUMNS) add(i, 0, i == 0)
    for (i in BLOB_COLUMNS downTo 0) add(i, 1, false)
    close()
}

/** Inside a [LiquidOptions] list; each row passes its index. */
class LiquidOptionsScope internal constructor(column: ColumnScope, private val bounds: MutableMap<Int, Rect>) : ColumnScope by column {
    fun Modifier.option(index: Int): Modifier = onPlaced {
        val p = it.positionInParent()
        bounds[index] = Rect(p.x, p.y, p.x + it.size.width, p.y + it.size.height)
    }
}

/** A list of options; the selected one lies in a pool that flows to the next. No pool when [selected] is -1. */
@Composable
fun LiquidOptions(selected: Int, modifier: Modifier = Modifier, content: @Composable LiquidOptionsScope.() -> Unit) {
    val wash = Drop.colors.wash
    val bounds = remember { mutableStateMapOf<Int, Rect>() }
    // While nothing is selected the pool fades where it last was.
    val last = remember { intArrayOf(selected.coerceAtLeast(0)) }
    if (selected >= 0) last[0] = selected
    val flow = rememberFlow(last[0])
    val presence = animateFloatAsState(if (selected >= 0) 1f else 0f, tween(160), label = "presence")
    val blob = remember { Path() }
    Column(
        modifier
            .drawBehind {
                if (presence.value <= 0f || bounds.isEmpty()) return@drawBehind
                val end = bounds.keys.max()
                // Between two rows, so rows of different heights still join smoothly.
                fun edge(at: Float, pick: (Rect) -> Float): Float? {
                    val v = at.coerceIn(0f, end.toFloat())
                    val i = v.toInt()
                    val a = bounds[i] ?: return null
                    val b = bounds[(i + 1).coerceAtMost(end)] ?: a
                    return pick(a) + (pick(b) - pick(a)) * (v - i)
                }
                val top = edge(flow.from) { it.top } ?: return@drawBehind
                val bottom = edge(flow.to) { it.bottom } ?: return@drawBehind
                blob.setFlowBlob(
                    Rect(0f, top, size.width, bottom),
                    vertical = true,
                    radius = 22.dp.toPx(),
                    tip = 8.dp.toPx(),
                    stretch = flow.stretch,
                    waist = 22.dp.toPx(),
                    ripple = 3.dp.toPx(),
                    phase = (flow.from + flow.to) * 3f,
                )
                drawPath(blob, wash, alpha = presence.value * 0.85f)
            }
            .selectableGroup(),
    ) {
        val column = this
        remember(column) { LiquidOptionsScope(column, bounds) }.content()
    }
}

/** A ring that spreads through the channel when the selection lands; nothing on first sight. */
@Composable
internal fun rememberLanding(key: Int): State<Float> {
    val progress = remember { Animatable(1f) }
    val previous = remember { intArrayOf(key) }
    LaunchedEffect(key) {
        if (previous[0] == key) return@LaunchedEffect
        previous[0] = key
        progress.snapTo(0f)
        progress.animateTo(1f, tween(620, easing = FastOutSlowInEasing))
    }
    return progress.asState()
}

internal fun DrawScope.drawLanding(progress: Float, center: Offset, reach: Float, color: Color) {
    if (progress >= 1f) return
    val ring = Stroke(6.dp.toPx() * (1f - 0.6f * progress))
    drawCircle(color, reach * (0.3f + 0.7f * progress), center, alpha = 0.3f * (1f - progress), style = ring)
    drawCircle(color, reach * 0.6f * progress, center, alpha = 0.2f * (1f - progress), style = Stroke(3.dp.toPx()))
}

/** Fold-out arrow: a thread of water that ripples flat and bends the other way. */
@Composable
fun DropChevron(expanded: Boolean, description: String, modifier: Modifier = Modifier, color: Color = Drop.colors.inkSoft) {
    val bend = animateFloatAsState(if (expanded) -1f else 1f, spring(dampingRatio = 0.5f, stiffness = 260f), label = "chevron")
    val path = remember { Path() }
    Canvas(modifier.size(24.dp).semantics { contentDescription = description }) {
        val b = bend.value
        val ripple = (1f - abs(b)).coerceIn(0f, 1f) * 2.dp.toPx()
        path.rewind()
        for (i in 0..24) {
            val t = i / 12f - 1f // -1..1
            val x = center.x + 6.dp.toPx() * t
            val y = center.y + (0.5f - abs(t)) * 6.5.dp.toPx() * b + ripple * sin(t * HALF_TURN)
            if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(path, color, style = Stroke(2.dp.toPx(), cap = StrokeCap.Round, join = StrokeJoin.Round))
    }
}

/** Swaps small contents (icons, a check for a button): one shrinks to a droplet, the other swells out of it. */
@Composable
fun <T> LiquidMorph(target: T, modifier: Modifier = Modifier, content: @Composable (T) -> Unit) {
    AnimatedContent(
        target,
        modifier,
        transitionSpec = {
            (fadeIn(tween(140, 40)) + scaleIn(spring(dampingRatio = 0.55f, stiffness = 340f), initialScale = 0.3f)) togetherWith
                (fadeOut(tween(110)) + scaleOut(tween(130), targetScale = 0.3f)) using
                SizeTransform(clip = false) { _, _ -> spring(dampingRatio = 1f, stiffness = 420f, visibilityThreshold = IntSize(1, 1)) }
        },
        contentAlignment = Alignment.Center,
        label = "morph",
    ) { content(it) }
}

@Composable
fun LiquidIcon(icon: ImageVector, contentDescription: String?, size: Dp = 24.dp) {
    LiquidMorph(icon to contentDescription) { (glyph, text) -> DropIcon(glyph, text, Modifier.size(size)) }
}

private const val WAVES = 32
private const val BLOB_COLUMNS = 56
