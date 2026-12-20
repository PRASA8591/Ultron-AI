package com.example

import com.example.ai.OfflineCommandProcessor
import com.example.core.PlannedAction
import com.example.core.TaskExecutionEngine
import com.example.core.TaskState
import com.example.core.ToolActionType
import com.example.core.UltronToolCommand
import com.example.core.VerificationStatus
import com.example.phonecontrol.ActionExecutionResult
import com.example.voice.SpeechNormalizer
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UltronUpgradeTest {

    private val normalizer = SpeechNormalizer()
    private val offline = OfflineCommandProcessor()

    @Test
    fun normalizerFixesCommonMixedMisrecognitionsAndVocab() {
        val candidate = normalizer.normalize(
            rawMatches = listOf("hey altron play arijith sing on u tube"),
            confidenceScores = floatArrayOf(0.85f),
            customVocabularyCsv = "Arijit Singh, YouTube",
            usedLocale = "si-LK",
        )
        assertTrue(candidate.normalizedText.contains("ULTRON"))
        assertTrue(candidate.normalizedText.contains("YouTube"))
        assertTrue(candidate.normalizedText.contains("Arijit Singh"))
        assertFalse(candidate.lowConfidenceWarning)
    }

    @Test
    fun normalizerBoostsCustomVocabularyCandidate() {
        val candidate = normalizer.normalize(
            rawMatches = listOf("play something random", "play Arijit Singh"),
            confidenceScores = floatArrayOf(0.75f, 0.70f),
            customVocabularyCsv = "Arijit Singh",
            usedLocale = "en-US",
        )
        assertEquals("play Arijit Singh", candidate.normalizedText)
    }

    @Test
    fun lowConfidenceValidCommandIsAcceptedWithoutFalseRejection() {
        val valid = normalizer.normalize(
            rawMatches = listOf("අම්මට call කරන්න"),
            confidenceScores = floatArrayOf(0.50f),
            usedLocale = "si-LK",
        )
        assertFalse(valid.lowConfidenceWarning)
    }

    @Test
    fun missingConfidenceScoreDoesNotRejectClearCommand() {
        val valid = normalizer.normalize(
            rawMatches = listOf("flashlight එක ඔන් කරන්න"),
            confidenceScores = floatArrayOf(0.0f),
            usedLocale = "si-LK",
        )
        assertFalse(valid.lowConfidenceWarning)
    }

    @Test
    fun veryLowConfidenceUnrecognizableNoiseRequestsClarification() {
        val noisy = normalizer.normalize(
            rawMatches = listOf("zzz hmm"),
            confidenceScores = floatArrayOf(0.12f),
            usedLocale = "si-LK",
        )
        assertTrue(noisy.lowConfidenceWarning)
        assertNotNull(noisy.clarificationSi)
    }

    @Test
    fun cancelPhraseIsDetectedInSinhalaAndEnglish() {
        assertTrue(normalizer.isCancelCommand("ULTRON, මේක නවත්තන්න"))
        assertTrue(normalizer.isCancelCommand("cancel"))
        assertFalse(normalizer.isCancelCommand("YouTube එකට යන්න"))
    }

    @Test
    fun offlineGenericYouTubeMusicRequestAsksWhichSong() {
        val cmd = offline.process("ULTRON, YouTube එකේ music play කරන්න.")
        assertNotNull(cmd)
        assertEquals("YOUTUBE_ASK_SONG", cmd!!.intent)
        assertEquals(ToolActionType.CLARIFY, cmd.actionType)
        assertTrue(cmd.needsClarification)
        assertEquals("youtube", cmd.contextApp)
    }

    @Test
    fun offlineSpecificYouTubeSongRequestPlaysDirectly() {
        val cmd = offline.process("ULTRON, YouTube එකේ Tum Hi Ho play කරන්න.")
        assertNotNull(cmd)
        assertEquals("YOUTUBE_PLAY", cmd!!.intent)
        assertEquals(ToolActionType.YOUTUBE_PLAY, cmd.actionType)
        assertEquals("youtube", cmd.contextApp)
        assertTrue(cmd.query.contains("Tum Hi Ho", ignoreCase = true))
    }

    @Test
    fun offlineArijitSinghSearchUsesYouTubeSearchNotHome() {
        val cmd = offline.process("ULTRON, Arijit Singh ගේ සින්දුවක් හොයන්න.")
        assertNotNull(cmd)
        assertEquals(ToolActionType.YOUTUBE_SEARCH, cmd!!.actionType)
        assertTrue(cmd.query.contains("Arijit Singh", ignoreCase = true))
    }

    @Test
    fun offlineContextualFollowUpResolvesInsideYouTube() {
        val cmd = offline.process(
            input = "දැන් මට Arijit Singh ගේ සින්දුවක් දාන්න.",
            activeContextApp = "youtube",
        )
        assertNotNull(cmd)
        assertEquals(ToolActionType.YOUTUBE_PLAY, cmd!!.actionType)
        assertEquals("youtube", cmd.contextApp)
    }

    @Test
    fun offlineCallRequiresConfirmation() {
        val cmd = offline.process("ULTRON, අම්මට Call කරන්න.")
        assertNotNull(cmd)
        assertEquals(ToolActionType.CALL_CONTACT, cmd!!.actionType)
        assertTrue(cmd.requiresConfirmation)
    }

    @Test
    fun offlineWhatsAppPreparesConfirmation() {
        val cmd = offline.process("ULTRON, WhatsApp එකෙන් Message එකක් යවන්න.")
        assertNotNull(cmd)
        assertEquals(ToolActionType.WHATSAPP_MESSAGE, cmd!!.actionType)
        assertTrue(cmd.requiresConfirmation)
    }

    @Test
    fun offlineVoiceChangeOpensVoiceSelectionCenter() {
        val cmd = offline.process("ULTRON, ඔයාගේ Voice එක වෙනස් කරන්න.")
        assertNotNull(cmd)
        assertEquals(ToolActionType.OPEN_VOICE_SETTINGS, cmd!!.actionType)
    }

    @Test
    fun offlineCancelCommandMapsToCancelTask() {
        val cmd = offline.process("ULTRON, මේක නවත්තන්න.")
        assertNotNull(cmd)
        assertEquals(ToolActionType.CANCEL_TASK, cmd!!.actionType)
    }

    @Test
    fun taskExecutionEngineExecutesSequentialStepsAndRecordsVerification() = runTest {
        val executed = mutableListOf<ToolActionType>()
        val engine = TaskExecutionEngine(
            stepExecutor = { step ->
                executed.add(step.type)
                if (step.type == ToolActionType.OPEN_APP) {
                    ActionExecutionResult(true, "YouTube විවෘත කළා.", verification = VerificationStatus.APPLICATION_LAUNCHED)
                } else {
                    ActionExecutionResult(true, "YouTube සෙවුම ආරම්භ කළා.", verification = VerificationStatus.TASK_STARTED)
                }
            }
        )
        val plan = UltronToolCommand(
            intent = "youtube_search",
            reply = "YouTube හි සොයනවා.",
            actionType = ToolActionType.YOUTUBE_SEARCH,
            actions = listOf(
                PlannedAction(ToolActionType.OPEN_APP, target = "YouTube"),
                PlannedAction(ToolActionType.YOUTUBE_SEARCH, target = "YouTube", query = "Arijit Singh"),
            ),
        )
        val record = engine.executePlan("YouTube Arijit Singh", plan)
        assertEquals(TaskState.COMPLETED, record.overallState)
        assertEquals(listOf(ToolActionType.OPEN_APP, ToolActionType.YOUTUBE_SEARCH), executed)
        assertEquals(VerificationStatus.APPLICATION_LAUNCHED, record.steps[0].verification)
        assertEquals(VerificationStatus.TASK_STARTED, record.steps[1].verification)
    }

    @Test
    fun taskExecutionEngineStopsRemainingStepsOnCancel() = runTest {
        lateinit var engine: TaskExecutionEngine
        val executed = mutableListOf<ToolActionType>()
        engine = TaskExecutionEngine(
            stepExecutor = { step ->
                executed.add(step.type)
                engine.requestCancel()
                ActionExecutionResult(true, "Step 1 done", verification = VerificationStatus.APPLICATION_LAUNCHED)
            }
        )
        val plan = UltronToolCommand(
            intent = "multi",
            reply = "Running",
            actionType = ToolActionType.OPEN_APP,
            actions = listOf(
                PlannedAction(ToolActionType.OPEN_APP, target = "YouTube"),
                PlannedAction(ToolActionType.YOUTUBE_SEARCH, target = "YouTube", query = "music"),
            ),
        )
        val record = engine.executePlan("multi", plan)
        assertEquals(TaskState.CANCELLED, record.overallState)
        assertEquals(listOf(ToolActionType.OPEN_APP), executed)
        assertEquals(TaskState.CANCELLED, record.steps[1].state)
    }
}
