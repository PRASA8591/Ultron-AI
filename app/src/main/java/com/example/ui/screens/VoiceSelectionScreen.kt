package com.example.ui.screens

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.AvailableVoiceInfo
import com.example.core.UltronVoiceProfile
import com.example.ui.UltronViewModel
import com.example.ui.components.UltronCard
import com.example.ui.components.UltronStatusPill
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

@Composable
fun VoiceSelectionScreen(
    viewModel: UltronViewModel,
    onBack: () -> Unit,
) {
    BackHandler(onBack = onBack)

    val prefs by viewModel.localPrefs.collectAsState()
    val voiceStatus by viewModel.voiceEngineStatus.collectAsState()
    val availableVoices by viewModel.availableVoices.collectAsState()
    val activeVoiceLabel by viewModel.activeVoiceLabel.collectAsState()

    var rate by remember(prefs.speechRate) { mutableFloatStateOf(prefs.speechRate) }
    var pitch by remember(prefs.speechPitch) { mutableFloatStateOf(prefs.speechPitch) }
    var volume by remember(prefs.speechVolume) { mutableFloatStateOf(prefs.speechVolume) }

    val sinhalaVoices = remember(availableVoices) { availableVoices.filter { it.isSinhala } }
    val englishVoices = remember(availableVoices) { availableVoices.filter { it.isEnglish } }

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
                modifier = Modifier.testTag("voice_center_back_button"),
            ) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "ආපසු",
                    tint = UltronTextPrimary,
                )
            }
            Spacer(modifier = Modifier.width(6.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Voice Selection Center",
                    style = MaterialTheme.typography.titleLarge,
                    color = UltronTextPrimary,
                )
                Text(
                    text = "සක්‍රීය හඬ: $activeVoiceLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = UltronCrimson,
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Honest Device TTS Engine Status Banner
            item {
                val ok = voiceStatus.sinhalaTtsSupported
                Surface(
                    color = if (ok) UltronEmerald.copy(alpha = 0.12f) else UltronAmber.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, (if (ok) UltronEmerald else UltronAmber).copy(alpha = 0.45f)),
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                            modifier = Modifier.fillMaxWidth(),
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.RecordVoiceOver,
                                    contentDescription = null,
                                    tint = if (ok) UltronEmerald else UltronAmber,
                                )
                                Text(
                                    text = voiceStatus.ttsEngineName,
                                    style = MaterialTheme.typography.titleSmall,
                                    color = UltronTextPrimary,
                                )
                            }
                            UltronStatusPill(
                                label = if (ok) "SI READY" else "FALLBACK",
                                activeColor = if (ok) UltronEmerald else UltronAmber,
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = voiceStatus.statusNoteSi,
                            style = MaterialTheme.typography.bodySmall,
                            color = if (ok) UltronEmerald else UltronAmber,
                        )
                    }
                }
            }

            // Section Title: 4 Cinematic AI Voice Profiles
            item {
                Text(
                    text = "ULTRON හඬ පෞරුෂයන් (4 Profiles)",
                    style = MaterialTheme.typography.titleMedium,
                    color = UltronTextPrimary,
                )
            }

            items(UltronVoiceProfile.entries) { profile ->
                val selected = prefs.voiceProfile == profile
                val accent = when (profile) {
                    UltronVoiceProfile.ORIGINAL -> UltronCrimson
                    UltronVoiceProfile.COMMANDER -> UltronAmber
                    UltronVoiceProfile.ASSISTANT -> UltronEmerald
                    UltronVoiceProfile.NEURAL -> UltronCyan
                }
                Surface(
                    color = if (selected) accent.copy(alpha = 0.14f) else UltronSurfaceElevated,
                    shape = RoundedCornerShape(18.dp),
                    border = BorderStroke(if (selected) 1.5.dp else 1.dp, if (selected) accent else UltronBorder),
                    modifier = Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(18.dp))
                        .clickable { viewModel.updateVoiceSelection(profile = profile) }
                        .testTag("voice_profile_${profile.name.lowercase()}"),
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.SpaceBetween,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(10.dp),
                                modifier = Modifier.weight(1f),
                            ) {
                                Icon(
                                    imageVector = if (selected) Icons.Filled.CheckCircle else Icons.Filled.GraphicEq,
                                    contentDescription = null,
                                    tint = accent,
                                )
                                Column {
                                    Text(
                                        text = profile.title,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = UltronTextPrimary,
                                    )
                                    Text(
                                        text = profile.titleSi,
                                        style = MaterialTheme.typography.labelMedium,
                                        color = accent,
                                    )
                                }
                            }
                            OutlinedButton(
                                onClick = { viewModel.previewVoiceProfile(profile) },
                                border = BorderStroke(1.dp, accent.copy(alpha = 0.6f)),
                                modifier = Modifier
                                    .height(48.dp)
                                    .testTag("preview_voice_${profile.name.lowercase()}"),
                            ) {
                                Icon(
                                    imageVector = Icons.Filled.PlayArrow,
                                    contentDescription = "Preview",
                                    tint = accent,
                                    modifier = Modifier.size(18.dp),
                                )
                                Spacer(modifier = Modifier.width(4.dp))
                                Text("අසන්න", color = accent)
                            }
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = profile.descriptionSi,
                            style = MaterialTheme.typography.bodySmall,
                            color = UltronTextSecondary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Speed ${"%.2f".format(profile.rateMultiplier)}x • Pitch ${"%.2f".format(profile.pitchMultiplier)}x • Vol ${(profile.volumeMultiplier * 100).toInt()}%",
                            style = MaterialTheme.typography.labelSmall,
                            color = UltronTextMuted,
                        )
                    }
                }
            }

            // Fine-Tune Controls
            item {
                UltronCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Filled.Tune, contentDescription = null, tint = UltronCyan)
                        Text(
                            text = "හඬ සියුම් පාලනය (Fine Tuning)",
                            style = MaterialTheme.typography.titleMedium,
                            color = UltronTextPrimary,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))

                    Text("වේගය (Speed): ${"%.2f".format(rate)}x", style = MaterialTheme.typography.bodySmall, color = UltronTextSecondary)
                    Slider(
                        value = rate,
                        onValueChange = { rate = it },
                        onValueChangeFinished = { viewModel.updateSpeechParams(rate, pitch, volume) },
                        valueRange = 0.6f..1.8f,
                        colors = SliderDefaults.colors(thumbColor = UltronCrimson, activeTrackColor = UltronCrimson),
                    )

                    Text("ගැඹුර / උස (Pitch): ${"%.2f".format(pitch)}x", style = MaterialTheme.typography.bodySmall, color = UltronTextSecondary)
                    Slider(
                        value = pitch,
                        onValueChange = { pitch = it },
                        onValueChangeFinished = { viewModel.updateSpeechParams(rate, pitch, volume) },
                        valueRange = 0.6f..1.6f,
                        colors = SliderDefaults.colors(thumbColor = UltronCyan, activeTrackColor = UltronCyan),
                    )

                    Text("ශබ්ද ප්‍රමාණය (Volume): ${(volume * 100).toInt()}%", style = MaterialTheme.typography.bodySmall, color = UltronTextSecondary)
                    Slider(
                        value = volume,
                        onValueChange = { volume = it },
                        onValueChangeFinished = { viewModel.updateSpeechParams(rate, pitch, volume) },
                        valueRange = 0.2f..1.0f,
                        colors = SliderDefaults.colors(thumbColor = UltronEmerald, activeTrackColor = UltronEmerald),
                    )

                    Spacer(modifier = Modifier.height(6.dp))
                    Button(
                        onClick = { viewModel.previewVoiceProfile(prefs.voiceProfile) },
                        colors = ButtonDefaults.buttonColors(containerColor = UltronCrimson, contentColor = Color.White),
                        shape = RoundedCornerShape(12.dp),
                        modifier = Modifier
                            .fillMaxWidth()
                            .height(48.dp)
                            .testTag("test_selected_voice_button"),
                    ) {
                        Icon(Icons.AutoMirrored.Filled.VolumeUp, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(modifier = Modifier.width(6.dp))
                        Text("තෝරාගත් හඬ පරීක්ෂා කරන්න")
                    }
                }
            }

            // Per-language Device TTS Voice Overrides
            if (sinhalaVoices.isNotEmpty()) {
                item {
                    VoiceLanguageSelectorCard(
                        title = "සිංහල Device TTS හඬ",
                        selectedName = prefs.sinhalaVoiceName,
                        voices = sinhalaVoices,
                        accent = UltronCrimson,
                        onSelect = { name -> viewModel.updateVoiceSelection(sinhalaVoiceName = name) },
                    )
                }
            }

            if (englishVoices.isNotEmpty()) {
                item {
                    VoiceLanguageSelectorCard(
                        title = "English Device TTS හඬ",
                        selectedName = prefs.englishVoiceName,
                        voices = englishVoices.take(10),
                        accent = UltronCyan,
                        onSelect = { name -> viewModel.updateVoiceSelection(englishVoiceName = name) },
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceLanguageSelectorCard(
    title: String,
    selectedName: String,
    voices: List<AvailableVoiceInfo>,
    accent: Color,
    onSelect: (String) -> Unit,
) {
    UltronCard {
        Text(title, style = MaterialTheme.typography.titleMedium, color = UltronTextPrimary)
        Spacer(modifier = Modifier.height(8.dp))
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .horizontalScroll(rememberScrollState()),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            VoiceChip(
                label = "Auto (Best)",
                selected = selectedName.isBlank(),
                accent = accent,
                onClick = { onSelect("") },
            )
            voices.forEach { voice ->
                VoiceChip(
                    label = voice.displayLabel,
                    selected = selectedName == voice.name,
                    accent = accent,
                    onClick = { onSelect(voice.name) },
                )
            }
        }
    }
}

@Composable
private fun VoiceChip(
    label: String,
    selected: Boolean,
    accent: Color,
    onClick: () -> Unit,
) {
    Surface(
        color = if (selected) accent.copy(alpha = 0.2f) else UltronSurfaceElevated,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, if (selected) accent else UltronBorder),
        modifier = Modifier
            .clip(RoundedCornerShape(50))
            .clickable(onClick = onClick),
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodySmall,
            color = if (selected) accent else UltronTextSecondary,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp),
        )
    }
}
