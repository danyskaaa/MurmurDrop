package com.example.voiceflow.ui.overlay

import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A moving drop parts into a few rounded lobes, lying close behind it with thin gaps between, and a
 * few tiny drops around them. How far they part follows the speed; slow moves keep one drop, and
 * stopping brings everything home. Always the same calm arrangement, turned to trail the movement.
 * Positions are relative to the drop's center, in px; [unit] is px per dp. The first [COUNT] are
 * lobes (part of the drop's outline), the rest tiny.
 */
internal class Droplets {
    val x = FloatArray(ALL)
    val y = FloatArray(ALL)
    private val vx = FloatArray(ALL)
    private val vy = FloatArray(ALL)

    /** 0 = one drop, 1 = fully parted. */
    var parted = 0f
        private set

    /** Where behind is: a vector that turns and shortens smoothly, so a change of direction never snaps. */
    private var backX = 0f
    private var backY = 0f

    /** Nothing sticks out or moves. */
    var gathered = true
        private set

    fun reset() {
        x.fill(0f)
        y.fill(0f)
        vx.fill(0f)
        vy.fill(0f)
        parted = 0f
        backX = 0f
        backY = 0f
        gathered = true
    }

    /** One small time step; ([mx], [my]) is the drop's speed on the screen in px/s, [t] its flow. */
    fun step(h: Float, mx: Float, my: Float, t: Float, unit: Float) {
        val speed = hypot(mx, my)
        if (gathered && speed < SLOW_DP_S * unit) return
        val u = ((speed / unit - SLOW_DP_S) / (FAST_DP_S - SLOW_DP_S)).coerceIn(0f, 1f)
        val goal = u * u * (3f - 2f * u)
        // It takes some way to part, and a little longer to flow together.
        parted += (goal - parted) * minOf(1f, (if (goal > parted) 7f else 4.5f) * h)
        if (speed > SLOW_DP_S * unit) {
            val turn = minOf(1f, 9f * h)
            backX += (-mx / speed - backX) * turn
            backY += (-my / speed - backY) * turn
        }
        val full = RADIUS_DP * unit
        var still = true
        for (i in 0 until ALL) {
            val breathe = 1f + 0.04f * sin(t * 2.2f + i * 1.7f)
            val along = ALONG[i] * breathe
            val across = ACROSS[i] * breathe
            val tx = (backX * along - backY * across) * parted * full
            val ty = (backY * along + backX * across) * parted * full
            val k = STIFFNESS[i]
            val c = 2f * sqrt(k)
            vx[i] += (-k * (x[i] - tx) - c * vx[i]) * h
            vy[i] += (-k * (y[i] - ty) - c * vy[i]) * h
            x[i] += vx[i] * h
            y[i] += vy[i] * h
            if (hypot(x[i], y[i]) > 1f * unit || hypot(vx[i], vy[i]) > 10f * unit) still = false
        }
        if (still && goal == 0f && parted < 0.02f) reset() else gathered = false
    }

    companion object {
        const val COUNT = 3
        const val ALL = 6
        private const val RADIUS_DP = 58f
        private const val SLOW_DP_S = 180f
        private const val FAST_DP_S = 950f

        /** Radii as parts of the drop's. */
        val SIZE = floatArrayOf(0.5f, 0.4f, 0.25f, 0.085f, 0.07f, 0.06f)

        /** Where they lie when fully parted, behind the drop and to its side, in its radii. */
        private val ALONG = floatArrayOf(1.12f, 0.9f, 1.62f, 0.2f, 1.86f, 0.5f)
        private val ACROSS = floatArrayOf(-0.5f, 0.78f, 0.26f, -1.04f, -0.36f, 1.3f)

        /** Small ones follow a little quicker. */
        private val STIFFNESS = floatArrayOf(150f, 190f, 130f, 240f, 120f, 210f)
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
