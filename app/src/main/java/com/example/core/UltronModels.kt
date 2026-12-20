package com.example.core

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class OrbState {
    IDLE,
    LISTENING,
    THINKING,
    SPEAKING,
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
    CALL_CONTACT("දුරකථන ඇමතුම", sensitive = true),
    WHATSAPP_MESSAGE("WhatsApp පණිවිඩය", sensitive = true),
    SMS_MESSAGE("SMS පණිවිඩය", sensitive = true),
    WEB_SEARCH("වෙබ් සෙවුම"),
    REMEMBER_FACT("මතකයේ සුරැකීම"),
    RUN_CUSTOM_COMMAND("Custom විධානය"),
}

data class UltronToolCommand(
    val reply: String,
    val actionType: ToolActionType = ToolActionType.NONE,
    val target: String = "",
    val message: String = "",
    val numericValue: Int? = null,
    val requiresConfirmation: Boolean = actionType.sensitive,
    val offlineSource: Boolean = false,
)

data class PendingConfirmation(
    val command: UltronToolCommand,
    val resolvedName: String = "",
    val resolvedPhone: String = "",
    val descriptionSi: String = "",
)

data class ContactMatch(
    val name: String,
    val phoneNumber: String,
)

data class LocalPrefs(
    val wakeWordPhrase: String = "Hey ULTRON",
    val backgroundWakeEnabled: Boolean = false,
    val floatingOrbEnabled: Boolean = false,
    val offlineModeForced: Boolean = false,
    val lockScreenNotifyEnabled: Boolean = true,
    val autoStartOnBoot: Boolean = false,
    val speechRate: Float = 1.0f,
    val speechPitch: Float = 1.0f,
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
    val orbState = kotlinx.coroutines.flow.MutableStateFlow(OrbState.IDLE)
    val lastStatusText = kotlinx.coroutines.flow.MutableStateFlow("සූදානම්")
    val audioLevel = kotlinx.coroutines.flow.MutableStateFlow(0f)
    val wakeWordDetected = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 4)
    val serviceRunning = kotlinx.coroutines.flow.MutableStateFlow(false)
    val servicePaused = kotlinx.coroutines.flow.MutableStateFlow(false)
    val overlayRunning = kotlinx.coroutines.flow.MutableStateFlow(false)
    val micListening = kotlinx.coroutines.flow.MutableStateFlow(false)
    val overlayCommandTrigger = kotlinx.coroutines.flow.MutableSharedFlow<String>(extraBufferCapacity = 4)
}
