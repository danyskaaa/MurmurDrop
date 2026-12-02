package com.example.voiceflow.data.preferences

import android.content.Context
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKey
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

data class ApiKeys(val groq: String, val gemini: String)

/**
 * API keys in EncryptedSharedPreferences (AES-256, master key in Android Keystore).
 * Creating the prefs touches the Keystore and is slow, so all access is on Dispatchers.IO.
 */
class SecureStorage(context: Context) {

    private val appContext = context.applicationContext
    private val prefs: SharedPreferences by lazy { createPrefs() }

    suspend fun load(): ApiKeys = withContext(Dispatchers.IO) {
        ApiKeys(
            groq = prefs.getString(KEY_GROQ, null).orEmpty(),
            gemini = prefs.getString(KEY_GEMINI, null).orEmpty(),
        )
    }

    suspend fun groqKey(): String = withContext(Dispatchers.IO) { prefs.getString(KEY_GROQ, null).orEmpty() }

    suspend fun geminiKey(): String = withContext(Dispatchers.IO) { prefs.getString(KEY_GEMINI, null).orEmpty() }

    suspend fun setGroqKey(value: String) = put(KEY_GROQ, value)

    suspend fun setGeminiKey(value: String) = put(KEY_GEMINI, value)

    private suspend fun put(key: String, value: String) = withContext(Dispatchers.IO) {
        prefs.edit {
            if (value.isBlank()) remove(key) else putString(key, value.trim())
        }
    }

    private fun createPrefs(): SharedPreferences = try {
        buildEncryptedPrefs()
    } catch (e: Exception) {
        // Keystore key lost or file corrupted (e.g. after a backup restore or OS update).
        // The stored keys are unrecoverable at this point; reset so the user can re-enter them.
        Log.w(TAG, "Encrypted prefs unreadable, resetting", e)
        appContext.deleteSharedPreferences(FILE_NAME)
        buildEncryptedPrefs()
    }

    private fun buildEncryptedPrefs(): SharedPreferences {
        val masterKey = MasterKey.Builder(appContext)
            .setKeyScheme(MasterKey.KeyScheme.AES256_GCM)
            .build()
        return EncryptedSharedPreferences.create(
            appContext,
            FILE_NAME,
            masterKey,
            EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
            EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM,
        )
    }

    private companion object {
        const val TAG = "SecureStorage"
        const val FILE_NAME = "voiceflow_secure_prefs"
        const val KEY_GROQ = "groq_api_key"
        const val KEY_GEMINI = "gemini_api_key"
    }
}
