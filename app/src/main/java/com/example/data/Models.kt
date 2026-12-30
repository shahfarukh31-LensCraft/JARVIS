package com.example.data

import androidx.annotation.Keep
import com.google.firebase.Timestamp
import com.google.firebase.firestore.DocumentId
import com.google.firebase.firestore.IgnoreExtraProperties
import com.google.firebase.firestore.ServerTimestamp

enum class LanguageMode(val label: String, val shortLabel: String, val bcp47: String) {
    AUTO("Bilingual Auto (EN / हिंदी)", "AUTO", "en-IN"),
    ENGLISH("English (India / Global)", "EN", "en-IN"),
    HINDI("हिंदी (Hindi)", "HI", "hi-IN");

    companion object {
        fun fromRaw(raw: String?): LanguageMode =
            entries.firstOrNull { it.name == raw } ?: AUTO
    }
}

val DEFAULT_ENABLED_MODULES = listOf(
    "app_launcher",
    "device_settings",
    "bilingual_voice",
    "system_diagnostics",
    "navigation",
    "extras"
)

@Keep
@IgnoreExtraProperties
data class ConversationMessage(
    @DocumentId val id: String = "",
    val userId: String = "",
    val role: String = "user",
    val content: String = "",
    val languageCode: String = "en-IN",
    val handledByModule: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
)

@Keep
@IgnoreExtraProperties
data class JarvisPreferences(
    @DocumentId val id: String = "",
    val userId: String = "",
    val preferredName: String = "Sir",
    val languageMode: String = LanguageMode.AUTO.name,
    val wakeWordEnabled: Boolean = true,
    val backgroundServiceEnabled: Boolean = false,
    val lockScreenEnabled: Boolean = true,
    val autoSpeakResponses: Boolean = true,
    val speechRate: Double = 1.0,
    val speechPitch: Double = 0.95,
    val selectedVoiceName: String? = null,
    val enabledModules: List<String> = DEFAULT_ENABLED_MODULES,
    val customInstructions: String? = null,
    @ServerTimestamp val createdAt: Timestamp? = null,
    @ServerTimestamp val updatedAt: Timestamp? = null
) {
    fun resolvedLanguageMode(): LanguageMode = LanguageMode.fromRaw(languageMode)
}

enum class AssistantStatus {
    STANDBY,
    WAKE_ARMED,
    LISTENING,
    THINKING,
    SPEAKING
}

sealed interface AiStreamState {
    data object Idle : AiStreamState
    data object Loading : AiStreamState
    data class Streaming(val text: String) : AiStreamState
    data class Error(val message: String) : AiStreamState
}

sealed interface DataUiState<out T> {
    data object Loading : DataUiState<Nothing>
    data class Success<T>(val data: T) : DataUiState<T>
    data class Error(val message: String) : DataUiState<Nothing>
}

