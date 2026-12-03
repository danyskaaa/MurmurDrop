package com.example.voiceflow.ui.overlay

import androidx.compose.foundation.layout.height
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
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

/** Soft light on the upper part of a button. */
internal val TopLight = Brush.verticalGradient(0f to Color.White, 0.55f to Color.Transparent)

private const val SEGMENTS = 180
private const val STEP = (2.0 * PI / SEGMENTS).toFloat()
