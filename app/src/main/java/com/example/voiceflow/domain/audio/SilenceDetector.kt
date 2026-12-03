package com.example.voiceflow.domain.audio

import kotlin.math.max

/**
 * Tells how long nobody has been speaking. Pure logic, unit-tested. Deliberately lenient about what
 * counts as speech (quiet talkers must not be cut off), but a single click or tap is not speech.
 *
 * Feed it every amplitude poll (~30 ms) with the time in milliseconds.
 */
class SilenceDetector {
    private var floorDb = -55f
    private var recent = 0 // last polls, one bit each: 1 = loud enough to be a voice
    private var lastVoice = -1L

    /** Whether any speech was heard at all. */
    var heardSpeech = false
        private set

    fun update(amplitude: Int, now: Long) {
        if (lastVoice < 0) lastVoice = now
        // 0 = no new audio since the last poll, which says nothing about the room.
        val db = if (amplitude <= 0) null else AudioLevel.db(amplitude)
        val voiced = db != null && db > max(floorDb + MARGIN_DB, MIN_DB)
        if (db != null) floorDb = (floorDb + (db - floorDb) * (if (db < floorDb) 0.1f else 0.0015f)).coerceIn(-70f, -30f)
        recent = ((recent shl 1) or (if (voiced) 1 else 0)) and WINDOW
        if (Integer.bitCount(recent) >= MIN_VOICED) {
            heardSpeech = true
            lastVoice = now
        }
    }

    /** Starts the wait over, e.g. while a finger is on the sphere. */
    fun touch(now: Long) {
        lastVoice = now
    }

    fun silentFor(now: Long): Long = if (lastVoice < 0) 0 else now - lastVoice

    private companion object {
        const val MARGIN_DB = 8f
        const val MIN_DB = -48f
        const val WINDOW = 0x3FF // 10 polls, ~0.3 s
        const val MIN_VOICED = 3
    }
}
