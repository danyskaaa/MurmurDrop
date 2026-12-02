package com.example.voiceflow.data.remote

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import okhttp3.MultipartBody
import okhttp3.RequestBody
import retrofit2.http.Body
import retrofit2.http.GET
import retrofit2.http.Header
import retrofit2.http.Multipart
import retrofit2.http.POST
import retrofit2.http.Part

/** Groq's OpenAI-compatible API. Base URL: https://api.groq.com/ */
interface GroqApi {

    @Multipart
    @POST("openai/v1/audio/transcriptions")
    suspend fun transcribe(
        @Header("Authorization") authorization: String,
        @Part file: MultipartBody.Part,
        @Part("model") model: RequestBody,
        @Part("response_format") responseFormat: RequestBody,
        @Part("temperature") temperature: RequestBody,
        @Part("prompt") prompt: RequestBody?, // null parts are omitted
        @Part("language") language: RequestBody?,
        /** One part per value ("segment", "word"); an empty list sends nothing. */
        @Part("timestamp_granularities[]") timestampGranularities: List<@JvmSuppressWildcards RequestBody>,
    ): TranscriptionResponse

    @POST("openai/v1/chat/completions")
    suspend fun chatCompletion(
        @Header("Authorization") authorization: String,
        @Body request: ChatCompletionRequest,
    ): ChatCompletionResponse

    @GET("openai/v1/models")
    suspend fun listModels(@Header("Authorization") authorization: String): GroqModelList
}

/** `verbose_json` transcription: segments carry no_speech_prob; words carry timings for loudness. */
@Serializable
data class TranscriptionResponse(
    val text: String = "",
    val language: String? = null,
    val duration: Double? = null,
    val segments: List<Segment> = emptyList(),
    val words: List<Word> = emptyList(),
) {
    @Serializable
    data class Segment(
        val text: String = "",
        @SerialName("no_speech_prob") val noSpeechProb: Double = 0.0,
        @SerialName("avg_logprob") val avgLogprob: Double = 0.0,
    )

    /** [start]/[end] in seconds. */
    @Serializable
    data class Word(val word: String = "", val start: Double = 0.0, val end: Double = 0.0)
}

@Serializable
data class ChatCompletionRequest(
    val model: String,
    val messages: List<ChatMessage>,
    val temperature: Double = 0.0,
    val stream: Boolean = false,
    /** Only for reasoning models (gpt-oss); null is omitted from the JSON. */
    @SerialName("reasoning_effort") val reasoningEffort: String? = null,
    /** "hidden" strips <think> output on Qwen-style reasoning models. */
    @SerialName("reasoning_format") val reasoningFormat: String? = null,
)

@Serializable
data class ChatMessage(val role: String, val content: String? = null)

@Serializable
data class ChatCompletionResponse(val choices: List<Choice> = emptyList()) {
    @Serializable
    data class Choice(
        val message: ChatMessage? = null,
        @SerialName("finish_reason") val finishReason: String? = null,
    )
}

@Serializable
data class GroqModelList(val data: List<GroqModel> = emptyList()) {
    @Serializable
    data class GroqModel(val id: String, val active: Boolean? = null)
}
