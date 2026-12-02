package com.example.voiceflow.data.preferences

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.emptyPreferences
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.voiceflow.domain.stats.UsageHistory
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.serialization.json.Json
import java.io.IOException
import java.time.LocalDate

/**
 * Local usage statistics in their own DataStore file, separate from settings and API keys, so
 * nothing here can disturb them. Never leaves the device: there is no analytics of any kind.
 */
private val Context.usageDataStore: DataStore<Preferences> by preferencesDataStore(name = "murmurdrop_usage")

class UsageStore(context: Context) {

    private val dataStore = context.applicationContext.usageDataStore
    private val json = Json { ignoreUnknownKeys = true }

    val history: Flow<UsageHistory> = dataStore.data
        .catch { e -> if (e is IOException) emit(emptyPreferences()) else throw e }
        .map { decode(it[KEY]) }
        .distinctUntilChanged()

    /** Adds one completed session to today's bucket (local device time). */
    suspend fun recordSession(words: Int, seconds: Long, today: LocalDate = LocalDate.now()) {
        dataStore.edit { prefs ->
            val updated = decode(prefs[KEY]).record(today, words, seconds)
            prefs[KEY] = json.encodeToString(UsageHistory.serializer(), updated)
        }
    }

    private fun decode(raw: String?): UsageHistory =
        raw?.let { runCatching { json.decodeFromString(UsageHistory.serializer(), it) }.getOrNull() } ?: UsageHistory()

    private companion object {
        val KEY = stringPreferencesKey("usage_history_v1")
    }
}
