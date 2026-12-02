package com.example.voiceflow.domain.model

enum class LlmProvider(
    val label: String,
    val defaultModel: String,
    /** Shown first in the picker and preferred when auto-selecting a replacement model. */
    val suggestedModels: List<String>,
    /** IDs we used to suggest that the provider has since shut down; stored values get migrated. */
    val retiredModels: Set<String>,
) {
    GROQ(
        label = "Groq",
        defaultModel = "openai/gpt-oss-120b",
        suggestedModels = listOf("openai/gpt-oss-120b", "openai/gpt-oss-20b"),
        retiredModels = setOf(
            "llama-3.3-70b-versatile", "llama-3.1-8b-instant", "llama3-70b-8192", "llama3-8b-8192",
            "gemma2-9b-it", "mixtral-8x7b-32768", "qwen/qwen3-32b", "deepseek-r1-distill-llama-70b",
            "meta-llama/llama-4-scout-17b-16e-instruct", "meta-llama/llama-4-maverick-17b-128e-instruct",
            "groq/compound", "groq/compound-mini",
        ),
    ),
    GEMINI(
        label = "Gemini",
        // "-latest" aliases always point at a current model, so they don't go stale.
        defaultModel = "gemini-flash-latest",
        suggestedModels = listOf("gemini-flash-latest", "gemini-flash-lite-latest"),
        retiredModels = setOf(
            "gemini-1.5-flash", "gemini-1.5-pro", "gemini-2.0-flash", "gemini-2.0-flash-001",
            "gemini-2.0-flash-lite", "gemini-2.0-flash-lite-001", "gemini-2.5-flash", "gemini-2.5-flash-lite",
            "gemini-2.5-pro",
        ),
    ),
    ;

    /** Stored model id, or the default when it's empty or known to be shut down. */
    fun migrate(model: String?): String =
        model?.trim()?.takeIf { it.isNotEmpty() && it !in retiredModels } ?: defaultModel
}

enum class SttModel(val id: String, val label: String, val description: String) {
    WHISPER_V3_TURBO(
        id = "whisper-large-v3-turbo",
        label = "v3 Turbo",
        description = "whisper-large-v3-turbo: faster and cheaper, great for everyday dictation.",
    ),
    WHISPER_V3(
        id = "whisper-large-v3",
        label = "v3",
        description = "whisper-large-v3: slightly slower, more accurate on accents and mixed languages.",
    ),
}
