package com.example.core

import android.media.AudioManager
import com.example.communication.CommunicationManager
import com.example.phonecontrol.ActionExecutionResult
import com.example.phonecontrol.PhoneControlManager

/**
 * Centralized safe command executor.
 * Gemini never executes arbitrary code or shell commands; it only returns typed ToolActionType steps.
 */
class UltronCommandManager(
    private val phoneControl: PhoneControlManager,
    private val communication: CommunicationManager,
) {
    fun buildPendingConfirmationIfNeeded(command: UltronToolCommand): PendingConfirmation? {
        if (!command.requiresConfirmation && !command.actionType.sensitive) return null
        return when (command.actionType) {
            ToolActionType.CALL_CONTACT -> {
                val matches = communication.findContacts(command.target)
                val first = matches.firstOrNull()
                val name = first?.name ?: command.target.ifBlank { "හඳුනා නොගත්" }
                val phone = first?.phoneNumber.orEmpty()
                val note = when {
                    matches.size > 1 ->
                        "'${command.target}' නමින් සම්බන්ධතා ${matches.size}ක් හමුවුණා. නිවැරදි කෙනා තෝරන්න."
                    phone.isNotEmpty() ->
                        "$name ($phone) වෙත ඇමතුමක් ගන්නද?"
                    else ->
                        "$name සඳහා දුරකථන අංකය සොයාගත නොහැකි වුණා. Dialer තිරය විවෘත කරන්නද?"
                }
                PendingConfirmation(
                    command = command,
                    resolvedName = name,
                    resolvedPhone = phone,
                    descriptionSi = note,
                    disambiguationOptions = if (matches.size > 1) matches else emptyList(),
                )
            }
            ToolActionType.WHATSAPP_MESSAGE -> {
                val matches = communication.findContacts(command.target)
                val first = matches.firstOrNull()
                val name = first?.name ?: command.target.ifBlank { "WhatsApp" }
                val phone = first?.phoneNumber.orEmpty()
                val body = command.message.ifBlank { "ආයුබෝවන්!" }
                val note = if (matches.size > 1) {
                    "'${command.target}' නමින් සම්බන්ධතා ${matches.size}ක් හමුවුණා. WhatsApp යැවීමට නිවැරදි කෙනා තෝරන්න."
                } else {
                    "$name වෙත WhatsApp පණිවිඩය සූදානම් කරන්නද?\n\"$body\""
                }
                PendingConfirmation(
                    command = command.copy(message = body),
                    resolvedName = name,
                    resolvedPhone = phone,
                    descriptionSi = note,
                    disambiguationOptions = if (matches.size > 1) matches else emptyList(),
                )
            }
            ToolActionType.SMS_MESSAGE -> {
                val matches = communication.findContacts(command.target)
                val first = matches.firstOrNull()
                val name = first?.name ?: command.target.ifBlank { "SMS" }
                val phone = first?.phoneNumber.orEmpty()
                val body = command.message.ifBlank { "ආයුබෝවන්!" }
                val note = if (matches.size > 1) {
                    "'${command.target}' නමින් සම්බන්ධතා ${matches.size}ක් හමුවුණා. SMS යැවීමට නිවැරදි කෙනා තෝරන්න."
                } else {
                    "$name වෙත SMS පණිවිඩය සූදානම් කරන්නද?\n\"$body\""
                }
                PendingConfirmation(
                    command = command.copy(message = body),
                    resolvedName = name,
                    resolvedPhone = phone,
                    descriptionSi = note,
                    disambiguationOptions = if (matches.size > 1) matches else emptyList(),
                )
            }
            else -> null
        }
    }

    fun executePlannedStep(action: PlannedAction): ActionExecutionResult {
        val searchQuery = action.query.ifBlank { action.target.ifBlank { action.message } }
        return when (action.type) {
            ToolActionType.NONE, ToolActionType.CLARIFY -> ActionExecutionResult(
                success = true,
                messageSi = action.message.ifBlank { "සූදානම්." },
                verification = VerificationStatus.TASK_COMPLETED,
            )
            ToolActionType.CANCEL_TASK -> ActionExecutionResult(
                success = true,
                messageSi = "කාර්යය අවලංගු කළා.",
                verification = VerificationStatus.TASK_COMPLETED,
            )
            ToolActionType.OPEN_APP, ToolActionType.RUN_CUSTOM_COMMAND ->
                phoneControl.openApp(action.target)
            ToolActionType.YOUTUBE_SEARCH ->
                phoneControl.appRegistry.youtubeSearch(searchQuery)
            ToolActionType.YOUTUBE_PLAY ->
                phoneControl.appRegistry.youtubePlay(searchQuery)
            ToolActionType.SEARCH_CONTENT -> {
                val targetLower = action.target.lowercase()
                when {
                    "youtube" in targetLower || "යූටියුබ්" in targetLower ->
                        phoneControl.appRegistry.youtubeSearch(searchQuery)
                    "map" in targetLower || "සිතියම්" in targetLower ->
                        phoneControl.appRegistry.mapsSearch(searchQuery)
                    "chrome" in targetLower || "ක්‍රෝම්" in targetLower ->
                        phoneControl.appRegistry.chromeSearch(searchQuery)
                    else -> phoneControl.webSearch(searchQuery)
                }
            }
            ToolActionType.MEDIA_CONTROL ->
                phoneControl.appRegistry.dispatchMediaControl(action.target.ifBlank { action.query })
            ToolActionType.CHROME_SEARCH ->
                phoneControl.appRegistry.chromeSearch(searchQuery)
            ToolActionType.OPEN_URL ->
                phoneControl.appRegistry.openUrl(action.target.ifBlank { action.query })
            ToolActionType.MAPS_SEARCH ->
                phoneControl.appRegistry.mapsSearch(searchQuery)
            ToolActionType.MAPS_NAVIGATE ->
                phoneControl.appRegistry.mapsNavigate(searchQuery)
            ToolActionType.COMPOSE_EMAIL ->
                phoneControl.appRegistry.composeEmail(action.target, action.message)
            ToolActionType.OPEN_CAMERA ->
                phoneControl.appRegistry.openCamera(action.target.ifBlank { action.query })
            ToolActionType.TORCH_ON -> phoneControl.setTorch(true)
            ToolActionType.TORCH_OFF -> phoneControl.setTorch(false)
            ToolActionType.TORCH_TOGGLE -> phoneControl.toggleTorch()
            ToolActionType.VOLUME_UP -> phoneControl.adjustVolume(AudioManager.ADJUST_RAISE)
            ToolActionType.VOLUME_DOWN -> phoneControl.adjustVolume(AudioManager.ADJUST_LOWER)
            ToolActionType.VOLUME_MUTE -> phoneControl.adjustVolume(AudioManager.ADJUST_MUTE)
            ToolActionType.VOLUME_SET -> phoneControl.setVolumePercent(action.numericValue ?: 50)
            ToolActionType.BRIGHTNESS_SET -> phoneControl.setBrightnessPercent(action.numericValue ?: 60)
            ToolActionType.BATTERY_INFO -> phoneControl.getBatteryInfo()
            ToolActionType.DEVICE_INFO -> phoneControl.getDeviceInfo()
            ToolActionType.DATE_TIME -> phoneControl.getDateTimeInfo()
            ToolActionType.OPEN_SETTINGS -> phoneControl.openSettings(action.target)
            ToolActionType.OPEN_VOICE_SETTINGS -> ActionExecutionResult(
                success = true,
                messageSi = "Voice Selection Center විවෘත කරමින් පවතී.",
                summary = "Open Voice Selection Center",
                verification = VerificationStatus.TASK_COMPLETED,
            )
            ToolActionType.WEB_SEARCH -> phoneControl.webSearch(searchQuery)
            ToolActionType.REMEMBER_FACT -> ActionExecutionResult(
                success = true,
                messageSi = action.message.ifBlank { "මතකයේ සුරැකුවා." },
                summary = "Memory saved: ${action.target}",
                verification = VerificationStatus.TASK_COMPLETED,
            )
            ToolActionType.CALL_CONTACT -> {
                val match = communication.findBestContact(action.target)
                communication.initiateCall(
                    phoneNumber = match?.phoneNumber.orEmpty(),
                    displayName = match?.name ?: action.target,
                    allowDirectCall = true,
                )
            }
            ToolActionType.WHATSAPP_MESSAGE -> {
                val match = communication.findBestContact(action.target)
                communication.prepareWhatsAppMessage(
                    phoneNumber = match?.phoneNumber.orEmpty(),
                    message = action.message,
                    displayName = match?.name ?: action.target,
                )
            }
            ToolActionType.SMS_MESSAGE -> {
                val match = communication.findBestContact(action.target)
                communication.prepareSmsMessage(
                    phoneNumber = match?.phoneNumber.orEmpty(),
                    message = action.message,
                    displayName = match?.name ?: action.target,
                )
            }
        }
    }

    fun executeImmediate(command: UltronToolCommand): ActionExecutionResult {
        val actions = command.effectiveActions()
        if (actions.isEmpty()) {
            return ActionExecutionResult(
                success = true,
                messageSi = command.reply,
                summary = "",
                verification = VerificationStatus.TASK_COMPLETED,
            )
        }
        return executePlannedStep(actions.first())
    }

    fun executeConfirmed(pending: PendingConfirmation): ActionExecutionResult {
        return when (pending.command.actionType) {
            ToolActionType.CALL_CONTACT -> communication.initiateCall(
                phoneNumber = pending.resolvedPhone,
                displayName = pending.resolvedName,
                allowDirectCall = true,
            )
            ToolActionType.WHATSAPP_MESSAGE -> communication.prepareWhatsAppMessage(
                phoneNumber = pending.resolvedPhone,
                message = pending.command.message,
                displayName = pending.resolvedName,
            )
            ToolActionType.SMS_MESSAGE -> communication.prepareSmsMessage(
                phoneNumber = pending.resolvedPhone,
                message = pending.command.message,
                displayName = pending.resolvedName,
            )
            else -> executeImmediate(pending.command)
        }
    }
}
