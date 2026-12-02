package com.example.voiceflow.data.remote

import kotlinx.serialization.Serializable
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.POST
import retrofit2.http.Path
import retrofit2.http.Query

/** Gemini REST API. Base URL: https://generativelanguage.googleapis.com/ */
interface GeminiApi {

    @POST("v1beta/models/{model}:generateContent")
    suspend fun generateContent(
        @Header("x-goog-api-key") apiKey: String,
        @Path("model") model: String,
        @Body request: GenerateContentRequest,
    ): GenerateContentResponse

    @GET("v1beta/models")
    suspend fun listModels(
        @Header("x-goog-api-key") apiKey: String,
        @Query("pageSize") pageSize: Int = 1000,
    ): GeminiModelList
}

@Serializable
data class GenerateContentRequest(
    val contents: List<Content>,
    val systemInstruction: Content? = null,
    val generationConfig: GenerationConfig? = null,
)

@Serializable
data class Content(val parts: List<Part>, val role: String? = null)

@Serializable
data class Part(val text: String? = null, val thought: Boolean? = null)

@Serializable
data class GenerationConfig(
    val temperature: Double? = null,
    val thinkingConfig: ThinkingConfig? = null,
)

/** 2.5 models take [thinkingBudget]; Gemini 3+ take [thinkingLevel]. Never both. */
@Serializable
data class ThinkingConfig(val thinkingBudget: Int? = null, val thinkingLevel: String? = null)

@Serializable
data class GenerateContentResponse(
    val candidates: List<Candidate> = emptyList(),
    val promptFeedback: PromptFeedback? = null,
) {
    @Serializable
    data class Candidate(val content: Content? = null, val finishReason: String? = null)

    @Serializable
    data class PromptFeedback(val blockReason: String? = null)
}

@Serializable
data class GeminiModelList(val models: List<GeminiModel> = emptyList()) {
    @Serializable
    data class GeminiModel(val name: String, val supportedGenerationMethods: List<String> = emptyList())
}
