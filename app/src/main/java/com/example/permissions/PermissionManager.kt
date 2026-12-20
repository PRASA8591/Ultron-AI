package com.example.permissions

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.content.ContextCompat

enum class UltronPermissionKey {
    MICROPHONE,
    NOTIFICATIONS,
    OVERLAY,
    CONTACTS,
    CALL_PHONE,
    BATTERY_OPTIMIZATION,
    WRITE_SETTINGS,
}

data class UltronPermissionStatus(
    val key: UltronPermissionKey,
    val titleSi: String,
    val descriptionSi: String,
    val granted: Boolean,
    val runtimePermission: String? = null,
    val requiredForCore: Boolean = false,
)

class PermissionManager(private val context: Context) {

    fun isGranted(permission: String): Boolean =
        ContextCompat.checkSelfPermission(context, permission) == PackageManager.PERMISSION_GRANTED

    fun canDrawOverlays(): Boolean = Settings.canDrawOverlays(context)

    fun canWriteSettings(): Boolean = Settings.System.canWrite(context)

    fun isIgnoringBatteryOptimizations(): Boolean {
        val pm = context.getSystemService(Context.POWER_SERVICE) as? PowerManager ?: return false
        return pm.isIgnoringBatteryOptimizations(context.packageName)
    }

    fun getAllStatuses(): List<UltronPermissionStatus> {
        val list = mutableListOf(
            UltronPermissionStatus(
                key = UltronPermissionKey.MICROPHONE,
                titleSi = "මයික්‍රොෆෝනය (Microphone)",
                descriptionSi = "සිංහල සහ English හඬ විධාන සහ 'Hey ULTRON' Wake-Word හඳුනාගැනීම සඳහා අවශ්‍යයි. ශබ්ද පටිගත කිරීම් අවසර නැතිව Cloud වෙත යවන්නේ නැත.",
                granted = isGranted(Manifest.permission.RECORD_AUDIO),
                runtimePermission = Manifest.permission.RECORD_AUDIO,
                requiredForCore = true,
            ),
            UltronPermissionStatus(
                key = UltronPermissionKey.OVERLAY,
                titleSi = "වෙනත් Apps මත පෙන්වීම (Floating Orb)",
                descriptionSi = "ඔබ වෙනත් යෙදුම් භාවිතා කරන විටත් රතු ULTRON Floating Orb කවය තිරය මත පෙන්වීමට අවශ්‍යයි.",
                granted = canDrawOverlays(),
                requiredForCore = true,
            ),
            UltronPermissionStatus(
                key = UltronPermissionKey.CONTACTS,
                titleSi = "සම්බන්ධතා (Contacts)",
                descriptionSi = "'අම්මට Call කරන්න' හෝ WhatsApp පණිවිඩ සූදානම් කිරීමට දුරකථන නාමාවලිය සෙවීමට භාවිතා කරයි.",
                granted = isGranted(Manifest.permission.READ_CONTACTS),
                runtimePermission = Manifest.permission.READ_CONTACTS,
            ),
            UltronPermissionStatus(
                key = UltronPermissionKey.CALL_PHONE,
                titleSi = "දුරකථන ඇමතුම් (Phone Call)",
                descriptionSi = "ඔබගේ පැහැදිලි තහවුරු කිරීමෙන් පසු සෘජුවම ඇමතුම ආරම්භ කිරීමට. අවසර නොමැති නම් Dialer තිරය විවෘත කරයි.",
                granted = isGranted(Manifest.permission.CALL_PHONE),
                runtimePermission = Manifest.permission.CALL_PHONE,
            ),
        )

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            list.add(
                1,
                UltronPermissionStatus(
                    key = UltronPermissionKey.NOTIFICATIONS,
                    titleSi = "දැනුම්දීම් (Notifications)",
                    descriptionSi = "පසුබිම් සේවාව, මයික්‍රොෆෝන රහස්‍යතා දර්ශකය සහ අගුළු තිර පාලන පෙන්වීමට අවශ්‍යයි.",
                    granted = isGranted(Manifest.permission.POST_NOTIFICATIONS),
                    runtimePermission = Manifest.permission.POST_NOTIFICATIONS,
                    requiredForCore = true,
                )
            )
        }

        list.add(
            UltronPermissionStatus(
                key = UltronPermissionKey.WRITE_SETTINGS,
                titleSi = "තිර දීප්තිය පාලනය (System Settings)",
                descriptionSi = "තිරයේ දීප්තිය (Brightness) වෙනස් කිරීමට. අවසර නොමැති නම් Display Settings විවෘත කරයි.",
                granted = canWriteSettings(),
            )
        )

        list.add(
            UltronPermissionStatus(
                key = UltronPermissionKey.BATTERY_OPTIMIZATION,
                titleSi = "බැටරි ප්‍රශස්තකරණ මාර්ගෝපදේශය",
                descriptionSi = "Android මඟින් ULTRON පසුබිම් සේවාව නතර කිරීම වැළැක්වීම සඳහා 'Unrestricted' තේරීමට උපකාරී වේ.",
                granted = isIgnoringBatteryOptimizations(),
            )
        )

        return list
    }

    fun openOverlaySettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        safeStart(intent)
    }

    fun openWriteSettings() {
        val intent = Intent(
            Settings.ACTION_MANAGE_WRITE_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        safeStart(intent)
    }

    fun openBatteryOptimizationSettings() {
        val intent = Intent(Settings.ACTION_IGNORE_BATTERY_OPTIMIZATION_SETTINGS)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        safeStart(intent)
    }

    fun openAppDetailsSettings() {
        val intent = Intent(
            Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
            Uri.parse("package:${context.packageName}")
        ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        safeStart(intent)
    }

    private fun safeStart(intent: Intent) {
        try {
            context.startActivity(intent)
        } catch (_: Exception) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
            } catch (_: Exception) {
            }
        }
    }
}
