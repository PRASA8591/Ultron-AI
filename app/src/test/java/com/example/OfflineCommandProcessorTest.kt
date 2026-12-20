package com.example

import com.example.ai.OfflineCommandProcessor
import com.example.core.CustomCommand
import com.example.core.ToolActionType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test

class OfflineCommandProcessorTest {

    private val processor = OfflineCommandProcessor()

    @Test
    fun parsesSinhalaAndEnglishTorchCommands() {
        val onCmd = processor.process("ෆ්ලෑෂ්ලයිට් දැල්වන්න")
        assertNotNull(onCmd)
        assertEquals(ToolActionType.TORCH_ON, onCmd?.actionType)

        val offCmd = processor.process("turn off flashlight")
        assertNotNull(offCmd)
        assertEquals(ToolActionType.TORCH_OFF, offCmd?.actionType)
    }

    @Test
    fun parsesVolumePercentAndMute() {
        val setCmd = processor.process("volume 70")
        assertEquals(ToolActionType.VOLUME_SET, setCmd?.actionType)
        assertEquals(70, setCmd?.numericValue)

        val muteCmd = processor.process("ශබ්දය නිශ්ශබ්ද කරන්න")
        assertEquals(ToolActionType.VOLUME_MUTE, muteCmd?.actionType)
    }

    @Test
    fun parsesSensitiveCallWithConfirmationRequired() {
        val callCmd = processor.process("අම්මට call එකක් ගන්න")
        assertNotNull(callCmd)
        assertEquals(ToolActionType.CALL_CONTACT, callCmd?.actionType)
        assertTrue(callCmd?.requiresConfirmation == true)
    }

    @Test
    fun parsesCustomCommandPriority() {
        val custom = listOf(
            CustomCommand(
                id = "c1",
                triggerPhrase = "රෑ වුණා",
                actionType = ToolActionType.TORCH_ON.name,
                target = "",
                enabled = true,
            )
        )
        val result = processor.process("ULTRON රෑ වුණා", custom)
        assertNotNull(result)
        assertEquals(ToolActionType.TORCH_ON, result?.actionType)
        assertTrue(result?.offlineSource == true)
    }

    @Test
    fun parsesAppLaunchAndSettings() {
        val yt = processor.process("YouTube විවෘත කරන්න")
        assertEquals(ToolActionType.OPEN_APP, yt?.actionType)
        assertEquals("YouTube", yt?.target)

        val wifi = processor.process("wifi settings")
        assertEquals(ToolActionType.OPEN_SETTINGS, wifi?.actionType)
        assertEquals("wifi", wifi?.target)
    }
}
