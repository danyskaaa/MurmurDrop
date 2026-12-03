package com.example.voiceflow.ui.overlay

import androidx.compose.ui.graphics.Path
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The body of liquid between ✓ (at x = 0) and ✕: one closed outline, mirrored about [cy].
 *
 * With [join] = 1 it is a single mass: it swells to [endRadius] at both ends, where it meets the
 * buttons, and necks down to [waist] in between. As [join] falls to 0 the necks thin out and let
 * go, leaving a plain capsule ([start]..[end], half-thickness [waist]): the timer strip.
 *
 * All values are pixels except [join] and [phase] (radians). [swell] is the height of the waves on
 * its surface; they vanish at the ends. Reuses this path, so it allocates nothing per frame.
 */
internal fun Path.setLiquidBody(
    start: Float,
    end: Float,
    cy: Float,
    waist: Float,
    endRadius: Float,
    join: Float,
    swell: Float,
    phase: Float,
    grow: Float = 0f,
) {
    rewind()
    val from = start - grow
    val length = end + grow - from
    if (length <= 1f) return
    val reach = endRadius * 1.1f // how far the necks extend from the buttons
    val goo = join.coerceIn(0f, 1f)

    fun half(x: Float): Float {
        val a = (x - from).coerceAtLeast(0f)
        val b = (length - a).coerceAtLeast(0f)
        val neck = max(exp(-(a / reach) * (a / reach)), exp(-(b / reach) * (b / reach)))
        val body = waist + grow + (endRadius - waist).coerceAtLeast(0f) * 0.8f * neck * goo
        // Round ends, as wide as the body is thick there (never more than half the length).
        val cap = minOf(body, length / 2f)
        val inCap = (minOf(a, b) / cap).coerceIn(0f, 1f)
        return body * sqrt(1f - (1f - inCap) * (1f - inCap))
    }

    fun wave(x: Float, side: Float): Float {
        val t = ((x - from) / length).coerceIn(0f, 1f)
        return swell * 4f * t * (1f - t) * sin(x * 0.045f / density(endRadius) - phase + side)
    }

    for (i in 0..COLUMNS) {
        val x = columnX(i, from, length)
        val y = cy - half(x) - wave(x, 0f)
        if (i == 0) moveTo(x, y) else lineTo(x, y)
    }
    for (i in COLUMNS downTo 0) {
        val x = columnX(i, from, length)
        lineTo(x, cy + half(x) + wave(x, 1.9f))
    }
    close()
}

/** Columns crowd towards both ends, where the outline curves most. */
private fun columnX(i: Int, from: Float, length: Float): Float {
    val t = i / COLUMNS.toFloat()
    return from + length * (t * t * (3f - 2f * t))
}

/** Pixels per dp, from a button radius of 28dp. */
private fun density(endRadius: Float) = (endRadius / 28f).coerceAtLeast(0.5f)

private const val COLUMNS = 56
