package com.example.voiceflow.data.remote

import com.example.voiceflow.domain.model.ApiError
import com.example.voiceflow.domain.model.ApiResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.delay
import kotlinx.serialization.SerializationException
import retrofit2.HttpException
import java.io.IOException

/** Runs a Retrofit call and maps every failure to an [ApiError]. Never throws (except cancellation). */
internal suspend fun <T> safeApiCall(block: suspend () -> T): ApiResult<T> = try {
    ApiResult.Success(block())
} catch (e: CancellationException) {
    throw e
} catch (e: HttpException) {
    val response = e.response()
    // Retrofit buffers error bodies, so reading it here doesn't hit the network.
    val body = runCatching { response?.errorBody()?.string() }.getOrNull()
    ApiResult.Failure(httpError(e.code(), body, response?.headers()?.get("Retry-After")))
} catch (e: IOException) {
    ApiResult.Failure(e.toApiError())
} catch (e: SerializationException) {
    ApiResult.Failure(ApiError.BadResponse("Unexpected response from server"))
}

/**
 * Retries once for errors that are usually momentary: a short rate-limit window or a 5xx
 * ("model overloaded" is common on Gemini). Timeouts are not retried to keep latency bounded.
 */
internal suspend fun <T> withSingleRetry(call: suspend () -> ApiResult<T>): ApiResult<T> {
    val first = call()
    if (first !is ApiResult.Failure) return first
    val waitMs = when (val error = first.error) {
        is ApiError.RateLimited -> error.retryAfterSeconds
            ?.takeIf { it <= MAX_RETRY_WAIT_S }
            ?.let { (it * 1000).coerceAtLeast(500) }
        is ApiError.Http -> if (error.code in 500..599) 800L else null
        else -> null
    } ?: return first
    delay(waitMs)
    return call()
}

private const val MAX_RETRY_WAIT_S = 3L
