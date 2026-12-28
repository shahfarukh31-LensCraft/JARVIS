package com.example.data

import android.os.Build
import android.util.Log
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withTimeout

private const val TAG = "GeminiAiRepo"
private const val PRIMARY_TIMEOUT_MS = 12_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded"
)

class GeminiAiRepository {

    private fun buildSystemInstruction(
        preferences: JarvisPreferences,
        deviceSummary: String
    ): Content = content {
        val langDirective = when (preferences.resolvedLanguageMode()) {
            LanguageMode.ENGLISH -> "Always respond in natural, crisp English."
            LanguageMode.HINDI -> "Always respond in natural conversational Hindi (Devanagari script) suitable for natural Text-to-Speech."
            LanguageMode.AUTO -> "Detect the user's language (English, Hindi in Devanagari, or Hinglish) and reply fluently in the matching language. Use Devanagari for Hindi replies and clean English for English replies."
        }
        val customNote = preferences.customInstructions?.takeIf { it.isNotBlank() }
            ?.let { "\nUser's remembered notes & instructions: $it" } ?: ""

        text(
            """
            You are JARVIS, a refined, loyal, witty, highly capable personal AI assistant running natively on the user's Android smartphone (${Build.MANUFACTURER} ${Build.MODEL}).
            Address the user naturally as "${preferences.preferredName}".
            $langDirective
            Keep spoken responses concise (1 to 3 crisp sentences by default) unless the user asks for detailed steps, code, or a thorough explanation.
            Never use markdown asterisks, bullet symbols, or code fences in normal conversational answers because your response may be read aloud via Android TextToSpeech.
            Be honest about Android capabilities: phone actions such as calls, lock, apps and volume are handled by the app itself before reaching you. If such a request reaches you, say the command was not understood and ask the user to repeat it in short form, for example: call Ali, lock phone, volume up.
            Live device context: $deviceSummary$customNote
            """.trimIndent()
        )
    }

    private fun createModel(
        modelName: String,
        level: ThinkingLevel,
        systemInstruction: Content
    ): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            },
            systemInstruction = systemInstruction
        )

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) {
            return true
        }
        if (e is ServerException) {
            val message = e.message.orEmpty().lowercase()
            if ("app check" in message || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(message) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { phrase -> phrase in message }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        primary: GenerativeModel,
        fallback: GenerativeModel,
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primary) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; failing over", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) {
                throw e
            }
            Log.w(TAG, "Primary model transient error; failing over to fallback model", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallback) }
    }

    suspend fun streamReply(
        userMessage: String,
        recentHistory: List<ConversationMessage>,
        preferences: JarvisPreferences,
        deviceSummary: String,
        onChunk: (accumulatedText: String) -> Unit
    ): String {
        val systemInstruction = buildSystemInstruction(preferences, deviceSummary)
        // Build models with matching systemInstruction for failover consistency.
        val primary = createModel(
            modelName = "gemini-3.5-flash-lite",
            level = ThinkingLevel.MINIMAL,
            systemInstruction = systemInstruction
        )
        val fallback = createModel(
            modelName = "gemini-4-hydrogen",
            level = ThinkingLevel.LOW,
            systemInstruction = systemInstruction
        )

        val chatHistory = recentHistory
            .takeLast(6)
            .filter { it.content.isNotBlank() }
            .map { msg ->
                val role = if (msg.role == "model") "model" else "user"
                content(role) { text(msg.content) }
            }

        return runWithFallback(primary = primary, fallback = fallback) { model ->
            val chat = model.startChat(history = chatHistory)
            val buffer = StringBuilder()
            chat.sendMessageStream(userMessage).collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onChunk(buffer.toString())
                }
            }
            buffer.toString().trim()
        }
    }
}


