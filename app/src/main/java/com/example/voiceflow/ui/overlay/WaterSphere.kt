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
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.hypot
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * The finger on the sphere, written by the window (raw screen coordinates, so nothing the overlay
 * does feeds back into it) and read by the sphere's physics.
 */
@Stable
class SphereTouch {
    var held by mutableStateOf(false)

    /** Speed of the window the sphere travels in, px/s: it stretches along its way. */
    var vx = 0f
    var vy = 0f

    /** Letting go now cancels. */
    var armed by mutableStateOf(false)

    /** Downward speed (px/s) with which the sphere was thrown away; only with [dropped]. */
    var throwSpeed = 0f
    var dropped by mutableStateOf(false)

    fun reset() {
        held = false
        vx = 0f
        vy = 0f
        armed = false
        dropped = false
        throwSpeed = 0f
    }
}

/**
 * The sphere's body in motion, stepped once per display frame. Dragging moves the
 * window (see [OverlayWindow]), so the sphere stays at its exact center; only a dropped one leaves it.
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
                // Only for the stretch; eased so that single touch samples don't show.
                val follow = minOf(1f, 18f * h)
                vx += (touch.vx - vx) * follow
                vy += (touch.vy - vy) * follow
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
        val stretch = (speed * 0.012f).coerceAtMost(0.2f)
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
    // Cool blue whatever the accent, only leaning towards it.
    val tint = lerp(lerp(lerp(Ice, accent, 0.35f), shifted, 0.7f * pr), danger, m.danger * 0.85f)
    val light = lerp(tint, Color.White, 0.55f)

    // Soft shadow on the app below.
    val shadowAt = Offset(c.x, c.y + r * 0.12f)
    drawCircle(
        Brush.radialGradient(0f to Color.Black.copy(alpha = 0.26f), 0.8f to Color.Black.copy(alpha = 0.16f), 1f to Color.Transparent, center = shadowAt, radius = r * 1.1f),
        r * 1.1f,
        shadowAt,
    )

    // Outline: almost a perfect ball, trembling slightly with the voice; nine turning lobes while processing.
    val body = paths.body
    body.rewind()
    for (i in 0 until OUTLINE) {
        val a = i * TURN / OUTLINE
        val k = 0.95f * (
            1f + (0.004f + 0.012f * lv) * sin(3 * a + t * 2.1f) + (0.003f + 0.01f * lv) * sin(5 * a - t * 2.9f) + 0.04f * pr * (cos(9 * (a - t * 0.9f)) - 1f)
            )
        val x = c.x + cos(a) * r * k
        val y = c.y + sin(a) * r * k
        if (i == 0) body.moveTo(x, y) else body.lineTo(x, y)
    }
    body.close()

    val topLeft = Offset(c.x - r * 1.2f, c.y - r * 1.2f)
    val box = Size(r * 2.4f, r * 2.4f)
    /** Height of the horizon at [q] (-1..1 across): nearly level, rippling with the voice, still at the rim. */
    fun horizon(q: Float): Float {
        val ripple = (0.01f + 0.045f * lv) * sin(q * 4.2f + t * 2.4f) + (0.005f + 0.028f * lv) * sin(q * 8f - t * 3.1f)
        return c.y + r * (0.02f + 0.035f * q * q + ripple * (1f - q * q).coerceAtLeast(0f))
    }

    clipPath(body) {
        val inner = paths.inner
        // The dark upper half.
        drawRect(
            Brush.verticalGradient(
                0f to lerp(Ink, tint, 0.16f),
                0.5f to Ink,
                0.88f to lerp(Ink, tint, 0.12f),
                1f to lerp(Ink, tint, 0.34f),
                startY = c.y - r, endY = c.y + r * 0.1f,
            ),
            topLeft, box, alpha = 0.98f,
        )
        // The lit lower half.
        inner.rewind()
        inner.moveTo(c.x - r * 1.1f, c.y + r * 1.2f)
        for (i in 0..BAND) {
            val q = (i * 2f / BAND - 1f) * 1.1f
            inner.lineTo(c.x + q * r, horizon(q))
        }
        inner.lineTo(c.x + r * 1.1f, c.y + r * 1.2f)
        inner.close()
        drawPath(
            inner,
            Brush.verticalGradient(
                0f to light,
                0.18f to tint,
                0.55f to lerp(tint, Ink, 0.55f),
                1f to lerp(tint, Ink, 0.78f),
                startY = c.y, endY = c.y + r,
            ),
            alpha = 0.98f,
        )
        // Light gathered at the bottom, and the glow the horizon throws both ways.
        val pool = Offset(c.x, c.y + r * 0.95f)
        drawCircle(Brush.radialGradient(listOf(light.copy(alpha = 0.45f), light.copy(alpha = 0f)), pool, r * 0.75f), r * 0.75f, pool, blendMode = BlendMode.Screen)
        scale(1f, 0.3f, c) {
            drawCircle(Brush.radialGradient(listOf(light.copy(alpha = 0.4f + 0.2f * lv), light.copy(alpha = 0f)), c, r * 0.75f), r * 0.75f, c, blendMode = BlendMode.Screen)
        }
        // Specks circling inside, each on its own latitude; the near ones are larger and brighter.
        for (n in 0 until SPECKS) {
            val lat = (frac(n * 0.7548777f + 0.3f) * 2f - 1f) * 0.88f
            val own = frac(n * 0.5698403f + 0.7f)
            val ring = sqrt(1f - lat * lat) * 0.86f * (0.45f + 0.55f * own)
            // Whole turns per 1000 s, the period of the flow's phase.
            val a = frac(n * 0.618034f) * TURN + t * TURN * (25 + (own * 50f).toInt()) / 1000f
            val near = (sin(a) + 1f) / 2f
            val glow = (0.18f + 0.5f * near) * (0.55f + 0.45f * sin(t * 2.2f + n * 1.9f)) * (1f + 0.6f * lv)
            drawCircle(
                if (n % 3 == 0) light else Color.White,
                r * (0.009f + 0.016f * near) * (if (n % 9 == 0) 1.7f else 1f),
                Offset(c.x + r * cos(a) * ring, c.y + r * (lat * 0.86f + 0.04f * sin(t * 1.3f + n))),
                alpha = glow.coerceIn(0f, 1f),
                blendMode = BlendMode.Screen,
            )
        }
        // Syllables travel outwards as rings.
        for (age in m.rings) {
            val p = age / 0.8f
            if (p < 1f) drawCircle(light, r * (0.15f + 0.85f * p), c, alpha = 0.28f * (1f - p), style = Stroke(r * 0.05f * (1f - 0.5f * p)), blendMode = BlendMode.Screen)
        }
        // The horizon: a crisp band of light in a soft one, thinning towards the rim.
        fun band(thick: Float, color: Color, alpha: Float, below: Float = 0f) {
            inner.rewind()
            for (side in 0..1) {
                for (i in 0..BAND) {
                    val q = (if (side == 0) i * 2f / BAND - 1f else 1f - i * 2f / BAND) * 0.97f
                    val w = thick * r * (1f - q * q * 0.75f) * (if (side == 0) -1f else 1f)
                    val px = c.x + q * r
                    val py = horizon(q) + below * r + w
                    if (side == 0 && i == 0) inner.moveTo(px, py) else inner.lineTo(px, py)
                }
            }
            inner.close()
            drawPath(
                inner,
                Brush.horizontalGradient(
                    0f to color.copy(alpha = 0.25f * alpha),
                    0.28f to color.copy(alpha = alpha),
                    0.72f to color.copy(alpha = alpha),
                    1f to color.copy(alpha = 0.25f * alpha),
                    startX = c.x - r, endX = c.x + r,
                ),
            )
        }
        band(0.12f, light, 0.22f)
        band(0.065f, lerp(light, Color.White, 0.5f), 0.45f)
        band(0.03f + 0.012f * lv, Color.White, 1f)
        band(0.008f, Color.White, 0.35f, below = 0.16f)
        // The edge of the lens, and a thin rim of light.
        drawRect(
            Brush.radialGradient(0.7f to Ink.copy(alpha = 0f), 0.95f to Ink.copy(alpha = 0.55f), 1f to Ink.copy(alpha = 0.6f), center = c, radius = r),
            topLeft, box,
        )
        drawPath(
            body,
            Brush.linearGradient(
                0f to Color.White.copy(alpha = 0.55f),
                0.35f to Color.White.copy(alpha = 0.1f),
                0.6f to light.copy(alpha = 0.25f),
                1f to light.copy(alpha = 0.9f),
                start = Offset(c.x - r * 0.4f, c.y - r),
                end = Offset(c.x + r * 0.3f, c.y + r),
            ),
            style = Stroke(r * 0.05f),
        )
        drawOval(
            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.28f), Color.Transparent), startY = c.y - r * 0.86f, endY = c.y - r * 0.4f),
            Offset(c.x - r * 0.55f, c.y - r * 0.87f), Size(r * 1.1f, r * 0.54f),
        )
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

private fun frac(v: Float): Float = v - kotlin.math.floor(v)

private fun smooth(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

private val Ink = Color(0xFF03050A)
private val Ice = Color(0xFF60A5FA)
private val Violet = Color(0xFF7C4DFF)
private val Cyan = Color(0xFF22D3EE)
private const val TURN = (2.0 * PI).toFloat()
private const val OUTLINE = 120
private const val BAND = 32
private const val SPECKS = 44
