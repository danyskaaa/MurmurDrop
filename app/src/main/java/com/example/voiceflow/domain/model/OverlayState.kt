package com.example.voiceflow.domain.model

sealed interface OverlayState {
    data object Idle : OverlayState

    /** [startedAtElapsed] is SystemClock.elapsedRealtime() at start; the UI derives the timer from it. */
    data class Recording(val startedAtElapsed: Long) : OverlayState

    data object Processing : OverlayState

    data class Error(val message: String) : OverlayState

    /** Brief confirmation after a successful run (e.g. "Inserted", "Copied to clipboard"). */
    data class Done(val message: String) : OverlayState
}
