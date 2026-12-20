package com.example.ui.screens

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.PhoneAndroid
import androidx.compose.material.icons.filled.Warning
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.unit.dp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import com.example.permissions.UltronPermissionKey
import com.example.ui.UltronViewModel
import com.example.ui.components.UltronCard
import com.example.ui.components.UltronScreenHeader
import com.example.ui.components.UltronStatusPill
import com.example.ui.theme.UltronAmber
import com.example.ui.theme.UltronCrimson
import com.example.ui.theme.UltronEmerald
import com.example.ui.theme.UltronTextMuted
import com.example.ui.theme.UltronTextPrimary
import com.example.ui.theme.UltronTextSecondary
import com.example.ui.theme.UltronVoid

@Composable
fun PermissionsScreen(
    viewModel: UltronViewModel,
    onBack: (() -> Unit)? = null,
) {
    val permissions by viewModel.permissions.collectAsState()
    val report = viewModel.compatibilityReport
    val lifecycleOwner = LocalLifecycleOwner.current

    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                viewModel.refreshPermissions()
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    val runtimeLauncher = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.RequestPermission(),
        onResult = { viewModel.refreshPermissions() },
    )

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(UltronVoid),
    ) {
        UltronScreenHeader(
            title = "අවසර සහ ගැළපුම",
            subtitle = "සෑම අවසරයක්ම පැහැදිලිව පාලනය කරන්න",
            onBack = onBack,
        )

        LazyColumn(
            contentPadding = PaddingValues(16.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            // Device Compatibility Card
            item {
                UltronCard(borderColor = UltronEmerald.copy(alpha = 0.4f)) {
                    Row(
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        Icon(Icons.Filled.PhoneAndroid, contentDescription = null, tint = UltronEmerald)
                        Text(
                            text = "${report.manufacturer} ${report.model}",
                            style = MaterialTheme.typography.titleMedium,
                            color = UltronTextPrimary,
                        )
                    }
                    Spacer(modifier = Modifier.height(4.dp))
                    Text(
                        text = report.androidVersionName,
                        style = MaterialTheme.typography.labelMedium,
                        color = UltronTextMuted,
                    )
                    Spacer(modifier = Modifier.height(8.dp))
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        UltronStatusPill(
                            label = if (report.hasMicrophone) "MIC ✓" else "MIC ✕",
                            activeColor = if (report.hasMicrophone) UltronEmerald else UltronAmber,
                        )
                        UltronStatusPill(
                            label = if (report.hasFlashlight) "FLASH ✓" else "FLASH ✕",
                            activeColor = if (report.hasFlashlight) UltronEmerald else UltronAmber,
                        )
                        UltronStatusPill(
                            label = if (report.hasSpeechRecognition) "STT ✓" else "STT ✕",
                            activeColor = if (report.hasSpeechRecognition) UltronEmerald else UltronAmber,
                        )
                    }
                    Spacer(modifier = Modifier.height(10.dp))
                    Text(
                        text = report.oemBatteryAdviceSi,
                        style = MaterialTheme.typography.bodySmall,
                        color = UltronTextSecondary,
                    )
                }
            }

            // Permission Cards
            items(permissions, key = { it.key.name }) { perm ->
                UltronCard(
                    borderColor = if (perm.granted) UltronEmerald.copy(alpha = 0.35f) else UltronAmber.copy(alpha = 0.45f),
                ) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.SpaceBetween,
                    ) {
                        Text(
                            text = perm.titleSi,
                            style = MaterialTheme.typography.titleMedium,
                            color = UltronTextPrimary,
                            modifier = Modifier.weight(1f),
                        )
                        UltronStatusPill(
                            label = if (perm.granted) "ලබා දී ඇත" else "අවශ්‍යයි",
                            activeColor = if (perm.granted) UltronEmerald else UltronAmber,
                            icon = if (perm.granted) Icons.Filled.CheckCircle else Icons.Filled.Warning,
                        )
                    }
                    Spacer(modifier = Modifier.height(8.dp))
                    Text(
                        text = perm.descriptionSi,
                        style = MaterialTheme.typography.bodySmall,
                        color = UltronTextSecondary,
                    )
                    if (!perm.granted) {
                        Spacer(modifier = Modifier.height(12.dp))
                        Button(
                            onClick = {
                                when (perm.key) {
                                    UltronPermissionKey.OVERLAY -> viewModel.permissionManager.openOverlaySettings()
                                    UltronPermissionKey.WRITE_SETTINGS -> viewModel.permissionManager.openWriteSettings()
                                    UltronPermissionKey.BATTERY_OPTIMIZATION -> viewModel.permissionManager.openBatteryOptimizationSettings()
                                    else -> perm.runtimePermission?.let { runtimeLauncher.launch(it) }
                                }
                            },
                            colors = ButtonDefaults.buttonColors(
                                containerColor = UltronCrimson,
                                contentColor = Color.White,
                            ),
                            shape = RoundedCornerShape(12.dp),
                            modifier = Modifier.fillMaxWidth().height(48.dp),
                        ) {
                            Text("අවසරය ලබා දෙන්න")
                        }
                    }
                }
            }
        }
    }
}
