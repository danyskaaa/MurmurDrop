package com.example.voiceflow

import com.example.voiceflow.ui.overlay.DownwardCancel
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownwardCancelTest {
    private var now = 1_000L
    private fun detector(room: Float = 10_000f) =
        DownwardCancel(distance = 100f, sideways = 36f, retreat = 28f, restSlop = 6f).also { it.begin(now, room) }

    private fun DownwardCancel.drag(dx: Float, dy: Float, steps: Int) = repeat(steps) {
        now += 16
        move(dx, dy, now)
    }

    private fun DownwardCancel.rest(ms: Long): Boolean {
        var done = false
        repeat((ms / 40).toInt()) {
            now += 40
            done = tick(now) || done
        }
        return done
    }

    @Test
    fun sustainedPullArmsThenCancelsWhenHeld() {
        val d = detector()
        d.drag(0.5f, 5f, 24)
        assertTrue(d.armed)
        assertFalse(d.rest(600))
        assertTrue(d.rest(600))
    }

    @Test
    fun sidewaysUpwardAndDiagonalMovesAreFree() {
        val d = detector()
        d.drag(8f, 0f, 60)
        d.drag(0f, -8f, 60)
        d.drag(6f, 6f, 80)
        assertFalse(d.armed)
    }

    @Test
    fun shortMovesDownWithRestsAreFree() {
        val d = detector()
        repeat(6) {
            d.drag(0f, 5f, 12)
            d.rest(600)
        }
        assertFalse(d.armed)
    }

    @Test
    fun turningAsideOrBackUpDisarms() {
        val d = detector()
        d.drag(0f, 5f, 24)
        assertTrue(d.armed)
        d.drag(0f, -5f, 7)
        assertFalse(d.armed)
        d.drag(0f, 5f, 24)
        assertTrue(d.armed)
        d.drag(8f, 0f, 6)
        assertFalse(d.armed)
        assertFalse(d.rest(2000))
    }

    @Test
    fun nearTheBottomLessWayIsNeeded() {
        val d = detector(room = 90f)
        d.drag(0f, 3f, 20)
        assertTrue(d.armed)
    }
}
