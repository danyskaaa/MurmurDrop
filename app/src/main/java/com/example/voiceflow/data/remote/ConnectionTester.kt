package com.example.voiceflow.data.remote

import com.example.voiceflow.domain.model.ApiError
import com.example.voiceflow.domain.model.ApiResult
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import java.io.IOException

/** Validates API keys with a cheap authenticated "list models" call. */
class ConnectionTester(private val client: OkHttpClient) {

    suspend fun testGroq(apiKey: String): ApiResult<Unit> = execute(apiKey) {
        Request.Builder()
            .url("https://api.groq.com/openai/v1/models")
            .header("Authorization", "Bearer $it")
            .build()
    }

    suspend fun testGemini(apiKey: String): ApiResult<Unit> = execute(apiKey) {
        Request.Builder()
            .url("https://generativelanguage.googleapis.com/v1beta/models?pageSize=1")
            .header("x-goog-api-key", it)
            .build()
    }

    private suspend fun execute(apiKey: String, buildRequest: (String) -> Request): ApiResult<Unit> {
        val key = apiKey.trim()
        if (key.isEmpty()) return ApiResult.Failure(ApiError.MissingKey)
        return withContext(Dispatchers.IO) {
            try {
                client.newCall(buildRequest(key)).await().use { response ->
                    if (response.isSuccessful) {
                        ApiResult.Success(Unit)
                    } else {
                        ApiResult.Failure(httpError(response.code, response.body?.string(), response.header("Retry-After")))
                    }
                }
            } catch (e: IOException) {
                ApiResult.Failure(e.toApiError())
            }
        }
    }
}
