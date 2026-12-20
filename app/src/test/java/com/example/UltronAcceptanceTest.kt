package com.example

import com.example.ai.OfflineCommandProcessor
import com.example.ai.UltronAiEngine
import com.example.core.ConversationPhase
import com.example.core.ConversationStateManager
import com.example.core.PerformanceTracker
import com.example.core.ToolActionType
import com.example.core.UltronVoiceProfile
import com.example.core.VoiceDiagnosticsSnapshot
import com.example.voice.SpeechNormalizer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/**
 * Automated acceptance tests verifying the Stage 4 overhaul across all core
 * command understanding, multi-turn conversation, streaming JSON extraction,
 * diagnostics, and latency tracking scenarios.
 */
class UltronAcceptanceTest {

    private val offline = OfflineCommandProcessor()
    private val normalizer = SpeechNormalizer()

    @Before
    fun setUp() {
        PerformanceTracker.resetForTest()
    }

    @Test
    fun scenario1_flashlightOnVariantsAllResolveToFlashlightOn() {
        val inputs = listOf(
            "Flashlight එක ඔන් කරන්න",
            "Flashlight on කරන්න",
            "torch on",
            "ෆ්ලෑෂ් ලයිට් දාන්න",
            "Turn on the flashlight",
        )
        inputs.forEach { text ->
            val cmd = offline.process(text)
            assertNotNull("Expected match for '$text'", cmd)
            assertEquals("Expected FLASHLIGHT_ON for '$text'", "FLASHLIGHT_ON", cmd!!.intent)
            assertEquals(ToolActionType.TORCH_ON, cmd.actionType)
        }
    }

    @Test
    fun scenario2_flashlightOffVariantsAllResolveToFlashlightOff() {
        val inputs = listOf(
            "Flashlight එක ඔෆ් කරන්න",
            "Flashlight off",
            "torch නිවන්න",
            "ෆ්ලෑෂ් එක වහන්න",
        )
        inputs.forEach { text ->
            val cmd = offline.process(text)
            assertNotNull("Expected match for '$text'", cmd)
            assertEquals("Expected FLASHLIGHT_OFF for '$text'", "FLASHLIGHT_OFF", cmd!!.intent)
            assertEquals(ToolActionType.TORCH_OFF, cmd.actionType)
        }
    }

    @Test
    fun scenario3_flashlightToggleResolvesToTorchToggle() {
        val cmd = offline.process("Flashlight toggle කරන්න")
        assertNotNull(cmd)
        assertEquals("FLASHLIGHT_TOGGLE", cmd!!.intent)
        assertEquals(ToolActionType.TORCH_TOGGLE, cmd.actionType)
    }

    @Test
    fun scenario4_openYouTubeResolvesToOpenAppWithoutGenericError() {
        val cmd = offline.process("YouTube එක Open කරන්න")
        assertNotNull(cmd)
        assertEquals("OPEN_APP", cmd!!.intent)
        assertEquals(ToolActionType.OPEN_APP, cmd.actionType)
        assertEquals("YouTube", cmd.target)
        assertEquals("youtube", cmd.contextApp)
    }

    @Test
    fun scenario5_genericYouTubeSongAsksWhichSong() {
        val cmd = offline.process("YouTube එකෙන් සින්දුවක් Play කරන්න")
        assertNotNull(cmd)
        assertEquals("YOUTUBE_ASK_SONG", cmd!!.intent)
        assertTrue(cmd.needsClarification)
        assertEquals(ToolActionType.CLARIFY, cmd.actionType)
        assertEquals("හරි. මොන සින්දුවද අහන්න ඕනේ?", cmd.reply)
    }

    @Test
    fun scenario6_multiTurnYouTubeArtistToPopularChoiceFlow() {
        var fakeNow = 1_000L
        val state = ConversationStateManager(clockMs = { fakeNow }, taskTimeoutMs = 90_000L)

        // Turn 1: Ask which song -> store pending task
        val first = offline.process("YouTube එකෙන් සින්දුවක් Play කරන්න")
        assertEquals("YOUTUBE_ASK_SONG", first!!.intent)
        state.setPendingTask(com.example.core.PendingConversationTask.WaitingForYouTubeSong(fakeNow))
        assertEquals(ConversationPhase.WAITING_FOR_USER, state.phase.value)

        // Turn 2: Artist only -> asks specific vs popular
        fakeNow += 5_000L
        val second = state.resolveFollowUp("Arijit Singh ගේ සින්දුවක්")
        assertNotNull(second)
        assertEquals("youtube_ask_specific_song", second!!.intent)
        assertTrue(second.needsClarification)
        assertTrue(second.reply.contains("Arijit Singh"))

        // Turn 3: User chooses popular -> executes YouTube play with artist + popular songs
        fakeNow += 4_000L
        val third = state.resolveFollowUp("ජනප්‍රිය එකක් දාන්න")
        assertNotNull(third)
        assertEquals(ToolActionType.YOUTUBE_PLAY, third!!.actionType)
        assertTrue(third.query.contains("Arijit Singh", ignoreCase = true))
        assertTrue(third.query.contains("popular", ignoreCase = true))
        assertNull(state.currentPendingTaskOrNull())
    }

    @Test
    fun scenario7_multiTurnCancellationAndTimeout() {
        var fakeNow = 10_000L
        val state = ConversationStateManager(clockMs = { fakeNow }, taskTimeoutMs = 90_000L)
        state.setPendingTask(com.example.core.PendingConversationTask.WaitingForYouTubeSong(fakeNow))

        val cancelled = state.resolveFollowUp("නෑ, ඒක නවත්තන්න")
        assertNotNull(cancelled)
        assertEquals(ToolActionType.CANCEL_TASK, cancelled!!.actionType)
        assertNull(state.currentPendingTaskOrNull())

        // Timeout clears stale task automatically
        state.setPendingTask(com.example.core.PendingConversationTask.WaitingForYouTubeSong(fakeNow))
        fakeNow += 95_000L
        assertNull(state.currentPendingTaskOrNull())
        assertNull(state.resolveFollowUp("Tum Hi Ho"))
    }

    @Test
    fun scenario8_bluetoothSettingsAndDeviceInfoWorkLocally() {
        val bt = offline.process("Bluetooth settings open කරන්න")
        assertNotNull(bt)
        assertEquals(ToolActionType.OPEN_SETTINGS, bt!!.actionType)
        assertEquals("bluetooth", bt.target)

        val info = offline.process("phone model android version")
        assertNotNull(info)
        assertEquals("DEVICE_INFO", info!!.intent)
        assertEquals(ToolActionType.DEVICE_INFO, info.actionType)
    }

    @Test
    fun scenario9_speechNormalizerNeverRejectsClearCommandOnZeroOrLowScore() {
        val zeroScore = normalizer.normalize(
            rawMatches = listOf("YouTube open කරන්න"),
            confidenceScores = floatArrayOf(0.0f),
            usedLocale = "si-LK",
        )
        assertFalse(zeroScore.lowConfidenceWarning)

        val lowWithIntent = normalizer.normalize(
            rawMatches = listOf("flashlight on"),
            confidenceScores = floatArrayOf(0.18f),
            usedLocale = "en-US",
        )
        assertFalse(lowWithIntent.lowConfidenceWarning)

        val candidateBoost = normalizer.normalize(
            rawMatches = listOf("hello world", "torch on"),
            confidenceScores = floatArrayOf(0.40f, 0.25f),
            usedLocale = "en-US",
        )
        assertEquals("torch on", candidateBoost.normalizedText)
    }

    @Test
    fun scenario10_callCommandRequiresExplicitConfirmation() {
        val cmd = offline.process("අම්මට call කරන්න")
        assertNotNull(cmd)
        assertEquals(ToolActionType.CALL_CONTACT, cmd!!.actionType)
        assertTrue(cmd.requiresConfirmation)
    }

    @Test
    fun scenario11_streamingJsonExtractorParsesPartialSinhalaReply() {
        val chunk1 = """{"reply": "හරි, මම දැන්"""
        val chunk2 = """{"reply": "හරි, මම දැන් YouTube \"Arijit Singh\" සොයනවා.", "intent": "YOUTUBE_PLAY"}"""

        assertEquals("හරි, මම දැන්", UltronAiEngine.extractStreamingReplyField(chunk1))
        assertEquals("හරි, මම දැන් YouTube \"Arijit Singh\" සොයනවා.", UltronAiEngine.extractStreamingReplyField(chunk2))
        assertNull(UltronAiEngine.extractStreamingReplyField("""{"intent": "OPEN_APP"}"""))
    }

    @Test
    fun scenario12_performanceTrackerAndDiagnosticsReportIncludeAllMetrics() {
        PerformanceTracker.recordLocalExecution(14L)
        PerformanceTracker.recordAiFirstToken("gemini-3.5-flash-lite", 420L)
        PerformanceTracker.recordAiCompleted("gemini-3.5-flash-lite", 1150L, 420L)
        PerformanceTracker.recordAiTimeout()
        PerformanceTracker.recordTtsSynthesis(850L)
        PerformanceTracker.recordTtsPlaybackStart(910L)

        val perf = PerformanceTracker.metrics.value
        assertEquals(14L, perf.lastLocalExecMs)
        assertEquals(420L, perf.lastAiFirstTokenMs)
        assertEquals(1150L, perf.lastAiTotalMs)
        assertEquals(850L, perf.lastTtsSynthMs)
        assertEquals(910L, perf.lastTtsPlaybackStartMs)
        assertEquals(1, perf.aiTimeoutCount)

        val report = VoiceDiagnosticsSnapshot(
            activeProviderDetail = "Gemini Neural • Charon (si-LK)",
            conversationState = "IDLE",
            lastRoute = perf.lastRoute,
            lastLocalExecMs = perf.lastLocalExecMs,
            lastAiFirstTokenMs = perf.lastAiFirstTokenMs,
            lastAiTotalMs = perf.lastAiTotalMs,
            lastTtsSynthMs = perf.lastTtsSynthMs,
            lastTtsStartMs = perf.lastTtsPlaybackStartMs,
            aiTimeoutCount = perf.aiTimeoutCount,
        ).toFormattedReport()

        assertTrue(report.contains("Active Voice Provider: Gemini Neural • Charon (si-LK)"))
        assertTrue(report.contains("AI TTFT=420ms"))
        assertTrue(report.contains("LocalExec=14ms"))
        assertTrue(report.contains("TTS Synth=850ms"))
        assertTrue(report.contains("AI Timeouts: 1"))
    }

    @Test
    fun scenario13_allFiveMaleVoiceProfilesHaveUniqueGeminiVoiceIds() {
        val ids = UltronVoiceProfile.entries.map { it.geminiVoiceName }
        assertEquals(5, ids.size)
        assertEquals(5, ids.toSet().size)
        assertTrue(UltronVoiceProfile.entries.all { it.genderLabel.contains("Male") })
    }

    @Test
    fun scenario14_specificArtistSearchStillResolvesDirectly() {
        val cmd = offline.process("Arijit Singh ගේ සින්දුවක් හොයන්න")
        assertNotNull(cmd)
        assertEquals(ToolActionType.YOUTUBE_SEARCH, cmd!!.actionType)
        assertTrue(cmd.query.contains("Arijit Singh", ignoreCase = true))
    }
}
