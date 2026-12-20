package com.example

import android.speech.SpeechRecognizer
import com.example.core.UltronVoiceProfile
import com.example.core.VoiceAvailabilityState
import com.example.core.VoiceDiagnosticsSnapshot
import com.example.voice.GlobalVoiceManager
import com.example.voice.NeuralTtsEngine
import com.example.voice.SpeechRecognitionManager
import com.example.wakeword.WakeWordEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.nio.ByteBuffer
import java.nio.ByteOrder

class UltronVoiceSystemTest {

    @Test
    fun allFiveMaleVoiceProfilesAreDistinctAndMasculine() {
        val profiles = UltronVoiceProfile.entries
        assertEquals(5, profiles.size)
        val neuralNames = profiles.map { it.geminiVoiceName }.toSet()
        assertEquals(5, neuralNames.size)
        assertTrue(neuralNames.containsAll(listOf("Charon", "Orus", "Algenib", "Fenrir", "Puck")))
        profiles.forEach { profile ->
            assertTrue("${profile.name} must be marked Male", profile.genderLabel.contains("Male", ignoreCase = true))
        }
        assertEquals("en-GB", UltronVoiceProfile.JARVIS.englishLocale)
    }

    @Test
    fun legacyStoredVoiceProfilesMigrateCorrectly() {
        assertEquals(UltronVoiceProfile.JARVIS, UltronVoiceProfile.fromStored("JARVIS"))
        assertEquals(UltronVoiceProfile.ULTRON_ORIGINAL, UltronVoiceProfile.fromStored("ORIGINAL"))
        assertEquals(UltronVoiceProfile.ULTRON_ORIGINAL, UltronVoiceProfile.fromStored("ULTRON_ORIGINAL"))
        assertEquals(UltronVoiceProfile.ULTRON_COMMANDER, UltronVoiceProfile.fromStored("COMMANDER"))
        assertEquals(UltronVoiceProfile.ULTRON_NEURAL, UltronVoiceProfile.fromStored("NEURAL"))
        assertEquals(UltronVoiceProfile.ULTRON_NATURAL, UltronVoiceProfile.fromStored("ASSISTANT"))
        assertEquals(UltronVoiceProfile.JARVIS, UltronVoiceProfile.fromStored("unknown_legacy"))
    }

    @Test
    fun voiceProfilesStartUntestedNotFalselyVerified() {
        assertEquals("පරීක්ෂා කළ යුතුයි", VoiceAvailabilityState.UNTESTED.labelSi)
        assertTrue(VoiceAvailabilityState.VERIFIED.labelSi.contains("Neural"))
    }

    @Test
    fun exponentialBackoffScalesSafelyAndCapsAtSixSeconds() {
        assertEquals(850L, SpeechRecognitionManager.computeExponentialBackoffMs(850L, 1))
        assertEquals(1700L, SpeechRecognitionManager.computeExponentialBackoffMs(850L, 2))
        assertEquals(3400L, SpeechRecognitionManager.computeExponentialBackoffMs(850L, 3))
        assertEquals(6000L, SpeechRecognitionManager.computeExponentialBackoffMs(2000L, 3))
    }

    @Test
    fun errorElevenProducesUnderstandableSinhalaMessageAndName() {
        assertEquals("ERROR_SERVER_DISCONNECTED", SpeechRecognitionManager.errorName(SpeechRecognizer.ERROR_SERVER_DISCONNECTED))
        val siMsg = SpeechRecognitionManager.mapSpeechErrorSi(SpeechRecognizer.ERROR_SERVER_DISCONNECTED)
        assertTrue(siMsg.contains("Error 11"))
        assertTrue(siMsg.contains("Google App"))
        assertTrue(SpeechRecognitionManager.mapSpeechErrorSi(SpeechRecognizer.ERROR_NO_MATCH).isNotBlank())
        assertTrue(SpeechRecognitionManager.mapSpeechErrorSi(SpeechRecognizer.ERROR_SPEECH_TIMEOUT).isNotBlank())
        assertTrue(SpeechRecognitionManager.mapSpeechErrorSi(SpeechRecognizer.ERROR_RECOGNIZER_BUSY).isNotBlank())
        assertTrue(SpeechRecognitionManager.mapSpeechErrorSi(SpeechRecognizer.ERROR_TOO_MANY_REQUESTS).isNotBlank())
    }

    @Test
    fun neuralTtsDecodesRiffWavePayloadAccurately() {
        val pcmSample = byteArrayOf(1, 2, 3, 4, 5, 6, 7, 8)
        val wav = ByteBuffer.allocate(44 + pcmSample.size).order(ByteOrder.LITTLE_ENDIAN).apply {
            put("RIFF".toByteArray())
            putInt(36 + pcmSample.size)
            put("WAVE".toByteArray())
            put("fmt ".toByteArray())
            putInt(16) // PCM fmt chunk size
            putShort(1) // PCM format
            putShort(1) // mono
            putInt(24000) // sample rate
            putInt(48000) // byte rate
            putShort(2) // block align
            putShort(16) // bits per sample
            put("data".toByteArray())
            putInt(pcmSample.size)
            put(pcmSample)
        }.array()

        val decoded = NeuralTtsEngine.decodeAudioPayload(
            raw = wav,
            mimeType = "audio/wav",
            modelUsed = "gemini-3.1-flash-tts-preview",
            voiceName = "Charon",
            languageCode = "en-GB",
        )
        assertEquals(24000, decoded.sampleRateHz)
        assertEquals(1, decoded.channels)
        assertEquals(pcmSample.size, decoded.pcmBytes.size)
        assertEquals("Charon", decoded.voiceName)
    }

    @Test
    fun neuralTtsDecodesRawL16PcmWithSampleRateHeader() {
        val rawPcm = byteArrayOf(10, 20, 30, 40)
        val decoded = NeuralTtsEngine.decodeAudioPayload(
            raw = rawPcm,
            mimeType = "audio/L16;codec=pcm;rate=16000",
            modelUsed = "gemini-3.1-flash-tts-preview",
            voiceName = "Orus",
            languageCode = "si-LK",
        )
        assertEquals(16000, decoded.sampleRateHz)
        assertEquals(1, decoded.channels)
        assertEquals(4, decoded.pcmBytes.size)
    }

    @Test
    fun maleAndFemaleDeviceVoiceClassifierWorksCorrectly() {
        assertTrue(GlobalVoiceManager.looksMaleVoice("en-gb-x-gbd-network"))
        assertTrue(GlobalVoiceManager.looksMaleVoice("en-us-x-iom-local"))
        assertFalse(GlobalVoiceManager.looksFemaleVoice("en-gb-x-gbd-network"))
        assertTrue(GlobalVoiceManager.looksFemaleVoice("si-lk-x-sin-local"))
        assertTrue(GlobalVoiceManager.looksFemaleVoice("en-us-x-sfb-local"))
    }

    @Test
    fun wakeWordExtractorSeparatesStageATriggerFromTrailingCommand() {
        assertNull(WakeWordEngine.extractTrailingCommand(listOf("what is the weather"), "hey ultron"))
        assertEquals("", WakeWordEngine.extractTrailingCommand(listOf("Hey ULTRON"), "hey ultron"))
        assertEquals("", WakeWordEngine.extractTrailingCommand(listOf("හේ අල්ට්‍රොන්"), "hey ultron"))
        assertEquals(
            "YouTube open කරන්න",
            WakeWordEngine.extractTrailingCommand(listOf("Hey ULTRON, YouTube open කරන්න"), "hey ultron"),
        )
        assertEquals(
            "බැටරිය කීයද?",
            WakeWordEngine.extractTrailingCommand(listOf("අල්ට්‍රොන් බැටරිය කීයද?"), "hey ultron"),
        )
        assertNotNull(WakeWordEngine.extractTrailingCommand(listOf("ok ultron"), "hey ultron"))
    }

    @Test
    fun diagnosticsSnapshotFormatsCompleteReport() {
        val snap = VoiceDiagnosticsSnapshot(
            recognitionProvider = "com.google.android.googlequicksearchbox",
            recognitionAvailable = true,
            recognitionLanguage = "si-LK",
            micPermissionGranted = true,
            micStatus = "IDLE",
            micOwner = "NONE",
            ttsEngine = "gemini-3.1-flash-tts-preview + tts.google",
            activeProviderMode = "Neural AI + Offline Fallback",
            selectedVoiceTitle = "JARVIS",
            selectedVoiceGender = "Male (පිරිමි)",
            selectedNeuralVoice = "Charon",
            sinhalaNeuralAvailable = "Verified",
            sinhalaDeviceTtsAvailable = true,
            englishDeviceTtsAvailable = true,
            maleDeviceVoiceCount = 2,
            femaleDeviceVoiceCount = 1,
            lastRecognitionError = "ERROR_SERVER_DISCONNECTED (11)",
            lastRecognitionSuccess = "බැටරිය කීයද? (si-LK)",
            lastTtsError = "None",
            retryCount = 1,
            networkOnline = true,
            backgroundServiceRunning = true,
            floatingOrbRunning = false,
            audioFocusHeld = false,
        )
        val report = snap.toFormattedReport()
        assertTrue(report.contains("ULTRON Voice Diagnostics Report"))
        assertTrue(report.contains("JARVIS"))
        assertTrue(report.contains("Charon"))
        assertTrue(report.contains("ERROR_SERVER_DISCONNECTED (11)"))
        assertTrue(report.contains("Retry Count: 1"))
    }
}
