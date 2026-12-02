package com.example.voiceflow.ui.overlay

import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.MutableFloatState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.atan2
import kotlin.math.exp
import kotlin.math.floor
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Dot-matrix voice visualizer that radiates from a horizontal spine: the timer strip. Dots sit on a
 * fixed square grid and light up by their distance from the strip's rounded contour, so they grow
 * out of its top, bottom and both ends, all around it, rather than from a point in the middle.
 * No blur, glow or halo layers: every dot is one plain anti-aliased `drawCircle`.
 *
 * Motion (see [Motion]):
 * - an envelope with ~15 ms attack and ~90 ms release follows the (auto-gained, noise-gated) mic
 *   level, so syllables punch up immediately and fall back quickly, and quiet input stays calm;
 * - an onset detector (fast envelope minus a slow one) adds a short "bounce" on every speech peak;
 * - each direction around the contour has its own oscillation rate and phase, plus a wave
 *   traveling around the strip, both speeding up with the voice; recent levels ripple outwards
 *   from the middle of the strip towards its ends;
 * - silence leaves a thin, calm, breathing outline around the strip.
 *
 * The field is wider than the strip and reaches under ✓ and ✕, which are drawn on top of it.
 */
@Composable
fun DotMatrixVisualizer(
    level: () -> Float,
    accent: Color,
    spineLength: Dp,
    spineThickness: Dp,
    modifier: Modifier = Modifier,
    /** Receives the eased voice energy (0..1) once per frame; drives the backdrop in sync with the dots. */
    energy: MutableFloatState? = null,
) {
    val motion = remember { Motion() }
    var frame by remember { mutableLongStateOf(0L) }
    val currentLevel by rememberUpdatedState(level)

    LaunchedEffect(Unit) {
        var last = -1L
        while (true) {
            withFrameNanos { now ->
                if (last >= 0) {
                    motion.step(((now - last) / 1e9f).coerceIn(0f, 0.1f), currentLevel().coerceIn(0f, 1f))
                    energy?.floatValue = motion.glow
                }
                last = now
                frame = now // invalidates the Canvas only (draw phase)
            }
        }
    }

    val palette = remember(accent) { Palette.from(accent) }

    Canvas(modifier.clipToBounds()) {
        if (frame < 0) return@Canvas // reading the frame state redraws every frame

        val dot = DOT_DP.dp.toPx()
        val pitch = PITCH_DP.dp.toPx()
        val radius = dot / 2f
        val cx = size.width / 2f
        val cy = size.height / 2f
        val halfLen = (spineLength.toPx() / 2f - spineThickness.toPx() / 2f).coerceAtLeast(0f) // straight part
        val capR = spineThickness.toPx() / 2f
        // Room outside the contour: up/down to the canvas edge, sideways past the strip's ends.
        val maxUp = (cy - capR - radius).coerceAtLeast(pitch)
        val maxSide = (cx - halfLen - capR - radius).coerceAtLeast(pitch)
        val env = motion.env
        val onset = motion.onset
        val twoPi = 2f * PI.toFloat()

        // Grid centered on the strip so the pattern is symmetric.
        val halfCols = floor((cx - radius) / pitch).toInt()
        val halfRows = floor((cy - radius) / pitch).toInt()
        for (i in -halfCols..halfCols) {
            val x = cx + i * pitch
            val px = x - cx
            // Nearest point on the spine segment, then distance to the rounded contour.
            val qx = px.coerceIn(-halfLen, halfLen)
            for (k in -halfRows..halfRows) {
                val y = cy + k * pitch
                val py = y - cy
                val dx = px - qx
                val dist = sqrt(dx * dx + py * py)
                val d = dist - capR // 0 on the contour, negative inside the strip
                if (d < pitch * 0.35f) continue // inside / touching the strip: covered by it anyway
                val nx = if (dist > 0f) dx / dist else 0f
                val ny = if (dist > 0f) py / dist else 1f
                // Reach limit in this direction: elliptical blend of the vertical and side room.
                val maxR = 1f / sqrt((nx / maxSide) * (nx / maxSide) + (ny / maxUp) * (ny / maxUp))

                // Position around the contour, 0..1: drives per-direction variety and the wave.
                val around = (atan2(py, px * (maxUp / (halfLen + maxSide))) / twoPi + 1f) % 1f
                val lane = floor(around * LANES)
                val fromMiddle = (abs(qx) + abs(dx)) / (halfLen + maxSide) // 0 middle .. 1 ends
                val ripple = motion.history[min(HISTORY - 1, (fromMiddle * (HISTORY - 1) * 0.7f).toInt())]
                val energy = max(ripple, env * (1f - 0.4f * fromMiddle))

                val rate = 1.4f + 2.6f * hash(lane)
                val phase = twoPi * hash(lane + 17f)
                val osc = 0.5f + 0.5f * sin(motion.phase * rate * 0.45f + phase)
                val travel = 0.5f + 0.5f * sin(around * twoPi * 3f - motion.phase * 1.25f)
                val shape = 0.3f + 0.7f * (0.55f * osc + 0.45f * travel)

                val speech = (energy * GAIN + onset * BOUNCE * (0.5f + 0.5f * osc)).coerceIn(0f, 1f)
                val idle = 0.06f + 0.04f * (0.5f + 0.5f * sin(motion.idlePhase * 1.6f + around * 12f))
                val fraction = (idle + (1f - idle) * speech.pow(0.8f) * shape).coerceIn(0f, 1f)
                val reach = pitch * 0.6f + fraction * (maxR - pitch * 0.6f)

                // The outermost dot grows in size (not opacity), so it never looks soft.
                val grow = ((reach - d) / pitch + 1f).coerceIn(0f, 1f)
                if (grow <= 0.05f) continue
                val t = (d / maxR).coerceIn(0f, 1f)
                val r = radius * (1f - 0.2f * t) * grow
                drawCircle(palette.at(t), r, Offset(x, y), alpha = 1f - 0.25f * t)
            }
        }
    }
}

/** Per-frame audio-motion state; mutated from the frame loop, read during draw. */
private class Motion {
    var env = 0f
        private set
    var onset = 0f
        private set
    var phase = 0f
        private set
    var idlePhase = 0f
        private set
    val history = FloatArray(HISTORY)
    /**
     * [env] through two one-pole stages (smooth attack, gentle release). The second stage makes it
     * ease in as well as out, so the backdrop starts moving gradually instead of jumping.
     */
    var glow = 0f
        private set
    private var glowLead = 0f
    private var slow = 0f
    private var sinceSample = 0f

    fun step(dt: Float, target: Float) {
        val tau = if (target > env) ATTACK_S else RELEASE_S
        env += (target - env) * (1f - exp(-dt / tau))
        glowLead += (env - glowLead) * (1f - exp(-dt / (if (env > glowLead) GLOW_ATTACK_S else GLOW_RELEASE_S)))
        glow += (glowLead - glow) * (1f - exp(-dt / (if (glowLead > glow) GLOW_ATTACK_S else GLOW_RELEASE_S)))
        slow += (env - slow) * (1f - exp(-dt / SLOW_S))
        // Bounce on transients: rises with the onset, then decays fast.
        onset = max((env - slow).coerceAtLeast(0f), onset * exp(-dt / ONSET_DECAY_S))
        phase += dt * (1.0f + 9f * env + 7f * onset) // louder -> faster dancing
        idlePhase += dt
        sinceSample += dt
        if (sinceSample >= SAMPLE_INTERVAL_S) {
            sinceSample = 0f
            System.arraycopy(history, 0, history, 1, HISTORY - 1)
        }
        history[0] = env
    }
}

private const val DOT_DP = 3.4f
private const val PITCH_DP = 4.8f
private const val GAIN = 1.25f
private const val BOUNCE = 1.8f
private const val LANES = 40f
private const val HISTORY = 16
private const val SAMPLE_INTERVAL_S = 0.03f
private const val ATTACK_S = 0.015f
private const val RELEASE_S = 0.09f
private const val SLOW_S = 0.3f
private const val GLOW_ATTACK_S = 0.09f
private const val GLOW_RELEASE_S = 0.35f
private const val ONSET_DECAY_S = 0.08f

/** Core → body → rim colors derived from the accent. */
private class Palette(val core: Color, val body: Color, val rim: Color) {
    fun at(t: Float): Color = if (t < 0.4f) lerp(core, body, t / 0.4f) else lerp(body, rim, (t - 0.4f) / 0.6f)

    companion object {
        fun from(accent: Color): Palette {
            val hsv = FloatArray(3)
            android.graphics.Color.colorToHSV(accent.copy(alpha = 1f).toArgb(), hsv)
            // Towards indigo/violet for the rim (blue accent -> purple, like the reference).
            val rimHsv = floatArrayOf((hsv[0] + 28f) % 360f, min(1f, hsv[1] * 0.9f + 0.1f), max(0.6f, hsv[2]))
            val bodyHsv = floatArrayOf(hsv[0], hsv[1] * 0.8f, min(1f, hsv[2] * 0.6f + 0.45f))
            val body = Color(android.graphics.Color.HSVToColor(bodyHsv))
            val rim = Color(android.graphics.Color.HSVToColor(rimHsv))
            return Palette(core = lerp(body, Color.White, 0.65f), body = body, rim = rim)
        }
    }
}

private fun smoothstep(x: Float): Float {
    val t = x.coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}

/** Deterministic pseudo-random 0..1 per input. */
private fun hash(n: Float): Float {
    val v = sin(n * 127.1f + 311.7f) * 43758.547f
    return v - floor(v)
}
