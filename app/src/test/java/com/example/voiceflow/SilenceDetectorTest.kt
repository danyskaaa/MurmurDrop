package com.example.voiceflow

import com.example.voiceflow.domain.audio.SilenceDetector
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SilenceDetectorTest {
    private var now = 1_000L

    /** Feeds [ms] of [amplitude] in 30 ms polls. */
    private fun SilenceDetector.feed(amplitude: Int, ms: Int) = repeat(ms / 30) {
        now += 30
        update(amplitude, now)
    }

    @Test
    fun silenceAfterSpeechIsMeasuredFromTheLastVoice() {
        val d = SilenceDetector()
        d.feed(6000, 2_000)
        assertTrue(d.heardSpeech)
        assertEquals(0L, d.silentFor(now))
        d.feed(30, 5_400)
        assertTrue(d.silentFor(now) in 4_900..5_400)
    }

    @Test
    fun speakingAgainStartsOver() {
        val d = SilenceDetector()
        d.feed(6000, 1_000)
        d.feed(30, 4_500)
        d.feed(6000, 300)
        assertEquals(0L, d.silentFor(now))
    }

    @Test
    fun quietSpeechCounts() {
        val d = SilenceDetector()
        d.feed(30, 600)
        d.feed(260, 600) // about -42 dBFS
        assertTrue(d.heardSpeech)
        assertEquals(0L, d.silentFor(now))
    }

    @Test
    fun longSpeechIsNotMistakenForNoise() {
        val d = SilenceDetector()
        repeat(60) {
            d.feed(3000, 800)
            d.feed(40, 210)
        }
        assertTrue(d.silentFor(now) < 400)
    }

    @Test
    fun aClickIsNotSpeech() {
        val d = SilenceDetector()
        d.feed(30, 1_000)
        d.feed(20_000, 30)
        d.feed(30, 2_000)
        assertFalse(d.heardSpeech)
        assertTrue(d.silentFor(now) >= 2_900)
    }

    @Test
    fun touchingWaitsAgain() {
        val d = SilenceDetector()
        d.feed(30, 4_000)
        d.touch(now)
        assertEquals(0L, d.silentFor(now))
    }
}
