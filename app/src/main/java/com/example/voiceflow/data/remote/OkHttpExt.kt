package com.example.voiceflow.data.remote

import com.example.voiceflow.domain.model.ApiError
import kotlinx.coroutines.suspendCancellableCoroutine
import okhttp3.Call
import okhttp3.Callback
import okhttp3.Response
import java.io.IOException
import java.io.InterruptedIOException
import java.net.ConnectException
import java.net.UnknownHostException
import javax.net.ssl.SSLException
import kotlin.coroutines.resume
import kotlin.coroutines.resumeWithException

/** Cancellable suspend wrapper: cancelling the coroutine cancels the HTTP call. */
suspend fun Call.await(): Response = suspendCancellableCoroutine { cont ->
    cont.invokeOnCancellation { runCatching { cancel() } }
    enqueue(
        object : Callback {
            override fun onResponse(call: Call, response: Response) {
                if (cont.isActive) cont.resume(response) else response.close()
            }

            override fun onFailure(call: Call, e: IOException) {
                if (cont.isActive) cont.resumeWithException(e)
            }
        },
    )
}

internal fun IOException.toApiError(): ApiError = when (this) {
    is UnknownHostException, is ConnectException -> ApiError.NoNetwork
    is InterruptedIOException -> ApiError.Timeout // includes SocketTimeoutException and callTimeout
    is SSLException -> ApiError.NoNetwork
    else -> ApiError.Unknown(this)
}

internal fun httpError(code: Int, body: String?, retryAfterHeader: String?): ApiError = when {
    code == 401 || code == 403 -> ApiError.InvalidKey
    // 404 for unknown ids (Groq + Gemini); Groq answers 400 for decommissioned models.
    code == 404 || (code == 400 && body != null && MODEL_GONE_MARKERS.any { body.contains(it, ignoreCase = true) }) ->
        ApiError.ModelUnavailable
    // Gemini answers 400 INVALID_ARGUMENT for a bad key instead of 401.
    code == 400 && body?.contains("API_KEY_INVALID") == true -> ApiError.InvalidKey
    code == 429 -> ApiError.RateLimited(retryAfterHeader?.trim()?.toDoubleOrNull()?.toLong())
    else -> ApiError.Http(code, body?.take(500))
}

private val MODEL_GONE_MARKERS = listOf("model_not_found", "model_decommissioned", "decommissioned", "does not exist")
