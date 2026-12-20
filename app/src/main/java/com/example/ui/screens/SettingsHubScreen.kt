package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Logout
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.ChevronRight
import androidx.compose.material.icons.filled.DeleteForever
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.History
import androidx.compose.material.icons.filled.Info
import androidx.compose.material.icons.filled.Psychology
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Terminal
import androidx.compose.material.icons.filled.Troubleshoot
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import androidx.credentials.CredentialManager
import com.example.core.PreferredLanguage
import com.example.core.ResponseStyle
import com.example.firebase.signOutUltron
import com.example.ui.UltronViewModel
import com.example.ui.components.UltronCard
import com.example.ui.components.UltronScreenHeader
import com.example.ui.theme.UltronAmber
import com.example.ui.theme.UltronBorder
import com.example.ui.theme.UltronCrimson
import com.example.ui.theme.UltronCyan
import com.example.ui.theme.UltronEmerald
import com.example.ui.theme.UltronSurfaceElevated
import com.example.ui.theme.UltronTextMuted
import com.example.ui.theme.UltronTextPrimary
import com.example.ui.theme.UltronTextSecondary
import com.example.ui.theme.UltronVoid
import com.google.firebase.Firebase
import com.google.firebase.auth.auth

@Composable
fun SettingsHubScreen(
    viewModel: UltronViewModel,
    onOpenHistory: () -> Unit,
    onOpenMemory: () -> Unit,
    onOpenCommands: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenVoiceCenter: () -> Unit = {},
    onOpenVoiceDiagnostics: () -> Unit = {},
) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val credentialManager = remember(context) { CredentialManager.create(context) }

    val prefs by viewModel.localPrefs.collectAsState()
    val voiceStatus by viewModel.voiceEngineStatus.collectAsState()
    val activeVoiceLabel by viewModel.activeVoiceLabel.collectAsState()
    val taskHistory by viewModel.taskHistory.collectAsState()
    val report = viewModel.compatibilityReport
    val user = Firebase.auth.currentUser

    var wakeInput by remember(prefs.wakeWordPhrase) { mutableStateOf(prefs.wakeWordPhrase) }
    var customVocabInput by remember(prefs.customVocabulary) { mutableStateOf(prefs.customVocabulary) }
    var rate by remember(prefs.speechRate) { mutableFloatStateOf(prefs.speechRate) }
    var pitch by remember(prefs.speechPitch) { mutableFloatStateOf(prefs.speechPitch) }
    var showPrivacyResetDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(UltronVoid),
    ) {
        UltronScreenHeader(
            title = "සැකසුම් සහ පාලන",
            subtitle = user?.email ?: "ULTRON පුද්ගලික ගිණුම",
        )

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Quick Navigation Modules
            item {
                UltronCard {
                    SettingsNavRow(
                        icon = Icons.Filled.RecordVoiceOver,
                        label = "Voice Selection Center ($activeVoiceLabel)",
                        tint = UltronCrimson,
                        onClick = onOpenVoiceCenter,
                        testTag = "settings_voice_center_row",
                    )
                    SettingsNavRow(
                        icon = Icons.Filled.Troubleshoot,
                        label = "Voice Diagnostics",
                        tint = UltronCyan,
                        onClick = onOpenVoiceDiagnostics,
                        testTag = "settings_voice_diagnostics_row",
                    )
                    SettingsNavRow(Icons.Filled.History, "සංවාද ඉතිහාසය", UltronCyan, onOpenHistory)
                    SettingsNavRow(Icons.Filled.Psychology, "ULTRON මතකය (Memory)", UltronEmerald, onOpenMemory)
                    SettingsNavRow(Icons.Filled.Terminal, "Custom විධාන", UltronAmber, onOpenCommands)
                    SettingsNavRow(Icons.Filled.Security, "අවසර සහ උපාංග ගැළපුම", UltronCrimson, onOpenPermissions)
                }
            }

            // Recognition Intelligence Settings
            item {
                UltronCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.GraphicEq, contentDescription = null, tint = UltronCyan)
                        Text("හඬ හඳුනාගැනීමේ සැකසුම් (Recognition)", style = MaterialTheme.typography.titleMedium, color = UltronTextPrimary)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    SettingsToggleRow(
                        title = "ස්වයංක්‍රීය භාෂා හඳුනාගැනීම (si-LK ↔ en-US)",
                        subtitle = "හඬ හඳුනා නොගත් විට වෙනත් භාෂාවකින් නැවත උත්සාහ කරයි",
                        checked = prefs.autoLanguageDetect,
                        onCheckedChange = { viewModel.updateRecognitionSettings(autoLanguageDetect = it) },
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "නැවත උත්සාහ කිරීමේ වාර ගණන (Retries): ${prefs.recognitionRetries}",
                        style = MaterialTheme.typography.bodySmall,
                        color = UltronTextSecondary,
                    )
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf(0, 1, 2, 3).forEach { count ->
                            val selected = prefs.recognitionRetries == count
                            Surface(
                                color = if (selected) UltronCyan.copy(alpha = 0.2f) else UltronSurfaceElevated,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, if (selected) UltronCyan else UltronBorder),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { viewModel.updateRecognitionSettings(retries = count) },
                            ) {
                                Text(
                                    text = "$count වාර",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (selected) UltronCyan else UltronTextSecondary,
                                    modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp),
                                )
                            }
                        }
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    OutlinedTextField(
                        value = customVocabInput,
                        onValueChange = { customVocabInput = it },
                        label = { Text("Custom Vocabulary (කොමාවෙන් වෙන් කරන්න)") },
                        placeholder = { Text("Arijit Singh, YouTube, Colombo...") },
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = UltronCyan,
                            unfocusedBorderColor = UltronBorder,
                            focusedTextColor = UltronTextPrimary,
                            unfocusedTextColor = UltronTextPrimary,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { viewModel.updateRecognitionSettings(customVocabulary = customVocabInput) },
                        colors = ButtonDefaults.buttonColors(containerColor = UltronCyan, contentColor = UltronVoid),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Text("Vocabulary සුරකින්න")
                    }
                }
            }

            // AI & Wake Word Settings
            item {
                UltronCard {
                    Text("AI & Wake-Word සැකසුම්", style = MaterialTheme.typography.titleMedium, color = UltronTextPrimary)
                    Spacer(modifier = Modifier.height(10.dp))

                    OutlinedTextField(
                        value = wakeInput,
                        onValueChange = { wakeInput = it },
                        label = { Text("Wake Word වාක්‍යය") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = UltronCrimson,
                            unfocusedBorderColor = UltronBorder,
                            focusedTextColor = UltronTextPrimary,
                            unfocusedTextColor = UltronTextPrimary,
                        ),
                        modifier = Modifier.fillMaxWidth(),
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { viewModel.updateWakePhrase(wakeInput) },
                        colors = ButtonDefaults.buttonColors(containerColor = UltronCrimson, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Text("Wake Phrase සුරකින්න")
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text("භාෂාව:", style = MaterialTheme.typography.bodySmall, color = UltronTextSecondary)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        PreferredLanguage.entries.forEach { lang ->
                            val selected = prefs.preferredLanguage == lang
                            Surface(
                                color = if (selected) UltronCrimson.copy(alpha = 0.2f) else UltronSurfaceElevated,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, if (selected) UltronCrimson else UltronBorder),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { viewModel.updateLanguage(lang) },
                            ) {
                                Text(
                                    lang.labelSi,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (selected) UltronCrimson else UltronTextSecondary,
                                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 12.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    Text("පිළිතුරු ශෛලිය:", style = MaterialTheme.typography.bodySmall, color = UltronTextSecondary)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ResponseStyle.entries.forEach { style ->
                            val selected = prefs.responseStyle == style
                            Surface(
                                color = if (selected) UltronCyan.copy(alpha = 0.18f) else UltronSurfaceElevated,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, if (selected) UltronCyan else UltronBorder),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { viewModel.updateResponseStyle(style) },
                            ) {
                                Text(
                                    style.labelSi,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (selected) UltronCyan else UltronTextSecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
                                )
                            }
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    SettingsToggleRow(
                        title = "Offline ආකාරය (Force Offline)",
                        subtitle = "අන්තර්ජාලය නොමැතිව මූලික විධාන පමණක් භාවිතා කරන්න",
                        checked = prefs.offlineModeForced,
                        onCheckedChange = { viewModel.setOfflineModeForced(it) },
                    )
                    SettingsToggleRow(
                        title = "දුරකථනය Restart වූ පසු ස්වයංක්‍රීය ආරම්භය",
                        subtitle = "පෙර සක්‍රීය කර තිබූ සේවා පමණක් නැවත අරඹයි",
                        checked = prefs.autoStartOnBoot,
                        onCheckedChange = { viewModel.setAutoStartOnBoot(it) },
                    )
                }
            }

            // Voice & TTS Quick Tuning
            item {
                UltronCard {
                    Text("හඬ සහ TTS සැකසුම්", style = MaterialTheme.typography.titleMedium, color = UltronTextPrimary)
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = "Engine: ${voiceStatus.ttsEngineName} • ${voiceStatus.statusNoteSi}",
                        style = MaterialTheme.typography.bodySmall,
                        color = if (voiceStatus.sinhalaTtsSupported) UltronEmerald else UltronAmber,
                    )
                    Spacer(modifier = Modifier.height(10.dp))
                    Text("කතා වේගය: ${"%.1f".format(rate)}x", style = MaterialTheme.typography.bodySmall, color = UltronTextSecondary)
                    Slider(
                        value = rate,
                        onValueChange = { rate = it },
                        onValueChangeFinished = { viewModel.updateSpeechParams(rate, pitch) },
                        valueRange = 0.6f..1.8f,
                        colors = SliderDefaults.colors(thumbColor = UltronCrimson, activeTrackColor = UltronCrimson),
                    )
                    Text("හඬ උස (Pitch): ${"%.1f".format(pitch)}", style = MaterialTheme.typography.bodySmall, color = UltronTextSecondary)
                    Slider(
                        value = pitch,
                        onValueChange = { pitch = it },
                        onValueChangeFinished = { viewModel.updateSpeechParams(rate, pitch) },
                        valueRange = 0.6f..1.6f,
                        colors = SliderDefaults.colors(thumbColor = UltronCyan, activeTrackColor = UltronCyan),
                    )
                    OutlinedButton(
                        onClick = { viewModel.previewVoiceProfile(prefs.voiceProfile) },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("හඬ පරීක්ෂා කරන්න (Preview)")
                    }
                }
            }

            // Automation Hub: Supported Apps & Recent Multi-Step Tasks
            item {
                UltronCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Apps, contentDescription = null, tint = UltronEmerald)
                        Text("Automation Hub (සහාය දක්වන Apps)", style = MaterialTheme.typography.titleMedium, color = UltronTextPrimary)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    viewModel.supportedApps.forEach { spec ->
                        Column(modifier = Modifier.padding(vertical = 4.dp)) {
                            Text(spec.displayName, style = MaterialTheme.typography.bodyMedium, color = UltronTextPrimary)
                            Text(spec.capabilitiesSi, style = MaterialTheme.typography.bodySmall, color = UltronTextMuted)
                        }
                    }
                    if (taskHistory.isNotEmpty()) {
                        Spacer(modifier = Modifier.height(10.dp))
                        Text("මෑත කාර්ය ඉතිහාසය:", style = MaterialTheme.typography.labelMedium, color = UltronCyan)
                        taskHistory.take(5).forEach { rec ->
                            Text(
                                text = "• ${rec.commandText} — ${rec.overallState.labelSi} (${rec.steps.size} step)",
                                style = MaterialTheme.typography.bodySmall,
                                color = UltronTextSecondary,
                                modifier = Modifier.padding(vertical = 2.dp),
                            )
                        }
                    }
                }
            }

            // Privacy & Data Deletion
            item {
                UltronCard {
                    Text("රහස්‍යතාව සහ දත්ත පාලනය", style = MaterialTheme.typography.titleMedium, color = UltronTextPrimary)
                    Spacer(modifier = Modifier.height(6.dp))
                    SettingsToggleRow(
                        title = "සංවාද ඉතිහාසය සුරකින්න",
                        subtitle = "අක්‍රීය කළ විට Cloud හි නව සංවාද සුරැකෙන්නේ නැත",
                        checked = prefs.saveHistory,
                        onCheckedChange = { viewModel.setSaveHistory(it) },
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    OutlinedButton(
                        onClick = { showPrivacyResetDialog = true },
                        modifier = Modifier.fillMaxWidth().height(48.dp),
                    ) {
                        Icon(Icons.Filled.DeleteForever, contentDescription = null, tint = UltronCrimson)
                        Spacer(modifier = Modifier.size(6.dp))
                        Text("සංවාද සහ මතකයන් සියල්ල මකන්න", color = UltronCrimson)
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Button(
                        onClick = { signOutUltron(credentialManager, scope) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = UltronSurfaceElevated,
                            contentColor = UltronTextPrimary,
                        ),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("sign_out_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.Logout, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.size(8.dp))
                        Text("ගිණුමෙන් ඉවත් වන්න (Sign Out)")
                    }
                }
            }

            // About ULTRON
            item {
                UltronCard {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Icon(Icons.Filled.Info, contentDescription = null, tint = UltronCrimson)
                        Text("About ULTRON • v3.0 Voice Rebuild", style = MaterialTheme.typography.titleMedium, color = UltronTextPrimary)
                    }
                    Spacer(modifier = Modifier.height(6.dp))
                    Text(
                        text = "උපාංගය: ${report.manufacturer} ${report.model} (${report.androidVersionName})\n" +
                            "ආරක්ෂාව: ULTRON කිසිවිටෙකත් Android Lock Screen, PIN, Fingerprint හෝ App ආරක්ෂාව මඟහරින්නේ නැත. " +
                            "පසුබිම් මයික්‍රොෆෝනය දැන්වීම් සමඟ පමණක් ක්‍රියාත්මක වන අතර ශබ්ද පටිගත කිරීම් අවසරයකින් තොරව උඩුගත නොකෙරේ.",
                        style = MaterialTheme.typography.bodySmall,
                        color = UltronTextMuted,
                    )
                }
            }
        }
    }

    if (showPrivacyResetDialog) {
        AlertDialog(
            onDismissRequest = { showPrivacyResetDialog = false },
            containerColor = UltronSurfaceElevated,
            title = { Text("සියලු දත්ත මකන්නද?", color = UltronTextPrimary) },
            text = {
                Text(
                    "ඔබගේ සංවාද ඉතිහාසය සහ ULTRON මතකයන් සම්පූර්ණයෙන්ම ඉවත් වේ.",
                    color = UltronTextSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearAllHistory()
                        viewModel.clearAllMemories()
                        showPrivacyResetDialog = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = UltronCrimson),
                ) {
                    Text("ඔව්, මකන්න")
                }
            },
            dismissButton = {
                TextButton(onClick = { showPrivacyResetDialog = false }) {
                    Text("අවලංගු කරන්න", color = UltronTextSecondary)
                }
            },
        )
    }
}

@Composable
private fun SettingsNavRow(
    icon: ImageVector,
    label: String,
    tint: Color,
    onClick: () -> Unit,
    testTag: String? = null,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .let { if (testTag != null) it.testTag(testTag) else it }
            .padding(vertical = 12.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Icon(icon, contentDescription = null, tint = tint, modifier = Modifier.size(22.dp))
        Text(label, style = MaterialTheme.typography.bodyLarge, color = UltronTextPrimary, modifier = Modifier.weight(1f))
        Icon(Icons.Filled.ChevronRight, contentDescription = null, tint = UltronTextMuted)
    }
}

@Composable
private fun SettingsToggleRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween,
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 10.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = UltronTextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = UltronTextMuted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = UltronCrimson),
        )
    }
}
