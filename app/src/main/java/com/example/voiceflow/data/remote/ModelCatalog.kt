package com.example.voiceflow.data.remote

import com.example.voiceflow.domain.model.ApiError
import com.example.voiceflow.domain.model.ApiResult
import com.example.voiceflow.domain.model.LlmProvider
import com.example.voiceflow.domain.model.map

/**
 * Lists the chat models actually available to the user's API key, so Settings can offer real
 * choices and the pipeline can recover when a configured model is shut down.
 */
class ModelCatalog(private val groq: GroqApi, private val gemini: GeminiApi) {

    suspend fun chatModels(provider: LlmProvider, apiKey: String): ApiResult<List<String>> {
        val key = apiKey.trim()
        if (key.isEmpty()) return ApiResult.Failure(ApiError.MissingKey)
        return when (provider) {
            LlmProvider.GROQ -> safeApiCall { groq.listModels("Bearer $key") }.map { list ->
                list.data.filter { it.active != false }.map { it.id }.filter(::isGroqChatModel).sorted()
            }
            LlmProvider.GEMINI -> safeApiCall { gemini.listModels(key) }.map { list ->
                list.models
                    .filter { "generateContent" in it.supportedGenerationMethods }
                    .map { it.name.removePrefix("models/") }
                    .filter(::isGeminiChatModel)
                    .sorted()
            }
        }
    }

    companion object {
        private val GROQ_NON_CHAT = listOf("whisper", "guard", "tts", "orpheus", "playai", "distil", "compound", "allam")
        private val GEMINI_NON_CHAT = listOf(
            "embedding", "image", "tts", "live", "audio", "robotics", "computer-use", "learnlm", "veo", "imagen", "aqa",
        )

        fun isGroqChatModel(id: String) = GROQ_NON_CHAT.none { id.contains(it, ignoreCase = true) }

        fun isGeminiChatModel(id: String) =
            id.startsWith("gemini") && GEMINI_NON_CHAT.none { id.contains(it, ignoreCase = true) }

        /** Best replacement from what the key can use: our suggestions first, then a sensible fallback. */
        fun chooseBest(provider: LlmProvider, available: List<String>): String? {
            if (available.isEmpty()) return null
            provider.suggestedModels.firstOrNull { it in available }?.let { return it }
            val ranked = when (provider) {
                LlmProvider.GROQ -> available.sortedWith(
                    compareByDescending<String> { "gpt-oss-120b" in it }
                        .thenByDescending { "gpt-oss" in it }
                        .thenByDescending { "llama" in it },
                )
                LlmProvider.GEMINI -> available.sortedWith(
                    compareByDescending<String> { it.endsWith("flash-latest") }
                        .thenByDescending { "flash" in it && "lite" !in it && "preview" !in it && "exp" !in it }
                        .thenByDescending { "flash" in it }
                        .thenByDescending { it }, // higher version numbers sort later alphabetically
                )
            }
            return ranked.first()
        }
    }
}
