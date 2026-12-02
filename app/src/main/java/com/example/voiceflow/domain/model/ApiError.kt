package com.example.voiceflow.domain.model

/** Failures from the Groq / Gemini APIs, mapped to short user-facing messages. */
sealed interface ApiError {
    val userMessage: String

    data object MissingKey : ApiError {
        override val userMessage = "API key not set"
    }

    data object InvalidKey : ApiError {
        override val userMessage = "Invalid API key"
    }

    /** The model id doesn't exist, was decommissioned, or isn't enabled for this key. */
    data object ModelUnavailable : ApiError {
        override val userMessage = "Model not available, pick another in Settings"
    }

    data class RateLimited(val retryAfterSeconds: Long?) : ApiError {
        override val userMessage =
            if (retryAfterSeconds != null) "Rate limited, retry in ${retryAfterSeconds}s" else "Rate limit reached"
    }

    data object Timeout : ApiError {
        override val userMessage = "Request timed out"
    }

    data object NoNetwork : ApiError {
        override val userMessage = "No internet connection"
    }

    data class Http(val code: Int, val detail: String?) : ApiError {
        override val userMessage = when (code) {
            413 -> "Recording too large"
            in 500..599 -> "Service unavailable ($code)"
            else -> "Request failed ($code)"
        }
    }

    /** 2xx but unusable: empty, blocked, or unparseable. */
    data class BadResponse(val reason: String) : ApiError {
        override val userMessage = reason
    }

    data class Unknown(val cause: Throwable) : ApiError {
        override val userMessage = cause.message?.take(80) ?: "Unexpected error"
    }
}

sealed interface ApiResult<out T> {
    data class Success<T>(val value: T) : ApiResult<T>
    data class Failure(val error: ApiError) : ApiResult<Nothing>
}

inline fun <T, R> ApiResult<T>.map(transform: (T) -> R): ApiResult<R> = when (this) {
    is ApiResult.Success -> ApiResult.Success(transform(value))
    is ApiResult.Failure -> this
}
