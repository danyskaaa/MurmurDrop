package com.example.voiceflow.ui.overlay

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin

/**
 * The finger on the sphere, written by the window (raw screen coordinates, so nothing the overlay
 * does feeds back into it) and read by the sphere's physics.
 */
@Stable
class SphereTouch {
    var held by mutableStateOf(false)

    /** Finger travel since it grabbed the sphere, in px. */
    var dx by mutableFloatStateOf(0f)
    var dy by mutableFloatStateOf(0f)

    /** Letting go now cancels. */
    var armed by mutableStateOf(false)

    /** Downward speed (px/s) with which the sphere was thrown away; only with [dropped]. */
    var throwSpeed = 0f
    var dropped by mutableStateOf(false)

    fun reset() {
        held = false
        dx = 0f
        dy = 0f
        armed = false
        dropped = false
        throwSpeed = 0f
    }
}

/**
 * The sphere's body in motion, stepped once per display frame. The window itself never moves while
 * recording: the sphere is drawn away from its place and always returns to exactly zero.
 */
@Stable
internal class SphereMotion {
    var x by mutableFloatStateOf(0f)
        private set
    var y by mutableFloatStateOf(0f)
        private set

    /** 0 = not there, 1 = full size. */
    var presence by mutableFloatStateOf(0f)
        private set

    /** 1 = intact, 0 = fallen away. */
    var intact by mutableFloatStateOf(1f)
        private set
    var star by mutableFloatStateOf(0f)
        private set
    var danger by mutableFloatStateOf(0f)
        private set
    var level by mutableFloatStateOf(0f)
        private set

    /** Phase of everything that flows, in seconds; runs faster with the voice. */
    var flow by mutableFloatStateOf(0f)
        private set

    /** Age in seconds of the latest rings, youngest first. */
    val rings = FloatArray(RINGS) { 9f }
    var vx = 0f
        private set
    var vy = 0f
        private set
    private var vPresence = 0f
    private var falling = false

    val atRest get() = presence <= 0f

    /** A new recording: whatever was still falling away is forgotten. */
    fun begin() {
        falling = false
        intact = 1f
        x = 0f
        y = 0f
        vx = 0f
        vy = 0f
        vPresence = 0f
        rings[0] = 0f
    }

    fun step(dt: Float, active: Boolean, processing: Boolean, voice: Float, touch: SphereTouch, unit: Float) {
        var left = dt
        while (left > 0f) {
            val h = minOf(left, 0.004f)
            left -= h
            if (!active && touch.dropped && !falling && presence > 0f) {
                falling = true
                vy = maxOf(vy, touch.throwSpeed.coerceAtMost(2200f * unit), 260f * unit)
            }
            if (falling) {
                vy += 2600f * unit * h
                y = (y + vy * h).coerceAtMost(MAX_FALL_DP * unit)
                x += vx * h
                vx *= 1f - 4f * h
                intact = (intact - h / FALL_S).coerceAtLeast(0f)
                if (intact <= 0f) presence = 0f
            } else {
                val tx = if (touch.held) rubber(touch.dx, 14f * unit) else 0f
                val ty = if (touch.held) (if (touch.dy > 0f) rubber(touch.dy, 150f * unit) else rubber(touch.dy, 16f * unit)) else 0f
                val k = if (touch.held) 1400f else 260f
                val c = 2f * (if (touch.held) 0.75f else 0.42f) * kotlin.math.sqrt(k)
                vx += (-k * (x - tx) - c * vx) * h
                vy += (-k * (y - ty) - c * vy) * h
                x += vx * h
                y += vy * h
                if (!touch.held && abs(x) + abs(y) < 0.3f && abs(vx) + abs(vy) < 4f) {
                    x = 0f
                    y = 0f
                    vx = 0f
                    vy = 0f
                }
                // Swells out of the mic on a soft spring; leaves without a bounce.
                val goal = if (active) 1f else 0f
                val pk = if (active) 230f else 420f
                val pc = 2f * (if (active) 0.55f else 1f) * kotlin.math.sqrt(pk)
                vPresence += (-pk * (presence - goal) - pc * vPresence) * h
                presence += vPresence * h
                if (!active && presence < 0.01f) {
                    presence = 0f
                    vPresence = 0f
                    x = 0f
                    y = 0f
                    vx = 0f
                    vy = 0f
                }
            }
        }
        fun ease(now: Float, goal: Float, rate: Float) = now + (goal - now) * (1f - kotlin.math.exp(-rate * dt))
        val before = level
        level = ease(level, voice, if (voice > level) 22f else 6f)
        star = ease(star, if (processing) 1f else 0f, 5f)
        danger = ease(danger, if (touch.armed || falling) 1f else 0f, 12f)
        flow = (flow + dt * (1f + 0.9f * level + 0.8f * star)) % 1000f
        for (i in rings.indices) rings[i] += dt
        // A ring for each syllable that sets in clearly.
        if (level - before > 0.045f && level > 0.35f && rings[0] > 0.28f) {
            for (i in rings.lastIndex downTo 1) rings[i] = rings[i - 1]
            rings[0] = 0f
        }
    }

    private fun rubber(v: Float, limit: Float): Float = v / (1f + abs(v) / limit)

    companion object {
        const val RINGS = 3
        private const val FALL_S = 0.42f
        private const val MAX_FALL_DP = 120f
    }
}

/** Runs [SphereMotion] while there is anything to see, and not a frame longer. */
@Composable
internal fun rememberSphereMotion(
    active: Boolean,
    processing: Boolean,
    level: () -> Float,
    touch: SphereTouch,
    unit: Float,
    startKey: Any?,
): SphereMotion {
    val motion = remember { SphereMotion() }
    val isProcessing by rememberUpdatedState(processing)
    val voice by rememberUpdatedState(level)
    LaunchedEffect(startKey) { if (startKey != null) motion.begin() }
    LaunchedEffect(active) {
        var last = 0L
        while (active || !motion.atRest) {
            withFrameNanos { now ->
                val dt = if (last == 0L) 1f / 60f else ((now - last) / 1e9f).coerceIn(0f, 0.05f)
                last = now
                motion.step(dt, active, isProcessing, voice(), touch, unit)
            }
        }
    }
    return motion
}

/** The sphere, drawn around the center of its box. [radius] in px; the box must leave room around it. */
@Composable
internal fun WaterSphere(motion: SphereMotion, accent: Color, danger: Color, radius: Float, modifier: Modifier = Modifier, silence: () -> Float = { 0f }) {
    val paths = remember { SpherePaths() }
    Canvas(
        modifier.graphicsLayer {
            alpha = (motion.presence * 3f).coerceIn(0f, 1f) * smooth(motion.intact)
            compositingStrategy = CompositingStrategy.Offscreen // the light inside blends with the water only
        },
    ) {
        val r = radius * motion.presence.coerceAtLeast(0f) * (0.55f + 0.45f * motion.intact)
        if (r < 1f) return@Canvas
        val at = Offset(center.x + motion.x, center.y + motion.y)
        // Longer along its path the faster it moves, keeping its volume.
        val speed = hypot(motion.vx, motion.vy) / radius
        val stretch = (speed * 0.014f).coerceAtMost(0.3f)
        val heading = if (stretch > 0.001f) atan2(motion.vy, motion.vx) * 180f / PI.toFloat() else 0f
        rotate(heading, at) {
            scale(1f + stretch, 1f - 0.6f * stretch, at) {
                rotate(-heading, at) { drawSphere(motion, at, r, accent, danger, paths, silence()) }
            }
        }
        if (motion.intact < 1f) {
            // Droplets torn off on the way down.
            val gone = 1f - motion.intact
            for (i in 0 until 4) {
                val side = (i - 1.5f) * 0.5f
                val from = Offset(at.x + side * r * (0.8f + 1.6f * gone), at.y - r * (0.5f + gone * (1.1f + 0.5f * (i % 2))))
                drawCircle(lerp(accent, danger, motion.danger), r * (0.2f - 0.03f * i) * (0.4f + 0.6f * motion.intact), from, alpha = 0.85f)
            }
        }
    }
}

private class SpherePaths {
    val body = Path()
    val inner = Path()
}

private fun DrawScope.drawSphere(m: SphereMotion, c: Offset, r: Float, accent: Color, danger: Color, paths: SpherePaths, silence: Float) {
    val t = m.flow
    val lv = m.level
    val pr = m.star
    // Processing: the water's color drifts between cyan and violet.
    val drift = sin(t * 1.1f)
    val shifted = if (drift > 0f) lerp(accent, Cyan, 0.6f * drift) else lerp(accent, Violet, -0.75f * drift)
    val base = lerp(lerp(accent, shifted, pr), danger, m.danger * 0.9f)
    val deep = lerp(base, Navy, 0.5f)
    val light = lerp(base, Color.White, 0.62f)

    // Soft shadow on the app below.
    val shadowAt = Offset(c.x, c.y + r * 0.12f)
    drawCircle(
        Brush.radialGradient(0f to Color.Black.copy(alpha = 0.26f), 0.8f to Color.Black.copy(alpha = 0.16f), 1f to Color.Transparent, center = shadowAt, radius = r * 1.1f),
        r * 1.1f,
        shadowAt,
    )

    // Outline: a resting wobble, livelier with the voice; nine turning lobes while processing.
    val body = paths.body
    body.rewind()
    for (i in 0 until OUTLINE) {
        val a = i * TURN / OUTLINE
        val k = 0.95f * (
            1f + (0.012f + 0.03f * lv) * sin(3 * a + t * 2.1f) + (0.008f + 0.024f * lv) * sin(5 * a - t * 2.9f) +
                0.014f * lv * sin(8 * a + t * 4.3f) + 0.04f * pr * (cos(9 * (a - t * 0.9f)) - 1f)
            )
        val x = c.x + cos(a) * r * k
        val y = c.y + sin(a) * r * k
        if (i == 0) body.moveTo(x, y) else body.lineTo(x, y)
    }
    body.close()

    val topLeft = Offset(c.x - r * 1.2f, c.y - r * 1.2f)
    val box = Size(r * 2.4f, r * 2.4f)
    clipPath(body) {
        // Clear in the middle, dense at the edge, like a ball of water.
        drawRect(
            Brush.radialGradient(
                0f to light.copy(alpha = 0.84f),
                0.45f to base.copy(alpha = 0.86f),
                0.8f to lerp(base, deep, 0.6f).copy(alpha = 0.95f),
                1f to deep.copy(alpha = 0.98f),
                center = Offset(c.x + r * 0.12f, c.y + r * 0.22f),
                radius = r * 1.15f,
            ),
            topLeft, box,
        )
        // Swells inside.
        val inner = paths.inner
        for (l in 0..1) {
            inner.rewind()
            inner.moveTo(c.x - r * 1.1f, c.y + r * 1.1f)
            for (i in 0..24) {
                val q = i / 24f
                inner.lineTo(
                    c.x - r * 1.1f + q * r * 2.2f,
                    c.y + r * (0.12f + 0.3f * l) + r * (0.07f + 0.12f * lv) * sin(q * 7f + (if (l == 1) -1 else 1) * t * 2.2f + l * 2f),
                )
            }
            inner.lineTo(c.x + r * 1.1f, c.y + r * 1.1f)
            inner.close()
            drawPath(inner, if (l == 1) deep else light, alpha = if (l == 1) 0.2f else 0.14f)
        }
        // Caustics: the net of light a moving surface throws into water.
        for (n in 0 until CAUSTICS) {
            val turn = n * 2.4f + t * 0.25f
            val d = r * (0.2f + (0.1f * n) % 0.4f)
            val ox = c.x + cos(turn) * d
            val oy = c.y + r * 0.2f + sin(turn) * d * 0.8f
            inner.rewind()
            for (i in 0 until 36) {
                val a = i * TURN / 36
                val rr = r * (0.27f + 0.05f * sin(3 * a + t * 1.6f + n) + 0.045f * sin(2 * a - t * 1.1f + n * 2) + 0.04f * lv * sin(5 * a + t * 5f))
                val x = ox + cos(a) * rr * 1.1f
                val y = oy + sin(a) * rr * 0.8f
                if (i == 0) inner.moveTo(x, y) else inner.lineTo(x, y)
            }
            inner.close()
            drawPath(inner, light, alpha = 0.1f + 0.06f * lv + 0.05f * pr, style = Stroke(r * 0.1f), blendMode = BlendMode.Screen)
            drawPath(inner, Color.White, alpha = 0.15f + 0.12f * lv + 0.08f * pr, style = Stroke(r * 0.03f), blendMode = BlendMode.Screen)
        }
        // Light gathered by the sphere on the side away from the lamp.
        val pool = Offset(c.x + r * 0.34f + r * 0.05f * sin(t), c.y + r * 0.5f)
        drawCircle(
            Brush.radialGradient(0f to lerp(light, Color.White, 0.6f).copy(alpha = 0.75f), 0.4f to light.copy(alpha = 0.35f), 1f to light.copy(alpha = 0f), center = pool, radius = r * 0.55f),
            r * 0.55f, pool, blendMode = BlendMode.Screen,
        )
        // Syllables travel outwards as rings.
        for (age in m.rings) {
            val p = age / 0.8f
            if (p < 1f) drawCircle(Color.White, r * (0.15f + 0.85f * p), c, alpha = 0.3f * (1f - p), style = Stroke(r * 0.07f * (1f - 0.5f * p)), blendMode = BlendMode.Screen)
        }
        // Sky reflected in the upper half.
        drawOval(
            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.5f), Color.Transparent), startY = c.y - r * 0.95f, endY = c.y - r * 0.06f),
            Offset(c.x - r * 0.72f, c.y - r * 0.92f), Size(r * 1.44f, r * 0.84f),
        )
        drawRect(
            Brush.radialGradient(0.78f to deep.copy(alpha = 0f), 0.95f to deep.copy(alpha = 0.5f), 1f to deep.copy(alpha = 0.6f), center = c, radius = r),
            topLeft, box,
        )
        drawPath(
            body,
            Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.9f),
                0.35f to Color.White.copy(alpha = 0.12f),
                0.65f to light.copy(alpha = 0.15f),
                1f to lerp(light, Color.White, 0.4f).copy(alpha = 0.9f),
                start = Offset(c.x - r * 0.7f, c.y - r * 0.8f),
                end = Offset(c.x + r * 0.7f, c.y + r * 0.8f),
            ),
            style = Stroke(r * 0.07f),
        )
        // The lamp itself, and a second glint.
        val lamp = Offset(c.x - r * 0.36f, c.y - r * 0.48f)
        drawCircle(
            Brush.radialGradient(0f to Color.White.copy(alpha = 0.95f), 0.45f to Color.White.copy(alpha = 0.6f), 1f to Color.Transparent, center = lamp, radius = r * 0.26f),
            r * 0.26f, lamp,
        )
        drawCircle(Color.White, r * 0.045f, Offset(c.x - r * 0.58f, c.y - r * 0.16f), alpha = 0.9f)
    }
    // Silence running out: an arc of light closes around the rim before it confirms by itself.
    if (silence > 0f) {
        drawArc(
            Color.White,
            startAngle = -90f,
            sweepAngle = 360f * silence,
            useCenter = false,
            topLeft = Offset(c.x - r * 0.9f, c.y - r * 0.9f),
            size = Size(r * 1.8f, r * 1.8f),
            alpha = 0.85f,
            style = Stroke(r * 0.07f, cap = StrokeCap.Round),
        )
    }
}

private fun smooth(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

private val Navy = Color(0xFF04123A)
private val Violet = Color(0xFF7C4DFF)
private val Cyan = Color(0xFF22D3EE)
private const val TURN = (2.0 * PI).toFloat()
private const val OUTLINE = 120
private const val CAUSTICS = 6
