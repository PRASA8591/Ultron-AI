package com.example.voice

import android.media.AudioAttributes
import android.media.AudioFormat
import android.media.AudioTrack
import android.media.PlaybackParams
import android.util.Log
import com.example.core.PerformanceTracker
import com.example.core.UltronVoiceProfile
import com.example.core.VoiceAvailabilityState
import com.google.firebase.Firebase
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.InlineDataPart
import com.google.firebase.ai.type.PublicPreviewAPI
import com.google.firebase.ai.type.ResponseModality
import com.google.firebase.ai.type.SpeechConfig
import com.google.firebase.ai.type.Voice
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.nio.ByteBuffer
import java.nio.ByteOrder
import java.util.LinkedHashMap

data class SynthesizedAudio(
    val pcmBytes: ByteArray,
    val sampleRateHz: Int,
    val channels: Int,
    val modelUsed: String,
    val voiceName: String,
    val languageCode: String,
)

/**
 * Real cloud neural TTS engine backed by Firebase AI Logic (zero API key required, App Check attested).
 * Uses ONLY the documented supported model (`gemini-3.1-flash-tts-preview`) with 5 distinct male voices:
 * - JARVIS -> Charon (en-GB / si-LK)
 * - ULTRON ORIGINAL -> Orus
 * - ULTRON COMMANDER -> Algenib
 * - ULTRON NEURAL -> Fenrir
 * - ULTRON NATURAL -> Puck
 */
class NeuralTtsEngine {

    private val _availabilityByProfile = MutableStateFlow<Map<UltronVoiceProfile, VoiceAvailabilityState>>(
        UltronVoiceProfile.entries.associateWith { VoiceAvailabilityState.UNTESTED }
    )
    val availabilityByProfile: StateFlow<Map<UltronVoiceProfile, VoiceAvailabilityState>> =
        _availabilityByProfile.asStateFlow()

    private val _lastError = MutableStateFlow("None")
    val lastError: StateFlow<String> = _lastError.asStateFlow()

    private val _lastModelUsed = MutableStateFlow(SUPPORTED_TTS_MODEL)
    val lastModelUsed: StateFlow<String> = _lastModelUsed.asStateFlow()

    private val _sinhalaNeuralStatus = MutableStateFlow("Untested")
    val sinhalaNeuralStatus: StateFlow<String> = _sinhalaNeuralStatus.asStateFlow()

    @Volatile
    private var activeTrack: AudioTrack? = null

    @Volatile
    private var stopRequested = false

    // Bounded in-memory LRU cache for instant repeated preview comparisons
    private val previewCache = object : LinkedHashMap<String, SynthesizedAudio>(12, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, SynthesizedAudio>?): Boolean {
            return size > 12
        }
    }

    private fun updateProfileAvailability(profile: UltronVoiceProfile, state: VoiceAvailabilityState) {
        _availabilityByProfile.value = _availabilityByProfile.value.toMutableMap().apply {
            put(profile, state)
        }
    }

    suspend fun synthesize(
        text: String,
        profile: UltronVoiceProfile,
        languageCode: String,
        preferredPronunciation: String = "ULTRON",
        useCache: Boolean = false,
    ): Result<SynthesizedAudio> {
        val cleanText = text.trim()
        if (cleanText.isEmpty()) {
            return Result.failure(IllegalArgumentException("Empty text"))
        }

        val cacheKey = "${profile.name}|$languageCode|$cleanText"
        if (useCache) {
            synchronized(previewCache) {
                previewCache[cacheKey]?.let { cached ->
                    PerformanceTracker.recordTtsSynthesis(0L)
                    return Result.success(cached)
                }
            }
        }

        updateProfileAvailability(profile, VoiceAvailabilityState.LOADING)

        val spokenText = if (preferredPronunciation.isNotBlank() && preferredPronunciation != "ULTRON") {
            cleanText.replace("ULTRON", preferredPronunciation, ignoreCase = true)
        } else {
            cleanText
        }

        val synthStartMs = System.currentTimeMillis()
        var lastEx: Exception? = null

        // Attempt 1: with systemInstruction. Attempt 2 (non-auth/non-timeout only): inline style prompt.
        for (useSystemInstruction in listOf(true, false)) {
            try {
                val audio = withTimeout(SYNTHESIS_TIMEOUT_MS) {
                    callGeminiTts(
                        modelName = SUPPORTED_TTS_MODEL,
                        text = spokenText,
                        profile = profile,
                        languageCode = languageCode,
                        useSystemInstruction = useSystemInstruction,
                    )
                }
                val elapsed = System.currentTimeMillis() - synthStartMs
                PerformanceTracker.recordTtsSynthesis(elapsed)
                _lastModelUsed.value = SUPPORTED_TTS_MODEL
                _lastError.value = "None"
                updateProfileAvailability(profile, VoiceAvailabilityState.VERIFIED)
                if (languageCode.startsWith("si")) {
                    _sinhalaNeuralStatus.value = "Verified ($SUPPORTED_TTS_MODEL • ${profile.geminiVoiceName})"
                }
                if (useCache) {
                    synchronized(previewCache) {
                        previewCache[cacheKey] = audio
                    }
                }
                return Result.success(audio)
            } catch (e: TimeoutCancellationException) {
                lastEx = e
                Log.w(TAG, "TTS model $SUPPORTED_TTS_MODEL timed out after ${SYNTHESIS_TIMEOUT_MS}ms", e)
                break
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                lastEx = e
                val msg = e.message.orEmpty().lowercase()
                Log.w(TAG, "TTS attempt (sysInstr=$useSystemInstruction) failed: ${e.message}")
                if ("app check" in msg || "403" in msg || "401" in msg || "quota" in msg || "429" in msg) {
                    break
                }
            }
        }

        PerformanceTracker.recordTtsSynthesis(System.currentTimeMillis() - synthStartMs)
        val errMsg = lastEx?.localizedMessage ?: "Neural TTS failed."
        _lastError.value = errMsg
        updateProfileAvailability(profile, VoiceAvailabilityState.FALLBACK_ONLY)
        if (languageCode.startsWith("si")) {
            _sinhalaNeuralStatus.value = "Unavailable ($errMsg)"
        }
        return Result.failure(lastEx ?: IllegalStateException(errMsg))
    }

    @OptIn(PublicPreviewAPI::class)
    private suspend fun callGeminiTts(
        modelName: String,
        text: String,
        profile: UltronVoiceProfile,
        languageCode: String,
        useSystemInstruction: Boolean,
    ): SynthesizedAudio {
        val styleLine = "Read aloud cleanly without extra commentary. ${profile.stylePrompt} Language locale: $languageCode."
        val model = Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                responseModalities = listOf(ResponseModality.AUDIO)
                speechConfig = SpeechConfig(
                    voice = Voice(profile.geminiVoiceName),
                    languageCode = languageCode,
                )
            },
            systemInstruction = if (useSystemInstruction) {
                content("system") { text("You are a text-to-speech voice engine. $styleLine") }
            } else null,
        )

        val prompt = if (useSystemInstruction) text else "[$styleLine]\n$text"
        val response = model.generateContent(prompt)
        val audioPart = response.candidates
            .firstOrNull()
            ?.content
            ?.parts
            ?.filterIsInstance<InlineDataPart>()
            ?.firstOrNull { part -> part.mimeType.startsWith("audio/") && part.inlineData.isNotEmpty() }
            ?: throw IllegalStateException("No audio bytes returned by $modelName")

        return decodeAudioPayload(
            raw = audioPart.inlineData,
            mimeType = audioPart.mimeType,
            modelUsed = modelName,
            voiceName = profile.geminiVoiceName,
            languageCode = languageCode,
        )
    }

    suspend fun play(
        audio: SynthesizedAudio,
        speed: Float = 1.0f,
        pitch: Float = 1.0f,
        volume: Float = 1.0f,
    ) = withContext(Dispatchers.IO) {
        stopRequested = false
        stopPlayback()

        val channelMask = if (audio.channels >= 2) {
            AudioFormat.CHANNEL_OUT_STEREO
        } else {
            AudioFormat.CHANNEL_OUT_MONO
        }
        val minBuf = AudioTrack.getMinBufferSize(
            audio.sampleRateHz,
            channelMask,
            AudioFormat.ENCODING_PCM_16BIT,
        ).coerceAtLeast(4096)

        val track = AudioTrack.Builder()
            .setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(AudioAttributes.USAGE_ASSISTANT)
                    .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                    .build()
            )
            .setAudioFormat(
                AudioFormat.Builder()
                    .setEncoding(AudioFormat.ENCODING_PCM_16BIT)
                    .setSampleRate(audio.sampleRateHz)
                    .setChannelMask(channelMask)
                    .build()
            )
            .setTransferMode(AudioTrack.MODE_STREAM)
            .setBufferSizeInBytes(maxOf(minBuf, audio.pcmBytes.size.coerceAtMost(65536)))
            .build()

        activeTrack = track
        try {
            track.setVolume(volume.coerceIn(0.1f, 1.0f))
            try {
                val safeSpeed = speed.coerceIn(0.6f, 1.8f)
                val safePitch = pitch.coerceIn(0.6f, 1.5f)
                if (safeSpeed != 1.0f || safePitch != 1.0f) {
                    track.playbackParams = PlaybackParams().apply {
                        setSpeed(safeSpeed)
                        setPitch(safePitch)
                    }
                }
            } catch (_: Exception) {
            }

            track.play()
            var offset = 0
            val chunkSize = 4096
            while (!stopRequested && offset < audio.pcmBytes.size) {
                val toWrite = minOf(chunkSize, audio.pcmBytes.size - offset)
                val written = track.write(audio.pcmBytes, offset, toWrite)
                if (written <= 0) break
                offset += written
            }
            if (!stopRequested) {
                val frameBytes = 2 * audio.channels
                val durationMs = ((audio.pcmBytes.size.toLong() / frameBytes) * 1000L) /
                    (audio.sampleRateHz.coerceAtLeast(8000))
                val tailWaitMs = (durationMs / 10).coerceIn(80L, 450L)
                kotlinx.coroutines.delay(tailWaitMs)
            }
        } finally {
            runCatching { track.stop() }
            runCatching { track.release() }
            if (activeTrack === track) activeTrack = null
        }
    }

    fun stopPlayback() {
        stopRequested = true
        val track = activeTrack
        activeTrack = null
        if (track != null) {
            runCatching { track.pause() }
            runCatching { track.flush() }
            runCatching { track.stop() }
            runCatching { track.release() }
        }
    }

    companion object {
        private const val TAG = "NeuralTtsEngine"
        const val SUPPORTED_TTS_MODEL = "gemini-3.1-flash-tts-preview"
        private const val SYNTHESIS_TIMEOUT_MS = 9_000L

        internal fun decodeAudioPayload(
            raw: ByteArray,
            mimeType: String,
            modelUsed: String,
            voiceName: String,
            languageCode: String,
        ): SynthesizedAudio {
            // Detect RIFF/WAVE header
            if (raw.size > 44 &&
                raw[0] == 'R'.code.toByte() &&
                raw[1] == 'I'.code.toByte() &&
                raw[2] == 'F'.code.toByte() &&
                raw[3] == 'F'.code.toByte()
            ) {
                val bb = ByteBuffer.wrap(raw).order(ByteOrder.LITTLE_ENDIAN)
                val channels = bb.getShort(22).toInt().coerceIn(1, 2)
                val sampleRate = bb.getInt(24).coerceIn(8000, 48000)
                // Locate "data" chunk safely
                var pos = 12
                while (pos + 8 <= raw.size) {
                    val isData = raw[pos] == 'd'.code.toByte() &&
                        raw[pos + 1] == 'a'.code.toByte() &&
                        raw[pos + 2] == 't'.code.toByte() &&
                        raw[pos + 3] == 'a'.code.toByte()
                    val size = bb.getInt(pos + 4).coerceAtLeast(0)
                    if (isData) {
                        val start = (pos + 8).coerceAtMost(raw.size)
                        val end = (start + size).coerceAtMost(raw.size)
                        return SynthesizedAudio(
                            pcmBytes = raw.copyOfRange(start, end),
                            sampleRateHz = sampleRate,
                            channels = channels,
                            modelUsed = modelUsed,
                            voiceName = voiceName,
                            languageCode = languageCode,
                        )
                    }
                    pos += 8 + size
                }
            }

            // Raw L16 PCM payload (e.g., "audio/L16;codec=pcm;rate=24000")
            val rateMatch = Regex("rate=(\\d+)").find(mimeType)?.groupValues?.getOrNull(1)?.toIntOrNull()
            val sampleRate = (rateMatch ?: 24000).coerceIn(8000, 48000)
            return SynthesizedAudio(
                pcmBytes = raw,
                sampleRateHz = sampleRate,
                channels = 1,
                modelUsed = modelUsed,
                voiceName = voiceName,
                languageCode = languageCode,
            )
        }
    }
}
