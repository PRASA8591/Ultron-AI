package com.example.voice

import android.content.Context
import com.example.settings.UltronPreferencesDataStore

/**
 * Process-wide singleton providing ONE shared AudioSessionManager, SpeechRecognitionManager,
 * NeuralTtsEngine, and GlobalVoiceManager across MainActivity, ViewModel, FloatingOrbService,
 * UltronForegroundService, and WakeWordEngine.
 *
 * Guarantees zero duplicate TextToSpeech instances and 100% global voice consistency.
 */
object UltronVoiceSystem {

    @Volatile
    private var instance: VoiceBundle? = null

    class VoiceBundle(context: Context) {
        val prefsStore = UltronPreferencesDataStore(context.applicationContext)
        val audioSession = AudioSessionManager(context.applicationContext)
        val neuralTts = NeuralTtsEngine()
        val recognition = SpeechRecognitionManager(context.applicationContext, audioSession)
        val globalVoice = GlobalVoiceManager(
            context = context.applicationContext,
            audioSession = audioSession,
            neuralTts = neuralTts,
            recognition = recognition,
            prefsStore = prefsStore,
        )
    }

    fun get(context: Context): VoiceBundle {
        return instance ?: synchronized(this) {
            instance ?: VoiceBundle(context.applicationContext).also { instance = it }
        }
    }
}
