package com.example.voiceflow.ui.overlay

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/**
 * The mic's body: the recording droplet in small. Translucent everywhere, deepest behind the icon
 * (which is white and needs it on a white app), melting away at the edge. [wake] (1 → 0) is how
 * strongly the water still moves after a touch or a change, [strength] how present it is.
 */
internal fun DrawScope.drawWaterButton(accent: Color, strength: Float, wake: Float, path: Path) {
    val r = size.minDimension / 2f
    if (r < 1f) return
    val c = center
    val deep = lerp(accent, Color(0xFF100814), if (accent.luminance() > 0.35f) 0.55f else 0.32f)
    val light = lerp(accent, Color.White, 0.6f)
    val phase = wake * 9f
    path.rewind()
    for (i in 0 until 72) {
        val a = i * 2f * PI.toFloat() / 72
        val k = 1f + wake * (0.035f * sin(3 * a + phase) + 0.025f * sin(5 * a - phase * 1.3f)) - 0.05f * wake
        val x = c.x + cos(a) * r * k
        val y = c.y + sin(a) * r * k
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    clipPath(path) {
        drawRect(
            Brush.radialGradient(
                0f to deep.copy(alpha = 0.74f * strength),
                0.55f to lerp(deep, accent, 0.4f).copy(alpha = 0.64f * strength),
                0.82f to accent.copy(alpha = 0.42f * strength),
                0.93f to lerp(accent, light, 0.4f).copy(alpha = 0.24f * strength),
                1f to light.copy(alpha = 0f),
                center = c, radius = r,
            ),
        )
        // Light from above, gathered again along the bottom.
        drawOval(
            Brush.verticalGradient(listOf(Color.White.copy(alpha = 0.3f * strength), Color.Transparent), startY = c.y - r * 0.86f, endY = c.y - r * 0.15f),
            Offset(c.x - r * 0.62f, c.y - r * 0.86f), Size(r * 1.24f, r * 0.72f),
        )
        val pool = Offset(c.x, c.y + r * 0.9f)
        drawCircle(Brush.radialGradient(listOf(light.copy(alpha = 0.4f * strength), Color.Transparent), pool, r * 0.8f), r * 0.8f, pool)
        // Rings running through it.
        if (wake > 0.01f) {
            for (n in 0..1) {
                val p = 1f - wake + n * 0.22f
                if (p < 1f) drawCircle(Color.White, r * p, c, alpha = 0.26f * wake * strength, style = Stroke(r * 0.09f), blendMode = BlendMode.Screen)
            }
        }
        // A thin soft rim: several faint lines instead of one hard one.
        for (n in 1..4) {
            drawArc(
                Brush.verticalGradient(
                    0f to Color.White.copy(alpha = 0.16f * strength),
                    0.5f to light.copy(alpha = 0.05f * strength),
                    1f to Color.White.copy(alpha = 0.12f * strength),
                    startY = c.y - r, endY = c.y + r,
                ),
                0f, 360f, false, Offset(c.x - r * 0.91f, c.y - r * 0.91f), Size(r * 1.82f, r * 1.82f), style = Stroke(r * 0.035f * n),
            )
        }
        // The caustic sways while the water moves.
        val sway = 26f * wake * sin(phase)
        drawArc(
            Color.White, 208f + sway, 34f, false, Offset(c.x - r * 0.76f, c.y - r * 0.76f), Size(r * 1.52f, r * 1.52f),
            alpha = 0.5f * strength, style = Stroke(r * 0.05f, cap = StrokeCap.Round),
        )
    }
}
