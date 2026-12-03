package com.example.voiceflow.ui.settings

import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.flow.SharingStarted
import com.example.voiceflow.domain.stats.UsageHistory
import com.example.voiceflow.data.preferences.UsageStore
import android.app.Application
import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.ViewModelProvider.AndroidViewModelFactory.Companion.APPLICATION_KEY
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import com.example.voiceflow.MurmurDropApp
import com.example.voiceflow.data.preferences.AppPreferences
import com.example.voiceflow.data.preferences.SecureStorage
import com.example.voiceflow.data.remote.ConnectionTester
import com.example.voiceflow.data.remote.ModelCatalog
import com.example.voiceflow.domain.model.ApiResult
import com.example.voiceflow.domain.model.AppSettings
import com.example.voiceflow.domain.model.CleanupPreset
import com.example.voiceflow.domain.model.LlmProvider
import com.example.voiceflow.domain.model.SttModel
import com.example.voiceflow.util.PermissionState
import com.example.voiceflow.util.Permissions
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch

sealed interface TestState {
    data object Idle : TestState
    data object Running : TestState
    data object Success : TestState
    data class Failed(val message: String) : TestState
}

data class SettingsUiState(
    val loading: Boolean = true,
    /** First launch: show the guide instead of settings. */
    val needsOnboarding: Boolean = false,
    val permissions: PermissionState = PermissionState(),
    val settings: AppSettings = AppSettings(),
    // Text-field drafts: owned by the UI and saved with a debounce, so typing never
    // round-trips through DataStore (which would make the cursor jump).
    val groqKey: String = "",
    val geminiKey: String = "",
    val groqModelDraft: String = "",
    val geminiModelDraft: String = "",
    val vocabularyDraft: String = "",
    val loudSensitivityDraft: Float = AppSettings().loudSensitivity,
    val groqTest: TestState = TestState.Idle,
    val geminiTest: TestState = TestState.Idle,
    /** Chat models the user's key can access, loaded from the provider; absent until fetched. */
    val availableModels: Map<LlmProvider, List<String>> = emptyMap(),
) {
    val modelDraft: String
        get() = when (settings.llmProvider) {
            LlmProvider.GROQ -> groqModelDraft
            LlmProvider.GEMINI -> geminiModelDraft
        }

    /** Steps still blocking dictation, in setup order. */
    val missingSteps: List<String>
        get() = buildList {
            if (!permissions.microphone) add("Microphone")
            if (!permissions.overlay) add("Display over other apps")
            if (!permissions.accessibility) add("Accessibility service")
            if (groqKey.isBlank()) add("Groq API key")
            if (settings.llmProvider == LlmProvider.GEMINI && geminiKey.isBlank()) add("Gemini API key")
        }
}

class SettingsViewModel(
    private val app: Application,
    private val preferences: AppPreferences,
    private val secureStorage: SecureStorage,
    private val connectionTester: ConnectionTester,
    private val modelCatalog: ModelCatalog,
    private val applicationScope: CoroutineScope,
    usageStore: UsageStore,
) : ViewModel() {

    /** Local usage statistics (words, recording time, streaks), shown on the main screen. */
    val usage: StateFlow<UsageHistory> =
        usageStore.history.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5_000), UsageHistory())

    private val _uiState = MutableStateFlow(SettingsUiState(permissions = Permissions.current(app)))
    val uiState: StateFlow<SettingsUiState> = _uiState.asStateFlow()

    private val pendingSaves = LinkedHashMap<String, suspend () -> Unit>()
    private val saveJobs = HashMap<String, Job>()

    init {
        viewModelScope.launch {
            val keys = secureStorage.load()
            val initial = preferences.settings.first()
            // Updating an already set-up install must not bring up the first-launch guide. The decision
            // is stored at once, so entering a key and leaving halfway doesn't count as finished.
            val onboarded = preferences.hasCompletedOnboarding.first()
                ?: keys.groq.isNotBlank().also { preferences.setHasCompletedOnboarding(it) }
            _uiState.update {
                it.copy(
                    loading = false,
                    needsOnboarding = !onboarded,
                    settings = initial,
                    groqKey = keys.groq,
                    geminiKey = keys.gemini,
                    groqModelDraft = initial.groqModel,
                    geminiModelDraft = initial.geminiModel,
                    vocabularyDraft = initial.vocabulary,
                    loudSensitivityDraft = initial.loudSensitivity,
                )
            }
            if (keys.groq.isNotBlank()) refreshModels(LlmProvider.GROQ)
            if (keys.gemini.isNotBlank()) refreshModels(LlmProvider.GEMINI)
            preferences.settings.collect { settings ->
                _uiState.update { state ->
                    state.copy(
                        settings = settings,
                        // Pick up models switched elsewhere (the pipeline's auto-replacement),
                        // but never overwrite what the user is typing.
                        groqModelDraft = syncDraft(LlmProvider.GROQ, state.groqModelDraft, state.settings.groqModel, settings.groqModel),
                        geminiModelDraft = syncDraft(LlmProvider.GEMINI, state.geminiModelDraft, state.settings.geminiModel, settings.geminiModel),
                    )
                }
            }
        }
    }

    private fun syncDraft(provider: LlmProvider, draft: String, previous: String, stored: String): String =
        if (stored != previous && stored != provider.migrate(draft)) stored else draft

    fun refreshPermissions() {
        _uiState.update { it.copy(permissions = Permissions.current(app)) }
    }

    fun completeOnboarding() {
        _uiState.update { it.copy(needsOnboarding = false) }
        save { preferences.setHasCompletedOnboarding(true) }
    }

    // --- API keys ---

    fun onGroqKeyChange(value: String) {
        _uiState.update { it.copy(groqKey = value, groqTest = TestState.Idle, availableModels = it.availableModels - LlmProvider.GROQ) }
        debounceSave("groqKey") { secureStorage.setGroqKey(value) }
    }

    fun onGeminiKeyChange(value: String) {
        _uiState.update { it.copy(geminiKey = value, geminiTest = TestState.Idle, availableModels = it.availableModels - LlmProvider.GEMINI) }
        debounceSave("geminiKey") { secureStorage.setGeminiKey(value) }
    }

    fun testGroq() = runTest(
        key = _uiState.value.groqKey,
        test = connectionTester::testGroq,
        set = { s -> _uiState.update { it.copy(groqTest = s) } },
        onSuccess = { refreshModels(LlmProvider.GROQ) },
    )

    fun testGemini() = runTest(
        key = _uiState.value.geminiKey,
        test = connectionTester::testGemini,
        set = { s -> _uiState.update { it.copy(geminiTest = s) } },
        onSuccess = { refreshModels(LlmProvider.GEMINI) },
    )

    private fun runTest(
        key: String,
        test: suspend (String) -> ApiResult<Unit>,
        set: (TestState) -> Unit,
        onSuccess: () -> Unit,
    ) {
        if (key.isBlank()) {
            set(TestState.Failed("Enter a key first"))
            return
        }
        set(TestState.Running)
        viewModelScope.launch {
            when (val result = test(key)) {
                is ApiResult.Success -> {
                    set(TestState.Success)
                    onSuccess()
                }
                is ApiResult.Failure -> set(TestState.Failed(result.error.userMessage))
            }
        }
    }

    /** Loads the models this key can use, so the picker shows real, current options. */
    private fun refreshModels(provider: LlmProvider) {
        viewModelScope.launch {
            val key = when (provider) {
                LlmProvider.GROQ -> _uiState.value.groqKey
                LlmProvider.GEMINI -> _uiState.value.geminiKey
            }
            val result = modelCatalog.chatModels(provider, key)
            if (result is ApiResult.Success && result.value.isNotEmpty()) {
                _uiState.update { it.copy(availableModels = it.availableModels + (provider to result.value)) }
            }
        }
    }

    // --- Models & style ---

    fun onSttModelSelected(model: SttModel) = save { preferences.setSttModel(model) }

    fun onProviderSelected(provider: LlmProvider) = save { preferences.setLlmProvider(provider) }

    fun onModelChange(value: String) {
        val provider = _uiState.value.settings.llmProvider
        _uiState.update {
            when (provider) {
                LlmProvider.GROQ -> it.copy(groqModelDraft = value)
                LlmProvider.GEMINI -> it.copy(geminiModelDraft = value)
            }
        }
        debounceSave("model_${provider.name}") { preferences.setLlmModel(provider, value) }
    }

    fun onPresetSelected(preset: CleanupPreset) = save { preferences.setCleanupPreset(preset) }

    fun onVocabularyChange(value: String) {
        _uiState.update { it.copy(vocabularyDraft = value) }
        debounceSave("vocabulary") { preferences.setVocabulary(value) }
    }

    // --- Overlay appearance & loud voice ---

    fun onAccentSelected(argb: Int?) = save { preferences.setAccentColor(argb) }

    fun onLoudCapsChange(enabled: Boolean) = save { preferences.setLoudCapsEnabled(enabled) }

    fun onLoudSensitivityChange(value: Float) {
        _uiState.update { it.copy(loudSensitivityDraft = value) }
        debounceSave("loudSensitivity") { preferences.setLoudSensitivity(value) }
    }

    // --- Persistence helpers ---

    private fun save(block: suspend () -> Unit) {
        applicationScope.launch { block() }
    }

    private fun debounceSave(key: String, block: suspend () -> Unit) {
        pendingSaves[key] = block
        saveJobs[key]?.cancel()
        saveJobs[key] = viewModelScope.launch {
            delay(SAVE_DEBOUNCE_MS)
            pendingSaves.remove(key)?.let(::save)
        }
    }

    override fun onCleared() {
        // Flush edits typed within the last debounce window.
        pendingSaves.values.toList().forEach(::save)
        pendingSaves.clear()
    }

    companion object {
        private const val SAVE_DEBOUNCE_MS = 400L

        val Factory: ViewModelProvider.Factory = viewModelFactory {
            initializer {
                val app = this[APPLICATION_KEY] as MurmurDropApp
                val c = app.container
                SettingsViewModel(app, c.appPreferences, c.secureStorage, c.connectionTester, c.modelCatalog, c.applicationScope, c.usageStore)
            }
        }
    }
}
