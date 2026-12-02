package com.example.voiceflow.domain.audio

import kotlin.math.log10
import kotlin.math.max
import kotlin.math.pow

/** Converts MediaRecorder peak amplitudes (0..32767) to levels. Pure logic, unit-tested. */
object AudioLevel {
    private const val FLOOR_DB = 45f

    /** dBFS of a peak amplitude; -90 for silence. */
    fun db(amplitude: Int): Float =
        if (amplitude <= 0) -90f else (20 * log10(amplitude / 32767.0)).toFloat()

    /**
     * Absolute level in 0..1 on a fixed 45 dB scale. Used for the loud-voice CAPS timeline, which
     * compares words against each other and an absolute minimum, so it must not be auto-gained.
     */
    fun absolute(amplitude: Int): Float = ((db(amplitude) + FLOOR_DB) / FLOOR_DB).coerceIn(0f, 1f)
}

/**
 * Display-only level with automatic gain, calm for room noise and soft sounds, lively for clear speech:
 * - the noise floor follows quiet input quickly and creeps up only slowly during speech;
 * - the reference peak jumps up instantly (fast attack) and decays a few dB per second, so the
 *   loudest recent syllables map to ~1 and normal speech still reaches most of the range;
 * - a noise gate: anything within [GATE_DB] of the floor, or quieter than [ABSOLUTE_GATE_DB],
 *   reads as 0, so room noise, breathing and soft sounds keep the dots still;
 * - an expanding curve (exponent > 1) keeps soft input small and lets clear speech reach the top.
 * Call [update] once per poll (~30 ms).
 */
class AdaptiveLevelMeter {
    private var floorDb = INITIAL_FLOOR_DB
    private var peakDb = INITIAL_PEAK_DB

    fun update(amplitude: Int): Float {
        val db = AudioLevel.db(amplitude)
        floorDb += (db - floorDb) * (if (db < floorDb) FLOOR_FALL else FLOOR_RISE)
        floorDb = floorDb.coerceIn(-75f, -28f)
        peakDb = max(db, peakDb - PEAK_DECAY_DB)
        val bottom = max(floorDb + GATE_DB, ABSOLUTE_GATE_DB)
        val top = max(peakDb, bottom + MIN_RANGE_DB)
        val normalized = ((db - bottom) / (top - bottom)).coerceIn(0f, 1f)
        return normalized.pow(CURVE) // expand: quiet stays near 0, speaking clearly drives it hard
    }

    private companion object {
        const val INITIAL_FLOOR_DB = -55f
        const val INITIAL_PEAK_DB = -22f
        const val FLOOR_FALL = 0.3f
        const val FLOOR_RISE = 0.0015f
        const val PEAK_DECAY_DB = 0.12f
        const val GATE_DB = 10f
        const val ABSOLUTE_GATE_DB = -50f
        const val MIN_RANGE_DB = 20f
        const val CURVE = 1.35f
    }
}
