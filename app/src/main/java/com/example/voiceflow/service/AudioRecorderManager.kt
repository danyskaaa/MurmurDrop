package com.example.voiceflow.service

import android.content.Context
import android.media.MediaRecorder
import android.os.Build
import android.os.SystemClock
import android.util.Log
import java.io.File

/**
 * Records mono AAC (.m4a) into cacheDir. Not thread-safe: call from the main thread.
 *
 * 16 kHz mono matches what Whisper resamples to anyway, and 32 kbps AAC keeps
 * uploads small (~4 KB/s, far below Groq's 25 MB file limit).
 */
class AudioRecorderManager(private val context: Context) {

    class RecorderException(message: String, cause: Throwable? = null) : Exception(message, cause)

    private var recorder: MediaRecorder? = null
    private var outputFile: File? = null
    private var startedAt = 0L

    /** Invoked on the main thread when [MAX_DURATION_MS] is hit; the caller should call [stop]. */
    var onMaxDurationReached: (() -> Unit)? = null

    val isRecording: Boolean get() = recorder != null

    @Throws(RecorderException::class)
    fun start() {
        check(recorder == null) { "Already recording" }
        val file = File(context.cacheDir, "$FILE_PREFIX${System.currentTimeMillis()}.m4a")
        val r = newMediaRecorder()
        try {
            r.setAudioSource(MediaRecorder.AudioSource.MIC)
            r.setOutputFormat(MediaRecorder.OutputFormat.MPEG_4)
            r.setAudioEncoder(MediaRecorder.AudioEncoder.AAC)
            r.setAudioChannels(1)
            r.setAudioSamplingRate(SAMPLE_RATE)
            r.setAudioEncodingBitRate(BIT_RATE)
            r.setMaxDuration(MAX_DURATION_MS)
            r.setOnInfoListener { _, what, _ ->
                if (what == MediaRecorder.MEDIA_RECORDER_INFO_MAX_DURATION_REACHED) onMaxDurationReached?.invoke()
            }
            r.setOutputFile(file.absolutePath)
            r.prepare()
            r.start()
        } catch (e: Exception) {
            r.release()
            file.delete()
            Log.w(TAG, "Failed to start recording", e)
            throw RecorderException(
                if (e is SecurityException) "Microphone permission missing" else "Microphone is busy or unavailable",
                e,
            )
        }
        recorder = r
        outputFile = file
        startedAt = SystemClock.elapsedRealtime()
    }

    /**
     * Finishes the recording. Returns the audio file, or null if it was too short / empty
     * (in which case the file is already deleted). The caller owns and must delete the file.
     */
    fun stop(): File? {
        val r = recorder ?: return null
        val file = outputFile
        val duration = SystemClock.elapsedRealtime() - startedAt
        recorder = null
        outputFile = null

        // MediaRecorder.stop() throws if no valid audio frames were captured.
        val stopped = try {
            r.stop()
            true
        } catch (e: RuntimeException) {
            Log.w(TAG, "stop() failed, discarding recording", e)
            false
        } finally {
            r.release()
        }

        if (!stopped || file == null || duration < MIN_DURATION_MS || file.length() == 0L) {
            file?.delete()
            return null
        }
        return file
    }

    /** Aborts the recording and deletes the file. */
    fun cancel() {
        val r = recorder ?: return
        recorder = null
        runCatching { r.stop() }
        r.release()
        outputFile?.delete()
        outputFile = null
    }

    /**
     * Peak amplitude (0..32767) since the previous call; 0 when not recording. Read it once per
     * poll and derive every level from that value: each call resets the peak.
     */
    fun maxAmplitude(): Int = try {
        recorder?.maxAmplitude ?: 0
    } catch (_: IllegalStateException) {
        0
    }

    /** Removes recordings left behind by a crash or process death. Call when idle. */
    fun deleteStaleRecordings() {
        context.cacheDir
            .listFiles { f -> f.name.startsWith(FILE_PREFIX) && f != outputFile }
            ?.forEach { it.delete() }
    }

    @Suppress("DEPRECATION")
    private fun newMediaRecorder(): MediaRecorder =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) MediaRecorder(context) else MediaRecorder()

    private companion object {
        const val TAG = "AudioRecorder"
        const val FILE_PREFIX = "dictation_"
        const val SAMPLE_RATE = 16_000
        const val BIT_RATE = 32_000
        const val MIN_DURATION_MS = 500L
        const val MAX_DURATION_MS = 10 * 60 * 1000
    }
}
