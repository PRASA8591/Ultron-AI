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

enum class UltronVoiceProfile(
    val title: String,
    val titleSi: String,
    val descriptionSi: String,
    val rateMultiplier: Float,
    val pitchMultiplier: Float,
    val volumeMultiplier: Float,
    val preferMale: Boolean,
    val preferNetwork: Boolean,
    val preferSynthetic: Boolean,
) {
    ORIGINAL(
        title = "ULTRON ORIGINAL",
        titleSi = "ගැඹුරු AI හඬ",
        descriptionSi = "ශාන්ත, බලවත්, බුද්ධිමත් හා සිනමාත්මක පිරිමි AI හඬ.",
        rateMultiplier = 0.90f,
        pitchMultiplier = 0.72f,
        volumeMultiplier = 1.0f,
        preferMale = true,
        preferNetwork = true,
        preferSynthetic = false,
    ),
    COMMANDER(
        title = "ULTRON COMMANDER",
        titleSi = "නායකත්ව හඬ",
        descriptionSi = "විශ්වාසයෙන් යුත් පැහැදිලි, තදබල අණදෙන පිරිමි හඬ.",
        rateMultiplier = 0.96f,
        pitchMultiplier = 0.65f,
        volumeMultiplier = 1.0f,
        preferMale = true,
        preferNetwork = true,
        preferSynthetic = false,
    ),
    ASSISTANT(
        title = "ULTRON ASSISTANT",
        titleSi = "මිත්‍රශීලී සහායක",
        descriptionSi = "ස්වාභාවික, සුමට හා සුහදශීලී එදිනෙදා සංවාද හඬ.",
        rateMultiplier = 1.04f,
        pitchMultiplier = 0.96f,
        volumeMultiplier = 0.95f,
        preferMale = true,
        preferNetwork = false,
        preferSynthetic = false,
    ),
    NEURAL(
        title = "ULTRON NEURAL",
        titleSi = "කෘත්‍රිම AI චරිතය",
        descriptionSi = "අනාගතමය electronic-neural ශෛලියක් ඇති පැහැදිලි AI හඬ.",
        rateMultiplier = 1.08f,
        pitchMultiplier = 1.12f,
        volumeMultiplier = 1.0f,
        preferMale = false,
        preferNetwork = true,
        preferSynthetic = true,
    ),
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
    VOLUME_UP("ශබ්දය වැඩි කිරීම"),
    VOLUME_DOWN("ශබ්දය අඩු කිරීම"),
    VOLUME_SET("ශබ්දය සැකසීම"),
    VOLUME_MUTE("ශබ්දය නිශ්ශබ්ද කිරීම"),
    BRIGHTNESS_SET("දීප්තිය සැකසීම"),
    BATTERY_INFO("බැටරි තොරතුරු"),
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
)

data class LocalPrefs(
    val wakeWordPhrase: String = "Hey ULTRON",
    val backgroundWakeEnabled: Boolean = false,
    val floatingOrbEnabled: Boolean = false,
    val offlineModeForced: Boolean = false,
    val lockScreenNotifyEnabled: Boolean = true,
    val autoStartOnBoot: Boolean = false,
    val voiceProfile: UltronVoiceProfile = UltronVoiceProfile.ORIGINAL,
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 1.0f,
    val speechVolume: Float = 1.0f,
    val sinhalaVoiceName: String = "",
    val englishVoiceName: String = "",
    val autoLanguageDetect: Boolean = true,
    val recognitionRetries: Int = 1,
    val customVocabulary: String = "Arijit Singh, YouTube, WhatsApp, Chrome, Maps, Gmail, ULTRON",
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
    val overlayCommandTrigger = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val cancelTaskTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val openVoiceCenterTrigger = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
}
