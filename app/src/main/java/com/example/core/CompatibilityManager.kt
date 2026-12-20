package com.example.core

import android.content.Context
import android.content.pm.PackageManager
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.net.NetworkRequest
import android.os.Build
import android.speech.SpeechRecognizer
import kotlinx.coroutines.channels.awaitClose
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.callbackFlow
import kotlinx.coroutines.flow.distinctUntilChanged

data class DeviceCompatibilityReport(
    val manufacturer: String,
    val model: String,
    val androidVersionName: String,
    val sdkInt: Int,
    val hasMicrophone: Boolean,
    val hasTelephony: Boolean,
    val hasFlashlight: Boolean,
    val hasSpeechRecognition: Boolean,
    val oemBatteryAdviceSi: String,
)

class CompatibilityManager(private val context: Context) {

    fun buildReport(): DeviceCompatibilityReport {
        val pm = context.packageManager
        val manufacturer = Build.MANUFACTURER.replaceFirstChar { it.uppercase() }
        val model = Build.MODEL
        val sdkInt = Build.VERSION.SDK_INT
        val hasMic = pm.hasSystemFeature(PackageManager.FEATURE_MICROPHONE)
        val hasTelephony = pm.hasSystemFeature(PackageManager.FEATURE_TELEPHONY)
        val hasFlash = pm.hasSystemFeature(PackageManager.FEATURE_CAMERA_FLASH)
        val hasSpeech = SpeechRecognizer.isRecognitionAvailable(context)

        return DeviceCompatibilityReport(
            manufacturer = manufacturer,
            model = model,
            androidVersionName = "Android ${Build.VERSION.RELEASE} (API $sdkInt)",
            sdkInt = sdkInt,
            hasMicrophone = hasMic,
            hasTelephony = hasTelephony,
            hasFlashlight = hasFlash,
            hasSpeechRecognition = hasSpeech,
            oemBatteryAdviceSi = getOemBatteryGuidance(manufacturer.lowercase()),
        )
    }

    private fun getOemBatteryGuidance(manufacturerLower: String): String = when {
        "xiaomi" in manufacturerLower || "redmi" in manufacturerLower || "poco" in manufacturerLower ->
            "Xiaomi/Redmi: Settings → Apps → ULTRON → Battery saver → 'No restrictions' තෝරන්න සහ Autostart සක්‍රීය කරන්න."
        "samsung" in manufacturerLower ->
            "Samsung: Settings → Device care → Battery → Background usage limits → ULTRON 'Never sleeping apps' වෙත එක් කරන්න."
        "oppo" in manufacturerLower || "realme" in manufacturerLower || "oneplus" in manufacturerLower ->
            "Oppo/Realme/OnePlus: App info → Battery usage → 'Allow background activity' සහ 'Allow auto launch' සක්‍රීය කරන්න."
        "vivo" in manufacturerLower || "iqoo" in manufacturerLower ->
            "Vivo: iManager/Settings → Battery → Background power consumption → ULTRON සඳහා 'High background power usage' අනුමත කරන්න."
        "google" in manufacturerLower ->
            "Pixel: App info → App battery usage → 'Unrestricted' තෝරාගැනීමෙන් පසුබිම් සේවාව ස්ථාවරව පවතී."
        else ->
            "ඔබගේ දුරකථනයේ Settings → Battery → App optimization තුළ ULTRON සඳහා 'Unrestricted' / 'Don't optimize' තෝරන්න."
    }

    fun isOnlineNow(): Boolean {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            ?: return false
        val network = cm.activeNetwork ?: return false
        val caps = cm.getNetworkCapabilities(network) ?: return false
        return caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
            caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
    }

    fun observeConnectivity(): Flow<Boolean> = callbackFlow {
        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
        if (cm == null) {
            trySend(false)
            close()
            return@callbackFlow
        }
        trySend(isOnlineNow())
        val callback = object : ConnectivityManager.NetworkCallback() {
            override fun onAvailable(network: Network) {
                trySend(true)
            }

            override fun onLost(network: Network) {
                trySend(isOnlineNow())
            }

            override fun onCapabilitiesChanged(network: Network, caps: NetworkCapabilities) {
                trySend(
                    caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET) &&
                        caps.hasCapability(NetworkCapabilities.NET_CAPABILITY_VALIDATED)
                )
            }
        }
        val request = NetworkRequest.Builder()
            .addCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
            .build()
        try {
            cm.registerNetworkCallback(request, callback)
        } catch (_: Exception) {
            trySend(isOnlineNow())
        }
        awaitClose {
            try {
                cm.unregisterNetworkCallback(callback)
            } catch (_: Exception) {
            }
        }
    }.distinctUntilChanged()
}
