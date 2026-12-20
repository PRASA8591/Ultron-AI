package com.example.wakeword

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.core.UltronRuntimeBus

/**
 * Local, privacy-first wake-word detector.
 * Processes speech locally via Android SpeechRecognizer without streaming audio to Gemini.
 * Note: Continuous background recognition reliability varies across Android OEMs and versions.
 */
class WakeWordEngine(
    private val context: Context,
    private val onWakeDetected: (trailingCommand: String) -> Unit,
    private val onErrorSi: (String) -> Unit,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private var recognizer: SpeechRecognizer? = null
    private var active = false
    private var paused = false
    private var wakePhrase = "hey ultron"

    private val restartRunnable = Runnable {
        if (active && !paused) startSession()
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
        UltronRuntimeBus.micListening.value = true
        mainHandler.post { startSession() }
    }

    fun setPaused(pause: Boolean) {
        paused = pause
        UltronRuntimeBus.micListening.value = active && !paused
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.post {
            if (pause) destroyRecognizer()
            else if (active) startSession()
        }
    }

    fun stop() {
        active = false
        paused = false
        UltronRuntimeBus.micListening.value = false
        mainHandler.removeCallbacks(restartRunnable)
        mainHandler.post { destroyRecognizer() }
    }

    private fun hasMicPermission(): Boolean =
        ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED

    private fun startSession() {
        if (!active || paused) return
        try {
            destroyRecognizer()
            recognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {}
                    override fun onBeginningOfSpeech() {}
                    override fun onRmsChanged(rmsdB: Float) {
                        UltronRuntimeBus.audioLevel.value = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    }
                    override fun onBufferReceived(buffer: ByteArray?) {}
                    override fun onEndOfSpeech() {}
                    override fun onError(error: Int) {
                        UltronRuntimeBus.audioLevel.value = 0f
                        val delayMs = when (error) {
                            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                                active = false
                                UltronRuntimeBus.micListening.value = false
                                onErrorSi("මයික්‍රොෆෝන අවසරය ඉවත් කර ඇත.")
                                return
                            }
                            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 2200L
                            else -> 900L
                        }
                        if (active && !paused) {
                            mainHandler.postDelayed(restartRunnable, delayMs)
                        }
                    }

                    override fun onResults(results: Bundle?) {
                        UltronRuntimeBus.audioLevel.value = 0f
                        val candidates = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                        handleCandidates(candidates)
                        if (active && !paused) {
                            mainHandler.postDelayed(restartRunnable, 600L)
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
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_PREFER_OFFLINE, true)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            }
            recognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.e("WakeWordEngine", "Failed to start local wake word session", e)
            if (active && !paused) {
                mainHandler.postDelayed(restartRunnable, 2000L)
            }
        }
    }

    private fun handleCandidates(candidates: List<String>) {
        val triggers = listOf(wakePhrase, "hey ultron", "ultron", "අල්ට්‍රොන්", "හේ අල්ට්‍රොන්").distinct()
        for (phrase in candidates) {
            val lower = phrase.lowercase()
            val matched = triggers.firstOrNull { lower.contains(it) }
            if (matched != null) {
                val trailing = phrase.substringAfter(matched, "").trim()
                onWakeDetected(trailing)
                destroyRecognizer()
                return
            }
        }
    }

    private fun destroyRecognizer() {
        try {
            recognizer?.cancel()
            recognizer?.destroy()
        } catch (_: Exception) {
        }
        recognizer = null
    }
}
