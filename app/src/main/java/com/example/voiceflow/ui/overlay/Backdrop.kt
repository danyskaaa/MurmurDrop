package com.example.voiceflow.ui.overlay

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.Shader
import android.os.Build
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import kotlin.math.PI
import kotlin.math.cos
import kotlin.math.sin

/** What lies behind the sphere: pictures of the windows below, bottom first. Lives in memory only. */
@Stable
class Backdrop {
    class Layer(bitmap: Bitmap, bounds: Rect, clamp: Boolean) {
        internal val paint = Paint(Paint.FILTER_BITMAP_FLAG or Paint.ANTI_ALIAS_FLAG).apply {
            // Past its edge a full-screen picture is stretched on; a smaller window simply ends.
            val tile = if (!clamp && Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) Shader.TileMode.DECAL else Shader.TileMode.CLAMP
            shader = BitmapShader(bitmap, tile, tile).apply {
                setLocalMatrix(Matrix().apply { setTranslate(bounds.left.toFloat(), bounds.top.toFloat()) })
            }
        }
    }

    var layers by mutableStateOf<List<Layer>>(emptyList())
}

/** Where the clear middle of the glass ends and its rim begins, as a part of the radius. */
internal const val LENS_EDGE = 0.82f

/**
 * A disc of glass: fixed triangles, each corner of which shows the screen where a ray through the
 * lens would end. The middle magnifies; the thick rim squeezes the surroundings into a ring.
 */
internal class LensMesh {
    /** The last rings make the rim, which starts again at the radius where the middle ends. */
    private val radii = FloatArray(RINGS + 1) { i ->
        if (i <= INNER) LENS_EDGE * i / INNER else LENS_EDGE + (1f - LENS_EDGE) * (i - INNER - 1) / (RINGS - INNER - 1)
    }
    private val count = (RINGS + 1) * (SECTORS + 1)
    private val at = FloatArray(count * 2)
    private val from = FloatArray(count * 2)
    private val indices: ShortArray

    init {
        val list = ArrayList<Short>()
        for (i in 0 until RINGS) {
            for (s in 0 until SECTORS) {
                val a = i * (SECTORS + 1) + s
                val b = a + SECTORS + 1
                for (v in intArrayOf(a, b, a + 1, a + 1, b, b + 1)) list += v.toShort()
            }
        }
        indices = list.toShortArray()
    }

    /** Drawn around ([x], [y]); that point is at ([screenX], [screenY]) on the screen. */
    fun draw(canvas: Canvas, layers: List<Backdrop.Layer>, x: Float, y: Float, screenX: Float, screenY: Float, r: Float, t: Float, level: Float) {
        var n = 0
        for (i in 0..RINGS) {
            val p = radii[i]
            val bend = if (i <= INNER) 0.5f * p + 0.42f * p * p * p else 1.45f - 0.45f * (p - LENS_EDGE) / (1f - LENS_EDGE)
            // The voice ripples through the glass; nothing moves at the very middle and edge.
            val ripple = 1f + (0.008f + 0.06f * level) * sin(p * 11f - t * 5f) * p * (1f - p) * 4f
            for (s in 0..SECTORS) {
                val a = s * 2f * PI.toFloat() / SECTORS
                val dx = cos(a) * r
                val dy = sin(a) * r
                at[n] = x + dx * p
                at[n + 1] = y + dy * p
                from[n] = screenX + dx * bend * ripple
                from[n + 1] = screenY + dy * bend * ripple
                n += 2
            }
        }
        for (layer in layers) {
            canvas.drawVertices(Canvas.VertexMode.TRIANGLES, count * 2, at, 0, from, 0, null, 0, indices, 0, indices.size, layer.paint)
        }
    }

    private companion object {
        const val INNER = 14
        const val RINGS = 20
        const val SECTORS = 56
    }
}
