package com.example.voice

import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.example.core.AvailableVoiceInfo
import com.example.core.PreferredLanguage
import com.example.core.RecognitionCandidate
import com.example.core.UltronVoiceProfile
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
    val sinhalaVoiceCount: Int = 0,
    val englishVoiceCount: Int = 0,
)

class VoiceManager(private val context: Context) : TextToSpeech.OnInitListener {

    private var tts: TextToSpeech? = null
    private var speechRecognizer: SpeechRecognizer? = null
    private val normalizer = SpeechNormalizer()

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

    private val _availableVoices = MutableStateFlow<List<AvailableVoiceInfo>>(emptyList())
    val availableVoices: StateFlow<List<AvailableVoiceInfo>> = _availableVoices.asStateFlow()

    private val _activeVoiceLabel = MutableStateFlow(UltronVoiceProfile.ORIGINAL.title)
    val activeVoiceLabel: StateFlow<String> = _activeVoiceLabel.asStateFlow()

    private var cachedDeviceVoices: List<Voice> = emptyList()

    private var speechRate: Float = 1.0f
    private var speechPitch: Float = 1.0f
    private var speechVolume: Float = 1.0f
    private var voiceProfile: UltronVoiceProfile = UltronVoiceProfile.ORIGINAL
    private var sinhalaVoiceName: String = ""
    private var englishVoiceName: String = ""
    private var preferredLanguage: PreferredLanguage = PreferredLanguage.SINHALA
    private var autoLanguageDetect: Boolean = true
    private var recognitionRetries: Int = 1
    private var customVocabulary: String = ""

    private var activeAttempt = 0
    private var activeLocaleOverride: String? = null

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

            cachedDeviceVoices = try {
                engine?.voices?.toList().orEmpty()
            } catch (_: Exception) {
                emptyList()
            }

            val mappedVoices = cachedDeviceVoices
                .filter { voice ->
                    val lang = voice.locale.language.lowercase()
                    lang == "si" || lang == "en"
                }
                .sortedWith(
                    compareByDescending<Voice> { it.locale.language.equals("si", ignoreCase = true) }
                        .thenByDescending { it.quality }
                        .thenBy { it.name }
                )
                .map { voice ->
                    val isSi = voice.locale.language.equals("si", ignoreCase = true)
                    val isEn = voice.locale.language.equals("en", ignoreCase = true)
                    val netLabel = if (voice.isNetworkConnectionRequired) "Network" else "Offline"
                    val shortName = voice.name.substringAfterLast("-").take(14)
                    AvailableVoiceInfo(
                        name = voice.name,
                        localeTag = voice.locale.toLanguageTag(),
                        displayLabel = "${voice.locale.toLanguageTag()} • $shortName ($netLabel)",
                        isNetwork = voice.isNetworkConnectionRequired,
                        isSinhala = isSi,
                        isEnglish = isEn,
                        quality = voice.quality,
                    )
                }
            _availableVoices.value = mappedVoices

            val siCount = mappedVoices.count { it.isSinhala }
            val enCount = mappedVoices.count { it.isEnglish }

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

            val note = when {
                sinhalaOk && siCount > 1 ->
                    "සිංහල TTS හඬවල් $siCount ක් සහ English හඬවල් $enCount ක් සූදානම්."
                sinhalaOk ->
                    "සිංහල TTS හඬ සක්‍රීයයි. වෙනත් සිංහල හඬවල් නොමැති නිසා Pitch/Speed/Tone මඟින් ULTRON හඬ වෙනස්කම් සපයයි."
                else ->
                    "මෙම උපාංගයේ සිංහල TTS Voice Data Install කර නැත. Google Speech Services වෙතින් සිංහල හඬ බාගන්න. දැනට English/Fallback හඬ භාවිතා වේ."
            }
            _engineStatus.value = _engineStatus.value.copy(
                ttsReady = true,
                sinhalaTtsSupported = sinhalaOk,
                ttsEngineName = defaultEngine.substringAfterLast('.'),
                statusNoteSi = note,
                sinhalaVoiceCount = siCount,
                englishVoiceCount = enCount,
            )
            refreshActiveVoiceLabel()
        } else {
            _engineStatus.value = _engineStatus.value.copy(
                ttsReady = false,
                sinhalaTtsSupported = false,
                ttsEngineName = "නොමැත",
                statusNoteSi = "දුරකථනයේ Text-to-Speech සේවාව සූදානම් නැත.",
            )
        }
    }

    fun updateSettings(
        rate: Float,
        pitch: Float,
        language: PreferredLanguage,
        volume: Float = speechVolume,
        profile: UltronVoiceProfile = voiceProfile,
        siVoiceName: String = sinhalaVoiceName,
        enVoiceName: String = englishVoiceName,
        autoLang: Boolean = autoLanguageDetect,
        retries: Int = recognitionRetries,
        customVocab: String = customVocabulary,
    ) {
        speechRate = rate.coerceIn(0.6f, 1.8f)
        speechPitch = pitch.coerceIn(0.6f, 1.6f)
        speechVolume = volume.coerceIn(0.2f, 1.0f)
        preferredLanguage = language
        voiceProfile = profile
        sinhalaVoiceName = siVoiceName
        englishVoiceName = enVoiceName
        autoLanguageDetect = autoLang
        recognitionRetries = retries.coerceIn(0, 2)
        customVocabulary = customVocab
        refreshActiveVoiceLabel()
    }

    fun speak(
        text: String,
        overrideProfile: UltronVoiceProfile? = null,
        onDone: (() -> Unit)? = null,
    ) {
        val engine = tts
        if (engine == null || !_engineStatus.value.ttsReady || text.isBlank()) {
            onDone?.invoke()
            return
        }
        try {
            val activeProfile = overrideProfile ?: voiceProfile
            val hasSinhalaChars = text.any { it in '\u0D80'..'\u0DFF' }
            val targetLocale = when {
                hasSinhalaChars && _engineStatus.value.sinhalaTtsSupported -> Locale.forLanguageTag("si-LK")
                !hasSinhalaChars -> Locale.US
                else -> Locale.getDefault()
            }

            val selectedVoice = selectVoiceForProfile(
                profile = activeProfile,
                preferSinhala = hasSinhalaChars && _engineStatus.value.sinhalaTtsSupported,
            )
            if (selectedVoice != null) {
                engine.voice = selectedVoice
            } else {
                engine.language = targetLocale
            }

            val effectiveRate = (speechRate * activeProfile.rateMultiplier).coerceIn(0.55f, 1.9f)
            val effectivePitch = (speechPitch * activeProfile.pitchMultiplier).coerceIn(0.50f, 1.65f)
            val effectiveVolume = (speechVolume * activeProfile.volumeMultiplier).coerceIn(0.15f, 1.0f)

            engine.setSpeechRate(effectiveRate)
            engine.setPitch(effectivePitch)

            val params = Bundle().apply {
                putFloat(TextToSpeech.Engine.KEY_PARAM_VOLUME, effectiveVolume)
            }
            val id = UUID.randomUUID().toString()
            engine.speak(text.take(900), TextToSpeech.QUEUE_FLUSH, params, id)
        } catch (e: Exception) {
            Log.e("VoiceManager", "TTS speak failed", e)
            _isSpeaking.value = false
            onDone?.invoke()
        }
    }

    fun previewVoiceProfile(profile: UltronVoiceProfile) {
        val sampleText = if (_engineStatus.value.sinhalaTtsSupported) {
            when (profile) {
                UltronVoiceProfile.ORIGINAL -> "ආයුබෝවන්. මම ULTRON. ඔබගේ සියලුම කටයුතු සඳහා මම සූදානම්."
                UltronVoiceProfile.COMMANDER -> "ULTRON Commander සක්‍රීයයි. ඔබගේ මීළඟ විධානය ලබා දෙන්න."
                UltronVoiceProfile.ASSISTANT -> "හලෝ! මම ඔබගේ සහායක ULTRON. අද මට ඔබට උදව් කළ හැක්කේ කෙසේද?"
                UltronVoiceProfile.NEURAL -> "Neural audio interface online. ULTRON ready for multi-step execution."
            }
        } else {
            when (profile) {
                UltronVoiceProfile.ORIGINAL -> "Greetings. I am ULTRON. All systems are online and ready."
                UltronVoiceProfile.COMMANDER -> "ULTRON Commander online. State your directive."
                UltronVoiceProfile.ASSISTANT -> "Hello! I am ULTRON, your personal assistant. How can I help you today?"
                UltronVoiceProfile.NEURAL -> "Neural interface active. Standing by for voice command."
            }
        }
        speak(sampleText, overrideProfile = profile)
    }

    private fun selectVoiceForProfile(profile: UltronVoiceProfile, preferSinhala: Boolean): Voice? {
        if (cachedDeviceVoices.isEmpty()) return null

        // 1. Honor explicit user selection from Voice Selection Center
        val explicitName = if (preferSinhala) sinhalaVoiceName else englishVoiceName
        if (explicitName.isNotBlank()) {
            cachedDeviceVoices.firstOrNull { it.name == explicitName }?.let { return it }
        }

        // 2. Filter candidate voices for target language
        val candidates = cachedDeviceVoices.filter { v ->
            val lang = v.locale.language.lowercase()
            if (preferSinhala) lang == "si" else lang == "en"
        }
        if (candidates.isEmpty()) return null
        if (candidates.size == 1) return candidates.first()

        // 3. Score candidates to give each ULTRON profile a genuinely distinct device voice where available
        val scored = candidates.sortedByDescending { voice ->
            val lowerName = voice.name.lowercase()
            var score = voice.quality / 100
            if (profile.preferNetwork && voice.isNetworkConnectionRequired) score += 4
            if (!profile.preferNetwork && !voice.isNetworkConnectionRequired) score += 2
            val looksMale = listOf("male", "iom", "iog", "sfg", "tpd", "enc", "gba", "rjs").any { lowerName.contains(it) }
            val looksFemale = listOf("female", "sfb", "tpf", "iol", "iob", "ena", "f", "woman").any { lowerName.contains(it) }
            if (profile.preferMale && looksMale) score += 5
            if (profile.preferMale && looksFemale) score -= 2
            if (!profile.preferMale && looksFemale) score += 4
            if (profile.preferSynthetic && (lowerName.contains("network") || lowerName.contains("neural"))) score += 3
            score
        }

        // Map profile index across distinct available voices if multiple exist
        return when (profile) {
            UltronVoiceProfile.ORIGINAL -> scored.firstOrNull()
            UltronVoiceProfile.COMMANDER -> scored.getOrElse(1 % scored.size) { scored.first() }
            UltronVoiceProfile.ASSISTANT -> scored.getOrElse(2 % scored.size) { scored.last() }
            UltronVoiceProfile.NEURAL -> scored.getOrElse(3 % scored.size) { scored.last() }
        }
    }

    private fun refreshActiveVoiceLabel() {
        val voice = selectVoiceForProfile(voiceProfile, _engineStatus.value.sinhalaTtsSupported)
        val suffix = voice?.name?.substringAfterLast("-")?.take(12)?.let { " ($it)" }.orEmpty()
        _activeVoiceLabel.value = "${voiceProfile.title}$suffix"
    }

    fun stopSpeaking() {
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        _isSpeaking.value = false
    }

    fun startListening(
        onCandidate: (RecognitionCandidate) -> Unit,
        onErrorSi: (String) -> Unit,
    ) {
        activeAttempt = 0
        activeLocaleOverride = null
        startListeningInternal(onCandidate, onErrorSi)
    }

    private fun startListeningInternal(
        onCandidate: (RecognitionCandidate) -> Unit,
        onErrorSi: (String) -> Unit,
    ) {
        stopSpeaking()
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onErrorSi("මෙම උපාංගයේ හඬ හඳුනාගැනීමේ (Speech Recognition) සේවාව නොමැත.")
            return
        }
        val langTag = activeLocaleOverride ?: preferredLanguage.localeTag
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
                        val canRetry = (error == SpeechRecognizer.ERROR_NO_MATCH ||
                            error == SpeechRecognizer.ERROR_SPEECH_TIMEOUT) &&
                            activeAttempt < recognitionRetries
                        if (canRetry) {
                            activeAttempt++
                            // Switch between si-LK and en-US on retry when auto-language detection is enabled
                            if (autoLanguageDetect) {
                                activeLocaleOverride = if (langTag == "si-LK") "en-US" else "si-LK"
                            }
                            startListeningInternal(onCandidate, onErrorSi)
                            return
                        }
                        onErrorSi(mapSpeechErrorSi(error))
                    }

                    override fun onResults(results: Bundle?) {
                        _isListening.value = false
                        _rmsLevel.value = 0f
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
                            onCandidate(candidate)
                        } else if (activeAttempt < recognitionRetries) {
                            activeAttempt++
                            if (autoLanguageDetect) {
                                activeLocaleOverride = if (langTag == "si-LK") "en-US" else "si-LK"
                            }
                            startListeningInternal(onCandidate, onErrorSi)
                        } else {
                            onErrorSi("කිසිම හඬක් හඳුනාගත නොහැකි වුණා. නැවත පැහැදිලිව කතා කරන්න.")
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

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(
                    RecognizerIntent.EXTRA_LANGUAGE_MODEL,
                    RecognizerIntent.LANGUAGE_MODEL_FREE_FORM
                )
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, langTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, langTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
                // VAD-inspired silence tuning to prevent prematurely cutting off natural Sinhala sentences
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2200L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_POSSIBLY_COMPLETE_SILENCE_LENGTH_MILLIS, 1800L)
                putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_MINIMUM_LENGTH_MILLIS, 1500L)
                if (autoLanguageDetect) {
                    putExtra(
                        RecognizerIntent.EXTRA_ONLY_RETURN_LANGUAGE_PREFERENCE,
                        false
                    )
                }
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
