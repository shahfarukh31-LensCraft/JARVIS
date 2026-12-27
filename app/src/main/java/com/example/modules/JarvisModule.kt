package com.example.modules

import android.content.Context
import com.example.data.LanguageMode

data class ModuleCommandResult(
    val handled: Boolean,
    val moduleId: String,
    val responseText: String,
    val languageCode: String = "en-IN",
    val actionTaken: String? = null
)

data class ModuleCommandContext(
    val context: Context,
    val rawCommand: String,
    val normalizedCommand: String,
    val preferredName: String,
    val languageMode: LanguageMode,
    val isHindi: Boolean
)

/**
 * Modular capability contract for JARVIS.
 * Add new features by implementing this interface and registering the module in [ModuleRegistry].
 */
interface JarvisModule {
    val id: String
    val name: String
    val description: String
    val version: String
    val category: String
    val sampleCommandsEn: List<String>
    val sampleCommandsHi: List<String>
    val requiresExtraPermissionNote: String? get() = null

    suspend fun tryHandle(commandContext: ModuleCommandContext): ModuleCommandResult?
}
