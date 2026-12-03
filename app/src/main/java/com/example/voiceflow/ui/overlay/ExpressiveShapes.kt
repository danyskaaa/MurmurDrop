package com.example.voiceflow.ui.overlay

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.height
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.geometry.toRect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Soft lobed blob: r(θ) = 1 + depth·cos(lobes·(θ − phase)), smooth everywhere,
 * scaled so its widest point touches [size] (times [fill]). Depth 0 is exactly a circle, so it can morph to one.
 */
internal fun Path.setLobed(size: Size, lobes: Int, depth: Float, phase: Float, fill: Float = 1f) {
    rewind()
    fun radius(angle: Float) = 1f + depth * cos(lobes * (angle - phase))
    var extent = 0f
    for (i in 0 until SEGMENTS) {
        val a = i * STEP
        extent = max(extent, radius(a) * max(abs(cos(a)), abs(sin(a))))
    }
    val unit = size.minDimension / 2f / extent * fill
    for (i in 0 until SEGMENTS) {
        val a = i * STEP
        val r = radius(a) * unit
        val x = size.width / 2f + r * cos(a)
        val y = size.height / 2f + r * sin(a)
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/**
 * Four soft lobes on the diagonals, where the arms of an ✕ point. [roundness] 1 = a circle.
 * Lobes reaching into the corners of the box look larger than a circle of the same width, so the
 * clover is inset a little: it then covers the same area as the circle next to it.
 */
internal fun Path.setClover(size: Size, roundness: Float = 0f) =
    setLobed(size, lobes = 4, depth = CLOVER_DEPTH * (1f - roundness), phase = (PI / 4).toFloat(), fill = CLOVER_FILL + (1f - CLOVER_FILL) * roundness)

internal object CloverShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(Path().apply { setClover(size) })
}

internal class LobedShape(private val depth: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        if (depth <= 0.001f) {
            Outline.Rounded(RoundRect(size.toRect(), CornerRadius(size.minDimension / 2f)))
        } else {
            Outline.Generic(Path().apply { setLobed(size, STAR_LOBES, depth, phase = 0f) })
        }
}

/**
 * The action button's body. It is a circle that, while [star] is set, itself turns into a
 * nine-lobed star and rotates in place; nothing is drawn behind or inside it. The lobe tips stay on
 * the circle's outline, so the button never outgrows its size. Place it under the (upright) icon.
 */
@Composable
internal fun MorphingButtonBody(star: Boolean, color: Color, elevation: Dp, modifier: Modifier = Modifier) {
    val depth = animateFloatAsState(
        targetValue = if (star) STAR_DEPTH else 0f,
        animationSpec = spring(dampingRatio = 0.7f, stiffness = 320f),
        label = "starDepth",
    )
    val turn = remember { Animatable(0f) }
    LaunchedEffect(star) {
        if (star) {
            turn.snapTo(turn.value % 360f)
            turn.animateTo(turn.value + 360f, infiniteRepeatable(tween(3600, easing = LinearEasing)))
        } else {
            // Coast to a stop while the lobes round off.
            turn.animateTo(turn.value + 30f, tween(420, easing = LinearOutSlowInEasing))
        }
    }
    val shape by remember { derivedStateOf { LobedShape(depth.value.coerceAtLeast(0f)) } }
    val path = remember { Path() }
    Box(
        modifier
            .then(if (star) Modifier.semantics { contentDescription = "Processing" } else Modifier)
            // Read in the layer and draw blocks only: the star spins without recomposing.
            .graphicsLayer {
                rotationZ = turn.value
                shadowElevation = elevation.toPx()
                this.shape = shape
            }
            .drawBehind {
                path.setLobed(size, STAR_LOBES, depth.value.coerceAtLeast(0f), phase = 0f)
                drawPath(path, color)
                // Light from above, like on a drop. Gone once it is a star, so it never spins.
                val calm = 1f - (depth.value / STAR_DEPTH).coerceIn(0f, 1f)
                if (calm > 0f) drawPath(path, TopLight, alpha = 0.22f * calm * color.alpha)
            },
    )
}

/** Soft light on the upper part of a button. */
internal val TopLight = Brush.verticalGradient(0f to Color.White, 0.55f to Color.Transparent)

private const val SEGMENTS = 180
private const val STEP = (2.0 * PI / SEGMENTS).toFloat()
private const val CLOVER_DEPTH = 0.17f
private const val CLOVER_FILL = 0.92f
private const val STAR_LOBES = 9
private const val STAR_DEPTH = 0.08f
