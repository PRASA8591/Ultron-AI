package com.example.ai

import com.example.core.CustomCommand
import com.example.core.PlannedAction
import com.example.core.ToolActionType
import com.example.core.UltronToolCommand
import com.example.voice.SpeechNormalizer

class OfflineCommandProcessor {

    private val normalizer = SpeechNormalizer()

    fun process(
        input: String,
        customCommands: List<CustomCommand> = emptyList(),
        activeContextApp: String = "",
    ): UltronToolCommand? {
        val text = input.trim()
        val lower = text.lowercase()
        if (lower.isEmpty()) return null

        // 0. Task cancellation ("මේක නවත්තන්න", "stop", "cancel")
        if (normalizer.isCancelCommand(text) && !containsAny(lower, "flash", "torch", "ෆ්ලෑෂ්", "ටෝච්", "music", "song", "සින්දු", "video", "වීඩියෝ")) {
            return UltronToolCommand(
                intent = "cancel_task",
                reply = "හරි, දැනට ක්‍රියාත්මක වන කාර්යය නවත්වනවා.",
                actionType = ToolActionType.CANCEL_TASK,
                offlineSource = true,
                actions = listOf(PlannedAction(type = ToolActionType.CANCEL_TASK)),
            )
        }

        // 1. Voice Selection Center ("ඔයාගේ Voice එක වෙනස් කරන්න")
        if (containsAny(lower, "change voice", "voice වෙනස්", "හඬ වෙනස්", "voice එක වෙනස්", "voice settings", "හඬ සැකසුම්")) {
            return UltronToolCommand(
                intent = "open_voice_settings",
                reply = "Voice Selection Center විවෘත කරනවා. ඔබ කැමති ULTRON හඬ තෝරන්න.",
                actionType = ToolActionType.OPEN_VOICE_SETTINGS,
                offlineSource = true,
                actions = listOf(PlannedAction(type = ToolActionType.OPEN_VOICE_SETTINGS)),
            )
        }

        // 2. Check user-defined custom commands first
        val matchedCustom = customCommands.firstOrNull { cmd ->
            cmd.enabled && cmd.triggerPhrase.isNotBlank() &&
                (lower == cmd.triggerPhrase.lowercase() || lower.contains(cmd.triggerPhrase.lowercase()))
        }
        if (matchedCustom != null) {
            val action = ToolActionType.entries.firstOrNull { it.name == matchedCustom.actionType }
                ?: ToolActionType.OPEN_APP
            val planned = PlannedAction(
                type = action,
                target = matchedCustom.target,
                message = matchedCustom.payloadText.orEmpty(),
            )
            return UltronToolCommand(
                intent = "custom_command",
                reply = "'${matchedCustom.triggerPhrase}' විධානය Offline ලෙස ක්‍රියාත්මක කරනවා.",
                actionType = action,
                target = matchedCustom.target,
                message = matchedCustom.payloadText.orEmpty(),
                requiresConfirmation = action.sensitive,
                offlineSource = true,
                actions = listOf(planned),
            )
        }

        // 3. Media playback controls (pause/resume/next/previous)
        if (containsAny(lower, "pause", "next song", "previous song", "ඊළඟ සින්දුව", "කලින් සින්දුව", "විරාම")) {
            val cmd = when {
                containsAny(lower, "pause", "විරාම") -> "pause"
                containsAny(lower, "next", "ඊළඟ", "මීළඟ") -> "next"
                containsAny(lower, "prev", "previous", "කලින්", "පෙර") -> "previous"
                else -> "toggle"
            }
            return UltronToolCommand(
                intent = "media_control",
                reply = "මාධ්‍ය පාලන විධානය ($cmd) යවනවා.",
                actionType = ToolActionType.MEDIA_CONTROL,
                target = cmd,
                offlineSource = true,
                actions = listOf(PlannedAction(type = ToolActionType.MEDIA_CONTROL, target = cmd)),
            )
        }

        // 4. YouTube search/play (direct OR contextual follow-up when activeContextApp == "youtube")
        val mentionsYouTube = containsAny(lower, "youtube", "යූටියුබ්", "u tube")
        val mentionsMusicOrVideo = containsAny(
            lower,
            "music", "song", "songs", "play", "සින්දු", "සින්දුව", "සින්දුවක්", "ගීත", "වීඩියෝ", "video", "arijit", "හොයන්න", "දාන්න", "search"
        )
        val isContextualYouTube = activeContextApp.equals("youtube", ignoreCase = true) &&
            containsAny(lower, "music", "song", "songs", "play", "සින්දු", "සින්දුව", "සින්දුවක්", "ගීත", "වීඩියෝ", "video", "arijit", "දාන්න", "හොයන්න")

        if ((mentionsYouTube && mentionsMusicOrVideo) || isContextualYouTube) {
            val cleanQuery = extractSearchQuery(text)
            val wantsPlay = containsAny(lower, "play", "දාන්න", "වාදනය")
            val finalQuery = cleanQuery.ifBlank {
                if (containsAny(lower, "arijit")) "Arijit Singh songs" else "relaxing music"
            }
            val stepType = if (wantsPlay) ToolActionType.YOUTUBE_PLAY else ToolActionType.YOUTUBE_SEARCH
            val reply = if (wantsPlay) {
                "YouTube හි '$finalQuery' වාදනය කිරීමට සූදානම් කරනවා."
            } else {
                "YouTube හි '$finalQuery' සොයමින් පවතී."
            }
            val steps = buildList {
                if (mentionsYouTube) {
                    add(PlannedAction(type = ToolActionType.OPEN_APP, target = "YouTube"))
                }
                add(PlannedAction(type = stepType, target = "YouTube", query = finalQuery))
            }
            return UltronToolCommand(
                intent = if (wantsPlay) "youtube_play" else "youtube_search",
                reply = reply,
                actionType = stepType,
                target = "YouTube",
                query = finalQuery,
                offlineSource = true,
                actions = steps,
                contextApp = "youtube",
            )
        }

        // 5. Direct Arijit Singh or Sinhala song search without explicit app name -> YouTube
        if (containsAny(lower, "arijit singh", "අරිජිත්") ||
            (containsAny(lower, "සින්දුවක්", "ගීතයක්") && containsAny(lower, "හොයන්න", "play", "දාන්න"))
        ) {
            val q = extractSearchQuery(text).ifBlank { "Arijit Singh" }
            return UltronToolCommand(
                intent = "youtube_search",
                reply = "YouTube හි '$q' සොයමින් පවතී.",
                actionType = ToolActionType.YOUTUBE_SEARCH,
                target = "YouTube",
                query = q,
                offlineSource = true,
                actions = listOf(
                    PlannedAction(type = ToolActionType.YOUTUBE_SEARCH, target = "YouTube", query = q)
                ),
                contextApp = "youtube",
            )
        }

        // 6. Google Maps search & navigation
        if (containsAny(lower, "maps", "map", "සිතියම්", "navigate", "navigation", "පාර", "මඟපෙන්ව")) {
            val place = text
                .replace(Regex("(?i)(hey\\s+)?ultron|google\\s*maps?|maps?|navigate\\s*to|directions?\\s*to|search|සිතියම්|හි|වෙත|පාර|මඟපෙන්වන්න|හොයන්න"), "")
                .trim()
            if (place.isNotEmpty()) {
                val isNav = containsAny(lower, "navigate", "direction", "පාර", "මඟපෙන්ව")
                val action = if (isNav) ToolActionType.MAPS_NAVIGATE else ToolActionType.MAPS_SEARCH
                return UltronToolCommand(
                    intent = action.name.lowercase(),
                    reply = if (isNav) "'$place' වෙත Google Maps මඟපෙන්වීම ආරම්භ කරනවා." else "Google Maps හි '$place' සොයමින් පවතී.",
                    actionType = action,
                    target = "Maps",
                    query = place,
                    offlineSource = true,
                    actions = listOf(PlannedAction(type = action, target = "Maps", query = place)),
                    contextApp = "maps",
                )
            }
        }

        // 7. Chrome / Web search
        if (containsAny(lower, "chrome", "ක්‍රෝම්") && containsAny(lower, "search", "find", "google", "හොයන්න", "සොයන්න")) {
            val q = text
                .replace(Regex("(?i)(hey\\s+)?ultron|chrome|search|find|on|in|for|ක්‍රෝම්|හි|හොයන්න|සොයන්න"), "")
                .trim()
            if (q.isNotEmpty()) {
                return UltronToolCommand(
                    intent = "chrome_search",
                    reply = "Chrome හි '$q' සොයමින් පවතී.",
                    actionType = ToolActionType.CHROME_SEARCH,
                    target = "Chrome",
                    query = q,
                    offlineSource = true,
                    actions = listOf(PlannedAction(type = ToolActionType.CHROME_SEARCH, target = "Chrome", query = q)),
                    contextApp = "chrome",
                )
            }
        }

        // 8. Camera photo / video
        if (containsAny(lower, "camera", "කැමරා", "selfie", "සෙල්ෆි", "take a photo", "ඡායාරූප")) {
            val isVideo = containsAny(lower, "video", "වීඩියෝ", "record")
            val mode = if (isVideo) "video" else "photo"
            return UltronToolCommand(
                intent = "open_camera",
                reply = if (isVideo) "වීඩියෝ කැමරාව විවෘත කරනවා." else "කැමරාව විවෘත කරනවා.",
                actionType = ToolActionType.OPEN_CAMERA,
                target = mode,
                offlineSource = true,
                actions = listOf(PlannedAction(type = ToolActionType.OPEN_CAMERA, target = mode)),
                contextApp = "camera",
            )
        }

        // 9. Flashlight
        if (containsAny(lower, "flash", "torch", "ෆ්ලෑෂ්", "ටෝච්", "ලයිට්")) {
            return if (containsAny(lower, "off", "stop", "නිව", "වහ", "ඕෆ්")) {
                UltronToolCommand(
                    intent = "torch_off",
                    reply = "ෆ්ලෑෂ්ලයිට් එක නිවා දමනවා.",
                    actionType = ToolActionType.TORCH_OFF,
                    offlineSource = true,
                )
            } else {
                UltronToolCommand(
                    intent = "torch_on",
                    reply = "ෆ්ලෑෂ්ලයිට් එක දැල්වුවා.",
                    actionType = ToolActionType.TORCH_ON,
                    offlineSource = true,
                )
            }
        }

        // 10. Volume
        if (containsAny(lower, "volume", "sound", "ශබ්ද", "සද්ද", "වොලියුම්")) {
            val number = Regex("\\b(\\d{1,3})\\b").find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()
            return when {
                containsAny(lower, "mute", "silent", "නිශ්ශබ්ද", "මියුට්") ->
                    UltronToolCommand("volume_mute", "ශබ්දය නිශ්ශබ්ද කළා.", ToolActionType.VOLUME_MUTE, offlineSource = true)
                number != null && number in 0..100 ->
                    UltronToolCommand("volume_set", "ශබ්දය $number% ලෙස සකසනවා.", ToolActionType.VOLUME_SET, numericValue = number, offlineSource = true)
                containsAny(lower, "down", "low", "අඩු", "පහළ") ->
                    UltronToolCommand("volume_down", "ශබ්දය අඩු කළා.", ToolActionType.VOLUME_DOWN, offlineSource = true)
                else ->
                    UltronToolCommand("volume_up", "ශබ්දය වැඩි කළා.", ToolActionType.VOLUME_UP, offlineSource = true)
            }
        }

        // 11. Battery
        if (containsAny(lower, "battery", "බැටරි", "චාජ්", "charge")) {
            return UltronToolCommand(
                intent = "battery_info",
                reply = "බැටරි තොරතුරු පරීක්ෂා කරමින් පවතී.",
                actionType = ToolActionType.BATTERY_INFO,
                offlineSource = true,
            )
        }

        // 12. Date & Time
        if (containsAny(lower, "time", "date", "වේලාව", "වෙලාව", "දිනය", "අද")) {
            return UltronToolCommand(
                intent = "date_time",
                reply = "දැනට තියෙන දිනය සහ වේලාව පරීක්ෂා කරනවා.",
                actionType = ToolActionType.DATE_TIME,
                offlineSource = true,
            )
        }

        // 13. Settings shortcuts
        if (containsAny(lower, "wifi", "wi-fi", "වයිෆයි")) {
            return UltronToolCommand("open_settings", "Wi-Fi සැකසුම් විවෘත කරනවා.", ToolActionType.OPEN_SETTINGS, target = "wifi", offlineSource = true)
        }
        if (containsAny(lower, "bluetooth", "බ්ලූටූත්")) {
            return UltronToolCommand("open_settings", "Bluetooth සැකසුම් විවෘත කරනවා.", ToolActionType.OPEN_SETTINGS, target = "bluetooth", offlineSource = true)
        }
        if (containsAny(lower, "brightness", "දීප්ති", "display")) {
            val number = Regex("\\b(\\d{1,3})\\b").find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()
            return if (number != null && number in 5..100) {
                UltronToolCommand("brightness_set", "දීප්තිය $number% ලෙස සකසනවා.", ToolActionType.BRIGHTNESS_SET, numericValue = number, offlineSource = true)
            } else {
                UltronToolCommand("open_settings", "Display සැකසුම් විවෘත කරනවා.", ToolActionType.OPEN_SETTINGS, target = "display", offlineSource = true)
            }
        }
        if (containsAny(lower, "settings", "සැකසුම්")) {
            return UltronToolCommand("open_settings", "Android සැකසුම් විවෘත කරනවා.", ToolActionType.OPEN_SETTINGS, target = "main", offlineSource = true)
        }

        // 14. Quick App launches (with context tracking)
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
            if (keys.any { lower.contains(it) }) {
                if (appName == "WhatsApp" && containsAny(lower, "message", "පණිවිඩ", "කියන්න", "යවන්න", "send", "msg")) {
                    val body = text
                        .replace(Regex("(?i)(hey\\s+)?ultron|whatsapp|වට්ස්ඇප්|එකෙන්|message|msg|පණිවිඩයක්|පණිවිඩ|යවන්න|send|කරන්න"), "")
                        .trim()
                        .ifBlank { "ආයුබෝවන්!" }
                    return UltronToolCommand(
                        intent = "whatsapp_message",
                        reply = "WhatsApp පණිවිඩය සූදානම් කරන්නද?",
                        actionType = ToolActionType.WHATSAPP_MESSAGE,
                        target = "",
                        message = body,
                        requiresConfirmation = true,
                        offlineSource = true,
                        contextApp = "whatsapp",
                    )
                }
                return UltronToolCommand(
                    intent = "open_app",
                    reply = "$appName විවෘත කරනවා.",
                    actionType = ToolActionType.OPEN_APP,
                    target = appName,
                    offlineSource = true,
                    contextApp = appName.lowercase(),
                )
            }
        }

        // 15. Basic offline call intent
        if (containsAny(lower, "call", "කෝල්", "ඇමතුම", "ඇමතුම්")) {
            val candidate = text
                .replace(Regex("(?i)(hey\\s+)?ultron|call|කෝල් එකක් ගන්න|කෝල් කරන්න|කෝල්|ඇමතුමක් ගන්න|ගන්න|ට|වෙත|කරන්න"), "")
                .trim()
            if (candidate.isNotEmpty()) {
                return UltronToolCommand(
                    intent = "call_contact",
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

    private fun extractSearchQuery(raw: String): String {
        return raw
            .replace(
                Regex("(?i)(hey\\s+)?ultron[,!.]?|on\\s+youtube|in\\s+youtube|youtube|යූටියුබ්|එකේ|එකට|දැන්\\s+මට|මට|play|search|find|කරන්න|දාන්න|හොයන්න|සොයන්න|ගේ|ගෙ"),
                " "
            )
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun containsAny(text: String, vararg terms: String): Boolean =
        terms.any { term -> text.contains(term) }
}
