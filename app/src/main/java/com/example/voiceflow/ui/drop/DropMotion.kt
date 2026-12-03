package com.example.voiceflow.ui.drop

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.SpringSpec
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.IndicationNodeFactory
import androidx.compose.foundation.interaction.FocusInteraction
import androidx.compose.foundation.interaction.InteractionSource
import androidx.compose.foundation.interaction.PressInteraction
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.node.DelegatableNode
import androidx.compose.ui.node.DrawModifierNode
import androidx.compose.ui.unit.dp
import kotlin.math.hypot
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

/*
 * Motion: things land like a drop, with one soft settle and at most one ripple. Nothing here loops,
 * so an idle screen draws no frames (ambient water is in Liquid.kt). Everything follows the system's animation scale.
 */

/** The settle used by everything that lands, grows or is pressed. */
fun <T> settleSpring(): SpringSpec<T> = spring(dampingRatio = 0.72f, stiffness = Spring.StiffnessMediumLow)

/** Content unfolding inside a card. The height never overshoots, so neighbors don't wobble. */
val DropEnter: EnterTransition =
    expandVertically(spring(dampingRatio = 1f, stiffness = 420f)) + fadeIn(tween(200, delayMillis = 60))
val DropExit: ExitTransition =
    shrinkVertically(spring(dampingRatio = 1f, stiffness = 600f)) + fadeOut(tween(110))

/** Gives slightly under the finger and springs back. */
fun Modifier.dropPress(source: InteractionSource, pressedScale: Float = 0.98f): Modifier = composed {
    val pressed by source.collectIsPressedAsState()
    val squash = pressedScale < 0.97f
    val scale = animateFloatAsState(
        if (pressed) pressedScale else 1f,
        if (squash) spring(dampingRatio = 0.45f, stiffness = 420f) else settleSpring(),
        label = "press",
    )
    graphicsLayer {
        // Buttons keep their volume: pressed flatter, they spread a little, then wobble back.
        scaleX = if (squash) 1f + (1f - scale.value) * 0.5f else scale.value
        scaleY = scale.value
    }
}

/** First appearance: lands with a small settle, [order] staggering neighbors. Plays once. */
fun Modifier.dropIn(order: Int): Modifier = composed {
    var landed by rememberSaveable { mutableStateOf(false) }
    val fade = remember { Animatable(if (landed) 1f else 0f) }
    val land = remember { Animatable(if (landed) 1f else 0f) }
    LaunchedEffect(Unit) {
        if (landed) return@LaunchedEffect
        delay(order.coerceAtMost(5) * 35L)
        launch { fade.animateTo(1f, tween(180)) }
        land.animateTo(1f, settleSpring())
        landed = true
    }
    graphicsLayer {
        alpha = fade.value
        translationY = -14.dp.toPx() * (1f - land.value)
        val s = 0.97f + 0.03f * land.value
        scaleX = s
        scaleY = s
    }
}

/** One ring spreading each time [active] turns on; the state at first sight counts only with [onEnter]. */
fun Modifier.dropRipple(active: Boolean, color: Color, onEnter: Boolean = false): Modifier = composed {
    val progress = remember { Animatable(1f) }
    val previous = remember { booleanArrayOf(active && !onEnter) }
    LaunchedEffect(active) {
        val turnedOn = active && !previous[0]
        previous[0] = active
        if (turnedOn) {
            progress.snapTo(0f)
            progress.animateTo(1f, tween(650, easing = FastOutSlowInEasing))
        }
    }
    drawBehind {
        val p = progress.value
        if (p < 1f) {
            drawCircle(
                color,
                radius = size.minDimension / 2f * (0.8f + 0.55f * p),
                alpha = 0.45f * (1f - p),
                style = Stroke(2.5.dp.toPx() * (1f - 0.6f * p)),
            )
        }
    }
}

/** Press feedback everywhere: rings spreading over water from the touch point, plus a focus tint. */
internal class WaterIndication(private val color: Color) : IndicationNodeFactory {
    override fun create(interactionSource: InteractionSource): DelegatableNode = Node(interactionSource, color)
    override fun equals(other: Any?) = other is WaterIndication && other.color == color
    override fun hashCode() = color.hashCode()

    private class Node(private val source: InteractionSource, private val color: Color) : Modifier.Node(), DrawModifierNode {
        private val spread = Animatable(1f)
        private val tint = Animatable(0f)
        private var origin by mutableStateOf(Offset.Zero)

        override fun onAttach() {
            coroutineScope.launch {
                var focused = false
                var pressed = false
                fun settleTint() {
                    val target = if (pressed) 0.08f else if (focused) 0.1f else 0f
                    coroutineScope.launch { tint.animateTo(target, tween(if (pressed) 90 else 260)) }
                }
                source.interactions.collect { event ->
                    when (event) {
                        is PressInteraction.Press -> {
                            pressed = true
                            origin = event.pressPosition
                            coroutineScope.launch {
                                spread.snapTo(0f)
                                spread.animateTo(1f, tween(560, easing = FastOutSlowInEasing))
                            }
                        }
                        is PressInteraction.Release, is PressInteraction.Cancel -> pressed = false
                        is FocusInteraction.Focus -> focused = true
                        is FocusInteraction.Unfocus -> focused = false
                    }
                    settleTint()
                }
            }
        }

        override fun ContentDrawScope.draw() {
            drawContent()
            val t = tint.value
            if (t > 0f) drawRect(color, alpha = t)
            val p = spread.value
            if (p < 1f) {
                val reach = minOf(hypot(size.width, size.height), 220.dp.toPx())
                clipRect {
                    drawCircle(color, reach * p, origin, alpha = 0.22f * (1f - p), style = Stroke(10.dp.toPx() * (1f - 0.5f * p)))
                    drawCircle(color, reach * p * 0.6f, origin, alpha = 0.16f * (1f - p), style = Stroke(5.dp.toPx()))
                }
            }
        }
    }
}
