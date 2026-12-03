package com.example.voiceflow.ui.drop

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibilityScope
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.State
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/*
 * Waves. Every wave is a sum of two sines whose phases are whole turns of one clock, so loops are
 * seamless. All of it is read in draw blocks: a moving surface redraws, it never recomposes.
 */

internal const val TAU = 2f * PI.toFloat()

/** Surface offset at [t] (0..1 across), about -1..1. [clock] in turns. */
internal fun wave(t: Float, clock: Float, crests: Float = 1.3f): Float =
    0.65f * sin(TAU * (t * crests - clock)) + 0.35f * sin(TAU * (t * crests * 2.1f + clock * 2f) + 1.3f)

/** The body of water below a wavy surface at [level] (y in px). */
internal fun Path.setWater(width: Float, height: Float, level: Float, amplitude: Float, clock: Float, crests: Float = 1.3f) {
    rewind()
    moveTo(0f, height)
    for (i in 0..WAVE_STEPS) {
        val t = i / WAVE_STEPS.toFloat()
        lineTo(width * t, level + amplitude * wave(t, clock, crests))
    }
    lineTo(width, height)
    close()
}

/** 0..1 forever while [moving]; holds still (and draws no frames) otherwise. */
@Composable
internal fun rememberWaveClock(moving: Boolean, periodMs: Int = 5200): State<Float> {
    val clock = remember { Animatable(0.15f) }
    LaunchedEffect(moving) {
        // Continues from where it stopped; a whole turn later the waves are identical.
        if (moving) clock.animateTo(clock.value + 1f, infiniteRepeatable(tween(periodMs, easing = LinearEasing)))
    }
    return clock.asState()
}

/**
 * Ambient water along the bottom of a card, with a soft glow: rises and rolls while [awake], lies
 * low and still otherwise.
 */
@Composable
fun Modifier.ambientWater(awake: Boolean): Modifier {
    val c = Drop.colors
    val clock = rememberWaveClock(awake)
    val rise = animateFloatAsState(if (awake) 1f else 0f, spring(dampingRatio = 0.7f, stiffness = 60f), label = "rise")
    val path = remember { Path() }
    return drawBehind {
        val r = rise.value
        val strength = r.coerceIn(0f, 1f)
        val glow = 0.10f * strength * (1f + 0.25f * sin(TAU * clock.value))
        if (glow > 0.002f) {
            val center = Offset(44.dp.toPx(), size.height / 2f)
            val radius = 120.dp.toPx()
            drawCircle(Brush.radialGradient(listOf(c.accent.copy(alpha = glow), Color.Transparent), center, radius), radius, center)
        }
        val amplitude = (1f + 3f * strength).dp.toPx()
        val depth = (6f + 16f * r).dp.toPx()
        path.setWater(size.width, size.height, size.height - depth - 5.dp.toPx(), amplitude, clock.value + 0.4f)
        drawPath(path, c.accent, alpha = 0.05f + 0.04f * strength)
        path.setWater(size.width, size.height, size.height - depth, amplitude, -clock.value, crests = 1.7f)
        drawPath(path, c.accent, alpha = 0.06f + 0.05f * strength)
    }
}

/** Water behind a bar, pushed along by [position] (a scroll position in pages) instead of a clock. */
@Composable
fun Modifier.drivenWater(position: () -> Float, level: () -> Float): Modifier {
    val accent = Drop.colors.accent
    val path = remember { Path() }
    return drawBehind {
        val p = position()
        val top = size.height * (0.75f - 0.6f * level().coerceIn(0f, 1f))
        path.setWater(size.width, size.height, top, 5.dp.toPx(), p * 0.5f)
        drawPath(path, accent, alpha = 0.07f)
        path.setWater(size.width, size.height, top + 7.dp.toPx(), 4.dp.toPx(), -p * 0.5f, crests = 1.8f)
        drawPath(path, accent, alpha = 0.08f)
    }
}

/** Swaps whole screens: the new one rises like water, behind a wavy edge, over the old one. */
@Composable
fun LiquidSwap(target: Boolean, modifier: Modifier = Modifier, content: @Composable AnimatedVisibilityScope.(Boolean) -> Unit) {
    val edge = Drop.colors.accent
    val layer = remember { floatArrayOf(0f) } // each new screen goes above all earlier ones
    AnimatedContent(
        targetState = target,
        modifier = modifier,
        transitionSpec = {
            (EnterTransition.None togetherWith androidx.compose.animation.ExitTransition.KeepUntilTransitionsFinished)
                .apply { layer[0] += 1f; targetContentZIndex = layer[0] }
        },
        label = "screens",
    ) { screen ->
        val shown by transition.animateFloat(transitionSpec = { tween(620) }, label = "rise") {
            if (it == EnterExitState.Visible) 1f else 0f
        }
        val path = remember { Path() }
        val entering = transition.targetState == EnterExitState.Visible
        Box(
            Modifier.fillMaxSize().drawWithContent {
                if (!entering || shown >= 1f) {
                    drawContent()
                } else {
                    val amplitude = 26.dp.toPx() * sin(shown * PI.toFloat())
                    val top = (size.height + amplitude) * (1f - shown) - amplitude * shown
                    path.setWater(size.width, size.height, top, amplitude, shown * 0.8f)
                    clipPath(path) { this@drawWithContent.drawContent() }
                    drawPath(path, edge, alpha = 0.35f * (1f - shown), style = Stroke(3.dp.toPx()))
                }
            },
        ) { content(screen) }
    }
}

/** Page indicator: a blob of water that stretches between dots with the finger. */
internal fun DrawScope.drawLiquidDots(count: Int, position: Float, rest: Color, blob: Color) {
    val d = 8.dp.toPx()
    val pitch = (size.width - d) / (count - 1)
    for (i in 0 until count) drawCircle(rest, d / 2f, Offset(d / 2f + i * pitch, size.height / 2f))
    val from = position.toInt().coerceIn(0, count - 1)
    val f = (position - from).coerceIn(0f, 1f)
    val extra = 6.dp.toPx() * (1f - sin(f * PI.toFloat()))
    // The front runs ahead, the tail catches up.
    val head = from + 1f - (1f - f) * (1f - f)
    val tail = from + f * f
    val left = d / 2f + tail * pitch - d / 2f - extra / 2f
    val right = d / 2f + head * pitch + d / 2f + extra / 2f
    val h = d * (1f + 0.15f * (1f - sin(f * PI.toFloat())))
    drawRoundRect(
        blob,
        topLeft = Offset(left, size.height / 2f - h / 2f),
        size = androidx.compose.ui.geometry.Size(right - left, h),
        cornerRadius = androidx.compose.ui.geometry.CornerRadius(h / 2f),
    )
}

private const val WAVE_STEPS = 28
