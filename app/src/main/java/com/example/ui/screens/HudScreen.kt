package com.example.ui.screens

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Send
import androidx.compose.material.icons.rounded.BatteryChargingFull
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.FlashlightOff
import androidx.compose.material.icons.rounded.FlashlightOn
import androidx.compose.material.icons.rounded.GraphicEq
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Stop
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AssistChip
import androidx.compose.material3.AssistChipDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.AiStreamState
import com.example.data.AssistantStatus
import com.example.data.ConversationMessage
import com.example.data.JarvisPreferences
import com.example.data.LanguageMode
import com.example.modules.DeviceTelemetry
import com.example.ui.components.ArcReactorCore
import com.example.ui.components.GoldHairlineDivider
import com.example.ui.components.HudPanelCard
import com.example.ui.components.TelemetryPill
import com.example.ui.theme.ArcCyan
import com.example.ui.theme.MoltenGold
import com.example.ui.theme.StatusEmerald

@Composable
fun HudScreen(
    preferences: JarvisPreferences,
    status: AssistantStatus,
    rmsLevel: Float,
    partialTranscript: String,
    aiStreamState: AiStreamState,
    latestReply: ConversationMessage?,
    telemetry: DeviceTelemetry,
    statusBanner: String?,
    lastModuleAction: String?,
    hasMicPermission: Boolean,
    isServiceRunning: Boolean,
    onReactorClick: () -> Unit,
    onStopVoice: () -> Unit,
    onSubmitText: (String) -> Unit,
    onSelectLanguage: (LanguageMode) -> Unit,
    onToggleWakeWord: (Boolean) -> Unit,
    onQuickFlashlight: (Boolean) -> Unit,
    onRequestMicPermission: () -> Unit,
    onDismissBanner: () -> Unit,
    onReplayLatest: () -> Unit,
    modifier: Modifier = Modifier
) {
    var commandInput by remember { mutableStateOf("") }
    var flashOn by remember { mutableStateOf(false) }

    val statusText = when (status) {
        AssistantStatus.LISTENING -> stringResource(R.string.listening_now)
        AssistantStatus.THINKING -> stringResource(R.string.thinking_now)
        AssistantStatus.SPEAKING -> stringResource(R.string.speaking_now)
        AssistantStatus.WAKE_ARMED -> "WAKE: \"JARVIS\" ARMED"
        AssistantStatus.STANDBY -> stringResource(R.string.standby_now)
    }

    val statusDotColor = when (status) {
        AssistantStatus.LISTENING -> ArcCyan
        AssistantStatus.THINKING -> MoltenGold
        AssistantStatus.SPEAKING -> MoltenGold
        AssistantStatus.WAKE_ARMED -> StatusEmerald
        AssistantStatus.STANDBY -> MaterialTheme.colorScheme.outline
    }

    Column(
        modifier = modifier
            .fillMaxSize()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 16.dp, vertical = 12.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Column(
            modifier = Modifier
                .fillMaxWidth()
                .widthIn(max = 600.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // Header & Telemetry Strip
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.SpaceBetween,
                verticalAlignment = Alignment.CenterVertically
            ) {
                Column {
                    Text(
                        text = stringResource(R.string.brand_hud),
                        style = MaterialTheme.typography.headlineLarge,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Text(
                        text = "READY, ${preferences.preferredName.uppercase()} • ${telemetry.deviceModel}",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                TelemetryPill(
                    label = "${telemetry.batteryPercent}% • ${telemetry.networkLabel}",
                    dotColor = if (telemetry.isCharging) StatusEmerald else MoltenGold
                )
            }

            Spacer(modifier = Modifier.height(10.dp))

            // Language & Wake Quick Bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                FilterChip(
                    selected = preferences.wakeWordEnabled && (hasMicPermission || isServiceRunning),
                    onClick = {
                        if (!hasMicPermission) {
                            onRequestMicPermission()
                        } else {
                            onToggleWakeWord(!preferences.wakeWordEnabled)
                        }
                    },
                    label = {
                        Text(
                            text = if (isServiceRunning) "BG WAKE ON" else "WAKE: JARVIS",
                            style = MaterialTheme.typography.labelSmall
                        )
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.GraphicEq,
                            contentDescription = null,
                            modifier = Modifier.size(16.dp)
                        )
                    },
                    colors = FilterChipDefaults.filterChipColors(
                        selectedContainerColor = MaterialTheme.colorScheme.primaryContainer,
                        selectedLabelColor = MaterialTheme.colorScheme.primary,
                        selectedLeadingIconColor = MaterialTheme.colorScheme.primary
                    ),
                    modifier = Modifier.testTag("wake_word_chip")
                )

                LanguageMode.entries.forEach { mode ->
                    FilterChip(
                        selected = preferences.resolvedLanguageMode() == mode,
                        onClick = { onSelectLanguage(mode) },
                        label = { Text(mode.shortLabel, style = MaterialTheme.typography.labelSmall) },
                        colors = FilterChipDefaults.filterChipColors(
                            selectedContainerColor = MaterialTheme.colorScheme.primary.copy(alpha = 0.2f),
                            selectedLabelColor = MaterialTheme.colorScheme.primary
                        ),
                        modifier = Modifier.testTag("lang_chip_${mode.name.lowercase()}")
                    )
                }
            }

            AnimatedVisibility(visible = !statusBanner.isNullOrBlank()) {
                Surface(
                    shape = MaterialTheme.shapes.medium,
                    color = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.55f),
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.45f)),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(top = 8.dp)
                ) {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .padding(start = 14.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text(
                            text = statusBanner.orEmpty(),
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = onDismissBanner) {
                            Icon(
                                imageVector = Icons.Rounded.Close,
                                contentDescription = "Dismiss notice",
                                modifier = Modifier.size(18.dp)
                            )
                        }
                    }
                }
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Central Arc Reactor Core
            ArcReactorCore(
                status = status,
                rmsLevel = rmsLevel,
                onClick = {
                    if (!hasMicPermission) {
                        onRequestMicPermission()
                    } else if (status == AssistantStatus.LISTENING || status == AssistantStatus.SPEAKING) {
                        onStopVoice()
                    } else {
                        onReactorClick()
                    }
                },
                size = 228.dp
            )

            Spacer(modifier = Modifier.height(10.dp))

            TelemetryPill(label = statusText.uppercase(), dotColor = statusDotColor)

            if (partialTranscript.isNotBlank()) {
                Spacer(modifier = Modifier.height(8.dp))
                Text(
                    text = "\"$partialTranscript\"",
                    style = MaterialTheme.typography.bodyLarge,
                    color = ArcCyan,
                    textAlign = TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp)
                )
            } else {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = if (hasMicPermission) {
                        "Tap core or say \"JARVIS\" / \"जार्विस\""
                    } else {
                        "Tap core to grant Microphone permission"
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }

            Spacer(modifier = Modifier.height(14.dp))

            // Active Response / Streaming Card
            HudPanelCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = (lastModuleAction ?: "NEURAL RESPONSE").uppercase(),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        if (status == AssistantStatus.SPEAKING) {
                            IconButton(
                                onClick = onStopVoice,
                                modifier = Modifier.testTag("stop_speaking_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.Stop,
                                    contentDescription = "Stop speaking",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        } else if (latestReply != null) {
                            IconButton(
                                onClick = onReplayLatest,
                                modifier = Modifier.testTag("replay_latest_button")
                            ) {
                                Icon(
                                    imageVector = Icons.Rounded.PlayArrow,
                                    contentDescription = "Replay voice response",
                                    tint = MaterialTheme.colorScheme.primary,
                                    modifier = Modifier.size(20.dp)
                                )
                            }
                        }
                    }
                }
                GoldHairlineDivider(modifier = Modifier.padding(vertical = 8.dp))

                when (aiStreamState) {
                    is AiStreamState.Loading -> {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(10.dp),
                            modifier = Modifier.padding(vertical = 8.dp)
                        ) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                color = MaterialTheme.colorScheme.primary,
                                strokeWidth = 2.dp
                            )
                            Text(
                                text = "Consulting JARVIS neural core…",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }
                    is AiStreamState.Streaming -> {
                        Text(
                            text = aiStreamState.text,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface,
                            modifier = Modifier.heightIn(min = 36.dp)
                        )
                    }
                    is AiStreamState.Error -> {
                        Text(
                            text = aiStreamState.message,
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                    AiStreamState.Idle -> {
                        val fallbackText = latestReply?.content
                            ?: "At your service, ${preferences.preferredName}. Ask me anything in English or हिंदी, open an app, or toggle device settings."
                        Text(
                            text = fallbackText,
                            style = MaterialTheme.typography.bodyLarge,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Quick Actions Row
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                QuickCommandChip(
                    label = if (flashOn) "Torch Off" else "Torch On",
                    icon = if (flashOn) Icons.Rounded.FlashlightOff else Icons.Rounded.FlashlightOn,
                    onClick = {
                        flashOn = !flashOn
                        onQuickFlashlight(flashOn)
                    },
                    tag = "quick_torch_chip"
                )
                QuickCommandChip(
                    label = "Wi-Fi",
                    icon = Icons.Rounded.Wifi,
                    onClick = { onSubmitText("Open Wi-Fi settings") },
                    tag = "quick_wifi_chip"
                )
                QuickCommandChip(
                    label = "Volume",
                    icon = Icons.Rounded.VolumeUp,
                    onClick = { onSubmitText("Open volume panel") },
                    tag = "quick_volume_chip"
                )
                QuickCommandChip(
                    label = "Diagnostics",
                    icon = Icons.Rounded.BatteryChargingFull,
                    onClick = { onSubmitText("System diagnostics") },
                    tag = "quick_diag_chip"
                )
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Command Composer
            Row(
                modifier = Modifier.fillMaxWidth(),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                OutlinedTextField(
                    value = commandInput,
                    onValueChange = { commandInput = it },
                    placeholder = {
                        Text(
                            text = stringResource(R.string.command_hint),
                            style = MaterialTheme.typography.bodyMedium,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    },
                    singleLine = true,
                    shape = MaterialTheme.shapes.large,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = MaterialTheme.colorScheme.primary,
                        unfocusedBorderColor = MaterialTheme.colorScheme.outline,
                        focusedContainerColor = MaterialTheme.colorScheme.surface,
                        unfocusedContainerColor = MaterialTheme.colorScheme.surface
                    ),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
                    keyboardActions = KeyboardActions(
                        onSend = {
                            if (commandInput.isNotBlank()) {
                                onSubmitText(commandInput)
                                commandInput = ""
                            }
                        }
                    ),
                    modifier = Modifier
                        .weight(1f)
                        .testTag("command_input")
                )

                Surface(
                    shape = CircleShape,
                    color = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ) {
                    IconButton(
                        onClick = {
                            if (commandInput.isNotBlank()) {
                                onSubmitText(commandInput)
                                commandInput = ""
                            } else if (!hasMicPermission) {
                                onRequestMicPermission()
                            } else {
                                onReactorClick()
                            }
                        },
                        modifier = Modifier.testTag("send_command_button")
                    ) {
                        Icon(
                            imageVector = if (commandInput.isNotBlank()) {
                                Icons.AutoMirrored.Rounded.Send
                            } else {
                                Icons.Rounded.Mic
                            },
                            contentDescription = stringResource(R.string.send_command),
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }
            }

            Spacer(modifier = Modifier.height(16.dp))
        }
    }
}

@Composable
private fun QuickCommandChip(
    label: String,
    icon: ImageVector,
    onClick: () -> Unit,
    tag: String
) {
    AssistChip(
        onClick = onClick,
        label = { Text(label, style = MaterialTheme.typography.labelMedium) },
        leadingIcon = {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(16.dp)
            )
        },
        colors = AssistChipDefaults.assistChipColors(
            containerColor = MaterialTheme.colorScheme.surfaceContainer,
            labelColor = MaterialTheme.colorScheme.onSurface
        ),
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.25f)),
        modifier = Modifier.testTag(tag)
    )
}
