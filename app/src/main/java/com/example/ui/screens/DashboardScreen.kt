package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeDown
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bluetooth
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.FlashlightOff
import androidx.compose.material.icons.filled.FlashlightOn
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MicOff
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material.icons.filled.RadioButtonChecked
import androidx.compose.material.icons.filled.Security
import androidx.compose.material.icons.filled.Wifi
import androidx.compose.material.icons.filled.WifiOff
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.MessageRole
import com.example.core.OrbState
import com.example.core.UiStreamState
import com.example.permissions.UltronPermissionKey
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
fun DashboardScreen(
    viewModel: UltronViewModel,
    onOpenVoice: () -> Unit,
    onOpenPermissions: () -> Unit,
    onOpenHistory: () -> Unit,
) {
    val orbState by viewModel.orbState.collectAsState()
    val audioLevel by viewModel.audioLevel.collectAsState()
    val aiOnline by viewModel.effectiveAiOnline.collectAsState()
    val voiceStatus by viewModel.voiceEngineStatus.collectAsState()
    val serviceRunning by viewModel.serviceRunning.collectAsState()
    val overlayRunning by viewModel.overlayRunning.collectAsState()
    val torchOn by viewModel.torchOn.collectAsState()
    val permissions by viewModel.permissions.collectAsState()
    val conversationsState by viewModel.conversationsState.collectAsState()
    val prefs by viewModel.localPrefs.collectAsState()

    val micGranted = permissions.firstOrNull { it.key == UltronPermissionKey.MICROPHONE }?.granted == true
    val overlayGranted = permissions.firstOrNull { it.key == UltronPermissionKey.OVERLAY }?.granted == true

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(UltronVoid),
        contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        // 1. Hero Banner Card
        item {
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(24.dp))
                    .clickable(onClick = onOpenVoice)
                    .testTag("dashboard_hero_card"),
                shape = RoundedCornerShape(24.dp),
                border = BorderStroke(1.dp, UltronBorderGlow),
                color = UltronSurface,
            ) {
                Box(modifier = Modifier.height(178.dp)) {
                    Image(
                        painter = painterResource(id = R.drawable.img_ultron_hero),
                        contentDescription = "ULTRON core hero banner",
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize(),
                    )
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(
                                Brush.horizontalGradient(
                                    colors = listOf(
                                        UltronVoid.copy(alpha = 0.94f),
                                        UltronVoid.copy(alpha = 0.72f),
                                        Color.Transparent,
                                    )
                                )
                            )
                    )
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(20.dp),
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            UltronStatusPill(
                                label = if (aiOnline) "GEMINI ONLINE" else "OFFLINE MODE",
                                activeColor = if (aiOnline) UltronEmerald else UltronAmber,
                                icon = if (aiOnline) Icons.Filled.Wifi else Icons.Filled.WifiOff,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "ULTRON",
                                style = MaterialTheme.typography.displayMedium,
                                color = UltronTextPrimary,
                            )
                            Spacer(modifier = Modifier.height(4.dp))
                            Text(
                                text = "\"${prefs.wakeWordPhrase}\" කියන්න හෝ Tap කරන්න",
                                style = MaterialTheme.typography.bodySmall,
                                color = UltronTextSecondary,
                            )
                            Spacer(modifier = Modifier.height(10.dp))
                            Text(
                                text = "හඬ සහායක විවෘත කරන්න →",
                                style = MaterialTheme.typography.labelLarge,
                                color = UltronCrimson,
                            )
                        }
                        UltronOrbCanvas(
                            state = orbState,
                            audioLevel = audioLevel,
                            size = 86.dp,
                        )
                    }
                }
            }
        }

        // 2. Status Grid (Voice Engine + Permissions)
        item {
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                StatusMiniCard(
                    title = "Voice Engine",
                    value = if (voiceStatus.sinhalaTtsSupported) "සිංහල TTS" else if (voiceStatus.ttsReady) "Fallback" else "නැත",
                    color = if (voiceStatus.sinhalaTtsSupported) UltronEmerald else UltronAmber,
                    icon = Icons.Filled.GraphicEq,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenVoice,
                )
                StatusMiniCard(
                    title = "මයික්‍රොෆෝනය",
                    value = if (micGranted) "ලබා දී ඇත" else "අවශ්‍යයි",
                    color = if (micGranted) UltronEmerald else UltronCrimson,
                    icon = if (micGranted) Icons.Filled.Mic else Icons.Filled.MicOff,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenPermissions,
                )
                StatusMiniCard(
                    title = "Overlay",
                    value = if (overlayGranted) "සූදානම්" else "අවශ්‍යයි",
                    color = if (overlayGranted) UltronCyan else UltronAmber,
                    icon = Icons.Filled.RadioButtonChecked,
                    modifier = Modifier.weight(1f),
                    onClick = onOpenPermissions,
                )
            }
        }

        // 3. Background Service & Floating Orb Controls
        item {
            UltronCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "Floating Red Orb Overlay",
                            style = MaterialTheme.typography.titleMedium,
                            color = UltronTextPrimary,
                        )
                        Text(
                            text = "වෙනත් Apps මත ULTRON කවය පෙන්වන්න",
                            style = MaterialTheme.typography.bodySmall,
                            color = UltronTextSecondary,
                        )
                    }
                    Switch(
                        checked = overlayRunning,
                        onCheckedChange = { viewModel.toggleFloatingOrb(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = UltronCrimson,
                        ),
                        modifier = Modifier.testTag("toggle_floating_orb"),
                    )
                }

                Spacer(modifier = Modifier.height(12.dp))
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(1.dp)
                        .background(UltronBorder)
                )
                Spacer(modifier = Modifier.height(12.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "පසුබිම් Wake-Word සේවාව",
                            style = MaterialTheme.typography.titleMedium,
                            color = UltronTextPrimary,
                        )
                        Text(
                            text = if (serviceRunning) "Local මයික්‍රොෆෝනය දැන් සවන් දෙමින් පවතී" else "දැනට නතර කර ඇත (Privacy Safe)",
                            style = MaterialTheme.typography.bodySmall,
                            color = if (serviceRunning) UltronEmerald else UltronTextSecondary,
                        )
                    }
                    Switch(
                        checked = serviceRunning,
                        onCheckedChange = { viewModel.toggleBackgroundService(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = UltronEmerald,
                        ),
                        modifier = Modifier.testTag("toggle_wake_service"),
                    )
                }
            }
        }

        // 4. Quick Device Controls
        item {
            Text(
                text = "ක්ෂණික පාලන (Quick Controls)",
                style = MaterialTheme.typography.titleSmall,
                color = UltronTextSecondary,
                modifier = Modifier.padding(start = 4.dp),
            )
            Spacer(modifier = Modifier.height(8.dp))
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickActionTile(
                        label = if (torchOn) "Flash Off" else "Flash On",
                        icon = if (torchOn) Icons.Filled.FlashlightOn else Icons.Filled.FlashlightOff,
                        accent = if (torchOn) UltronAmber else UltronCrimson,
                        modifier = Modifier
                            .weight(1f)
                            .testTag("quick_torch_button"),
                        onClick = { viewModel.toggleTorch() },
                    )
                    QuickActionTile(
                        label = "ශබ්දය +",
                        icon = Icons.AutoMirrored.Filled.VolumeUp,
                        accent = UltronCyan,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.adjustVolumeUp() },
                    )
                    QuickActionTile(
                        label = "ශබ්දය -",
                        icon = Icons.AutoMirrored.Filled.VolumeDown,
                        accent = UltronCyan,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.adjustVolumeDown() },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickActionTile(
                        label = "Wi-Fi",
                        icon = Icons.Filled.Wifi,
                        accent = UltronEmerald,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.openSettings("wifi") },
                    )
                    QuickActionTile(
                        label = "Bluetooth",
                        icon = Icons.Filled.Bluetooth,
                        accent = UltronCyan,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.openSettings("bluetooth") },
                    )
                    QuickActionTile(
                        label = "බැටරිය",
                        icon = Icons.Filled.BatteryChargingFull,
                        accent = UltronEmerald,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.checkBatteryQuick() },
                    )
                }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    QuickActionTile(
                        label = "YouTube",
                        icon = Icons.Filled.PlayArrow,
                        accent = UltronCrimson,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.launchQuickApp("YouTube") },
                    )
                    QuickActionTile(
                        label = "WhatsApp",
                        icon = Icons.Filled.Chat,
                        accent = UltronEmerald,
                        modifier = Modifier.weight(1f),
                        onClick = { viewModel.launchQuickApp("WhatsApp") },
                    )
                    QuickActionTile(
                        label = "අවසර",
                        icon = Icons.Filled.Security,
                        accent = UltronAmber,
                        modifier = Modifier.weight(1f),
                        onClick = onOpenPermissions,
                    )
                }
            }
        }

        // 5. Recent Conversations Preview
        item {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.SpaceBetween,
            ) {
                Text(
                    text = "මෑත සංවාද",
                    style = MaterialTheme.typography.titleSmall,
                    color = UltronTextSecondary,
                )
                Text(
                    text = "සියල්ල බලන්න",
                    style = MaterialTheme.typography.labelLarge,
                    color = UltronCrimson,
                    modifier = Modifier
                        .clip(RoundedCornerShape(8.dp))
                        .clickable(onClick = onOpenHistory)
                        .padding(horizontal = 8.dp, vertical = 4.dp),
                )
            }
        }

        when (val state = conversationsState) {
            is UiStreamState.Loading -> item {
                UltronCard {
                    Text(
                        text = "සංවාද ඉතිහාසය පූරණය වෙමින් පවතී...",
                        style = MaterialTheme.typography.bodySmall,
                        color = UltronTextMuted,
                    )
                }
            }
            is UiStreamState.Error -> item {
                UltronCard(borderColor = UltronCrimson.copy(alpha = 0.5f)) {
                    Text(
                        text = state.message,
                        style = MaterialTheme.typography.bodySmall,
                        color = UltronTextSecondary,
                    )
                }
            }
            is UiStreamState.Success -> {
                val recent = state.data.take(4)
                if (recent.isEmpty()) {
                    item {
                        UltronCard {
                            Text(
                                text = "තවම සංවාද නොමැත. 'අම්මට Call එකක් ගන්න' හෝ 'ෆ්ලෑෂ්ලයිට් ඔන් කරන්න' කියා ULTRON සමඟ කතා කරන්න!",
                                style = MaterialTheme.typography.bodyMedium,
                                color = UltronTextMuted,
                            )
                        }
                    }
                } else {
                    items(recent, key = { it.id }) { msg ->
                        val isUser = msg.role == MessageRole.USER.name
                        UltronCard(
                            containerColor = if (isUser) UltronSurfaceElevated else UltronSurface,
                        ) {
                            Row(
                                verticalAlignment = Alignment.CenterVertically,
                                horizontalArrangement = Arrangement.spacedBy(8.dp),
                            ) {
                                Box(
                                    modifier = Modifier
                                        .size(8.dp)
                                        .clip(CircleShape)
                                        .background(if (isUser) UltronCyan else UltronCrimson)
                                )
                                Text(
                                    text = if (isUser) "ඔබ" else "ULTRON",
                                    style = MaterialTheme.typography.labelMedium,
                                    color = if (isUser) UltronCyan else UltronCrimson,
                                )
                                Spacer(modifier = Modifier.weight(1f))
                                if (msg.offlineSource) {
                                    UltronStatusPill(label = "OFFLINE", activeColor = UltronAmber)
                                }
                            }
                            Spacer(modifier = Modifier.height(6.dp))
                            Text(
                                text = msg.text,
                                style = MaterialTheme.typography.bodyMedium,
                                color = UltronTextPrimary,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis,
                            )
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun StatusMiniCard(
    title: String,
    value: String,
    color: Color,
    icon: ImageVector,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        color = UltronSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, color.copy(alpha = 0.35f)),
    ) {
        Column(
            modifier = Modifier.padding(12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = color,
                modifier = Modifier.size(18.dp),
            )
            Text(
                text = title,
                style = MaterialTheme.typography.bodySmall,
                color = UltronTextMuted,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
            Text(
                text = value,
                style = MaterialTheme.typography.labelLarge,
                color = UltronTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}

@Composable
private fun QuickActionTile(
    label: String,
    icon: ImageVector,
    accent: Color,
    modifier: Modifier = Modifier,
    onClick: () -> Unit,
) {
    Surface(
        modifier = modifier
            .height(78.dp)
            .clip(RoundedCornerShape(16.dp))
            .clickable(onClick = onClick),
        color = UltronSurface,
        shape = RoundedCornerShape(16.dp),
        border = BorderStroke(1.dp, UltronBorder),
    ) {
        Column(
            modifier = Modifier.fillMaxSize().padding(8.dp),
            verticalArrangement = Arrangement.Center,
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(
                imageVector = icon,
                contentDescription = label,
                tint = accent,
                modifier = Modifier.size(22.dp),
            )
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = label,
                style = MaterialTheme.typography.bodySmall,
                color = UltronTextPrimary,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
    }
}
