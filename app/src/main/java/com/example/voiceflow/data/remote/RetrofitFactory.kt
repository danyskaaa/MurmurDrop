package com.example.voiceflow.data.remote

import kotlinx.serialization.json.Json
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import retrofit2.Retrofit
import retrofit2.converter.kotlinx.serialization.asConverterFactory

object RetrofitFactory {

    val json = Json {
        ignoreUnknownKeys = true
        explicitNulls = false // omit null fields (e.g. reasoning_effort for non-reasoning models)
        encodeDefaults = true
        coerceInputValues = true
    }

    fun groq(client: OkHttpClient): GroqApi = build(client, "https://api.groq.com/").create(GroqApi::class.java)

    fun gemini(client: OkHttpClient): GeminiApi =
        build(client, "https://generativelanguage.googleapis.com/").create(GeminiApi::class.java)

    private fun build(client: OkHttpClient, baseUrl: String): Retrofit = Retrofit.Builder()
        .baseUrl(baseUrl)
        .client(client)
        .addConverterFactory(json.asConverterFactory("application/json".toMediaType()))
        .build()
}
