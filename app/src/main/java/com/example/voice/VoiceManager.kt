package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.util.Log
import com.example.core.PreferredLanguage
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

data class VoiceEngineStatus(
    val recognitionAvailable: Boolean = false,
    val ttsReady: Boolean = false,
    val sinhalaTtsSupported: Boolean = false,
    val ttsEngineName: String = "පරීක්ෂා කරමින්...",
    val statusNoteSi: String = "",
)

class VoiceManager(private val context: Context) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _rmsLevel = MutableStateFlow(0f)
    val rmsLevel: StateFlow<Float> = _rmsLevel.asStateFlow()

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _engineStatus = MutableStateFlow(
        VoiceEngineStatus(
            recognitionAvailable = SpeechRecognizer.isRecognitionAvailable(context)
        )
    )
    val engineStatus: StateFlow<VoiceEngineStatus> = _engineStatus.asStateFlow()

    private var speechRate: Float = 1.0f
    private var speechPitch: Float = 1.0f
    private var preferredLanguage: PreferredLanguage = PreferredLanguage.SINHALA

    init {
        try {
            tts = TextToSpeech(context.applicationContext, this)
        } catch (e: Exception) {
            Log.e("VoiceManager", "Failed to init TTS", e)
            _engineStatus.value = _engineStatus.value.copy(
                ttsReady = false,
                ttsEngineName = "ලබාගත නොහැක",
                statusNoteSi = "Text-to-Speech එන්ජිම ආරම්භ කළ නොහැකි වුණා.",
            )
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val engine = tts
            val defaultEngine = engine?.defaultEngine ?: "Default TTS"
            val siLocale = Locale.forLanguageTag("si-LK")
            val siAvailability = engine?.isLanguageAvailable(siLocale) ?: TextToSpeech.LANG_NOT_SUPPORTED
            val sinhalaOk = siAvailability >= TextToSpeech.LANG_AVAILABLE

            engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    _isSpeaking.value = true
                }

                override fun onDone(utteranceId: String?) {
                    _isSpeaking.value = false
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    _isSpeaking.value = false
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    _isSpeaking.value = false
                }
            })

            val note = if (sinhalaOk) {
                "සිංහල TTS හඬ සක්‍රීයයි."
            } else {
                "මෙම උපාංගයේ සිංහල TTS Voice Data Install කර නැත. Google Speech Services වෙතින් සිංහල හඬ බාගන්න. දැනට English/Fallback භාවිතා වේ."
            }
            _engineStatus.value = _engineStatus.value.copy(
                ttsReady = true,
                sinhalaTtsSupported = sinhalaOk,
                ttsEngineName = defaultEngine.substringAfterLast('.'),
                statusNoteSi = note,
            )
        } else {
            _engineStatus.value = _engineStatus.value.copy(
                ttsReady = false,
                sinhalaTtsSupported = false,
                ttsEngineName = "නොමැත",
                statusNoteSi = "දුරකථනයේ Text-to-Speech සේවාව සූදානම් නැත.",
            )
        }
    }

    fun updateSettings(rate: Float, pitch: Float, language: PreferredLanguage) {
        speechRate = rate.coerceIn(0.6f, 1.8f)
        speechPitch = pitch.coerceIn(0.6f, 1.6f)
        preferredLanguage = language
        tts?.setSpeechRate(speechRate)
        tts?.setPitch(speechPitch)
    }

    fun speak(text: String, onDone: (() -> Unit)? = null) {
        val engine = tts
        if (engine == null || !_engineStatus.value.ttsReady || text.isBlank()) {
            onDone?.invoke()
            return
        }
        try {
            val hasSinhalaChars = text.any { it in '\u0D80'..'\u0DFF' }
            val targetLocale = when {
                hasSinhalaChars && _engineStatus.value.sinhalaTtsSupported -> Locale.forLanguageTag("si-LK")
                !hasSinhalaChars -> Locale.US
                else -> Locale.getDefault()
            }
            engine.language = targetLocale
            engine.setSpeechRate(speechRate)
            engine.setPitch(speechPitch)
            val id = UUID.randomUUID().toString()
            engine.speak(text.take(800), TextToSpeech.QUEUE_FLUSH, null, id)
        } catch (e: Exception) {
            Log.e("VoiceManager", "TTS speak failed", e)
            _isSpeaking.value = false
            onDone?.invoke()
        }
    }

    fun stopSpeaking() {
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        _isSpeaking.value = false
    }

    fun startListening(
        onResult: (String) -> Unit,
        onErrorSi: (String) -> Unit,
    ) {
        stopSpeaking()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onErrorSi("මෙම උපාංගයේ හඬ හඳුනාගැනීමේ (Speech Recognition) සේවාව නොමැත.")
            return
        }
        try {
            destroyRecognizer()
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(object : RecognitionListener {
                    override fun onReadyForSpeech(params: Bundle?) {
                        _isListening.value = true
                        _partialText.value = ""
                    }

                    override fun onBeginningOfSpeech() {
                        _isListening.value = true
                    }

                    override fun onRmsChanged(rmsdB: Float) {
                        _rmsLevel.value = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
                    }

                    override fun onBufferReceived(buffer: ByteArray?) {}

                    override fun onEndOfSpeech() {
                        _isListening.value = false
                        _rmsLevel.value = 0f
                    }

                    override fun onError(error: Int) {
                        _isListening.value = false
                        _rmsLevel.value = 0f
                        onErrorSi(mapSpeechErrorSi(error))
                    }

                    override fun onResults(results: Bundle?) {
                        _isListening.value = false
                        _rmsLevel.value = 0f
                        val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                        val text = matches?.firstOrNull().orEmpty().trim()
                        _partialText.value = text
                        if (text.isNotEmpty()) {
                            onResult(text)
                        } else {
                            onErrorSi("කිසිම හඬක් හඳුනාගත නොහැකි වුණා. නැවත කතා කරන්න.")
                        }
                    }

                    override fun onPartialResults(partialResults: Bundle?) {
                        val partial = partialResults
                            ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                            ?.firstOrNull()
                            .orEmpty()
                        if (partial.isNotBlank()) _partialText.value = partial
                    }

                    override fun onEvent(eventType: Int, params: Bundle?) {}
                })
            }

            val langTag = preferredLanguage.localeTag
            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            }
            speechRecognizer?.startListening(intent)
        } catch (e: Exception) {
            Log.e("VoiceManager", "Failed to start listening", e)
            _isListening.value = false
            onErrorSi("මයික්‍රොෆෝනය ආරම්භ කිරීමට නොහැකි වුණා. අවසරය පරීක්ෂා කරන්න.")
        }
    }

    fun stopListening() {
        try {
            speechRecognizer?.stopListening()
        } catch (_: Exception) {
        }
        _isListening.value = false
        _rmsLevel.value = 0f
    }

    private fun destroyRecognizer() {
        try {
            speechRecognizer?.cancel()
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
    }

    fun release() {
        stopSpeaking()
        destroyRecognizer()
        try {
            tts?.shutdown()
        } catch (_: Exception) {
        }
        tts = null
    }

    private fun mapSpeechErrorSi(error: Int): String = when (error) {
        SpeechRecognizer.ERROR_AUDIO -> "ශබ්ද පටිගත කිරීමේ දෝෂයක්."
        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "මයික්‍රොෆෝන අවසරය ලබා දී නැත."
        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT ->
            "හඬ හඳුනාගැනීමට අන්තර්ජාල සම්බන්ධතාවය අවශ්‍යයි."
        SpeechRecognizer.ERROR_NO_MATCH -> "හඬ පැහැදිලිව හඳුනාගත නොහැකි වුණා. නැවත උත්සාහ කරන්න."
        SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> "හඬ සේවාව කාර්යබහුලයි. මොහොතකින් නැවත උත්සාහ කරන්න."
        SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "හඬක් ඇසුනේ නැත. නැවත මයික් බොත්තම ඔබන්න."
        else -> "හඬ හඳුනාගැනීමේ දෝෂයක් ($error). නැවත උත්සාහ කරන්න."
    }
}
