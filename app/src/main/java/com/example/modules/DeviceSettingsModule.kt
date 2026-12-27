package com.example.modules

import android.content.Context
import android.content.Intent
import android.hardware.camera2.CameraCharacteristics
import android.hardware.camera2.CameraManager
import android.media.AudioManager
import android.os.Build
import android.provider.AlarmClock
import android.provider.Settings

class DeviceSettingsModule : JarvisModule {
    override val id = "device_settings"
    override val name = "Device Controls"
    override val description = "Controls flashlight, volume, alarms, timers, and Android Settings panels (Wi-Fi, Bluetooth, Display, DND)."
    override val version = "1.3.0"
    override val category = "Hardware"
    override val sampleCommandsEn = listOf(
        "Turn on flashlight",
        "Volume up",
        "Open Wi-Fi settings",
        "Set a timer for 5 minutes",
        "Set alarm for 7:30 AM"
    )
    override val sampleCommandsHi = listOf(
        "टॉर्च चालू करो",
        "फ्लैशलाइट बंद करो",
        "आवाज़ बढ़ाओ",
        "वाईफाई सेटिंग्स खोलो"
    )
    override val requiresExtraPermissionNote =
        "Android 10+ restricts direct background toggling of Wi-Fi/Bluetooth/Mobile Data. JARVIS opens official Android Settings Panels so you can toggle them in one tap."

    private var torchEnabled = false

    override suspend fun tryHandle(commandContext: ModuleCommandContext): ModuleCommandResult? {
        val text = commandContext.normalizedCommand
        val hi = commandContext.isHindi
        val name = commandContext.preferredName
        val ctx = commandContext.context

        // 1. Flashlight / Torch
        if (containsAny(text, "flashlight", "torch", "फ्लैशलाइट", "टॉर्च")) {
            val turnOn = containsAny(text, "on", "enable", "start", "चालू", "ऑन", "जलाओ", "jala")
            val turnOff = containsAny(text, "off", "disable", "stop", "बंद", "ऑफ", "बुझाओ", "band")
            val targetState = when {
                turnOff -> false
                turnOn -> true
                else -> !torchEnabled
            }
            return toggleFlashlight(ctx, targetState, hi, name)
        }

        // 2. Volume Controls
        if (containsAny(text, "volume", "sound", "आवाज़", "आवाज", "वॉल्यूम")) {
            val audioManager = ctx.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            return when {
                containsAny(text, "mute", "silent", "म्यूट", "साइलेंट") -> {
                    audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_MUTE, AudioManager.FLAG_SHOW_UI)
                    result(
                        hi,
                        if (hi) "मीडिया वॉल्यूम म्यूट कर दिया गया है, $name." else "Media volume muted, $name.",
                        "Muted media volume"
                    )
                }
                containsAny(text, "unmute", "अनम्यूट") -> {
                    audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_UNMUTE, AudioManager.FLAG_SHOW_UI)
                    result(
                        hi,
                        if (hi) "मीडिया वॉल्यूम अनम्यूट कर दिया गया है, $name." else "Media volume unmuted, $name.",
                        "Unmuted media volume"
                    )
                }
                containsAny(text, "max", "full", "पूरा", "फुल") -> {
                    val max = audioManager.getStreamMaxVolume(AudioManager.STREAM_MUSIC)
                    audioManager.setStreamVolume(AudioManager.STREAM_MUSIC, max, AudioManager.FLAG_SHOW_UI)
                    result(
                        hi,
                        if (hi) "मीडिया वॉल्यूम अधिकतम कर दिया गया है, $name." else "Media volume set to maximum, $name.",
                        "Set volume to max"
                    )
                }
                containsAny(text, "up", "increase", "raise", "बढ़ाओ", "तेज़", "तेज", "ज्यादा") -> {
                    repeat(2) {
                        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_RAISE, AudioManager.FLAG_SHOW_UI)
                    }
                    result(
                        hi,
                        if (hi) "आवाज़ बढ़ा दी गई है, $name." else "Volume raised, $name.",
                        "Volume increased"
                    )
                }
                containsAny(text, "down", "decrease", "lower", "कम", "धीमी", "घटाओ") -> {
                    repeat(2) {
                        audioManager.adjustStreamVolume(AudioManager.STREAM_MUSIC, AudioManager.ADJUST_LOWER, AudioManager.FLAG_SHOW_UI)
                    }
                    result(
                        hi,
                        if (hi) "आवाज़ कम कर दी गई है, $name." else "Volume lowered, $name.",
                        "Volume decreased"
                    )
                }
                else -> {
                    openSettingsIntent(
                        ctx,
                        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) Intent(Settings.Panel.ACTION_VOLUME)
                        else Intent(Settings.ACTION_SOUND_SETTINGS)
                    )
                    result(
                        hi,
                        if (hi) "वॉल्यूम कंट्रोल पैनल खोल रहा हूँ, $name." else "Opening the volume control panel, $name.",
                        "Opened volume panel"
                    )
                }
            }
        }

        // 3. Wi-Fi / Internet Panel
        if (containsAny(text, "wifi", "wi-fi", "internet", "वाईफाई", "वाइफाई", "इंटरनेट")) {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
            } else {
                Intent(Settings.ACTION_WIFI_SETTINGS)
            }
            openSettingsIntent(ctx, intent)
            return result(
                hi,
                if (hi) "वाईफाई और इंटरनेट पैनल खोल रहा हूँ, $name." else "Opening the Wi-Fi and connectivity panel, $name.",
                "Opened Wi-Fi panel"
            )
        }

        // 4. Bluetooth Settings
        if (containsAny(text, "bluetooth", "ब्लूटूथ")) {
            openSettingsIntent(ctx, Intent(Settings.ACTION_BLUETOOTH_SETTINGS))
            return result(
                hi,
                if (hi) "ब्लूटूथ सेटिंग्स खोल रहा हूँ, $name." else "Opening Bluetooth settings, $name.",
                "Opened Bluetooth settings"
            )
        }

        // 5. Display / Brightness
        if (containsAny(text, "brightness", "display settings", "ब्राइटनेस", "चमक", "डिस्प्ले")) {
            openSettingsIntent(ctx, Intent(Settings.ACTION_DISPLAY_SETTINGS))
            return result(
                hi,
                if (hi) "डिस्प्ले और ब्राइटनेस सेटिंग्स खोल रहा हूँ, $name." else "Opening display and brightness settings, $name.",
                "Opened display settings"
            )
        }

        // 6. Do Not Disturb
        if (containsAny(text, "do not disturb", "dnd", "डू नॉट डिस्टर्ब")) {
            openSettingsIntent(ctx, Intent(Settings.ACTION_ZEN_MODE_PRIORITY_SETTINGS))
            return result(
                hi,
                if (hi) "डू नॉट डिस्टर्ब सेटिंग्स खोल रहा हूँ, $name." else "Opening Do Not Disturb settings, $name.",
                "Opened DND settings"
            )
        }

        // 7. Airplane Mode
        if (containsAny(text, "airplane", "flight mode", "एयरप्लेन", "फ्लाइट मोड")) {
            openSettingsIntent(ctx, Intent(Settings.ACTION_AIRPLANE_MODE_SETTINGS))
            return result(
                hi,
                if (hi) "एयरप्लेन मोड सेटिंग्स खोल रहा हूँ, $name." else "Opening Airplane mode settings, $name.",
                "Opened Airplane settings"
            )
        }

        // 8. Timer
        if (containsAny(text, "timer", "टाइमर")) {
            val numberMatch = Regex("(\\d+)").find(text)
            val value = numberMatch?.groupValues?.get(1)?.toIntOrNull()
            if (value != null && value in 1..600) {
                val isSeconds = containsAny(text, "second", "sec", "सेकंड")
                val seconds = if (isSeconds) value else value * 60
                val intent = Intent(AlarmClock.ACTION_SET_TIMER).apply {
                    putExtra(AlarmClock.EXTRA_LENGTH, seconds)
                    putExtra(AlarmClock.EXTRA_MESSAGE, "JARVIS Timer")
                    putExtra(AlarmClock.EXTRA_SKIP_UI, false)
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                return try {
                    ctx.startActivity(intent)
                    val unitLabel = if (isSeconds) {
                        if (hi) "सेकंड" else "seconds"
                    } else {
                        if (hi) "मिनट" else "minutes"
                    }
                    result(
                        hi,
                        if (hi) "$value $unitLabel का टाइमर सेट कर रहा हूँ, $name." else "Setting a timer for $value $unitLabel, $name.",
                        "Set timer ($value $unitLabel)"
                    )
                } catch (_: Exception) {
                    result(
                        hi,
                        if (hi) "टाइमर ऐप नहीं मिला।" else "No compatible clock app was found for setting a timer.",
                        "Timer failed"
                    )
                }
            }
        }

        // 9. Alarm
        if (containsAny(text, "alarm", "अलार्म")) {
            val timeMatch = Regex("(\\d{1,2})(?::(\\d{2}))?\\s*(am|pm|a\\.m\\.|p\\.m\\.)?").find(text)
            if (timeMatch != null) {
                var hour = timeMatch.groupValues[1].toIntOrNull() ?: 7
                val minute = timeMatch.groupValues[2].toIntOrNull() ?: 0
                val amPm = timeMatch.groupValues[3].lowercase()
                if (amPm.startsWith("p") && hour < 12) hour += 12
                if (amPm.startsWith("a") && hour == 12) hour = 0
                hour = hour.coerceIn(0, 23)
                val safeMin = minute.coerceIn(0, 59)
                val intent = Intent(AlarmClock.ACTION_SET_ALARM).apply {
                    putExtra(AlarmClock.EXTRA_HOUR, hour)
                    putExtra(AlarmClock.EXTRA_MINUTES, safeMin)
                    putExtra(AlarmClock.EXTRA_MESSAGE, "JARVIS Alarm")
                    addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                }
                return try {
                    ctx.startActivity(intent)
                    val formatted = String.format("%02d:%02d", hour, safeMin)
                    result(
                        hi,
                        if (hi) "$formatted का अलार्म सेट कर रहा हूँ, $name." else "Setting an alarm for $formatted, $name.",
                        "Set alarm $formatted"
                    )
                } catch (_: Exception) {
                    result(
                        hi,
                        if (hi) "अलार्म ऐप नहीं मिला।" else "No compatible alarm app was found.",
                        "Alarm failed"
                    )
                }
            }
        }

        return null
    }

    fun toggleFlashlight(
        context: Context,
        enable: Boolean,
        isHindi: Boolean,
        preferredName: String
    ): ModuleCommandResult {
        return try {
            val cm = context.getSystemService(Context.CAMERA_SERVICE) as CameraManager
            val cameraId = cm.cameraIdList.firstOrNull { id ->
                cm.getCameraCharacteristics(id).get(CameraCharacteristics.FLASH_INFO_AVAILABLE) == true
            }
            if (cameraId == null) {
                return result(
                    isHindi,
                    if (isHindi) "इस डिवाइस पर फ्लैशलाइट उपलब्ध नहीं है।" else "No flashlight hardware was detected on this device.",
                    "Flashlight unavailable"
                )
            }
            cm.setTorchMode(cameraId, enable)
            torchEnabled = enable
            val msg = if (enable) {
                if (isHindi) "फ्लैशलाइट चालू कर दी गई है, $preferredName." else "Flashlight engaged, $preferredName."
            } else {
                if (isHindi) "फ्लैशलाइट बंद कर दी गई है, $preferredName." else "Flashlight deactivated, $preferredName."
            }
            result(isHindi, msg, if (enable) "Flashlight ON" else "Flashlight OFF")
        } catch (e: Exception) {
            result(
                isHindi,
                if (isHindi) "फ्लैशलाइट नियंत्रित नहीं हो सकी। शायद कैमरा उपयोग में है।" else "Unable to control flashlight right now. The camera may be in use.",
                "Flashlight error"
            )
        }
    }

    private fun openSettingsIntent(context: Context, intent: Intent) {
        try {
            intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
        } catch (_: Exception) {
            context.startActivity(Intent(Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
    }

    private fun containsAny(text: String, vararg keywords: String): Boolean =
        keywords.any { text.contains(it) }

    private fun result(isHindi: Boolean, text: String, action: String) = ModuleCommandResult(
        handled = true,
        moduleId = id,
        responseText = text,
        languageCode = if (isHindi) "hi-IN" else "en-IN",
        actionTaken = action
    )
}
