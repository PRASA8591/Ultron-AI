package com.example.phonecontrol

import android.app.SearchManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.provider.MediaStore
import android.view.KeyEvent
import com.example.core.VerificationStatus
import java.net.URLEncoder

data class SupportedAppSpec(
    val id: String,
    val displayName: String,
    val packageName: String,
    val capabilitiesSi: String,
)

/**
 * Universal Application Action Registry.
 * Executes deep-link/intent-based actions beyond simple app launching and returns
 * honest verification status distinguishing APPLICATION_LAUNCHED vs TASK_STARTED vs UNVERIFIED.
 */
class AppActionRegistry(private val context: Context) {

    val supportedApps: List<SupportedAppSpec> = listOf(
        SupportedAppSpec("youtube", "YouTube", "com.google.android.youtube", "විවෘත කිරීම, සෙවීම, Video/සින්දු සෙවුම, Media පාලනය"),
        SupportedAppSpec("whatsapp", "WhatsApp", "com.whatsapp", "විවෘත කිරීම, සම්බන්ධතා සෙවීම, පණිවිඩ සූදානම් කිරීම"),
        SupportedAppSpec("chrome", "Chrome", "com.android.chrome", "විවෘත කිරීම, වෙබ් සෙවීම, URL විවෘත කිරීම"),
        SupportedAppSpec("maps", "Google Maps", "com.google.android.apps.maps", "විවෘත කිරීම, ස්ථාන සෙවීම, මඟපෙන්වීම (Navigation)"),
        SupportedAppSpec("gmail", "Gmail", "com.google.android.gm", "විවෘත කිරීම, Email සැකසීම"),
        SupportedAppSpec("camera", "Camera", "", "ඡායාරූප හා වීඩියෝ මාදිලිය විවෘත කිරීම"),
    )

    fun isInstalled(packageName: String): Boolean {
        if (packageName.isBlank()) return true
        return context.packageManager.getLaunchIntentForPackage(packageName) != null
    }

    fun youtubeSearch(query: String): ActionExecutionResult {
        val clean = query.trim()
        if (clean.isEmpty()) {
            return ActionExecutionResult(
                success = false,
                messageSi = "YouTube හි සොයන්න අවශ්‍ය සින්දුව හෝ වීඩියෝව සඳහන් කරන්න.",
                verification = VerificationStatus.TASK_FAILED,
            )
        }
        val encoded = URLEncoder.encode(clean, "UTF-8")
        // 1. Try native YouTube search intent
        try {
            val nativeSearch = Intent(Intent.ACTION_SEARCH).apply {
                setPackage("com.google.android.youtube")
                putExtra(SearchManager.QUERY, clean)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (nativeSearch.resolveActivity(context.packageManager) != null) {
                context.startActivity(nativeSearch)
                return ActionExecutionResult(
                    success = true,
                    messageSi = "YouTube තුළ '$clean' සෙවුම් ප්‍රතිඵල විවෘත කළා.",
                    summary = "YouTube search: $clean",
                    verification = VerificationStatus.TASK_STARTED,
                )
            }
        } catch (_: Exception) {
        }
        // 2. Fallback: official YouTube search HTTPS deep link
        return try {
            val webIntent = Intent(
                Intent.ACTION_VIEW,
                Uri.parse("https://www.youtube.com/results?search_query=$encoded")
            ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (isInstalled("com.google.android.youtube")) {
                webIntent.setPackage("com.google.android.youtube")
            }
            context.startActivity(webIntent)
            ActionExecutionResult(
                success = true,
                messageSi = "YouTube හි '$clean' සෙවුම විවෘත කළා.",
                summary = "YouTube search link: $clean",
                verification = VerificationStatus.TASK_STARTED,
            )
        } catch (e: Exception) {
            try {
                val browser = Intent(
                    Intent.ACTION_VIEW,
                    Uri.parse("https://www.youtube.com/results?search_query=$encoded")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                context.startActivity(browser)
                ActionExecutionResult(
                    success = true,
                    messageSi = "Browser හි YouTube '$clean' සෙවුම විවෘත කළා.",
                    summary = "Browser YouTube search: $clean",
                    verification = VerificationStatus.TASK_STARTED,
                )
            } catch (_: Exception) {
                ActionExecutionResult(
                    success = false,
                    messageSi = "YouTube සෙවුම විවෘත කිරීමට නොහැකි වුණා.",
                    verification = VerificationStatus.TASK_FAILED,
                )
            }
        }
    }

    fun youtubePlay(query: String): ActionExecutionResult {
        val clean = query.trim().ifBlank { "relaxing music" }
        // Try official Media Play From Search intent targeting YouTube
        try {
            val playIntent = Intent(MediaStore.INTENT_ACTION_MEDIA_PLAY_FROM_SEARCH).apply {
                putExtra(MediaStore.EXTRA_MEDIA_FOCUS, "vnd.android.cursor.item/*")
                putExtra(SearchManager.QUERY, clean)
                if (isInstalled("com.google.android.youtube")) {
                    setPackage("com.google.android.youtube")
                }
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            if (playIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(playIntent)
                return ActionExecutionResult(
                    success = true,
                    messageSi = "YouTube හි '$clean' වාදනය කිරීමට ඉල්ලීම යැවුවා. ස්වයංක්‍රීය වාදනය තහවුරු කළ නොහැකි නම් ප්‍රතිඵලය තෝරන්න.",
                    summary = "YouTube play request: $clean",
                    verification = VerificationStatus.UNVERIFIED,
                )
            }
        } catch (_: Exception) {
        }
        // Honest fallback: open YouTube search results instead of pretending playback started
        val searchRes = youtubeSearch(clean)
        return if (searchRes.success) {
            searchRes.copy(
                messageSi = "YouTube හි '$clean' සෙවුම් ප්‍රතිඵල විවෘත කළා. Android සීමාවන් නිසා ස්වයංක්‍රීය වාදනය වෙනුවට ඔබට අවශ්‍ය වීඩියෝව තෝරාගත හැක.",
                verification = VerificationStatus.TASK_STARTED,
            )
        } else searchRes
    }

    fun dispatchMediaControl(command: String): ActionExecutionResult {
        val key = command.trim().lowercase()
        val keyCode = when {
            "pause" in key || "නවත්ත" in key || "නතර" in key -> KeyEvent.KEYCODE_MEDIA_PAUSE
            "resume" in key || "play" in key || "continue" in key || "අරඹ" in key || "පටන්" in key ->
                KeyEvent.KEYCODE_MEDIA_PLAY
            "next" in key || "ඊළඟ" in key || "මීළඟ" in key -> KeyEvent.KEYCODE_MEDIA_NEXT
            "prev" in key || "previous" in key || "කලින්" in key || "පෙර" in key -> KeyEvent.KEYCODE_MEDIA_PREVIOUS
            else -> KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE
        }
        val labelSi = when (keyCode) {
            KeyEvent.KEYCODE_MEDIA_PAUSE -> "වාදනය විරාම ගැන්වීමට (Pause)"
            KeyEvent.KEYCODE_MEDIA_PLAY -> "වාදනය නැවත ආරම්භ කිරීමට (Play)"
            KeyEvent.KEYCODE_MEDIA_NEXT -> "ඊළඟ ගීතය/වීඩියෝවට යාමට (Next)"
            KeyEvent.KEYCODE_MEDIA_PREVIOUS -> "කලින් ගීතය/වීඩියෝවට යාමට (Previous)"
            else -> "වාදනය පාලනය කිරීමට"
        }
        return try {
            val am = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_DOWN, keyCode))
            am.dispatchMediaKeyEvent(KeyEvent(KeyEvent.ACTION_UP, keyCode))
            ActionExecutionResult(
                success = true,
                messageSi = "$labelSi මාධ්‍ය විධානය යැවුවා.",
                summary = "Media control: $key",
                verification = VerificationStatus.UNVERIFIED,
            )
        } catch (_: Exception) {
            ActionExecutionResult(
                success = false,
                messageSi = "මාධ්‍ය පාලන විධානය යැවීමට නොහැකි වුණා.",
                verification = VerificationStatus.TASK_FAILED,
            )
        }
    }

    fun chromeSearch(query: String): ActionExecutionResult {
        val clean = query.trim()
        if (clean.isEmpty()) {
            return ActionExecutionResult(false, "සොයන්න අවශ්‍ය දේ සඳහන් කරන්න.", verification = VerificationStatus.TASK_FAILED)
        }
        val encoded = URLEncoder.encode(clean, "UTF-8")
        val uri = Uri.parse("https://www.google.com/search?q=$encoded")
        return openUrl(uri.toString(), preferredPackage = "com.android.chrome", labelSi = "Chrome හි '$clean' සෙවුම")
    }

    fun openUrl(rawUrl: String, preferredPackage: String? = null, labelSi: String? = null): ActionExecutionResult {
        val trimmed = rawUrl.trim()
        if (trimmed.isEmpty()) {
            return ActionExecutionResult(false, "URL එකක් හමු නොවීය.", verification = VerificationStatus.TASK_FAILED)
        }
        val normalized = if (trimmed.startsWith("http://") || trimmed.startsWith("https://")) {
            trimmed
        } else {
            "https://$trimmed"
        }
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(normalized))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (preferredPackage != null && isInstalled(preferredPackage)) {
                intent.setPackage(preferredPackage)
            }
            context.startActivity(intent)
            ActionExecutionResult(
                success = true,
                messageSi = "${labelSi ?: normalized} විවෘත කළා.",
                summary = "URL opened: $normalized",
                verification = VerificationStatus.TASK_STARTED,
            )
        } catch (_: Exception) {
            ActionExecutionResult(
                success = false,
                messageSi = "වෙබ් පිටුව විවෘත කිරීමට නොහැකි වුණා.",
                verification = VerificationStatus.TASK_FAILED,
            )
        }
    }

    fun mapsSearch(placeQuery: String): ActionExecutionResult {
        val clean = placeQuery.trim()
        if (clean.isEmpty()) {
            return ActionExecutionResult(false, "සොයන්න අවශ්‍ය ස්ථානය සඳහන් කරන්න.", verification = VerificationStatus.TASK_FAILED)
        }
        val encoded = URLEncoder.encode(clean, "UTF-8")
        return try {
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("geo:0,0?q=$encoded"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (isInstalled("com.google.android.apps.maps")) {
                intent.setPackage("com.google.android.apps.maps")
            }
            context.startActivity(intent)
            ActionExecutionResult(
                success = true,
                messageSi = "Google Maps හි '$clean' සොයමින් පවතී.",
                summary = "Maps search: $clean",
                verification = VerificationStatus.TASK_STARTED,
            )
        } catch (_: Exception) {
            ActionExecutionResult(
                success = false,
                messageSi = "Google Maps විවෘත කිරීමට නොහැකි වුණා.",
                verification = VerificationStatus.TASK_FAILED,
            )
        }
    }

    fun mapsNavigate(destination: String): ActionExecutionResult {
        val clean = destination.trim()
        if (clean.isEmpty()) return mapsSearch("")
        val encoded = URLEncoder.encode(clean, "UTF-8")
        return try {
            val navIntent = Intent(Intent.ACTION_VIEW, Uri.parse("google.navigation:q=$encoded"))
                .setPackage("com.google.android.apps.maps")
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            if (navIntent.resolveActivity(context.packageManager) != null) {
                context.startActivity(navIntent)
                ActionExecutionResult(
                    success = true,
                    messageSi = "'$clean' වෙත Google Maps මඟපෙන්වීම ආරම්භ කළා.",
                    summary = "Maps navigate: $clean",
                    verification = VerificationStatus.TASK_STARTED,
                )
            } else {
                mapsSearch(clean)
            }
        } catch (_: Exception) {
            mapsSearch(clean)
        }
    }

    fun composeEmail(recipient: String, body: String): ActionExecutionResult {
        return try {
            val uri = Uri.parse("mailto:${recipient.trim()}")
            val intent = Intent(Intent.ACTION_SENDTO, uri).apply {
                putExtra(Intent.EXTRA_TEXT, body)
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            }
            context.startActivity(intent)
            ActionExecutionResult(
                success = true,
                messageSi = "Email කෙටුම්පත සූදානම් කළා. යවන්න කලින් බලන්න.",
                summary = "Email draft ready",
                verification = VerificationStatus.MESSAGE_PREPARED,
            )
        } catch (_: Exception) {
            ActionExecutionResult(
                success = false,
                messageSi = "Email යෙදුම විවෘත කිරීමට නොහැකි වුණා.",
                verification = VerificationStatus.TASK_FAILED,
            )
        }
    }

    fun openCamera(mode: String): ActionExecutionResult {
        val isVideo = "video" in mode.lowercase() || "වීඩියෝ" in mode.lowercase()
        val action = if (isVideo) {
            MediaStore.INTENT_ACTION_VIDEO_CAMERA
        } else {
            MediaStore.INTENT_ACTION_STILL_IMAGE_CAMERA
        }
        return try {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            ActionExecutionResult(
                success = true,
                messageSi = if (isVideo) "වීඩියෝ කැමරාව විවෘත කළා." else "කැමරාව විවෘත කළා.",
                summary = if (isVideo) "Video camera opened" else "Camera opened",
                verification = VerificationStatus.APPLICATION_LAUNCHED,
            )
        } catch (_: Exception) {
            ActionExecutionResult(
                success = false,
                messageSi = "කැමරාව විවෘත කිරීමට නොහැකි වුණා.",
                verification = VerificationStatus.TASK_FAILED,
            )
        }
    }
}
