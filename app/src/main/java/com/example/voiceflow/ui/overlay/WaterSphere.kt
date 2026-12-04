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

    /** From the drop to the finger that draws it like a magnet, px. */
    var pullX = 0f
    var pullY = 0f

    /** The window has room for droplets around the sphere. */
    var roomy = false

    /** Letting go now cancels. */
    var armed by mutableStateOf(false)

    /** Downward speed (px/s) with which the sphere was thrown away; only with [dropped]. */
    var throwSpeed = 0f
    var dropped by mutableStateOf(false)

    fun reset() {
        held = false
        vx = 0f
        vy = 0f
        pullX = 0f
        pullY = 0f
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
    val droplets = Droplets()

    /** Pull of the finger, eased. */
    var pullX = 0f
        private set
    var pullY = 0f
        private set

    /** 0..1: how stirred up the water is; calms down slowly after a move. */
    var slosh = 0f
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
        droplets.reset()
        pullX = 0f
        pullY = 0f
        slosh = 0f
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
            if (touch.roomy && !falling) droplets.step(h, touch.vx, touch.vy, flow, unit) else droplets.step(h, 0f, 0f, flow, unit)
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
        pullX = ease(pullX, touch.pullX, 16f)
        pullY = ease(pullY, touch.pullY, 16f)
        val stir = (hypot(touch.vx, touch.vy) / (420f * unit)).coerceAtMost(1f)
        slosh = ease(slosh, stir, if (stir > slosh) 9f else 2.2f)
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
        val stretch = (speed * 0.026f).coerceAtMost(0.26f) * (1f - 0.75f * motion.droplets.parted)
        val heading = if (stretch > 0.001f) atan2(motion.vy, motion.vx) * 180f / PI.toFloat() else 0f
        rotate(heading, at) {
            scale(1f + stretch, 1f - 0.6f * stretch, at) {
                rotate(-heading, at) { drawSphere(motion, at, r, r / radius, accent, danger, paths, silence(), backdrop?.layers.orEmpty(), Offset(onScreen[0] + at.x, onScreen[1] + at.y)) }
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
    val lens = LensMesh()
    val contour = LiquidContour()
    val dropR = FloatArray(Droplets.COUNT)
    val dropX = FloatArray(Droplets.COUNT)
    val dropY = FloatArray(Droplets.COUNT)
}

private fun DrawScope.drawSphere(m: SphereMotion, c: Offset, whole: Float, scale: Float, accent: Color, danger: Color, paths: SpherePaths, silence: Float, behind: List<Backdrop.Layer>, screen: Offset) {
    val t = m.flow
    val lv = m.level
    val pr = m.star
    // Processing: the water's color drifts between cyan and violet.
    val drift = sin(t * 1.1f)
    val shifted = if (drift > 0f) lerp(accent, Cyan, 0.6f * drift) else lerp(accent, Violet, -0.75f * drift)
    // Cool blue whatever the accent, only leaning towards it.
    val tint = lerp(lerp(lerp(Ice, accent, 0.35f), shifted, 0.7f * pr), danger, m.danger * 0.85f)
    val light = lerp(tint, Color.White, 0.55f)

    // Droplets thrown off while it is carried; the drop gives them part of its water.
    val split = !m.droplets.gathered
    var given = 0f
    if (split) {
        for (i in 0 until Droplets.COUNT) {
            paths.dropX[i] = m.droplets.x[i] * scale
            paths.dropY[i] = m.droplets.y[i] * scale
            paths.dropR[i] = whole * Droplets.SIZE[i]
            val out = smooth((hypot(paths.dropX[i], paths.dropY[i]) / whole - 0.55f) / 0.6f)
            given += Droplets.SIZE[i] * Droplets.SIZE[i] * out
        }
    }
    val r = whole * sqrt(1f - 0.9f * given.coerceAtMost(0.8f))

    // Outline: never a circle; nine turning lobes while processing.
    val body = paths.body
    body.rewind()
    // A puddle: always slowly changing shape; the voice swells it and drives waves around its edge.
    // Breathes while it rests, sloshes while it is moved, and reaches out towards the finger.
    val sl = m.slosh
    val swell = 0.92f * (1f + 0.08f * lv + 0.016f * sin(t * 1.15f))
    val pull = (hypot(m.pullX, m.pullY) / (whole * 0.6f)).coerceAtMost(1f) * 0.24f
    val pullAt = atan2(m.pullY, m.pullX)
    fun reach(a: Float): Float = if (pull < 0.003f) 0f else cos(a - pullAt).coerceAtLeast(0f).let { it * it * it } * pull
    fun shape(a: Float) = swell * (
        1f + (0.032f + 0.03f * lv) * sin(2 * a + t * 0.9f) + (0.03f + 0.075f * lv) * sin(3 * a - t * 1.3f) +
            (0.014f + 0.05f * lv) * sin(4 * a + t * 2.3f + 1f) + 0.045f * lv * sin(5 * a - t * 3.4f) + 0.028f * lv * sin(7 * a + t * 4.6f) +
            0.035f * sl * sin(3 * a + t * 4.2f) + 0.022f * sl * sin(5 * a - t * 5.1f) + reach(a) +
            0.022f * pr * (cos(9 * (a - t * 0.9f)) - 1f)
        )
    if (split) {
        paths.contour.trace(r, { dx, dy -> shape(atan2(dy, dx)) }, paths.dropX, paths.dropY, paths.dropR, Droplets.COUNT, whole * 0.34f, whole * 0.06f, t * 1.6f) { px, py, n ->
            // Through the middles of the grid's corners, rounding them.
            body.moveTo(c.x + (px[n - 1] + px[0]) / 2f, c.y + (py[n - 1] + py[0]) / 2f)
            for (i in 0 until n) {
                val j = (i + 1) % n
                body.quadraticTo(c.x + px[i], c.y + py[i], c.x + (px[i] + px[j]) / 2f, c.y + (py[i] + py[j]) / 2f)
            }
            body.close()
        }
    } else {
        for (i in 0 until OUTLINE) {
            val a = i * TURN / OUTLINE
            val k = shape(a)
            val x = c.x + cos(a) * r * k
            val y = c.y + sin(a) * r * k
            if (i == 0) body.moveTo(x, y) else body.lineTo(x, y)
        }
        body.close()
    }

    /** Height of the horizon at [q] (-1..1 across): nearly level, rippling with the voice, still at the rim. */
    fun horizon(q: Float): Float {
        val ripple = (0.01f + 0.045f * lv) * sin(q * 4.2f + t * 2.4f) + (0.005f + 0.02f * lv) * sin(q * 8f - t * 3.1f)
        return c.y + r * (0.02f + 0.03f * q * q + ripple * (1f - q * q).coerceAtLeast(0f))
    }
    val inner = paths.inner

    clipPath(body) {
        // The screen behind, bent by the water. Without it the real screen shows through, unbent.
        if (behind.isNotEmpty()) {
            if (split) {
                for (i in 0 until Droplets.COUNT) {
                    // A droplet bends the screen by itself once it is clear of the drop.
                    val apart = smooth((hypot(paths.dropX[i], paths.dropY[i]) - r) / paths.dropR[i])
                    if (apart <= 0f) continue
                    val at = Offset(c.x + paths.dropX[i], c.y + paths.dropY[i])
                    drawIntoCanvas {
                        paths.lens.draw(it.nativeCanvas, behind, at.x, at.y, screen.x + paths.dropX[i], screen.y + paths.dropY[i], paths.dropR[i] * 1.2f, t, lv, apart)
                    }
                }
            }
            drawIntoCanvas { paths.lens.draw(it.nativeCanvas, behind, c.x, c.y, screen.x, screen.y, r * 1.02f, t, lv) }
        }
        // Dark above melting into cool blue below; both let the screen through.
        drawRect(
            Brush.verticalGradient(
                0f to lerp(Ink, tint, 0.2f).copy(alpha = 0.62f),
                0.3f to lerp(Ink, tint, 0.08f).copy(alpha = 0.58f),
                0.42f to lerp(Ink, tint, 0.25f).copy(alpha = 0.52f),
                0.5f to lerp(Ink, tint, 0.75f).copy(alpha = 0.46f),
                0.58f to tint.copy(alpha = 0.46f),
                0.75f to tint.copy(alpha = 0.42f),
                1f to lerp(tint, Ink, 0.4f).copy(alpha = 0.52f),
                startY = c.y - r, endY = c.y + r,
            ),
            Offset(c.x - r * 4f, c.y - r * 4f), Size(r * 8f, r * 8f),
        )
        // Specks drifting outwards, each in a faint halo so that none has an edge.
        for (n in 0 until SPECKS) {
            val a = n * 2.399963f + sin(t * 0.17f + n) * 0.25f
            val p = 0.08f + 0.7f * sqrt(frac(n * 0.618034f + t * 0.012f))
            val long = 0.004f + 0.05f * p * p * p
            val glow = (0.08f + 0.2f * frac(n * 0.75f)) * (0.65f + 0.35f * sin(t * 2f + n * 1.9f)) *
                (1f + 0.6f * lv) * ((0.8f - p) * 5f).coerceIn(0f, 1f)
            val from = Offset(c.x + cos(a) * r * p, c.y + sin(a) * r * p)
            val to = Offset(c.x + cos(a) * r * (p + long), c.y + sin(a) * r * (p + long))
            val color = if (n % 3 == 0) light else Sand
            val width = r * (0.01f + 0.011f * p)
            drawLine(color, from, to, width * 2.4f, StrokeCap.Round, alpha = (glow * 0.35f).coerceIn(0f, 1f), blendMode = BlendMode.Screen)
            drawLine(color, from, to, width, StrokeCap.Round, alpha = (glow * 0.8f).coerceIn(0f, 1f), blendMode = BlendMode.Screen)
        }
        // Syllables travel outwards as rings.
        for (age in m.rings) {
            val p = age / 0.8f
            if (p >= 1f) continue
            drawCircle(light, r * (0.15f + 0.65f * p), c, alpha = 0.07f * (1f - p), style = Stroke(r * 0.12f), blendMode = BlendMode.Screen)
            drawCircle(light, r * (0.15f + 0.65f * p), c, alpha = 0.1f * (1f - p), style = Stroke(r * 0.05f), blendMode = BlendMode.Screen)
        }
        // Everything below is blurred by laying many faint shapes, each a bit narrower, on each other.
        // The rim: warm above, smoke blue below, fading inwards.
        val rim = Brush.verticalGradient(
            0f to lerp(Bronze, danger, 0.4f * m.danger).copy(alpha = 0.085f),
            0.4f to Color(0xFFA58C6E).copy(alpha = 0.085f),
            0.65f to Color(0xFF6E8796).copy(alpha = 0.085f),
            1f to Color(0xFF3C4B5F).copy(alpha = 0.085f),
            startY = c.y - r, endY = c.y + r,
        )
        for (k in 1..8) drawPath(body, rim, style = Stroke(r * 0.085f * k))
        // Each droplet has its own light inside.
        if (split) {
            for (i in 0 until Droplets.COUNT) {
                val apart = smooth((hypot(paths.dropX[i], paths.dropY[i]) - r * 0.8f) / paths.dropR[i])
                if (apart <= 0f) continue
                val size = paths.dropR[i]
                val glow = Offset(c.x + paths.dropX[i], c.y + paths.dropY[i] + size * 0.35f)
                drawCircle(Brush.radialGradient(listOf(light.copy(alpha = 0.55f * apart), light.copy(alpha = 0f)), glow, size), size, glow)
                val glint = Offset(c.x + paths.dropX[i] - size * 0.25f, c.y + paths.dropY[i] - size * 0.3f)
                drawCircle(Brush.radialGradient(listOf(Color.White.copy(alpha = 0.6f * apart), Color.Transparent), glint, size * 0.45f), size * 0.45f, glint)
            }
        }
        // Light gathered along the bottom.
        for (k in 0..8) {
            // Along the puddle's own edge, so it bends with it.
            val alpha = 0.04f + 0.011f * k
            drawPath(
                body,
                Brush.verticalGradient(
                    0f to light.copy(alpha = 0f),
                    0.5f to lerp(light, Color.White, 0.6f).copy(alpha = alpha * 0.6f),
                    1f to Color.White.copy(alpha = alpha),
                    startY = c.y - r * 0.05f, endY = c.y + r * 0.7f,
                ),
                style = Stroke(r * (0.62f - 0.04f * k)),
            )
        }
        // The horizon: a glow, warm above, melting into both halves and out towards the rim.
        fun band(thick: Float, color: Color, alpha: Float, below: Float) {
            inner.rewind()
            for (side in 0..1) {
                for (i in 0..BAND) {
                    val u = if (side == 0) i * 2f / BAND - 1f else 1f - i * 2f / BAND
                    val q = u * 0.9f
                    val w = thick * r * (1f - u * u) * (if (side == 0) -1f else 1f)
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
                    0.35f to color.copy(alpha = alpha),
                    0.65f to color.copy(alpha = alpha),
                    1f to color.copy(alpha = 0f),
                    startX = c.x - r * 0.9f, endX = c.x + r * 0.9f,
                ),
            )
        }
        for (k in 0 until 6) band(0.2f - 0.028f * k, Color(0xFFFFAA6E), 0.035f, -0.06f)
        for (k in 0 until 12) band(0.24f - 0.0185f * k + 0.01f * lv, lerp(light, Color.White, k / 12f), 0.055f + 0.006f * k, 0.015f)
    }
    // The outside melts into the screen: the contour itself is erased, less and less inwards.
    // Narrower on small lobes, or nothing would be left of them.
    val feather = 0.022f * (1f - 0.45f * m.droplets.parted)
    for (k in 1..FEATHER) drawPath(body, Color.Black, alpha = 0.2f, style = Stroke(whole * feather * k), blendMode = BlendMode.DstOut)
    // The tiny drops, too small for an outline: soft beads of the same water.
    if (split) {
        for (i in Droplets.COUNT until Droplets.ALL) {
            val shown = smooth((m.droplets.parted - 0.2f) / 0.5f)
            if (shown <= 0f) continue
            val size = whole * Droplets.SIZE[i] * (0.4f + 0.6f * shown)
            val at = Offset(c.x + m.droplets.x[i] * scale, c.y + m.droplets.y[i] * scale)
            drawCircle(
                Brush.radialGradient(
                    0f to lerp(tint, Color.White, 0.25f).copy(alpha = 0.6f * shown),
                    0.6f to tint.copy(alpha = 0.5f * shown),
                    1f to tint.copy(alpha = 0f),
                    center = at, radius = size * 1.25f,
                ),
                size * 1.25f, at,
            )
        }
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
            alpha = 0.3f,
            style = Stroke(r * 0.1f, cap = StrokeCap.Round),
        )
        drawArc(
            Color.White,
            startAngle = -90f,
            sweepAngle = 360f * silence,
            useCenter = false,
            topLeft = Offset(c.x - r * 0.9f, c.y - r * 0.9f),
            size = Size(r * 1.8f, r * 1.8f),
            alpha = 0.7f,
            style = Stroke(r * 0.04f, cap = StrokeCap.Round),
        )
    }
}

private fun frac(v: Float): Float = v - kotlin.math.floor(v)

private fun smooth(t: Float): Float = t.coerceIn(0f, 1f).let { it * it * (3f - 2f * it) }

private val Ink = Color(0xFF100814)
private val Bronze = Color(0xFFA5835A)
private val Sand = Color(0xFFF5EEE1)
private val Ice = Color(0xFF6082FA)
private val Violet = Color(0xFF7C4DFF)
private val Cyan = Color(0xFF22D3EE)
private const val TURN = (2.0 * PI).toFloat()
private const val OUTLINE = 120
private const val BAND = 32
private const val SPECKS = 60
private const val FEATHER = 14
