package com.example.voiceflow.ui.overlay

import kotlinx.coroutines.delay
import androidx.compose.ui.graphics.drawscope.Stroke
import android.os.SystemClock
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.FiniteAnimationSpec
import androidx.compose.animation.core.Spring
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
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.ErrorOutline
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.CompositingStrategy
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.graphics.luminance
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
import com.example.voiceflow.ui.drop.dropRipple
import kotlin.math.roundToInt
import kotlin.math.sin
import kotlinx.coroutines.launch

/** How much of the idle bubble to show, based on what the user can type into right now. */
enum class OverlayPresentation { HIDDEN, DOT, FULL }

// Geometry. Everything is positioned from one point: the circle's center, AnchorInset from the
// docked edge and on the vertical center. Nothing moves that point, so nothing jumps.
private val AnchorInset = ANCHOR_INSET_DP.dp
private val DotSize = 18.dp
/** One size for the mic, ✓, ✕ and the processing star. */
private val ButtonSize = 56.dp

// Recording layout (inward = away from the docked edge), three separate pieces with clear gaps:
// [✓ on the anchor] gap [strip with the timer, over the particle field] gap [Cancel ✕].
// ✕'s outer edge is 192dp from the anchor.
/** Air between each button and the strip; nothing ever runs under ✓ or ✕ at rest. */
private val ButtonGap = 6.dp
/** Strip thickness = the timer's container height: the strip *is* the timer's background. */
private val StripHeight = 20.dp
private val TimerWidth = 52.dp
/** The strip and the particle field share this span between the two buttons. */
private val VizWidth = 96.dp
private val VizFieldHeight = 104.dp
/** The dot field runs under ✓ and ✕ (drawn on top) and 8dp past their outer edges, staying on screen. */
private val VizFieldWidth = VizWidth + (ButtonGap + ButtonSize + 8.dp) * 2
/** Where the strip starts: just past ✓'s edge (34dp). */
private val StripStart = ButtonSize / 2 + ButtonGap
/** Center of the strip, the field and the timer (82dp). */
private val VizCenter = StripStart + VizWidth / 2
/** Center of ✕ (164dp). */
private val CancelCenter = StripStart + VizWidth + ButtonGap + ButtonSize / 2
private val StripFill = Color(0xFF1C1C22)
private const val StripAlpha = 0.9f

// Drag morph: the strip thins to a line; ✓ and ✕ shrink to small dots flanking its two ends.
private val LineThickness = 4.dp
private val DragDotSize = 12.dp

// Horizontal band behind the field's center line: solid in the middle, transparent at every edge.
private val BackdropWidth = VizFieldWidth - 16.dp
private val BackdropHeight = 60.dp
private val BackdropTint = Color(0xFF0B0B12)
private val BackdropBand = Brush.verticalGradient(
    0f to Color.Transparent,
    0.22f to BackdropTint.copy(alpha = 0.3f),
    0.5f to BackdropTint, // center line: opaque at full voice
    0.78f to BackdropTint.copy(alpha = 0.3f),
    1f to Color.Transparent,
)
/** How far a full stretch moves the button towards the bar, and when the returning liquid reaches it. */
private val PullShift = 10.dp
private const val PULL_RETURN_MS = 300L
private const val BACKDROP_COLUMNS = 36

/** What is left of the backdrop in silence. */
private const val BackdropQuietAlpha = 0.38f

// Resting size in silence: just larger than the 96x20 dp strip, which would otherwise hide the band.
private const val BackdropRestScaleX = 0.86f
private const val BackdropRestScaleY = 0.72f

// One motion language for every state change: the same low-bounce spring for all sizes and the
// same fade for all opacity changes, so nothing moves at a different pace or overshoots alone.
private val SizeSpring = spring<Dp>(dampingRatio = 0.76f, stiffness = 420f)
private val FadeSpec: FiniteAnimationSpec<Float> = tween(180, easing = FastOutSlowInEasing)

private enum class CircleContent { NONE, MIC, CONFIRM, PROGRESS }

/**
 * The whole overlay, laid out inside a fixed-size window (see [OverlayWindow]):
 * - a primary circle that morphs dot (18dp) → mic button (56dp) → confirm ✓ (56dp) → spinning star in place;
 * - while recording: ✓ (exactly where the dot/mic was), then the timer strip over the particle
 *   field, then the Cancel ✕ button, separated by small gaps;
 * - a message pill that unfolds from the same spot.
 */
@Composable
fun OverlayBubble(
    state: OverlayState,
    presentation: OverlayPresentation,
    level: Float,
    accent: Color,
    dockedRight: Boolean,
    dragging: Boolean,
    onMicClick: () -> Unit,
    onConfirmClick: () -> Unit,
    onCancelClick: () -> Unit,
    onDismissMessage: () -> Unit,
) {
    val recording = state as? OverlayState.Recording
    val processing = state == OverlayState.Processing
    val hasMessage = state is OverlayState.Error || state is OverlayState.Done

    // Keep the last recording/message so their content stays put while they animate out.
    val lastRecording = remember { arrayOfNulls<OverlayState.Recording>(1) }
    if (recording != null) lastRecording[0] = recording
    val lastMessage = remember { arrayOfNulls<OverlayState>(1) }
    if (hasMessage) lastMessage[0] = state

    // ✓ pulse: a snappy spring (keeps velocity between level updates). The particle field gets
    // the raw level and runs its own fast-attack / short-release envelope per frame.
    val smoothLevel by animateFloatAsState(
        targetValue = if (recording != null) level else 0f,
        animationSpec = spring(dampingRatio = 0.9f, stiffness = Spring.StiffnessMedium),
        label = "level",
    )

    // Drag-while-recording morph: 0 = ✕ / timer / ✓ stack, 1 = one horizontal line through the
    // middle of the particle field. Converges quickly when the drag starts; splits back on a
    // bouncy spring when the finger lifts. Recording itself is untouched.
    val merge = remember { Animatable(0f) }
    val merged = recording != null && dragging
    LaunchedEffect(merged) {
        if (merged) {
            merge.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 520f))
        } else {
            merge.animateTo(0f, spring(dampingRatio = Spring.DampingRatioMediumBouncy, stiffness = Spring.StiffnessMediumLow))
        }
    }

    // Droplet pull: the button stretches towards the bar as the liquid leaves it, and bulges as the
    // liquid comes back. A kick on a spring around zero, so it always ends exactly at rest.
    val pull = remember { Animatable(0f, visibilityThreshold = 0.001f) }
    val wasRecording = remember { booleanArrayOf(false) }
    LaunchedEffect(recording != null) {
        val started = recording != null
        if (started == wasRecording[0]) return@LaunchedEffect
        wasRecording[0] = started
        if (!started) delay(PULL_RETURN_MS) // the liquid needs this long to flow back
        pull.animateTo(0f, spring(dampingRatio = 0.42f, stiffness = 260f), initialVelocity = if (started) 4.2f else 3.2f)
    }

    // Docking side as a continuous direction (+1 right, -1 left): when a drag is released on the
    // other half of the screen, the content mirrors smoothly around the circle while the window
    // springs across, instead of flipping in one frame.
    val dirState = animateFloatAsState(
        targetValue = if (dockedRight) 1f else -1f,
        animationSpec = spring(dampingRatio = 0.8f, stiffness = 300f),
        label = "dockDirection",
    )
    val dir = { dirState.value }

    Box(Modifier.fillMaxSize()) {
        RecordingStack(
            expanded = recording != null,
            startedAt = lastRecording[0]?.startedAtElapsed ?: 0L,
            level = { if (recording != null) level else 0f },
            smoothLevel = { smoothLevel },
            merge = { merge.value },
            accent = accent,
            dir = dir,
            onCancel = onCancelClick,
        )

        PrimaryCircle(
            target = when {
                hasMessage -> 0.dp // the message pill takes its place
                recording != null -> ButtonSize
                processing -> ButtonSize
                presentation == OverlayPresentation.HIDDEN -> 0.dp
                presentation == OverlayPresentation.DOT -> DotSize
                else -> ButtonSize
            },
            content = when {
                hasMessage -> CircleContent.NONE
                recording != null -> CircleContent.CONFIRM
                processing -> CircleContent.PROGRESS
                presentation == OverlayPresentation.FULL -> CircleContent.MIC
                else -> CircleContent.NONE
            },
            accent = accent,
            translucent = recording == null && !processing && presentation != OverlayPresentation.FULL,
            level = { smoothLevel },
            merge = { merge.value },
            pull = { pull.value },
            dir = dir,
            onClick = when {
                recording != null -> onConfirmClick
                processing -> ({})
                else -> onMicClick
            },
        )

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

/** Dot → mic → ✓ → spinning star, always centered on the anchor; only its size, alpha and icon change. */
@Composable
private fun PrimaryCircle(
    target: Dp,
    content: CircleContent,
    accent: Color,
    translucent: Boolean,
    level: () -> Float,
    merge: () -> Float,
    pull: () -> Float,
    dir: () -> Float,
    onClick: () -> Unit,
) {
    val animatedSize by animateDpAsState(target, SizeSpring, label = "circleSize")
    val alpha by animateFloatAsState(if (translucent) 0.75f else 0.95f, FadeSpec, label = "circleAlpha")
    val circleColor by animateColorAsState(accent.copy(alpha = alpha), tween(180), label = "circleColor")
    if (animatedSize < 1.dp) return

    Box(
        // Diameter is read at layout time only: each animation frame re-places, never re-composes,
        // and every state (dot, mic, ✓, spinner) is centered on the same integer pixel.
        // While dragging a recording, ✓ shrinks to a small dot at the line's docked-side end.
        modifier = Modifier
            .anchorPlaced(
                dir,
                width = { mergeLerp(animatedSize, DragDotSize, merge()) },
                height = { mergeLerp(animatedSize, DragDotSize, merge()) },
            )
            .hitRegion()
            // A ring spreads when recording starts and when ✓ is tapped.
            .dropRipple(content == CircleContent.CONFIRM, accent)
            .dropRipple(content == CircleContent.PROGRESS, accent)
            .graphicsLayer {
                val m = merge()
                // ✓ breathes with the voice, about its center (not while it is a line).
                val s = if (content == CircleContent.CONFIRM) 1f + 0.08f * level() * (1f - m.coerceIn(0f, 1f)) else 1f
                val stretch = pull() * (1f - m.coerceIn(0f, 1f))
                scaleX = s * (1f + stretch)
                scaleY = s * (1f - 0.7f * stretch) // keeps its volume
                translationX = -dir() * stretch * PullShift.toPx()
                transformOrigin = TransformOrigin.Center
            },
        propagateMinConstraints = true,
    ) {
        // The button itself becomes the star; only this body rotates, the icons above stay upright.
        MorphingButtonBody(
            star = content == CircleContent.PROGRESS,
            color = circleColor,
            elevation = if (translucent) 1.dp else 4.dp,
        )
        // Sequential swap: the old icon is fully gone before the new one appears, so mic and
        // ✓ never overlap each other.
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
                .clickable(role = Role.Button, onClick = onClick)
                .graphicsLayer { this.alpha = (1f - 2.5f * merge()).coerceIn(0f, 1f) },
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
                    CircleContent.NONE, CircleContent.PROGRESS -> Unit // the star is the button's own shape
                    CircleContent.MIC -> DropIcon(Icons.Rounded.Mic, contentDescription = "Start dictation", tint = onColor(accent), modifier = iconModifier(26.dp))
                    CircleContent.CONFIRM -> DropIcon(Icons.Rounded.Check, contentDescription = "Finish and insert", tint = onColor(accent), modifier = iconModifier(26.dp))
                }
            }
        }
    }
}

/**
 * Everything that appears while recording, driven by one coordinator so the pieces are sequenced:
 *
 * Expand: Cancel ✕ travels out from under ✓ (on a bouncy spring) to the far end, and the strip
 * flows out behind it across the particle field. At rest they are three separate pieces with clear
 * gaps: ✓, the strip (the timer's background, same height, timer centered), ✕. The field and its
 * backdrop open around the strip.
 *
 * Collapse (finish or cancel): the ✕ icon and the timer fade first, the field fades, then ✕ and
 * the strip retract under ✓.
 *
 * Drag (merge = 1): the strip thins to a line through the field's middle, the timer hides, and ✓
 * and ✕ shrink to small dots flanking the line's two ends; releasing reverses it on a spring.
 *
 * Everything is placed in "inward" coordinates from the anchor (away from the docked edge), so it
 * mirrors for either dock side, continuously while [dir] animates.
 */
@Composable
private fun BoxScope.RecordingStack(
    expanded: Boolean,
    startedAt: Long,
    level: () -> Float,
    smoothLevel: () -> Float,
    merge: () -> Float,
    accent: Color,
    dir: () -> Float,
    onCancel: () -> Unit,
) {
    val flow = remember { Animatable(0f) } // strip head: 0 = under ✓, 1 = at the ✕ position
    val join = remember { Animatable(0f) } // 1 = one mass with the buttons, 0 = three separate pieces
    val knob = remember { Animatable(0f) } // ✕ swelling out of the strip's head, and its icon
    val timer = remember { Animatable(0f) }
    val panel = remember { Animatable(0f) }
    val flowPhase = remember { mutableFloatStateOf(0f) }
    val energy = remember { mutableFloatStateOf(0f) } // written by the visualizer, read by the backdrop
    LaunchedEffect(expanded) {
        if (expanded) {
            launch {
                join.snapTo(1f)
                // One mass until ✕ has nearly arrived; then the necks let go and recoil.
                delay(230)
                join.animateTo(0f, spring(dampingRatio = 0.6f, stiffness = 190f))
            }
            launch { flow.animateTo(1f, spring(dampingRatio = 0.62f, stiffness = 210f)) }
            launch {
                delay(60)
                panel.animateTo(1f, spring(dampingRatio = 0.82f, stiffness = 150f))
            }
            launch { knob.animateTo(1f, tween(220, delayMillis = 200, easing = FastOutSlowInEasing)) }
            launch { timer.animateTo(1f, tween(200, delayMillis = 300, easing = FastOutSlowInEasing)) }
        } else {
            launch { timer.animateTo(0f, tween(100)) }
            launch { panel.animateTo(0f, tween(240, easing = FastOutSlowInEasing)) }
            // The strip takes hold of both buttons again, then pulls ✕ back into ✓.
            launch { join.animateTo(1f, tween(150, easing = FastOutSlowInEasing)) }
            knob.animateTo(0f, tween(130))
            flow.animateTo(0f, spring(dampingRatio = 0.9f, stiffness = 260f))
        }
    }
    if (!expanded && flow.value <= 0.01f && panel.value <= 0.001f && timer.value <= 0.001f) return
    val m = merge()
    val mc = m.coerceIn(0f, 1f)

    // Soft backdrop: a horizontal band along the field's center line, fading to fully transparent
    // towards every edge (two gradients multiplied in an offscreen layer). It follows the voice
    // energy behind the dots: a faint compact band in silence, growing darker and wider when loud.
    // Read in the layer block only, so it never recomposes. Drawn first, under ✓ and ✕.
    if (panel.value > 0.001f) {
        Canvas(
            Modifier
                .anchorPlaced(dir, width = { BackdropWidth }, height = { BackdropHeight }, shift = { VizCenter })
                .graphicsLayer {
                    val strength = smoothstep(0f, 0.75f, energy.floatValue)
                    alpha = panel.value.coerceIn(0f, 1f) * sideFade(dir()) * (BackdropQuietAlpha + (1f - BackdropQuietAlpha) * strength)
                    // Flows out from under ✓ while opening.
                    val p = panel.value
                    scaleX = (BackdropRestScaleX + (1.05f - BackdropRestScaleX) * strength) * (0.2f + 0.8f * p)
                    scaleY = (BackdropRestScaleY + (1.1f - BackdropRestScaleY) * strength) * (0.4f + 0.6f * p)
                    translationX = dir() * VizCenter.toPx() * (1f - p)
                    compositingStrategy = CompositingStrategy.Offscreen
                },
        ) {
            // Drawn in columns whose height and center roll with the dots' swells: water, not a bar.
            val phase = flowPhase.floatValue
            val swell = 0.05f + 0.13f * smoothstep(0f, 0.75f, energy.floatValue)
            val column = size.width / BACKDROP_COLUMNS
            for (i in 0 until BACKDROP_COLUMNS) {
                // Whole-pixel edges: columns neither overlap nor leave gaps, so no seams.
                val x = (i * column).roundToInt().toFloat()
                val right = ((i + 1) * column).roundToInt().toFloat()
                val t = i / (BACKDROP_COLUMNS - 1f)
                withTransform({
                    translate(top = size.height * 0.3f * swell * sin(t * 7f - phase * 0.8f))
                    scale(1f, 1f - swell * (1f - sin(t * 11f + phase * 0.6f)), center)
                }) { drawRect(BackdropBand, Offset(x, 0f), Size(right - x, size.height)) }
            }
            drawRect(
                Brush.horizontalGradient(
                    0f to Color.Transparent,
                    0.25f to Color.Black.copy(alpha = 0.85f),
                    0.5f to Color.Black,
                    0.75f to Color.Black.copy(alpha = 0.85f),
                    1f to Color.Transparent,
                ),
                blendMode = BlendMode.DstIn,
            )
        }

        // Particle field radiating from the strip, centered on it and reaching under ✓ and ✕ (drawn
        // later, so on top). It opens from the ✓ side, like the strip. Grabbing it drags the overlay.
        Box(
            Modifier
                .anchorPlaced(dir, width = { VizFieldWidth }, height = { VizFieldHeight }, shift = { VizCenter })
                .hitRegion()
                .graphicsLayer {
                    val p = panel.value
                    alpha = p.coerceIn(0f, 1f) * (1f - 0.35f * merge().coerceIn(0f, 1f)) * sideFade(dir())
                    scaleX = 0.25f + 0.75f * p
                    scaleY = 0.55f + 0.45f * p
                    transformOrigin = TransformOrigin(if (dir() > 0f) 0.85f else 0.15f, 0.5f) // the center of ✓
                },
        ) {
            DotMatrixVisualizer(
                level = level,
                accent = accent,
                spineLength = VizWidth,
                spineThickness = StripHeight,
                energy = energy,
                flow = flowPhase,
                modifier = Modifier.fillMaxSize(),
            )
        }
    }

    // ✕ travels out from under ✓ with the flow (its head on a bouncy spring) to its own spot; the
    // strip grows behind it, always stopping ButtonGap short of both buttons, so at rest ✓, the
    // strip and ✕ are three separate pieces. Only a drag turns them into a line with two dots.
    val f = flow.value
    if (f > 0.01f) {
        // The liquid body: while flowing it joins ✓ and ✕ into one mass; at rest it is the timer
        // strip, and in a drag the line. Drawn in inward coordinates and mirrored with scaleX so it
        // always runs away from the docked edge. No layer alpha: that would clip the swells.
        val bodyPath = remember { Path() }
        Canvas(
            Modifier
                .anchorPlaced(dir, width = { CancelCenter + ButtonSize / 2 }, height = { ButtonSize }, endInset = 0.dp)
                .graphicsLayer { scaleX = -dir() },
        ) {
            val cy = size.height / 2f
            val radius = ButtonSize.toPx() / 2f
            val cancelX = CancelCenter.toPx() * f
            val j = join.value * (1f - mc)
            val goo = j.coerceIn(0f, 1f)
            val stripHalf = StripHeight.toPx() / 2f
            // Short = thick, stretched = thin, like any pulled drop.
            val pulled = smoothstep(0.1f, 1f, f)
            val restHalf = stripHalf + (radius * 0.72f - stripHalf) * goo * (1f - pulled)
            val lineHalf = LineThickness.toPx() / 2f * (1f + 0.6f * smoothLevel())
            val half = restHalf + (lineHalf - restHalf) * mc
            // Joined: from under ✓ to under ✕. Rest: from just past ✓ to just before ✕ (letting go
            // recoils a little past that). Drag: from beside the ✓ dot to beside the ✕ dot.
            val dragInset = DragDotSize.toPx() / 2f + 4.dp.toPx()
            val gap = StripStart.toPx() * (1f - j.coerceIn(-0.12f, 1f))
            val start = gap + (dragInset - gap) * mc
            val restEnd = cancelX - gap
            val end = restEnd + ((cancelX - dragInset) - restEnd) * mc
            if (end > start + 1f) {
                val swell = (1f - mc) * (goo * 2.5f + 1.6f * smoothLevel()).dp.toPx()
                val phase = flowPhase.floatValue * 1.4f
                val tint = androidx.compose.ui.graphics.lerp(StripFill, accent, maxOf(mc, 0.6f * goo))
                if (goo > 0.01f) {
                    // Frosted skin around the mass while it flows.
                    bodyPath.setLiquidBody(start, end, cy, half, radius, j, swell, phase, grow = 5.dp.toPx() * goo)
                    drawPath(bodyPath, androidx.compose.ui.graphics.lerp(accent, Color.White, 0.35f), alpha = 0.2f * goo)
                }
                bodyPath.setLiquidBody(start, end, cy, half, radius, j, swell, phase)
                drawPath(
                    bodyPath,
                    Brush.verticalGradient(
                        listOf(androidx.compose.ui.graphics.lerp(tint, Color.White, 0.16f), tint),
                        startY = cy - half,
                        endY = cy + half,
                    ),
                    alpha = StripAlpha - 0.2f * goo,
                )
                drawPath(bodyPath, TopLight, alpha = (0.1f + 0.25f * goo) * (1f - mc), style = Stroke(1.2.dp.toPx()))
            }
        }

        // Cancel ✕: its own four-lobed button at the far end (rounds off to a small accent dot in a drag).
        val cancelPath = remember { Path() }
        val emerge = smoothstep(0.1f, 0.55f, f) // grows as it leaves ✓
        Box(
            Modifier
                .anchorPlaced(
                    dir,
                    width = { mergeLerp(ButtonSize, DragDotSize, merge().coerceIn(0f, 1f)) * emerge },
                    height = { mergeLerp(ButtonSize, DragDotSize, merge().coerceIn(0f, 1f)) * emerge },
                    shift = { CancelCenter * f },
                )
                .hitRegion()
                .graphicsLayer {
                    // A drop in flight: longer along its path the faster it moves, round when it stops.
                    val rush = (kotlin.math.abs(flow.velocity) * 0.03f).coerceAtMost(0.24f) * (1f - merge().coerceIn(0f, 1f))
                    scaleX = 1f + rush
                    scaleY = 1f - 0.7f * rush
                }
                .drawBehind {
                    val color = androidx.compose.ui.graphics.lerp(StripFill, accent, merge().coerceIn(0f, 1f))
                    cancelPath.setClover(size, roundness = merge().coerceIn(0f, 1f))
                    drawPath(cancelPath, color, alpha = StripAlpha)
                    drawPath(cancelPath, TopLight, alpha = 0.12f * (1f - merge().coerceIn(0f, 1f)))
                }
                .clip(CloverShape)
                .clickable(enabled = expanded, role = Role.Button, onClickLabel = "Cancel recording", onClick = onCancel),
            contentAlignment = Alignment.Center,
        ) {
            DropIcon(
                Icons.Rounded.Close,
                contentDescription = "Cancel recording",
                tint = Color.White,
                modifier = Modifier
                    .requiredSize(26.dp)
                    .graphicsLayer {
                        alpha = knob.value * (1f - 2.5f * merge()).coerceIn(0f, 1f)
                        val s = 0.6f + 0.4f * knob.value
                        scaleX = s
                        scaleY = s
                    },
            )
        }
    }

    // Timer in the middle of the strip (the strip is its background, at exactly its height).
    if (timer.value > 0.001f) {
        Box(
            Modifier
                .anchorPlaced(dir, width = { TimerWidth }, height = { StripHeight }, shift = { VizCenter + CancelCenter * ((flow.value - 1f) / 2f) }) // rides the strip
                .graphicsLayer {
                    val hide = (1f - 3f * merge()).coerceIn(0f, 1f) // gone early in a drag
                    alpha = timer.value * hide * sideFade(dir())
                    val s = (0.85f + 0.15f * timer.value) * (0.7f + 0.3f * hide)
                    scaleX = s
                    scaleY = s
                },
            contentAlignment = Alignment.Center,
        ) {
            ElapsedTimer(active = expanded, startedAt = startedAt)
        }
    }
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
                .shadow(4.dp, MessageShape)
                .clip(MessageShape)
                .background(Brush.verticalGradient(listOf(androidx.compose.ui.graphics.lerp(container, Color.White, 0.12f), container)))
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
 * Places a [width]×[height] box centered [up] above the window's vertical middle, with its
 * edge-side end [endInset] beyond the anchor ([ANCHOR_INSET_DP] from the docked edge; negative =
 * stops short of it). The default inset of width / 2 centers a circle on the anchor. Sizes are
 * rounded to even pixels and the anchor is an integer pixel, so centers never drift by even 1px
 * while sizes animate. (The window's heights are even pixels too, see [OverlayWindow].)
 */
private fun Modifier.anchorPlaced(
    dir: () -> Float,
    width: () -> Dp,
    height: () -> Dp,
    endInset: Dp? = null,
    up: () -> Dp = { 0.dp },
    shift: () -> Dp = { 0.dp },
): Modifier = layout { measurable, constraints ->
    val h = evenPx(height().toPx())
    val w = evenPx(width().toPx())
    val placeable = measurable.measure(Constraints.fixed(w, h))
    val boxW = constraints.maxWidth
    val boxH = constraints.maxHeight
    layout(boxW, boxH) {
        // The window is symmetric about the circle, so the anchor is its exact center.
        val anchor = boxW / 2
        val inset = endInset?.roundToPx() ?: (w / 2)
        // Box center in "inward" coordinates (away from the docked edge); [shift] moves it inward.
        val inward = shift().roundToPx() - inset + w / 2
        // dir = +1 docked right (inward is -x), -1 docked left; in between while mirroring, so a
        // side change slides the content across the anchor instead of jumping.
        val left = anchor - (dir() * inward).roundToInt() - w / 2
        placeable.place(left, boxH / 2 - up().roundToPx() - h / 2)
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

/** Linear interpolation that also extrapolates, so a bouncy spring's overshoot carries through. */
private fun mergeLerp(from: Dp, to: Dp, t: Float): Dp = from + (to - from) * t

/** Fades side content out while it mirrors across the anchor (dir passing through 0). */
private fun sideFade(dir: Float): Float = smoothstep(0.15f, 0.85f, kotlin.math.abs(dir))

private fun smoothstep(edge0: Float, edge1: Float, x: Float): Float {
    val t = ((x - edge0) / (edge1 - edge0)).coerceIn(0f, 1f)
    return t * t * (3f - 2f * t)
}


private fun onColor(background: Color) = if (background.luminance() > 0.55f) Color(0xFF101014) else Color.White

private fun formatElapsed(ms: Long): String {
    val totalSeconds = ms / 1000
    return "%d:%02d".format(totalSeconds / 60, totalSeconds % 60)
}
