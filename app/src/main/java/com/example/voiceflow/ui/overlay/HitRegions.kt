package com.example.voiceflow.ui.overlay

import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.remember
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned

/**
 * The overlay's real touch targets (circle, ✕, message pill, particle field while recording), in window pixels. The window root
 * only accepts a gesture that starts on one of them (plus [slopPx]); a touch on the transparent
 * rest of the window neither taps nor drags anything.
 */
class HitRegions(private val slopPx: Float, private val minSizePx: Float) {
    private val rects = LinkedHashMap<Any, Rect>()

    fun put(key: Any, rect: Rect) {
        rects[key] = rect
    }

    fun remove(key: Any) {
        rects.remove(key)
    }

    /** Each target counts as at least [minSizePx] square (small dot) plus [slopPx] all round. */
    fun contains(x: Float, y: Float): Boolean = rects.values.any { r ->
        if (r.isEmpty) return@any false
        val halfW = maxOf(r.width, minSizePx) / 2f + slopPx
        val halfH = maxOf(r.height, minSizePx) / 2f + slopPx
        kotlin.math.abs(x - r.center.x) <= halfW && kotlin.math.abs(y - r.center.y) <= halfH
    }
}

val LocalHitRegions = staticCompositionLocalOf<HitRegions?> { null }

/** Registers this element's on-screen bounds as a touch target while it is composed. */
fun Modifier.hitRegion(): Modifier = composed {
    val regions = LocalHitRegions.current
    val key = remember { Any() }
    DisposableEffect(regions, key) {
        onDispose { regions?.remove(key) }
    }
    if (regions == null) this else onGloballyPositioned { regions.put(key, it.boundsInRoot()) }
}
