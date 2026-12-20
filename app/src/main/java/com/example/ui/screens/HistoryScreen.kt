package com.example.ui.screens

import androidx.compose.foundation.background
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
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.MessageRole
import com.example.core.UiStreamState
import com.example.ui.UltronViewModel
import com.example.ui.components.UltronCard
import com.example.ui.components.UltronScreenHeader
import com.example.ui.components.UltronStatusPill
import com.example.ui.theme.UltronAmber
import com.example.ui.theme.UltronBorder
import com.example.ui.theme.UltronCrimson
import com.example.ui.theme.UltronCyan
import com.example.ui.theme.UltronSurface
import com.example.ui.theme.UltronSurfaceElevated
import com.example.ui.theme.UltronTextMuted
import com.example.ui.theme.UltronTextPrimary
import com.example.ui.theme.UltronTextSecondary
import com.example.ui.theme.UltronVoid

@Composable
fun HistoryScreen(
    viewModel: UltronViewModel,
    onBack: () -> Unit,
) {
    val state by viewModel.conversationsState.collectAsState()
    var searchQuery by remember { mutableStateOf("") }
    var showClearDialog by remember { mutableStateOf(false) }

    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(UltronVoid),
    ) {
        UltronScreenHeader(
            title = "සංවාද ඉතිහාසය",
            subtitle = "ඔබගේ පෞද්ගලික Firestore සංවාද",
            onBack = onBack,
            trailing = {
                IconButton(
                    onClick = { showClearDialog = true },
                    modifier = Modifier.testTag("clear_history_button"),
                ) {
                    Icon(
                        imageVector = Icons.Filled.DeleteSweep,
                        contentDescription = "සියල්ල මකන්න",
                        tint = UltronCrimson,
                    )
                }
            },
        )

        OutlinedTextField(
            value = searchQuery,
            onValueChange = { searchQuery = it },
            leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null, tint = UltronTextMuted) },
            placeholder = { Text("සංවාද සොයන්න...", color = UltronTextMuted) },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            colors = OutlinedTextFieldDefaults.colors(
                focusedBorderColor = UltronCrimson,
                unfocusedBorderColor = UltronBorder,
                focusedContainerColor = UltronSurface,
                unfocusedContainerColor = UltronSurface,
                focusedTextColor = UltronTextPrimary,
                unfocusedTextColor = UltronTextPrimary,
            ),
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 6.dp),
        )

        when (val s = state) {
            is UiStreamState.Loading -> Box(
                modifier = Modifier.fillMaxSize(),
                contentAlignment = Alignment.Center,
            ) {
                CircularProgressIndicator(color = UltronCrimson)
            }
            is UiStreamState.Error -> Box(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = s.message, color = UltronTextSecondary)
            }
            is UiStreamState.Success -> {
                val filtered = s.data.filter {
                    searchQuery.isBlank() || it.text.contains(searchQuery, ignoreCase = true)
                }
                if (filtered.isEmpty()) {
                    Box(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(
                            text = "සංවාද වාර්තා කිසිවක් හමු නොවීය.",
                            style = MaterialTheme.typography.bodyLarge,
                            color = UltronTextMuted,
                        )
                    }
                } else {
                    LazyColumn(
                        modifier = Modifier.fillMaxSize(),
                        contentPadding = PaddingValues(16.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp),
                    ) {
                        items(filtered, key = { it.id }) { msg ->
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
                                    if (msg.offlineSource) {
                                        UltronStatusPill(label = "OFFLINE", activeColor = UltronAmber)
                                    }
                                    Spacer(modifier = Modifier.weight(1f))
                                    IconButton(onClick = { viewModel.speakText(msg.text) }) {
                                        Icon(
                                            Icons.AutoMirrored.Filled.VolumeUp,
                                            contentDescription = "අසන්න",
                                            tint = UltronTextSecondary,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                    IconButton(onClick = { viewModel.deleteConversationItem(msg.id) }) {
                                        Icon(
                                            Icons.Filled.Delete,
                                            contentDescription = "මකන්න",
                                            tint = UltronTextMuted,
                                            modifier = Modifier.size(18.dp),
                                        )
                                    }
                                }
                                Text(
                                    text = msg.text,
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = UltronTextPrimary,
                                )
                                if (!msg.actionSummary.isNullOrBlank()) {
                                    Spacer(modifier = Modifier.height(6.dp))
                                    Text(
                                        text = "ක්‍රියාව: ${msg.actionSummary}",
                                        style = MaterialTheme.typography.bodySmall,
                                        color = UltronTextMuted,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            containerColor = UltronSurfaceElevated,
            title = { Text("සියලු සංවාද මකන්නද?", color = UltronTextPrimary) },
            text = {
                Text(
                    "මෙයින් ඔබගේ Cloud සංවාද ඉතිහාසය සම්පූර්ණයෙන්ම ඉවත් වේ.",
                    color = UltronTextSecondary,
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        viewModel.clearAllHistory()
                        showClearDialog = false
                    },
                    colors = ButtonDefaults.textButtonColors(contentColor = UltronCrimson),
                ) {
                    Text("මකන්න")
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("අවලංගු කරන්න", color = UltronTextSecondary)
                }
            },
        )
    }
}
