package com.example.voiceflow.ui.overlay

import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The small droplets a moving drop throws off. At rest they all lie inside the drop, where they
 * can't be told from it; each hangs on it by its own soft spring, so speed pulls them out behind
 * and sideways, and slowing down brings them home. Positions are relative to the drop's center,
 * in px; [unit] is px per dp.
 */
internal class Droplets {
    val x = FloatArray(COUNT)
    val y = FloatArray(COUNT)
    private val vx = FloatArray(COUNT)
    private val vy = FloatArray(COUNT)

    /** Nothing sticks out or moves. */
    var gathered = true
        private set

    fun reset() {
        x.fill(0f)
        y.fill(0f)
        vx.fill(0f)
        vy.fill(0f)
        gathered = true
    }

    /** One small time step; ([mx], [my]) is the drop's speed on the screen in px/s, [t] its flow. */
    fun step(h: Float, mx: Float, my: Float, t: Float, unit: Float) {
        val speed = hypot(mx, my)
        if (gathered && speed < 20f * unit) return
        // Very fast drags pull no further than the window reaches.
        val ease = 1f / (1f + speed / (1100f * unit))
        val px = mx * ease
        val py = my * ease
        val scatter = (speed / (900f * unit)).coerceAtMost(1f) * 52f * unit
        val nx = if (speed > 1f) -my / speed else 0f
        val ny = if (speed > 1f) mx / speed else 0f
        var still = true
        for (i in 0 until COUNT) {
            val lag = LAG[i]
            // Lags the drop by lag x speed while it moves steadily, returns without ringing.
            val k = (2f * DAMPING / lag).let { it * it }
            val c = 2f * DAMPING * sqrt(k)
            val side = SIDE[i] * scatter * (1f + 0.25f * sin(t * 3f + i * 2.1f))
            // Surface tension: near the drop the pull home grows.
            val out = hypot(x[i], y[i])
            val tension = if (out < 70f * unit) 1.35f else 1f
            vx[i] += (-k * tension * (x[i] - nx * side) - c * vx[i]) * h
            vy[i] += (-k * tension * (y[i] - ny * side) - c * vy[i]) * h
            // Their own speed is measured on the screen, their place from the moving drop.
            x[i] += (vx[i] - px) * h
            y[i] += (vy[i] - py) * h
            val reach = hypot(x[i], y[i])
            val limit = REACH_DP * unit * (0.78f + 0.22f * (i * 0.618f % 1f))
            if (reach > limit) {
                x[i] *= limit / reach
                y[i] *= limit / reach
            }
            if (reach > 1f * unit || hypot(vx[i], vy[i]) > 10f * unit) still = false
        }
        if (still && speed < 20f * unit) reset() else gathered = false
    }

    companion object {
        const val COUNT = 7
        const val REACH_DP = 122f
        private const val DAMPING = 0.85f

        /** Radii as parts of the drop's. */
        val SIZE = floatArrayOf(0.36f, 0.31f, 0.28f, 0.33f, 0.25f, 0.23f, 0.29f)

        /** Seconds each lags behind. */
        private val LAG = floatArrayOf(0.1f, 0.15f, 0.21f, 0.125f, 0.19f, 0.23f, 0.17f)
        private val SIDE = floatArrayOf(0.15f, -0.55f, 0.35f, 0.75f, -0.9f, -0.15f, 1f)
    }
}

/**
 * The common outline of a drop and its droplets: where they come close, water bridges them (a
 * smooth minimum of their distances), and past that they part. Traced on a grid with marching
 * squares into closed loops.
 */
internal class LiquidContour {
    private var field = FloatArray(0)
    private var next = IntArray(0)
    private var ex = FloatArray(0)
    private var ey = FloatArray(0)

    /**
     * Outline of the drop of [radius] (times [shape] by angle) at 0,0 and the [count] circles.
     * [bridge] is the gap that water still spans. [loop] gets the corners of each closed loop.
     */
    fun trace(
        radius: Float,
        shape: (dx: Float, dy: Float) -> Float,
        x: FloatArray,
        y: FloatArray,
        r: FloatArray,
        count: Int,
        bridge: Float,
        cell: Float,
        loop: (px: FloatArray, py: FloatArray, n: Int) -> Unit,
    ) {
        var half = radius * 1.15f
        for (i in 0 until count) half = maxOf(half, maxOf(kotlin.math.abs(x[i]), kotlin.math.abs(y[i])) + r[i] + bridge)
        half += 2 * cell
        val w = (2 * half / cell).toInt() + 2
        if (field.size < w * w) {
            field = FloatArray(w * w)
            next = IntArray(w * w * 2)
            ex = FloatArray(w * w * 2)
            ey = FloatArray(w * w * 2)
        }
        for (j in 0 until w) {
            for (i in 0 until w) {
                val px = i * cell - half
                val py = j * cell - half
                val d = hypot(px, py)
                var v = d - radius * (if (d > radius * 0.75f && d < radius * 1.25f) shape(px, py) else 1f)
                for (n in 0 until count) v = smin(v, hypot(px - x[n], py - y[n]) - r[n], bridge)
                // The frame stays outside, so every loop closes.
                field[j * w + i] = if (i == 0 || j == 0 || i == w - 1 || j == w - 1) maxOf(v, 1f) else v
            }
        }
        next.fill(-1, 0, w * w * 2)
        fun cross(a: Int, b: Int, edge: Int) {
            val u = field[a] / (field[a] - field[b])
            ex[edge] = ((a % w) + ((b % w) - (a % w)) * u) * cell - half
            ey[edge] = ((a / w) + ((b / w) - (a / w)) * u) * cell - half
        }
        for (j in 0 until w - 1) {
            for (i in 0 until w - 1) {
                val a = j * w + i
                val b = a + 1
                val d = a + w
                val c = d + 1
                val case = (if (field[a] < 0f) 1 else 0) or (if (field[b] < 0f) 2 else 0) or (if (field[c] < 0f) 4 else 0) or (if (field[d] < 0f) 8 else 0)
                if (case == 0 || case == 15) continue
                val top = 2 * a
                val bottom = 2 * d
                val left = 2 * a + 1
                val right = 2 * b + 1
                if ((field[a] < 0f) != (field[b] < 0f)) cross(a, b, top)
                if ((field[d] < 0f) != (field[c] < 0f)) cross(d, c, bottom)
                if ((field[a] < 0f) != (field[d] < 0f)) cross(a, d, left)
                if ((field[b] < 0f) != (field[c] < 0f)) cross(b, c, right)
                // Directed with the water always on the same side, so each crossing has one successor.
                when (case) {
                    1 -> next[left] = top
                    2 -> next[top] = right
                    3 -> next[left] = right
                    4 -> next[right] = bottom
                    5 -> { next[left] = top; next[right] = bottom }
                    6 -> next[top] = bottom
                    7 -> next[left] = bottom
                    8 -> next[bottom] = left
                    9 -> next[bottom] = top
                    10 -> { next[top] = right; next[bottom] = left }
                    11 -> next[bottom] = right
                    12 -> next[right] = left
                    13 -> next[right] = top
                    14 -> next[top] = left
                }
            }
        }
        for (first in 0 until w * w * 2) {
            if (next[first] < 0) continue
            var n = 0
            var e = first
            while (e >= 0 && next[e] >= 0) {
                if (n == px.size) {
                    px = px.copyOf(n * 2)
                    py = py.copyOf(n * 2)
                }
                px[n] = ex[e]
                py[n] = ey[e]
                n++
                val after = next[e]
                next[e] = -1
                e = after
            }
            if (n > 2) loop(px, py, n)
        }
    }

    private var px = FloatArray(256)
    private var py = FloatArray(256)

    private fun smin(a: Float, b: Float, k: Float): Float {
        val h = maxOf(k - kotlin.math.abs(a - b), 0f) / k
        return minOf(a, b) - h * h * k * 0.25f
    }
}
