package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.DeleteOutline
import androidx.compose.material.icons.filled.GraphicEq
import androidx.compose.material.icons.filled.PlayArrow
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilledTonalIconButton
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.VoiceCommandEntity
import com.example.ui.theme.LocalAetherColors

@Composable
fun VoiceCommandsScreen(
    commands: List<VoiceCommandEntity>,
    onRunCommand: (VoiceCommandEntity) -> Unit,
    onAddCustomCommand: (triggerPhrase: String, label: String, actionType: String, payload: String) -> Unit,
    onDeleteCustomCommand: (VoiceCommandEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val aetherColors = LocalAetherColors.current
    var showAddDialog by rememberSaveable { mutableStateOf(false) }

    Box(modifier = modifier.fillMaxSize()) {
        Column(modifier = Modifier.fillMaxSize()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 14.dp),
                verticalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Text(
                    text = "Voice Shortcuts",
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.onSurface
                )
                Text(
                    text = "Speak 1–3 words using Push-to-Talk or the Floating Button for instant offline actions.",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }

            LazyColumn(
                modifier = Modifier.weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                items(commands, key = { it.id }) { cmd ->
                    Surface(
                        modifier = Modifier.fillMaxWidth(),
                        shape = RoundedCornerShape(18.dp),
                        color = colors.surfaceContainer,
                        border = BorderStroke(1.dp, colors.outlineVariant)
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(horizontal = 16.dp, vertical = 14.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(12.dp)
                        ) {
                            Surface(
                                shape = RoundedCornerShape(12.dp),
                                color = colors.primaryContainer.copy(alpha = 0.55f)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.GraphicEq,
                                    contentDescription = null,
                                    tint = colors.primary,
                                    modifier = Modifier
                                        .padding(10.dp)
                                        .size(20.dp)
                                )
                            }

                            Column(
                                modifier = Modifier.weight(1f),
                                verticalArrangement = Arrangement.spacedBy(3.dp)
                            ) {
                                Text(
                                    text = "\"${cmd.triggerPhrase}\"",
                                    style = MaterialTheme.typography.titleMedium,
                                    color = colors.primary,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = cmd.label,
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = colors.onSurface,
                                    maxLines = 1,
                                    overflow = TextOverflow.Ellipsis
                                )
                                Text(
                                    text = if (cmd.isBuiltIn) {
                                        "Local built-in • Used ${cmd.usageCount}×"
                                    } else {
                                        "Personal shortcut • Used ${cmd.usageCount}×"
                                    },
                                    style = MaterialTheme.typography.labelSmall,
                                    color = if (cmd.actionType == "CUSTOM_PROMPT") colors.secondary else aetherColors.ecoMint
                                )
                            }

                            FilledTonalIconButton(
                                onClick = { onRunCommand(cmd) },
                                modifier = Modifier.testTag("run_voice_cmd_${cmd.id}")
                            ) {
                                Icon(
                                    imageVector = Icons.Default.PlayArrow,
                                    contentDescription = "Run ${cmd.triggerPhrase}",
                                    tint = colors.primary
                                )
                            }

                            if (!cmd.isBuiltIn) {
                                IconButton(
                                    onClick = { onDeleteCustomCommand(cmd) },
                                    modifier = Modifier.testTag("delete_voice_cmd_${cmd.id}")
                                ) {
                                    Icon(
                                        imageVector = Icons.Default.DeleteOutline,
                                        contentDescription = "Delete custom voice word",
                                        tint = colors.onSurfaceVariant
                                    )
                                }
                            }
                        }
                    }
                }
            }
        }

        FloatingActionButton(
            onClick = { showAddDialog = true },
            containerColor = colors.primary,
            contentColor = colors.onPrimary,
            modifier = Modifier
                .align(Alignment.BottomEnd)
                .padding(20.dp)
                .testTag("add_voice_command_fab")
        ) {
            Icon(
                imageVector = Icons.Default.Add,
                contentDescription = stringResource(R.string.cd_add_voice_command)
            )
        }
    }

    if (showAddDialog) {
        AddVoiceCommandDialog(
            onDismiss = { showAddDialog = false },
            onSave = { phrase, label, actionType, payload ->
                onAddCustomCommand(phrase, label, actionType, payload)
                showAddDialog = false
            }
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AddVoiceCommandDialog(
    onDismiss: () -> Unit,
    onSave: (phrase: String, label: String, actionType: String, payload: String) -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var phrase by rememberSaveable { mutableStateOf("") }
    var label by rememberSaveable { mutableStateOf("") }
    var selectedType by rememberSaveable { mutableStateOf("QUICK_REMINDER") }
    var reminderTitle by rememberSaveable { mutableStateOf("") }
    var reminderMinutes by rememberSaveable { mutableStateOf("20") }
    var targetValue by rememberSaveable { mutableStateOf("") }
    var customPrompt by rememberSaveable { mutableStateOf("") }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("New Voice Shortcut") },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = phrase,
                    onValueChange = { phrase = it },
                    label = { Text("Trigger words (1–3 words)") },
                    placeholder = { Text("e.g., take break, call mom, open maps") },
                    singleLine = true,
                    modifier = Modifier
                        .fillMaxWidth()
                        .testTag("voice_phrase_input")
                )
                OutlinedTextField(
                    value = label,
                    onValueChange = { label = it },
                    label = { Text("Shortcut name") },
                    placeholder = { Text("e.g., Call Mom") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth()
                )
                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    FilterChip(
                        selected = selectedType == "QUICK_REMINDER",
                        onClick = { selectedType = "QUICK_REMINDER" },
                        label = { Text("Reminder") }
                    )
                    FilterChip(
                        selected = selectedType == "OPEN_APP",
                        onClick = { selectedType = "OPEN_APP" },
                        label = { Text("Open App") }
                    )
                    FilterChip(
                        selected = selectedType == "CALL_TARGET",
                        onClick = { selectedType = "CALL_TARGET" },
                        label = { Text("Call") }
                    )
                    FilterChip(
                        selected = selectedType == "CUSTOM_PROMPT",
                        onClick = { selectedType = "CUSTOM_PROMPT" },
                        label = { Text("AI Prompt") }
                    )
                }

                when (selectedType) {
                    "QUICK_REMINDER" -> {
                        OutlinedTextField(
                            value = reminderTitle,
                            onValueChange = { reminderTitle = it },
                            label = { Text("Reminder message") },
                            placeholder = { Text("e.g., Stand up & stretch") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                        OutlinedTextField(
                            value = reminderMinutes,
                            onValueChange = { reminderMinutes = it.filter { ch -> ch.isDigit() } },
                            label = { Text("Minutes from now") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    "OPEN_APP" -> {
                        OutlinedTextField(
                            value = targetValue,
                            onValueChange = { targetValue = it },
                            label = { Text("App name") },
                            placeholder = { Text("e.g., YouTube, WhatsApp, Camera") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    "CALL_TARGET" -> {
                        OutlinedTextField(
                            value = targetValue,
                            onValueChange = { targetValue = it },
                            label = { Text("Contact name or number") },
                            placeholder = { Text("e.g., Mom or 555-0199") },
                            singleLine = true,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                    else -> {
                        OutlinedTextField(
                            value = customPrompt,
                            onValueChange = { customPrompt = it },
                            label = { Text("Prompt to run") },
                            placeholder = { Text("e.g., Give me a 2-minute focus checklist") },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            }
        },
        confirmButton = {
            Button(
                onClick = {
                    val payload = when (selectedType) {
                        "QUICK_REMINDER" -> {
                            val mins = reminderMinutes.toIntOrNull()?.coerceAtLeast(1) ?: 15
                            "${reminderTitle.ifBlank { label.ifBlank { phrase } }}|Personal|$mins"
                        }
                        "OPEN_APP", "CALL_TARGET" -> targetValue.ifBlank { phrase }
                        else -> customPrompt.ifBlank { phrase }
                    }
                    onSave(phrase, label, selectedType, payload)
                },
                enabled = phrase.isNotBlank(),
                colors = ButtonDefaults.buttonColors(containerColor = colors.primary, contentColor = colors.onPrimary),
                modifier = Modifier.testTag("save_voice_command_button")
            ) {
                Text("Save")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text("Cancel")
            }
        }
    )
}
