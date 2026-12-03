package com.example.voiceflow

import com.example.voiceflow.ui.overlay.Droplets
import com.example.voiceflow.ui.overlay.LiquidContour
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DropletsTest {
    private fun Droplets.run(seconds: Float, vx: Float, vy: Float) = repeat((seconds / 0.004f).toInt()) { step(0.004f, vx, vy, it * 0.004f, 1f) }

    @Test
    fun droplets_trail_a_moving_drop_and_come_home() {
        val d = Droplets()
        d.run(0.5f, 900f, 0f)
        assertFalse(d.gathered)
        assertTrue("they trail behind", d.x.average() < -50.0)
        assertTrue("they leave the drop", d.x.indices.count { hypot(d.x[it], d.y[it]) > 75f } >= 3)
        assertTrue("within reach", d.x.indices.all { hypot(d.x[it], d.y[it]) <= Droplets.REACH_DP + 0.5f })
        d.run(1.2f, 0f, 0f)
        assertTrue("all home", d.gathered)
    }

    @Test
    fun slow_moves_keep_one_drop() {
        val d = Droplets()
        d.run(1f, 120f, 60f)
        assertTrue(d.x.indices.all { hypot(d.x[it], d.y[it]) + Droplets.SIZE[it] * 58f < 70f })
    }

    private fun loops(x: Float): Int {
        var n = 0
        LiquidContour().trace(58f, { _, _ -> 1f }, floatArrayOf(x), floatArrayOf(3f), floatArrayOf(16f), 1, 24f, 4.3f) { _, _, count ->
            n++
            assertTrue(count > 4)
        }
        return n
    }

    @Test
    fun close_drops_join_and_far_drops_part() {
        assertEquals(1, loops(0f))
        assertEquals(1, loops(78f))
        assertEquals(2, loops(115f))
    }

    @Test
    fun a_drop_inside_leaves_the_outline_round() {
        LiquidContour().trace(58f, { _, _ -> 1f }, floatArrayOf(0f), floatArrayOf(0f), floatArrayOf(16f), 1, 24f, 4.3f) { px, py, n ->
            for (i in 0 until n) assertTrue(abs(hypot(px[i], py[i]) - 58f) < 0.6f)
        }
    }
}
