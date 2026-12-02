package com.example.voiceflow.data.repository

import android.util.Log
import com.example.voiceflow.data.preferences.AppPreferences
import com.example.voiceflow.data.preferences.SecureStorage
import com.example.voiceflow.data.remote.GroqTranscriptionClient
import com.example.voiceflow.data.remote.LlmCleanupClient
import com.example.voiceflow.data.remote.ModelCatalog
import com.example.voiceflow.data.remote.withSingleRetry
import com.example.voiceflow.domain.model.ApiError
import com.example.voiceflow.domain.model.ApiResult
import com.example.voiceflow.domain.model.LlmProvider
import com.example.voiceflow.domain.model.PipelineResult
import com.example.voiceflow.domain.model.PipelineResult.Stage
import com.example.voiceflow.domain.model.StepFailure
import com.example.voiceflow.domain.prompt.SystemPromptBuilder
import com.example.voiceflow.domain.prompt.TranscriptFilters
import com.example.voiceflow.domain.text.LoudSpeech
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.withContext
import java.io.File

/**
 * Audio file -> Groq Whisper -> (loudness markup) -> LLM cleanup -> final text.
 *
 * Never throws for API problems: every outcome is a [PipelineResult]. If cleanup fails, the raw
 * transcript is returned (with [PipelineResult.Success.cleanupFailure]) so a dictation is never
 * lost. If the configured cleanup model is gone, a replacement is picked from the models the key
 * can access, used, and saved. The caller owns [audio] and deletes it.
 */
class VoicePipelineRepository(
    private val preferences: AppPreferences,
    private val secureStorage: SecureStorage,
    private val transcriptionClient: GroqTranscriptionClient,
    private val cleanupClients: Map<LlmProvider, LlmCleanupClient>,
    private val modelCatalog: ModelCatalog,
) {

    suspend fun process(audio: File, levels: List<LoudSpeech.Sample>): PipelineResult = withContext(Dispatchers.IO) {
        val settings = preferences.settings.first()
        val keys = secureStorage.load()
        val terms = settings.vocabularyTerms
        val sttModel = settings.sttModel.id

        // 1. Speech-to-text
        if (keys.groq.isBlank()) {
            return@withContext PipelineResult.Failure(StepFailure(Stage.TRANSCRIPTION, "Groq", sttModel, ApiError.MissingKey))
        }
        val wantWords = settings.loudCapsEnabled && levels.isNotEmpty()
        val transcription = withSingleRetry {
            transcriptionClient.transcribe(
                audio = audio,
                apiKey = keys.groq,
                model = sttModel,
                prompt = SystemPromptBuilder.whisperPrompt(terms),
                wordTimestamps = wantWords,
            )
        }
        val stt = when (transcription) {
            is ApiResult.Failure -> return@withContext PipelineResult.Failure(
                StepFailure(Stage.TRANSCRIPTION, "Groq", sttModel, transcription.error),
            )
            is ApiResult.Success -> transcription.value
        }
        val raw = stt.text.trim()
        if (TranscriptFilters.isNoSpeech(raw, stt.segments.map { it.noSpeechProb })) {
            return@withContext PipelineResult.NoSpeech
        }

        // 2. Loudness -> <loud> markup for the cleanup step
        val loudMarkup = if (wantWords) loudAnnotated(stt.words, levels, settings.loudSensitivity) else null
        val llmInput = loudMarkup ?: raw

        // 3. LLM cleanup
        val provider = settings.llmProvider
        var model = settings.activeLlmModel
        val key = when (provider) {
            LlmProvider.GROQ -> keys.groq
            LlmProvider.GEMINI -> keys.gemini
        }
        if (key.isBlank()) {
            return@withContext PipelineResult.Success(
                raw, raw, cleanupFailure = StepFailure(Stage.CLEANUP, provider.label, model, ApiError.MissingKey),
            )
        }
        val systemPrompt = SystemPromptBuilder.systemPrompt(settings.cleanupPreset, terms, loudMarkup = loudMarkup != null)
        val userMessage = SystemPromptBuilder.userMessage(llmInput)
        val client = cleanupClients.getValue(provider)
        suspend fun runCleanup(m: String) = withSingleRetry { client.complete(key, m, systemPrompt, userMessage) }

        var cleanup = runCleanup(model)
        var switchedModel: String? = null
        if (cleanup is ApiResult.Failure && cleanup.error is ApiError.ModelUnavailable) {
            val replacement = (modelCatalog.chatModels(provider, key) as? ApiResult.Success)?.value
                ?.let { ModelCatalog.chooseBest(provider, it) }
                ?.takeIf { it != model }
            if (replacement != null) {
                Log.i(TAG, "Cleanup model $model unavailable, retrying with $replacement")
                val retry = runCleanup(replacement)
                if (retry is ApiResult.Success) {
                    preferences.setLlmModel(provider, replacement)
                    switchedModel = replacement
                }
                cleanup = retry
                model = replacement
            }
        }

        when (cleanup) {
            is ApiResult.Failure -> {
                Log.w(TAG, "Cleanup failed with $provider/$model: ${cleanup.error}")
                PipelineResult.Success(raw, raw, cleanupFailure = StepFailure(Stage.CLEANUP, provider.label, model, cleanup.error))
            }
            is ApiResult.Success -> {
                val cleaned = TranscriptFilters.sanitizeLlmOutput(cleanup.value, raw)
                if (cleaned.isBlank()) PipelineResult.NoSpeech else PipelineResult.Success(cleaned, raw, switchedModel = switchedModel)
            }
        }
    }

    /** Transcript with <loud> spans, or null when timings are missing or nothing was loud. */
    private fun loudAnnotated(
        words: List<com.example.voiceflow.data.remote.TranscriptionResponse.Word>,
        levels: List<LoudSpeech.Sample>,
        sensitivity: Float,
    ): String? {
        val timed = words
            .map { LoudSpeech.Word(it.word.trim(), (it.start * 1000).toLong(), (it.end * 1000).toLong()) }
            .filter { it.text.isNotEmpty() }
        if (timed.isEmpty()) return null
        val flags = LoudSpeech.markLoud(timed, levels, sensitivity)
        return if (flags.any { it }) LoudSpeech.annotate(timed, flags) else null
    }

    private companion object {
        const val TAG = "VoicePipeline"
    }
}
