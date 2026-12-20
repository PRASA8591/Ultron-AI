package com.example.ai

import com.example.core.CustomCommand
import com.example.core.PlannedAction
import com.example.core.ToolActionType
import com.example.core.UltronToolCommand
import com.example.voice.SpeechNormalizer

/**
 * Engine A – Fast Local Command Engine.
 * Executes clear Android commands immediately (<500ms, zero Gemini dependency, works offline).
 * Normalizes Sinhala, English, and mixed spoken Sri Lankan expressions into canonical intents.
 */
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

        // 0. Task cancellation ("මේක නවත්තන්න", "නෑ ඒක නවත්තන්න", "stop", "cancel")
        if (normalizer.isCancelCommand(text) && !containsAny(lower, "flash", "torch", "ෆ්ලෑෂ්", "ටෝච්", "music", "song", "සින්දු", "video", "වීඩියෝ")) {
            return UltronToolCommand(
                intent = "CANCEL_TASK",
                reply = "හරි, දැනට ක්‍රියාත්මක වන කාර්යය නවත්වනවා.",
                actionType = ToolActionType.CANCEL_TASK,
                offlineSource = true,
                actions = listOf(PlannedAction(type = ToolActionType.CANCEL_TASK)),
            )
        }

        // 1. Voice Selection Center ("ඔයාගේ Voice එක වෙනස් කරන්න")
        if (containsAny(lower, "change voice", "voice වෙනස්", "හඬ වෙනස්", "voice එක වෙනස්", "voice settings", "හඬ සැකසුම්")) {
            return UltronToolCommand(
                intent = "OPEN_VOICE_SETTINGS",
                reply = "Voice Selection Center විවෘත කරනවා. ඔබ කැමති පිරිමි AI හඬ තෝරන්න.",
                actionType = ToolActionType.OPEN_VOICE_SETTINGS,
                offlineSource = true,
                actions = listOf(PlannedAction(type = ToolActionType.OPEN_VOICE_SETTINGS)),
            )
        }

        // 2. User-defined custom commands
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
                intent = "CUSTOM_COMMAND",
                reply = "'${matchedCustom.triggerPhrase}' විධානය ක්‍රියාත්මක කරනවා.",
                actionType = action,
                target = matchedCustom.target,
                message = matchedCustom.payloadText.orEmpty(),
                requiresConfirmation = action.sensitive,
                offlineSource = true,
                actions = listOf(planned),
            )
        }

        // 3. Flashlight ON / OFF / TOGGLE (Canonical intents: FLASHLIGHT_ON, FLASHLIGHT_OFF, FLASHLIGHT_TOGGLE)
        if (containsAny(lower, "flash", "torch", "ෆ්ලෑෂ්", "ෆ්ලෙෂ්", "ටෝච්", "ලයිට්")) {
            val isToggle = containsAny(lower, "toggle", "මාරු")
            val isOff = containsAny(lower, "off", "ඕෆ්", "ඔෆ්", "නිව", "වහ", "stop", "close", "disable")
            return when {
                isToggle -> UltronToolCommand(
                    intent = "FLASHLIGHT_TOGGLE",
                    reply = "ෆ්ලෑෂ්ලයිට් එක මාරු කරනවා.",
                    actionType = ToolActionType.TORCH_TOGGLE,
                    offlineSource = true,
                    actions = listOf(PlannedAction(ToolActionType.TORCH_TOGGLE)),
                )
                isOff -> UltronToolCommand(
                    intent = "FLASHLIGHT_OFF",
                    reply = "ෆ්ලෑෂ්ලයිට් එක නිවා දමනවා.",
                    actionType = ToolActionType.TORCH_OFF,
                    offlineSource = true,
                    actions = listOf(PlannedAction(ToolActionType.TORCH_OFF)),
                )
                else -> UltronToolCommand(
                    intent = "FLASHLIGHT_ON",
                    reply = "ෆ්ලෑෂ්ලයිට් එක දැල්වුවා.",
                    actionType = ToolActionType.TORCH_ON,
                    offlineSource = true,
                    actions = listOf(PlannedAction(ToolActionType.TORCH_ON)),
                )
            }
        }

        // 4. Media playback controls (pause/resume/next/previous)
        if (containsAny(lower, "pause", "resume", "next song", "previous song", "ඊළඟ සින්දුව", "කලින් සින්දුව", "විරාම")) {
            val cmd = when {
                containsAny(lower, "pause", "විරාම") -> "pause"
                containsAny(lower, "resume") -> "resume"
                containsAny(lower, "next", "ඊළඟ", "මීළඟ") -> "next"
                containsAny(lower, "prev", "previous", "කලින්", "පෙර") -> "previous"
                else -> "toggle"
            }
            return UltronToolCommand(
                intent = "MEDIA_CONTROL",
                reply = "මාධ්‍ය පාලන විධානය ($cmd) යවනවා.",
                actionType = ToolActionType.MEDIA_CONTROL,
                target = cmd,
                offlineSource = true,
                actions = listOf(PlannedAction(type = ToolActionType.MEDIA_CONTROL, target = cmd)),
            )
        }

        // 5. YouTube Intelligence (open vs ask song vs search artist/song)
        val mentionsYouTube = containsAny(lower, "youtube", "යූටියුබ්", "යුටියුබ්", "u tube")
        val mentionsMusicOrVideo = containsAny(
            lower,
            "music", "song", "songs", "play", "සින්දු", "සින්දුව", "සින්දුවක්", "ගීත", "ගීතයක්", "වීඩියෝ", "video", "arijit", "හොයන්න", "සොයන්න", "දාන්න", "search"
        )
        val isContextualYouTube = activeContextApp.equals("youtube", ignoreCase = true) &&
            containsAny(lower, "music", "song", "songs", "play", "සින්දු", "සින්දුව", "සින්දුවක්", "ගීත", "ගීතයක්", "වීඩියෝ", "video", "arijit", "දාන්න", "හොයන්න")

        if ((mentionsYouTube && mentionsMusicOrVideo) || isContextualYouTube ||
            containsAny(lower, "arijit singh", "අරිජිත්") ||
            (containsAny(lower, "සින්දුවක්", "ගීතයක්") && containsAny(lower, "play", "දාන්න", "හොයන්න", "සොයන්න"))
        ) {
            val cleanQuery = extractSearchQuery(text)
            val wantsPlay = containsAny(lower, "play", "දාන්න", "වාදනය")
            val isGenericNoSong = cleanQuery.isEmpty() ||
                listOf("සින්දුවක්", "සින්දු", "ගීතයක්", "ගීත", "song", "songs", "music", "video", "වීඩියෝ").any {
                    cleanQuery.equals(it, ignoreCase = true)
                }

            // If user said "YouTube එකෙන් සින්දුවක් Play කරන්න." without specifying a song or artist,
            // ask which song naturally instead of randomly launching relaxing music!
            if (isGenericNoSong && !containsAny(lower, "ජනප්‍රිය", "popular", "trending", "hit", "relaxing")) {
                return UltronToolCommand(
                    intent = "YOUTUBE_ASK_SONG",
                    reply = "හරි. මොන සින්දුවද අහන්න ඕනේ?",
                    actionType = ToolActionType.CLARIFY,
                    target = "YouTube",
                    offlineSource = true,
                    needsClarification = true,
                    actions = emptyList(),
                    contextApp = "youtube",
                )
            }

            val finalQuery = when {
                containsAny(lower, "ජනප්‍රිය", "popular", "trending", "hit") && cleanQuery.isEmpty() ->
                    "trending hit songs"
                cleanQuery.isBlank() && containsAny(lower, "arijit", "අරිජිත්") ->
                    "Arijit Singh popular songs"
                cleanQuery.isNotBlank() && containsAny(lower, "arijit", "අරිජිත්") && cleanQuery.split(" ").size <= 2 ->
                    "Arijit Singh popular songs"
                else -> cleanQuery.ifBlank { "Arijit Singh popular songs" }
            }

            val stepType = if (wantsPlay) ToolActionType.YOUTUBE_PLAY else ToolActionType.YOUTUBE_SEARCH
            val reply = if (wantsPlay) {
                "YouTube හි '$finalQuery' වාදනය කිරීමට සොයනවා."
            } else {
                "YouTube හි '$finalQuery' සොයමින් පවතී."
            }
            return UltronToolCommand(
                intent = if (wantsPlay) "YOUTUBE_PLAY" else "YOUTUBE_SEARCH",
                reply = reply,
                actionType = stepType,
                target = "YouTube",
                query = finalQuery,
                offlineSource = true,
                actions = listOf(PlannedAction(type = stepType, target = "YouTube", query = finalQuery)),
                contextApp = "youtube",
            )
        }

        // 6. Settings shortcuts (Bluetooth, Wi-Fi, Brightness, Display, Sound, Main Settings)
        if (containsAny(lower, "wifi", "wi-fi", "වයිෆයි")) {
            return UltronToolCommand("OPEN_SETTINGS", "Wi-Fi සැකසුම් විවෘත කරනවා.", ToolActionType.OPEN_SETTINGS, target = "wifi", offlineSource = true)
        }
        if (containsAny(lower, "bluetooth", "බ්ලූටූත්", "බ්ලුටූත්")) {
            return UltronToolCommand("OPEN_SETTINGS", "Bluetooth සැකසුම් විවෘත කරනවා.", ToolActionType.OPEN_SETTINGS, target = "bluetooth", offlineSource = true)
        }
        if (containsAny(lower, "brightness", "දීප්ති", "display")) {
            val number = Regex("\\b(\\d{1,3})\\b").find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()
            return if (number != null && number in 5..100) {
                UltronToolCommand("BRIGHTNESS_SET", "දීප්තිය $number% ලෙස සකසනවා.", ToolActionType.BRIGHTNESS_SET, numericValue = number, offlineSource = true)
            } else {
                UltronToolCommand("OPEN_SETTINGS", "Display සැකසුම් විවෘත කරනවා.", ToolActionType.OPEN_SETTINGS, target = "display", offlineSource = true)
            }
        }
        if (containsAny(lower, "settings", "සැකසුම්")) {
            return UltronToolCommand("OPEN_SETTINGS", "Android සැකසුම් විවෘත කරනවා.", ToolActionType.OPEN_SETTINGS, target = "main", offlineSource = true)
        }

        // 7. Google Maps search & navigation
        if (containsAny(lower, "maps", "map", "සිතියම්", "navigate", "navigation", "පාර", "මඟපෙන්ව")) {
            val place = text
                .replace(Regex("(?i)(hey\\s+)?ultron|google\\s*maps?|maps?|navigate\\s*to|directions?\\s*to|search|සිතියම්|හි|වෙත|පාර|මඟපෙන්වන්න|හොයන්න"), "")
                .trim()
            if (place.isNotEmpty()) {
                val isNav = containsAny(lower, "navigate", "direction", "පාර", "මඟපෙන්ව")
                val action = if (isNav) ToolActionType.MAPS_NAVIGATE else ToolActionType.MAPS_SEARCH
                return UltronToolCommand(
                    intent = action.name,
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

        // 8. Chrome / Web search
        if (containsAny(lower, "chrome", "ක්‍රෝම්") && containsAny(lower, "search", "find", "google", "හොයන්න", "සොයන්න")) {
            val q = text
                .replace(Regex("(?i)(hey\\s+)?ultron|chrome|search|find|on|in|for|ක්‍රෝම්|හි|හොයන්න|සොයන්න"), "")
                .trim()
            if (q.isNotEmpty()) {
                return UltronToolCommand(
                    intent = "CHROME_SEARCH",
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

        // 9. Camera photo / video
        if (containsAny(lower, "camera", "කැමරා", "selfie", "සෙල්ෆි", "take a photo", "ඡායාරූප")) {
            val isVideo = containsAny(lower, "video", "වීඩියෝ", "record")
            val mode = if (isVideo) "video" else "photo"
            return UltronToolCommand(
                intent = "OPEN_CAMERA",
                reply = if (isVideo) "වීඩියෝ කැමරාව විවෘත කරනවා." else "කැමරාව විවෘත කරනවා.",
                actionType = ToolActionType.OPEN_CAMERA,
                target = mode,
                offlineSource = true,
                actions = listOf(PlannedAction(type = ToolActionType.OPEN_CAMERA, target = mode)),
                contextApp = "camera",
            )
        }

        // 10. Volume
        if (containsAny(lower, "volume", "sound", "ශබ්ද", "සද්ද", "වොලියුම්")) {
            val number = Regex("\\b(\\d{1,3})\\b").find(lower)?.groupValues?.getOrNull(1)?.toIntOrNull()
            return when {
                containsAny(lower, "mute", "silent", "නිශ්ශබ්ද", "මියුට්") ->
                    UltronToolCommand("VOLUME_MUTE", "ශබ්දය නිශ්ශබ්ද කළා.", ToolActionType.VOLUME_MUTE, offlineSource = true)
                number != null && number in 0..100 ->
                    UltronToolCommand("VOLUME_SET", "ශබ්දය $number% ලෙස සකසනවා.", ToolActionType.VOLUME_SET, numericValue = number, offlineSource = true)
                containsAny(lower, "down", "low", "අඩු", "පහළ") ->
                    UltronToolCommand("VOLUME_DOWN", "ශබ්දය අඩු කළා.", ToolActionType.VOLUME_DOWN, offlineSource = true)
                else ->
                    UltronToolCommand("VOLUME_UP", "ශබ්දය වැඩි කළා.", ToolActionType.VOLUME_UP, offlineSource = true)
            }
        }

        // 11. Battery
        if (containsAny(lower, "battery", "බැටරි", "චාජ්", "charge")) {
            return UltronToolCommand(
                intent = "BATTERY_INFO",
                reply = "බැටරි තොරතුරු පරීක්ෂා කරමින් පවතී.",
                actionType = ToolActionType.BATTERY_INFO,
                offlineSource = true,
            )
        }

        // 12. Device Info
        if (containsAny(lower, "device info", "phone info", "model", "android version", "දුරකථන තොරතුරු", "ෆෝන් තොරතුරු")) {
            return UltronToolCommand(
                intent = "DEVICE_INFO",
                reply = "උපාංග තොරතුරු පරීක්ෂා කරමින් පවතී.",
                actionType = ToolActionType.DEVICE_INFO,
                offlineSource = true,
            )
        }

        // 13. Date & Time
        if (containsAny(lower, "time", "date", "වේලාව", "වෙලාව", "දිනය", "අද දිනය")) {
            return UltronToolCommand(
                intent = "DATE_TIME",
                reply = "දැනට තියෙන දිනය සහ වේලාව පරීක්ෂා කරනවා.",
                actionType = ToolActionType.DATE_TIME,
                offlineSource = true,
            )
        }

        // 14. Quick App launches (with context tracking)
        val appMap = listOf(
            listOf("youtube", "යූටියුබ්", "යුටියුබ්") to "YouTube",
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
                        intent = "WHATSAPP_MESSAGE",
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
                    intent = "OPEN_APP",
                    reply = "$appName විවෘත කරනවා.",
                    actionType = ToolActionType.OPEN_APP,
                    target = appName,
                    offlineSource = true,
                    contextApp = appName.lowercase(),
                )
            }
        }

        // 15. Basic offline call intent (requires confirmation before calling)
        if (containsAny(lower, "call", "කෝල්", "ඇමතුම", "ඇමතුම්")) {
            val candidate = text
                .replace(Regex("(?i)(hey\\s+)?ultron|call|කෝල් එකක් ගන්න|කෝල් කරන්න|කෝල්|ඇමතුමක් ගන්න|ගන්න|එකක්|වෙත|කරන්න"), "")
                .replace(Regex("ට\\b"), "")
                .trim()
            if (candidate.isNotEmpty()) {
                return UltronToolCommand(
                    intent = "CALL_CONTACT",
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
                Regex("(?i)(hey\\s+)?ultron[,!.]?|on\\s+youtube|in\\s+youtube|youtube|යූටියුබ්|යුටියුබ්|එකේ|එකෙන්|එකට|එක|දැන්\\s+මට|මට|play|search|find|කරන්න|දාන්න|හොයන්න|සොයන්න|අහන්න|ගේ|ගෙ|සින්දුවක්|සින්දුව|සින්දු|ගීතයක්|ගීත|song|songs|music|video|වීඩියෝ"),
                " "
            )
            .replace(Regex("[.,!?]+"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun containsAny(text: String, vararg terms: String): Boolean =
        terms.any { term -> text.contains(term) }
}
