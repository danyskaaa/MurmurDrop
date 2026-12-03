package com.example.voiceflow.ui.drop

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.sin

/** Page background with a soft pool of blue at the top. */
@Composable
fun Modifier.dropPage(): Modifier {
    val c = Drop.colors
    return drawWithCache {
        val pool = Brush.verticalGradient(listOf(c.pagePool, c.page), endY = minOf(size.height, 380.dp.toPx()).coerceAtLeast(1f))
        onDrawBehind { drawRect(pool) }
    }
}

/** A card of glassy water: lit from above, a bright rim, a hint of blue gathering at the bottom. */
@Composable
fun DropCard(
    modifier: Modifier = Modifier,
    shape: Shape = CardShape,
    color: Color = Drop.colors.card,
    pool: Color = Drop.colors.cardPool,
    ink: Color = LocalInk.current,
    content: @Composable () -> Unit,
) {
    val c = Drop.colors
    Box(
        modifier
            .fillMaxWidth()
            .then(
                if (c.isLight) {
                    Modifier.shadow(5.dp, shape, ambientColor = c.accent.copy(alpha = 0.35f), spotColor = c.accent.copy(alpha = 0.35f))
                } else {
                    Modifier
                },
            )
            .clip(shape)
            .drawWithCache {
                val outline = shape.createOutline(size, layoutDirection, this)
                val fill = Brush.verticalGradient(0.3f to color, 1f to pool)
                val edge = Brush.verticalGradient(listOf(c.rim, Color.Transparent), endY = minOf(size.height, 64.dp.toPx()).coerceAtLeast(1f))
                val stroke = Stroke(2.dp.toPx()) // the outer half is clipped
                onDrawBehind {
                    drawRect(fill)
                    drawOutline(outline, edge, style = stroke)
                }
            },
        propagateMinConstraints = true,
    ) {
        CompositionLocalProvider(LocalInk provides ink, content = content)
    }
}

/** [color] as a lit body of water, for fills. */
fun waterBrush(color: Color): Brush = Brush.verticalGradient(listOf(lerp(color, Color.White, 0.2f), color))

/** Teardrop behind a small icon, number or check. */
@Composable
fun DropTile(
    modifier: Modifier = Modifier,
    size: Dp = 40.dp,
    color: Color = Drop.colors.wash,
    content: @Composable BoxScope.() -> Unit,
) {
    val lit = lerp(color, Color.White, if (Drop.colors.isLight) 0.25f else 0.1f)
    Box(
        modifier
            .size(size)
            .background(Brush.verticalGradient(listOf(lit, color)), TeardropShape),
        contentAlignment = Alignment.Center,
        content = content,
    )
}

/** The brand drop, with its glint. */
@Composable
fun DropMark(modifier: Modifier = Modifier) {
    val color = Drop.colors.accent
    Canvas(modifier) {
        drawPath(Path().apply { setDrop(size) }, waterBrush(color))
        drawGlint(0.6f)
    }
}

/**
 * A drop that fills with water as [filled] turns on and drains as it turns off. The surface sloshes
 * only while the level moves. [content] gets the level (0..1).
 */
@Composable
fun FillingDrop(filled: Boolean, modifier: Modifier = Modifier, content: @Composable BoxScope.(level: Float) -> Unit) {
    val c = Drop.colors
    val level by animateFloatAsState(if (filled) 1f else 0f, spring(dampingRatio = 1f, stiffness = 90f), label = "level")
    Box(modifier.dropRipple(filled, c.accent), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            val drop = Path().apply { setDrop(size) }
            drawPath(drop, c.mist)
            val l = level.coerceIn(0f, 1f)
            if (l > 0.005f) {
                val slosh = size.height * 0.05f * sin(l * PI.toFloat()) // flat when empty or full
                val y = size.height * (1f - l)
                val water = Path().apply {
                    moveTo(0f, size.height)
                    for (i in 0..16) {
                        val t = i / 16f
                        lineTo(size.width * t, y + slosh * sin((t * 2f + l * 3f) * PI.toFloat()))
                    }
                    lineTo(size.width, size.height)
                    close()
                }
                clipPath(drop) { drawPath(water, waterBrush(c.accent)) }
            }
            drawGlint(0.5f)
        }
        content(level.coerceIn(0f, 1f))
    }
}

/** A short curved glint on the upper left of a drop. */
private fun DrawScope.drawGlint(alpha: Float) {
    val u = minOf(size.width / 28f, size.height / 39f)
    val left = (size.width - 28f * u) / 2f
    val top = (size.height - 39f * u) / 2f
    drawArc(
        Color.White,
        startAngle = 165f,
        sweepAngle = 50f,
        useCenter = false,
        topLeft = Offset(left + 3.5f * u, top + 14.5f * u),
        size = Size(21f * u, 21f * u),
        alpha = alpha,
        style = Stroke(1.8f * u, cap = StrokeCap.Round),
    )
}
