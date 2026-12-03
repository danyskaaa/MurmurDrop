package com.example.voiceflow.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.content.res.Configuration
import android.os.Build
import android.os.SystemClock
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.graphics.Color
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleService
import androidx.lifecycle.lifecycleScope
import androidx.savedstate.SavedStateRegistry
import androidx.savedstate.SavedStateRegistryController
import androidx.savedstate.SavedStateRegistryOwner
import com.example.voiceflow.AppContainer
import com.example.voiceflow.BuildConfig
import com.example.voiceflow.MainActivity
import com.example.voiceflow.R
import com.example.voiceflow.appContainer
import com.example.voiceflow.domain.audio.AdaptiveLevelMeter
import com.example.voiceflow.domain.audio.AudioLevel
import com.example.voiceflow.domain.audio.SilenceDetector
import com.example.voiceflow.domain.model.ApiError
import com.example.voiceflow.domain.model.AppSettings
import com.example.voiceflow.domain.model.OverlayState
import com.example.voiceflow.domain.model.PipelineResult
import com.example.voiceflow.domain.model.StepFailure
import com.example.voiceflow.domain.stats.UsageFormat
import com.example.voiceflow.domain.text.LoudSpeech
import com.example.voiceflow.ui.drop.Drop
import com.example.voiceflow.ui.drop.DropTheme
import com.example.voiceflow.ui.overlay.Backdrop
import com.example.voiceflow.ui.overlay.OverlayBubble
import com.example.voiceflow.ui.overlay.OverlayPresentation
import com.example.voiceflow.ui.overlay.OverlayWindow
import com.example.voiceflow.ui.overlay.OverlayWindowSize
import com.example.voiceflow.ui.overlay.RecordingGestures
import com.example.voiceflow.util.Permissions
import com.example.voiceflow.util.copyToClipboard
import java.io.File
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Hosts the floating mic bubble and runs record -> process -> inject for each dictation.
 *
 * Must be started from the foreground (MainActivity): on Android 14+ a microphone-type
 * foreground service can't be started from the background, and RECORD_AUDIO must already be
 * granted. Once running, it may record while other apps are in front.
 */
class OverlayForegroundService : LifecycleService(), SavedStateRegistryOwner {

    private val savedStateController = SavedStateRegistryController.create(this)
    override val savedStateRegistry: SavedStateRegistry get() = savedStateController.savedStateRegistry

    private val state = MutableStateFlow<OverlayState>(OverlayState.Idle)

    /** Live microphone level 0..1 while recording (drives the wave). */
    private val level = MutableStateFlow(0f)

    private lateinit var container: AppContainer
    private lateinit var recorder: AudioRecorderManager
    private lateinit var settings: StateFlow<AppSettings>
    private lateinit var presentation: StateFlow<OverlayPresentation>
    private lateinit var windowSize: StateFlow<OverlayWindowSize>
    private var overlay: OverlayWindow<OverlayForegroundService>? = null
    private var overlayRequested = false

    /** Level timeline of the current recording, for loud-voice CAPS. */
    private val levelSamples = ArrayList<LoudSpeech.Sample>()
    private var recordingStartedAt = 0L

    /** The finger that started this recording is still down: it decides when to stop, not silence. */
    private var holding = false

    /** 0..1: how much of the silence before the automatic confirm is used up (its last part only). */
    private val silence = MutableStateFlow(0f)

    /** What the sphere's glass refracts. */
    private val backdrop = Backdrop()

    private var levelJob: Job? = null
    private var processingJob: Job? = null
    private var resetJob: Job? = null

    override fun onCreate() {
        // The SavedStateRegistry must be attached/restored before the lifecycle reaches CREATED.
        savedStateController.performAttach()
        savedStateController.performRestore(null)
        super.onCreate()
        container = appContainer
        recorder = AudioRecorderManager(this).apply {
            onMaxDurationReached = { stopRecording() }
            deleteStaleRecordings()
        }
        settings = container.appPreferences.settings.stateIn(lifecycleScope, SharingStarted.Eagerly, AppSettings())
        presentation = combine(state, TextInjectionAccessibilityService.inputContext) { s, input ->
            when {
                s != OverlayState.Idle -> OverlayPresentation.FULL // recording, processing, messages
                input == null -> OverlayPresentation.FULL // accessibility off: can't tell, stay usable
                input == InputContext.KEYBOARD -> OverlayPresentation.FULL
                input == InputContext.FIELD -> OverlayPresentation.DOT
                else -> OverlayPresentation.HIDDEN
            }
        }.stateIn(lifecycleScope, SharingStarted.Eagerly, OverlayPresentation.FULL)
        windowSize = state.map { s ->
            // The dot <-> mic morph never resizes the window (no jitter); it grows only for
            // recording, processing and messages.
            when (s) {
                OverlayState.Idle -> OverlayWindowSize.COMPACT
                is OverlayState.Recording, OverlayState.Processing -> OverlayWindowSize.RECORDING
                is OverlayState.Error, is OverlayState.Done -> OverlayWindowSize.MESSAGE
            }
        }.stateIn(lifecycleScope, SharingStarted.Eagerly, OverlayWindowSize.COMPACT)
        lifecycleScope.launch {
            presentation.collect {
                Log.d(TAG, "Overlay presentation -> $it")
                overlay?.setPassThrough(it == OverlayPresentation.HIDDEN)
            }
        }
        lifecycleScope.launch {
            windowSize.collect { overlay?.setSize(it) }
        }
        lifecycleScope.launch {
            val capture = BackdropCapture(backdrop, packageName) { overlay?.area() }
            state.map { it is OverlayState.Recording || it == OverlayState.Processing }.distinctUntilChanged().collectLatest { shown ->
                if (shown) {
                    capture.run()
                } else {
                    delay(BACKDROP_LINGER_MS) // the sphere is still leaving
                    capture.clear()
                }
            }
        }
        createNotificationChannel()
        _running.value = true
        Log.i(TAG, "Overlay service created")
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        super.onStartCommand(intent, flags, startId)
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }
        if (!enterForeground()) {
            Toast.makeText(this, "Microphone permission is required", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }
        if (!Settings.canDrawOverlays(this)) {
            Toast.makeText(this, "Allow \"Display over other apps\" first", Toast.LENGTH_LONG).show()
            stopSelf()
            return START_NOT_STICKY
        }
        showOverlay()
        // Not sticky: a restart by the system would happen in the background, where starting
        // a microphone FGS is not allowed on Android 14+.
        return START_NOT_STICKY
    }

    override fun onConfigurationChanged(newConfig: Configuration) {
        super.onConfigurationChanged(newConfig)
        overlay?.onScreenChanged()
    }

    override fun onDestroy() {
        levelJob?.cancel()
        recorder.cancel()
        overlay?.hide()
        overlay = null
        _running.value = false
        super.onDestroy() // cancels lifecycleScope -> in-flight processing; its finally deletes the file
    }

    // --- Overlay ---

    private fun showOverlay() {
        if (overlayRequested) return
        overlayRequested = true
        lifecycleScope.launch {
            val saved = container.appPreferences.overlayPosition.first()
            val window = OverlayWindow(
                context = this@OverlayForegroundService,
                owner = this@OverlayForegroundService,
                onPositionSaved = { pos ->
                    container.applicationScope.launch { container.appPreferences.setOverlayPosition(pos) }
                },
                recording = gestures,
            ) { dockedRight, away, touch ->
                val currentState by state.collectAsState()
                val currentPresentation by presentation.collectAsState()
                val currentLevel by level.collectAsState()
                val currentSettings by settings.collectAsState()
                DropTheme {
                    OverlayBubble(
                        state = currentState,
                        presentation = currentPresentation,
                        level = currentLevel,
                        accent = currentSettings.accentColor?.let { Color(it) } ?: Drop.colors.accent,
                        dockedRight = dockedRight,
                        away = away,
                        silence = { silence.value },
                        touch = touch,
                        backdrop = backdrop,
                        onMicClick = ::onMicClick,
                        onConfirmClick = ::stopRecording,
                        onCancelClick = ::cancelRecording,
                        onDismissMessage = ::dismissMessage,
                    )
                }
            }
            try {
                window.show(saved, windowSize.value)
                window.setPassThrough(presentation.value == OverlayPresentation.HIDDEN)
                overlay = window
            } catch (e: Exception) {
                // BadTokenException / SecurityException if the overlay permission was revoked.
                Log.e(TAG, "Failed to add overlay window", e)
                stopSelf()
            }
        }
    }

    // --- Recording flow ---

    private val gestures = object : RecordingGestures {
        override val isRecording get() = state.value is OverlayState.Recording
        override val canHold get() = state.value == OverlayState.Idle

        override fun onHoldStart(): Boolean {
            startRecording()
            holding = isRecording
            return holding
        }

        override fun onHoldEnd(aborted: Boolean) {
            if (!holding) return
            holding = false
            // Let go before there is anything to transcribe, or interrupted by the system: carry on
            // as if it had been a tap.
            if (aborted || SystemClock.elapsedRealtime() - recordingStartedAt < MIN_HOLD_MS) return
            stopRecording()
        }

        override fun onThrownAway() {
            cancelRecording()
        }
    }

    private fun onMicClick() {
        when (state.value) {
            OverlayState.Idle, is OverlayState.Error, is OverlayState.Done -> startRecording()
            is OverlayState.Recording -> stopRecording()
            OverlayState.Processing -> Unit
        }
    }

    private fun startRecording() {
        if (recorder.isRecording) return
        resetJob?.cancel()
        if (!Permissions.hasMicrophone(this)) {
            showError("Microphone permission missing")
            return
        }
        try {
            recorder.start()
        } catch (e: AudioRecorderManager.RecorderException) {
            showError(e.message ?: "Microphone unavailable")
            return
        }
        recordingStartedAt = SystemClock.elapsedRealtime()
        levelSamples.clear()
        holding = false
        silence.value = 0f
        overlay?.sphereTouch?.reset()
        overlay?.performHaptic()
        state.value = OverlayState.Recording(recordingStartedAt)
        val meter = AdaptiveLevelMeter()
        val detector = SilenceDetector()
        levelJob = lifecycleScope.launch {
            while (isActive) {
                // One read per poll (it resets the peak); two scales from it:
                val amplitude = recorder.maxAmplitude()
                val lv = AudioLevel.absolute(amplitude) // fixed scale: loud-voice CAPS timeline
                level.value = meter.update(amplitude) // auto-gained: drives the animation
                // getMaxAmplitude() is the peak since the previous poll: stamp mid-interval.
                val t = SystemClock.elapsedRealtime() - recordingStartedAt - LEVEL_POLL_MS / 2
                levelSamples += LoudSpeech.Sample(t.coerceAtLeast(0), lv)
                if (checkSilence(detector, amplitude)) break
                delay(LEVEL_POLL_MS)
            }
        }
    }

    /**
     * After [SILENCE_MS] without a voice the recording confirms itself (not while a finger is on
     * it). If nothing was said at all there is nothing to transcribe, so it ends without a request.
     * Returns true when the recording is over.
     */
    private fun checkSilence(detector: SilenceDetector, amplitude: Int): Boolean {
        val now = SystemClock.elapsedRealtime()
        detector.update(amplitude, now)
        if (holding || overlay?.sphereTouch?.held == true) detector.touch(now)
        val silent = detector.silentFor(now)
        silence.value = ((silent - (SILENCE_MS - SILENCE_WARNING_MS)) / SILENCE_WARNING_MS.toFloat()).coerceIn(0f, 1f)
        if (silent < SILENCE_MS) return false
        if (detector.heardSpeech) {
            stopRecording()
        } else {
            cancelRecording()
            showError("No speech detected")
        }
        return true
    }

    private fun stopRecording() {
        if (!recorder.isRecording) return
        levelJob?.cancel()
        holding = false
        silence.value = 0f
        level.value = 0f
        overlay?.performHaptic()
        val file = recorder.stop()
        if (file == null) {
            showError("Recording too short")
            return
        }
        val samples = levelSamples.toList()
        val durationMs = SystemClock.elapsedRealtime() - recordingStartedAt
        state.value = OverlayState.Processing
        processingJob = lifecycleScope.launch { process(file, samples, durationMs) }
    }

    private fun cancelRecording() {
        // A late gesture must not reset a dictation that is already processing.
        if (state.value !is OverlayState.Recording) return
        levelJob?.cancel()
        holding = false
        silence.value = 0f
        level.value = 0f
        recorder.cancel()
        state.value = OverlayState.Idle
    }

    private suspend fun process(file: File, samples: List<LoudSpeech.Sample>, durationMs: Long) {
        val result = try {
            container.voicePipeline.process(file, samples)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.e(TAG, "Pipeline crashed", e)
            PipelineResult.Failure(StepFailure(PipelineResult.Stage.TRANSCRIPTION, "Groq", "?", ApiError.Unknown(e)))
        } finally {
            // Never keep audio around, whether the request succeeded, failed or was cancelled.
            withContext(NonCancellable + Dispatchers.IO) { file.delete() }
        }
        when (result) {
            is PipelineResult.Success -> {
                if (BuildConfig.DEBUG) Log.d(TAG, "raw=\"${result.rawTranscript}\" cleaned=\"${result.text}\"")
                if (state.value != OverlayState.Processing) return // delivered once per confirmation
                deliver(result)
                recordUsage(result.text, durationMs)
            }
            PipelineResult.NoSpeech -> showError("No speech detected")
            is PipelineResult.Failure -> showTransient(OverlayState.Error(result.failure.message), LONG_MESSAGE_MS)
        }
    }

    /** Injects into the focused field via the accessibility service, falling back to the clipboard. */
    private suspend fun deliver(result: PipelineResult.Success) {
        val outcome = TextInjectionAccessibilityService.instance?.insertText(result.text)
            ?: run {
                copyToClipboard(result.text)
                InjectionOutcome.COPIED
            }
        val action = when (outcome) {
            InjectionOutcome.INSERTED -> "Inserted"
            InjectionOutcome.PASTED -> "Pasted"
            InjectionOutcome.COPIED -> "Copied to clipboard"
        }
        val cleanupFailure = result.cleanupFailure
        when {
            // Only warn when cleanup actually failed; the raw transcript was still delivered.
            cleanupFailure != null ->
                showTransient(OverlayState.Error("$action raw text. ${cleanupFailure.message}"), LONG_MESSAGE_MS)
            result.switchedModel != null ->
                showTransient(OverlayState.Done("$action. Cleanup model switched to ${result.switchedModel}"), LONG_MESSAGE_MS)
            else -> showTransient(OverlayState.Done(action), DONE_DISPLAY_MS)
        }
    }

    /** Local usage stats: one completed session (cancelled recordings never get here). */
    private fun recordUsage(text: String, durationMs: Long) {
        val words = UsageFormat.countWords(text)
        val seconds = (durationMs + 500) / 1000
        container.applicationScope.launch { container.usageStore.recordSession(words, seconds) }
    }

    private fun showError(message: String) = showTransient(OverlayState.Error(message), ERROR_DISPLAY_MS)

    private fun showTransient(newState: OverlayState, durationMs: Long) {
        resetJob?.cancel()
        state.value = newState
        resetJob = lifecycleScope.launch {
            delay(durationMs)
            state.value = OverlayState.Idle
        }
    }

    private fun dismissMessage() {
        resetJob?.cancel()
        state.value = OverlayState.Idle
    }

    // --- Foreground notification ---

    private fun enterForeground(): Boolean = try {
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
        } else {
            0
        }
        ServiceCompat.startForeground(this, NOTIFICATION_ID, buildNotification(), type)
        true
    } catch (e: Exception) {
        // SecurityException if RECORD_AUDIO isn't granted, or
        // ForegroundServiceStartNotAllowedException if started from the background.
        Log.e(TAG, "startForeground failed", e)
        false
    }

    private fun createNotificationChannel() {
        val channel = NotificationChannel(
            CHANNEL_ID,
            getString(R.string.overlay_notification_channel),
            NotificationManager.IMPORTANCE_LOW,
        ).apply { setShowBadge(false) }
        getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    private fun buildNotification(): Notification {
        val openApp = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val stop = PendingIntent.getService(
            this,
            1,
            Intent(this, OverlayForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_IMMUTABLE,
        )
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification_mic)
            .setContentTitle(getString(R.string.app_name))
            .setContentText(getString(R.string.overlay_notification_text))
            .setOngoing(true)
            .setSilent(true)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentIntent(openApp)
            .addAction(0, "Hide mic button", stop)
            .build()
    }

    companion object {
        private const val TAG = "OverlayService"
        private const val BACKDROP_LINGER_MS = 700L
        private const val CHANNEL_ID = "overlay"
        private const val NOTIFICATION_ID = 1
        private const val ACTION_STOP = "com.example.voiceflow.action.STOP_OVERLAY"
        private const val LEVEL_POLL_MS = 30L
        private const val SILENCE_MS = 5_000L

        /** The rim closes during this last part of the silence. */
        private const val SILENCE_WARNING_MS = 2_500L

        /** A hold shorter than this (the recorder's minimum) becomes tap-to-record. */
        private const val MIN_HOLD_MS = 550L
        private const val ERROR_DISPLAY_MS = 3_000L
        private const val LONG_MESSAGE_MS = 5_000L
        private const val DONE_DISPLAY_MS = 1_500L

        private val _running = MutableStateFlow(false)
        val running: StateFlow<Boolean> = _running.asStateFlow()

        /** Call from a foreground Activity only (see class docs). */
        fun start(context: Context) {
            ContextCompat.startForegroundService(context, Intent(context, OverlayForegroundService::class.java))
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, OverlayForegroundService::class.java))
        }
    }
}
