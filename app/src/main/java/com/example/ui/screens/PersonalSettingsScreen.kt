package com.example.ui.screens

import androidx.compose.foundation.BorderStroke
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
import androidx.compose.material.icons.filled.Alarm
import androidx.compose.material.icons.filled.BatteryChargingFull
import androidx.compose.material.icons.filled.CheckCircle
import androidx.compose.material.icons.filled.Lock
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.OpenInNew
import androidx.compose.material.icons.filled.Palette
import androidx.compose.material.icons.filled.VolumeUp
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.unit.dp
import com.example.data.preferences.AetherPreferences
import com.example.ui.theme.LocalAetherColors

@Composable
fun PersonalSettingsScreen(
    preferences: AetherPreferences,
    hasOverlayPermission: Boolean,
    hasMicPermission: Boolean,
    hasExactAlarmPermission: Boolean,
    hasNotificationPermission: Boolean,
    hasContactsPermission: Boolean,
    hasCallPhonePermission: Boolean,
    isIgnoringBatteryOptimizations: Boolean,
    onRequestOverlayPermission: () -> Unit,
    onRequestMicPermission: () -> Unit,
    onRequestExactAlarmPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onRequestContactsPermission: () -> Unit,
    onRequestCallPhonePermission: () -> Unit,
    onRequestBatteryOptimizationSettings: () -> Unit,
    onToggleFloatingOrb: (Boolean) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onToggleCloudBoost: (Boolean) -> Unit,
    onToggleVoiceFeedback: (Boolean) -> Unit,
    onToggleDynamicColor: (Boolean) -> Unit,
    onUpdatePersonalName: (String) -> Unit,
    onClearChat: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val aetherColors = LocalAetherColors.current
    var nameDraft by rememberSaveable(preferences.personalName) {
        mutableStateOf(preferences.personalName)
    }

    val totalHandled = (preferences.localHandledCount + preferences.cloudHandledCount).coerceAtLeast(1)
    val localRatio = remember(preferences.localHandledCount, preferences.cloudHandledCount) {
        if (preferences.localHandledCount + preferences.cloudHandledCount == 0) 1f
        else preferences.localHandledCount.toFloat() / totalHandled.toFloat()
    }

    LazyColumn(
        modifier = modifier.fillMaxSize(),
        contentPadding = PaddingValues(horizontal = 16.dp, vertical = 14.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        item {
            Column(modifier = Modifier.padding(horizontal = 4.dp)) {
                Text(
                    text = "Settings",
                    style = MaterialTheme.typography.headlineSmall,
                    color = colors.onSurface
                )
                Text(
                    text = "Personal private assistant • Stored on your phone",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
        }

        // 1. Local vs Online Mode
        item {
            SettingsCard(
                title = "Local & Internet Mode",
                subtitle = "Keep Alpha strictly offline for battery & privacy, or allow Gemini online when needed.",
                icon = Icons.Default.BatteryChargingFull
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (preferences.cloudBoostEnabled) "Hybrid Online (Auto Gemini)" else "Local Only (No Internet)",
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.onSurface
                        )
                        Text(
                            text = if (preferences.cloudBoostEnabled) {
                                "Alarms & reminders run locally; open questions ask Gemini"
                            } else {
                                "Never uses internet unless you tap Ask Gemini Online"
                            },
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = preferences.cloudBoostEnabled,
                        onCheckedChange = onToggleCloudBoost,
                        modifier = Modifier.testTag("cloud_boost_switch")
                    )
                }

                Spacer(modifier = Modifier.height(8.dp))

                Text(
                    text = "${(localRatio * 100).toInt()}% handled locally (${preferences.localHandledCount} local • ${preferences.cloudHandledCount} online)",
                    style = MaterialTheme.typography.labelSmall,
                    color = aetherColors.ecoMint
                )
                Spacer(modifier = Modifier.height(4.dp))
                LinearProgressIndicator(
                    progress = { localRatio },
                    modifier = Modifier
                        .fillMaxWidth()
                        .height(6.dp)
                        .clip(RoundedCornerShape(3.dp)),
                    color = aetherColors.ecoMint,
                    trackColor = colors.surfaceContainerHighest
                )
            }
        }

        // 2. Hands-Free "Alpha" Wake (Even When Locked)
        item {
            SettingsCard(
                title = "Wake on \"Alpha\" (Lock Screen)",
                subtitle = "Responds only when you say \"Alpha\" — even when locked. Silently ignores all other speech.",
                icon = Icons.Default.Mic
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = if (preferences.wakeWordEnabled && hasMicPermission) {
                                "\"Alpha\" Wake Active"
                            } else {
                                "Say \"Alpha\" Anytime"
                            },
                            style = MaterialTheme.typography.titleSmall,
                            color = colors.onSurface
                        )
                        Text(
                            text = "Uses offline-preferred standby & wakes the screen on \"Alpha\"",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = preferences.wakeWordEnabled && hasMicPermission,
                        onCheckedChange = { wantEnable ->
                            if (wantEnable && !hasMicPermission) {
                                onRequestMicPermission()
                            } else {
                                onToggleWakeWord(wantEnable)
                            }
                        },
                        modifier = Modifier.testTag("wake_word_switch")
                    )
                }

                Spacer(modifier = Modifier.height(4.dp))

                PermissionRow(
                    label = "Battery Unrestricted (Lock Screen)",
                    granted = isIgnoringBatteryOptimizations,
                    onRequest = onRequestBatteryOptimizationSettings,
                    testTag = "settings_battery_unrestricted_button"
                )
            }
        }

        // 3. Floating Push-to-Talk & Phone Permissions
        item {
            SettingsCard(
                title = "Floating Button & Permissions",
                subtitle = "Grant phone permissions for the floating voice button and local alarm clock.",
                icon = Icons.Default.OpenInNew
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Text(
                        text = if (preferences.floatingOrbEnabled && hasOverlayPermission) {
                            "Floating Push-to-Talk Active"
                        } else {
                            "Floating Push-to-Talk Button"
                        },
                        style = MaterialTheme.typography.titleSmall,
                        color = colors.onSurface
                    )
                    Switch(
                        checked = preferences.floatingOrbEnabled && hasOverlayPermission,
                        onCheckedChange = { wantEnable ->
                            if (wantEnable && !hasOverlayPermission) {
                                onRequestOverlayPermission()
                            } else {
                                onToggleFloatingOrb(wantEnable)
                            }
                        },
                        modifier = Modifier.testTag("floating_orb_switch")
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                PermissionRow(
                    label = "Display Over Other Apps",
                    granted = hasOverlayPermission,
                    onRequest = onRequestOverlayPermission,
                    testTag = "grant_overlay_button"
                )
                PermissionRow(
                    label = "Microphone (Voice & Wake)",
                    granted = hasMicPermission,
                    onRequest = onRequestMicPermission,
                    testTag = "grant_mic_button"
                )
                PermissionRow(
                    label = "Alarms & Reminders",
                    granted = hasExactAlarmPermission,
                    onRequest = onRequestExactAlarmPermission,
                    testTag = "settings_grant_alarm_button"
                )
                PermissionRow(
                    label = "Notifications",
                    granted = hasNotificationPermission,
                    onRequest = onRequestNotificationPermission,
                    testTag = "settings_grant_notif_button"
                )
                PermissionRow(
                    label = "Contacts (Call by Name)",
                    granted = hasContactsPermission,
                    onRequest = onRequestContactsPermission,
                    testTag = "settings_grant_contacts_button"
                )
                PermissionRow(
                    label = "Phone (Direct Calling)",
                    granted = hasCallPhonePermission,
                    onRequest = onRequestCallPhonePermission,
                    testTag = "settings_grant_call_button"
                )
            }
        }

        // 4. Appearance & Voice
        item {
            SettingsCard(
                title = "Appearance & Voice",
                subtitle = "Pitch-black high-contrast theme and spoken voice replies.",
                icon = Icons.Default.Palette
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Column(modifier = Modifier.weight(1f)) {
                        Text("Wallpaper Dynamic Color", style = MaterialTheme.typography.titleSmall)
                        Text(
                            "Use Android 12+ wallpaper palette instead of Alpha Pitch-Black",
                            style = MaterialTheme.typography.bodySmall,
                            color = colors.onSurfaceVariant
                        )
                    }
                    Switch(
                        checked = preferences.useWallpaperDynamicColor,
                        onCheckedChange = onToggleDynamicColor,
                        modifier = Modifier.testTag("dynamic_color_switch")
                    )
                }

                Spacer(modifier = Modifier.height(6.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.SpaceBetween
                ) {
                    Row(
                        modifier = Modifier.weight(1f),
                        verticalAlignment = Alignment.CenterVertically,
                        horizontalArrangement = Arrangement.spacedBy(8.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Default.VolumeUp,
                            contentDescription = null,
                            tint = colors.primary,
                            modifier = Modifier.size(18.dp)
                        )
                        Column {
                            Text("Spoken Voice Replies", style = MaterialTheme.typography.titleSmall)
                            Text(
                                "Read replies aloud after voice input",
                                style = MaterialTheme.typography.bodySmall,
                                color = colors.onSurfaceVariant
                            )
                        }
                    }
                    Switch(
                        checked = preferences.voiceFeedbackEnabled,
                        onCheckedChange = onToggleVoiceFeedback,
                        modifier = Modifier.testTag("voice_feedback_switch")
                    )
                }
            }
        }

        // 4. Personal Profile & Data
        item {
            SettingsCard(
                title = "Personal Data",
                subtitle = "Everything is saved privately on your phone only.",
                icon = Icons.Default.Lock
            ) {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    OutlinedTextField(
                        value = nameDraft,
                        onValueChange = { nameDraft = it },
                        label = { Text("Your name") },
                        singleLine = true,
                        modifier = Modifier.weight(1f)
                    )
                    Button(
                        onClick = { onUpdatePersonalName(nameDraft) },
                        colors = ButtonDefaults.buttonColors(
                            containerColor = colors.primaryContainer,
                            contentColor = colors.onPrimaryContainer
                        )
                    ) {
                        Text("Save")
                    }
                }

                TextButton(
                    onClick = onClearChat,
                    modifier = Modifier.testTag("settings_clear_chat_button")
                ) {
                    Text("Clear Local Conversation History", color = colors.error)
                }
            }
        }
    }
}

@Composable
private fun PermissionRow(
    label: String,
    granted: Boolean,
    onRequest: () -> Unit,
    testTag: String
) {
    val colors = MaterialTheme.colorScheme
    val aetherColors = LocalAetherColors.current

    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 3.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.SpaceBetween
    ) {
        Text(
            text = label,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurface,
            modifier = Modifier.weight(1f)
        )
        if (granted) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(4.dp)
            ) {
                Icon(
                    imageVector = Icons.Default.CheckCircle,
                    contentDescription = "Allowed",
                    tint = aetherColors.ecoMint,
                    modifier = Modifier.size(16.dp)
                )
                Text(
                    text = "Allowed",
                    style = MaterialTheme.typography.labelMedium,
                    color = aetherColors.ecoMint
                )
            }
        } else {
            OutlinedButton(
                onClick = onRequest,
                shape = RoundedCornerShape(12.dp),
                contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp),
                modifier = Modifier.testTag(testTag)
            ) {
                Text("Allow", style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun SettingsCard(
    title: String,
    subtitle: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    content: @Composable () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    Surface(
        modifier = Modifier.fillMaxWidth(),
        shape = RoundedCornerShape(20.dp),
        color = colors.surfaceContainer,
        border = BorderStroke(1.dp, colors.outlineVariant)
    ) {
        Column(
            modifier = Modifier.padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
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
                    text = title,
                    style = MaterialTheme.typography.titleMedium,
                    color = colors.onSurface
                )
            }
            Text(
                text = subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant
            )
            Spacer(modifier = Modifier.height(2.dp))
            content()
        }
    }
}
