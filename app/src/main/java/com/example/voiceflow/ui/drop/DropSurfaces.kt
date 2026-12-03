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
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithCache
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
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** Page background with a soft pool of blue at the top. */
@Composable
fun Modifier.dropPage(): Modifier {
    val c = Drop.colors
    // So slow that it is felt rather than seen.
    val clock = rememberWaveClock(moving = true, periodMs = 26_000)
    return drawWithCache {
        val pool = Brush.verticalGradient(listOf(c.pagePool, c.page), endY = minOf(size.height, 380.dp.toPx()).coerceAtLeast(1f))
        // Big drops of light drifting behind the cards; the cards slide over them.
        fun spot(x: Float, y: Float, r: Float): Triple<Brush, Float, Offset> {
            val center = Offset(size.width * x, size.height * y)
            val radius = (size.width * r).coerceAtLeast(1f)
            return Triple(Brush.radialGradient(listOf(c.accent.copy(alpha = if (c.isLight) 0.16f else 0.2f), Color.Transparent), center, radius), radius, center)
        }
        val spots = listOf(spot(0.95f, 0.16f, 0.6f), spot(0.02f, 0.52f, 0.55f), spot(0.85f, 0.9f, 0.7f))
        onDrawBehind {
            drawRect(pool)
            spots.forEachIndexed { i, (brush, radius, center) ->
                val a = TAU * (clock.value + i / 3f)
                translate(size.width * 0.06f * sin(a), size.width * 0.05f * cos(a)) { drawCircle(brush, radius, center) }
            }
        }
    }
}

/** A card of liquid glass: translucent, lit from the top left, with a bright rim and a blue lower edge. */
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
            .clip(shape)
            .drawWithCache {
                val outline = shape.createOutline(size, layoutDirection, this)
                val fill = Brush.verticalGradient(0.3f to color, 1f to pool)
                val edge = Brush.linearGradient(
                    0f to c.rim,
                    0.5f to c.rim.copy(alpha = c.rim.alpha * 0.25f),
                    1f to c.accent.copy(alpha = if (c.isLight) 0.28f else 0.35f),
                    start = Offset.Zero,
                    end = Offset(size.width * 0.6f, size.height),
                )
                val sheenRadius = (size.width * 0.55f).coerceAtLeast(1f)
                val sheenCenter = Offset(size.width * 0.18f, -sheenRadius * 0.55f)
                val sheen = Brush.radialGradient(
                    listOf(Color.White.copy(alpha = if (c.isLight) 0.7f else 0.07f), Color.Transparent), sheenCenter, sheenRadius,
                )
                // A soft rim: a few faint lines, each wider, instead of one hard one (the outer half is clipped).
                val strokes = listOf(1.5f, 4f, 8f, 13f).map { Stroke(it.dp.toPx()) }
                val glow = Brush.radialGradient(
                    listOf(c.accent.copy(alpha = if (c.isLight) 0.1f else 0.13f), Color.Transparent),
                    Offset(size.width * 0.85f, size.height), (size.width * 0.7f).coerceAtLeast(1f),
                )
                onDrawBehind {
                    drawRect(fill)
                    drawCircle(sheen, sheenRadius, sheenCenter)
                    drawRect(glow)
                    strokes.forEach { drawOutline(outline, edge, alpha = 0.3f, style = it) }
                }
            },
        propagateMinConstraints = true,
    ) {
        CompositionLocalProvider(LocalInk provides ink, content = content)
    }
}

/** Translucent water in [shape] (clip to it first): clearer at the top, a soft rim, light on its upper left. */
fun Modifier.waterBody(shape: Shape, color: Color, top: Float, bottom: Float, light: Boolean): Modifier = drawWithCache {
    val outline = shape.createOutline(size, layoutDirection, this)
    val fill = Brush.verticalGradient(listOf(color.copy(alpha = top), color.copy(alpha = bottom)))
    val rim = Brush.linearGradient(
        0f to Color.White.copy(alpha = if (light) 0.5f else 0.18f),
        0.5f to color.copy(alpha = 0.1f),
        1f to color.copy(alpha = 0.3f),
        start = Offset.Zero,
        end = Offset(size.width * 0.7f, size.height),
    )
    val strokes = listOf(1.5f, 3.5f, 7f).map { Stroke(it.dp.toPx()) }
    val sheenRadius = (size.width * 0.4f).coerceAtLeast(1f)
    val sheenCenter = Offset(size.width * 0.25f, 0f)
    val sheen = Brush.radialGradient(listOf(Color.White.copy(alpha = if (light) 0.35f else 0.1f), Color.Transparent), sheenCenter, sheenRadius)
    onDrawBehind {
        drawRect(fill)
        drawCircle(sheen, sheenRadius, sheenCenter)
        strokes.forEach { drawOutline(outline, rim, alpha = 0.5f, style = it) }
    }
}

/** [color] as water that lets its ground through, for fills without text on them. */
fun clearWater(color: Color): Brush = Brush.verticalGradient(listOf(lerp(color, Color.White, 0.3f).copy(alpha = color.alpha * 0.55f), color.copy(alpha = color.alpha * 0.85f)))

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
 * A drop that fills with water as [filled] turns on and drains as it turns off. The surface rolls
 * gently while filled and is still when empty. [content] gets the level (0..1).
 */
@Composable
fun FillingDrop(filled: Boolean, modifier: Modifier = Modifier, content: @Composable BoxScope.(level: Float) -> Unit) {
    val c = Drop.colors
    val level by animateFloatAsState(if (filled) 1f else 0f, spring(dampingRatio = 1f, stiffness = 90f), label = "level")
    val clock = rememberWaveClock(moving = filled, periodMs = 3600)
    val drop = remember { Path() }
    val water = remember { Path() }
    Box(modifier.dropRipple(filled, c.accent), contentAlignment = Alignment.Center) {
        Canvas(Modifier.matchParentSize()) {
            drop.setDrop(size)
            drawPath(drop, c.mist)
            val l = level.coerceIn(0f, 1f)
            if (l > 0.005f) {
                // Full leaves air at the tip, so the surface stays visible.
                val y = size.height * (1f - 0.8f * l)
                val amplitude = size.height * (0.022f + 0.04f * sin(l * PI.toFloat()))
                clipPath(drop) {
                    water.setWater(size.width, size.height, y - amplitude, amplitude, clock.value + l + 0.5f, crests = 0.9f)
                    drawPath(water, c.accent, alpha = 0.4f)
                    water.setWater(size.width, size.height, y, amplitude, l * 2f - clock.value, crests = 0.9f)
                    drawPath(water, waterBrush(c.accent))
                }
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
