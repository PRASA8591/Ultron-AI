package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Cancel
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.HourglassTop
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Person
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.example.core.OrbState
import com.example.core.TaskExecutionRecord
import com.example.core.TaskState
import com.example.ui.UltronViewModel
import com.example.ui.components.UltronCard
import com.example.ui.components.UltronOrbCanvas
import com.example.ui.components.UltronStatusPill
import com.example.ui.theme.UltronAmber
import com.example.ui.theme.UltronBorder
import com.example.ui.theme.UltronBorderGlow
import com.example.ui.theme.UltronCrimson
import com.example.ui.theme.UltronCyan
import com.example.ui.theme.UltronEmerald
import com.example.ui.theme.UltronSurface
import com.example.ui.theme.UltronSurfaceElevated
import com.example.ui.theme.UltronTextMuted
import com.example.ui.theme.UltronTextPrimary
import com.example.ui.theme.UltronTextSecondary
import com.example.ui.theme.UltronVoid

@Composable
fun VoiceAssistantScreen(
    viewModel: UltronViewModel,
    onOpenVoiceCenter: () -> Unit = {},
) {
    val orbState by viewModel.orbState.collectAsState()
    val audioLevel by viewModel.audioLevel.collectAsState()
    val isListening by viewModel.isListening.collectAsState()
    val isSpeaking by viewModel.isSpeaking.collectAsState()
    val partialText by viewModel.partialTranscript.collectAsState()
    val assistantReply by viewModel.assistantReply.collectAsState()
    val lastPrompt by viewModel.lastUserPrompt.collectAsState()
    val pendingConfirm by viewModel.pendingConfirmation.collectAsState()
    val aiOnline by viewModel.effectiveAiOnline.collectAsState()
    val voiceStatus by viewModel.voiceEngineStatus.collectAsState()
    val activeTask by viewModel.activeTask.collectAsState()
    val activeVoiceLabel by viewModel.activeVoiceLabel.collectAsState()
    val activeAppContext by viewModel.activeAppContext.collectAsState()
    val confidenceNote by viewModel.lastConfidenceNote.collectAsState()
    val fallbackNotice by viewModel.usingFallbackNotice.collectAsState()
    val isRecovering by viewModel.isRecovering.collectAsState()

    var inputText by remember { mutableStateOf("") }

    val quickPrompts = remember {
        listOf(
            "YouTube එකේ music play කරන්න",
            "Arijit Singh ගේ සින්දුවක් හොයන්න",
            "අම්මට Call එකක් ගන්න",
            "ඔයාගේ Voice එක වෙනස් කරන්න",
            "සිංහලෙන් කතා කරන්න",
            "බැටරිය කීයද?",
            "මේක නවත්තන්න",
        )
    }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(UltronVoid)
            .padding(horizontal = 16.dp),
    ) {
        Column(
            modifier = Modifier
                .weight(1f)
                .verticalScroll(rememberScrollState()),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(modifier = Modifier.height(10.dp))
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                UltronStatusPill(
                    label = when (orbState) {
                        OrbState.IDLE -> "IDLE • සූදානම්"
                        OrbState.LISTENING -> "LISTENING • සවන් දෙනවා"
                        OrbState.THINKING -> "THINKING • සිතමින්"
                        OrbState.EXECUTING -> "EXECUTING • ක්‍රියාත්මකයි"
                        OrbState.RECOVERING -> "RECOVERING • නැවත සම්බන්ධ වෙමින්"
                        OrbState.SPEAKING -> "SPEAKING • කතා කරමින්"
                        OrbState.ERROR -> "ATTENTION"
                    },
                    activeColor = when (orbState) {
                        OrbState.IDLE -> UltronAmber
                        OrbState.ERROR -> Color(0xFFFF7A18)
                        OrbState.EXECUTING -> UltronCyan
                        OrbState.RECOVERING -> Color(0xFFFFC145)
                        else -> UltronCrimson
                    },
                )
                UltronStatusPill(
                    label = if (aiOnline) "GEMINI AI" else "OFFLINE",
                    activeColor = if (aiOnline) UltronEmerald else UltronAmber,
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Voice Profile & Active App Context chips
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Surface(
                    color = UltronSurfaceElevated,
                    shape = RoundedCornerShape(50),
                    border = BorderStroke(1.dp, UltronBorder),
                    modifier = Modifier
                        .clip(RoundedCornerShape(50))
                        .clickable(onClick = onOpenVoiceCenter)
                        .testTag("open_voice_center_chip"),
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        Icon(
                            imageVector = Icons.Filled.GraphicEq,
                            contentDescription = "Voice Profile",
                            tint = UltronCrimson,
                            modifier = Modifier.size(16.dp),
                        )
                        Text(
                            text = activeVoiceLabel,
                            style = MaterialTheme.typography.labelSmall,
                            color = UltronTextPrimary,
                        )
                    }
                }
                if (activeAppContext.isNotBlank()) {
                    UltronStatusPill(
                        label = "CTX: ${activeAppContext.uppercase()}",
                        activeColor = UltronCyan,
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Interactive glowing ULTRON Orb
            Box(
                modifier = Modifier
                    .clip(CircleShape)
                    .clickable {
                        if (isListening || isSpeaking) viewModel.stopListeningOrSpeaking()
                        else viewModel.startVoiceListening()
                    }
                    .testTag("voice_orb_button"),
                contentAlignment = Alignment.Center,
            ) {
                UltronOrbCanvas(
                    state = orbState,
                    audioLevel = audioLevel,
                    size = 210.dp,
                )
            }

            Spacer(modifier = Modifier.height(8.dp))
            Text(
                text = when {
                    isRecovering -> "හඬ සේවාව නැවත සම්බන්ධ කරමින්... මොහොතක් රැඳෙන්න."
                    isListening && partialText.isNotBlank() -> "\"$partialText\""
                    isListening -> "දැන් සිංහලෙන් හෝ English වලින් කතා කරන්න..."
                    orbState == OrbState.EXECUTING -> "බහු-පියවර කාර්යය ක්‍රියාත්මක වෙමින්..."
                    isSpeaking -> "නැවැත්වීමට Orb එක Tap කරන්න"
                    else -> "කතා කිරීමට Orb එක Tap කරන්න"
                },
                style = MaterialTheme.typography.bodyMedium,
                color = when {
                    isRecovering -> UltronAmber
                    isListening -> UltronCrimson
                    orbState == OrbState.EXECUTING -> UltronCyan
                    else -> UltronTextSecondary
                },
                textAlign = TextAlign.Center,
            )
            if (confidenceNote.isNotBlank()) {
                Spacer(modifier = Modifier.height(2.dp))
                Text(
                    text = confidenceNote,
                    style = MaterialTheme.typography.labelSmall,
                    color = UltronTextMuted,
                )
            }

            val noticeText = fallbackNotice ?: if (!voiceStatus.sinhalaTtsSupported) voiceStatus.statusNoteSi else null
            if (!noticeText.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(10.dp))
                Surface(
                    color = UltronAmber.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(12.dp),
                    border = BorderStroke(1.dp, UltronAmber.copy(alpha = 0.4f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Text(
                        text = noticeText,
                        style = MaterialTheme.typography.bodySmall,
                        color = UltronAmber,
                        modifier = Modifier.padding(10.dp),
                    )
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Multi-Step Task Execution Progress Card
            AnimatedVisibility(visible = activeTask != null && activeTask!!.steps.isNotEmpty()) {
                activeTask?.let { task ->
                    TaskProgressCard(
                        task = task,
                        onCancel = { viewModel.cancelActiveTask() },
                    )
                    Spacer(modifier = Modifier.height(12.dp))
                }
            }

            // Last user utterance
            if (lastPrompt.isNotBlank()) {
                UltronCard(containerColor = UltronSurfaceElevated) {
                    Text(
                        text = "ඔබ:",
                        style = MaterialTheme.typography.labelMedium,
                        color = UltronTextMuted,
                    )
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = lastPrompt,
                        style = MaterialTheme.typography.bodyLarge,
                        color = UltronTextPrimary,
                    )
                }
                Spacer(modifier = Modifier.height(10.dp))
            }

            // ULTRON Response Card
            UltronCard(borderColor = UltronBorderGlow) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Text(
                        text = "ULTRON:",
                        style = MaterialTheme.typography.labelMedium,
                        color = UltronCrimson,
                    )
                    Row {
                        IconButton(onClick = { viewModel.speakText(assistantReply) }) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.VolumeUp,
                                contentDescription = "නැවත අසන්න",
                                tint = UltronTextSecondary,
                                modifier = Modifier.size(20.dp),
                            )
                        }
                        if (isSpeaking) {
                            IconButton(onClick = { viewModel.stopListeningOrSpeaking() }) {
                                Icon(
                                    imageVector = Icons.Filled.Stop,
                                    contentDescription = "කතාව නවත්වන්න",
                                    tint = UltronCrimson,
                                    modifier = Modifier.size(20.dp),
                                )
                            }
                        }
                    }
                }
                Text(
                    text = assistantReply,
                    style = MaterialTheme.typography.titleMedium,
                    color = UltronTextPrimary,
                )
            }

            // Sensitive Action Confirmation + Contact Disambiguation Gate
            AnimatedVisibility(visible = pendingConfirm != null) {
                pendingConfirm?.let { confirm ->
                    Spacer(modifier = Modifier.height(12.dp))
                    Surface(
                        color = UltronAmber.copy(alpha = 0.14f),
                        shape = RoundedCornerShape(18.dp),
                        border = BorderStroke(1.5.dp, UltronAmber),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("confirmation_card"),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.Warning,
                                    contentDescription = null,
                                    tint = UltronAmber,
                                )
                                Text(
                                    text = if (confirm.disambiguationOptions.isNotEmpty()) {
                                        "නිවැරදි සම්බන්ධතාවය තෝරන්න"
                                    } else {
                                        "තහවුරු කිරීම අවශ්‍යයි"
                                    },
                                    style = MaterialTheme.typography.titleMedium,
                                    color = UltronAmber,
                                )
                            }
                            Spacer(modifier = Modifier.height(8.dp))
                            Text(
                                text = confirm.descriptionSi,
                                style = MaterialTheme.typography.bodyLarge,
                                color = UltronTextPrimary,
                            )

                            if (confirm.disambiguationOptions.isNotEmpty()) {
                                Spacer(modifier = Modifier.height(10.dp))
                                Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                                    confirm.disambiguationOptions.forEach { contact ->
                                        Surface(
                                            color = UltronSurfaceElevated,
                                            shape = RoundedCornerShape(12.dp),
                                            border = BorderStroke(1.dp, UltronBorder),
                                            modifier = Modifier
                                                .fillMaxWidth()
                                                .clip(RoundedCornerShape(12.dp))
                                                .clickable { viewModel.selectDisambiguatedContact(contact) },
                                        ) {
                                            Row(
                                                modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                                verticalAlignment = Alignment.CenterVertically,
                                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                            ) {
                                                Icon(Icons.Filled.Person, contentDescription = null, tint = UltronCyan)
                                                Column {
                                                    Text(contact.name, style = MaterialTheme.typography.bodyLarge, color = UltronTextPrimary)
                                                    Text(contact.phoneNumber, style = MaterialTheme.typography.bodySmall, color = UltronTextMuted)
                                                }
                                            }
                                        }
                                    }
                                }
                            } else {
                                Spacer(modifier = Modifier.height(12.dp))
                                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                                    OutlinedButton(
                                        onClick = { viewModel.cancelPendingAction() },
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("confirm_no_button"),
                                    ) {
                                        Icon(Icons.Filled.Close, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("නැහැ")
                                    }
                                    Button(
                                        onClick = { viewModel.confirmPendingAction() },
                                        colors = ButtonDefaults.buttonColors(
                                            containerColor = UltronCrimson,
                                            contentColor = Color.White,
                                        ),
                                        modifier = Modifier
                                            .weight(1f)
                                            .height(48.dp)
                                            .testTag("confirm_yes_button"),
                                    ) {
                                        Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("ඔව්, කරන්න")
                                    }
                                }
                            }
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Quick Sinhala Suggestions
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                quickPrompts.forEach { sample ->
                    Surface(
                        color = UltronSurface,
                        shape = RoundedCornerShape(50),
                        border = BorderStroke(1.dp, UltronBorder),
                        modifier = Modifier
                            .clip(RoundedCornerShape(50))
                            .clickable { viewModel.submitCommand(sample, autoSpeak = true) },
                    ) {
                        Text(
                            text = sample,
                            style = MaterialTheme.typography.bodySmall,
                            color = UltronTextSecondary,
                            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))
        }

        // Bottom Text + Mic Input Bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                placeholder = {
                    Text(
                        "සිංහලෙන් හෝ English වලින් ලියන්න...",
                        style = MaterialTheme.typography.bodyMedium,
                        color = UltronTextMuted,
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(16.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedBorderColor = UltronCrimson,
                    unfocusedBorderColor = UltronBorder,
                    focusedContainerColor = UltronSurface,
                    unfocusedContainerColor = UltronSurface,
                    focusedTextColor = UltronTextPrimary,
                    unfocusedTextColor = UltronTextPrimary,
                ),
                modifier = Modifier
                    .weight(1f)
                    .testTag("assistant_command_input"),
            )

            Surface(
                shape = CircleShape,
                color = if (inputText.isNotBlank()) UltronCrimson else UltronSurfaceElevated,
                modifier = Modifier
                    .size(52.dp)
                    .clip(CircleShape)
                    .clickable {
                        if (inputText.isNotBlank()) {
                            viewModel.submitCommand(inputText, autoSpeak = true)
                            inputText = ""
                        } else if (isListening) {
                            viewModel.stopListeningOrSpeaking()
                        } else {
                            viewModel.startVoiceListening()
                        }
                    }
                    .testTag("assistant_send_or_mic_button"),
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = when {
                            inputText.isNotBlank() -> Icons.AutoMirrored.Filled.Send
                            isListening -> Icons.Filled.Stop
                            else -> Icons.Filled.Mic
                        },
                        contentDescription = if (inputText.isNotBlank()) "යවන්න" else "කතා කරන්න",
                        tint = if (inputText.isNotBlank() || isListening) Color.White else UltronCrimson,
                    )
                }
            }
        }
    }
}

@Composable
private fun TaskProgressCard(
    task: TaskExecutionRecord,
    onCancel: () -> Unit,
) {
    val headerColor = when (task.overallState) {
        TaskState.COMPLETED -> UltronEmerald
        TaskState.FAILED -> UltronCrimson
        TaskState.CANCELLED -> UltronAmber
        TaskState.RUNNING -> UltronCyan
        else -> UltronTextSecondary
    }
    UltronCard(borderColor = headerColor.copy(alpha = 0.5f)) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
        ) {
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "කාර්ය ප්‍රගතිය • ${task.overallState.labelSi}",
                    style = MaterialTheme.typography.labelMedium,
                    color = headerColor,
                )
                Text(
                    text = "${task.steps.size} පියවර",
                    style = MaterialTheme.typography.bodySmall,
                    color = UltronTextMuted,
                )
            }
            if (task.overallState == TaskState.RUNNING || task.overallState == TaskState.PENDING) {
                OutlinedButton(
                    onClick = onCancel,
                    modifier = Modifier
                        .height(48.dp)
                        .testTag("cancel_task_button"),
                ) {
                    Icon(Icons.Filled.Cancel, contentDescription = "නවත්වන්න", tint = UltronAmber, modifier = Modifier.size(16.dp))
                    Spacer(modifier = Modifier.width(4.dp))
                    Text("නවත්වන්න", color = UltronAmber)
                }
            }
        }
        Spacer(modifier = Modifier.height(8.dp))
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            task.steps.forEach { step ->
                val icon = when (step.state) {
                    TaskState.COMPLETED -> Icons.Filled.CheckCircle
                    TaskState.FAILED -> Icons.Filled.ErrorOutline
                    TaskState.CANCELLED -> Icons.Filled.Cancel
                    TaskState.RUNNING -> Icons.Filled.PlayArrow
                    else -> Icons.Filled.HourglassTop
                }
                val tint = when (step.state) {
                    TaskState.COMPLETED -> UltronEmerald
                    TaskState.FAILED -> UltronCrimson
                    TaskState.CANCELLED -> UltronAmber
                    TaskState.RUNNING -> UltronCyan
                    else -> UltronTextMuted
                }
                Row(
                    verticalAlignment = Alignment.Top,
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Icon(icon, contentDescription = step.state.labelSi, tint = tint, modifier = Modifier.size(18.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "${step.index + 1}. ${step.action.type.labelSi}" +
                                (step.action.query.takeIf { it.isNotBlank() }?.let { " — \"$it\"" } ?: ""),
                            style = MaterialTheme.typography.bodySmall,
                            color = UltronTextPrimary,
                        )
                        val meta = listOfNotNull(step.verification?.labelSi, step.state.labelSi).joinToString(" • ")
                        Text(meta, style = MaterialTheme.typography.labelSmall, color = tint)
                    }
                }
            }
        }
    }
}
