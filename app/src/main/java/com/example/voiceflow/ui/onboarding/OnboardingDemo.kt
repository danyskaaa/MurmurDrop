package com.example.voiceflow.ui.onboarding

import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.runtime.Composable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.text.font.FontStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.voiceflow.ui.drop.Drop
import com.example.voiceflow.ui.drop.DropCard
import com.example.voiceflow.ui.drop.DropIcon
import com.example.voiceflow.ui.drop.DropText
import com.example.voiceflow.ui.overlay.CloverShape
import com.example.voiceflow.ui.overlay.DotMatrixVisualizer
import com.example.voiceflow.ui.overlay.MorphingButtonBody
import kotlin.math.abs
import kotlin.math.sin

private enum class DemoStage(val caption: String) {
    IDLE("Tap the mic in any text field"),
    RECORDING("Speak naturally"),
    CONFIRM("Tap ✓ when you're done"),
    PROCESSING("MurmurDrop cleans it up"),
    DONE("Clean text drops in"),
}

// Timeline in seconds.
private const val LOOP_S = 11f
private const val MIC_TAP = 1.5f
private const val CONFIRM_AT = 4.9f
private const val CONFIRM_TAP = 5.6f
private const val DROP_AT = 7.4f

private fun stageAt(t: Float) = when {
    t < MIC_TAP -> DemoStage.IDLE
    t < CONFIRM_AT -> DemoStage.RECORDING
    t < CONFIRM_TAP -> DemoStage.CONFIRM
    t < DROP_AT -> DemoStage.PROCESSING
    else -> DemoStage.DONE
}

private val StripColor = Color(0xFF1C1C22)

/** A looping miniature of one dictation, built from the overlay's own visualizer and shapes. */
@Composable
internal fun DictationDemo(modifier: Modifier = Modifier) {
    val context = LocalContext.current
    val animationsOff = remember {
        Settings.Global.getFloat(context.contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f
    }
    val clock = rememberInfiniteTransition(label = "demo").animateFloat(
        initialValue = 0f,
        targetValue = LOOP_S,
        animationSpec = infiniteRepeatable(tween((LOOP_S * 1000).toInt(), easing = LinearEasing)),
        label = "time",
    )
    // With system animations off, show the finished result instead of a frozen first frame.
    val time = { if (animationsOff) LOOP_S - 1.5f else clock.value }
    val stage by remember { derivedStateOf { stageAt(time()) } }
    val seconds by remember { derivedStateOf { (time() - MIC_TAP).toInt().coerceIn(0, 59) } }
    val colors = Drop.colors

    Column(
        modifier.clearAndSetSemantics {
            contentDescription = "Demo: tap the floating mic, speak, tap the check mark, and clean text appears in the message field."
        },
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        DropCard {
            Box(Modifier.fillMaxWidth().height(296.dp).padding(16.dp)) {
                DropText(
                    "When are we meeting?",
                    style = Drop.type.note,
                    color = colors.onMist,
                    modifier = Modifier
                        .background(colors.mist, RoundedCornerShape(20.dp, 20.dp, 20.dp, 6.dp))
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                )
                SpokenLine(time, Modifier.align(Alignment.TopEnd).padding(top = 52.dp))
                DemoOverlay(stage, time, seconds)
                MessageField(stage, time, Modifier.align(Alignment.BottomCenter))
            }
        }
        AnimatedContent(
            targetState = stage,
            transitionSpec = {
                (fadeIn(tween(220)) + slideInVertically { it / 2 }) togetherWith (fadeOut(tween(120)) + slideOutVertically { -it / 2 })
            },
            contentAlignment = Alignment.Center,
            label = "caption",
            modifier = Modifier.fillMaxWidth().padding(top = 12.dp),
        ) {
            DropText(
                it.caption,
                style = Drop.type.heading,
                color = colors.accent,
                textAlign = TextAlign.Center,
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
}

private val SPOKEN = "um so let's meet at, uh, five tomorrow".split(" ")

/** What is being said, word by word. */
@Composable
private fun SpokenLine(time: () -> Float, modifier: Modifier) {
    val count by remember {
        derivedStateOf {
            val t = time()
            if (t < MIC_TAP + 0.5f || t >= DROP_AT) 0 else ((t - MIC_TAP - 0.5f) / 0.33f).toInt().coerceIn(0, SPOKEN.size)
        }
    }
    DropText(
        text = if (count == 0) "" else "“" + SPOKEN.take(count).joinToString(" ") + (if (count == SPOKEN.size) "”" else "…"),
        style = Drop.type.note.copy(fontStyle = FontStyle.Italic),
        color = Drop.colors.inkSoft,
        textAlign = TextAlign.End,
        maxLines = 2,
        modifier = modifier.widthIn(max = 220.dp),
    )
}

@Composable
private fun BoxScope.DemoOverlay(stage: DemoStage, time: () -> Float, seconds: Int) {
    val colors = Drop.colors
    val recording = stage == DemoStage.RECORDING || stage == DemoStage.CONFIRM
    // 0 = only the button, 1 = the whole recording bar.
    val open = { smooth(MIC_TAP, MIC_TAP + 0.5f, time()) * (1f - smooth(CONFIRM_TAP, CONFIRM_TAP + 0.35f, time())) }

    Box(
        Modifier
            .align(Alignment.BottomEnd)
            .padding(bottom = 62.dp)
            .fillMaxWidth()
            .height(104.dp),
    ) {
        Box(
            Modifier
                .fillMaxSize()
                .graphicsLayer {
                    val o = open()
                    alpha = o
                    scaleX = 0.5f + 0.5f * o
                    scaleY = 0.7f + 0.3f * o
                    transformOrigin = TransformOrigin(0.92f, 0.5f)
                },
        ) {
            if (recording) {
                DotMatrixVisualizer(
                    level = { voice(time()) },
                    accent = colors.accent,
                    spineLength = 96.dp,
                    spineThickness = 20.dp,
                    modifier = Modifier.align(Alignment.CenterEnd).offset(x = (-32).dp).size(164.dp, 104.dp),
                )
            }
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .offset(x = (-66).dp)
                    .size(96.dp, 20.dp)
                    .background(StripColor, CircleShape),
                contentAlignment = Alignment.Center,
            ) {
                DropText("0:" + seconds.toString().padStart(2, '0'), style = Drop.type.tiny, color = Color.White)
            }
            Box(
                Modifier
                    .align(Alignment.CenterEnd)
                    .offset(x = (-168).dp)
                    .size(56.dp)
                    .background(StripColor, CloverShape),
                contentAlignment = Alignment.Center,
            ) {
                DropIcon(Icons.Rounded.Close, contentDescription = null, tint = Color.White, modifier = Modifier.size(26.dp))
            }
        }
        // Mic, ✓ and star share one spot (center 32dp from the edge).
        Box(
            Modifier
                .align(Alignment.CenterEnd)
                .offset(x = (-4).dp)
                .size(56.dp)
                .graphicsLayer {
                    val press = 1f - 0.12f * (pulse(time(), MIC_TAP) + pulse(time(), CONFIRM_TAP))
                    scaleX = press
                    scaleY = press
                },
        ) {
            MorphingButtonBody(
                star = stage == DemoStage.PROCESSING,
                color = colors.accent,
                elevation = 3.dp,
                modifier = Modifier.fillMaxSize(),
            )
            AnimatedContent(
                targetState = when {
                    recording -> 1
                    stage == DemoStage.PROCESSING -> 2
                    else -> 0
                },
                transitionSpec = { fadeIn(tween(160, delayMillis = 80)) togetherWith fadeOut(tween(80)) },
                contentAlignment = Alignment.Center,
                label = "demoIcon",
            ) { icon ->
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    when (icon) {
                        0 -> DropIcon(Icons.Rounded.Mic, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(26.dp))
                        1 -> DropIcon(Icons.Rounded.Check, contentDescription = null, tint = colors.onAccent, modifier = Modifier.size(26.dp))
                        else -> Unit // the button itself is the star
                    }
                }
            }
        }
        // Finger taps: a ring expanding from the button.
        val ring = colors.accent
        Canvas(Modifier.align(Alignment.CenterEnd).offset(x = (-4).dp).size(56.dp)) {
            for (tap in floatArrayOf(MIC_TAP, CONFIRM_TAP)) {
                val p = (time() - (tap - 0.15f)) / 0.6f
                if (p in 0f..1f) drawCircle(ring, radius = size.minDimension / 2f * (0.8f + 0.7f * p), alpha = 0.35f * (1f - p))
            }
        }
    }
}

@Composable
private fun MessageField(stage: DemoStage, time: () -> Float, modifier: Modifier) {
    val colors = Drop.colors
    Box(
        modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            // The text lands like a drop: one ring spreads from the field.
            .drawBehind {
                val p = (time() - DROP_AT - 0.15f) / 0.7f
                if (p in 0f..1f) {
                    val grow = 7.dp.toPx() * p
                    drawRoundRect(
                        colors.accent,
                        topLeft = Offset(-grow, -grow),
                        size = Size(size.width + 2 * grow, size.height + 2 * grow),
                        cornerRadius = CornerRadius(size.height / 2f + grow),
                        alpha = 0.45f * (1f - p),
                        style = Stroke(2.dp.toPx()),
                    )
                }
            }
            .background(colors.well, CircleShape)
            .padding(horizontal = 18.dp),
        contentAlignment = Alignment.CenterStart,
    ) {
        if (stage == DemoStage.DONE) {
            DropText(
                "Let's meet at five tomorrow.",
                style = Drop.type.body.copy(fontWeight = FontWeight.Medium),
                color = colors.ink,
                maxLines = 1,
                modifier = Modifier.graphicsLayer {
                    // Drops in from above with a small settle, fades before the loop restarts.
                    val p = ((time() - DROP_AT) / 0.55f).coerceIn(0f, 1f)
                    val settle = 1f - (1f - p) * (1f - p) * (1f - 2.2f * p)
                    translationY = -34.dp.toPx() * (1f - settle)
                    alpha = smooth(0f, 0.5f, p) * (1f - smooth(LOOP_S - 0.5f, LOOP_S - 0.1f, time()))
                },
            )
        } else {
            DropText("Message", style = Drop.type.body, color = colors.inkSoft)
        }
    }
}

/** A synthetic voice: syllables with short pauses. */
private fun voice(t: Float): Float {
    if (t < MIC_TAP + 0.5f || t > CONFIRM_AT) return 0f
    return (abs(sin(t * 7.3f)) * (0.55f + 0.45f * sin(t * 2.1f))).coerceIn(0f, 1f)
}

/** 1 at [at], falling to 0 within 0.18 s on both sides. */
private fun pulse(t: Float, at: Float): Float = (1f - abs(t - at) / 0.18f).coerceIn(0f, 1f)

private fun smooth(from: Float, to: Float, x: Float): Float {
    val p = ((x - from) / (to - from)).coerceIn(0f, 1f)
    return p * p * (3f - 2f * p)
}
