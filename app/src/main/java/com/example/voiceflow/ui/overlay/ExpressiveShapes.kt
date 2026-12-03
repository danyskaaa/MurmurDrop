package com.example.voiceflow.ui.overlay

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable

import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.max
import kotlin.math.sin

/**
 * Material 3 Expressive style blob: r(θ) = 1 + depth·cos(lobes·(θ − phase)), smooth everywhere,
 * scaled so its widest point touches [size]. Depth 0 is exactly a circle, so it can morph to one.
 */
internal fun Path.setLobed(size: Size, lobes: Int, depth: Float, phase: Float) {
    rewind()
    fun radius(angle: Float) = 1f + depth * cos(lobes * (angle - phase))
    var extent = 0f
    for (i in 0 until SEGMENTS) {
        val a = i * STEP
        extent = max(extent, radius(a) * max(abs(cos(a)), abs(sin(a))))
    }
    val unit = size.minDimension / 2f / extent
    for (i in 0 until SEGMENTS) {
        val a = i * STEP
        val r = radius(a) * unit
        val x = size.width / 2f + r * cos(a)
        val y = size.height / 2f + r * sin(a)
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    close()
}

/** Four soft lobes on the diagonals, where the arms of an ✕ point. [roundness] 1 = a circle. */
internal fun Path.setClover(size: Size, roundness: Float = 0f) =
    setLobed(size, lobes = 4, depth = CLOVER_DEPTH * (1f - roundness), phase = (PI / 4).toFloat())

internal object CloverShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(Path().apply { setClover(size) })
}

/** Processing indicator: a scalloped star that turns continuously and breathes slightly. */
@Composable
internal fun StarLoadingIndicator(color: Color, modifier: Modifier = Modifier) {
    val transition = rememberInfiniteTransition(label = "star")
    val turn = transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(tween(3600, easing = LinearEasing)),
        label = "turn",
    )
    val breath = transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(tween(850, easing = FastOutSlowInEasing), RepeatMode.Reverse),
        label = "breath",
    )
    val path = remember { Path() }
    Canvas(
        modifier
            .semantics { contentDescription = "Processing" }
            // Read in the layer block only: the star spins without recomposing or redrawing.
            .graphicsLayer {
                rotationZ = turn.value
                scaleX = breath.value
                scaleY = breath.value
            },
    ) {
        path.setLobed(size, lobes = STAR_LOBES, depth = STAR_DEPTH, phase = 0f)
        drawPath(path, color)
    }
}

private const val SEGMENTS = 180
private const val STEP = (2.0 * PI / SEGMENTS).toFloat()
private const val CLOVER_DEPTH = 0.17f
private const val STAR_LOBES = 9
private const val STAR_DEPTH = 0.1f
