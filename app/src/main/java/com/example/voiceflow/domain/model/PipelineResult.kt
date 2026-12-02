package com.example.voiceflow.domain.model

sealed interface PipelineResult {
    /**
     * @param text final text to insert.
     * @param cleanupFailure set when the LLM step failed and [text] is the raw transcript instead.
     * @param switchedModel set when the configured cleanup model was unavailable and the
     *   pipeline switched (and saved) this replacement.
     */
    data class Success(
        val text: String,
        val rawTranscript: String,
        val cleanupFailure: StepFailure? = null,
        val switchedModel: String? = null,
    ) : PipelineResult

    /** Whisper heard nothing usable (silence, noise, or only filler words). */
    data object NoSpeech : PipelineResult

    data class Failure(val failure: StepFailure) : PipelineResult

    enum class Stage(val label: String) { TRANSCRIPTION("Transcription"), CLEANUP("Cleanup") }
}

/** Which step failed, against which provider/model, and why. */
data class StepFailure(
    val stage: PipelineResult.Stage,
    val provider: String,
    val model: String,
    val error: ApiError,
) {
    val message: String get() = "${stage.label} failed ($provider · $model): ${error.userMessage}"
}
