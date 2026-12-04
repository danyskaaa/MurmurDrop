package com.example.voiceflow

import com.example.voiceflow.ui.overlay.Droplets
import com.example.voiceflow.ui.overlay.LiquidContour
import kotlin.math.abs
import kotlin.math.hypot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DropletsTest {
    private fun Droplets.run(seconds: Float, vx: Float, vy: Float, linger: Boolean = true) = repeat((seconds / 0.004f).toInt()) { step(0.004f, vx, vy, it * 0.004f, 1f, linger) }

    private fun outside(d: Droplets) = (0 until Droplets.COUNT).count { hypot(d.x[it], d.y[it]) > 58f }

    @Test
    fun lobes_trail_a_fast_drop_and_come_home() {
        val d = Droplets()
        d.run(0.6f, 450f, 0f) // an ordinary drag
        assertTrue("all lobes part", outside(d) == Droplets.COUNT)
        assertTrue("they trail behind", (0 until Droplets.COUNT).all { d.x[it] < 0f })
        assertTrue("within the window", d.x.indices.all { hypot(d.x[it], d.y[it]) < 135f })
        d.run(6f, 0f, 0f)
        assertTrue("all home", d.gathered)
    }

    @Test
    fun parting_grows_with_speed() {
        fun reach(speed: Float) = Droplets().let { d ->
            d.run(1f, speed, 0f)
            hypot(d.x[0], d.y[0])
        }
        assertEquals(0f, reach(20f), 0f)
        assertTrue(reach(70f) < reach(120f) && reach(120f) < reach(220f))
    }

    @Test
    fun stopping_throws_lobes_on_before_they_come_home() {
        val d = Droplets()
        d.run(0.6f, 450f, 0f)
        val before = d.x[0]
        d.run(0.02f, 0f, 0f)
        assertTrue(d.x[0] > before)
        d.run(6f, 0f, 0f)
        assertTrue(d.gathered)
    }

    @Test
    fun parted_water_lingers_then_drifts_home() {
        val d = Droplets()
        d.run(0.6f, 300f, 0f)
        d.run(0.8f, 0f, 0f)
        assertTrue("still apart", outside(d) >= 4)
        d.run(0.9f, 0f, 0f)
        assertTrue("on the way", !d.gathered)
        d.run(4.5f, 0f, 0f)
        assertTrue("home", d.gathered)
    }

    @Test
    fun a_finished_drop_gathers_quickly() {
        val d = Droplets()
        d.run(0.6f, 300f, 0f)
        d.run(1f, 0f, 0f, linger = false)
        assertTrue(d.gathered)
    }

    private fun loops(x: Float): Int {
        var n = 0
        LiquidContour().trace(58f, { _, _ -> 1f }, floatArrayOf(x), floatArrayOf(3f), floatArrayOf(16f), 1, 24f, 4.3f, 0f) { _, _, count ->
            n++
            assertTrue(count > 4)
        }
        return n
    }

    @Test
    fun close_drops_join_and_far_drops_part() {
        assertEquals(1, loops(0f))
        assertEquals(1, loops(78f))
        assertEquals(2, loops(120f))
    }

    @Test
    fun a_drop_inside_leaves_the_outline_round() {
        LiquidContour().trace(58f, { _, _ -> 1f }, floatArrayOf(0f), floatArrayOf(0f), floatArrayOf(16f), 1, 24f, 4.3f, 0f) { px, py, n ->
            for (i in 0 until n) assertTrue(abs(hypot(px[i], py[i]) - 58f) < 0.6f)
        }
    }
}
