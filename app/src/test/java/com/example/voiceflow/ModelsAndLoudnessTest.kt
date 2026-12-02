package com.example.voiceflow

import com.example.voiceflow.data.remote.ModelCatalog
import com.example.voiceflow.domain.model.CleanupPreset
import com.example.voiceflow.domain.model.LlmProvider
import com.example.voiceflow.domain.prompt.SystemPromptBuilder
import com.example.voiceflow.domain.prompt.TranscriptFilters
import com.example.voiceflow.domain.text.LoudSpeech
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class ModelsAndLoudnessTest {

    // --- Model defaults & selection ---

    @Test fun `retired or empty stored models migrate to the current default`() {
        assertEquals("openai/gpt-oss-120b", LlmProvider.GROQ.migrate("llama-3.3-70b-versatile"))
        assertEquals("openai/gpt-oss-120b", LlmProvider.GROQ.migrate("  "))
        assertEquals("gemini-flash-latest", LlmProvider.GEMINI.migrate("gemini-2.5-flash"))
        assertEquals("my/custom-model", LlmProvider.GROQ.migrate(" my/custom-model "))
    }

    @Test fun `chooseBest prefers suggestions, then sensible fallbacks`() {
        assertEquals("openai/gpt-oss-20b", ModelCatalog.chooseBest(LlmProvider.GROQ, listOf("moonshotai/kimi-k2", "openai/gpt-oss-20b")))
        assertEquals("gemini-flash-latest", ModelCatalog.chooseBest(LlmProvider.GEMINI, listOf("gemini-3.8-flash", "gemini-flash-latest")))
        assertEquals("gemini-3.8-flash", ModelCatalog.chooseBest(LlmProvider.GEMINI, listOf("gemini-3.5-flash", "gemini-3.8-flash", "gemini-3.8-flash-lite")))
        assertNull(ModelCatalog.chooseBest(LlmProvider.GROQ, emptyList()))
    }

    @Test fun `non-chat models are filtered out`() {
        assertFalse(ModelCatalog.isGroqChatModel("whisper-large-v3-turbo"))
        assertFalse(ModelCatalog.isGroqChatModel("meta-llama/llama-guard-4-12b"))
        assertTrue(ModelCatalog.isGroqChatModel("openai/gpt-oss-120b"))
        assertFalse(ModelCatalog.isGeminiChatModel("gemini-embedding-001"))
        assertFalse(ModelCatalog.isGeminiChatModel("gemini-3.8-flash-image"))
        assertTrue(ModelCatalog.isGeminiChatModel("gemini-flash-latest"))
    }

    // --- Loudness -> CAPS ---

    private fun words(vararg texts: String) = texts.mapIndexed { i, t -> LoudSpeech.Word(t, i * 500L, i * 500L + 400) }

    /** One sample every 50 ms; [levels] gives the level per word slot (500 ms each). */
    private fun samples(vararg levels: Float) = levels.flatMapIndexed { i, lv ->
        (0 until 10).map { k -> LoudSpeech.Sample(i * 500L + k * 50, lv) }
    }

    @Test fun `words clearly louder than the speaker's median are flagged`() {
        val w = words("please", "call", "me", "right", "now")
        val flags = LoudSpeech.markLoud(w, samples(0.6f, 0.62f, 0.58f, 0.92f, 0.95f), sensitivity = 0.5f)
        assertEquals(listOf(false, false, false, true, true), flags)
        assertEquals("please call me <loud>right now</loud>", LoudSpeech.annotate(w, flags))
    }

    @Test fun `uniform loudness (hot mic or all shouted) flags nothing`() {
        val w = words("this", "is", "all", "very", "loud")
        assertTrue(LoudSpeech.markLoud(w, samples(0.95f, 0.96f, 0.94f, 0.95f, 0.97f), 0.5f).none { it })
    }

    @Test fun `sensitivity widens what counts as loud`() {
        val w = words("we", "need", "this", "today", "ok")
        val s = samples(0.6f, 0.6f, 0.76f, 0.6f, 0.6f) // +0.16 on "this"
        assertFalse(LoudSpeech.markLoud(w, s, sensitivity = 0f)[2])
        assertTrue(LoudSpeech.markLoud(w, s, sensitivity = 1f)[2])
    }

    @Test fun `too few words or no samples flags nothing`() {
        assertTrue(LoudSpeech.markLoud(words("hey", "you"), samples(0.5f, 1f), 1f).none { it })
        assertTrue(LoudSpeech.markLoud(words("a", "b", "c", "d"), emptyList(), 1f).none { it })
    }

    @Test fun `annotate handles loud runs at start, middle and end`() {
        val w = words("a", "b", "c", "d", "e")
        assertEquals("<loud>a</loud> b <loud>c</loud> d <loud>e</loud>", LoudSpeech.annotate(w, listOf(true, false, true, false, true)))
    }

    @Test fun `prompt gets the caps rule only with loud markup, and leftover tags are stripped`() {
        assertTrue(SystemPromptBuilder.systemPrompt(CleanupPreset.CLEAN_PROSE, emptyList(), loudMarkup = true).contains("ALL CAPS"))
        assertFalse(SystemPromptBuilder.systemPrompt(CleanupPreset.CLEAN_PROSE, emptyList()).contains("<loud>"))
        assertEquals("Call me RIGHT NOW.", TranscriptFilters.sanitizeLlmOutput("Call me <loud>RIGHT NOW</loud>.", "call me right now"))
    }
}
