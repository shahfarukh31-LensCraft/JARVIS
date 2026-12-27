package com.example.modules

import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build

class AppLauncherModule : JarvisModule {
    override val id = "app_launcher"
    override val name = "App Launcher"
    override val description = "Launches installed Android apps on your Galaxy S23 by English or Hindi voice commands."
    override val version = "1.2.0"
    override val category = "Actions"
    override val sampleCommandsEn = listOf(
        "Open YouTube",
        "Launch WhatsApp",
        "Start Camera",
        "Open Spotify"
    )
    override val sampleCommandsHi = listOf(
        "यूट्यूब खोलो",
        "व्हाट्सएप ओपन करो",
        "कैमरा चालू करो"
    )
    override val requiresExtraPermissionNote =
        "Uses compliant <queries> launcher visibility — no QUERY_ALL_PACKAGES needed. On lock screen, Android requires unlocking before opening protected apps."

    private val openPrefixesEn = listOf("open ", "launch ", "start ", "run ")
    private val openSuffixesHi = listOf(" खोलो", " खोल दो", " ओपन करो", " चालू करो", " चलाओ", " kholo", " open karo", " chalu karo", " chalao")

    private val hindiAppAliases = mapOf(
        "यूट्यूब" to "youtube",
        "व्हाट्सएप" to "whatsapp",
        "वॉट्सऐप" to "whatsapp",
        "इंस्टाग्राम" to "instagram",
        "कैमरा" to "camera",
        "क्रोम" to "chrome",
        "मैप्स" to "maps",
        "स्पॉटिफाई" to "spotify",
        "कैलकुलेटर" to "calculator",
        "गैलरी" to "gallery",
        "सेटिंग्स" to "settings",
        "फ़ोन" to "phone",
        "फोन" to "phone",
        "मैसेज" to "messages",
        "जीमेल" to "gmail",
        "टेलीग्राम" to "telegram",
        "क्लॉक" to "clock",
        "घड़ी" to "clock",
        "कैलेंडर" to "calendar"
    )

    override suspend fun tryHandle(commandContext: ModuleCommandContext): ModuleCommandResult? {
        val rawLower = commandContext.normalizedCommand
        val appQuery = extractAppQuery(rawLower) ?: return null
        if (appQuery.length < 2) return null

        // Avoid intercepting settings/hardware nouns owned by DeviceSettingsModule.
        val reservedSettings = setOf(
            "flashlight", "torch", "flash", "wifi", "wi-fi", "bluetooth",
            "hotspot", "airplane mode", "flight mode", "volume", "brightness",
            "dnd", "do not disturb", "टॉर्च", "फ्लैशलाइट", "वाईफाई", "ब्लूटूथ"
        )
        if (reservedSettings.any { appQuery == it || appQuery.startsWith("$it ") }) {
            return null
        }

        val resolvedQuery = hindiAppAliases.entries.firstOrNull { appQuery.contains(it.key) }?.value
            ?: appQuery.trim()

        val match = findLaunchableApp(commandContext.context, resolvedQuery)
        return if (match != null) {
            val (label, launchIntent) = match
            launchIntent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            try {
                commandContext.context.startActivity(launchIntent)
                val msg = if (commandContext.isHindi) {
                    "$label खोल रहा हूँ, ${commandContext.preferredName}."
                } else {
                    "Opening $label now, ${commandContext.preferredName}."
                }
                ModuleCommandResult(
                    handled = true,
                    moduleId = id,
                    responseText = msg,
                    languageCode = if (commandContext.isHindi) "hi-IN" else "en-IN",
                    actionTaken = "Launched $label"
                )
            } catch (e: Exception) {
                val msg = if (commandContext.isHindi) {
                    "$label खोलने में समस्या आई। कृपया स्क्रीन अनलॉक करके पुनः प्रयास करें।"
                } else {
                    "Could not launch $label. If the phone is locked, please unlock it first."
                }
                ModuleCommandResult(
                    handled = true,
                    moduleId = id,
                    responseText = msg,
                    languageCode = if (commandContext.isHindi) "hi-IN" else "en-IN",
                    actionTaken = "Launch failed"
                )
            }
        } else {
            val msg = if (commandContext.isHindi) {
                "मुझे '$appQuery' ऐप इस डिवाइस पर नहीं मिला, ${commandContext.preferredName}."
            } else {
                "I could not find an installed app matching '$resolvedQuery', ${commandContext.preferredName}."
            }
            ModuleCommandResult(
                handled = true,
                moduleId = id,
                responseText = msg,
                languageCode = if (commandContext.isHindi) "hi-IN" else "en-IN",
                actionTaken = "App not found"
            )
        }
    }

    private fun extractAppQuery(normalized: String): String? {
        for (prefix in openPrefixesEn) {
            if (normalized.startsWith(prefix)) {
                return normalized.removePrefix(prefix).removeSuffix(" app").trim()
            }
        }
        for (suffix in openSuffixesHi) {
            if (normalized.endsWith(suffix)) {
                return normalized.removeSuffix(suffix).removeSuffix(" ऐप").trim()
            }
        }
        return null
    }

    private fun findLaunchableApp(context: Context, query: String): Pair<String, Intent>? {
        val pm = context.packageManager
        val mainIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_LAUNCHER)
        }
        val resolveInfos = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            pm.queryIntentActivities(mainIntent, PackageManager.ResolveInfoFlags.of(0L))
        } else {
            @Suppress("DEPRECATION")
            pm.queryIntentActivities(mainIntent, 0)
        }

        val candidates = resolveInfos.mapNotNull { info ->
            val pkg = info.activityInfo.packageName
            val label = info.loadLabel(pm)?.toString().orEmpty()
            if (label.isBlank() || pkg == context.packageName) return@mapNotNull null
            Triple(label, pkg, label.lowercase())
        }

        val exact = candidates.firstOrNull { it.third == query }
            ?: candidates.firstOrNull { it.third.startsWith(query) }
            ?: candidates.firstOrNull { it.third.contains(query) }
            ?: candidates.firstOrNull { it.second.lowercase().contains(query) }

        return exact?.let { (label, pkg, _) ->
            pm.getLaunchIntentForPackage(pkg)?.let { intent -> label to intent }
        }
    }
}
