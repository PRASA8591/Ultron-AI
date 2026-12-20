package com.example.ai

import com.example.core.CustomCommand
import com.example.core.ToolActionType
import com.example.core.UltronToolCommand

class OfflineCommandProcessor {

    fun process(input: String, customCommands: List<CustomCommand> = emptyList()): UltronToolCommand? {
        val text = input.trim()
        val lower = text.lowercase()
        if (lower.isEmpty()) return null

        // 1. Check user-defined custom commands first
        val matchedCustom = customCommands.firstOrNull { cmd ->
            cmd.enabled && cmd.triggerPhrase.isNotBlank() &&
                (lower == cmd.triggerPhrase.lowercase() || lower.contains(cmd.triggerPhrase.lowercase()))
        }
        if (matchedCustom != null) {
            val action = ToolActionType.entries.firstOrNull { it.name == matchedCustom.actionType }
                ?: ToolActionType.OPEN_APP
            return UltronToolCommand(
                reply = "'${matchedCustom.triggerPhrase}' විධානය Offline ලෙස ක්‍රියාත්මක කරනවා.",
                actionType = action,
                target = matchedCustom.target,
                message = matchedCustom.payloadText.orEmpty(),
                requiresConfirmation = action.sensitive,
                offlineSource = true,
            )
        }

        // 2. Flashlight
        if (containsAny(lower, "flash", "torch", "ෆ්ලෑෂ්", "ටෝච්", "ලයිට්")) {
            return if (containsAny(lower, "off", "stop", "නිව", "වහ", "ඕෆ්")) {
                UltronToolCommand(
                    reply = "ෆ්ලෑෂ්ලයිට් එක නිවා දමනවා.",
                    actionType = ToolActionType.TORCH_OFF,
                    offlineSource = true,
                )
            } else {
                UltronToolCommand(
                    reply = "ෆ්ලෑෂ්ලයිට් එක දැල්වුවා.",
                    actionType = ToolActionType.TORCH_ON,
                    offlineSource = true,
                )
            }
        }

        // 3. Volume
        if (containsAny(lower, "volume", "sound", "ශබ්ද", "සද්ද", "වොලියුම්")) {
            val number = Regex("\\b(\\d{1,3})\\b").find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()
            return when {
                containsAny(lower, "mute", "silent", "නිශ්ශබ්ද", "මියුට්") ->
                    UltronToolCommand("ශබ්දය නිශ්ශබ්ද කළා.", ToolActionType.VOLUME_MUTE, offlineSource = true)
                number != null && number in 0..100 ->
                    UltronToolCommand("ශබ්දය $number% ලෙස සකසනවා.", ToolActionType.VOLUME_SET, numericValue = number, offlineSource = true)
                containsAny(lower, "down", "low", "අඩු", "පහළ") ->
                    UltronToolCommand("ශබ්දය අඩු කළා.", ToolActionType.VOLUME_DOWN, offlineSource = true)
                else ->
                    UltronToolCommand("ශබ්දය වැඩි කළා.", ToolActionType.VOLUME_UP, offlineSource = true)
            }
        }

        // 4. Battery
        if (containsAny(lower, "battery", "බැටරි", "චාජ්", "charge")) {
            return UltronToolCommand(
                reply = "බැටරි තොරතුරු පරීක්ෂා කරමින් පවතී.",
                actionType = ToolActionType.BATTERY_INFO,
                offlineSource = true,
            )
        }

        // 5. Date & Time
        if (containsAny(lower, "time", "date", "වේලාව", "වෙලාව", "දිනය", "අද")) {
            return UltronToolCommand(
                reply = "දැනට තියෙන දිනය සහ වේලාව පරීක්ෂා කරනවා.",
                actionType = ToolActionType.DATE_TIME,
                offlineSource = true,
            )
        }

        // 6. Settings shortcuts
        if (containsAny(lower, "wifi", "wi-fi", "වයිෆයි")) {
            return UltronToolCommand("Wi-Fi සැකසුම් විවෘත කරනවා.", ToolActionType.OPEN_SETTINGS, target = "wifi", offlineSource = true)
        }
        if (containsAny(lower, "bluetooth", "බ්ලූටූත්")) {
            return UltronToolCommand("Bluetooth සැකසුම් විවෘත කරනවා.", ToolActionType.OPEN_SETTINGS, target = "bluetooth", offlineSource = true)
        }
        if (containsAny(lower, "brightness", "දීප්ති", "display")) {
            val number = Regex("\\b(\\d{1,3})\\b").find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()
            return if (number != null && number in 5..100) {
                UltronToolCommand("දීප්තිය $number% ලෙස සකසනවා.", ToolActionType.BRIGHTNESS_SET, numericValue = number, offlineSource = true)
            } else {
                UltronToolCommand("Display සැකසුම් විවෘත කරනවා.", ToolActionType.OPEN_SETTINGS, target = "display", offlineSource = true)
            }
        }
        if (containsAny(lower, "settings", "සැකසුම්")) {
            return UltronToolCommand("Android සැකසුම් විවෘත කරනවා.", ToolActionType.OPEN_SETTINGS, target = "main", offlineSource = true)
        }

        // 7. Quick App launches
        val appMap = listOf(
            listOf("youtube", "යූටියුබ්") to "YouTube",
            listOf("whatsapp", "වට්ස්ඇප්") to "WhatsApp",
            listOf("facebook", "ෆේස්බුක්") to "Facebook",
            listOf("messenger", "මැසෙන්ජර්") to "Messenger",
            listOf("gmail", "ජීමේල්") to "Gmail",
            listOf("chrome", "ක්‍රෝම්") to "Chrome",
            listOf("maps", "සිතියම්") to "Maps",
            listOf("telegram", "ටෙලිග්‍රෑම්") to "Telegram",
            listOf("spotify") to "Spotify",
        )
        for ((keys, appName) in appMap) {
            if (keys.any { lower.contains(it) } &&
                containsAny(lower, "open", "launch", "start", "විවෘත", "ඕපන්", "දාන්න", "යන්න", "ගන්න", lower)
            ) {
                // Only auto-open on direct phrasing if not obviously asking for a WhatsApp message
                if (appName == "WhatsApp" && containsAny(lower, "message", "පණිවිඩ", "කියන්න", "යවන්න", "send", "msg")) {
                    break
                }
                return UltronToolCommand(
                    reply = "$appName විවෘත කරනවා.",
                    actionType = ToolActionType.OPEN_APP,
                    target = appName,
                    offlineSource = true,
                )
            }
        }

        // 8. Basic offline call intent
        if (containsAny(lower, "call", "කෝල්", "ඇමතුම", "ඇමතුම්")) {
            val candidate = text
                .replace(Regex("(?i)(hey\\s+)?ultron|call|කෝල් එකක් ගන්න|කෝල් කරන්න|කෝල්|ඇමතුමක් ගන්න|ගන්න|ට|වෙත"), "")
                .trim()
            if (candidate.isNotEmpty()) {
                return UltronToolCommand(
                    reply = "$candidate ට ඇමතුමක් ගන්නද?",
                    actionType = ToolActionType.CALL_CONTACT,
                    target = candidate,
                    requiresConfirmation = true,
                    offlineSource = true,
                )
            }
        }

        return null
    }

    private fun containsAny(text: String, vararg terms: String): Boolean =
        terms.any { term -> text.contains(term) }
}
