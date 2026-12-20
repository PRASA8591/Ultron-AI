package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.core.MemoryCategory
import com.example.core.ToolActionType
import com.example.core.UiStreamState
import com.example.core.UltronMemory
import com.example.ui.UltronViewModel
import com.example.ui.components.UltronCard
import com.example.ui.components.UltronScreenHeader
import com.example.ui.components.UltronStatusPill
import com.example.ui.theme.UltronAmber
import com.example.ui.theme.UltronBorder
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
fun MemoryScreen(
    viewModel: UltronViewModel,
    onBack: (() -> Unit)? = null,
) {
    val state by viewModel.memoriesState.collectAsState()
    val prefs by viewModel.localPrefs.collectAsState()
    var showEditor by remember { mutableStateOf(false) }
    var editingItem by remember { mutableStateOf<UltronMemory?>(null) }

    Scaffold(
        containerColor = UltronVoid,
        floatingActionButton = {
            FloatingActionButton(
                onClick = {
                    editingItem = null
                    showEditor = true
                },
                containerColor = UltronCrimson,
                contentColor = Color.White,
                modifier = Modifier.testTag("add_memory_fab"),
            ) {
                Icon(Icons.Filled.Add, contentDescription = "මතකයක් එක් කරන්න")
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            UltronScreenHeader(
                title = "ULTRON මතකය",
                subtitle = "ඔබ අනුමත කළ මනාපයන් සහ තොරතුරු",
                onBack = onBack,
            )

            UltronCard(
                modifier = Modifier.padding(horizontal = 16.dp, vertical = 6.dp),
            ) {
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween,
                    modifier = Modifier.fillMaxWidth(),
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = "පුද්ගලික මතකය සක්‍රීය කරන්න",
                            style = MaterialTheme.typography.titleMedium,
                            color = UltronTextPrimary,
                        )
                        Text(
                            text = "Gemini පිළිතුරු වඩාත් පුද්ගලික කිරීමට භාවිතා කරයි",
                            style = MaterialTheme.typography.bodySmall,
                            color = UltronTextSecondary,
                        )
                    }
                    Switch(
                        checked = prefs.memoryEnabled,
                        onCheckedChange = { viewModel.setMemoryEnabled(it) },
                        colors = SwitchDefaults.colors(
                            checkedThumbColor = Color.White,
                            checkedTrackColor = UltronEmerald,
                        ),
                    )
                }
            }

            when (val s = state) {
                is UiStreamState.Loading -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = UltronCrimson)
                }
                is UiStreamState.Error -> Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(s.message, color = UltronTextSecondary)
                }
                is UiStreamState.Success -> {
                    if (s.data.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "තවම මතකයන් සුරැකී නොමැත. '+' ඔබා ඔබගේ මනාපයන් එක් කරන්න.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = UltronTextMuted,
                            )
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(s.data, key = { it.id }) { mem ->
                                val cat = MemoryCategory.entries.firstOrNull { it.name == mem.category }
                                    ?: MemoryCategory.GENERAL
                                UltronCard {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        UltronStatusPill(label = cat.labelSi, activeColor = UltronCyan)
                                        Row {
                                            IconButton(onClick = {
                                                editingItem = mem
                                                showEditor = true
                                            }) {
                                                Icon(
                                                    Icons.Filled.Edit,
                                                    contentDescription = "සංස්කරණය",
                                                    tint = UltronTextSecondary,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                            IconButton(onClick = { viewModel.deleteMemory(mem.id) }) {
                                                Icon(
                                                    Icons.Filled.Delete,
                                                    contentDescription = "මකන්න",
                                                    tint = UltronCrimson,
                                                    modifier = Modifier.size(18.dp),
                                                )
                                            }
                                        }
                                    }
                                    Spacer(modifier = Modifier.height(4.dp))
                                    Text(
                                        text = mem.memoryKey,
                                        style = MaterialTheme.typography.titleMedium,
                                        color = UltronTextPrimary,
                                    )
                                    Text(
                                        text = mem.memoryValue,
                                        style = MaterialTheme.typography.bodyMedium,
                                        color = UltronTextSecondary,
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showEditor) {
        var keyText by remember(editingItem) { mutableStateOf(editingItem?.memoryKey.orEmpty()) }
        var valText by remember(editingItem) { mutableStateOf(editingItem?.memoryValue.orEmpty()) }
        var category by remember(editingItem) {
            mutableStateOf(
                MemoryCategory.entries.firstOrNull { it.name == editingItem?.category }
                    ?: MemoryCategory.PREFERENCE
            )
        }

        AlertDialog(
            onDismissRequest = { showEditor = false },
            containerColor = UltronSurfaceElevated,
            title = {
                Text(
                    if (editingItem == null) "නව මතකයක්" else "මතකය සංස්කරණය",
                    color = UltronTextPrimary,
                )
            },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = keyText,
                        onValueChange = { keyText = it },
                        label = { Text("නම / මාතෘකාව") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = UltronCrimson,
                            unfocusedBorderColor = UltronBorder,
                            focusedTextColor = UltronTextPrimary,
                            unfocusedTextColor = UltronTextPrimary,
                        ),
                    )
                    OutlinedTextField(
                        value = valText,
                        onValueChange = { valText = it },
                        label = { Text("තොරතුර / අගය") },
                        maxLines = 3,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = UltronCrimson,
                            unfocusedBorderColor = UltronBorder,
                            focusedTextColor = UltronTextPrimary,
                            unfocusedTextColor = UltronTextPrimary,
                        ),
                    )
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        MemoryCategory.entries.forEach { cat ->
                            val selected = category == cat
                            Surface(
                                color = if (selected) UltronCrimson.copy(alpha = 0.2f) else UltronSurface,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, if (selected) UltronCrimson else UltronBorder),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { category = cat },
                            ) {
                                Text(
                                    cat.labelSi,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (selected) UltronCrimson else UltronTextSecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (keyText.isNotBlank() && valText.isNotBlank()) {
                            val existing = editingItem
                            if (existing == null) viewModel.addMemory(keyText, valText, category)
                            else viewModel.updateMemory(existing.id, keyText, valText, category)
                            showEditor = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = UltronCrimson, contentColor = Color.White),
                ) {
                    Text("සුරකින්න")
                }
            },
            dismissButton = {
                TextButton(onClick = { showEditor = false }) {
                    Text("අවලංගු කරන්න", color = UltronTextSecondary)
                }
            },
        )
    }
}

@Composable
fun CommandsScreen(
    viewModel: UltronViewModel,
    onBack: (() -> Unit)? = null,
) {
    val state by viewModel.commandsState.collectAsState()
    var showAddDialog by remember { mutableStateOf(false) }

    val supportedActions = remember {
        listOf(
            ToolActionType.OPEN_APP,
            ToolActionType.TORCH_ON,
            ToolActionType.TORCH_OFF,
            ToolActionType.VOLUME_UP,
            ToolActionType.VOLUME_DOWN,
            ToolActionType.OPEN_SETTINGS,
            ToolActionType.WEB_SEARCH,
            ToolActionType.CALL_CONTACT,
            ToolActionType.WHATSAPP_MESSAGE,
        )
    }

    Scaffold(
        containerColor = UltronVoid,
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                containerColor = UltronCrimson,
                contentColor = Color.White,
                modifier = Modifier.testTag("add_command_fab"),
            ) {
                Icon(Icons.Filled.Add, contentDescription = "Custom විධානයක් එක් කරන්න")
            }
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
        ) {
            UltronScreenHeader(
                title = "Custom විධාන",
                subtitle = "ඔබේම සිංහල/English කෙටි විධාන සාදන්න",
                onBack = onBack,
            )

            when (val s = state) {
                is UiStreamState.Loading -> Box(
                    modifier = Modifier.fillMaxSize(),
                    contentAlignment = Alignment.Center,
                ) {
                    CircularProgressIndicator(color = UltronCrimson)
                }
                is UiStreamState.Error -> Box(
                    modifier = Modifier.fillMaxSize().padding(24.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(s.message, color = UltronTextSecondary)
                }
                is UiStreamState.Success -> {
                    if (s.data.isEmpty()) {
                        Box(
                            modifier = Modifier.fillMaxSize().padding(24.dp),
                            contentAlignment = Alignment.Center,
                        ) {
                            Text(
                                text = "උදා: 'රෑ වුණා' → Flashlight On වැනි Custom විධාන '+' ඔබා සාදන්න.",
                                style = MaterialTheme.typography.bodyLarge,
                                color = UltronTextMuted,
                            )
                        }
                    } else {
                        LazyColumn(
                            contentPadding = PaddingValues(16.dp),
                            verticalArrangement = Arrangement.spacedBy(10.dp),
                        ) {
                            items(s.data, key = { it.id }) { cmd ->
                                val action = ToolActionType.entries.firstOrNull { it.name == cmd.actionType }
                                    ?: ToolActionType.OPEN_APP
                                UltronCard {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.SpaceBetween,
                                        modifier = Modifier.fillMaxWidth(),
                                    ) {
                                        Column(modifier = Modifier.weight(1f)) {
                                            Text(
                                                text = "\"${cmd.triggerPhrase}\"",
                                                style = MaterialTheme.typography.titleMedium,
                                                color = UltronTextPrimary,
                                            )
                                            Spacer(modifier = Modifier.height(4.dp))
                                            UltronStatusPill(
                                                label = action.labelSi + if (cmd.target.isNotBlank()) " • ${cmd.target}" else "",
                                                activeColor = UltronAmber,
                                            )
                                        }
                                        Switch(
                                            checked = cmd.enabled,
                                            onCheckedChange = { viewModel.toggleCustomCommand(cmd.id, it) },
                                            colors = SwitchDefaults.colors(
                                                checkedThumbColor = Color.White,
                                                checkedTrackColor = UltronCrimson,
                                            ),
                                        )
                                    }
                                    Spacer(modifier = Modifier.height(8.dp))
                                    Row(horizontalArrangement = Arrangement.End, modifier = Modifier.fillMaxWidth()) {
                                        TextButton(onClick = { viewModel.runCustomCommand(cmd) }) {
                                            Icon(Icons.Filled.PlayArrow, contentDescription = null, tint = UltronEmerald)
                                            Text("ක්‍රියාත්මක කරන්න", color = UltronEmerald)
                                        }
                                        IconButton(onClick = { viewModel.deleteCustomCommand(cmd.id) }) {
                                            Icon(
                                                Icons.Filled.Delete,
                                                contentDescription = "මකන්න",
                                                tint = UltronTextMuted,
                                                modifier = Modifier.size(18.dp),
                                            )
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    if (showAddDialog) {
        var trigger by remember { mutableStateOf("") }
        var target by remember { mutableStateOf("") }
        var payload by remember { mutableStateOf("") }
        var selectedAction by remember { mutableStateOf(ToolActionType.OPEN_APP) }

        AlertDialog(
            onDismissRequest = { showAddDialog = false },
            containerColor = UltronSurfaceElevated,
            title = { Text("නව Custom විධානයක්", color = UltronTextPrimary) },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    OutlinedTextField(
                        value = trigger,
                        onValueChange = { trigger = it },
                        label = { Text("ඔබ කියන වාක්‍යය (Trigger)") },
                        placeholder = { Text("උදා: රෑ වුණා") },
                        singleLine = true,
                        colors = OutlinedTextFieldDefaults.colors(
                            focusedBorderColor = UltronCrimson,
                            unfocusedBorderColor = UltronBorder,
                            focusedTextColor = UltronTextPrimary,
                            unfocusedTextColor = UltronTextPrimary,
                        ),
                    )
                    Text("ක්‍රියාව තෝරන්න:", style = MaterialTheme.typography.bodySmall, color = UltronTextSecondary)
                    Row(
                        modifier = Modifier.horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                    ) {
                        supportedActions.forEach { act ->
                            val isSelected = selectedAction == act
                            Surface(
                                color = if (isSelected) UltronCrimson.copy(alpha = 0.2f) else UltronSurface,
                                shape = RoundedCornerShape(50),
                                border = BorderStroke(1.dp, if (isSelected) UltronCrimson else UltronBorder),
                                modifier = Modifier
                                    .clip(RoundedCornerShape(50))
                                    .clickable { selectedAction = act },
                            ) {
                                Text(
                                    act.labelSi,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = if (isSelected) UltronCrimson else UltronTextSecondary,
                                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
                                )
                            }
                        }
                    }
                    if (selectedAction !in listOf(ToolActionType.TORCH_ON, ToolActionType.TORCH_OFF, ToolActionType.VOLUME_UP, ToolActionType.VOLUME_DOWN)) {
                        OutlinedTextField(
                            value = target,
                            onValueChange = { target = it },
                            label = { Text("ඉලක්කය (App / Contact / Settings)") },
                            singleLine = true,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = UltronCrimson,
                                unfocusedBorderColor = UltronBorder,
                                focusedTextColor = UltronTextPrimary,
                                unfocusedTextColor = UltronTextPrimary,
                            ),
                        )
                    }
                    if (selectedAction == ToolActionType.WHATSAPP_MESSAGE) {
                        OutlinedTextField(
                            value = payload,
                            onValueChange = { payload = it },
                            label = { Text("පණිවිඩය") },
                            maxLines = 2,
                            colors = OutlinedTextFieldDefaults.colors(
                                focusedBorderColor = UltronCrimson,
                                unfocusedBorderColor = UltronBorder,
                                focusedTextColor = UltronTextPrimary,
                                unfocusedTextColor = UltronTextPrimary,
                            ),
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        if (trigger.isNotBlank()) {
                            viewModel.addCustomCommand(trigger, selectedAction, target, payload.ifBlank { null })
                            showAddDialog = false
                        }
                    },
                    colors = ButtonDefaults.buttonColors(containerColor = UltronCrimson, contentColor = Color.White),
                ) {
                    Text("සුරකින්න")
                }
            },
            dismissButton = {
                TextButton(onClick = { showAddDialog = false }) {
                    Text("අවලංගු කරන්න", color = UltronTextSecondary)
                }
            },
        )
    }
}
