package com.example.voiceflow.ui.overlay

import kotlinx.coroutines.delay
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.layout
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.voiceflow.domain.model.OverlayState
import com.example.voiceflow.ui.drop.Drop
import com.example.voiceflow.ui.drop.DropIcon
import com.example.voiceflow.ui.drop.DropText
import com.example.voiceflow.ui.drop.LocalInk
import com.example.voiceflow.ui.drop.waterBody
import kotlin.math.roundToInt

/** How much of the idle bubble to show, based on what the user can type into right now. */
enum class OverlayPresentation { HIDDEN, DOT, FULL }

// Geometry. Everything is positioned from one point: the circle's center, ANCHOR_INSET_DP from the
// docked edge and on the vertical center. Nothing moves that point, so nothing jumps.
private val DotSize = 18.dp
private val ButtonSize = 56.dp

/** The water sphere, centered in the window, which moves clear of the edge to make room for it. */
private val SphereSize = 116.dp
/** Center of the timer below the sphere's center. */
private val TimerDrop = 88.dp
private val TimerFill = Color(0xC71C1C22)
private val MicShade = Color(0x4D081226)
private val SphereDanger = Color(0xFFE53935)

// One motion language for every state change: the same low-bounce spring for all sizes and the
// same fade for all opacity changes, so nothing moves at a different pace or overshoots alone.
private val SizeSpring = spring<Dp>(dampingRatio = 0.76f, stiffness = 420f)
private val FadeSpec: FiniteAnimationSpec<Float> = tween(180, easing = FastOutSlowInEasing)

private enum class CircleContent { NONE, MIC }

/**
 * The whole overlay, laid out inside a fixed-size window (see [OverlayWindow]):
 * - a primary circle that morphs dot (18dp) → mic button (56dp) in place;
 * - while recording: one sphere of watery glass growing out of the mic, with the timer under it; while
 *   processing the same sphere turns into a spinning star of water;
 * - a message pill that unfolds from the same spot.
 */
@Composable
fun OverlayBubble(
    state: OverlayState,
    presentation: OverlayPresentation,
    level: Float,
    accent: Color,
    dockedRight: Boolean,
    away: Boolean,
    silence: () -> Float,
    touch: SphereTouch,
    backdrop: Backdrop,
    onMicClick: () -> Unit,
    onConfirmClick: () -> Unit,
    onCancelClick: () -> Unit,
    onDismissMessage: () -> Unit,
) {
    val recording = state as? OverlayState.Recording
    val processing = state == OverlayState.Processing
    val sphere = recording != null || processing
    val hasMessage = state is OverlayState.Error || state is OverlayState.Done

    // Keep the last recording/message so their content stays put while they animate out.
    val lastRecording = remember { arrayOfNulls<OverlayState.Recording>(1) }
    if (recording != null) lastRecording[0] = recording
    val lastMessage = remember { arrayOfNulls<OverlayState>(1) }
    if (hasMessage) lastMessage[0] = state

    val radius = with(LocalDensity.current) { SphereSize.toPx() / 2f }
    val motion = rememberSphereMotion(
        active = sphere,
        processing = processing,
        level = { if (recording != null) level else 0f },
        touch = touch,
        unit = LocalDensity.current.density,
        startKey = recording?.startedAtElapsed,
    )

    Box(Modifier.fillMaxSize()) {
        PrimaryCircle(
            target = when {
                hasMessage -> 0.dp // the message pill takes its place
                sphere -> 0.dp // dissolves into the sphere
                away -> 0.dp // comes back only once the window is home
                presentation == OverlayPresentation.HIDDEN -> 0.dp
                presentation == OverlayPresentation.DOT -> DotSize
                else -> ButtonSize
            },
            content = when {
                hasMessage -> CircleContent.NONE
                presentation == OverlayPresentation.FULL -> CircleContent.MIC
                else -> CircleContent.NONE
            },
            accent = accent,
            translucent = presentation != OverlayPresentation.FULL,
            onClick = { if (!sphere) onMicClick() },
        )

        // Above the dissolving mic.
        if (sphere || !motion.atRest) {
            WaterSphere(motion, accent, SphereDanger, radius, Modifier.fillMaxSize(), silence, backdrop)
        }
        if (recording != null) {
            Box(
                Modifier
                    .anchorPlaced(width = { SphereSize }, height = { SphereSize })
                    .hitRegion()
                    .clip(CircleShape)
                    .clickable(remember { MutableInteractionSource() }, indication = null, role = Role.Button, onClickLabel = "Finish and insert", onClick = onConfirmClick)
                    .semantics {
                        contentDescription = "Recording"
                        customActions = listOf(CustomAccessibilityAction("Cancel recording") { onCancelClick(); true })
                    },
            )
        } else if (processing) {
            Box(Modifier.anchorPlaced(width = { SphereSize }, height = { SphereSize }).hitRegion().semantics { contentDescription = "Processing" })
        }
        SphereTimer(recording != null, lastRecording[0]?.startedAtElapsed ?: 0L, motion)

        // The pill keeps its final width from the first frame (no width animation, no clipping):
        // it fades and scales about its docked-edge end, which stays fixed next to the anchor.
        val pillOrigin = TransformOrigin(if (dockedRight) 1f else 0f, 0.5f)
        AnimatedVisibility(
            visible = hasMessage,
            enter = fadeIn(FadeSpec) + scaleIn(spring(dampingRatio = 0.72f, stiffness = 380f), initialScale = 0.6f, transformOrigin = pillOrigin),
            exit = fadeOut(FadeSpec) + scaleOut(spring(dampingRatio = 0.86f, stiffness = 480f), targetScale = 0.6f, transformOrigin = pillOrigin),
            modifier = Modifier.anchorWrapped(dockedRight, endInset = ButtonSize / 2),
        ) {
            when (val message = lastMessage[0]) {
                is OverlayState.Error -> MessagePill(
                    icon = Icons.Rounded.ErrorOutline,
                    message = message.message,
                    container = Drop.colors.dangerWash,
                    content = Drop.colors.onDangerWash,
                    onClick = onDismissMessage,
                )
                is OverlayState.Done -> MessagePill(
                    icon = Icons.Rounded.CheckCircle,
                    message = message.message,
                    container = Drop.colors.wash,
                    content = Drop.colors.onWash,
                    onClick = onDismissMessage,
                )
                else -> Unit
            }
        }
    }
}

/** Dot → mic, always centered on the anchor; only its size, alpha and icon change. */
@Composable
private fun PrimaryCircle(
    target: Dp,
    content: CircleContent,
    accent: Color,
    translucent: Boolean,
    onClick: () -> Unit,
) {
    val animatedSize by animateDpAsState(target, SizeSpring, label = "circleSize")
    val alpha by animateFloatAsState(if (translucent) 0.85f else 1f, FadeSpec, label = "circleAlpha")
    val circleColor by animateColorAsState(accent.copy(alpha = alpha), tween(180), label = "circleColor")
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    // The water moves when touched or when it changes size, then lies still: no frames while idle.
    val wake = remember { Animatable(0f) }
    LaunchedEffect(target, pressed) {
        if (target > 0.dp) {
            wake.snapTo(1f)
            wake.animateTo(0f, tween(1100, easing = LinearOutSlowInEasing))
        }
    }
    val body = remember { Path() }
    if (animatedSize < 1.dp) return

    Box(
        // Diameter is read at layout time only: each animation frame re-places, never re-composes,
        // and every state (dot, mic) is centered on the same integer pixel.
        modifier = Modifier
            .anchorPlaced(width = { animatedSize }, height = { animatedSize })
            .hitRegion(),
        propagateMinConstraints = true,
    ) {
        Canvas(Modifier) { drawWaterButton(circleColor.copy(alpha = 1f), alpha, wake.value, body) }
        AnimatedContent(
            targetState = content,
            transitionSpec = {
                (fadeIn(tween(140, delayMillis = 100)) + scaleIn(tween(180, delayMillis = 100), initialScale = 0.6f)) togetherWith
                    (fadeOut(tween(90)) + scaleOut(tween(90), targetScale = 0.6f))
            },
            contentAlignment = Alignment.Center,
            label = "circleIcon",
            modifier = Modifier
                .clip(CircleShape)
                .clickable(interaction, LocalIndication.current, role = Role.Button, onClick = onClick),
        ) { kind ->
            // Icons keep their own size and scale with the diameter around the center, so they
            // shrink concentrically instead of being squashed by the circle.
            val iconModifier = { iconSize: Dp ->
                Modifier
                    .requiredSize(iconSize)
                    .graphicsLayer {
                        val s = (animatedSize / ButtonSize).coerceIn(0f, 1f)
                        scaleX = s
                        scaleY = s
                        transformOrigin = TransformOrigin.Center
                    }
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                when (kind) {
                    CircleContent.NONE -> Unit
                    CircleContent.MIC -> {
                        // White, in a soft halo of shade: readable on any app behind.
                        for (spread in intArrayOf(30, 28)) {
                            DropIcon(Icons.Rounded.Mic, contentDescription = null, tint = MicShade, modifier = iconModifier(spread.dp))
                        }
                        DropIcon(Icons.Rounded.Mic, contentDescription = "Start dictation", tint = Color.White, modifier = iconModifier(26.dp))
                    }
                }
            }
        }
    }
}

/** The timer, right under the sphere, travelling with it; it steps aside when the sphere is about to go. */
@Composable
private fun BoxScope.SphereTimer(visible: Boolean, startedAt: Long, motion: SphereMotion) {
    val shown = animateFloatAsState(if (visible) 1f else 0f, if (visible) tween(220, 180, FastOutSlowInEasing) else tween(120), label = "timer")
    if (!visible && shown.value <= 0f) return
    Box(
        Modifier
            .align(Alignment.Center)
            .offset(y = TimerDrop)
            .graphicsLayer {
                alpha = shown.value * (1f - 0.75f * motion.danger)
                val s = 0.7f + 0.3f * shown.value
                scaleX = s
                scaleY = s
                translationY = -10.dp.toPx() * (1f - shown.value) // drips off the sphere
            }
            .background(TimerFill, CircleShape)
            .padding(horizontal = 10.dp, vertical = 3.dp),
    ) { ElapsedTimer(active = visible, startedAt = startedAt) }
}

@Composable
private fun ElapsedTimer(active: Boolean, startedAt: Long) {
    var elapsedMs by remember(startedAt) { mutableLongStateOf(0L) }
    LaunchedEffect(startedAt, active) {
        while (active) {
            elapsedMs = SystemClock.elapsedRealtime() - startedAt
            delay(250)
        }
    }
    DropText(
        text = formatElapsed(elapsedMs),
        style = Drop.type.tiny.copy(fontFeatureSettings = "tnum", fontSize = 12.sp, lineHeight = 14.sp),
        color = Color.White,
        maxLines = 1,
    )
}

private val MessageShape = RoundedCornerShape(26.dp, 10.dp, 26.dp, 26.dp)

@Composable
private fun MessagePill(
    icon: ImageVector,
    message: String,
    container: Color,
    content: Color,
    onClick: () -> Unit,
) {
    CompositionLocalProvider(LocalInk provides content) {
        Row(
            Modifier
                .padding(vertical = 6.dp)
                .hitRegion()
                .clip(MessageShape)
                // Over any app: clear enough to be water, dense enough to be read.
                .background(Drop.colors.page.copy(alpha = 0.86f))
                .waterBody(MessageShape, container.copy(alpha = 1f), container.alpha * 0.6f, container.alpha, Drop.colors.isLight)
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 14.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            DropIcon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(8.dp))
            DropText(
                text = message,
                style = Drop.type.label,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 160.dp), // keeps the pill inside the 232dp window
            )
        }
    }
}

/**
 * Centers a [width]×[height] box on the window's center, which is the circle's center. Sizes are
 * rounded to even pixels (as the window's are, see [OverlayWindow]), so centers never drift by
 * even 1px while sizes animate.
 */
private fun Modifier.anchorPlaced(width: () -> Dp, height: () -> Dp): Modifier = layout { measurable, constraints ->
    val h = evenPx(height().toPx())
    val w = evenPx(width().toPx())
    val placeable = measurable.measure(Constraints.fixed(w, h))
    layout(constraints.maxWidth, constraints.maxHeight) {
        placeable.place((constraints.maxWidth - w) / 2, (constraints.maxHeight - h) / 2)
    }
}

/**
 * Places wrap-content [this] centered vertically on the anchor, with its edge-side end [endInset]
 * beyond the anchor towards the docked edge (the message pill starts where the mic button's
 * outer edge is).
 */
private fun Modifier.anchorWrapped(dockedRight: Boolean, endInset: Dp): Modifier = layout { measurable, constraints ->
    val placeable = measurable.measure(constraints.copy(minWidth = 0, minHeight = 0))
    layout(constraints.maxWidth, constraints.maxHeight) {
        val anchor = constraints.maxWidth / 2
        val inset = endInset.roundToPx()
        val left = if (dockedRight) anchor + inset - placeable.width else anchor - inset
        placeable.place(left, (constraints.maxHeight - placeable.height) / 2)
    }
}

private fun evenPx(px: Float): Int = ((px.coerceAtLeast(0f) / 2f).roundToInt() * 2)

private fun formatElapsed(ms: Long): String {
    val totalSeconds = ms / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
