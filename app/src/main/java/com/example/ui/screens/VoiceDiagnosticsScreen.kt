package com.example.ui.screens

import android.content.ClipData
import android.content.ClipboardManager
import android.content.Context
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.ContentCopy
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Router
import androidx.compose.material.icons.filled.Speed
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.ui.UltronViewModel
import com.example.ui.components.UltronCard
import com.example.ui.theme.UltronAmber
import com.example.ui.theme.UltronCrimson
import com.example.ui.theme.UltronCyan
import com.example.ui.theme.UltronEmerald
import com.example.ui.theme.UltronTextMuted
import com.example.ui.theme.UltronTextPrimary
import com.example.ui.theme.UltronTextSecondary
import com.example.ui.theme.UltronVoid

@Composable
fun VoiceDiagnosticsScreen(
    viewModel: UltronViewModel,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val context = LocalContext.current
    var snapshot by remember { mutableStateOf(viewModel.buildDiagnostics()) }
    var copiedNotice by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(UltronVoid),
    ) {
        // Header bar
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 8.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            IconButton(
                onClick = onBack,
                modifier = Modifier.testTag("diagnostics_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "ආපසු",
                    tint = UltronTextPrimary,
                )
            }
            Spacer(modifier = Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Voice Diagnostics",
                    style = MaterialTheme.typography.titleLarge,
                    color = UltronTextPrimary,
                )
                Text(
                    text = "හඬ හඳුනාගැනීම, TTS සහ AudioFocus තත්ත්වය",
                    style = MaterialTheme.typography.bodySmall,
                    color = UltronCyan,
                )
            }
            IconButton(
                onClick = {
                    snapshot = viewModel.buildDiagnostics()
                    copiedNotice = false
                },
                modifier = Modifier.testTag("diagnostics_refresh_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Refresh,
                    contentDescription = "Refresh",
                    tint = UltronEmerald,
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Action Buttons: Copy Diagnostic Report & Refresh
            item {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.spacedBy(10.dp),
                ) {
                    Button(
                        onClick = {
                            val fresh = viewModel.buildDiagnostics()
                            snapshot = fresh
                            val clipboard = context.getSystemService(Context.CLIPBOARD_SERVICE) as? ClipboardManager
                            clipboard?.setPrimaryClip(
                                ClipData.newPlainText("ULTRON Voice Diagnostics", fresh.toFormattedReport())
                            )
                            copiedNotice = true
                        },
                        colors = ButtonDefaults.buttonColors(containerColor = UltronCrimson, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(1.4f)
                            .height(48.dp)
                            .testTag("copy_diagnostics_button"),
                    ) {
                        Icon(
                            imageVector = if (copiedNotice) Icons.Filled.Check else Icons.Filled.ContentCopy,
                            contentDescription = "Copy report",
                            modifier = Modifier.size(18.dp),
                        )
                        Spacer(modifier = Modifier.width(6.dp))
                        Text(if (copiedNotice) "පිටපත් කළා!" else "Copy Diagnostic Report")
                    }
                    OutlinedButton(
                        onClick = {
                            snapshot = viewModel.buildDiagnostics()
                            copiedNotice = false
                        },
                        border = BorderStroke(1.dp, UltronCyan.copy(alpha = 0.7f)),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .weight(0.9f)
                            .height(48.dp)
                            .testTag("refresh_diagnostics_button"),
                    ) {
                        Icon(Icons.Filled.Refresh, contentDescription = null, tint = UltronCyan, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Refresh", color = UltronCyan)
                    }
                }
            }

            // Section 1: Microphone & Speech Recognition
            item {
                DiagnosticsSectionCard(
                    title = "Microphone & Speech Recognition",
                    icon = Icons.Filled.Mic,
                    accent = UltronCrimson,
                    rows = listOf(
                        "Recognition Provider" to snapshot.recognitionProvider,
                        "Recognition Available" to if (snapshot.recognitionAvailable) "YES" else "NO",
                        "Recognition Language" to snapshot.recognitionLanguage,
                        "Mic Permission" to if (snapshot.micPermissionGranted) "GRANTED" else "DENIED",
                        "Mic Status" to snapshot.micStatus,
                        "Active Mic Owner" to snapshot.micOwner,
                        "Audio Focus Held" to if (snapshot.audioFocusHeld) "YES" else "NO",
                        "Retry Count" to snapshot.retryCount.toString(),
                    ),
                )
            }

            // Section 2: Voice Engine & Male AI Profile
            item {
                DiagnosticsSectionCard(
                    title = "Global Voice & TTS Engine",
                    icon = Icons.Filled.RecordVoiceOver,
                    accent = UltronAmber,
                    rows = listOf(
                        "TTS Engine" to snapshot.ttsEngine,
                        "Provider Mode" to snapshot.activeProviderMode,
                        "Active Voice Provider" to snapshot.activeProviderDetail,
                        "Selected Voice" to snapshot.selectedVoiceTitle,
                        "Voice Gender" to snapshot.selectedVoiceGender,
                        "Neural Voice ID" to snapshot.selectedNeuralVoice,
                        "Sinhala Neural Status" to snapshot.sinhalaNeuralAvailable,
                        "Sinhala Device TTS" to if (snapshot.sinhalaDeviceTtsAvailable) "Available" else "Missing",
                        "English Device TTS" to if (snapshot.englishDeviceTtsAvailable) "Available" else "Missing",
                        "Device Male Voices" to snapshot.maleDeviceVoiceCount.toString(),
                        "Device Female Voices" to snapshot.femaleDeviceVoiceCount.toString(),
                    ),
                )
            }

            // Section 2.5: Performance & Latency Diagnostics
            item {
                DiagnosticsSectionCard(
                    title = "Performance & Latency",
                    icon = Icons.Filled.Speed,
                    accent = UltronEmerald,
                    rows = listOf(
                        "Conversation State" to snapshot.conversationState,
                        "Last Route" to snapshot.lastRoute,
                        "Local Exec Time" to "${snapshot.lastLocalExecMs} ms",
                        "AI First Token (TTFT)" to "${snapshot.lastAiFirstTokenMs} ms",
                        "AI Total Time" to "${snapshot.lastAiTotalMs} ms",
                        "TTS Synthesis Time" to "${snapshot.lastTtsSynthMs} ms",
                        "TTS Playback Start" to "${snapshot.lastTtsStartMs} ms",
                        "AI Timeout Count" to snapshot.aiTimeoutCount.toString(),
                    ),
                )
            }

            // Section 3: Recent Results & Errors
            item {
                DiagnosticsSectionCard(
                    title = "Recognition & TTS Logs",
                    icon = Icons.Filled.GraphicEq,
                    accent = UltronCyan,
                    rows = listOf(
                        "Last Recognition Success" to snapshot.lastRecognitionSuccess,
                        "Last Recognition Error" to snapshot.lastRecognitionError,
                        "Last TTS Error" to snapshot.lastTtsError,
                    ),
                )
            }

            // Section 4: System & Services
            item {
                DiagnosticsSectionCard(
                    title = "Network & Services",
                    icon = Icons.Filled.Router,
                    accent = UltronEmerald,
                    rows = listOf(
                        "Network Online" to if (snapshot.networkOnline) "ONLINE" else "OFFLINE",
                        "Background Wake Service" to if (snapshot.backgroundServiceRunning) "RUNNING" else "STOPPED",
                        "Floating Orb Service" to if (snapshot.floatingOrbRunning) "RUNNING" else "STOPPED",
                    ),
                )
            }
        }
    }
}

@Composable
private fun DiagnosticsSectionCard(
    title: String,
    icon: ImageVector,
    accent: Color,
    rows: List<Pair<String, String>>,
) {
    UltronCard(borderColor = accent.copy(alpha = 0.35f)) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Icon(icon, contentDescription = null, tint = accent, modifier = Modifier.size(20.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, color = UltronTextPrimary)
        }
        Spacer(modifier = Modifier.height(10.dp))
        Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
            rows.forEach { (label, value) ->
                val valueColor = when (value.uppercase()) {
                    "GRANTED", "YES", "ONLINE", "RUNNING", "AVAILABLE" -> UltronEmerald
                    "DENIED", "NO", "MISSING", "OFFLINE" -> UltronAmber
                    "NONE" -> UltronTextMuted
                    else -> UltronTextPrimary
                }
                Surface(
                    color = Color.White.copy(alpha = 0.03f),
                    shape = RoundedCornerShape(10.dp),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(horizontal = 12.dp, vertical = 10.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.Top,
                    ) {
                        Text(
                            text = label,
                            style = MaterialTheme.typography.bodySmall,
                            color = UltronTextSecondary,
                            modifier = Modifier.weight(0.9f),
                        )
                        Spacer(modifier = Modifier.width(8.dp))
                        Text(
                            text = value,
                            style = MaterialTheme.typography.bodySmall,
                            color = valueColor,
                            modifier = Modifier.weight(1.1f),
                        )
                    }
                }
            }
        }
    }
}
