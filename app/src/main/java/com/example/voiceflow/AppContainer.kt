package com.example.voiceflow

import android.content.Context
import com.example.voiceflow.data.preferences.AppPreferences
import com.example.voiceflow.data.preferences.SecureStorage
import com.example.voiceflow.data.preferences.UsageStore
import com.example.voiceflow.data.remote.ConnectionTester
import com.example.voiceflow.data.remote.GeminiApi
import com.example.voiceflow.data.remote.GeminiCleanupClient
import com.example.voiceflow.data.remote.GroqApi
import com.example.voiceflow.data.remote.GroqCleanupClient
import com.example.voiceflow.data.remote.GroqTranscriptionClient
import com.example.voiceflow.data.remote.HttpClientFactory
import com.example.voiceflow.data.remote.ModelCatalog
import com.example.voiceflow.data.remote.RetrofitFactory
import com.example.voiceflow.domain.model.LlmProvider
import com.example.voiceflow.data.repository.VoicePipelineRepository
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import okhttp3.OkHttpClient

/** Manual DI: app-wide singletons shared by the UI and the services. */
class AppContainer(context: Context) {
    /** Outlives screens; used for writes that must finish even if the UI goes away. */
    val applicationScope = CoroutineScope(SupervisorJob() + Dispatchers.Default)

    val secureStorage = SecureStorage(context)
    val appPreferences = AppPreferences(context)
    val usageStore = UsageStore(context)

    val httpClient: OkHttpClient by lazy { HttpClientFactory.create(BuildConfig.DEBUG) }
    val connectionTester: ConnectionTester by lazy { ConnectionTester(httpClient) }
    private val groqApi: GroqApi by lazy { RetrofitFactory.groq(httpClient) }
    private val geminiApi: GeminiApi by lazy { RetrofitFactory.gemini(httpClient) }

    val modelCatalog: ModelCatalog by lazy { ModelCatalog(groqApi, geminiApi) }

    val voicePipeline: VoicePipelineRepository by lazy {
        VoicePipelineRepository(
            preferences = appPreferences,
            secureStorage = secureStorage,
            transcriptionClient = GroqTranscriptionClient(groqApi),
            cleanupClients = mapOf(
                LlmProvider.GROQ to GroqCleanupClient(groqApi),
                LlmProvider.GEMINI to GeminiCleanupClient(geminiApi),
            ),
            modelCatalog = modelCatalog,
        )
    }
}
