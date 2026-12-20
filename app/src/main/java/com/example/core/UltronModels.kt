package com.example.core

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow

enum class OrbState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
    EXECUTING,
    RECOVERING,
    ERROR,
}

enum class PreferredLanguage(val labelSi: String, val localeTag: String) {
    SINHALA("සිංහල", "si-LK"),
    ENGLISH("English", "en-US"),
    MIXED("සිංහල + English", "si-LK"),
}

enum class ResponseStyle(val labelSi: String, val promptHint: String) {
    CONCISE("කෙටි හා ඉක්මන්", "Keep responses concise, 1-2 short natural sentences."),
    FRIENDLY("මිත්‍රශීලී", "Be warm, natural, helpful, and conversational."),
    FORMAL("ගෞරවනීය", "Use polite, formal, respectful Sinhala phrasing."),
}

enum class VoiceProviderMode(val labelSi: String, val descriptionSi: String) {
    AUTO_NEURAL_FIRST(
        "Neural AI + Offline Fallback",
        "Gemini Neural පිරිමි හඬ පළමුව භාවිතා කරයි; Offline විට පමණක් උපාංග TTS භාවිතා කරයි."
    ),
    CLOUD_NEURAL_ONLY(
        "Gemini Neural Only",
        "සැමවිටම ඉහළ ගුණාත්මක Gemini Neural පිරිමි හඬ පමණක් භාවිතා කරයි."
    ),
    DEVICE_TTS_ONLY(
        "Device TTS Only (Offline)",
        "අන්තර්ජාලය නොමැතිව උපාංගයේ ඇති පිරිමි TTS හඬ භාවිතා කරයි."
    ),
}

enum class VoiceAvailabilityState(val labelSi: String) {
    UNTESTED("පරීක්ෂා කළ යුතුයි"),
    LOADING("ශ්‍රව්‍යය ජනනය වෙමින්..."),
    VERIFIED("තහවුරුයි (Neural)"),
    FALLBACK_ONLY("උපාංග Fallback පමණි"),
    UNAVAILABLE("ලබාගත නොහැක"),
}

/**
 * Five genuinely distinct masculine AI voice profiles mapped to separate
 * prebuilt Gemini Neural TTS male voices (Charon, Orus, Algenib, Fenrir, Puck).
 */
enum class UltronVoiceProfile(
    val id: String,
    val title: String,
    val titleSi: String,
    val personalitySi: String,
    val descriptionSi: String,
    val genderLabel: String,
    val geminiVoiceName: String,
    val englishLocale: String,
    val supportedLanguagesLabel: String,
    val providerLabel: String,
    val stylePrompt: String,
    val rateMultiplier: Float,
    val pitchMultiplier: Float,
    val volumeMultiplier: Float,
    val preferNetwork: Boolean,
    val preferSynthetic: Boolean,
) {
    JARVIS(
        id = "jarvis",
        title = "JARVIS",
        titleSi = "සිනමාත්මක බුද්ධිමත් හඬ",
        personalitySi = "Calm • Sophisticated • British-inspired",
        descriptionSi = "ගැඹුරු, සන්සුන්, බුද්ධිමත් හා සුමට බ්‍රිතාන්‍ය ශෛලියේ සිනමාත්මක AI පිරිමි හඬ.",
        genderLabel = "Male (පිරිමි)",
        geminiVoiceName = "Charon",
        englishLocale = "en-GB",
        supportedLanguagesLabel = "සිංහල (si-LK), English (en-GB)",
        providerLabel = "Gemini Neural (Charon)",
        stylePrompt = "Speak in a calm, refined, intelligent, polite, sophisticated British-accented gentleman AI tone.",
        rateMultiplier = 0.96f,
        pitchMultiplier = 0.84f,
        volumeMultiplier = 1.0f,
        preferNetwork = true,
        preferSynthetic = false,
    ),
    ULTRON_ORIGINAL(
        id = "ultron_original",
        title = "ULTRON ORIGINAL",
        titleSi = "ප්‍රධාන ගැඹුරු AI හඬ",
        personalitySi = "Deep • Authoritative • Futuristic",
        descriptionSi = "ගැඹුරු, බලවත්, විශ්වාසයෙන් යුත් සිනමාත්මක අනාගතමය AI පිරිමි හඬ.",
        genderLabel = "Male (පිරිමි)",
        geminiVoiceName = "Orus",
        englishLocale = "en-US",
        supportedLanguagesLabel = "සිංහල (si-LK), English (en-US)",
        providerLabel = "Gemini Neural (Orus)",
        stylePrompt = "Speak in a deep, powerful, calm, authoritative, slightly metallic futuristic masculine AI voice.",
        rateMultiplier = 0.90f,
        pitchMultiplier = 0.72f,
        volumeMultiplier = 1.0f,
        preferNetwork = true,
        preferSynthetic = true,
    ),
    ULTRON_COMMANDER(
        id = "ultron_commander",
        title = "ULTRON COMMANDER",
        titleSi = "අණදෙන නායකත්ව හඬ",
        personalitySi = "Strong • Gravelly • Command Center",
        descriptionSi = "ශක්තිමත්, ගැඹුරු, තදබල හා වෘත්තීය පාලන මධ්‍යස්ථාන පිරිමි හඬ.",
        genderLabel = "Male (පිරිමි)",
        geminiVoiceName = "Algenib",
        englishLocale = "en-US",
        supportedLanguagesLabel = "සිංහල (si-LK), English (en-US)",
        providerLabel = "Gemini Neural (Algenib)",
        stylePrompt = "Speak with a strong, deep, disciplined, commanding military-grade AI assistant voice.",
        rateMultiplier = 0.95f,
        pitchMultiplier = 0.68f,
        volumeMultiplier = 1.0f,
        preferNetwork = true,
        preferSynthetic = false,
    ),
    ULTRON_NEURAL(
        id = "ultron_neural",
        title = "ULTRON NEURAL",
        titleSi = "ඩිජිටල් AI චරිතය",
        personalitySi = "Synthetic • Crisp • Futuristic",
        descriptionSi = "පැහැදිලි, තියුණු ඩිජිටල්-නියුරල් ස්වරූපයක් ඇති අනාගතමය පිරිමි AI හඬ.",
        genderLabel = "Male (පිරිමි)",
        geminiVoiceName = "Fenrir",
        englishLocale = "en-US",
        supportedLanguagesLabel = "සිංහල (si-LK), English (en-US)",
        providerLabel = "Gemini Neural (Fenrir)",
        stylePrompt = "Speak with a crisp, articulate, energetic, sleek digital masculine AI voice.",
        rateMultiplier = 1.03f,
        pitchMultiplier = 0.88f,
        volumeMultiplier = 1.0f,
        preferNetwork = true,
        preferSynthetic = true,
    ),
    ULTRON_NATURAL(
        id = "ultron_natural",
        title = "ULTRON NATURAL",
        titleSi = "ස්වාභාවික මිත්‍රශීලී හඬ",
        personalitySi = "Friendly • Warm • Everyday",
        descriptionSi = "එදිනෙදා සංවාද සඳහා සුමට, ස්වාභාවික හා සුහදශීලී පිරිමි හඬ.",
        genderLabel = "Male (පිරිමි)",
        geminiVoiceName = "Puck",
        englishLocale = "en-US",
        supportedLanguagesLabel = "සිංහල (si-LK), English (en-US)",
        providerLabel = "Gemini Neural (Puck)",
        stylePrompt = "Speak in a warm, friendly, natural, relaxed everyday masculine assistant voice.",
        rateMultiplier = 1.02f,
        pitchMultiplier = 0.95f,
        volumeMultiplier = 0.98f,
        preferNetwork = false,
        preferSynthetic = false,
    );

    companion object {
        fun fromStored(raw: String?): UltronVoiceProfile {
            return when (raw?.trim()?.uppercase()) {
                "JARVIS" -> JARVIS
                "ULTRON_ORIGINAL", "ORIGINAL" -> ULTRON_ORIGINAL
                "ULTRON_COMMANDER", "COMMANDER" -> ULTRON_COMMANDER
                "ULTRON_NEURAL", "NEURAL" -> ULTRON_NEURAL
                "ULTRON_NATURAL", "ASSISTANT", "NATURAL" -> ULTRON_NATURAL
                else -> JARVIS
            }
        }
    }
}

enum class TaskState(val labelSi: String) {
    PENDING("පොරොත්තුවෙන්"),
    RUNNING("ක්‍රියාත්මක වෙමින්"),
    WAITING_FOR_USER("ඔබගේ අනුමැතිය අවශ්‍යයි"),
    COMPLETED("සම්පූර්ණයි"),
    FAILED("අසාර්ථකයි"),
    CANCELLED("අවලංගු කළා"),
}

enum class VerificationStatus(val labelSi: String) {
    APPLICATION_LAUNCHED("App විවෘත කළා"),
    TASK_STARTED("කාර්යය ආරම්භ කළා"),
    TASK_COMPLETED("තහවුරු කර සම්පූර්ණ කළා"),
    TASK_FAILED("අසාර්ථක වුණා"),
    DIALER_OPENED("Dialer විවෘත කළා (Call ඔබන්න)"),
    CALL_INITIATED("ඇමතුම ආරම්භ කළා"),
    MESSAGE_PREPARED("පණිවිඩය සූදානම් (යවන්න කලින් බලන්න)"),
    UNVERIFIED("තහවුරු කළ නොහැක (Unverified)"),
}

enum class MemoryCategory(val labelSi: String) {
    PREFERENCE("මනාපය"),
    HABIT("පුරුද්ද"),
    CONTACT("සම්බන්ධතාවය"),
    GENERAL("සාමාන්‍ය"),
}

enum class MessageRole {
    USER,
    ASSISTANT,
    SYSTEM,
}

enum class ToolActionType(val labelSi: String, val sensitive: Boolean = false) {
    NONE("පිළිතුර"),
    OPEN_APP("App විවෘත කිරීම"),
    SEARCH_CONTENT("අන්තර්ගතය සෙවීම"),
    YOUTUBE_SEARCH("YouTube සෙවුම"),
    YOUTUBE_PLAY("YouTube වාදනය"),
    MEDIA_CONTROL("මාධ්‍ය පාලනය"),
    CHROME_SEARCH("Chrome සෙවුම"),
    OPEN_URL("URL විවෘත කිරීම"),
    MAPS_SEARCH("Maps සෙවුම"),
    MAPS_NAVIGATE("Maps මඟපෙන්වීම"),
    COMPOSE_EMAIL("Email සකසන්න"),
    OPEN_CAMERA("කැමරාව විවෘත කිරීම"),
    TORCH_ON("ෆ්ලෑෂ්ලයිට් දැල්වීම"),
    TORCH_OFF("ෆ්ලෑෂ්ලයිට් නිවීම"),
    TORCH_TOGGLE("ෆ්ලෑෂ්ලයිට් මාරු කිරීම"),
    VOLUME_UP("ශබ්දය වැඩි කිරීම"),
    VOLUME_DOWN("ශබ්දය අඩු කිරීම"),
    VOLUME_SET("ශබ්දය සැකසීම"),
    VOLUME_MUTE("ශබ්දය නිශ්ශබ්ද කිරීම"),
    BRIGHTNESS_SET("දීප්තිය සැකසීම"),
    BATTERY_INFO("බැටරි තොරතුරු"),
    DEVICE_INFO("උපාංග තොරතුරු"),
    DATE_TIME("දිනය සහ වේලාව"),
    OPEN_SETTINGS("සැකසුම් විවෘත කිරීම"),
    OPEN_VOICE_SETTINGS("හඬ තේරීම් මධ්‍යස්ථානය"),
    CALL_CONTACT("දුරකථන ඇමතුම", sensitive = true),
    WHATSAPP_MESSAGE("WhatsApp පණිවිඩය", sensitive = true),
    SMS_MESSAGE("SMS පණිවිඩය", sensitive = true),
    WEB_SEARCH("වෙබ් සෙවුම"),
    REMEMBER_FACT("මතකයේ සුරැකීම"),
    RUN_CUSTOM_COMMAND("Custom විධානය"),
    CANCEL_TASK("කාර්යය නවත්වන්න"),
    CLARIFY("පැහැදිලි කිරීමක් අවශ්‍යයි"),
}

data class PlannedAction(
    val type: ToolActionType,
    val target: String = "",
    val query: String = "",
    val message: String = "",
    val numericValue: Int? = null,
)

data class UltronToolCommand(
    val intent: String = "general",
    val reply: String,
    val actionType: ToolActionType = ToolActionType.NONE,
    val target: String = "",
    val query: String = "",
    val message: String = "",
    val numericValue: Int? = null,
    val requiresConfirmation: Boolean = actionType.sensitive,
    val offlineSource: Boolean = false,
    val actions: List<PlannedAction> = emptyList(),
    val needsClarification: Boolean = false,
    val contextApp: String = "",
) {
    fun effectiveActions(): List<PlannedAction> {
        if (actions.isNotEmpty()) return actions
        if (actionType == ToolActionType.NONE) return emptyList()
        return listOf(
            PlannedAction(
                type = actionType,
                target = target,
                query = query,
                message = message,
                numericValue = numericValue,
            )
        )
    }
}

data class TaskStepStatus(
    val index: Int,
    val action: PlannedAction,
    val state: TaskState,
    val verification: VerificationStatus? = null,
    val detailSi: String = "",
)

data class TaskExecutionRecord(
    val id: String,
    val commandText: String,
    val intent: String,
    val overallState: TaskState,
    val steps: List<TaskStepStatus>,
    val summarySi: String,
    val timestampMs: Long = System.currentTimeMillis(),
)

data class PendingConfirmation(
    val command: UltronToolCommand,
    val resolvedName: String = "",
    val resolvedPhone: String = "",
    val descriptionSi: String = "",
    val disambiguationOptions: List<ContactMatch> = emptyList(),
)

data class ContactMatch(
    val name: String,
    val phoneNumber: String,
)

data class RecognitionCandidate(
    val rawText: String,
    val normalizedText: String,
    val confidence: Float,
    val alternatives: List<String> = emptyList(),
    val usedLocale: String = "si-LK",
    val lowConfidenceWarning: Boolean = false,
    val clarificationSi: String? = null,
)

data class AvailableVoiceInfo(
    val name: String,
    val localeTag: String,
    val displayLabel: String,
    val isNetwork: Boolean,
    val isSinhala: Boolean,
    val isEnglish: Boolean,
    val quality: Int,
    val looksMale: Boolean = false,
    val looksFemale: Boolean = false,
)

data class VoiceDiagnosticsSnapshot(
    val recognitionProvider: String = "Unknown",
    val recognitionAvailable: Boolean = false,
    val recognitionLanguage: String = "si-LK",
    val micPermissionGranted: Boolean = false,
    val micStatus: String = "IDLE",
    val micOwner: String = "NONE",
    val ttsEngine: String = "Initializing...",
    val activeProviderMode: String = "",
    val selectedVoiceTitle: String = "",
    val selectedVoiceGender: String = "Male",
    val selectedNeuralVoice: String = "",
    val sinhalaNeuralAvailable: String = "Untested",
    val sinhalaDeviceTtsAvailable: Boolean = false,
    val englishDeviceTtsAvailable: Boolean = false,
    val maleDeviceVoiceCount: Int = 0,
    val femaleDeviceVoiceCount: Int = 0,
    val lastRecognitionError: String = "None",
    val lastRecognitionSuccess: String = "None",
    val lastTtsError: String = "None",
    val retryCount: Int = 0,
    val networkOnline: Boolean = false,
    val backgroundServiceRunning: Boolean = false,
    val floatingOrbRunning: Boolean = false,
    val audioFocusHeld: Boolean = false,
    val activeProviderDetail: String = "Initializing",
    val conversationState: String = "IDLE",
    val lastRoute: String = "NONE",
    val lastLocalExecMs: Long = 0L,
    val lastAiFirstTokenMs: Long = 0L,
    val lastAiTotalMs: Long = 0L,
    val lastTtsSynthMs: Long = 0L,
    val lastTtsStartMs: Long = 0L,
    val aiTimeoutCount: Int = 0,
) {
    fun toFormattedReport(): String = buildString {
        appendLine("=== ULTRON Voice Diagnostics Report ===")
        appendLine("Conversation State: $conversationState")
        appendLine("Recognition Provider: $recognitionProvider (Available=$recognitionAvailable)")
        appendLine("Recognition Language: $recognitionLanguage")
        appendLine("Microphone Permission: $micPermissionGranted | Status: $micStatus | Owner: $micOwner")
        appendLine("Audio Focus Held: $audioFocusHeld")
        appendLine("TTS Engine: $ttsEngine | Mode: $activeProviderMode")
        appendLine("Active Voice Provider: $activeProviderDetail")
        appendLine("Selected Voice: $selectedVoiceTitle ($selectedVoiceGender) | Neural=$selectedNeuralVoice")
        appendLine("Sinhala Neural Status: $sinhalaNeuralAvailable")
        appendLine("Sinhala Device TTS: $sinhalaDeviceTtsAvailable | English Device TTS: $englishDeviceTtsAvailable")
        appendLine("Device Voices: Male=$maleDeviceVoiceCount, Female=$femaleDeviceVoiceCount")
        appendLine("Last Recognition Error: $lastRecognitionError")
        appendLine("Last Recognition Success: $lastRecognitionSuccess")
        appendLine("Last TTS Error: $lastTtsError")
        appendLine("Retry Count: $retryCount | AI Timeouts: $aiTimeoutCount")
        appendLine("Last Route: $lastRoute | LocalExec=${lastLocalExecMs}ms")
        appendLine("AI TTFT=${lastAiFirstTokenMs}ms | AI Total=${lastAiTotalMs}ms")
        appendLine("TTS Synth=${lastTtsSynthMs}ms | TTS PlayStart=${lastTtsStartMs}ms")
        appendLine("Network Online: $networkOnline")
        appendLine("Background Service: $backgroundServiceRunning | Floating Orb: $floatingOrbRunning")
    }
}

data class LocalPrefs(
    val wakeWordPhrase: String = "Hey ULTRON",
    val backgroundWakeEnabled: Boolean = false,
    val floatingOrbEnabled: Boolean = false,
    val offlineModeForced: Boolean = false,
    val lockScreenNotifyEnabled: Boolean = true,
    val autoStartOnBoot: Boolean = false,
    val voiceProfile: UltronVoiceProfile = UltronVoiceProfile.JARVIS,
    val voiceProviderMode: VoiceProviderMode = VoiceProviderMode.AUTO_NEURAL_FIRST,
    val voiceResponsesEnabled: Boolean = true,
    val interruptSpeechEnabled: Boolean = true,
    val wakeWordSoundEnabled: Boolean = true,
    val preferredPronunciation: String = "ULTRON",
    val englishLocaleTag: String = "en-GB",
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 1.0f,
    val speechVolume: Float = 1.0f,
    val sinhalaVoiceName: String = "",
    val englishVoiceName: String = "",
    val autoLanguageDetect: Boolean = true,
    val recognitionRetries: Int = 2,
    val customVocabulary: String = "JARVIS, Arijit Singh, YouTube, WhatsApp, Chrome, Maps, Gmail, ULTRON",
    val preferredLanguage: PreferredLanguage = PreferredLanguage.SINHALA,
    val responseStyle: ResponseStyle = ResponseStyle.FRIENDLY,
    val memoryEnabled: Boolean = true,
    val saveHistory: Boolean = true,
    val onboardingSeen: Boolean = false,
)

@Keep
@IgnoreExtraProperties
data class UserProfile(
    @DocumentId val id: String = "",
    val userId: String = "",
    val displayName: String = "ULTRON User",
    val photoUrl: String? = null,
    val preferredLanguage: String = PreferredLanguage.SINHALA.name,
    val responseStyle: String = ResponseStyle.FRIENDLY.name,
    val wakeWordPhrase: String = "Hey ULTRON",
    val memoryEnabled: Boolean = true,
    val saveHistory: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class ConversationMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = MessageRole.USER.name,
    val text: String = "",
    val actionType: String = ToolActionType.NONE.name,
    val actionSummary: String? = null,
    val offlineSource: Boolean = false,
    @ServerTimestamp val createdAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class UltronMemory(
    @DocumentId val id: String = "",
    val userId: String = "",
    val memoryKey: String = "",
    val memoryValue: String = "",
    val category: String = MemoryCategory.PREFERENCE.name,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

@Keep
@IgnoreExtraProperties
data class CustomCommand(
    @DocumentId val id: String = "",
    val userId: String = "",
    val triggerPhrase: String = "",
    val actionType: String = ToolActionType.OPEN_APP.name,
    val target: String = "",
    val payloadText: String? = null,
    val enabled: Boolean = true,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null,
)

sealed interface UiStreamState<out T> {
    data object Loading : UiStreamState<Nothing>
    data class Success<T>(val data: T) : UiStreamState<T>
    data class Error(val message: String) : UiStreamState<Nothing>
}

object UltronRuntimeBus {
    val orbState = MutableStateFlow(OrbState.IDLE)
    val lastStatusText = MutableStateFlow("සූදානම්")
    val lastPreviewText = MutableStateFlow("")
    val taskProgressText = MutableStateFlow("")
    val taskActive = MutableStateFlow(false)
    val audioLevel = MutableStateFlow(0f)
    val wakeWordDetected = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val serviceRunning = MutableStateFlow(false)
    val servicePaused = MutableStateFlow(false)
    val overlayRunning = MutableStateFlow(false)
    val micListening = MutableStateFlow(false)
    val ttsSpeaking = MutableStateFlow(false)
    val activeVoiceName = MutableStateFlow(UltronVoiceProfile.JARVIS.title)
    val micSessionOwner = MutableStateFlow("NONE")
    val lastRecognitionError = MutableStateFlow("None")
    val lastRecognitionSuccess = MutableStateFlow("None")
    val retryCount = MutableStateFlow(0)
    val overlayCommandTrigger = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val cancelTaskTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val openVoiceCenterTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val conversationStateLabel = MutableStateFlow("IDLE")
}
