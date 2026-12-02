package com.example.voiceflow.domain.model

/** Non-secret user settings, persisted in DataStore. API keys live in SecureStorage. */
data class AppSettings(
    val llmProvider: LlmProvider = LlmProvider.GROQ,
    val groqModel: String = LlmProvider.GROQ.defaultModel,
    val geminiModel: String = LlmProvider.GEMINI.defaultModel,
    val sttModel: SttModel = SttModel.WHISPER_V3_TURBO,
    val cleanupPreset: CleanupPreset = CleanupPreset.CLEAN_PROSE,
    /** Raw comma/newline-separated text as the user typed it. */
    val vocabulary: String = "",
    /** ARGB accent for the overlay (button + wave); null = follow the app theme. */
    val accentColor: Int? = null,
    /** Words spoken noticeably louder than the rest are written in ALL CAPS. */
    val loudCapsEnabled: Boolean = true,
    /** 0 = only clear shouting counts as loud, 1 = mild emphasis counts too. */
    val loudSensitivity: Float = 0.5f,
) {
    val activeLlmModel: String
        get() = when (llmProvider) {
            LlmProvider.GROQ -> groqModel
            LlmProvider.GEMINI -> geminiModel
        }

    val vocabularyTerms: List<String>
        get() = parseVocabulary(vocabulary)
}

fun parseVocabulary(raw: String): List<String> =
    raw.split(',', '\n', ';')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinctBy { it.lowercase() }

/** [x] = left edge of the window, [y] = vertical *center* (stable across bubble size changes). */
data class OverlayPosition(val x: Int, val y: Int)
