package com.example.voiceflow.data.remote

import com.example.voiceflow.domain.model.ApiError
import com.example.voiceflow.domain.model.ApiResult

/** Sends the raw transcript + system prompt to an LLM and returns its (unsanitized) reply. */
interface LlmCleanupClient {
    suspend fun complete(apiKey: String, model: String, systemPrompt: String, userMessage: String): ApiResult<String>
}

class GroqCleanupClient(private val api: GroqApi) : LlmCleanupClient {

    override suspend fun complete(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userMessage: String,
    ): ApiResult<String> {
        val request = ChatCompletionRequest(
            model = model,
            messages = listOf(
                ChatMessage(role = "system", content = systemPrompt),
                ChatMessage(role = "user", content = userMessage),
            ),
            temperature = 0.0,
            // Cleanup needs no deliberation; keep reasoning models fast.
            reasoningEffort = if (model.startsWith("openai/gpt-oss")) "low" else null,
            reasoningFormat = if (model.contains("qwen", ignoreCase = true)) "hidden" else null,
        )
        return when (val result = safeApiCall { api.chatCompletion("Bearer $apiKey", request) }) {
            is ApiResult.Failure -> result
            is ApiResult.Success -> {
                val content = result.value.choices.firstOrNull()?.message?.content
                if (content == null) {
                    ApiResult.Failure(ApiError.BadResponse("Empty response from Groq"))
                } else {
                    ApiResult.Success(content)
                }
            }
        }
    }
}

class GeminiCleanupClient(private val api: GeminiApi) : LlmCleanupClient {

    override suspend fun complete(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userMessage: String,
    ): ApiResult<String> {
        val thinking = thinkingFor(model)
        val first = generate(apiKey, model, systemPrompt, userMessage, thinking)
        // Thinking options differ between model generations; if this model rejects ours, drop them.
        if (thinking != null && first is ApiResult.Failure && (first.error as? ApiError.Http)?.code == 400) {
            return generate(apiKey, model, systemPrompt, userMessage, thinking = null)
        }
        return first
    }

    /** Minimal thinking keeps cleanup latency low. */
    private fun thinkingFor(model: String): ThinkingConfig? = when {
        model.contains("2.5-flash") -> ThinkingConfig(thinkingBudget = 0)
        model.contains("gemini-3") || model.endsWith("-latest") -> ThinkingConfig(thinkingLevel = "low")
        else -> null
    }

    private suspend fun generate(
        apiKey: String,
        model: String,
        systemPrompt: String,
        userMessage: String,
        thinking: ThinkingConfig?,
    ): ApiResult<String> {
        val request = GenerateContentRequest(
            systemInstruction = Content(parts = listOf(Part(text = systemPrompt))),
            contents = listOf(Content(role = "user", parts = listOf(Part(text = userMessage)))),
            generationConfig = GenerationConfig(temperature = 0.0, thinkingConfig = thinking),
        )
        return when (val result = safeApiCall { api.generateContent(apiKey, model, request) }) {
            is ApiResult.Failure -> result
            is ApiResult.Success -> {
                val response = result.value
                response.promptFeedback?.blockReason?.let {
                    return ApiResult.Failure(ApiError.BadResponse("Gemini blocked the text ($it)"))
                }
                val candidate = response.candidates.firstOrNull()
                val text = candidate?.content?.parts
                    ?.filter { it.thought != true }
                    ?.mapNotNull { it.text }
                    ?.joinToString("")
                if (text == null) {
                    ApiResult.Failure(ApiError.BadResponse("Empty response from Gemini (${candidate?.finishReason ?: "no candidates"})"))
                } else {
                    ApiResult.Success(text)
                }
            }
        }
    }
}
