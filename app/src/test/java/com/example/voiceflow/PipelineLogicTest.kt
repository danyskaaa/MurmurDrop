package com.example.voiceflow

import com.example.voiceflow.data.remote.httpError
import com.example.voiceflow.domain.model.ApiError
import com.example.voiceflow.domain.model.CleanupPreset
import com.example.voiceflow.domain.model.parseVocabulary
import com.example.voiceflow.domain.prompt.SystemPromptBuilder
import com.example.voiceflow.domain.prompt.TranscriptFilters
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PipelineLogicTest {

    // --- Vocabulary & prompts ---

    @Test fun `vocabulary parsing trims, splits and dedupes case-insensitively`() {
        assertEquals(listOf("Kotlin", "groq", "Jetpack Compose"), parseVocabulary(" Kotlin, groq\nGroq ;Jetpack Compose,, kotlin "))
    }

    @Test fun `whisper prompt is null without terms and capped in length`() {
        assertNull(SystemPromptBuilder.whisperPrompt(emptyList()))
        val prompt = SystemPromptBuilder.whisperPrompt(List(200) { "Term$it" })!!
        assertTrue(prompt.length <= 401)
        assertTrue(prompt.startsWith("Term0, Term1"))
        assertTrue(prompt.endsWith("."))
    }

    @Test fun `system prompt includes preset style and vocabulary`() {
        val prompt = SystemPromptBuilder.systemPrompt(CleanupPreset.BULLET_POINTS, listOf("Groq", "Wispr"))
        assertTrue(prompt.contains("Bulleted list"))
        assertTrue(prompt.contains("Groq, Wispr"))
        assertFalse(SystemPromptBuilder.systemPrompt(CleanupPreset.CLEAN_PROSE, emptyList()).contains("Vocabulary:"))
    }

    // --- No-speech detection ---

    @Test fun `silence and known hallucinations count as no speech`() {
        assertTrue(TranscriptFilters.isNoSpeech("", emptyList()))
        assertTrue(TranscriptFilters.isNoSpeech("  Thank you.  ", listOf(0.1)))
        assertTrue(TranscriptFilters.isNoSpeech("Субтитры сделал DimaTorzok", emptyList()))
        assertTrue(TranscriptFilters.isNoSpeech("Some words", listOf(0.9, 0.8)))
    }

    @Test fun `real speech is kept`() {
        assertFalse(TranscriptFilters.isNoSpeech("Thank you for the update, see you at 4", listOf(0.05)))
        assertFalse(TranscriptFilters.isNoSpeech("Привет, как дела?", listOf(0.9, 0.1)))
    }

    // --- LLM output sanitizing ---

    @Test fun `strips think blocks, fences, tags and wrapping quotes`() {
        assertEquals("Let's meet at 4.", TranscriptFilters.sanitizeLlmOutput("<think>hmm</think>\n\"Let's meet at 4.\"", "lets meet at 3 no 4"))
        assertEquals("- a\n- b", TranscriptFilters.sanitizeLlmOutput("```markdown\n- a\n- b\n```", "a b"))
        assertEquals("Hi there.", TranscriptFilters.sanitizeLlmOutput("<transcript>\nHi there.\n</transcript>", "hi there"))
        assertEquals("Ок, договорились.", TranscriptFilters.sanitizeLlmOutput("«Ок, договорились.»", "ну ок договорились"))
    }

    @Test fun `keeps quotes that are part of the content`() {
        assertEquals("\"a\" and \"b\"", TranscriptFilters.sanitizeLlmOutput("\"a\" and \"b\"", "a and b"))
        assertEquals("\"Quoted\"", TranscriptFilters.sanitizeLlmOutput("\"Quoted\"", "\"quoted\""))
    }

    // --- HTTP error mapping ---

    @Test fun `maps auth, rate limit and gemini bad key`() {
        assertEquals(ApiError.InvalidKey, httpError(401, null, null))
        assertEquals(ApiError.InvalidKey, httpError(400, """{"error":{"details":[{"reason":"API_KEY_INVALID"}]}}""", null))
        assertEquals(ApiError.RateLimited(2), httpError(429, null, "2"))
        assertEquals(ApiError.RateLimited(null), httpError(429, null, null))
        assertTrue(httpError(503, "overloaded", null) is ApiError.Http)
        assertEquals(ApiError.ModelUnavailable, httpError(404, """{"error":{"code":"model_not_found"}}""", null))
        assertEquals(ApiError.ModelUnavailable, httpError(400, """{"error":{"code":"model_decommissioned"}}""", null))
    }
}
