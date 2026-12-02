package com.example.voiceflow.domain.model

enum class CleanupPreset(val label: String, val description: String) {
    CLEAN_PROSE(
        label = "Clean prose",
        description = "Full sentences with proper punctuation and paragraphs. Good for emails and docs.",
    ),
    SHORT_MESSAGE(
        label = "Short message",
        description = "Casual, concise chat tone with light punctuation. Good for messengers.",
    ),
    BULLET_POINTS(
        label = "Bullet points",
        description = "Each separate idea becomes its own bullet. Good for notes and to-dos.",
    ),
}
