package com.example.voiceflow.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.voiceflow.domain.model.AppSettings
import com.example.voiceflow.domain.model.CleanupPreset
import com.example.voiceflow.domain.model.LlmProvider
import com.example.voiceflow.domain.model.OverlayPosition
import com.example.voiceflow.domain.model.SttModel
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import java.io.IOException

private val Context.settingsDataStore: DataStore<Preferences> by preferencesDataStore(name = "voiceflow_settings")

class AppPreferences(context: Context) {

    private val dataStore = context.applicationContext.settingsDataStore

    private val data: Flow<Preferences> = dataStore.data.catch { e ->
        if (e is IOException) emit(emptyPreferences()) else throw e
    }

    val settings: Flow<AppSettings> = data.map { p ->
        val defaults = AppSettings()
        AppSettings(
            llmProvider = p[Keys.LLM_PROVIDER].toEnum(defaults.llmProvider),
            // migrate(): a stored model the provider has shut down falls back to the current default.
            groqModel = LlmProvider.GROQ.migrate(p[Keys.GROQ_MODEL]),
            geminiModel = LlmProvider.GEMINI.migrate(p[Keys.GEMINI_MODEL]),
            sttModel = p[Keys.STT_MODEL].toEnum(defaults.sttModel),
            cleanupPreset = p[Keys.CLEANUP_PRESET].toEnum(defaults.cleanupPreset),
            vocabulary = p[Keys.VOCABULARY] ?: defaults.vocabulary,
            accentColor = p[Keys.ACCENT_COLOR],
            loudCapsEnabled = p[Keys.LOUD_CAPS] ?: defaults.loudCapsEnabled,
            loudSensitivity = p[Keys.LOUD_SENSITIVITY] ?: defaults.loudSensitivity,
        )
    }.distinctUntilChanged()

    val overlayPosition: Flow<OverlayPosition?> = data.map { p ->
        val x = p[Keys.OVERLAY_X]
        val y = p[Keys.OVERLAY_CENTER_Y]
        if (x != null && y != null) OverlayPosition(x, y) else null
    }.distinctUntilChanged()

    /** null = never decided (fresh install, or an update from a version without onboarding). */
    val hasCompletedOnboarding: Flow<Boolean?> = data.map { it[Keys.ONBOARDING_DONE] }.distinctUntilChanged()

    suspend fun setHasCompletedOnboarding(done: Boolean) = dataStore.edit { it[Keys.ONBOARDING_DONE] = done }

    suspend fun setLlmProvider(provider: LlmProvider) = dataStore.edit { it[Keys.LLM_PROVIDER] = provider.name }

    suspend fun setLlmModel(provider: LlmProvider, model: String) = dataStore.edit {
        val key = when (provider) {
            LlmProvider.GROQ -> Keys.GROQ_MODEL
            LlmProvider.GEMINI -> Keys.GEMINI_MODEL
        }
        it[key] = model.trim().ifEmpty { provider.defaultModel }
    }

    suspend fun setSttModel(model: SttModel) = dataStore.edit { it[Keys.STT_MODEL] = model.name }

    suspend fun setCleanupPreset(preset: CleanupPreset) = dataStore.edit { it[Keys.CLEANUP_PRESET] = preset.name }

    suspend fun setVocabulary(raw: String) = dataStore.edit { it[Keys.VOCABULARY] = raw }

    suspend fun setAccentColor(argb: Int?) = dataStore.edit {
        if (argb == null) it.remove(Keys.ACCENT_COLOR) else it[Keys.ACCENT_COLOR] = argb
    }

    suspend fun setLoudCapsEnabled(enabled: Boolean) = dataStore.edit { it[Keys.LOUD_CAPS] = enabled }

    suspend fun setLoudSensitivity(value: Float) = dataStore.edit { it[Keys.LOUD_SENSITIVITY] = value.coerceIn(0f, 1f) }

    suspend fun setOverlayPosition(position: OverlayPosition) = dataStore.edit {
        it[Keys.OVERLAY_X] = position.x
        it[Keys.OVERLAY_CENTER_Y] = position.y
    }

    private object Keys {
        val LLM_PROVIDER = stringPreferencesKey("llm_provider")
        val GROQ_MODEL = stringPreferencesKey("groq_model")
        val GEMINI_MODEL = stringPreferencesKey("gemini_model")
        val STT_MODEL = stringPreferencesKey("stt_model")
        val CLEANUP_PRESET = stringPreferencesKey("cleanup_preset")
        val VOCABULARY = stringPreferencesKey("vocabulary")
        val ACCENT_COLOR = intPreferencesKey("accent_color")
        val LOUD_CAPS = booleanPreferencesKey("loud_caps")
        val LOUD_SENSITIVITY = floatPreferencesKey("loud_sensitivity")
        val ONBOARDING_DONE = booleanPreferencesKey("has_completed_onboarding")
        val OVERLAY_X = intPreferencesKey("overlay_x")
        val OVERLAY_CENTER_Y = intPreferencesKey("overlay_center_y")
    }
}

private inline fun <reified T : Enum<T>> String?.toEnum(default: T): T =
    this?.let { name -> enumValues<T>().firstOrNull { it.name == name } } ?: default
