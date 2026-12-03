package com.example.voiceflow.ui.drop

import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.selection.LocalTextSelectionColors
import androidx.compose.foundation.text.selection.TextSelectionColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp

/*
 * MurmurDrop's own design system, built on Compose Foundation only (no Material components).
 * One idea runs through it: everything is water. Shapes are round with one tighter corner, the tip
 * of a drop; surfaces are lit from above; states fill, ripple and settle.
 */

/** Colors by role, around the app icon's blue. */
@Immutable
class DropColors(
    val isLight: Boolean,
    /** Page and the pool of blue at its top. */
    val page: Color,
    val pagePool: Color,
    /** Cards are translucent: the page's blue shows through, more so towards the bottom. */
    val card: Color,
    val cardPool: Color,
    val rim: Color,
    /** Recessed areas: fields, switch and slider tracks. */
    val well: Color,
    val ink: Color,
    val inkSoft: Color,
    val line: Color,
    val accent: Color,
    val onAccent: Color,
    /** Tinted backing for icons and soft buttons. */
    val wash: Color,
    val onWash: Color,
    /** Neutral tinted backing (an empty drop, notices). */
    val mist: Color,
    val onMist: Color,
    val danger: Color,
    val dangerWash: Color,
    val onDangerWash: Color,
    val success: Color,
)

private val Daylight = DropColors(
    isLight = true,
    page = Color(0xFFEDF3FB),
    pagePool = Color(0xFFCFE1FA),
    card = Color(0xD9FFFFFF),
    cardPool = Color(0xB8F1F7FF),
    rim = Color(0xFFFFFFFF),
    well = Color(0xFFE3ECF7),
    ink = Color(0xFF0D1B33),
    inkSoft = Color(0xFF4A5B73),
    line = Color(0xFFD5E0ED),
    accent = Color(0xFF2563EB),
    onAccent = Color(0xFFFFFFFF),
    wash = Color(0xFFDBE8FF),
    onWash = Color(0xFF123A94),
    mist = Color(0xFFD7E4F3),
    onMist = Color(0xFF1C3754),
    danger = Color(0xFFB3261E),
    dangerWash = Color(0xFFFFE1DE),
    onDangerWash = Color(0xFF5E120D),
    success = Color(0xFF1A8650),
)

private val Deep = DropColors(
    isLight = false,
    page = Color(0xFF08101E),
    pagePool = Color(0xFF12274A),
    card = Color(0xD917243A),
    cardPool = Color(0xB8183056),
    rim = Color(0x2EFFFFFF),
    well = Color(0xFF0D1728),
    ink = Color(0xFFE6EEF9),
    inkSoft = Color(0xFFAFBFD4),
    line = Color(0xFF2B3B54),
    accent = Color(0xFF7FB1FF),
    onAccent = Color(0xFF05204F),
    wash = Color(0xFF1F4179),
    onWash = Color(0xFFDCE9FF),
    mist = Color(0xFF2A3E58),
    onMist = Color(0xFFD5E5F8),
    danger = Color(0xFFFFB4AB),
    dangerWash = Color(0xFF5C1B17),
    onDangerWash = Color(0xFFFFDAD6),
    success = Color(0xFF2FA568),
)

/** Type: tight, heavy headings over relaxed body text. */
@Immutable
class DropType {
    val display = TextStyle(fontSize = 30.sp, lineHeight = 35.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em)
    val figure = TextStyle(fontSize = 25.sp, lineHeight = 30.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.02).em, fontFeatureSettings = "tnum")
    val title = TextStyle(fontSize = 20.sp, lineHeight = 26.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.01).em)
    val heading = TextStyle(fontSize = 16.sp, lineHeight = 22.sp, fontWeight = FontWeight.SemiBold)
    val body = TextStyle(fontSize = 16.sp, lineHeight = 23.sp)
    val note = TextStyle(fontSize = 14.sp, lineHeight = 20.sp)
    val small = TextStyle(fontSize = 12.5.sp, lineHeight = 17.sp)
    val label = TextStyle(fontSize = 14.sp, lineHeight = 18.sp, fontWeight = FontWeight.SemiBold)
    val tiny = TextStyle(fontSize = 11.5.sp, lineHeight = 15.sp, fontWeight = FontWeight.Medium)
}

object Drop {
    val colors: DropColors @Composable @ReadOnlyComposable get() = LocalDropColors.current
    val type = DropType()
}

private val LocalDropColors = staticCompositionLocalOf { Daylight }

/** Color of text and icons that don't set their own. Unspecified = [DropColors.ink]. */
val LocalInk = staticCompositionLocalOf { Color.Unspecified }

@Composable
fun DropTheme(dark: Boolean = isSystemInDarkTheme(), content: @Composable () -> Unit) {
    val colors = if (dark) Deep else Daylight
    val ripple = remember(colors) { WaterIndication(colors.accent) }
    val selection = remember(colors) { TextSelectionColors(colors.accent, colors.accent.copy(alpha = 0.3f)) }
    CompositionLocalProvider(
        LocalDropColors provides colors,
        LocalInk provides Color.Unspecified,
        LocalIndication provides ripple,
        LocalTextSelectionColors provides selection,
        content = content,
    )
}

// --- Shapes: round, with the drop's tip at the top end ---

/** Small icons, numbers, checks. */
val TeardropShape = RoundedCornerShape(topStartPercent = 50, topEndPercent = 20, bottomEndPercent = 50, bottomStartPercent = 50)

/** Buttons and the selected part of a switcher. */
val DropPillShape = RoundedCornerShape(topStartPercent = 50, topEndPercent = 26, bottomEndPercent = 50, bottomStartPercent = 50)
val CardShape = RoundedCornerShape(topStart = 30.dp, topEnd = 12.dp, bottomEnd = 30.dp, bottomStart = 30.dp)
val FieldShape = RoundedCornerShape(topStart = 22.dp, topEnd = 8.dp, bottomEnd = 22.dp, bottomStart = 22.dp)

/** The app icon's drop, fitted to the box and centered. */
object DropShape : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density): Outline =
        Outline.Generic(Path().apply { setDrop(size) })
}

/** The icon's path is 28x39 units with its tip at the top center. */
internal fun Path.setDrop(size: Size) {
    rewind()
    val u = minOf(size.width / 28f, size.height / 39f)
    val left = (size.width - 28f * u) / 2f
    val top = (size.height - 39f * u) / 2f
    fun x(v: Float) = left + v * u
    fun y(v: Float) = top + v * u
    moveTo(x(14f), y(0f))
    cubicTo(x(14f), y(0f), x(0f), y(16f), x(0f), y(25f))
    arcTo(Rect(x(0f), y(11f), x(28f), y(39f)), 180f, -180f, false)
    cubicTo(x(28f), y(16f), x(14f), y(0f), x(14f), y(0f))
    close()
}
