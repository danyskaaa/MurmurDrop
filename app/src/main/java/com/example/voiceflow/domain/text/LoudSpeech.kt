package com.example.voiceflow.domain.text

import kotlin.math.max

/**
 * Detects words spoken noticeably louder than the rest of the dictation, by aligning Whisper's
 * word timestamps with the microphone level timeline recorded during capture.
 *
 * Loudness is *relative* to the speaker's own median in this recording, so a quiet or loud
 * microphone doesn't matter. The flip side: if the whole dictation is shouted there is nothing
 * to compare against, and nothing is capitalized.
 */
object LoudSpeech {

    data class Word(val text: String, val startMs: Long, val endMs: Long)

    /** [level] is the normalized (0..1, log-scaled) peak level around [timeMs] since recording start. */
    data class Sample(val timeMs: Long, val level: Float)

    private const val MIN_WORDS = 4
    private const val WINDOW_PAD_MS = 60L
    private const val MIN_ABSOLUTE_LEVEL = 0.55f
    private const val MAX_LOUD_FRACTION = 0.6f

    fun markLoud(words: List<Word>, samples: List<Sample>, sensitivity: Float): List<Boolean> {
        val none = List(words.size) { false }
        if (words.size < MIN_WORDS || samples.isEmpty()) return none

        val sorted = if (samples.zipWithNext().all { (a, b) -> a.timeMs <= b.timeMs }) samples else samples.sortedBy { it.timeMs }
        val levels = words.map { peakLevel(sorted, it.startMs - WINDOW_PAD_MS, it.endMs + WINDOW_PAD_MS) }
        val voiced = levels.filter { it > 0f }
        if (voiced.size < MIN_WORDS) return none

        val baseline = median(voiced)
        // The level scale spans ~45 dB, so 0.1 ≈ 4.5 dB louder than the speaker's median.
        val margin = lerp(0.24f, 0.10f, sensitivity.coerceIn(0f, 1f))
        val threshold = max(baseline + margin, MIN_ABSOLUTE_LEVEL)
        val flags = levels.map { it >= threshold }

        // Mostly "loud" means a hot microphone, not shouting.
        return if (flags.count { it } > words.size * MAX_LOUD_FRACTION) none else flags
    }

    /** Joins words, wrapping each run of loud words in <loud>…</loud> for the cleanup LLM. */
    fun annotate(words: List<Word>, loud: List<Boolean>): String = buildString {
        var inLoud = false
        words.forEachIndexed { i, word ->
            val isLoud = loud.getOrElse(i) { false }
            if (isLoud && !inLoud) {
                if (isNotEmpty()) append(' ')
                append("<loud>")
                append(word.text)
            } else if (!isLoud && inLoud) {
                append("</loud> ")
                append(word.text)
            } else {
                if (isNotEmpty() && !endsWith("<loud>")) append(' ')
                append(word.text)
            }
            inLoud = isLoud
        }
        if (inLoud) append("</loud>")
    }

    private fun peakLevel(samples: List<Sample>, fromMs: Long, toMs: Long): Float {
        var i = lowerBound(samples, fromMs)
        var peak = 0f
        while (i < samples.size && samples[i].timeMs <= toMs) {
            peak = max(peak, samples[i].level)
            i++
        }
        return peak
    }

    private fun lowerBound(samples: List<Sample>, timeMs: Long): Int {
        var lo = 0
        var hi = samples.size
        while (lo < hi) {
            val mid = (lo + hi) ushr 1
            if (samples[mid].timeMs < timeMs) lo = mid + 1 else hi = mid
        }
        return lo
    }

    private fun median(values: List<Float>): Float {
        val s = values.sorted()
        val mid = s.size / 2
        return if (s.size % 2 == 1) s[mid] else (s[mid - 1] + s[mid]) / 2f
    }

    private fun lerp(a: Float, b: Float, t: Float) = a + (b - a) * t
}
