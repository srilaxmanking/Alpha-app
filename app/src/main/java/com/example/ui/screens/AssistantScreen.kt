package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.Apps
import androidx.compose.material.icons.filled.AutoAwesome
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.Bolt
import androidx.compose.material.icons.filled.Call
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Cloud
import androidx.compose.material.icons.filled.Contacts
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ErrorOutline
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.NotificationsActive
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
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
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.local.ChatMessageEntity
import com.example.data.local.ReminderEntity
import com.example.data.local.VoiceCommandEntity
import com.example.ui.AetherUiState
import com.example.ui.AiInteractionState
import com.example.ui.components.AetherMotionOrb
import com.example.ui.components.CyanMotionLoadingCard
import com.example.ui.components.OrbVisualState
import com.example.ui.components.VoiceWaveformBars
import com.example.ui.theme.LocalAetherColors
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AssistantScreen(
    uiState: AetherUiState,
    hasMicPermission: Boolean,
    hasOverlayPermission: Boolean,
    onRequestMicPermission: () -> Unit,
    onRequestExactAlarmPermission: () -> Unit,
    onDismissExactAlarmPrompt: () -> Unit,
    onRequestContactsPermission: () -> Unit,
    onDismissContactsPrompt: () -> Unit,
    onRequestCallPhonePermission: () -> Unit,
    onDismissCallPhonePrompt: () -> Unit,
    onSendQuery: (String) -> Unit,
    onAskOnlineOnce: (String) -> Unit,
    onDismissError: () -> Unit,
    onStartPushToTalk: () -> Unit,
    onFinishPushToTalk: () -> Unit,
    onCancelListening: () -> Unit,
    onToggleCloudBoost: (Boolean) -> Unit,
    onToggleFloatingOrb: () -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onRunQuickCommand: (VoiceCommandEntity) -> Unit,
    onClearChat: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val aetherColors = LocalAetherColors.current
    var inputText by rememberSaveable { mutableStateOf("") }
    val listState = rememberLazyListState()

    val nextReminder = remember(uiState.reminders) {
        uiState.reminders.firstOrNull { !it.isCompleted }
    }

    val orbState = when (uiState.aiState) {
        is AiInteractionState.Listening -> OrbVisualState.LISTENING
        is AiInteractionState.ThinkingLocal -> OrbVisualState.THINKING_LOCAL
        is AiInteractionState.ThinkingCloud -> OrbVisualState.THINKING_CLOUD
        is AiInteractionState.StreamingCloud -> OrbVisualState.SPEAKING
        else -> OrbVisualState.IDLE
    }

    val voiceLevel = (uiState.aiState as? AiInteractionState.Listening)?.voiceLevel ?: 0f

    LaunchedEffect(uiState.messages.size, uiState.aiState) {
        if (uiState.messages.isNotEmpty()) {
            listState.animateScrollToItem(uiState.messages.size)
        }
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .imePadding()
    ) {
        // Neat clean Top App Bar (like standard modern AI apps)
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                AetherMotionOrb(
                    state = orbState,
                    voiceLevel = voiceLevel,
                    size = 32.dp
                )
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.onSurface
                )
            }

            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val isWakeActive = uiState.preferences.wakeWordEnabled && hasMicPermission
                Surface(
                    shape = CircleShape,
                    color = colors.surfaceContainerHigh,
                    border = BorderStroke(
                        1.dp,
                        if (isWakeActive) aetherColors.ecoMint.copy(alpha = 0.65f)
                        else colors.outlineVariant
                    ),
                    modifier = Modifier
                        .testTag("wake_toggle_pill")
                        .clip(CircleShape)
                        .clickable { onToggleWakeWord(!isWakeActive) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.Mic,
                            contentDescription = "Toggle Alpha lock-screen wake listening",
                            tint = if (isWakeActive) aetherColors.ecoMint else colors.onSurfaceVariant,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (isWakeActive) "Wake On" else "Wake",
                            style = MaterialTheme.typography.labelMedium,
                            color = if (isWakeActive) colors.onSurface else colors.onSurfaceVariant
                        )
                    }
                }

                // Clean Local vs Online mode toggle pill
                Surface(
                    shape = CircleShape,
                    color = colors.surfaceContainerHigh,
                    border = BorderStroke(
                        1.dp,
                        if (uiState.preferences.cloudBoostEnabled) colors.primary.copy(alpha = 0.6f)
                        else colors.outlineVariant
                    ),
                    modifier = Modifier
                        .testTag("mode_toggle_pill")
                        .clip(CircleShape)
                        .clickable { onToggleCloudBoost(!uiState.preferences.cloudBoostEnabled) }
                ) {
                    Row(
                        modifier = Modifier.padding(horizontal = 10.dp, vertical = 7.dp),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(4.dp)
                    ) {
                        Icon(
                            imageVector = if (uiState.preferences.cloudBoostEnabled) Icons.Default.Cloud else Icons.Default.Bolt,
                            contentDescription = "Switch Local or Hybrid Online mode",
                            tint = if (uiState.preferences.cloudBoostEnabled) colors.primary else aetherColors.ecoMint,
                            modifier = Modifier.size(14.dp)
                        )
                        Text(
                            text = if (uiState.preferences.cloudBoostEnabled) "Online" else "Local",
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.onSurface
                        )
                    }
                }

                IconButton(
                    onClick = onToggleFloatingOrb,
                    modifier = Modifier.testTag("floating_orb_header_button")
                ) {
                    Icon(
                        imageVector = Icons.Default.OpenInNew,
                        contentDescription = stringResource(R.string.cd_toggle_floating_orb),
                        tint = if (uiState.preferences.floatingOrbEnabled && hasOverlayPermission) {
                            colors.primary
                        } else {
                            colors.onSurfaceVariant
                        }
                    )
                }

                if (uiState.messages.isNotEmpty()) {
                    IconButton(
                        onClick = onClearChat,
                        modifier = Modifier.testTag("clear_chat_button")
                    ) {
                        Icon(
                            imageVector = Icons.Default.DeleteSweep,
                            contentDescription = "New chat",
                            tint = colors.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Exact alarm, contacts, and direct call permission prompt banners if needed
        AnimatedVisibility(visible = uiState.needsExactAlarmPrompt) {
            PermissionPromptBanner(
                icon = Icons.Default.Alarm,
                message = "Allow Alarms & Reminders permission so Alpha alerts fire reliably.",
                onAllow = onRequestExactAlarmPermission,
                onDismiss = onDismissExactAlarmPrompt
            )
        }
        AnimatedVisibility(visible = uiState.needsContactsPrompt) {
            PermissionPromptBanner(
                icon = Icons.Default.Contacts,
                message = "Allow Contacts permission so Alpha can call contacts by name.",
                onAllow = onRequestContactsPermission,
                onDismiss = onDismissContactsPrompt
            )
        }
        AnimatedVisibility(visible = uiState.needsCallPhonePrompt) {
            PermissionPromptBanner(
                icon = Icons.Default.Call,
                message = "Allow Phone permission so Alpha can place direct calls automatically.",
                onAllow = onRequestCallPhonePermission,
                onDismiss = onDismissCallPhonePrompt
            )
        }

        // Chat / Welcome Body
        if (uiState.messages.isEmpty() && uiState.aiState is AiInteractionState.Idle) {
            // Neat centered modern AI app start screen
            Column(
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp),
                verticalArrangement = Arrangement.Center,
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                AetherMotionOrb(state = OrbVisualState.IDLE, size = 56.dp)
                Spacer(modifier = Modifier.height(16.dp))
                Text(
                    text = "Hi ${uiState.preferences.personalName}, how can I help?",
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.onSurface,
                    textAlign = TextAlign.Center
                )
                Spacer(modifier = Modifier.height(6.dp))
                Text(
                    text = if (uiState.preferences.cloudBoostEnabled) {
                        "Local-first • Uses Gemini online only when needed"
                    } else {
                        "Local Mode active • Offline, private & battery-friendly"
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )

                Spacer(modifier = Modifier.height(22.dp))

                // 2x2 Neat Suggestion Cards
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StarterPromptCard(
                            icon = Icons.Default.Alarm,
                            title = "Set an alarm",
                            subtitle = "7:00 AM in Phone Clock",
                            onClick = { onSendQuery("Set an alarm for 7:00 AM") },
                            modifier = Modifier.weight(1f)
                        )
                        StarterPromptCard(
                            icon = Icons.Default.NotificationsActive,
                            title = "Quick reminder",
                            subtitle = "Drink water in 30 min",
                            onClick = { onSendQuery("Remind me to drink water in 30 minutes") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        StarterPromptCard(
                            icon = Icons.Default.Apps,
                            title = "Open an app",
                            subtitle = "Launch Camera or any app",
                            onClick = { onSendQuery("Open camera") },
                            modifier = Modifier.weight(1f)
                        )
                        StarterPromptCard(
                            icon = Icons.Default.Call,
                            title = "Call someone",
                            subtitle = "Call contact or dialer",
                            onClick = { onSendQuery("Open dialer") },
                            modifier = Modifier.weight(1f)
                        )
                    }
                }

                if (nextReminder != null) {
                    Spacer(modifier = Modifier.height(16.dp))
                    NextReminderStrip(nextReminder)
                }

                Spacer(modifier = Modifier.height(14.dp))

                FlowRow(
                    horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                    verticalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    uiState.voiceCommands.take(4).forEach { cmd ->
                        AssistChip(
                            onClick = { onRunQuickCommand(cmd) },
                            label = { Text(cmd.triggerPhrase, style = MaterialTheme.typography.labelMedium) },
                            colors = AssistChipDefaults.assistChipColors(
                                containerColor = colors.surfaceContainer,
                                labelColor = colors.onSurfaceVariant
                            ),
                            border = AssistChipDefaults.assistChipBorder(
                                enabled = true,
                                borderColor = colors.outlineVariant
                            )
                        )
                    }
                }
            }
        } else {
            LazyColumn(
                state = listState,
                modifier = Modifier
                    .weight(1f)
                    .fillMaxWidth(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                items(
                    items = uiState.messages,
                    key = { it.id }
                ) { message ->
                    ChatBubbleCard(message = message)
                }

                item(key = "ai_live_state") {
                    when (val state = uiState.aiState) {
                        is AiInteractionState.ThinkingLocal -> {
                            CyanMotionLoadingCard(
                                statusLabel = "Alpha is checking locally…",
                                isCloudMode = false
                            )
                        }
                        is AiInteractionState.ThinkingCloud -> {
                            CyanMotionLoadingCard(
                                statusLabel = "Asking Gemini online…",
                                isCloudMode = true
                            )
                        }
                        is AiInteractionState.StreamingCloud -> {
                            StreamingResponseCard(text = state.text)
                        }
                        is AiInteractionState.Error -> {
                            ErrorStatusCard(
                                message = state.message,
                                canRetry = state.retryPrompt != null,
                                onRetry = { state.retryPrompt?.let(onAskOnlineOnce) },
                                onDismiss = onDismissError
                            )
                        }
                        else -> {
                            val pendingPrompt = uiState.pendingOnlinePrompt
                            if (pendingPrompt != null) {
                                Row(
                                    modifier = Modifier.fillMaxWidth(),
                                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                                ) {
                                    OutlinedButton(
                                        onClick = { onAskOnlineOnce(pendingPrompt) },
                                        shape = RoundedCornerShape(14.dp),
                                        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.5f)),
                                        modifier = Modifier.testTag("ask_gemini_online_button")
                                    ) {
                                        Icon(
                                            imageVector = Icons.Default.AutoAwesome,
                                            contentDescription = null,
                                            tint = colors.primary,
                                            modifier = Modifier.size(16.dp)
                                        )
                                        Text("  Ask Gemini Online", color = colors.primary)
                                    }
                                    TextButton(onClick = { onToggleCloudBoost(true) }) {
                                        Text("Enable Hybrid Mode")
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }

        // Live Push-to-Talk Listening Strip
        AnimatedVisibility(
            visible = uiState.aiState is AiInteractionState.Listening,
            enter = fadeIn() + expandVertically(),
            exit = fadeOut() + shrinkVertically()
        ) {
            val listeningState = uiState.aiState as? AiInteractionState.Listening
            Surface(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 6.dp),
                shape = RoundedCornerShape(18.dp),
                color = colors.surfaceContainerHigh,
                border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f))
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    VoiceWaveformBars(
                        active = true,
                        voiceLevel = listeningState?.voiceLevel ?: 0.3f
                    )
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (listeningState?.partialText.isNullOrBlank()) {
                                "Listening… release or tap mic to finish"
                            } else {
                                "\"${listeningState?.partialText}\""
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurface,
                            maxLines = 2,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    IconButton(onClick = onCancelListening) {
                        Icon(
                            imageVector = Icons.Default.Close,
                            contentDescription = "Cancel voice",
                            tint = colors.onSurfaceVariant
                        )
                    }
                }
            }
        }

        // Neat Bottom Composer Pill + Push-to-Talk Button
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 16.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            OutlinedTextField(
                value = inputText,
                onValueChange = { inputText = it },
                modifier = Modifier
                    .weight(1f)
                    .testTag("assistant_text_input"),
                placeholder = {
                    Text(
                        text = stringResource(R.string.hint_ask_aether),
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                },
                singleLine = true,
                shape = RoundedCornerShape(26.dp),
                colors = OutlinedTextFieldDefaults.colors(
                    focusedContainerColor = colors.surfaceContainer,
                    unfocusedContainerColor = colors.surfaceContainer,
                    focusedBorderColor = colors.primary,
                    unfocusedBorderColor = colors.outlineVariant
                ),
                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                keyboardActions = KeyboardActions(
                    onSend = {
                        if (inputText.isNotBlank()) {
                            onSendQuery(inputText)
                            inputText = ""
                        }
                    }
                ),
                trailingIcon = {
                    if (inputText.isNotBlank()) {
                        IconButton(
                            onClick = {
                                onSendQuery(inputText)
                                inputText = ""
                            },
                            modifier = Modifier.testTag("send_message_button")
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.Send,
                                contentDescription = stringResource(R.string.cd_send_message),
                                tint = colors.primary
                            )
                        }
                    }
                }
            )

            val isListening = uiState.aiState is AiInteractionState.Listening
            Surface(
                modifier = Modifier
                    .size(52.dp)
                    .testTag("push_to_talk_button")
                    .clip(CircleShape)
                    .pointerInput(hasMicPermission, isListening) {
                        detectTapGestures(
                            onPress = {
                                if (!hasMicPermission) {
                                    onRequestMicPermission()
                                    return@detectTapGestures
                                }
                                if (isListening) {
                                    onFinishPushToTalk()
                                    return@detectTapGestures
                                }
                                onStartPushToTalk()
                                val released = tryAwaitRelease()
                                if (released) {
                                    kotlinx.coroutines.delay(250L)
                                    onFinishPushToTalk()
                                }
                            }
                        )
                    },
                shape = CircleShape,
                color = if (isListening) colors.primary else colors.surfaceContainerHigh,
                border = BorderStroke(
                    1.dp,
                    if (isListening) colors.primary else colors.outline
                )
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = Icons.Default.Mic,
                        contentDescription = stringResource(R.string.cd_push_to_talk),
                        tint = if (isListening) colors.onPrimary else colors.primary,
                        modifier = Modifier.size(24.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun PermissionPromptBanner(
    icon: ImageVector,
    message: String,
    onAllow: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        shape = RoundedCornerShape(16.dp),
        color = colors.secondaryContainer.copy(alpha = 0.45f),
        border = BorderStroke(1.dp, colors.secondary.copy(alpha = 0.4f))
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = message,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurface,
                modifier = Modifier.weight(1f)
            )
            TextButton(onClick = onAllow) {
                Text("Allow")
            }
            IconButton(onClick = onDismiss, modifier = Modifier.size(28.dp)) {
                Icon(Icons.Default.Close, contentDescription = "Dismiss", modifier = Modifier.size(16.dp))
            }
        }
    }
}

@Composable
private fun StarterPromptCard(
    icon: ImageVector,
    title: String,
    subtitle: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = modifier
            .clip(RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainer,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(20.dp)
            )
            Text(
                text = title,
                style = MaterialTheme.typography.titleSmall,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun NextReminderStrip(reminder: ReminderEntity) {
    val colors = MaterialTheme.colorScheme
    val formatter = remember { SimpleDateFormat("h:mm a, MMM d", Locale.getDefault()) }
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(14.dp),
        color = colors.surfaceContainer,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(
                imageVector = Icons.Default.NotificationsActive,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(18.dp)
            )
            Text(
                text = "Next: ${reminder.title} • ${formatter.format(Date(reminder.triggerAtMillis))}",
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

@Composable
private fun ChatBubbleCard(message: ChatMessageEntity) {
    val colors = MaterialTheme.colorScheme
    val aetherColors = LocalAetherColors.current
    val isUser = message.role == "user"

    if (isUser) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.End
        ) {
            Surface(
                modifier = Modifier.widthIn(max = 300.dp),
                shape = RoundedCornerShape(20.dp),
                color = colors.primaryContainer.copy(alpha = 0.78f)
            ) {
                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onPrimaryContainer,
                    modifier = Modifier.padding(horizontal = 15.dp, vertical = 10.dp)
                )
            }
        }
    } else {
        Surface(
            modifier = Modifier.fillMaxWidth(),
            shape = RoundedCornerShape(18.dp),
            color = colors.surfaceContainer,
            border = BorderStroke(1.dp, colors.outlineVariant)
        ) {
            Column(
                modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp),
                verticalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                val (badgeText, badgeColor) = when (message.source) {
                    "GEMINI_CLOUD" -> "Alpha • Gemini Online" to colors.primary
                    "VOICE_CMD" -> "Alpha • Voice Shortcut" to colors.secondary
                    else -> "Alpha • Local" to aetherColors.ecoMint
                }
                Row(
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(6.dp)
                ) {
                    Icon(
                        imageVector = if (message.source == "GEMINI_CLOUD") Icons.Default.AutoAwesome else Icons.Default.Bolt,
                        contentDescription = null,
                        tint = badgeColor,
                        modifier = Modifier.size(14.dp)
                    )
                    Text(
                        text = badgeText,
                        style = MaterialTheme.typography.labelSmall,
                        color = badgeColor,
                        fontWeight = FontWeight.SemiBold
                    )
                }

                Text(
                    text = message.text,
                    style = MaterialTheme.typography.bodyLarge,
                    color = colors.onSurface
                )
            }
        }
    }
}

@Composable
private fun StreamingResponseCard(text: String) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(18.dp),
        color = colors.surfaceContainer,
        border = BorderStroke(1.dp, colors.primary.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(horizontal = 15.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                AetherMotionOrb(state = OrbVisualState.SPEAKING, size = 18.dp)
                Text(
                    text = "Alpha • Gemini Online",
                    style = MaterialTheme.typography.labelSmall,
                    color = colors.primary
                )
            }
            Text(
                text = text,
                style = MaterialTheme.typography.bodyLarge,
                color = colors.onSurface
            )
        }
    }
}

@Composable
private fun ErrorStatusCard(
    message: String,
    canRetry: Boolean,
    onRetry: () -> Unit,
    onDismiss: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(16.dp),
        color = colors.errorContainer.copy(alpha = 0.65f),
        border = BorderStroke(1.dp, colors.error.copy(alpha = 0.45f))
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.ErrorOutline,
                    contentDescription = null,
                    tint = colors.error
                )
                Text(
                    text = message,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onErrorContainer,
                    modifier = Modifier.weight(1f)
                )
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) {
                    Text("Dismiss")
                }
                if (canRetry) {
                    Button(
                        onClick = onRetry,
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primary,
                            contentColor = colors.onPrimary
                        )
                    ) {
                        Text("Retry Online")
                    }
                }
            }
        }
    }
}
