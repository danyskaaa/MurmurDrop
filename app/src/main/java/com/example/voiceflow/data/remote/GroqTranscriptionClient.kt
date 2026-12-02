package com.example.voiceflow.data.remote

import com.example.voiceflow.domain.model.ApiError
import com.example.voiceflow.domain.model.ApiResult
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.MultipartBody
import okhttp3.RequestBody.Companion.asRequestBody
import okhttp3.RequestBody.Companion.toRequestBody
import java.io.File

class GroqTranscriptionClient(private val api: GroqApi) {

    /** @param wordTimestamps also request per-word timings (used for loud-voice CAPS). */
    suspend fun transcribe(
        audio: File,
        apiKey: String,
        model: String,
        prompt: String?,
        language: String? = null,
        wordTimestamps: Boolean = false,
    ): ApiResult<TranscriptionResponse> {
        val result = call(audio, apiKey, model, prompt, language, wordTimestamps)
        // Word timings are a nice-to-have: if the API rejects them, transcribe without.
        if (wordTimestamps && result is ApiResult.Failure && (result.error as? ApiError.Http)?.code == 400) {
            return call(audio, apiKey, model, prompt, language, wordTimestamps = false)
        }
        return result
    }

    private suspend fun call(
        audio: File,
        apiKey: String,
        model: String,
        prompt: String?,
        language: String?,
        wordTimestamps: Boolean,
    ) = safeApiCall {
        api.transcribe(
            authorization = "Bearer $apiKey",
            file = MultipartBody.Part.createFormData("file", audio.name, audio.asRequestBody(AUDIO_TYPE)),
            model = model.toPart(),
            responseFormat = "verbose_json".toPart(),
            temperature = "0".toPart(),
            prompt = prompt?.takeIf { it.isNotBlank() }?.toPart(),
            language = language?.takeIf { it.isNotBlank() }?.toPart(),
            // Asking for words alone drops segments (and their no_speech_prob), so request both.
            timestampGranularities = if (wordTimestamps) listOf("segment".toPart(), "word".toPart()) else emptyList(),
        )
    }

    private fun String.toPart() = toRequestBody(TEXT_TYPE)

    private companion object {
        val AUDIO_TYPE = "audio/mp4".toMediaType() // .m4a = AAC in an MPEG-4 container
        val TEXT_TYPE = "text/plain".toMediaType()
    }
}
