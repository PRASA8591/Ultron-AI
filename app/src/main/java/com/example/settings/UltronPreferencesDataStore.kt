package com.example.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.LocalPrefs
import com.example.core.PreferredLanguage
import com.example.core.ResponseStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map

private val Context.ultronDataStore: DataStore<Preferences> by preferencesDataStore(
    name = "ultron_local_prefs"
)

class UltronPreferencesDataStore(private val context: Context) {

    private object Keys {
        val WAKE_PHRASE = stringPreferencesKey("wake_phrase")
        val BACKGROUND_WAKE = booleanPreferencesKey("background_wake")
        val FLOATING_ORB = booleanPreferencesKey("floating_orb")
        val OFFLINE_FORCED = booleanPreferencesKey("offline_forced")
        val LOCK_SCREEN_NOTIFY = booleanPreferencesKey("lock_screen_notify")
        val AUTO_START_BOOT = booleanPreferencesKey("auto_start_boot")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val PREFERRED_LANGUAGE = stringPreferencesKey("preferred_language")
        val RESPONSE_STYLE = stringPreferencesKey("response_style")
        val MEMORY_ENABLED = booleanPreferencesKey("memory_enabled")
        val SAVE_HISTORY = booleanPreferencesKey("save_history")
        val ONBOARDING_SEEN = booleanPreferencesKey("onboarding_seen")
    }

    val prefsFlow: Flow<LocalPrefs> = context.ultronDataStore.data.map { p ->
        val langRaw = p[Keys.PREFERRED_LANGUAGE]
        val styleRaw = p[Keys.RESPONSE_STYLE]
        LocalPrefs(
            wakeWordPhrase = p[Keys.WAKE_PHRASE] ?: "Hey ULTRON",
            backgroundWakeEnabled = p[Keys.BACKGROUND_WAKE] ?: false,
            floatingOrbEnabled = p[Keys.FLOATING_ORB] ?: false,
            offlineModeForced = p[Keys.OFFLINE_FORCED] ?: false,
            lockScreenNotifyEnabled = p[Keys.LOCK_SCREEN_NOTIFY] ?: true,
            autoStartOnBoot = p[Keys.AUTO_START_BOOT] ?: false,
            speechRate = (p[Keys.SPEECH_RATE] ?: 1.0f).coerceIn(0.6f, 1.8f),
            speechPitch = (p[Keys.SPEECH_PITCH] ?: 1.0f).coerceIn(0.6f, 1.6f),
            preferredLanguage = PreferredLanguage.entries.firstOrNull { it.name == langRaw }
                ?: PreferredLanguage.SINHALA,
            responseStyle = ResponseStyle.entries.firstOrNull { it.name == styleRaw }
                ?: ResponseStyle.FRIENDLY,
            memoryEnabled = p[Keys.MEMORY_ENABLED] ?: true,
            saveHistory = p[Keys.SAVE_HISTORY] ?: true,
            onboardingSeen = p[Keys.ONBOARDING_SEEN] ?: false,
        )
    }

    suspend fun update(transform: (LocalPrefs) -> LocalPrefs) {
        context.ultronDataStore.edit { p ->
            val current = LocalPrefs(
                wakeWordPhrase = p[Keys.WAKE_PHRASE] ?: "Hey ULTRON",
                backgroundWakeEnabled = p[Keys.BACKGROUND_WAKE] ?: false,
                floatingOrbEnabled = p[Keys.FLOATING_ORB] ?: false,
                offlineModeForced = p[Keys.OFFLINE_FORCED] ?: false,
                lockScreenNotifyEnabled = p[Keys.LOCK_SCREEN_NOTIFY] ?: true,
                autoStartOnBoot = p[Keys.AUTO_START_BOOT] ?: false,
                speechRate = (p[Keys.SPEECH_RATE] ?: 1.0f).coerceIn(0.6f, 1.8f),
                speechPitch = (p[Keys.SPEECH_PITCH] ?: 1.0f).coerceIn(0.6f, 1.6f),
                preferredLanguage = PreferredLanguage.entries.firstOrNull { it.name == p[Keys.PREFERRED_LANGUAGE] }
                    ?: PreferredLanguage.SINHALA,
                responseStyle = ResponseStyle.entries.firstOrNull { it.name == p[Keys.RESPONSE_STYLE] }
                    ?: ResponseStyle.FRIENDLY,
                memoryEnabled = p[Keys.MEMORY_ENABLED] ?: true,
                saveHistory = p[Keys.SAVE_HISTORY] ?: true,
                onboardingSeen = p[Keys.ONBOARDING_SEEN] ?: false,
            )
            val next = transform(current)
            p[Keys.WAKE_PHRASE] = next.wakeWordPhrase.ifBlank { "Hey ULTRON" }.take(40)
            p[Keys.BACKGROUND_WAKE] = next.backgroundWakeEnabled
            p[Keys.FLOATING_ORB] = next.floatingOrbEnabled
            p[Keys.OFFLINE_FORCED] = next.offlineModeForced
            p[Keys.LOCK_SCREEN_NOTIFY] = next.lockScreenNotifyEnabled
            p[Keys.AUTO_START_BOOT] = next.autoStartOnBoot
            p[Keys.SPEECH_RATE] = next.speechRate.coerceIn(0.6f, 1.8f)
            p[Keys.SPEECH_PITCH] = next.speechPitch.coerceIn(0.6f, 1.6f)
            p[Keys.PREFERRED_LANGUAGE] = next.preferredLanguage.name
            p[Keys.RESPONSE_STYLE] = next.responseStyle.name
            p[Keys.MEMORY_ENABLED] = next.memoryEnabled
            p[Keys.SAVE_HISTORY] = next.saveHistory
            p[Keys.ONBOARDING_SEEN] = next.onboardingSeen
        }
    }
}
