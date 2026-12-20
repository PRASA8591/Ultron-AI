package com.example.wakeword

import android.Manifest
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.core.OrbState
import com.example.core.UltronRuntimeBus
import com.example.voice.AudioSessionManager
import com.example.voice.MicOwner
import com.example.voice.UltronVoiceSystem

/**
 * Local, privacy-first Stage A wake-word detector.
 *
 * Guarantees:
 * - Coordinates with [AudioSessionManager] so only ONE mic owner exists at a time.
 * - Automatically pauses while ULTRON TTS is speaking (prevents self-recognition loops)
 *   and resumes 400ms after speech finishes.
 * - Yields cleanly whenever Stage B command recognition holds [MicOwner.COMMAND].
 * - Handles ERROR_SERVER_DISCONNECTED (11) with full destroy-recreate + exponential backoff.
 * - Never emits the wake phrase itself as a command; emits only trailing text after the trigger.
 */
class WakeWordEngine(
    private val context: Context,
    private val onWakeDetected: (trailingCommand: String) -> Unit,
    private val onErrorSi: (String) -> Unit,
    private val audioSession: AudioSessionManager = UltronVoiceSystem.get(context).audioSession,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var active = false
    private var paused = false
    private var pausedForTts = false
    private var wakePhrase = "hey ultron"
    private var disconnectBackoffCount = 0
    private var lastDestroyMs = 0L

    private val restartRunnable = Runnable {
        if (active && !paused && !pausedForTts) startSession()
    }

    init {
        audioSession.registerTtsCallbacks(
            onStart = {
                pausedForTts = true
                mainHandler.removeCallbacks(restartRunnable)
                mainHandler.post {
                    destroyRecognizer()
                    audioSession.releaseMic(MicOwner.WAKE_WORD)
                }
            },
            onFinish = {
                pausedForTts = false
                if (active && !paused) {
                    mainHandler.removeCallbacks(restartRunnable)
                    mainHandler.postDelayed(restartRunnable, TTS_RESUME_DELAY_MS)
                }
            },
        )
    }

    fun updateWakePhrase(phrase: String) {
        wakePhrase = phrase.trim().lowercase().ifBlank { "hey ultron" }
    }

    fun start(phrase: String) {
        updateWakePhrase(phrase)
        if (!hasMicPermission()) {
            onErrorSi("Wake-Word සඳහා මයික්‍රොෆෝන අවසරය අවශ්‍යයි.")
            return
        }
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onErrorSi("මෙම උපාංගයේ Local Speech Recognition සේවාව නොමැත.")
            return
        }
        active = true
        paused = false
        pausedForTts = audioSession.isTtsPlaying.value
        disconnectBackoffCount = 0
        if (!pausedForTts) {
            mainHandler.removeCallbacks(restartRunnable)
            mainHandler.postDelayed(restartRunnable, computeCooldownDelayMs())
        }
    }

    fun setPaused(pause: Boolean) {
        paused = pause
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.post {
            if (pause) {
                destroyRecognizer()
                audioSession.releaseMic(MicOwner.WAKE_WORD)
            } else if (active && !pausedForTts) {
                mainHandler.postDelayed(restartRunnable, computeCooldownDelayMs())
            }
        }
    }

    fun stop() {
        active = false
        paused = false
        pausedForTts = false
        disconnectBackoffCount = 0
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.post {
            destroyRecognizer()
            audioSession.releaseMic(MicOwner.WAKE_WORD)
        }
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun computeCooldownDelayMs(): Long {
        val elapsed = System.currentTimeMillis() - lastDestroyMs
        return if (elapsed < MIN_REBIND_COOLDOWN_MS) (MIN_REBIND_COOLDOWN_MS - elapsed) else 0L
    }

    private fun startSession() {
        if (!active || paused || pausedForTts) return
        if (audioSession.isTtsPlaying.value || audioSession.isInPhoneCall()) {
            scheduleRestart(1500L)
            return
        }
        // Yield cleanly if Stage B command recognition currently owns the mic
        if (!audioSession.tryAcquireMic(MicOwner.WAKE_WORD)) {
            scheduleRestart(1200L)
            return
        }

        try {
            destroyRecognizer()
            val instance = createBestRecognizer()
            recognizer = instance

            instance.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    disconnectBackoffCount = 0
                }

                override fun onBeginningOfSpeech() {}

                override fun onRmsChanged(rmsdB: Float) {
                    if (audioSession.micOwner.value == MicOwner.WAKE_WORD) {
                        UltronRuntimeBus.audioLevel.value = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    }
                }

                override fun onBufferReceived(buffer: ByteArray?) {}
                override fun onEndOfSpeech() {}

                override fun onError(error: Int) {
                    UltronRuntimeBus.audioLevel.value = 0f
                    destroyRecognizer()
                    audioSession.releaseMic(MicOwner.WAKE_WORD)

                    val delayMs = when (error) {
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                            active = false
                            onErrorSi("මයික්‍රොෆෝන අවසරය ඉවත් කර ඇත.")
                            return
                        }
                        SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> {
                            disconnectBackoffCount = (disconnectBackoffCount + 1).coerceAtMost(4)
                            val backoff = (1200L * (1L shl (disconnectBackoffCount - 1))).coerceAtMost(MAX_DISCONNECT_BACKOFF_MS)
                            UltronRuntimeBus.lastRecognitionError.value = "WAKE_ERROR_SERVER_DISCONNECTED (11)"
                            UltronRuntimeBus.orbState.value = OrbState.RECOVERING
                            Log.w(TAG, "Wake-word server disconnected (11); backoff ${backoff}ms")
                            backoff
                        }
                        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 2500L
                        SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> 4000L
                        else -> 950L
                    }
                    scheduleRestart(delayMs)
                }

                override fun onResults(results: Bundle?) {
                    UltronRuntimeBus.audioLevel.value = 0f
                    val candidates = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    val triggered = handleCandidates(candidates)
                    destroyRecognizer()
                    audioSession.releaseMic(MicOwner.WAKE_WORD)
                    if (!triggered) {
                        scheduleRestart(700L)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    val candidates = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        .orEmpty()
                    handleCandidates(candidates)
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            }
            instance.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start local wake word session", e)
            destroyRecognizer()
            audioSession.releaseMic(MicOwner.WAKE_WORD)
            scheduleRestart(2200L)
        }
    }

    private fun scheduleRestart(delayMs: Long) {
        if (!active || paused || pausedForTts) return
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.postDelayed(restartRunnable, delayMs)
    }

    private fun handleCandidates(candidates: List<String>): Boolean {
        val extraction = extractTrailingCommand(candidates, wakePhrase) ?: return false
        Log.i(TAG, "Wake trigger detected; trailing='$extraction'")
        mainHandler.removeCallbacks(restartRunnable)
        destroyRecognizer()
        audioSession.releaseMic(MicOwner.WAKE_WORD)
        onWakeDetected(extraction)
        // Allow Stage B command flow to run before resuming wake listening
        scheduleRestart(POST_WAKE_RESUME_MS)
        return true
    }

    private fun createBestRecognizer(): SpeechRecognizer {
        return try {
            val defaultService = Settings.Secure.getString(context.contentResolver, "voice_recognition_service")
            val component = defaultService?.let { ComponentName.unflattenFromString(it) }
            if (component != null) {
                SpeechRecognizer.createSpeechRecognizer(context, component)
            } else {
                SpeechRecognizer.createSpeechRecognizer(context)
            }
        } catch (_: Exception) {
            SpeechRecognizer.createSpeechRecognizer(context)
        }
    }

    private fun destroyRecognizer() {
        val current = recognizer
        recognizer = null
        if (current != null) {
            runCatching { current.cancel() }
            runCatching { current.destroy() }
            lastDestroyMs = System.currentTimeMillis()
        }
    }

    companion object {
        private const val TAG = "WakeWordEngine"
        private const val MIN_REBIND_COOLDOWN_MS = 350L
        private const val TTS_RESUME_DELAY_MS = 400L
        private const val POST_WAKE_RESUME_MS = 4500L
        private const val MAX_DISCONNECT_BACKOFF_MS = 10_000L

        /**
         * Stage A extraction: returns null if no wake trigger was heard.
         * Returns "" if ONLY the wake phrase was spoken (so caller prompts "මම සූදානම්." and starts Stage B).
         * Returns the trailing command text if spoken in the same utterance (e.g., "Hey ULTRON open YouTube").
         */
        internal fun extractTrailingCommand(candidates: List<String>, configuredPhrase: String): String? {
            val triggers = listOf(
                configuredPhrase.trim().lowercase(),
                "hey ultron",
                "ok ultron",
                "altron",
                "ultron",
                "හේ අල්ට්‍රොන්",
                "අල්ට්‍රොන්",
            ).filter { it.isNotBlank() }.distinct().sortedByDescending { it.length }

            for (phrase in candidates) {
                val clean = phrase.trim()
                val lower = clean.lowercase()
                val matched = triggers.firstOrNull { lower.contains(it) } ?: continue
                val idx = lower.indexOf(matched)
                val trailing = clean.substring(idx + matched.length)
                    .trimStart(',', '.', '!', '?', ' ', '-', ':')
                    .trim()
                return trailing
            }
            return null
        }
    }
}
