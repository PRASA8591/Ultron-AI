package com.example.core

import com.example.communication.CommunicationManager
import com.example.phonecontrol.ActionExecutionResult
import com.example.phonecontrol.PhoneControlManager

/**
 * Centralized safe command executor.
 * Gemini never executes arbitrary code or shell commands; it only returns typed ToolActionType commands.
 */
class UltronCommandManager(
    private val phoneControl: PhoneControlManager,
    private val communication: CommunicationManager,
) {
    fun buildPendingConfirmationIfNeeded(command: UltronToolCommand): PendingConfirmation? {
        if (!command.requiresConfirmation && !command.actionType.sensitive) return null
        return when (command.actionType) {
            ToolActionType.CALL_CONTACT -> {
                val match = communication.findBestContact(command.target)
                val name = match?.name ?: command.target.ifBlank { "හඳුනා නොගත්" }
                val phone = match?.phoneNumber.orEmpty()
                val note = if (phone.isNotEmpty()) {
                    "$name ($phone) වෙත ඇමතුමක් ගන්නද?"
                } else {
                    "$name සඳහා දුරකථන අංකය සොයාගත නොහැකි වුණා. Dialer තිරය විවෘත කරන්නද?"
                }
                PendingConfirmation(command, name, phone, note)
            }
            ToolActionType.WHATSAPP_MESSAGE -> {
                val match = communication.findBestContact(command.target)
                val name = match?.name ?: command.target.ifBlank { "WhatsApp" }
                val phone = match?.phoneNumber.orEmpty()
                val body = command.message.ifBlank { "ආයුබෝවන්!" }
                PendingConfirmation(
                    command.copy(message = body),
                    name,
                    phone,
                    "$name වෙත WhatsApp පණිවිඩය සූදානම් කරන්නද?\n\"$body\""
                )
            }
            ToolActionType.SMS_MESSAGE -> {
                val match = communication.findBestContact(command.target)
                val name = match?.name ?: command.target.ifBlank { "SMS" }
                val phone = match?.phoneNumber.orEmpty()
                val body = command.message.ifBlank { "ආයුබෝවන්!" }
                PendingConfirmation(
                    command.copy(message = body),
                    name,
                    phone,
                    "$name වෙත SMS පණිවිඩය සූදානම් කරන්නද?\n\"$body\""
                )
            }
            else -> null
        }
    }

    fun executeImmediate(command: UltronToolCommand): ActionExecutionResult {
        return when (command.actionType) {
            ToolActionType.NONE -> ActionExecutionResult(true, command.reply, "")
            ToolActionType.OPEN_APP -> phoneControl.openApp(command.target)
            ToolActionType.TORCH_ON -> phoneControl.setTorch(true)
            ToolActionType.TORCH_OFF -> phoneControl.setTorch(false)
            ToolActionType.VOLUME_UP -> phoneControl.adjustVolume(android.media.AudioManager.ADJUST_RAISE)
            ToolActionType.VOLUME_DOWN -> phoneControl.adjustVolume(android.media.AudioManager.ADJUST_LOWER)
            ToolActionType.VOLUME_MUTE -> phoneControl.adjustVolume(android.media.AudioManager.ADJUST_MUTE)
            ToolActionType.VOLUME_SET -> phoneControl.setVolumePercent(command.numericValue ?: 50)
            ToolActionType.BRIGHTNESS_SET -> phoneControl.setBrightnessPercent(command.numericValue ?: 60)
            ToolActionType.BATTERY_INFO -> phoneControl.getBatteryInfo()
            ToolActionType.DATE_TIME -> phoneControl.getDateTimeInfo()
            ToolActionType.OPEN_SETTINGS -> phoneControl.openSettings(command.target)
            ToolActionType.WEB_SEARCH -> phoneControl.webSearch(command.target.ifBlank { command.message })
            ToolActionType.REMEMBER_FACT -> ActionExecutionResult(
                true,
                command.reply,
                "Memory saved: ${command.target}"
            )
            ToolActionType.CALL_CONTACT -> {
                val match = communication.findBestContact(command.target)
                communication.initiateCall(
                    phoneNumber = match?.phoneNumber.orEmpty(),
                    displayName = match?.name ?: command.target,
                    allowDirectCall = true
                )
            }
            ToolActionType.WHATSAPP_MESSAGE -> {
                val match = communication.findBestContact(command.target)
                communication.prepareWhatsAppMessage(
                    phoneNumber = match?.phoneNumber.orEmpty(),
                    message = command.message,
                    displayName = match?.name ?: command.target
                )
            }
            ToolActionType.SMS_MESSAGE -> {
                val match = communication.findBestContact(command.target)
                communication.prepareSmsMessage(
                    phoneNumber = match?.phoneNumber.orEmpty(),
                    message = command.message,
                    displayName = match?.name ?: command.target
                )
            }
            ToolActionType.RUN_CUSTOM_COMMAND -> phoneControl.openApp(command.target)
        }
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
