package com.example.phonecontrol

import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.camera2.CameraAccessException
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Build
import android.provider.Settings
import com.example.core.VerificationStatus
import java.net.URLEncoder
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class ActionExecutionResult(
    val success: Boolean,
    val messageSi: String,
    val summary: String = messageSi,
    val verification: VerificationStatus = if (success) VerificationStatus.TASK_COMPLETED else VerificationStatus.TASK_FAILED,
)

class PhoneControlManager(private val context: Context) {

    val appRegistry = AppActionRegistry(context)
    @Volatile
    private var torchEnabledState = false
    private var activeTorchCameraId: String? = null
    private val torchCallback = object : CameraManager.TorchCallback() {
        override fun onTorchModeChanged(cameraId: String, enabled: Boolean) {
            if (activeTorchCameraId == null || cameraId == activeTorchCameraId) {
                torchEnabledState = enabled
            }
        }
        override fun onTorchModeUnavailable(cameraId: String) {
            if (cameraId == activeTorchCameraId) {
                torchEnabledState = false
            }
        }
    }

    init {
        runCatching {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            cm?.registerTorchCallback(torchCallback, null)
        }
    }

    private val appAliases = mapOf(
        "youtube" to "com.google.android.youtube",
        "යූටියුබ්" to "com.google.android.youtube",
        "whatsapp" to "com.whatsapp",
        "වට්ස්ඇප්" to "com.whatsapp",
        "facebook" to "com.facebook.katana",
        "ෆේස්බුක්" to "com.facebook.katana",
        "messenger" to "com.facebook.orca",
        "මැසෙන්ජර්" to "com.facebook.orca",
        "gmail" to "com.google.android.gm",
        "ජීමේල්" to "com.google.android.gm",
        "chrome" to "com.android.chrome",
        "ක්‍රෝම්" to "com.android.chrome",
        "browser" to "com.android.chrome",
        "maps" to "com.google.android.apps.maps",
        "google maps" to "com.google.android.apps.maps",
        "සිතියම්" to "com.google.android.apps.maps",
        "telegram" to "org.telegram.messenger",
        "ටෙලිග්‍රෑම්" to "org.telegram.messenger",
        "spotify" to "com.spotify.music",
        "settings" to "SETTINGS_SCREEN",
        "සැකසුම්" to "SETTINGS_SCREEN",
    )

    fun isTorchOn(): Boolean = torchEnabledState

    fun toggleTorch(): ActionExecutionResult = setTorch(!torchEnabledState)

    fun openApp(rawTarget: String): ActionExecutionResult {
        val cleaned = rawTarget.trim().lowercase()
        if (cleaned.isEmpty()) {
            return ActionExecutionResult(false, "කුමන App එකක් විවෘත කරන්නද යන්න පැහැදිලි නැත.")
        }

        val aliasPkg = appAliases.entries.firstOrNull { (k, _) ->
            cleaned == k || cleaned.contains(k)
        }?.value

        if (aliasPkg == "SETTINGS_SCREEN") {
            return openSettings("main")
        }

        val pm = context.packageManager

        if (aliasPkg != null) {
            val launchIntent = pm.getLaunchIntentForPackage(aliasPkg)
            if (launchIntent != null) {
                return try {
                    launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launchIntent)
                    ActionExecutionResult(
                        success = true,
                        messageSi = "$rawTarget විවෘත කළා.",
                        summary = "App opened: $rawTarget",
                        verification = VerificationStatus.APPLICATION_LAUNCHED,
                    )
                } catch (e: Exception) {
                    ActionExecutionResult(
                        success = false,
                        messageSi = "$rawTarget විවෘත කිරීමට නොහැකි වුණා.",
                        verification = VerificationStatus.TASK_FAILED,
                    )
                }
            }
            if (aliasPkg == "com.whatsapp") {
                val waBiz = pm.getLaunchIntentForPackage("com.whatsapp.w4b")
                if (waBiz != null) {
                    waBiz.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(waBiz)
                    return ActionExecutionResult(
                        success = true,
                        messageSi = "WhatsApp Business විවෘත කළා.",
                        summary = "App opened: WhatsApp Business",
                        verification = VerificationStatus.APPLICATION_LAUNCHED,
                    )
                }
            }
            return ActionExecutionResult(
                success = false,
                messageSi = "$rawTarget මෙම දුරකථනයේ Install කර නැහැ.",
                summary = "Not installed: $rawTarget",
                verification = VerificationStatus.TASK_FAILED,
            )
        }

        // Fallback: search installed launcher apps by display label
        return try {
            val launcherIntent = Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER)
            val resolvedApps = pm.queryIntentActivities(launcherIntent, 0)
            val matched = resolvedApps.firstOrNull { info ->
                val label = info.loadLabel(pm).toString().lowercase()
                label.contains(cleaned) || cleaned.contains(label)
            }
            if (matched != null) {
                val launch = pm.getLaunchIntentForPackage(matched.activityInfo.packageName)
                if (launch != null) {
                    launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                    context.startActivity(launch)
                    val appLabel = matched.loadLabel(pm).toString()
                    ActionExecutionResult(
                        success = true,
                        messageSi = "$appLabel විවෘත කළා.",
                        summary = "App opened: $appLabel",
                        verification = VerificationStatus.APPLICATION_LAUNCHED,
                    )
                } else {
                    ActionExecutionResult(
                        success = false,
                        messageSi = "$rawTarget විවෘත කිරීමට නොහැකි වුණා.",
                        verification = VerificationStatus.TASK_FAILED,
                    )
                }
            } else {
                ActionExecutionResult(
                    success = false,
                    messageSi = "'$rawTarget' නමැති App එක දුරකථනයේ සොයාගැනීමට නොහැකි වුණා.",
                    verification = VerificationStatus.TASK_FAILED,
                )
            }
        } catch (e: Exception) {
            ActionExecutionResult(
                success = false,
                messageSi = "App එක සෙවීමේදී දෝෂයක් ඇතිවුණා.",
                verification = VerificationStatus.TASK_FAILED,
            )
        }
    }

    fun setTorch(enable: Boolean): ActionExecutionResult {
        val cm = context.getSystemService(Context.CAMERA_SERVICE) as? CameraManager
            ?: return ActionExecutionResult(false, "මෙම දුරකථනයේ Flashlight සේවාව ලබාගත නොහැක.", verification = VerificationStatus.TASK_FAILED)
        return try {
            val cameraId = activeTorchCameraId ?: cm.cameraIdList.firstOrNull { id ->
                val chars = cm.getCameraCharacteristics(id)
                val hasFlash = chars.get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
                val facingBack = chars.get(CameraCharacteristics.LENS_FACING) == CameraCharacteristics.LENS_FACING_BACK
                hasFlash && facingBack
            } ?: cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            if (cameraId == null) {
                ActionExecutionResult(
                    success = false,
                    messageSi = "මෙම උපාංගයේ Flashlight හෝ Camera Flash පහසුකම නොමැත.",
                    verification = VerificationStatus.TASK_FAILED,
                )
            } else {
                activeTorchCameraId = cameraId
                cm.setTorchMode(cameraId, enable)
                torchEnabledState = enable
                val msg = if (enable) "ෆ්ලෑෂ්ලයිට් එක දැල්වුවා." else "ෆ්ලෑෂ්ලයිට් එක නිවා දැමුවා."
                ActionExecutionResult(
                    success = true,
                    messageSi = msg,
                    summary = if (enable) "FLASHLIGHT_ON verified" else "FLASHLIGHT_OFF verified",
                    verification = VerificationStatus.TASK_COMPLETED,
                )
            }
        } catch (e: CameraAccessException) {
            val reasonSi = when (e.reason) {
                CameraAccessException.CAMERA_IN_USE -> "කැමරාව වෙනත් App එකක් දැනට භාවිතා කරයි."
                CameraAccessException.CAMERA_DISABLED -> "උපාංග ප්‍රතිපත්ති මඟින් කැමරාව අක්‍රීය කර ඇත."
                CameraAccessException.MAX_CAMERAS_IN_USE -> "දැනට උපරිම කැමරා ප්‍රමාණයක් භාවිතයේ පවතී."
                else -> "ෆ්ලෑෂ්ලයිට් පාලනය කිරීමට නොහැකි වුණා (${e.reason})."
            }
            ActionExecutionResult(false, reasonSi, verification = VerificationStatus.TASK_FAILED)
        } catch (e: SecurityException) {
            ActionExecutionResult(false, "ෆ්ලෑෂ්ලයිට් භාවිතයට කැමරා අවසරය අවශ්‍යයි.", verification = VerificationStatus.TASK_FAILED)
        } catch (e: Exception) {
            ActionExecutionResult(false, "ෆ්ලෑෂ්ලයිට් පාලනය කිරීමට දැන් නොහැක.", verification = VerificationStatus.TASK_FAILED)
        }
    }

    fun adjustVolume(direction: Int): ActionExecutionResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ActionExecutionResult(false, "ශබ්ද පාලන පද්ධතිය ලබාගත නොහැක.")
        return try {
            am.adjustStreamVolume(
                AudioManager.STREAM_MUSIC,
                direction,
                AudioManager.FLAG_SHOW_UI
            )
            val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val percent = (current * 100) / max
            val msg = when (direction) {
                AudioManager.ADJUST_RAISE -> "ශබ්දය වැඩි කළා ($percent%)."
                AudioManager.ADJUST_LOWER -> "ශබ්දය අඩු කළා ($percent%)."
                AudioManager.ADJUST_MUTE -> "ශබ්දය නිශ්ශබ්ද කළා."
                else -> "ශබ්දය $percent% ලෙස සකස් කළා."
            }
            ActionExecutionResult(true, msg, msg)
        } catch (e: Exception) {
            ActionExecutionResult(false, "ශබ්දය වෙනස් කිරීමට නොහැකි වුණා.")
        }
    }

    fun setVolumePercent(percent: Int): ActionExecutionResult {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
            ?: return ActionExecutionResult(false, "ශබ්ද පාලන පද්ධතිය ලබාගත නොහැක.")
        val clamped = percent.coerceIn(0, 100)
        return try {
            val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val targetLevel = (clamped * max) / 100
            am.setStreamVolume(AudioManager.STREAM_MUSIC, targetLevel, AudioManager.FLAG_SHOW_UI)
            ActionExecutionResult(true, "ශබ්දය $clamped% ලෙස සකස් කළා.")
        } catch (e: Exception) {
            ActionExecutionResult(false, "ශබ්දය සැකසීමට නොහැකි වුණා.")
        }
    }

    fun setBrightnessPercent(percent: Int): ActionExecutionResult {
        if (!Settings.System.canWrite(context)) {
            openSettings("display")
            return ActionExecutionResult(
                false,
                "දීප්තිය සෘජුව වෙනස් කිරීමට System Settings අවසරය අවශ්‍යයි. Display Settings විවෘත කළා.",
                "Opened display settings"
            )
        }
        val clamped = percent.coerceIn(5, 100)
        return try {
            val value = (clamped * 255) / 100
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            Settings.System.putInt(
                context.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                value
            )
            ActionExecutionResult(true, "තිරයේ දීප්තිය $clamped% ලෙස සකස් කළා.")
        } catch (e: Exception) {
            openSettings("display")
            ActionExecutionResult(false, "දීප්තිය වෙනස් කිරීමට නොහැකි වුණා. Display Settings විවෘත කළා.")
        }
    }

    fun getBatteryInfo(): ActionExecutionResult {
        return try {
            val filter = IntentFilter(Intent.ACTION_BATTERY_CHANGED)
            val statusIntent = context.registerReceiver(null, filter)
            val level = statusIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
            val scale = statusIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
            val status = statusIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
            val tempTenths = statusIntent?.getIntExtra(BatteryManager.EXTRA_TEMPERATURE, 0) ?: 0
            val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
                status == BatteryManager.BATTERY_STATUS_FULL
            val pct = if (level >= 0 && scale > 0) (level * 100) / scale else -1
            val tempC = tempTenths / 10.0
            val chargeText = if (charging) "දැනට Charge වෙමින් පවතී" else "Charge වෙමින් නොමැත"
            val msg = if (pct >= 0) {
                "බැටරි ප්‍රමාණය $pct%. $chargeText. උෂ්ණත්වය ${"%.1f".format(tempC)}°C."
            } else {
                "බැටරි තොරතුරු ලබාගැනීමට නොහැකි වුණා."
            }
            ActionExecutionResult(pct >= 0, msg, "Battery: $pct%")
        } catch (e: Exception) {
            ActionExecutionResult(false, "බැටරි තොරතුරු කියවීමට නොහැකි වුණා.")
        }
    }

    fun getDateTimeInfo(): ActionExecutionResult {
        val now = Date()
        val timeFmt = SimpleDateFormat("hh:mm a", Locale.ENGLISH).format(now)
        val dateFmt = SimpleDateFormat("yyyy MMMM dd, EEEE", Locale.ENGLISH).format(now)
        val msg = "දැන් වේලාව $timeFmt. අද දිනය $dateFmt."
        return ActionExecutionResult(true, msg, "$timeFmt | $dateFmt")
    }

    fun getDeviceInfo(): ActionExecutionResult {
        val model = "${Build.MANUFACTURER.replaceFirstChar { it.uppercase() }} ${Build.MODEL}"
        val androidVer = "Android ${Build.VERSION.RELEASE} (SDK ${Build.VERSION.SDK_INT})"
        val vol = getCurrentVolumePercent()
        val torch = if (torchEnabledState) "ON" else "OFF"
        val msg = "උපාංගය: $model. පද්ධතිය: $androidVer. ශබ්දය: $vol%. Flashlight: $torch."
        return ActionExecutionResult(true, msg, "$model • $androidVer", VerificationStatus.TASK_COMPLETED)
    }

    fun openSettings(category: String): ActionExecutionResult {
        val key = category.trim().lowercase()
        val (action, label) = when {
            "wifi" in key || "wi-fi" in key || "වයිෆයි" in key ->
                Settings.ACTION_WIFI_SETTINGS to "Wi-Fi සැකසුම්"
            "bluetooth" in key || "බ්ලූටූත්" in key ->
                Settings.ACTION_BLUETOOTH_SETTINGS to "Bluetooth සැකසුම්"
            "network" in key || "mobile" in key || "data" in key || "ඩේටා" in key ->
                Settings.ACTION_WIRELESS_SETTINGS to "ජංගම ජාල සැකසුම්"
            "display" in key || "brightness" in key || "screen" in key || "දීප්ති" in key ->
                Settings.ACTION_DISPLAY_SETTINGS to "Display සැකසුම්"
            "sound" in key || "volume" in key || "ශබ්ද" in key ->
                Settings.ACTION_SOUND_SETTINGS to "Sound සැකසුම්"
            "battery" in key || "බැටරි" in key ->
                Settings.ACTION_BATTERY_SAVER_SETTINGS to "Battery සැකසුම්"
            "access" in key ->
                Settings.ACTION_ACCESSIBILITY_SETTINGS to "Accessibility සැකසුම්"
            else -> Settings.ACTION_SETTINGS to "Android සැකසුම්"
        }
        return try {
            context.startActivity(Intent(action).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            ActionExecutionResult(true, "$label විවෘත කළා.", "Settings: $label")
        } catch (e: Exception) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                ActionExecutionResult(true, "Android සැකසුම් විවෘත කළා.")
            } catch (_: Exception) {
                ActionExecutionResult(false, "සැකසුම් තිරය විවෘත කිරීමට නොහැකි වුණා.")
            }
        }
    }

    fun webSearch(query: String): ActionExecutionResult {
        val clean = query.trim()
        if (clean.isEmpty()) {
            return ActionExecutionResult(false, "සොයන්න අවශ්‍ය දේ සඳහන් කරන්න.")
        }
        return try {
            val encoded = URLEncoder.encode(clean, "UTF-8")
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse("https://www.google.com/search?q=$encoded"))
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            ActionExecutionResult(true, "'$clean' Google හි සොයමින් පවතී.", "Search: $clean")
        } catch (e: Exception) {
            ActionExecutionResult(false, "Web browser එකක් විවෘත කිරීමට නොහැකි වුණා.")
        }
    }

    fun getCurrentVolumePercent(): Int {
        val am = context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager ?: return 50
        val current = am.getStreamVolume(AudioManager.STREAM_MUSIC)
        val max = am.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
        return (current * 100) / max
    }
}
