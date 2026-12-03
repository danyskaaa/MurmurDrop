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
import androidx.compose.ui.geometry.Rect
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
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalView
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
internal fun WaterSphere(motion: SphereMotion, accent: Color, danger: Color, radius: Float, modifier: Modifier = Modifier, silence: () -> Float = { 0f }, backdrop: Backdrop? = null) {
    val view = LocalView.current
    val onScreen = remember { IntArray(2) }
    val paths = remember { SpherePaths() }
    Canvas(
        modifier.graphicsLayer {
            alpha = (motion.presence * 3f).coerceIn(0f, 1f) * smooth(motion.intact)
            compositingStrategy = CompositingStrategy.Offscreen // the light inside blends with the water only
        },
    ) {
        val r = radius * motion.presence.coerceAtLeast(0f) * (0.55f + 0.45f * motion.intact)
        if (r < 1f) return@Canvas
        // The canvas fills the overlay window, so the view's place is the canvas's.
        view.getLocationOnScreen(onScreen)
        val at = Offset(center.x + motion.x, center.y + motion.y)
        // Longer along its path the faster it moves, keeping its volume.
        val speed = hypot(motion.vx, motion.vy) / radius
        val stretch = (speed * 0.012f).coerceAtMost(0.2f)
        val heading = if (stretch > 0.001f) atan2(motion.vy, motion.vx) * 180f / PI.toFloat() else 0f
        rotate(heading, at) {
            scale(1f + stretch, 1f - 0.6f * stretch, at) {
                rotate(-heading, at) { drawSphere(motion, at, r, accent, danger, paths, silence(), backdrop?.layers.orEmpty(), Offset(onScreen[0] + at.x, onScreen[1] + at.y)) }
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
    val disc = Path()
    val lens = LensMesh()
}

private fun DrawScope.drawSphere(m: SphereMotion, c: Offset, r: Float, accent: Color, danger: Color, paths: SpherePaths, silence: Float, behind: List<Backdrop.Layer>, screen: Offset) {
    val t = m.flow
    val lv = m.level
    val pr = m.star
    // Processing: the water's color drifts between cyan and violet.
    val drift = sin(t * 1.1f)
    val shifted = if (drift > 0f) lerp(accent, Cyan, 0.6f * drift) else lerp(accent, Violet, -0.75f * drift)
    // Cool blue whatever the accent, only leaning towards it.
    val tint = lerp(lerp(lerp(Ice, accent, 0.35f), shifted, 0.7f * pr), danger, m.danger * 0.85f)
    val light = lerp(tint, Color.White, 0.55f)

    // Soft shadow on the app below, around the glass only.
    val shadowAt = Offset(c.x, c.y + r * 0.1f)
    drawCircle(
        Brush.radialGradient(0f to Color.Transparent, 0.68f to Color.Transparent, 0.75f to Color.Black.copy(alpha = 0.13f), 1f to Color.Transparent, center = shadowAt, radius = r * 1.2f),
        r * 1.2f,
        shadowAt,
    )

    // Outline: almost a perfect ball, trembling slightly with the voice; nine turning lobes while processing.
    val body = paths.body
    body.rewind()
    for (i in 0 until OUTLINE) {
        val a = i * TURN / OUTLINE
        val k = 0.98f * (
            1f + (0.004f + 0.012f * lv) * sin(3 * a + t * 2.1f) + (0.003f + 0.01f * lv) * sin(5 * a - t * 2.9f) + 0.022f * pr * (cos(9 * (a - t * 0.9f)) - 1f)
            )
        val x = c.x + cos(a) * r * k
        val y = c.y + sin(a) * r * k
        if (i == 0) body.moveTo(x, y) else body.lineTo(x, y)
    }
    body.close()

    /** Height of the horizon at [q] (-1..1 across): nearly level, rippling with the voice, still at the rim. */
    fun horizon(q: Float): Float {
        val ripple = (0.008f + 0.04f * lv) * sin(q * 4.2f + t * 2.4f) + (0.004f + 0.02f * lv) * sin(q * 8f - t * 3.1f)
        return c.y + r * (0.02f + 0.03f * q * q + ripple * (1f - q * q).coerceAtLeast(0f))
    }
    val inner = paths.inner
    val edge = r * LENS_EDGE
    fun half(up: Boolean) {
        val end = if (up) c.y - r else c.y + r
        inner.rewind()
        inner.moveTo(c.x - r, end)
        for (i in 0..BAND) {
            val q = i * 2f / BAND - 1f
            inner.lineTo(c.x + q * r, horizon(q))
        }
        inner.lineTo(c.x + r, end)
        inner.close()
    }

    clipPath(body) {
        // The screen behind, bent by the glass. Without it the real screen shows through, unbent.
        if (behind.isNotEmpty()) {
            drawIntoCanvas { paths.lens.draw(it.nativeCanvas, behind, c.x, c.y, screen.x, screen.y, r * 1.01f, t, lv) }
        }
        paths.disc.rewind()
        paths.disc.addOval(Rect(c, edge))
        clipPath(paths.disc) {
            // Dark above the horizon, cool blue light below it; both let the screen through.
            half(up = true)
            drawPath(
                inner,
                Brush.verticalGradient(
                    0f to lerp(Ink, tint, 0.18f).copy(alpha = 0.72f),
                    0.7f to Ink.copy(alpha = 0.6f),
                    1f to lerp(Ember, danger, 0.5f * m.danger).copy(alpha = 0.55f),
                    startY = c.y - edge, endY = c.y,
                ),
            )
            half(up = false)
            drawPath(
                inner,
                Brush.verticalGradient(
                    0f to light.copy(alpha = 0.6f),
                    0.25f to tint.copy(alpha = 0.46f),
                    1f to lerp(tint, Ink, 0.35f).copy(alpha = 0.52f),
                    startY = c.y, endY = c.y + edge,
                ),
            )
            // Specks drifting outwards, drawn out along the bend of the glass.
            for (n in 0 until SPECKS) {
                val a = n * 2.399963f + sin(t * 0.17f + n) * 0.25f
                val p = 0.08f + 0.72f * sqrt(frac(n * 0.618034f + t * 0.012f))
                val long = 0.004f + 0.07f * p * p * p
                val glow = (0.16f + 0.3f * frac(n * 0.75f)) * (0.65f + 0.35f * sin(t * 2f + n * 1.9f)) *
                    (1f + 0.6f * lv) * ((LENS_EDGE - p) * 12f).coerceIn(0f, 1f)
                drawLine(
                    if (n % 3 == 0) light else Sand,
                    Offset(c.x + cos(a) * r * p, c.y + sin(a) * r * p),
                    Offset(c.x + cos(a) * r * (p + long), c.y + sin(a) * r * (p + long)),
                    strokeWidth = r * (0.012f + 0.014f * p),
                    cap = StrokeCap.Round,
                    alpha = glow.coerceIn(0f, 1f),
                    blendMode = BlendMode.Screen,
                )
            }
            // Syllables travel outwards as rings.
            for (age in m.rings) {
                val p = age / 0.8f
                if (p < 1f) drawCircle(light, r * (0.15f + 0.7f * p), c, alpha = 0.26f * (1f - p), style = Stroke(r * 0.05f * (1f - 0.5f * p)), blendMode = BlendMode.Screen)
            }
        }
        // The thick rim of the glass: bronze above, smoke below.
        drawPath(
            body,
            Brush.verticalGradient(
                0f to lerp(Bronze, danger, 0.4f * m.danger).copy(alpha = 0.62f),
                0.35f to Bronze.copy(alpha = 0.5f),
                0.6f to Color(0xFF6E8282).copy(alpha = 0.4f),
                1f to Color(0xFF2C343C).copy(alpha = 0.72f),
                startY = c.y - r, endY = c.y + r,
            ),
            style = Stroke(r * 0.34f),
        )
        drawArc(Ink, 180f, 180f, false, Offset(c.x - edge, c.y - edge), Size(edge * 2f, edge * 2f), alpha = 0.28f, style = Stroke(r * 0.05f))
        // Light caught along the inside of the rim below.
        fun crescent(width: Float, alpha: Float) = drawArc(
            Brush.verticalGradient(
                0f to light.copy(alpha = 0f),
                0.35f to lerp(light, Color.White, 0.6f).copy(alpha = alpha * 0.7f),
                1f to Color.White.copy(alpha = alpha),
                startY = c.y - r * 0.08f, endY = c.y + r * 0.5f,
            ),
            -6f, 192f, false, Offset(c.x - r * 0.84f, c.y - r * 0.84f), Size(r * 1.68f, r * 1.68f), style = Stroke(r * width, cap = StrokeCap.Round),
        )
        crescent(0.2f, 0.16f)
        crescent(0.13f, 0.35f)
        crescent(0.075f, 0.95f)
        // The horizon: white, warm above and blue below, thinning towards the rim.
        fun band(thick: Float, color: Color, alpha: Float, below: Float) {
            inner.rewind()
            for (side in 0..1) {
                for (i in 0..BAND) {
                    val q = (if (side == 0) i * 2f / BAND - 1f else 1f - i * 2f / BAND) * 0.84f
                    val w = thick * r * (1f - q * q * 0.9f) * (if (side == 0) -1f else 1f)
                    val px = c.x + q * r
                    val py = horizon(q) + below * r + w
                    if (side == 0 && i == 0) inner.moveTo(px, py) else inner.lineTo(px, py)
                }
            }
            inner.close()
            drawPath(
                inner,
                Brush.horizontalGradient(
                    0f to color.copy(alpha = 0f),
                    0.3f to color.copy(alpha = alpha),
                    0.7f to color.copy(alpha = alpha),
                    1f to color.copy(alpha = 0f),
                    startX = c.x - r * 0.84f, endX = c.x + r * 0.84f,
                ),
            )
        }
        band(0.1f, Color(0xFFFF9650), 0.16f, -0.05f)
        band(0.05f, Color(0xFFFFB478), 0.4f, -0.03f)
        band(0.13f, light, 0.3f, 0.06f)
        band(0.07f, lerp(light, Color.White, 0.5f), 0.5f, 0.02f)
        band(0.034f + 0.012f * lv, Color.White, 1f, 0f)
        // Fine highlight around the outside.
        drawPath(
            body,
            Brush.verticalGradient(
                0f to Color(0xFFFFF0D7).copy(alpha = 0.95f),
                0.4f to Color(0xFFC8EBE6).copy(alpha = 0.6f),
                1f to Color.White.copy(alpha = 0.35f),
                startY = c.y - r, endY = c.y + r,
            ),
            style = Stroke(r * 0.06f),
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

private val Ink = Color(0xFF100814)
private val Ember = Color(0xFF462418)
private val Bronze = Color(0xFFA5835A)
private val Sand = Color(0xFFF5EECD)
private val Ice = Color(0xFF6082FA)
private val Violet = Color(0xFF7C4DFF)
private val Cyan = Color(0xFF22D3EE)
private const val TURN = (2.0 * PI).toFloat()
private const val OUTLINE = 120
private const val BAND = 32
private const val SPECKS = 70
