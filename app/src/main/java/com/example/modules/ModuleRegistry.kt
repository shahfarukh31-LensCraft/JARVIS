package com.example.modules

import android.content.Context
import com.example.data.LanguageMode
import com.example.voice.WakeWordDetector

class BilingualVoiceModule : JarvisModule {
    override val id = "bilingual_voice"
    override val name = "Bilingual Voice Engine"
    override val description = "Handles wake word 'JARVIS' matching, Hindi/English SpeechRecognizer routing, and natural TextToSpeech replies."
    override val version = "1.4.0"
    override val category = "Voice"
    override val sampleCommandsEn = listOf(
        "JARVIS, who are you?",
        "Switch to Hindi",
        "Answer in English"
    )
    override val sampleCommandsHi = listOf(
        "जार्विस, आज का मौसम कैसा है?",
        "हिंदी में बात करो"
    )
    override val requiresExtraPermissionNote =
        "Requires RECORD_AUDIO permission. For ultra-low-power screen-off DSP wake word detection, plug an offline engine (e.g., Porcupine / openWakeWord) into WakeWordEngine."

    override suspend fun tryHandle(commandContext: ModuleCommandContext): ModuleCommandResult? {
        return null // Handled via VoiceEngine and Gemini system prompt
    }
}

class ModuleRegistry {
    val appLauncherModule = AppLauncherModule()
    val deviceSettingsModule = DeviceSettingsModule()
    val bilingualVoiceModule = BilingualVoiceModule()
    val systemDiagnosticsModule = SystemDiagnosticsModule()
    val navigationModule = NavigationModule()
    val extrasModule = ExtrasModule()

    val allModules: List<JarvisModule> = listOf(
        appLauncherModule,
        deviceSettingsModule,
        bilingualVoiceModule,
        systemDiagnosticsModule,
        navigationModule,
        extrasModule
    )

    suspend fun routeCommand(
        context: Context,
        rawCommand: String,
        preferredName: String,
        languageMode: LanguageMode,
        enabledModuleIds: Set<String>
    ): ModuleCommandResult? {
        val normalized = rawCommand.trim().lowercase()
        if (normalized.isBlank()) return null

        val isHindi = when (languageMode) {
            LanguageMode.HINDI -> true
            LanguageMode.ENGLISH -> false
            LanguageMode.AUTO -> WakeWordDetector.looksHindiOrHinglish(rawCommand)
        }

        val cmdContext = ModuleCommandContext(
            context = context,
            rawCommand = rawCommand.trim(),
            normalizedCommand = normalized,
            preferredName = preferredName,
            languageMode = languageMode,
            isHindi = isHindi
        )

        for (module in allModules) {
            if (!enabledModuleIds.contains(module.id)) continue
            val result = module.tryHandle(cmdContext)
            if (result != null && result.handled) {
                return result
            }
        }
        return null
    }
}

