package com.example.voiceflow.ui.overlay

import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * A moving drop parts into a few organic lobes and two small ones, lying close behind it with thin gaps between. How far they part follows the speed; slow moves keep one drop, and
 * stopping brings everything home, but not at once: parted water stays apart for a while and then
 * drifts together. The lobes have weight of their own: when the drop speeds up, stops
 * or turns they are left behind or run on for a moment, and a sharp turn parts them further. Always the same calm arrangement, turned to trail the movement.
 * Positions are relative to the drop's center, in px; [unit] is px per dp. All of
 * them are part of the drop's own outline.
 */
internal class Droplets {
    val x = FloatArray(COUNT)
    val y = FloatArray(COUNT)
    private val vx = FloatArray(COUNT)
    private val vy = FloatArray(COUNT)

    /** 0 = one drop, 1 = fully parted. */
    var parted = 0f
        private set

    /** Where behind is: a vector that turns and shortens smoothly, so a change of direction never snaps. */
    private var backX = 0f
    private var backY = 0f

    /** Seconds the parted water still stays apart. */
    private var hold = 0f
    private var lastX = 0f
    private var lastY = 0f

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
        hold = 0f
        lastX = 0f
        lastY = 0f
        gathered = true
    }

    /** One small time step; ([mx], [my]) is the drop's speed on the screen in px/s, [t] its flow. Without [linger] it gathers at once. */
    fun step(h: Float, mx: Float, my: Float, t: Float, unit: Float, linger: Boolean = true) {
        val speed = hypot(mx, my)
        if (gathered && speed < SLOW_DP_S * unit) return
        val u = ((speed / unit - SLOW_DP_S) / (FAST_DP_S - SLOW_DP_S)).coerceIn(0f, 1f)
        // 0 while going straight on, 2 when turning right back.
        val turned = if (speed > SLOW_DP_S * unit) (1f + (mx * backX + my * backY) / speed).coerceIn(0f, 2f) else 0f
        val goal = (u * u * (3f - 2f * u) * (1f + 0.7f * turned)).coerceAtMost(1f)
        // Seen from the drop, its own change of speed pushes everything the other way.
        val pushX = lastX - mx
        val pushY = lastY - my
        lastX = mx
        lastY = my
        // Quick to part; then it stays so for a moment, and flows together slowly.
        if (goal >= parted * 0.9f && parted > 0.1f) hold = HOLD_S else hold -= h
        if (!linger) hold = 0f
        if (goal > parted) {
            parted += (goal - parted) * minOf(1f, 18f * h)
        } else if (hold <= 0f) {
            parted += (goal - parted) * minOf(1f, (if (linger) 1.5f else 9f) * h)
        }
        // While it only drifts, little draws it together.
        val grip = if (linger && goal < parted) 0.3f else 1f
        if (speed > SLOW_DP_S * unit) {
            val turn = minOf(1f, 9f * h)
            backX += (-mx / speed - backX) * turn
            backY += (-my / speed - backY) * turn
        }
        val full = RADIUS_DP * unit
        // Parts early: already a moderate drag shows it.
        val open = parted * (1.6f - 0.6f * parted)
        var still = true
        for (i in 0 until COUNT) {
            val breathe = 1f + 0.07f * sin(t * 1.7f + i * 1.7f)
            val along = ALONG[i] * breathe
            val across = ACROSS[i] * breathe
            val tx = (backX * along - backY * across) * open * full
            val ty = (backY * along + backX * across) * open * full
            val k = STIFFNESS[i] * grip
            val c = 2f * sqrt(k)
            vx[i] += pushX * WEIGHT
            vy[i] += pushY * WEIGHT
            vx[i] += (-k * (x[i] - tx) - c * vx[i]) * h
            vy[i] += (-k * (y[i] - ty) - c * vy[i]) * h
            x[i] += vx[i] * h
            y[i] += vy[i] * h
            val out = hypot(x[i], y[i])
            val limit = REACH_DP * unit
            if (out > limit) {
                x[i] *= limit / out
                y[i] *= limit / out
            }
            if (hypot(x[i], y[i]) > 1f * unit || hypot(vx[i], vy[i]) > 10f * unit) still = false
        }
        if (still && goal < 0.01f && parted < 0.02f) reset() else gathered = false
    }

    companion object {
        const val COUNT = 6
        /** No part gets further from the drop's center; the window leaves room for this. */
        const val REACH_DP = 130f
        private const val HOLD_S = 0.9f
        private const val WEIGHT = 0.35f
        private const val RADIUS_DP = 58f
        private const val SLOW_DP_S = 25f
        private const val FAST_DP_S = 230f

        /** Radii as parts of the drop's. */
        val SIZE = floatArrayOf(0.52f, 0.45f, 0.34f, 0.27f, 0.2f, 0.17f)

        /** Where they lie when fully parted, behind the drop and to its side, in its radii. */
        private val ALONG = floatArrayOf(1.15f, 0.72f, 1.52f, 0.35f, 2f, 1.3f)
        private val ACROSS = floatArrayOf(-0.42f, 0.92f, 0.44f, -1f, -0.2f, 1.2f)

        /** Small ones follow a little quicker. */
        private val STIFFNESS = floatArrayOf(190f, 230f, 160f, 260f, 140f, 180f)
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
     * [phase] moves the wobble of the circles, which are eggs and soft triangles rather than circles.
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
        phase: Float,
        loop: (px: FloatArray, py: FloatArray, n: Int) -> Unit,
    ) {
        var half = radius * 1.65f
        for (i in 0 until count) half = maxOf(half, maxOf(kotlin.math.abs(x[i]), kotlin.math.abs(y[i])) + r[i] * 1.25f + bridge)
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
                var v = d - radius * (if (d > radius * 0.4f && d < radius * 1.7f) shape(px, py) else 1f)
                for (n in 0 until count) {
                    val qx = px - x[n]
                    val qy = py - y[n]
                    val q = hypot(qx, qy)
                    v = smin(v, q - r[n] * (if (q > r[n] * 0.5f && q < r[n] * 1.6f) bulge(qx / q, qy / q, phase + n * 2.3f) else 1f), bridge)
                }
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

    /** Two and three waves around, from the direction alone (no angle needed). */
    private fun bulge(u: Float, v: Float, p: Float): Float {
        val two = (u * u - v * v) * cos(p) + 2f * u * v * sin(p)
        val three = (u * u * u - 3f * u * v * v) * sin(p * 0.7f + 1f) + (3f * u * u * v - v * v * v) * cos(p * 0.7f + 1f)
        return 1f + 0.09f * two + 0.1f * three
    }

    private fun smin(a: Float, b: Float, k: Float): Float {
        val h = maxOf(k - kotlin.math.abs(a - b), 0f) / k
        return minOf(a, b) - h * h * k * 0.25f
    }
}
