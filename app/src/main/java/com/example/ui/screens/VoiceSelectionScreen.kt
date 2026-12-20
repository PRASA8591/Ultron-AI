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
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RecordVoiceOver
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Troubleshoot
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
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
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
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
import com.example.core.VoiceAvailabilityState
import com.example.core.VoiceProviderMode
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
    onOpenDiagnostics: () -> Unit = {},
) {
    BackHandler(onBack = onBack)

    val prefs by viewModel.localPrefs.collectAsState()
    val voiceStatus by viewModel.voiceEngineStatus.collectAsState()
    val availableVoices by viewModel.availableVoices.collectAsState()
    val activeVoiceLabel by viewModel.activeVoiceLabel.collectAsState()
    val neuralAvailability by viewModel.neuralAvailability.collectAsState()
    val previewPlayingProfile by viewModel.previewPlayingProfile.collectAsState()
    val fallbackNotice by viewModel.usingFallbackNotice.collectAsState()
    val activeProviderDetail by viewModel.activeProviderDetail.collectAsState()
    val voiceFailureAlert by viewModel.voiceFailureAlert.collectAsState()

    var rate by remember(prefs.speechRate) { mutableFloatStateOf(prefs.speechRate) }
    var pitch by remember(prefs.speechPitch) { mutableFloatStateOf(prefs.speechPitch) }
    var volume by remember(prefs.speechVolume) { mutableFloatStateOf(prefs.speechVolume) }
    var pronunciationInput by remember(prefs.preferredPronunciation) { mutableStateOf(prefs.preferredPronunciation) }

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
            Spacer(modifier = Modifier.width(4.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = "Voice Selection Center",
                    style = MaterialTheme.typography.titleLarge,
                    color = UltronTextPrimary,
                )
                Text(
                    text = "ගෝලීය හඬ: $activeVoiceLabel",
                    style = MaterialTheme.typography.bodySmall,
                    color = UltronCrimson,
                )
            }
            IconButton(
                onClick = onOpenDiagnostics,
                modifier = Modifier.testTag("voice_center_diagnostics_button"),
            ) {
                Icon(
                    imageVector = Icons.Filled.Troubleshoot,
                    contentDescription = "Voice Diagnostics",
                    tint = UltronCyan,
                )
            }
        }

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Engine & Honest Fallback Status Banner
            item {
                val showWarn = voiceStatus.usingFemaleFallbackWarning || fallbackNotice != null || voiceFailureAlert != null || !voiceStatus.sinhalaTtsSupported
                val statusColor = when {
                    voiceFailureAlert != null -> UltronCrimson
                    showWarn -> UltronAmber
                    else -> UltronEmerald
                }
                Surface(
                    color = statusColor.copy(alpha = 0.12f),
                    shape = RoundedCornerShape(16.dp),
                    border = BorderStroke(1.dp, statusColor.copy(alpha = 0.45f)),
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
                                    imageVector = if (showWarn) Icons.Filled.Warning else Icons.Filled.RecordVoiceOver,
                                    contentDescription = null,
                                    tint = statusColor,
                                )
                                Text(
                                    text = "Global Neural Voice Hub",
                                    style = MaterialTheme.typography.titleSmall,
                                    color = UltronTextPrimary,
                                )
                            }
                            UltronStatusPill(
                                label = "5 MALE VOICES",
                                activeColor = UltronCrimson,
                            )
                        }
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Active Provider: $activeProviderDetail",
                            style = MaterialTheme.typography.labelSmall,
                            color = UltronCyan,
                        )
                        Spacer(modifier = Modifier.height(4.dp))
                        Text(
                            text = voiceStatus.statusNoteSi,
                            style = MaterialTheme.typography.bodySmall,
                            color = UltronTextSecondary,
                        )
                        val alertText = voiceFailureAlert ?: fallbackNotice
                        if (!alertText.isNullOrBlank()) {
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = alertText,
                                style = MaterialTheme.typography.bodySmall,
                                color = if (voiceFailureAlert != null) UltronCrimson else UltronAmber,
                            )
                        }
                    }
                }
            }

            // Voice Provider Mode Selector
            item {
                UltronCard {
                    Text(
                        text = "Voice Provider Mode",
                        style = MaterialTheme.typography.titleMedium,
                        color = UltronTextPrimary,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        VoiceProviderMode.entries.forEach { mode ->
                            val selected = prefs.voiceProviderMode == mode
                            Surface(
                                color = if (selected) UltronCrimson.copy(alpha = 0.16f) else UltronSurfaceElevated,
                                shape = RoundedCornerShape(12.dp),
                                border = BorderStroke(1.dp, if (selected) UltronCrimson else UltronBorder),
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .clip(RoundedCornerShape(12.dp))
                                    .clickable { viewModel.updateVoiceProviderMode(mode) }
                                    .testTag("provider_mode_${mode.name.lowercase()}"),
                            ) {
                                Column(modifier = Modifier.padding(12.dp)) {
                                    Text(
                                        text = mode.labelSi,
                                        style = MaterialTheme.typography.titleSmall,
                                        color = if (selected) UltronCrimson else UltronTextPrimary,
                                    )
                                    Text(
                                        text = mode.descriptionSi,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = UltronTextMuted,
                                    )
                                }
                            }
                        }
                    }
                }
            }

            // Section Title: 5 Distinct Masculine AI Voice Profiles
            item {
                Text(
                    text = "පිරිමි AI හඬ පෞරුෂයන් (5 Distinct Voices)",
                    style = MaterialTheme.typography.titleMedium,
                    color = UltronTextPrimary,
                )
            }

            items(UltronVoiceProfile.entries) { profile ->
                val selected = prefs.voiceProfile == profile
                val availability = neuralAvailability[profile] ?: VoiceAvailabilityState.UNTESTED
                val isPlayingThis = previewPlayingProfile == profile
                val isLoadingThis = availability == VoiceAvailabilityState.LOADING

                val accent = when (profile) {
                    UltronVoiceProfile.JARVIS -> UltronAmber
                    UltronVoiceProfile.ULTRON_ORIGINAL -> UltronCrimson
                    UltronVoiceProfile.ULTRON_COMMANDER -> Color(0xFFFF6B35)
                    UltronVoiceProfile.ULTRON_NEURAL -> UltronCyan
                    UltronVoiceProfile.ULTRON_NATURAL -> UltronEmerald
                }
                val badgeColor = when (availability) {
                    VoiceAvailabilityState.VERIFIED -> UltronEmerald
                    VoiceAvailabilityState.LOADING -> UltronCyan
                    VoiceAvailabilityState.FALLBACK_ONLY -> UltronAmber
                    VoiceAvailabilityState.UNAVAILABLE -> UltronCrimson
                    VoiceAvailabilityState.UNTESTED -> UltronTextMuted
                }

                Surface(
                    color = if (selected) accent.copy(alpha = 0.13f) else UltronSurfaceElevated,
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
                                    contentDescription = if (selected) "Selected" else "Voice Profile",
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
                            UltronStatusPill(
                                label = availability.labelSi,
                                activeColor = badgeColor,
                            )
                        }

                        Spacer(modifier = Modifier.height(8.dp))
                        Text(
                            text = profile.descriptionSi,
                            style = MaterialTheme.typography.bodySmall,
                            color = UltronTextSecondary,
                        )
                        Spacer(modifier = Modifier.height(6.dp))
                        Text(
                            text = "Personality: ${profile.personalitySi}\n" +
                                "Voice ID: ${profile.geminiVoiceName} • Gender: ${profile.genderLabel}\n" +
                                "Provider: ${profile.providerLabel}\n" +
                                "Languages: ${profile.supportedLanguagesLabel}",
                            style = MaterialTheme.typography.labelSmall,
                            color = UltronTextMuted,
                        )

                        Spacer(modifier = Modifier.height(10.dp))
                        Row(
                            modifier = Modifier.fillMaxWidth(),
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            if (isPlayingThis || isLoadingThis) {
                                Button(
                                    onClick = { viewModel.stopPreviewPlayback() },
                                    colors = ButtonDefaults.buttonColors(
                                        containerColor = UltronCrimson.copy(alpha = 0.25f),
                                        contentColor = UltronCrimson,
                                    ),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("stop_preview_${profile.name.lowercase()}"),
                                ) {
                                    if (isLoadingThis) {
                                        CircularProgressIndicator(
                                            color = accent,
                                            strokeWidth = 2.dp,
                                            modifier = Modifier.size(16.dp),
                                        )
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("ජනනය වේ...", color = accent)
                                    } else {
                                        Icon(Icons.Filled.Stop, contentDescription = "Stop", modifier = Modifier.size(18.dp))
                                        Spacer(modifier = Modifier.width(6.dp))
                                        Text("නවත්වන්න")
                                    }
                                }
                            } else {
                                OutlinedButton(
                                    onClick = { viewModel.previewVoiceProfile(profile, "si-LK") },
                                    border = BorderStroke(1.dp, accent.copy(alpha = 0.65f)),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("preview_si_${profile.name.lowercase()}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = "Sinhala Preview",
                                        tint = accent,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("සිංහල", color = accent)
                                }
                                OutlinedButton(
                                    onClick = { viewModel.previewVoiceProfile(profile, profile.englishLocale) },
                                    border = BorderStroke(1.dp, UltronCyan.copy(alpha = 0.65f)),
                                    shape = RoundedCornerShape(12.dp),
                                    modifier = Modifier
                                        .weight(1f)
                                        .height(48.dp)
                                        .testTag("preview_en_${profile.name.lowercase()}"),
                                ) {
                                    Icon(
                                        imageVector = Icons.Filled.PlayArrow,
                                        contentDescription = "English Preview",
                                        tint = UltronCyan,
                                        modifier = Modifier.size(18.dp),
                                    )
                                    Spacer(modifier = Modifier.width(4.dp))
                                    Text("English", color = UltronCyan)
                                }
                            }
                        }
                    }
                }
            }

            // Advanced Voice Controls
            item {
                UltronCard {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Filled.Tune, contentDescription = null, tint = UltronCyan)
                        Text(
                            text = "හඬ සියුම් පාලනය සහ සැකසුම්",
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
                        valueRange = 0.6f..1.5f,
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

                    Spacer(modifier = Modifier.height(8.dp))
                    VoiceSettingToggle(
                        title = "හඬ පිළිතුරු සක්‍රීයයි (Voice Responses)",
                        subtitle = "අක්‍රීය කළ විට ULTRON නිශ්ශබ්දව පිළිතුරු පෙන්වයි",
                        checked = prefs.voiceResponsesEnabled,
                        onCheckedChange = { viewModel.updateVoiceAdvancedSettings(voiceResponsesEnabled = it) },
                    )
                    VoiceSettingToggle(
                        title = "නව විධානයකින් කතාව නවත්වන්න (Interrupt)",
                        subtitle = "අලුත් පිළිතුරක් ආ විට පෙර කතාව වහාම නතර කරයි",
                        checked = prefs.interruptSpeechEnabled,
                        onCheckedChange = { viewModel.updateVoiceAdvancedSettings(interruptSpeechEnabled = it) },
                    )
                    VoiceSettingToggle(
                        title = "Wake-Word ශබ්ද සංඥාව (Activation Chime)",
                        subtitle = "'Hey ULTRON' ඇසුණු විට කෙටි නාදයක් නිකුත් කරයි",
                        checked = prefs.wakeWordSoundEnabled,
                        onCheckedChange = { viewModel.updateVoiceAdvancedSettings(wakeWordSoundEnabled = it) },
                    )
                    VoiceSettingToggle(
                        title = "ස්වයංක්‍රීය භාෂා හඳුනාගැනීම (Auto si-LK ↔ en)",
                        subtitle = "හඬ හඳුනා නොගත් විට වෙනත් භාෂාවකින් නැවත උත්සාහ කරයි",
                        checked = prefs.autoLanguageDetect,
                        onCheckedChange = { viewModel.updateVoiceAdvancedSettings(autoLanguageDetect = it) },
                    )

                    Spacer(modifier = Modifier.height(10.dp))
                    Text("English උච්චාරණ ප්‍රදේශය:", style = MaterialTheme.typography.bodySmall, color = UltronTextSecondary)
                    Spacer(modifier = Modifier.height(6.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        listOf("en-GB" to "British (en-GB)", "en-US" to "US (en-US)").forEach { (tag, label) ->
                            VoiceChip(
                                label = label,
                                selected = prefs.englishLocaleTag == tag,
                                accent = UltronCyan,
                                onClick = { viewModel.updateVoiceAdvancedSettings(englishLocaleTag = tag) },
                            )
                        }
                    }

                    Spacer(modifier = Modifier.height(12.dp))
                    OutlinedTextField(
                        value = pronunciationInput,
                        onValueChange = { pronunciationInput = it },
                        label = { Text("Preferred Pronunciation (ULTRON)") },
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
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        Button(
                            onClick = { viewModel.updateVoiceAdvancedSettings(preferredPronunciation = pronunciationInput) },
                            colors = ButtonDefaults.buttonColors(containerColor = UltronCrimson, contentColor = Color.White),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("save_pronunciation_button"),
                        ) {
                            Text("සුරකින්න")
                        }
                        OutlinedButton(
                            onClick = onOpenDiagnostics,
                            border = BorderStroke(1.dp, UltronCyan.copy(alpha = 0.7f)),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier
                                .weight(1f)
                                .height(48.dp)
                                .testTag("open_diagnostics_button"),
                        ) {
                            Icon(Icons.Filled.Troubleshoot, contentDescription = null, tint = UltronCyan, modifier = Modifier.size(18.dp))
                            Spacer(modifier = Modifier.width(6.dp))
                            Text("Diagnostics", color = UltronCyan)
                        }
                    }
                }
            }

            // Per-language Offline Device TTS Voice Overrides
            if (sinhalaVoices.isNotEmpty()) {
                item {
                    VoiceLanguageSelectorCard(
                        title = "Offline සිංහල Device TTS Fallback හඬ",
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
                        title = "Offline English Device TTS Fallback හඬ",
                        selectedName = prefs.englishVoiceName,
                        voices = englishVoices.take(12),
                        accent = UltronCyan,
                        onSelect = { name -> viewModel.updateVoiceSelection(englishVoiceName = name) },
                    )
                }
            }
        }
    }
}

@Composable
private fun VoiceSettingToggle(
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
        Column(
            modifier = Modifier
                .weight(1f)
                .padding(end = 10.dp),
        ) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = UltronTextPrimary)
            Text(subtitle, style = MaterialTheme.typography.bodySmall, color = UltronTextMuted)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(checkedThumbColor = Color.White, checkedTrackColor = UltronCrimson),
        )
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
                label = "Auto (Best Male)",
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
