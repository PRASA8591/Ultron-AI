package com.example.voice

import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.provider.Settings
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.util.Log
import com.example.core.OrbState
import com.example.core.PreferredLanguage
import com.example.core.RecognitionCandidate
import com.example.core.UltronRuntimeBus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Centralized lifecycle-safe Android SpeechRecognizer manager.
 *
 * Specifically solves ERROR_SERVER_DISCONNECTED (11) by:
 * 1. Enforcing a single microphone session via AudioSessionManager.
 * 2. Destroying the dead SpeechRecognizer completely and recreating after a debounce delay.
 * 3. Using controlled exponential backoff retries (max 3) instead of instant restart loops.
 * 4. Keeping partial results strictly separate from final command execution.
 */
class SpeechRecognitionManager(
    private val context: Context,
    private val audioSession: AudioSessionManager,
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val normalizer = SpeechNormalizer()

    private var speechRecognizer: SpeechRecognizer? = null
    private var lastDestroyMs = 0L

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isRecovering = MutableStateFlow(false)
    val isRecovering: StateFlow<Boolean> = _isRecovering.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _lastError = MutableStateFlow("None")
    val lastError: StateFlow<String> = _lastError.asStateFlow()

    private val _lastSuccess = MutableStateFlow("None")
    val lastSuccess: StateFlow<String> = _lastSuccess.asStateFlow()

    private val _retryCount = MutableStateFlow(0)
    val retryCount: StateFlow<Int> = _retryCount.asStateFlow()

    private val _providerName = MutableStateFlow(resolveProviderLabel())
    val providerName: StateFlow<String> = _providerName.asStateFlow()

    private var activeCallback: ((RecognitionCandidate) -> Unit)? = null
    private var activeErrorCallback: ((String) -> Unit)? = null
    private var preferredLanguage: PreferredLanguage = PreferredLanguage.SINHALA
    private var englishLocaleTag: String = "en-GB"
    private var autoLanguageDetect: Boolean = true
    private var maxRetries: Int = 2
    private var customVocabulary: String = ""

    private var currentAttempt = 0
    private var activeLocaleOverride: String? = null
    private var pendingStartRunnable: Runnable? = null
    private var sessionActive = false

    fun updateConfig(
        language: PreferredLanguage,
        englishLocale: String,
        autoLang: Boolean,
        retries: Int,
        customVocab: String,
    ) {
        preferredLanguage = language
        englishLocaleTag = englishLocale.ifBlank { "en-GB" }
        autoLanguageDetect = autoLang
        maxRetries = retries.coerceIn(0, 3)
        customVocabulary = customVocab
    }

    fun isAvailable(): Boolean = SpeechRecognizer.isRecognitionAvailable(context)

    fun startListening(
        onCandidate: (RecognitionCandidate) -> Unit,
        onErrorSi: (String) -> Unit,
    ) {
        if (!isAvailable()) {
            val msg = "මෙම උපාංගයේ හඬ හඳුනාගැනීමේ (Speech Recognition) සේවාව නොමැත."
            recordError("SERVICE_UNAVAILABLE")
            onErrorSi(msg)
            return
        }
        if (audioSession.isInPhoneCall()) {
            val msg = "දුරකථන ඇමතුමක් අතරතුර මයික්‍රොෆෝනය භාවිතා කළ නොහැක."
            recordError("IN_PHONE_CALL")
            onErrorSi(msg)
            return
        }

        mainHandler.post {
            cancelScheduledRetry()
            activeCallback = onCandidate
            activeErrorCallback = onErrorSi
            currentAttempt = 0
            activeLocaleOverride = null
            _retryCount.value = 0
            UltronRuntimeBus.retryCount.value = 0
            sessionActive = true
            scheduleStartInternal(delayMs = computeCooldownDelayMs())
        }
    }

    fun stopListening() {
        mainHandler.post {
            sessionActive = false
            cancelScheduledRetry()
            _isListening.value = false
            _isRecovering.value = false
            _rmsLevel.value = 0f
            try {
                speechRecognizer?.stopListening()
            } catch (_: Exception) {
            }
            audioSession.releaseMic(MicOwner.COMMAND)
        }
    }

    fun cancel() {
        mainHandler.post {
            sessionActive = false
            cancelScheduledRetry()
            _isListening.value = false
            _isRecovering.value = false
            _rmsLevel.value = 0f
            destroyRecognizerSafely()
            audioSession.releaseMic(MicOwner.COMMAND)
        }
    }

    fun destroy() {
        cancel()
        mainHandler.removeCallbacksAndMessages(null)
    }

    private fun computeCooldownDelayMs(): Long {
        val elapsed = System.currentTimeMillis() - lastDestroyMs
        return if (elapsed < MIN_REBIND_COOLDOWN_MS) (MIN_REBIND_COOLDOWN_MS - elapsed) else 0L
    }

    private fun scheduleStartInternal(delayMs: Long) {
        cancelScheduledRetry()
        val task = Runnable { startSessionNow() }
        pendingStartRunnable = task
        if (delayMs > 0L) {
            mainHandler.postDelayed(task, delayMs)
        } else {
            task.run()
        }
    }

    private fun startSessionNow() {
        if (!sessionActive) return
        if (!audioSession.tryAcquireMic(MicOwner.COMMAND)) {
            val errMsg = "වෙනත් හඬ සේවාවක් ක්‍රියාත්මක වෙමින් පවතී. මොහොතකින් නැවත උත්සාහ කරන්න."
            sessionActive = false
            recordError("MIC_BUSY_OR_TTS_PLAYING")
            activeErrorCallback?.invoke(errMsg)
            return
        }

        val langTag = activeLocaleOverride ?: when (preferredLanguage) {
            PreferredLanguage.ENGLISH -> englishLocaleTag
            PreferredLanguage.SINHALA, PreferredLanguage.MIXED -> "si-LK"
        }

        try {
            destroyRecognizerSafely()
            val recognizer = createBestRecognizer()
            speechRecognizer = recognizer

            recognizer.setRecognitionListener(object : RecognitionListener {
                override fun onReadyForSpeech(params: Bundle?) {
                    _isListening.value = true
                    _isRecovering.value = false
                    _partialText.value = ""
                    UltronRuntimeBus.orbState.value = OrbState.LISTENING
                    UltronRuntimeBus.lastStatusText.value = "සවන් දෙනවා ($langTag)..."
                }

                override fun onBeginningOfSpeech() {
                    _isListening.value = true
                }

                override fun onRmsChanged(rmsdB: Float) {
                    val norm = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    _rmsLevel.value = norm
                    UltronRuntimeBus.audioLevel.value = norm
                }

                override fun onBufferReceived(buffer: ByteArray?) {}

                override fun onEndOfSpeech() {
                    _isListening.value = false
                    _rmsLevel.value = 0f
                    UltronRuntimeBus.audioLevel.value = 0f
                }

                override fun onError(error: Int) {
                    _isListening.value = false
                    _rmsLevel.value = 0f
                    UltronRuntimeBus.audioLevel.value = 0f
                    handleError(error, langTag)
                }

                override fun onResults(results: Bundle?) {
                    _isListening.value = false
                    _isRecovering.value = false
                    _rmsLevel.value = 0f
                    UltronRuntimeBus.audioLevel.value = 0f
                    destroyRecognizerSafely()
                    audioSession.releaseMic(MicOwner.COMMAND)
                    sessionActive = false

                    val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
                    val scores = results?.getFloatArray(SpeechRecognizer.CONFIDENCE_SCORES)
                    val candidate = normalizer.normalize(
                        rawMatches = matches,
                        confidenceScores = scores,
                        customVocabularyCsv = customVocabulary,
                        usedLocale = langTag,
                    )
                    _partialText.value = candidate.normalizedText

                    if (candidate.normalizedText.isNotEmpty()) {
                        val stamp = "${candidate.normalizedText} ($langTag)"
                        _lastSuccess.value = stamp
                        UltronRuntimeBus.lastRecognitionSuccess.value = stamp
                        currentAttempt = 0
                        _retryCount.value = 0
                        UltronRuntimeBus.retryCount.value = 0
                        activeCallback?.invoke(candidate)
                    } else if (shouldRetry(SpeechRecognizer.ERROR_NO_MATCH)) {
                        triggerRecoveryRetry(
                            reason = "EMPTY_RESULT",
                            switchLanguage = autoLanguageDetect,
                            currentLang = langTag,
                            baseDelayMs = 450L,
                        )
                    } else {
                        val msg = "කිසිම හඬක් හඳුනාගත නොහැකි වුණා. නැවත පැහැදිලිව කතා කරන්න."
                        recordError("EMPTY_RESULT")
                        activeErrorCallback?.invoke(msg)
                    }
                }

                override fun onPartialResults(partialResults: Bundle?) {
                    // Partial results are strictly for UI preview — NEVER executed as commands.
                    val partial = partialResults
                        ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        ?.firstOrNull()
                        .orEmpty()
                    if (partial.isNotBlank()) _partialText.value = partial
                }

                override fun onEvent(eventType: Int, params: Bundle?) {}
            })

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2200L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1400L)
                if (autoLanguageDetect) {
                    putExtra(RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE, false)
                }
            }
            recognizer.startListening(intent)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start recognition session", e)
            destroyRecognizerSafely()
            audioSession.releaseMic(MicOwner.COMMAND)
            if (shouldRetry(SpeechRecognizer.ERROR_SERVER_DISCONNECTED)) {
                triggerRecoveryRetry("START_EXCEPTION:${e.javaClass.simpleName}", false, langTag, 900L)
            } else {
                sessionActive = false
                val msg = "මයික්‍රොෆෝනය ආරම්භ කිරීමට නොහැකි වුණා. අවසරය පරීක්ෂා කරන්න."
                recordError("START_EXCEPTION:${e.message}")
                activeErrorCallback?.invoke(msg)
            }
        }
    }

    private fun handleError(error: Int, langTag: String) {
        val errorLabel = errorName(error)
        recordError("$errorLabel ($error)")
        destroyRecognizerSafely()
        audioSession.releaseMic(MicOwner.COMMAND)

        if (!sessionActive) return

        val retryAllowed = when (error) {
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> true // Error 11 — must destroy & recreate with backoff
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> true     // Error 8
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> true   // Error 10
            SpeechRecognizer.ERROR_NO_MATCH -> true            // Error 7
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> true      // Error 6
            else -> false
        }

        if (retryAllowed && shouldRetry(error)) {
            val baseDelay = when (error) {
                SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> 850L
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> 1100L
                SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> 1600L
                else -> 450L
            }
            val switchLang = autoLanguageDetect &&
                (error == SpeechRecognizer.ERROR_NO_MATCH || error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT)
            triggerRecoveryRetry(
                reason = "$errorLabel ($error)",
                switchLanguage = switchLang,
                currentLang = langTag,
                baseDelayMs = baseDelay,
            )
            return
        }

        sessionActive = false
        _isRecovering.value = false
        activeErrorCallback?.invoke(mapSpeechErrorSi(error))
    }

    private fun shouldRetry(error: Int): Boolean {
        val effectiveMax = if (error == SpeechRecognizer.ERROR_SERVER_DISCONNECTED) {
            maxOf(maxRetries, 2).coerceAtMost(MAX_ABSOLUTE_RETRIES)
        } else {
            maxRetries.coerceAtMost(MAX_ABSOLUTE_RETRIES)
        }
        return currentAttempt < effectiveMax
    }

    private fun triggerRecoveryRetry(
        reason: String,
        switchLanguage: Boolean,
        currentLang: String,
        baseDelayMs: Long,
    ) {
        currentAttempt++
        _retryCount.value = currentAttempt
        UltronRuntimeBus.retryCount.value = currentAttempt
        _isRecovering.value = true

        if (switchLanguage) {
            activeLocaleOverride = if (currentLang.startsWith("si")) englishLocaleTag else "si-LK"
        }

        val backoffMs = computeExponentialBackoffMs(baseDelayMs, currentAttempt)
        Log.w(TAG, "Recovering from $reason; attempt $currentAttempt in ${backoffMs}ms")
        UltronRuntimeBus.orbState.value = OrbState.RECOVERING
        UltronRuntimeBus.lastStatusText.value = "හඬ සේවාව නැවත සම්බන්ධ කරමින්... ($currentAttempt)"
        sessionActive = true
        scheduleStartInternal(backoffMs)
    }

    private fun createBestRecognizer(): SpeechRecognizer {
        return try {
            val defaultService = Settings.Secure.getString(context.contentResolver, "voice_recognition_service")
            val component = defaultService?.let { ComponentName.unflattenFromString(it) }
            if (component != null) {
                _providerName.value = component.packageName
                SpeechRecognizer.createSpeechRecognizer(context, component)
            } else {
                _providerName.value = resolveProviderLabel()
                SpeechRecognizer.createSpeechRecognizer(context)
            }
        } catch (_: Exception) {
            _providerName.value = resolveProviderLabel()
            SpeechRecognizer.createSpeechRecognizer(context)
        }
    }

    private fun resolveProviderLabel(): String {
        return try {
            val raw = Settings.Secure.getString(context.contentResolver, "voice_recognition_service")
            raw?.substringBefore("/")?.takeIf { it.isNotBlank() } ?: "System Default"
        } catch (_: Exception) {
            "System Default"
        }
    }

    private fun destroyRecognizerSafely() {
        val current = speechRecognizer
        speechRecognizer = null
        if (current != null) {
            runCatching { current.cancel() }
            runCatching { current.destroy() }
            lastDestroyMs = System.currentTimeMillis()
        }
    }

    private fun cancelScheduledRetry() {
        pendingStartRunnable?.let { mainHandler.removeCallbacks(it) }
        pendingStartRunnable = null
    }

    private fun recordError(text: String) {
        _lastError.value = text
        UltronRuntimeBus.lastRecognitionError.value = text
    }

    companion object {
        private const val TAG = "SpeechRecognitionMgr"
        private const val MIN_REBIND_COOLDOWN_MS = 350L
        const val MAX_ABSOLUTE_RETRIES = 3

        internal fun computeExponentialBackoffMs(baseDelayMs: Long, attempt: Int): Long {
            val safeAttempt = attempt.coerceIn(1, MAX_ABSOLUTE_RETRIES)
            val multiplier = 1L shl (safeAttempt - 1) // 1x, 2x, 4x
            return (baseDelayMs * multiplier).coerceAtMost(6000L)
        }

        internal fun errorName(error: Int): String = when (error) {
            SpeechRecognizer.ERROR_AUDIO -> "ERROR_AUDIO"
            SpeechRecognizer.ERROR_CLIENT -> "ERROR_CLIENT"
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "ERROR_INSUFFICIENT_PERMISSIONS"
            SpeechRecognizer.ERROR_NETWORK -> "ERROR_NETWORK"
            SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "ERROR_NETWORK_TIMEOUT"
            SpeechRecognizer.ERROR_NO_MATCH -> "ERROR_NO_MATCH"
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "ERROR_RECOGNIZER_BUSY"
            SpeechRecognizer.ERROR_SERVER -> "ERROR_SERVER"
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "ERROR_SPEECH_TIMEOUT"
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "ERROR_TOO_MANY_REQUESTS"
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED -> "ERROR_SERVER_DISCONNECTED"
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED -> "ERROR_LANGUAGE_NOT_SUPPORTED"
            SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE -> "ERROR_LANGUAGE_UNAVAILABLE"
            else -> "ERROR_UNKNOWN"
        }

        internal fun mapSpeechErrorSi(error: Int): String = when (error) {
            SpeechRecognizer.ERROR_AUDIO -> "ශබ්ද පටිගත කිරීමේ දෝෂයක්. මයික්‍රොෆෝනය පරීක්ෂා කරන්න."
            SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "මයික්‍රොෆෝන අවසරය ලබා දී නැත."
            SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
                "හඬ හඳුනාගැනීමට අන්තර්ජාල සම්බන්ධතාවය අවශ්‍යයි."
            SpeechRecognizer.ERROR_NO_MATCH -> "හඬ පැහැදිලිව හඳුනාගත නොහැකි වුණා. නැවත පැහැදිලිව කතා කරන්න."
            SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "හඬ සේවාව කාර්යබහුලයි. මොහොතකින් නැවත උත්සාහ කරන්න."
            SpeechRecognizer.ERROR_TOO_MANY_REQUESTS -> "හඬ ඉල්ලීම් වැඩි වුණා. තත්පර කිහිපයකින් නැවත උත්සාහ කරන්න."
            SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "හඬක් ඇසුනේ නැත. නැවත මයික් බොත්තම ඔබන්න."
            SpeechRecognizer.ERROR_SERVER_DISCONNECTED ->
                "හඬ සේවා සම්බන්ධතාවය විසන්ධි වුණා (Error 11). කරුණාකර Google App යාවත්කාලීන කර නැවත උත්සාහ කරන්න."
            SpeechRecognizer.ERROR_LANGUAGE_NOT_SUPPORTED, SpeechRecognizer.ERROR_LANGUAGE_UNAVAILABLE ->
                "තෝරාගත් භාෂාව මෙම උපාංගයේ හඬ සේවාවෙන් ලබාගත නොහැක."
            else -> "හඬ හඳුනාගැනීමේ දෝෂයක් ($error). නැවත උත්සාහ කරන්න."
        }
    }
}
