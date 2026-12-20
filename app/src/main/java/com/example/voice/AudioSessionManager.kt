package com.example.voice

import android.content.Context
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Build
import android.util.Log
import com.example.core.UltronRuntimeBus
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class MicOwner {
    NONE,
    WAKE_WORD,
    COMMAND,
}

/**
 * Centralized microphone & audio session manager.
 *
 * Guarantees:
 * - Only ONE SpeechRecognizer owner holds the mic at a time (prevents Error 8 & Error 11 collisions).
 * - ULTRON never listens while its own TTS is speaking (prevents self-recognition loops).
 * - Proper Android AudioFocus acquisition/release and telephony call checks.
 */
class AudioSessionManager(private val context: Context) {

    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private var focusRequest: AudioFocusRequest? = null

    private val _micOwner = MutableStateFlow(MicOwner.NONE)
    val micOwner: StateFlow<MicOwner> = _micOwner.asStateFlow()

    private val _isTtsPlaying = MutableStateFlow(false)
    val isTtsPlaying: StateFlow<Boolean> = _isTtsPlaying.asStateFlow()

    private val _audioFocusHeld = MutableStateFlow(false)
    val audioFocusHeld: StateFlow<Boolean> = _audioFocusHeld.asStateFlow()

    private val _onTtsStartedCallbacks = mutableListOf<() -> Unit>()
    private val _onTtsFinishedCallbacks = mutableListOf<() -> Unit>()

    private val focusChangeListener = AudioManager.OnAudioFocusChangeListener { change ->
        when (change) {
            AudioManager.AUDIOFOCUS_LOSS,
            AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> {
                Log.i(TAG, "Audio focus lost ($change)")
                _audioFocusHeld.value = false
            }
            AudioManager.AUDIOFOCUS_GAIN -> {
                _audioFocusHeld.value = true
            }
        }
    }

    @Synchronized
    fun registerTtsCallbacks(onStart: () -> Unit, onFinish: () -> Unit) {
        _onTtsStartedCallbacks.add(onStart)
        _onTtsFinishedCallbacks.add(onFinish)
    }

    fun isInPhoneCall(): Boolean {
        val mode = audioManager?.mode ?: return false
        return mode == AudioManager.MODE_IN_CALL ||
            mode == AudioManager.MODE_IN_COMMUNICATION ||
            mode == AudioManager.MODE_RINGTONE
    }

    @Synchronized
    fun tryAcquireMic(owner: MicOwner): Boolean {
        if (isInPhoneCall()) {
            Log.w(TAG, "Mic request rejected for $owner: device is in a call")
            return false
        }
        if (_isTtsPlaying.value) {
            Log.d(TAG, "Mic request deferred for $owner: TTS is currently speaking")
            return false
        }
        val current = _micOwner.value
        // Command recognition always preempts background Wake-Word detection.
        if (current == MicOwner.NONE || current == owner || (owner == MicOwner.COMMAND && current == MicOwner.WAKE_WORD)) {
            _micOwner.value = owner
            UltronRuntimeBus.micSessionOwner.value = owner.name
            UltronRuntimeBus.micListening.value = (owner != MicOwner.NONE)
            return true
        }
        Log.d(TAG, "Mic busy: held by $current, rejected $owner")
        return false
    }

    @Synchronized
    fun releaseMic(owner: MicOwner) {
        if (_micOwner.value == owner) {
            _micOwner.value = MicOwner.NONE
            UltronRuntimeBus.micSessionOwner.value = MicOwner.NONE.name
            UltronRuntimeBus.micListening.value = false
        }
    }

    fun markTtsStarted() {
        val alreadyPlaying = _isTtsPlaying.value
        _isTtsPlaying.value = true
        UltronRuntimeBus.ttsSpeaking.value = true
        requestAudioFocus()
        if (!alreadyPlaying) {
            val callbacks = synchronized(this) { _onTtsStartedCallbacks.toList() }
            callbacks.forEach { runCatching { it() } }
        }
    }

    fun markTtsFinished() {
        val wasPlaying = _isTtsPlaying.value
        _isTtsPlaying.value = false
        UltronRuntimeBus.ttsSpeaking.value = false
        abandonAudioFocus()
        if (wasPlaying) {
            val callbacks = synchronized(this) { _onTtsFinishedCallbacks.toList() }
            callbacks.forEach { runCatching { it() } }
        }
    }

    fun requestAudioFocus(): Boolean {
        val am = audioManager ?: return false
        return try {
            val result = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                val req = focusRequest ?: AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                    .setAudioAttributes(
                        AudioAttributes.Builder()
                            .setUsage(AudioAttributes.USAGE_ASSISTANT)
                            .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                            .build()
                    )
                    .setOnAudioFocusChangeListener(focusChangeListener)
                    .build()
                    .also { focusRequest = it }
                am.requestAudioFocus(req)
            } else {
                @Suppress("DEPRECATION")
                am.requestAudioFocus(
                    focusChangeListener,
                    AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK
                )
            }
            val granted = result == AudioManager.AUDIOFOCUS_REQUEST_GRANTED
            _audioFocusHeld.value = granted
            granted
        } catch (e: Exception) {
            Log.e(TAG, "requestAudioFocus failed", e)
            false
        }
    }

    fun abandonAudioFocus() {
        val am = audioManager ?: return
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                focusRequest?.let { am.abandonAudioFocusRequest(it) }
            } else {
                @Suppress("DEPRECATION")
                am.abandonAudioFocus(focusChangeListener)
            }
        } catch (_: Exception) {
        }
        _audioFocusHeld.value = false
    }

    fun playActivationChime() {
        if (isInPhoneCall()) return
        try {
            val tone = ToneGenerator(AudioManager.STREAM_NOTIFICATION, 55)
            tone.startTone(ToneGenerator.TONE_PROP_BEEP2, 130)
            // Release slightly after playback on a lightweight daemon thread
            Thread {
                try {
                    Thread.sleep(220)
                } catch (_: InterruptedException) {
                } finally {
                    runCatching { tone.release() }
                }
            }.start()
        } catch (e: Exception) {
            Log.w(TAG, "Activation chime skipped", e)
        }
    }

    companion object {
        private const val TAG = "AudioSessionManager"
    }
}
