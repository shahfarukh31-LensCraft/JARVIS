package com.example.ui.screens

import android.content.Intent
import android.net.Uri
import android.os.Build
import android.provider.Settings
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.Logout
import androidx.compose.material.icons.rounded.AccountCircle
import androidx.compose.material.icons.rounded.BatterySaver
import androidx.compose.material.icons.rounded.Book
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.Mic
import androidx.compose.material.icons.rounded.Notifications
import androidx.compose.material.icons.rounded.RecordVoiceOver
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.FilterChip
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.JarvisPreferences
import com.example.data.LanguageMode
import com.example.modules.DeviceTelemetry
import com.example.ui.components.GoldHairlineDivider
import com.example.ui.components.HudPanelCard
import com.example.ui.components.HudSectionHeader
import com.example.ui.theme.MoltenGold
import com.example.ui.theme.StatusEmerald
import com.example.voice.VoiceOption

@Composable
fun SystemScreen(
    userEmail: String,
    userDisplayName: String,
    preferences: JarvisPreferences,
    telemetry: DeviceTelemetry,
    availableVoices: List<VoiceOption>,
    hasMicPermission: Boolean,
    hasNotificationPermission: Boolean,
    isServiceRunning: Boolean,
    onRequestMicPermission: () -> Unit,
    onRequestNotificationPermission: () -> Unit,
    onUpdatePreferences: ((JarvisPreferences) -> JarvisPreferences) -> Unit,
    onToggleBackgroundService: (Boolean) -> Unit,
    onToggleLockScreenMode: (Boolean) -> Unit,
    onTestVoice: () -> Unit,
    onSignOut: () -> Unit,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    var nameDraft by remember(preferences.preferredName) { mutableStateOf(preferences.preferredName) }
    var notesDraft by remember(preferences.customInstructions) { mutableStateOf(preferences.customInstructions.orEmpty()) }
    var showSetupGuide by remember { mutableStateOf(false) }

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
                .widthIn(max = 640.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            HudPanelCard { PhotoAskCard() }

            // Profile Card
            HudPanelCard {
                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.AccountCircle,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(38.dp)
                    )
                    Spacer(modifier = Modifier.width(12.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text(
                            text = userDisplayName.ifBlank { "Authorized Operator" },
                            style = MaterialTheme.typography.titleMedium,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            text = userEmail.ifBlank { "Signed in via Google" },
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    OutlinedButton(
                        onClick = onSignOut,
                        border = BorderStroke(1.dp, MaterialTheme.colorScheme.error.copy(alpha = 0.5f)),
                        modifier = Modifier.testTag("sign_out_button")
                    ) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Rounded.Logout,
                            contentDescription = "Sign out",
                            tint = MaterialTheme.colorScheme.error,
                            modifier = Modifier.size(18.dp)
                        )
                        Spacer(modifier = Modifier.width(4.dp))
                        Text("Exit", color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.labelMedium)
                    }
                }
            }

            // Permissions & Galaxy S23 Matrix
            HudPanelCard {
                HudSectionHeader(
                    title = "Galaxy S23 Permissions & Readiness",
                    subtitle = "${telemetry.deviceModel} • Android ${Build.VERSION.RELEASE}",
                    icon = Icons.Rounded.LockOpen
                )
                Spacer(modifier = Modifier.height(10.dp))

                PermissionStatusRow(
                    icon = Icons.Rounded.Mic,
                    title = "Microphone (SpeechRecognizer)",
                    granted = hasMicPermission,
                    actionLabel = "Grant",
                    onAction = onRequestMicPermission,
                    tag = "grant_mic_button"
                )
                GoldHairlineDivider(modifier = Modifier.padding(vertical = 8.dp))

                PermissionStatusRow(
                    icon = Icons.Rounded.Notifications,
                    title = "Notifications (Foreground Service)",
                    granted = hasNotificationPermission,
                    actionLabel = "Allow",
                    onAction = onRequestNotificationPermission,
                    tag = "grant_notif_button"
                )
                GoldHairlineDivider(modifier = Modifier.padding(vertical = 8.dp))

                Row(
                    modifier = Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        imageVector = Icons.Rounded.BatterySaver,
                        contentDescription = null,
                        tint = MoltenGold,
                        modifier = Modifier.size(20.dp)
                    )
                    Spacer(modifier = Modifier.width(10.dp))
                    Column(modifier = Modifier.weight(1f)) {
                        Text("S23 Battery Optimization", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
                        Text(
                            "Set JARVIS to Unrestricted so One UI does not kill background listening.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    TextButton(
                        onClick = {
                            val intent = Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS).apply {
                                data = Uri.fromParts("package", context.packageName, null)
                                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                            }
                            try {
                                context.startActivity(intent)
                            } catch (_: Exception) {
                            }
                        }
                    ) {
                        Text("Open", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            VoiceActionsCard()

            // Wake Word, Background & Lock Screen
            HudPanelCard {
                HudSectionHeader(
                    title = "Wake Word & Background Core",
                    subtitle = "Honest Android lifecycle controls",
                    icon = Icons.Rounded.Tune
                )
                Spacer(modifier = Modifier.height(8.dp))

                SettingSwitchRow(
                    title = "Wake Word \"JARVIS\"",
                    subtitle = "Listens for English & Devanagari जार्विस while active",
                    checked = preferences.wakeWordEnabled,
                    onCheckedChange = { enabled -> onUpdatePreferences { it.copy(wakeWordEnabled = enabled) } },
                    tag = "switch_wake_word"
                )
                SettingSwitchRow(
                    title = "Background Foreground Service",
                    subtitle = if (isServiceRunning) "Running (microphone FGS active)" else "Stopped — starts persistent notification",
                    checked = isServiceRunning,
                    onCheckedChange = onToggleBackgroundService,
                    tag = "switch_background_service"
                )
                SettingSwitchRow(
                    title = "Lock Screen Voice HUD",
                    subtitle = "Allows HUD to appear above lock screen (Android still requires unlock for private apps)",
                    checked = preferences.lockScreenEnabled,
                    onCheckedChange = onToggleLockScreenMode,
                    tag = "switch_lock_screen"
                )
                SettingSwitchRow(
                    title = "Auto-Speak Responses",
                    subtitle = "Reads JARVIS answers aloud via TextToSpeech",
                    checked = preferences.autoSpeakResponses,
                    onCheckedChange = { enabled -> onUpdatePreferences { it.copy(autoSpeakResponses = enabled) } },
                    tag = "switch_auto_speak"
                )
            }

            // Natural Voice & Bilingual Tuning
            HudPanelCard {
                HudSectionHeader(
                    title = "Voice & Language Tuning",
                    subtitle = "English (en-IN) & हिंदी (hi-IN)",
                    icon = Icons.Rounded.RecordVoiceOver
                )
                Spacer(modifier = Modifier.height(8.dp))

                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LanguageMode.entries.forEach { mode ->
                        FilterChip(
                            selected = preferences.resolvedLanguageMode() == mode,
                            onClick = { onUpdatePreferences { it.copy(languageMode = mode.name) } },
                            label = { Text(mode.shortLabel, style = MaterialTheme.typography.labelSmall) }
                        )
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                Text("Speech Rate: ${String.format("%.2f", preferences.speechRate)}x", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = preferences.speechRate.toFloat(),
                    onValueChange = { rate -> onUpdatePreferences { it.copy(speechRate = rate.toDouble()) } },
                    valueRange = 0.6f..1.6f,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary
                    )
                )

                Text("Voice Pitch: ${String.format("%.2f", preferences.speechPitch)}x", style = MaterialTheme.typography.labelMedium)
                Slider(
                    value = preferences.speechPitch.toFloat(),
                    onValueChange = { pitch -> onUpdatePreferences { it.copy(speechPitch = pitch.toDouble()) } },
                    valueRange = 0.7f..1.4f,
                    colors = SliderDefaults.colors(
                        thumbColor = MaterialTheme.colorScheme.primary,
                        activeTrackColor = MaterialTheme.colorScheme.primary
                    )
                )

                if (availableVoices.isNotEmpty()) {
                    Text("Detected Device Voices (tap to select)", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary)
                    Spacer(modifier = Modifier.height(4.dp))
                    availableVoices.take(4).forEach { voice ->
                        val selected = preferences.selectedVoiceName == voice.name
                        OutlinedButton(
                            onClick = { onUpdatePreferences { it.copy(selectedVoiceName = voice.name) } },
                            border = BorderStroke(
                                1.dp,
                                if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant
                            ),
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(vertical = 2.dp)
                        ) {
                            Text(
                                text = "${if (selected) "✓ " else ""}${voice.label}",
                                style = MaterialTheme.typography.labelSmall,
                                color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                }

                Spacer(modifier = Modifier.height(8.dp))
                OutlinedButton(
                    onClick = onTestVoice,
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.5f)),
                    modifier = Modifier.fillMaxWidth().testTag("test_voice_button")
                ) {
                    Text("Test JARVIS Voice", style = MaterialTheme.typography.labelLarge)
                }
            }

            // Personalization & Memory
            HudPanelCard {
                HudSectionHeader(
                    title = "Remembered Preferences",
                    subtitle = "Saved to your Firestore profile and injected into Gemini",
                    icon = Icons.Rounded.Tune
                )
                Spacer(modifier = Modifier.height(8.dp))

                OutlinedTextField(
                    value = nameDraft,
                    onValueChange = { nameDraft = it.take(40) },
                    label = { Text("How should JARVIS address you?") },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth().testTag("preferred_name_input")
                )
                Spacer(modifier = Modifier.height(8.dp))
                OutlinedTextField(
                    value = notesDraft,
                    onValueChange = { notesDraft = it.take(1000) },
                    label = { Text("Custom memory & instructions (EN / हिंदी)") },
                    minLines = 2,
                    maxLines = 4,
                    modifier = Modifier.fillMaxWidth().testTag("custom_instructions_input")
                )
                Spacer(modifier = Modifier.height(10.dp))
                Button(
                    onClick = {
                        onUpdatePreferences {
                            it.copy(
                                preferredName = nameDraft.trim().ifBlank { "Sir" },
                                customInstructions = notesDraft.trim().ifBlank { null }
                            )
                        }
                    },
                    colors = ButtonDefaults.buttonColors(
                        containerColor = MaterialTheme.colorScheme.primary,
                        contentColor = MaterialTheme.colorScheme.onPrimary
                    ),
                    modifier = Modifier.fillMaxWidth().testTag("save_preferences_button")
                ) {
                    Text("Save Preferences", style = MaterialTheme.typography.labelLarge)
                }
            }

            // Architecture & Setup Guide Button
            HudPanelCard {
                HudSectionHeader(
                    title = stringResource(R.string.setup_guide_title),
                    subtitle = "What works now vs what needs extra OEM/SDK integration",
                    icon = Icons.Rounded.Book
                )
                Spacer(modifier = Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { showSetupGuide = true },
                    border = BorderStroke(1.dp, MaterialTheme.colorScheme.primary.copy(alpha = 0.55f)),
                    modifier = Modifier.fillMaxWidth().testTag("open_setup_guide_button")
                ) {
                    Text("View Setup & Limitations", style = MaterialTheme.typography.labelLarge)
                }
            }

            Spacer(modifier = Modifier.height(12.dp))
        }
    }

    if (showSetupGuide) {
        AlertDialog(
            onDismissRequest = { showSetupGuide = false },
            title = { Text("JARVIS S23 Setup & Architecture", style = MaterialTheme.typography.titleLarge) },
            text = {
                Column(
                    modifier = Modifier.verticalScroll(rememberScrollState()),
                    verticalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Text("READY NOW:", style = MaterialTheme.typography.labelMedium, color = StatusEmerald)
                    Text(
                        "• Secure Gemini AI via Firebase AI Logic + App Check (no API key inside the APK).\n" +
                            "• Google Sign-In & encrypted per-user Cloud Firestore sync for preferences and conversation memory.\n" +
                            "• Bilingual Hindi & English SpeechRecognizer + TextToSpeech.\n" +
                            "• Real app launching, flashlight, volume, alarms, timers, and Android Settings panels.\n" +
                            "• Modular plugin architecture via JarvisModule + ModuleRegistry.\n" +
                            "• Foreground microphone service with persistent notification.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                    Text("NEEDS EXTRA SETUP ON GALAXY S23:", style = MaterialTheme.typography.labelMedium, color = MoltenGold)
                    Text(
                        "1. One UI Battery: Open App Info → Battery → Unrestricted so Samsung does not pause background listening.\n" +
                            "2. Always-on Screen-Off Wake Word: Android SpeechRecognizer uses network/CPU when active. For ultra-low-power screen-off \"JARVIS\" DSP detection, plug an offline wake-word SDK (e.g., Picovoice Porcupine or openWakeWord) into JarvisVoiceEngine.\n" +
                            "3. Lock Screen Limits: Android allows showing the HUD over the lock screen, but requires unlocking before opening private apps or toggling protected system settings.\n" +
                            "4. Direct Wi-Fi/Data/Brightness toggles: Restricted by Android 10+ security. JARVIS opens official Android Settings Panels instead; true silent toggles require WRITE_SETTINGS or Default Assistant/Shizuku integrations.\n" +
                            "5. Hindi Voice Quality: On Galaxy S23, download Google Speech Services & Hindi (India) offline voice pack for natural responses.",
                        style = MaterialTheme.typography.bodyMedium
                    )
                }
            },
            confirmButton = {
                TextButton(onClick = { showSetupGuide = false }) {
                    Text("Got It", color = MaterialTheme.colorScheme.primary)
                }
            }
        )
    }
}

@Composable
private fun PermissionStatusRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    title: String,
    granted: Boolean,
    actionLabel: String,
    onAction: () -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier.fillMaxWidth(),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = if (granted) StatusEmerald else MoltenGold,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(
                if (granted) "Granted & Active" else "Permission Required",
                style = MaterialTheme.typography.labelSmall,
                color = if (granted) StatusEmerald else MoltenGold
            )
        }
        if (granted) {
            Icon(
                imageVector = Icons.Rounded.CheckCircle,
                contentDescription = "Granted",
                tint = StatusEmerald,
                modifier = Modifier.size(22.dp)
            )
        } else {
            Button(
                onClick = onAction,
                colors = ButtonDefaults.buttonColors(
                    containerColor = MaterialTheme.colorScheme.primary,
                    contentColor = MaterialTheme.colorScheme.onPrimary
                ),
                modifier = Modifier.testTag(tag)
            ) {
                Text(actionLabel, style = MaterialTheme.typography.labelMedium)
            }
        }
    }
}

@Composable
private fun SettingSwitchRow(
    title: String,
    subtitle: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    tag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(modifier = Modifier.weight(1f).padding(end = 12.dp)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onSurface)
            Text(subtitle, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        Switch(
            checked = checked,
            onCheckedChange = onCheckedChange,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MaterialTheme.colorScheme.onPrimary,
                checkedTrackColor = MaterialTheme.colorScheme.primary
            ),
            modifier = Modifier.testTag(tag)
        )
    }
}


// Voice commands ke on/off switch aur permissions
@Composable
fun VoiceActionsCard() {
    val context = LocalContext.current
    val prefs = remember { context.getSharedPreferences("jarvis", android.content.Context.MODE_PRIVATE) }
    val launcher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.RequestMultiplePermissions()
    ) {}
    HudPanelCard {
        HudSectionHeader(
            title = "Voice Actions",
            subtitle = "Jarvis kya kya kar sakta hai",
            icon = Icons.Rounded.Tune
        )
        Spacer(modifier = Modifier.height(8.dp))
        TextButton(onClick = {
            context.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }) {
            Text(
                if (com.example.JarvisAccessibilityService.instance != null) "Accessibility: ON"
                else "Accessibility: OFF (yahan dabakar on karein)"
            )
        }
        TextButton(onClick = {
            launcher.launch(arrayOf(
                android.Manifest.permission.CALL_PHONE,
                android.Manifest.permission.READ_CONTACTS
            ))
        }) { Text("Phone aur Contacts permission dein") }

        listOf(
            Triple("on_quick", "Bina Ruke Command", "Jarvis ke saath hi command; BG service chalu rakhein"),
            Triple("on_multi", "Multi-Command", "torch on aur volume up"),
            Triple("on_stop", "Stop / Chup", "Bolte waqt stop ya Jarvis bolkar rokein"),
            Triple("on_smart", "Smart Samajh (Gemini)", "Apni bhasha mein bolein, Jarvis command banaye"),
            Triple("on_chat", "Lagataar Baatcheet", "Jawab ke baad aage poochhein; bas se band"),
            Triple("on_follow", "Bina Jarvis Dobara Bole", "Command ke baad bhi sunta rahe; bas se band"),
            Triple("on_clap", "Do Taali", "Do baar taali se Jarvis on"),
            Triple("on_extras", "Extras", "Briefing, reminder, phone dhoondo, SOS"),
            Triple("on_map", "Maps & Search", "Mujhe Pali jana hai"),
            Triple("on_message", "Messages", "SMS likh kar de, Send aap dabayein"),
            Triple("on_battery", "Battery Alert", "Battery kam hone par bataye"),
            Triple("on_call", "Calls", "Contact ko call (hamesha poochh kar)"),
            Triple("on_lock", "Lock Phone", "Bolkar screen lock"),
            Triple("on_apps", "Apps & Search", "App kholna, Google, YouTube"),
            Triple("on_media", "Media & Volume", "Volume, play, pause"),
            Triple("on_screen", "Screen Control", "Screen dekhna, click, scroll, type"),
            Triple("on_notification", "Notifications", "Aakhri notification sunana")
        ).forEach { (key, title, subtitle) ->
            var on by remember { mutableStateOf(prefs.getBoolean(key, true)) }
            SettingSwitchRow(
                title = title,
                subtitle = subtitle,
                checked = on,
                onCheckedChange = { on = it; prefs.edit().putBoolean(key, it).apply() },
                tag = "switch_$key"
            )
        }
    }
}



