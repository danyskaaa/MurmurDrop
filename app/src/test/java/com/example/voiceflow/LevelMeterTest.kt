package com.example.voiceflow

import com.example.voiceflow.domain.audio.AdaptiveLevelMeter
import com.example.voiceflow.domain.audio.AudioLevel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.pow

class LevelMeterTest {
    private fun amp(db: Double) = (32767 * 10.0.pow(db / 20)).toInt()

    @Test fun absoluteScaleIsUnchangedForCaps() {
        assertEquals(0f, AudioLevel.absolute(0), 0f)
        assertEquals(1f, AudioLevel.absolute(32767), 0.001f)
        assertEquals(0.5f, AudioLevel.absolute(amp(-22.5)), 0.01f)
    }

    @Test fun roomNoiseStaysCalm() {
        val meter = AdaptiveLevelMeter()
        val levels = (0 until 60).map { meter.update(amp(-58.0 + (it % 3))) }
        assertTrue("noise should read ~0, got ${levels.last()}", levels.takeLast(20).all { it < 0.15f })
    }

    @Test fun normalSpeechDrivesStrongMovement() {
        val meter = AdaptiveLevelMeter()
        repeat(30) { meter.update(amp(-58.0)) } // quiet room first
        // Normal speech at about -30 dBFS: on the old fixed scale this was only ~0.33.
        val speech = (0 until 20).map { meter.update(amp(if (it % 2 == 0) -30.0 else -36.0)) }
        assertTrue("speech peaks should be strong, got ${speech.max()}", speech.max() > 0.75f)
        assertTrue("softer syllables still move, got ${speech.min()}", speech.min() > 0.4f)
    }

    @Test fun softSoundsBarelyMove() {
        val meter = AdaptiveLevelMeter()
        repeat(30) { meter.update(amp(-58.0)) } // quiet room
        val soft = (0 until 20).map { meter.update(amp(if (it % 2 == 0) -46.0 else -50.0)) }
        assertTrue("soft sounds should stay calm, got ${soft.max()}", soft.max() < 0.1f)
        // Even in a very quiet room, faint sounds stay below the absolute gate.
        val silent = AdaptiveLevelMeter()
        repeat(60) { silent.update(amp(-80.0)) }
        assertEquals(0f, silent.update(amp(-55.0)), 0f)
    }

    @Test fun attackIsInstant() {
        val meter = AdaptiveLevelMeter()
        repeat(30) { meter.update(amp(-58.0)) }
        assertTrue(meter.update(amp(-28.0)) > 0.8f)
    }
}
