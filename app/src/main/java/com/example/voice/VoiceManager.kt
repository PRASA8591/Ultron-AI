package com.example.voice

import android.content.Context
import com.example.core.AvailableVoiceInfo
import com.example.core.RecognitionCandidate
import com.example.core.UltronVoiceProfile
import kotlinx.coroutines.flow.StateFlow

/**
 * Lightweight delegation facade kept for backwards compatibility with any callers.
 * All TTS, Neural Voice, SpeechRecognizer, and AudioFocus logic lives exclusively in the
 * single process-wide [UltronVoiceSystem] singleton so zero duplicate TextToSpeech or
 * SpeechRecognizer instances can ever exist.
 */
class VoiceManager(context: Context) {

    private val bundle = UltronVoiceSystem.get(context.applicationContext)
    val globalVoice: GlobalVoiceManager = bundle.globalVoice
    val recognition: SpeechRecognitionManager = bundle.recognition
    val audioSession: AudioSessionManager = bundle.audioSession
    val neuralTts: NeuralTtsEngine = bundle.neuralTts

    val isListening: StateFlow<Boolean> = recognition.isListening
    val isRecovering: StateFlow<Boolean> = recognition.isRecovering
    val isSpeaking: StateFlow<Boolean> = globalVoice.isSpeaking
    val rmsLevel: StateFlow<Float> = recognition.rmsLevel
    val partialText: StateFlow<String> = recognition.partialText
    val engineStatus: StateFlow<VoiceEngineStatus> = globalVoice.engineStatus
    val availableVoices: StateFlow<List<AvailableVoiceInfo>> = globalVoice.availableVoices
    val activeVoiceLabel: StateFlow<String> = globalVoice.activeVoiceLabel

    fun speak(
        text: String,
        overrideProfile: UltronVoiceProfile? = null,
        forceLanguageTag: String? = null,
        onDone: (() -> Unit)? = null,
    ) {
        globalVoice.speak(
            text = text,
            overrideProfile = overrideProfile,
            forceLanguageTag = forceLanguageTag,
            onDone = onDone,
        )
    }

    fun previewVoiceProfile(profile: UltronVoiceProfile, languageCode: String = "si-LK") {
        globalVoice.previewVoiceProfile(profile, languageCode)
    }

    fun stopSpeaking() = globalVoice.stopSpeaking()

    fun startListening(
        onCandidate: (RecognitionCandidate) -> Unit,
        onErrorSi: (String) -> Unit,
    ) = recognition.startListening(onCandidate, onErrorSi)

    fun stopListening() = recognition.stopListening()

    /**
     * Intentionally a no-op because the underlying voice engine is a process-wide
     * singleton shared with UltronForegroundService and FloatingOrbService.
     */
    fun release() {
        // Do not shut down the shared global voice singleton when a UI screen closes.
    }
}
