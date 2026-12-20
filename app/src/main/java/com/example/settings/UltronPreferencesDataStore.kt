package com.example.settings

import android.content.Context
import androidx.datastore.core.DataStore
import androidx.datastore.preferences.core.Preferences
import androidx.datastore.preferences.core.booleanPreferencesKey
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.floatPreferencesKey
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import com.example.core.LocalPrefs
import com.example.core.PreferredLanguage
import com.example.core.ResponseStyle
import com.example.core.UltronVoiceProfile
import com.example.core.VoiceProviderMode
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
        val VOICE_PROFILE = stringPreferencesKey("voice_profile")
        val VOICE_PROVIDER_MODE = stringPreferencesKey("voice_provider_mode")
        val VOICE_RESPONSES_ENABLED = booleanPreferencesKey("voice_responses_enabled")
        val INTERRUPT_SPEECH_ENABLED = booleanPreferencesKey("interrupt_speech_enabled")
        val WAKE_WORD_SOUND_ENABLED = booleanPreferencesKey("wake_word_sound_enabled")
        val PREFERRED_PRONUNCIATION = stringPreferencesKey("preferred_pronunciation")
        val ENGLISH_LOCALE_TAG = stringPreferencesKey("english_locale_tag")
        val SPEECH_RATE = floatPreferencesKey("speech_rate")
        val SPEECH_PITCH = floatPreferencesKey("speech_pitch")
        val SPEECH_VOLUME = floatPreferencesKey("speech_volume")
        val SINHALA_VOICE_NAME = stringPreferencesKey("sinhala_voice_name")
        val ENGLISH_VOICE_NAME = stringPreferencesKey("english_voice_name")
        val AUTO_LANGUAGE_DETECT = booleanPreferencesKey("auto_language_detect")
        val RECOGNITION_RETRIES = intPreferencesKey("recognition_retries")
        val CUSTOM_VOCABULARY = stringPreferencesKey("custom_vocabulary")
        val PREFERRED_LANGUAGE = stringPreferencesKey("preferred_language")
        val RESPONSE_STYLE = stringPreferencesKey("response_style")
        val MEMORY_ENABLED = booleanPreferencesKey("memory_enabled")
        val SAVE_HISTORY = booleanPreferencesKey("save_history")
        val ONBOARDING_SEEN = booleanPreferencesKey("onboarding_seen")
    }

    private fun readPrefs(p: Preferences): LocalPrefs {
        val langRaw = p[Keys.PREFERRED_LANGUAGE]
        val styleRaw = p[Keys.RESPONSE_STYLE]
        val voiceProfileRaw = p[Keys.VOICE_PROFILE]
        val providerRaw = p[Keys.VOICE_PROVIDER_MODE]
        return LocalPrefs(
            wakeWordPhrase = p[Keys.WAKE_PHRASE] ?: "Hey ULTRON",
            backgroundWakeEnabled = p[Keys.BACKGROUND_WAKE] ?: false,
            floatingOrbEnabled = p[Keys.FLOATING_ORB] ?: false,
            offlineModeForced = p[Keys.OFFLINE_FORCED] ?: false,
            lockScreenNotifyEnabled = p[Keys.LOCK_SCREEN_NOTIFY] ?: true,
            autoStartOnBoot = p[Keys.AUTO_START_BOOT] ?: false,
            voiceProfile = UltronVoiceProfile.fromStored(voiceProfileRaw),
            voiceProviderMode = VoiceProviderMode.entries.firstOrNull { it.name == providerRaw }
                ?: VoiceProviderMode.AUTO_NEURAL_FIRST,
            voiceResponsesEnabled = p[Keys.VOICE_RESPONSES_ENABLED] ?: true,
            interruptSpeechEnabled = p[Keys.INTERRUPT_SPEECH_ENABLED] ?: true,
            wakeWordSoundEnabled = p[Keys.WAKE_WORD_SOUND_ENABLED] ?: true,
            preferredPronunciation = p[Keys.PREFERRED_PRONUNCIATION] ?: "ULTRON",
            englishLocaleTag = p[Keys.ENGLISH_LOCALE_TAG] ?: "en-GB",
            speechRate = (p[Keys.SPEECH_RATE] ?: 1.0f).coerceIn(0.6f, 1.8f),
            speechPitch = (p[Keys.SPEECH_PITCH] ?: 1.0f).coerceIn(0.5f, 1.6f),
            speechVolume = (p[Keys.SPEECH_VOLUME] ?: 1.0f).coerceIn(0.2f, 1.0f),
            sinhalaVoiceName = p[Keys.SINHALA_VOICE_NAME] ?: "",
            englishVoiceName = p[Keys.ENGLISH_VOICE_NAME] ?: "",
            autoLanguageDetect = p[Keys.AUTO_LANGUAGE_DETECT] ?: true,
            recognitionRetries = (p[Keys.RECOGNITION_RETRIES] ?: 2).coerceIn(0, 3),
            customVocabulary = p[Keys.CUSTOM_VOCABULARY]
                ?: "JARVIS, Arijit Singh, YouTube, WhatsApp, Chrome, Maps, Gmail, ULTRON",
            preferredLanguage = PreferredLanguage.entries.firstOrNull { it.name == langRaw }
                ?: PreferredLanguage.SINHALA,
            responseStyle = ResponseStyle.entries.firstOrNull { it.name == styleRaw }
                ?: ResponseStyle.FRIENDLY,
            memoryEnabled = p[Keys.MEMORY_ENABLED] ?: true,
            saveHistory = p[Keys.SAVE_HISTORY] ?: true,
            onboardingSeen = p[Keys.ONBOARDING_SEEN] ?: false,
        )
    }

    val prefsFlow: Flow<LocalPrefs> = context.ultronDataStore.data.map { readPrefs(it) }

    suspend fun update(transform: (LocalPrefs) -> LocalPrefs) {
        context.ultronDataStore.edit { p ->
            val next = transform(readPrefs(p))
            p[Keys.WAKE_PHRASE] = next.wakeWordPhrase.ifBlank { "Hey ULTRON" }.take(40)
            p[Keys.BACKGROUND_WAKE] = next.backgroundWakeEnabled
            p[Keys.FLOATING_ORB] = next.floatingOrbEnabled
            p[Keys.OFFLINE_FORCED] = next.offlineModeForced
            p[Keys.LOCK_SCREEN_NOTIFY] = next.lockScreenNotifyEnabled
            p[Keys.AUTO_START_BOOT] = next.autoStartOnBoot
            p[Keys.VOICE_PROFILE] = next.voiceProfile.name
            p[Keys.VOICE_PROVIDER_MODE] = next.voiceProviderMode.name
            p[Keys.VOICE_RESPONSES_ENABLED] = next.voiceResponsesEnabled
            p[Keys.INTERRUPT_SPEECH_ENABLED] = next.interruptSpeechEnabled
            p[Keys.WAKE_WORD_SOUND_ENABLED] = next.wakeWordSoundEnabled
            p[Keys.PREFERRED_PRONUNCIATION] = next.preferredPronunciation.ifBlank { "ULTRON" }.take(40)
            p[Keys.ENGLISH_LOCALE_TAG] = next.englishLocaleTag.ifBlank { "en-GB" }
            p[Keys.SPEECH_RATE] = next.speechRate.coerceIn(0.6f, 1.8f)
            p[Keys.SPEECH_PITCH] = next.speechPitch.coerceIn(0.5f, 1.6f)
            p[Keys.SPEECH_VOLUME] = next.speechVolume.coerceIn(0.2f, 1.0f)
            p[Keys.SINHALA_VOICE_NAME] = next.sinhalaVoiceName
            p[Keys.ENGLISH_VOICE_NAME] = next.englishVoiceName
            p[Keys.AUTO_LANGUAGE_DETECT] = next.autoLanguageDetect
            p[Keys.RECOGNITION_RETRIES] = next.recognitionRetries.coerceIn(0, 3)
            p[Keys.CUSTOM_VOCABULARY] = next.customVocabulary.take(600)
            p[Keys.PREFERRED_LANGUAGE] = next.preferredLanguage.name
            p[Keys.RESPONSE_STYLE] = next.responseStyle.name
            p[Keys.MEMORY_ENABLED] = next.memoryEnabled
            p[Keys.SAVE_HISTORY] = next.saveHistory
            p[Keys.ONBOARDING_SEEN] = next.onboardingSeen
        }
    }
}
