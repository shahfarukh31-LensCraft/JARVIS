package com.example.modules

import android.app.ActivityManager
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.os.BatteryManager
import android.os.Build
import android.os.Environment
import android.os.StatFs
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

data class DeviceTelemetry(
    val batteryPercent: Int,
    val isCharging: Boolean,
    val ramUsedPercent: Int,
    val freeStorageGb: Double,
    val networkLabel: String,
    val deviceModel: String
)

class SystemDiagnosticsModule : JarvisModule {
    override val id = "system_diagnostics"
    override val name = "System Diagnostics"
    override val description = "Reads real-time battery, RAM, storage, network, and Galaxy S23 status via Android system APIs."
    override val version = "1.1.0"
    override val category = "Telemetry"
    override val sampleCommandsEn = listOf(
        "Battery status",
        "System diagnostics",
        "What time is it?",
        "Storage status"
    )
    override val sampleCommandsHi = listOf(
        "बैटरी कितनी है",
        "सिस्टम स्टेटस बताओ",
        "समय क्या हुआ है"
    )

    fun readTelemetry(context: Context): DeviceTelemetry {
        val batteryIntent = context.registerReceiver(null, IntentFilter(Intent.ACTION_BATTERY_CHANGED))
        val level = batteryIntent?.getIntExtra(BatteryManager.EXTRA_LEVEL, -1) ?: -1
        val scale = batteryIntent?.getIntExtra(BatteryManager.EXTRA_SCALE, 100) ?: 100
        val batteryPct = if (level >= 0 && scale > 0) (level * 100) / scale else 0
        val status = batteryIntent?.getIntExtra(BatteryManager.EXTRA_STATUS, -1) ?: -1
        val charging = status == BatteryManager.BATTERY_STATUS_CHARGING ||
            status == BatteryManager.BATTERY_STATUS_FULL

        val am = context.getSystemService(Context.ACTIVITY_SERVICE) as ActivityManager
        val memInfo = ActivityManager.MemoryInfo()
        am.getMemoryInfo(memInfo)
        val ramPct = if (memInfo.totalMem > 0L) {
            (((memInfo.totalMem - memInfo.availMem).toDouble() / memInfo.totalMem) * 100).toInt()
        } else 0

        val stat = StatFs(Environment.getDataDirectory().path)
        val freeGb = (stat.availableBlocksLong * stat.blockSizeLong) / (1024.0 * 1024.0 * 1024.0)

        val cm = context.getSystemService(Context.CONNECTIVITY_SERVICE) as ConnectivityManager
        val caps = cm.getNetworkCapabilities(cm.activeNetwork)
        val netLabel = when {
            caps == null -> "Offline"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> "Wi-Fi"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_CELLULAR) -> "5G/Mobile"
            caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> "Ethernet"
            else -> "Connected"
        }

        val model = "${Build.MANUFACTURER} ${Build.MODEL}".trim()
        return DeviceTelemetry(
            batteryPercent = batteryPct,
            isCharging = charging,
            ramUsedPercent = ramPct.coerceIn(0, 100),
            freeStorageGb = freeGb,
            networkLabel = netLabel,
            deviceModel = model
        )
    }

    override suspend fun tryHandle(commandContext: ModuleCommandContext): ModuleCommandResult? {
        val text = commandContext.normalizedCommand
        val hi = commandContext.isHindi
        val name = commandContext.preferredName
        val telemetry = readTelemetry(commandContext.context)

        if (containsAny(text, "battery", "charge", "बैटरी", "चार्ज")) {
            val state = if (telemetry.isCharging) {
                if (hi) "और चार्ज हो रही है" else "and charging"
            } else {
                if (hi) "और डिस्चार्ज हो रही है" else "on battery power"
            }
            val msg = if (hi) {
                "बैटरी स्तर ${telemetry.batteryPercent}% है $state, $name."
            } else {
                "Battery is at ${telemetry.batteryPercent}% $state, $name."
            }
            return ModuleCommandResult(true, id, msg, if (hi) "hi-IN" else "en-IN", "Battery ${telemetry.batteryPercent}%")
        }

        if (containsAny(text, "storage", "ram", "memory", "diagnostics", "system status", "स्टोरेज", "रैम", "सिस्टम स्टेटस", "डायग्नोस्टिक्स")) {
            val freeFormatted = String.format(Locale.US, "%.1f", telemetry.freeStorageGb)
            val msg = if (hi) {
                "$name, ${telemetry.deviceModel} पर बैटरी ${telemetry.batteryPercent}%, रैम उपयोग ${telemetry.ramUsedPercent}%, खाली स्टोरेज $freeFormatted GB और नेटवर्क ${telemetry.networkLabel} है।"
            } else {
                "Diagnostics nominal, $name. Battery ${telemetry.batteryPercent}%, RAM at ${telemetry.ramUsedPercent}%, $freeFormatted GB storage free, connected via ${telemetry.networkLabel}."
            }
            return ModuleCommandResult(true, id, msg, if (hi) "hi-IN" else "en-IN", "Telemetry checked")
        }

        if (containsAny(text, "what time", "current time", "tell me the time", "समय", "कितने बजे", "टाइम")) {
            val now = SimpleDateFormat("hh:mm a", Locale.getDefault()).format(Date())
            val msg = if (hi) {
                "अभी समय $now हुआ है, $name."
            } else {
                "The current time is $now, $name."
            }
            return ModuleCommandResult(true, id, msg, if (hi) "hi-IN" else "en-IN", "Time $now")
        }

        if (containsAny(text, "what date", "today's date", "तारीख", "आज कौन सा दिन")) {
            val today = SimpleDateFormat("EEEE, d MMMM yyyy", Locale.getDefault()).format(Date())
            val msg = if (hi) {
                "आज $today है, $name."
            } else {
                "Today is $today, $name."
            }
            return ModuleCommandResult(true, id, msg, if (hi) "hi-IN" else "en-IN", "Date checked")
        }

        return null
    }

    private fun containsAny(text: String, vararg keywords: String): Boolean =
        keywords.any { text.contains(it) }
}
