package com.example.voice

import android.Manifest
import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.Bundle
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import androidx.core.content.ContextCompat
import com.example.core.AvailableVoiceInfo
import com.example.core.LocalPrefs
import com.example.core.PerformanceTracker
import com.example.core.PreferredLanguage
import com.example.core.UltronRuntimeBus
import com.example.core.UltronVoiceProfile
import com.example.core.VoiceAvailabilityState
import com.example.core.VoiceDiagnosticsSnapshot
import com.example.core.VoiceProviderMode
import com.example.settings.UltronPreferencesDataStore
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.Locale
import java.util.UUID

data class VoiceEngineStatus(
    val recognitionAvailable: Boolean = false,
    val ttsReady: Boolean = false,
    val sinhalaTtsSupported: Boolean = false,
    val englishTtsSupported: Boolean = true,
    val ttsEngineName: String = "පරීක්ෂා කරමින්...",
    val statusNoteSi: String = "",
    val sinhalaVoiceCount: Int = 0,
    val englishVoiceCount: Int = 0,
    val maleVoiceCount: Int = 0,
    val femaleVoiceCount: Int = 0,
    val usingFemaleFallbackWarning: Boolean = false,
)

private data class SpeechQueueItem(
    val text: String,
    val overrideProfile: UltronVoiceProfile? = null,
    val forceLanguageTag: String? = null,
    val isPreview: Boolean = false,
    val onDone: (() -> Unit)? = null,
)

/**
 * Single centralized Global Voice Manager for the entire ULTRON ecosystem:
 * - Main UI & ViewModel
 * - Floating Orb overlay
 * - Background Wake-Word ForegroundService
 * - Task progress / completion / error / confirmation announcements
 * - Voice previews & Voice Selection Center
 *
 * Uses Gemini Neural TTS male voices FIRST (Charon, Orus, Algenib, Fenrir, Puck)
 * and falls back strictly to MALE-preferred device TextToSpeech voices when offline,
 * reporting honestly if a device only has female Sinhala TTS installed.
 */
class GlobalVoiceManager(
    private val context: Context,
    private val audioSession: AudioSessionManager,
    val neuralTts: NeuralTtsEngine,
    val recognition: SpeechRecognitionManager,
    private val prefsStore: UltronPreferencesDataStore,
) : TextToSpeech.OnInitListener {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private var deviceTts: TextToSpeech? = null
    private var cachedDeviceVoices: List<Voice> = emptyList()

    private val speechQueue = Channel<SpeechQueueItem>(Channel.UNLIMITED)
    private var activeSpeakJob: Job? = null

    private val _prefs = MutableStateFlow(LocalPrefs())
    val prefs: StateFlow<LocalPrefs> = _prefs.asStateFlow()

    private val _isSpeaking = MutableStateFlow(false)
    val isSpeaking: StateFlow<Boolean> = _isSpeaking.asStateFlow()

    private val _previewPlayingProfile = MutableStateFlow<UltronVoiceProfile?>(null)
    val previewPlayingProfile: StateFlow<UltronVoiceProfile?> = _previewPlayingProfile.asStateFlow()

    private val _engineStatus = MutableStateFlow(
        VoiceEngineStatus(recognitionAvailable = recognition.isAvailable())
    )
    val engineStatus: StateFlow<VoiceEngineStatus> = _engineStatus.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<AvailableVoiceInfo>>(emptyList())
    val availableVoices: StateFlow<List<AvailableVoiceInfo>> = _availableVoices.asStateFlow()

    private val _activeVoiceLabel = MutableStateFlow(UltronVoiceProfile.JARVIS.title)
    val activeVoiceLabel: StateFlow<String> = _activeVoiceLabel.asStateFlow()

    private val _lastTtsError = MutableStateFlow("None")
    val lastTtsError: StateFlow<String> = _lastTtsError.asStateFlow()

    private val _usingFallbackNotice = MutableStateFlow<String?>(null)
    val usingFallbackNotice: StateFlow<String?> = _usingFallbackNotice.asStateFlow()

    private val _activeProviderDetail = MutableStateFlow("Initializing...")
    val activeProviderDetail: StateFlow<String> = _activeProviderDetail.asStateFlow()

    private val _voiceFailureAlert = MutableStateFlow<String?>(null)
    val voiceFailureAlert: StateFlow<String?> = _voiceFailureAlert.asStateFlow()

    @Volatile
    private var pendingTtsStartAtMs: Long = 0L

    val neuralAvailability: StateFlow<Map<UltronVoiceProfile, VoiceAvailabilityState>> =
        neuralTts.availabilityByProfile

    init {
        initDeviceTts()
        observePreferences()
        startSpeechQueueProcessor()
    }

    private fun initDeviceTts() {
        try {
            deviceTts = TextToSpeech(context.applicationContext, this)
        } catch (e: Exception) {
            Log.e(TAG, "Failed to init device TTS", e)
            _engineStatus.value = _engineStatus.value.copy(
                ttsReady = false,
                ttsEngineName = "ලබාගත නොහැක",
                statusNoteSi = "Text-to-Speech එන්ජිම ආරම්භ කළ නොහැකි වුණා.",
            )
        }
    }

    private fun observePreferences() {
        scope.launch {
            prefsStore.prefsFlow.collect { loaded ->
                _prefs.value = loaded
                recognition.updateConfig(
                    language = loaded.preferredLanguage,
                    englishLocale = loaded.englishLocaleTag,
                    autoLang = loaded.autoLanguageDetect,
                    retries = loaded.recognitionRetries,
                    customVocab = loaded.customVocabulary,
                )
                refreshActiveVoiceLabel()
            }
        }
    }

    private fun startSpeechQueueProcessor() {
        scope.launch {
            for (item in speechQueue) {
                executeSpeakItem(item)
            }
        }
    }

    override fun onInit(status: Int) {
        if (status == TextToSpeech.SUCCESS) {
            val engine = deviceTts
            val defaultEngine = engine?.defaultEngine ?: "Default TTS"
            val siLocale = Locale.forLanguageTag("si-LK")
            val siAvail = engine?.isLanguageAvailable(siLocale) ?: TextToSpeech.LANG_NOT_SUPPORTED
            val siOk = siAvail >= TextToSpeech.LANG_AVAILABLE
            val enAvail = engine?.isLanguageAvailable(Locale.UK) ?: TextToSpeech.LANG_NOT_SUPPORTED
            val enOk = enAvail >= TextToSpeech.LANG_AVAILABLE

            cachedDeviceVoices = runCatching { engine?.voices?.toList().orEmpty() }.getOrDefault(emptyList())

            val mapped = cachedDeviceVoices
                .filter { v ->
                    val lang = v.locale.language.lowercase()
                    lang == "si" || lang == "en"
                }
                .sortedWith(
                    compareByDescending<Voice> { it.locale.language.equals("si", true) }
                        .thenByDescending { looksMaleVoice(it.name) }
                        .thenByDescending { it.quality }
                        .thenBy { it.name }
                )
                .map { voice ->
                    val isSi = voice.locale.language.equals("si", true)
                    val isEn = voice.locale.language.equals("en", true)
                    val isMale = looksMaleVoice(voice.name)
                    val isFemale = looksFemaleVoice(voice.name)
                    val genderTag = when {
                        isMale -> "Male"
                        isFemale -> "Female"
                        else -> "Unknown"
                    }
                    val netTag = if (voice.isNetworkConnectionRequired) "Net" else "Offline"
                    val shortName = voice.name.substringAfterLast("-").take(12)
                    AvailableVoiceInfo(
                        name = voice.name,
                        localeTag = voice.locale.toLanguageTag(),
                        displayLabel = "${voice.locale.toLanguageTag()} • $shortName ($genderTag/$netTag)",
                        isNetwork = voice.isNetworkConnectionRequired,
                        isSinhala = isSi,
                        isEnglish = isEn,
                        quality = voice.quality,
                        looksMale = isMale,
                        looksFemale = isFemale,
                    )
                }

            _availableVoices.value = mapped
            val siMaleCount = mapped.count { it.isSinhala && it.looksMale }
            val siCount = mapped.count { it.isSinhala }
            val enCount = mapped.count { it.isEnglish }
            val maleCount = mapped.count { it.looksMale }
            val femaleCount = mapped.count { it.looksFemale }
            val femaleWarn = siOk && siMaleCount == 0

            engine?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) {
                    _isSpeaking.value = true
                    audioSession.markTtsStarted()
                    val started = pendingTtsStartAtMs
                    if (started > 0L) {
                        PerformanceTracker.recordTtsPlaybackStart(System.currentTimeMillis() - started)
                        pendingTtsStartAtMs = 0L
                    }
                }

                override fun onDone(utteranceId: String?) {
                    _isSpeaking.value = false
                    _previewPlayingProfile.value = null
                    audioSession.markTtsFinished()
                }

                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) {
                    _isSpeaking.value = false
                    _previewPlayingProfile.value = null
                    audioSession.markTtsFinished()
                }

                override fun onError(utteranceId: String?, errorCode: Int) {
                    _isSpeaking.value = false
                    _previewPlayingProfile.value = null
                    _lastTtsError.value = "Device TTS error $errorCode"
                    audioSession.markTtsFinished()
                }
            })

            val note = buildString {
                append("Gemini Neural TTS පිරිමි හඬවල් 5ක් (Charon, Orus, Algenib, Fenrir, Puck) සූදානම්. ")
                when {
                    siOk && siMaleCount > 0 -> append("Offline සිංහල පිරිමි හඬවල් $siMaleCount ක් හමුවුණා.")
                    siOk -> append("උපාංගයේ Offline සිංහල පිරිමි හඬක් නොමැත (බොහෝවිට කාන්තා/පෙරනිමි හඬක් පමණි). Neural AI mode භාවිතා කරන්න.")
                    else -> append("උපාංගයේ Offline සිංහල TTS Data Install කර නැත. Online Gemini Neural TTS භාවිතා වේ.")
                }
            }

            _engineStatus.value = _engineStatus.value.copy(
                ttsReady = true,
                sinhalaTtsSupported = siOk,
                englishTtsSupported = enOk,
                ttsEngineName = defaultEngine.substringAfterLast('.'),
                statusNoteSi = note,
                sinhalaVoiceCount = siCount,
                englishVoiceCount = enCount,
                maleVoiceCount = maleCount,
                femaleVoiceCount = femaleCount,
                usingFemaleFallbackWarning = femaleWarn,
            )
            refreshActiveVoiceLabel()
        } else {
            _engineStatus.value = _engineStatus.value.copy(
                ttsReady = false,
                ttsEngineName = "නොමැත",
                statusNoteSi = "උපාංග TTS සේවාව සූදානම් නැත. Gemini Neural TTS Online ලෙස ක්‍රියාත්මක වේ.",
            )
        }
    }

    fun speak(
        text: String,
        overrideProfile: UltronVoiceProfile? = null,
        forceLanguageTag: String? = null,
        flushQueue: Boolean = true,
        onDone: (() -> Unit)? = null,
    ) {
        if (text.isBlank()) {
            onDone?.invoke()
            return
        }
        val currentPrefs = _prefs.value
        if (!currentPrefs.voiceResponsesEnabled && overrideProfile == null) {
            onDone?.invoke()
            return
        }
        if (flushQueue && currentPrefs.interruptSpeechEnabled) {
            stopSpeaking()
        }
        speechQueue.trySend(
            SpeechQueueItem(
                text = text,
                overrideProfile = overrideProfile,
                forceLanguageTag = forceLanguageTag,
                isPreview = false,
                onDone = onDone,
            )
        )
    }

    fun previewVoiceProfile(
        profile: UltronVoiceProfile,
        languageCode: String = "si-LK",
    ) {
        stopSpeaking()
        val sampleText = if (languageCode.startsWith("si")) {
            "ආයුබෝවන්. මම ULTRON. ඔබට අද මගෙන් මොනවද දැනගන්න අවශ්‍ය?"
        } else {
            "Good evening. I am ULTRON. All systems are operational. How may I assist you today?"
        }
        _previewPlayingProfile.value = profile
        speechQueue.trySend(
            SpeechQueueItem(
                text = sampleText,
                overrideProfile = profile,
                forceLanguageTag = if (languageCode.startsWith("si")) "si-LK" else profile.englishLocale,
                isPreview = true,
            )
        )
    }

    fun stopSpeaking() {
        activeSpeakJob?.cancel()
        activeSpeakJob = null
        neuralTts.stopPlayback()
        runCatching { deviceTts?.stop() }
        // Drain pending items
        while (speechQueue.tryReceive().isSuccess) {
        }
        _isSpeaking.value = false
        _previewPlayingProfile.value = null
        audioSession.markTtsFinished()
    }

    private suspend fun executeSpeakItem(item: SpeechQueueItem) {
        val p = _prefs.value
        val profile = item.overrideProfile ?: p.voiceProfile
        val hasSinhalaChars = item.text.any { it in '\u0D80'..'\u0DFF' }
        val targetLang = item.forceLanguageTag ?: when {
            hasSinhalaChars -> "si-LK"
            profile == UltronVoiceProfile.JARVIS -> "en-GB"
            else -> p.englishLocaleTag.ifBlank { profile.englishLocale }
        }

        val speakRequestStartMs = System.currentTimeMillis()
        _usingFallbackNotice.value = null
        _voiceFailureAlert.value = null
        val shouldTryNeural = p.voiceProviderMode != VoiceProviderMode.DEVICE_TTS_ONLY &&
            !p.offlineModeForced &&
            isNetworkOnline()

        if (shouldTryNeural) {
            _isSpeaking.value = true
            audioSession.markTtsStarted()
            val neuralRes = neuralTts.synthesize(
                text = item.text,
                profile = profile,
                languageCode = targetLang,
                preferredPronunciation = p.preferredPronunciation,
                useCache = item.isPreview,
            )
            val audio = neuralRes.getOrNull()
            if (audio != null) {
                try {
                    _lastTtsError.value = "None"
                    _activeProviderDetail.value = "Gemini Neural • ${audio.voiceName} (${audio.languageCode})"
                    PerformanceTracker.recordTtsPlaybackStart(System.currentTimeMillis() - speakRequestStartMs)
                    neuralTts.play(
                        audio = audio,
                        speed = p.speechRate * profile.rateMultiplier,
                        pitch = p.speechPitch,
                        volume = (p.speechVolume * profile.volumeMultiplier).coerceIn(0.15f, 1.0f),
                    )
                } finally {
                    _isSpeaking.value = false
                    _previewPlayingProfile.value = null
                    audioSession.markTtsFinished()
                    item.onDone?.invoke()
                }
                return
            } else {
                val err = neuralRes.exceptionOrNull()?.localizedMessage ?: "Neural TTS failed"
                _lastTtsError.value = err
                if (p.voiceProviderMode == VoiceProviderMode.CLOUD_NEURAL_ONLY) {
                    val alert = "Gemini Neural පිරිමි හඬ (${profile.geminiVoiceName}) ලබාගත නොහැක: $err"
                    _activeProviderDetail.value = "Failed: Gemini Neural (${profile.geminiVoiceName})"
                    _usingFallbackNotice.value = alert
                    _voiceFailureAlert.value = alert
                    _isSpeaking.value = false
                    _previewPlayingProfile.value = null
                    audioSession.markTtsFinished()
                    item.onDone?.invoke()
                    return
                }
            }
        } else if (p.voiceProviderMode == VoiceProviderMode.CLOUD_NEURAL_ONLY) {
            val alert = "Gemini Neural පිරිමි හඬ (${profile.geminiVoiceName}) සඳහා අන්තර්ජාල සම්බන්ධතාවය අවශ්‍යයි."
            _activeProviderDetail.value = "Offline (Cloud Neural Only)"
            _usingFallbackNotice.value = alert
            _voiceFailureAlert.value = alert
            _previewPlayingProfile.value = null
            item.onDone?.invoke()
            return
        }

        // Offline / fallback device TTS path: NEVER silently substitute a female device voice!
        speakWithDeviceTts(
            text = item.text,
            profile = profile,
            targetLang = targetLang,
            hasSinhalaChars = hasSinhalaChars,
            requestStartMs = speakRequestStartMs,
            onDone = item.onDone,
        )
    }

    private fun speakWithDeviceTts(
        text: String,
        profile: UltronVoiceProfile,
        targetLang: String,
        hasSinhalaChars: Boolean,
        requestStartMs: Long,
        onDone: (() -> Unit)?,
    ) {
        val engine = deviceTts
        val p = _prefs.value
        if (engine == null || !_engineStatus.value.ttsReady) {
            val alert = "උපාංග TTS සේවාව සූදානම් නැත. පිරිමි AI හඬ සඳහා Online Gemini Neural TTS භාවිතා කරන්න."
            _activeProviderDetail.value = "Unavailable: Device TTS not ready"
            _voiceFailureAlert.value = alert
            _isSpeaking.value = false
            _previewPlayingProfile.value = null
            audioSession.markTtsFinished()
            onDone?.invoke()
            return
        }

        try {
            val preferSinhala = hasSinhalaChars && _engineStatus.value.sinhalaTtsSupported
            val explicitOverride = if (preferSinhala) p.sinhalaVoiceName else p.englishVoiceName
            val selectedMaleOrExplicit = selectMaleDeviceVoice(
                profile = profile,
                preferSinhala = preferSinhala,
                targetLang = targetLang,
                prefs = p,
            )

            // Block silent substitution of a female device voice when the user did NOT explicitly pick it.
            if (selectedMaleOrExplicit == null && explicitOverride.isBlank()) {
                val enMaleCount = cachedDeviceVoices.count {
                    it.locale.language.equals("en", true) && looksMaleVoice(it.name) && !looksFemaleVoice(it.name)
                }
                val langLabel = if (hasSinhalaChars) "සිංහල (si-LK)" else targetLang
                val altHint = if (enMaleCount > 0) {
                    " English පිරිමි හඬවල් $enMaleCount ක් ඇත; Online Gemini Neural TTS සක්‍රීය කළ විට පිරිමි සිංහල හඬ ලැබේ."
                } else {
                    " පිරිමි සිංහල හඬ ලබාගැනීමට Online Gemini Neural TTS සක්‍රීය කරන්න."
                }
                val alert = "${profile.title} (${profile.geminiVoiceName}) පිරිමි හඬ දැන් ක්‍රියාත්මක කළ නොහැක: " +
                    "මෙම උපාංගයේ Offline පිරිමි $langLabel හඬක් නොමැත (කාන්තා හඬ ස්වයංක්‍රීයව භාවිතා නොකෙරේ).$altHint"
                _activeProviderDetail.value = "Blocked: No offline male $langLabel voice"
                _usingFallbackNotice.value = alert
                _voiceFailureAlert.value = alert
                _isSpeaking.value = false
                _previewPlayingProfile.value = null
                audioSession.markTtsFinished()
                onDone?.invoke()
                return
            }

            if (selectedMaleOrExplicit != null) {
                engine.voice = selectedMaleOrExplicit
                val tag = selectedMaleOrExplicit.locale.toLanguageTag()
                _activeProviderDetail.value = "Device TTS • ${selectedMaleOrExplicit.name} ($tag)"
                if (looksFemaleVoice(selectedMaleOrExplicit.name)) {
                    _usingFallbackNotice.value = "ඔබ තෝරාගත් Device TTS හඬ (${selectedMaleOrExplicit.name}) කාන්තා/පෙරනිමි හඬකි."
                } else {
                    _usingFallbackNotice.value = "Offline පිරිමි හඬ: ${selectedMaleOrExplicit.name}"
                }
            } else {
                // Only reached when explicitOverride was set, but voice name is missing on device
                val alert = "තෝරාගත් Device TTS හඬ ($explicitOverride) මෙම උපාංගයේ හමු නොවුණා."
                _activeProviderDetail.value = "Missing voice: $explicitOverride"
                _voiceFailureAlert.value = alert
                _isSpeaking.value = false
                _previewPlayingProfile.value = null
                audioSession.markTtsFinished()
                onDone?.invoke()
                return
            }

            engine.setSpeechRate((p.speechRate * profile.rateMultiplier).coerceIn(0.6f, 1.85f))
            engine.setPitch((p.speechPitch * profile.pitchMultiplier).coerceIn(0.55f, 1.4f))

            val params = Bundle().apply {
                putFloat(
                    TextToSpeech.Engine.KEY_PARAM_VOLUME,
                    (p.speechVolume * profile.volumeMultiplier).coerceIn(0.2f, 1.0f),
                )
            }
            val utteranceId = UUID.randomUUID().toString()
            pendingTtsStartAtMs = requestStartMs
            _isSpeaking.value = true
            audioSession.markTtsStarted()
            engine.speak(text.take(900), TextToSpeech.QUEUE_FLUSH, params, utteranceId)
            onDone?.invoke()
        } catch (e: Exception) {
            Log.e(TAG, "Device TTS speak failed", e)
            _lastTtsError.value = e.localizedMessage ?: "Device TTS failed"
            _voiceFailureAlert.value = "Device TTS දෝෂය: ${_lastTtsError.value}"
            _activeProviderDetail.value = "Device TTS error"
            _isSpeaking.value = false
            _previewPlayingProfile.value = null
            audioSession.markTtsFinished()
            onDone?.invoke()
        }
    }

    /**
     * Returns ONLY an explicit user-selected device voice OR a verified male device voice.
     * Returns null if no male voice exists for the target language so ULTRON never silently
     * substitutes a female voice for a masculine AI profile.
     */
    private fun selectMaleDeviceVoice(
        profile: UltronVoiceProfile,
        preferSinhala: Boolean,
        targetLang: String,
        prefs: LocalPrefs,
    ): Voice? {
        if (cachedDeviceVoices.isEmpty()) return null
        val explicit = if (preferSinhala) prefs.sinhalaVoiceName else prefs.englishVoiceName
        if (explicit.isNotBlank()) {
            return cachedDeviceVoices.firstOrNull { it.name == explicit }
        }
        val candidates = cachedDeviceVoices.filter { v ->
            val lang = v.locale.language.lowercase()
            if (preferSinhala) lang == "si" else lang == "en"
        }
        if (candidates.isEmpty()) return null

        // Strictly allow only genuine male voices during automatic fallback.
        val maleOnly = candidates.filter { looksMaleVoice(it.name) && !looksFemaleVoice(it.name) }
        if (maleOnly.isEmpty()) return null

        val sorted = maleOnly.sortedByDescending { v ->
            var score = v.quality / 100
            if (targetLang.equals("en-GB", true) && v.locale.country.equals("GB", true)) score += 6
            if (profile.preferNetwork && v.isNetworkConnectionRequired) score += 3
            if (!profile.preferNetwork && !v.isNetworkConnectionRequired) score += 2
            score
        }
        return sorted.getOrElse(profile.ordinal % sorted.size) { sorted.first() }
    }

    private fun refreshActiveVoiceLabel() {
        val p = _prefs.value
        val label = "${p.voiceProfile.title} • ${p.voiceProfile.geminiVoiceName}"
        _activeVoiceLabel.value = label
        UltronRuntimeBus.activeVoiceName.value = label
    }

    fun buildDiagnostics(): VoiceDiagnosticsSnapshot {
        val p = _prefs.value
        val status = _engineStatus.value
        val perf = PerformanceTracker.metrics.value
        val hasMic = ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) ==
            PackageManager.PERMISSION_GRANTED
        return VoiceDiagnosticsSnapshot(
            recognitionProvider = recognition.providerName.value,
            recognitionAvailable = recognition.isAvailable(),
            recognitionLanguage = p.preferredLanguage.localeTag,
            micPermissionGranted = hasMic,
            micStatus = when {
                recognition.isRecovering.value -> "RECOVERING"
                recognition.isListening.value -> "RECORDING"
                UltronRuntimeBus.micListening.value -> "WAKE_LISTENING"
                else -> "IDLE"
            },
            micOwner = audioSession.micOwner.value.name,
            ttsEngine = "${neuralTts.lastModelUsed.value} + ${status.ttsEngineName}",
            activeProviderMode = p.voiceProviderMode.labelSi,
            selectedVoiceTitle = p.voiceProfile.title,
            selectedVoiceGender = p.voiceProfile.genderLabel,
            selectedNeuralVoice = p.voiceProfile.geminiVoiceName,
            sinhalaNeuralAvailable = neuralTts.sinhalaNeuralStatus.value,
            sinhalaDeviceTtsAvailable = status.sinhalaTtsSupported,
            englishDeviceTtsAvailable = status.englishTtsSupported,
            maleDeviceVoiceCount = status.maleVoiceCount,
            femaleDeviceVoiceCount = status.femaleVoiceCount,
            lastRecognitionError = recognition.lastError.value,
            lastRecognitionSuccess = recognition.lastSuccess.value,
            lastTtsError = _lastTtsError.value,
            retryCount = recognition.retryCount.value,
            networkOnline = isNetworkOnline(),
            backgroundServiceRunning = UltronRuntimeBus.serviceRunning.value,
            floatingOrbRunning = UltronRuntimeBus.overlayRunning.value,
            audioFocusHeld = audioSession.audioFocusHeld.value,
            activeProviderDetail = _activeProviderDetail.value,
            conversationState = UltronRuntimeBus.conversationStateLabel.value,
            lastRoute = perf.lastRoute,
            lastLocalExecMs = perf.lastLocalExecMs,
            lastAiFirstTokenMs = perf.lastAiFirstTokenMs,
            lastAiTotalMs = perf.lastAiTotalMs,
            lastTtsSynthMs = perf.lastTtsSynthMs,
            lastTtsStartMs = perf.lastTtsPlaybackStartMs,
            aiTimeoutCount = perf.aiTimeoutCount,
        )
    }

    private fun isNetworkOnline(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager ?: return false
        val active = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(active) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
    }

    companion object {
        private const val TAG = "GlobalVoiceManager"

        internal fun looksMaleVoice(name: String): Boolean {
            val lower = name.lowercase()
            return listOf("male", "iom", "iog", "sfg", "tpd", "enc", "gba", "gbd", "rjs", "en-gb-x-gbd", "en-us-x-tpd", "en-us-x-iom", "en-us-x-iog")
                .any { lower.contains(it) }
        }

        internal fun looksFemaleVoice(name: String): Boolean {
            val lower = name.lowercase()
            return listOf("female", "woman", "sfb", "tpf", "iol", "iob", "ena", "gba-female", "en-gb-x-gba", "en-us-x-sfg", "en-us-x-tpf", "si-lk-x-sin-local")
                .any { lower.contains(it) } && !lower.contains("male")
        }
    }
}
