package com.example.voiceflow.domain.prompt

/** Pure text helpers around the STT/LLM steps (unit-tested). */
object TranscriptFilters {

    /**
     * Phrases Whisper is known to hallucinate on silence or noise (learned from subtitle
     * training data). Compared after normalization, against the *whole* transcript only.
     */
    private val HALLUCINATIONS = setOf(
        "thank you",
        "thank you very much",
        "thanks for watching",
        "thank you for watching",
        "please subscribe",
        "subtitles by the amaraorg community",
        "you",
        "bye",
        "продолжение следует",
        "спасибо за просмотр",
        "субтитры сделал dimatorzok",
        "субтитры создавал dimatorzok",
        "редактор субтитров асинецкая корректор аегорова",
        "субтитры подогнал симон",
    )

    private const val NO_SPEECH_PROB_THRESHOLD = 0.6

    private val QUOTE_PAIRS = listOf('"' to '"', '“' to '”', '«' to '»', '\'' to '\'')

    fun isNoSpeech(text: String, segmentNoSpeechProbs: List<Double>): Boolean {
        if (normalize(text).isEmpty()) return true
        if (segmentNoSpeechProbs.isNotEmpty() && segmentNoSpeechProbs.all { it > NO_SPEECH_PROB_THRESHOLD }) return true
        return normalize(text) in HALLUCINATIONS
    }

    /**
     * Strips what models sometimes add despite instructions: reasoning blocks, code fences,
     * echoed <transcript> tags, wrapping quotes.
     */
    fun sanitizeLlmOutput(output: String, rawTranscript: String): String {
        var text = output
            .replace(Regex("(?s)<think>.*?</think>"), "")
            .replace(Regex("</?(transcript|loud)>"), "")
            .trim()

        Regex("(?s)^```[a-zA-Z]*\\n?(.*?)\\n?```$").find(text)?.let { text = it.groupValues[1].trim() }

        // Unwrap only when the whole output is one quoted span the speaker didn't dictate,
        // and there are no other quotes inside (so `"a" and "b"` stays intact).
        val raw = rawTranscript.trim()
        for ((open, close) in QUOTE_PAIRS) {
            if (text.length < 2 || text.first() != open || text.last() != close) continue
            if (raw.startsWith(open) && raw.endsWith(close)) continue
            val inner = text.substring(1, text.length - 1)
            if (inner.none { it == open || it == close }) text = inner.trim()
            break
        }
        return text
    }

    private fun normalize(text: String): String =
        text.lowercase()
            .replace(Regex("[^\\p{L}\\p{N}\\s]"), "")
            .replace(Regex("\\s+"), " ")
            .trim()
}
