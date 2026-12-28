package com.example

import android.app.Application
import android.content.Context
import android.util.Log
import androidx.lifecycle.ViewModel
import androidx.lifecycle.viewModelScope
import com.example.data.AiStreamState
import com.example.data.AssistantStatus
import com.example.data.ConversationMessage
import com.example.data.DataUiState
import com.example.data.GeminiAiRepository
import com.example.data.JarvisFirestoreRepository
import com.example.data.JarvisPreferences
import com.example.data.LanguageMode
import com.example.modules.DeviceTelemetry
import com.example.modules.JarvisModule
import com.example.modules.ModuleRegistry
import com.example.service.JarvisForegroundService
import com.example.service.JarvisServiceBridge
import com.example.voice.JarvisVoiceEngine
import com.example.voice.VoiceOption
import com.example.voice.WakeWordDetector
import com.google.firebase.firestore.FirebaseFirestoreException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.catch
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

private const val TAG = "JarvisViewModel"

class JarvisViewModel(
    private val appContext: Context,
    private val firestoreRepository: JarvisFirestoreRepository,
    private val geminiRepository: GeminiAiRepository,
    val moduleRegistry: ModuleRegistry
) : ViewModel() {

    val messagesState: StateFlow<DataUiState<List<ConversationMessage>>> =
        firestoreRepository.observeMessages()
            .map<List<ConversationMessage>, DataUiState<List<ConversationMessage>>> { DataUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                emit(DataUiState.Error(rootError.message ?: "Failed to sync conversation history."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = DataUiState.Loading
            )

    val preferencesState: StateFlow<DataUiState<JarvisPreferences>> =
        firestoreRepository.observePreferences()
            .map<JarvisPreferences, DataUiState<JarvisPreferences>> { DataUiState.Success(it) }
            .catch { error ->
                val firestoreError = generateSequence(error) { it.cause }
                    .filterIsInstance<FirebaseFirestoreException>()
                    .firstOrNull()
                if (firestoreError == null && error is CancellationException) throw error
                val rootError = firestoreError ?: error
                emit(DataUiState.Error(rootError.message ?: "Failed to load preferences."))
            }
            .stateIn(
                scope = viewModelScope,
                started = SharingStarted.WhileSubscribed(5000L),
                initialValue = DataUiState.Loading
            )

    private val _aiStreamState = MutableStateFlow<AiStreamState>(AiStreamState.Idle)
    val aiStreamState: StateFlow<AiStreamState> = _aiStreamState.asStateFlow()

    private val _assistantStatus = MutableStateFlow(AssistantStatus.STANDBY)
    val assistantStatus: StateFlow<AssistantStatus> = _assistantStatus.asStateFlow()

    private val _statusBanner = MutableStateFlow<String?>(null)
    val statusBanner: StateFlow<String?> = _statusBanner.asStateFlow()

    private val _lastModuleAction = MutableStateFlow<String?>(null)
    val lastModuleAction: StateFlow<String?> = _lastModuleAction.asStateFlow()

    private val _telemetry = MutableStateFlow(
        moduleRegistry.systemDiagnosticsModule.readTelemetry(appContext)
    )
    val telemetry: StateFlow<DeviceTelemetry> = _telemetry.asStateFlow()

    private val _hasMicPermission = MutableStateFlow(false)
    val hasMicPermission: StateFlow<Boolean> = _hasMicPermission.asStateFlow()

    private val _updateStatus = MutableStateFlow("Core v${BuildConfig.VERSION_NAME} • Modular Manifest Ready")
    val updateStatus: StateFlow<String> = _updateStatus.asStateFlow()

    val isForegroundServiceRunning: StateFlow<Boolean> = JarvisServiceBridge.isRunning

    val voiceEngine = JarvisVoiceEngine(
        context = appContext,
        onWakeDetected = { trailingCommand ->
            handleWakeDetected(trailingCommand)
        },
        onCommandResult = { transcript ->
            submitCommand(transcript)
        },
        onError = { msg ->
            _statusBanner.value = msg
            refreshIdleStatus()
        },
        onSpeakingStateChanged = { speaking ->
            if (speaking) {
                _assistantStatus.value = AssistantStatus.SPEAKING
            } else if (_assistantStatus.value == AssistantStatus.SPEAKING) {
                refreshIdleStatus()
            }
        }
    )

    val rmsDb: StateFlow<Float> = voiceEngine.rmsDb
    val partialTranscript: StateFlow<String> = voiceEngine.partialText
    val availableVoices: StateFlow<List<VoiceOption>> = voiceEngine.availableVoices
    val ttsReady: StateFlow<Boolean> = voiceEngine.ttsInitialized

    val modules: List<JarvisModule> = moduleRegistry.allModules

    init {
        viewModelScope.launch {
            preferencesState.collect { state ->
                if (state is DataUiState.Success) {
                    val prefs = state.data
                    voiceEngine.updateVoicePreferences(
                        languageMode = prefs.resolvedLanguageMode(),
                        rate = prefs.speechRate.toFloat(),
                        pitch = prefs.speechPitch.toFloat(),
                        voiceName = prefs.selectedVoiceName
                    )
                    if (_hasMicPermission.value && !JarvisServiceBridge.isRunning.value) {
                        voiceEngine.setContinuousWakeEnabled(prefs.wakeWordEnabled)
                    }
                    refreshIdleStatus()
                }
            }
        }

        viewModelScope.launch {
            JarvisServiceBridge.pendingCommand.collect { cmd ->
                if (cmd != null) {
                    val consumed = JarvisServiceBridge.consumePendingCommand().orEmpty()
                    if (consumed.isNotBlank()) {
                        submitCommand(consumed)
                    } else if (_hasMicPermission.value) {
                        activateDirectListening()
                    }
                }
            }
        }
    }

    fun currentPreferences(): JarvisPreferences =
        (preferencesState.value as? DataUiState.Success)?.data ?: JarvisPreferences()

    fun currentMessages(): List<ConversationMessage> =
        (messagesState.value as? DataUiState.Success)?.data ?: emptyList()

    fun setMicPermissionGranted(granted: Boolean) {
        _hasMicPermission.value = granted
        if (granted) {
            val prefs = currentPreferences()
            if (prefs.wakeWordEnabled && !JarvisServiceBridge.isRunning.value) {
                voiceEngine.setContinuousWakeEnabled(true)
            }
        } else {
            voiceEngine.setContinuousWakeEnabled(false)
        }
        refreshIdleStatus()
    }

    fun refreshTelemetry() {
        _telemetry.value = moduleRegistry.systemDiagnosticsModule.readTelemetry(appContext)
    }

    private fun refreshIdleStatus() {
        val prefs = currentPreferences()
        _assistantStatus.value = if (prefs.wakeWordEnabled && (_hasMicPermission.value || JarvisServiceBridge.isRunning.value)) {
            AssistantStatus.WAKE_ARMED
        } else {
            AssistantStatus.STANDBY
        }
    }

    private fun handleWakeDetected(trailingCommand: String) {
        val prefs = currentPreferences()
        _statusBanner.value = "Wake word \"JARVIS\" detected"
        if (trailingCommand.isNotBlank()) {
            submitCommand(trailingCommand)
        } else {
            val greeting = if (prefs.resolvedLanguageMode() == LanguageMode.HINDI) {
                "जी ${prefs.preferredName}, मैं सुन रहा हूँ।"
            } else {
                "Yes ${prefs.preferredName}, I am listening."
            }
            voiceEngine.speak(greeting, prefs.resolvedLanguageMode().bcp47)
            _assistantStatus.value = AssistantStatus.LISTENING
            viewModelScope.launch {
                kotlinx.coroutines.delay(1300L)
                voiceEngine.startDirectCommandCapture()
            }
        }
    }

    fun activateDirectListening() {
        if (!_hasMicPermission.value) {
            _statusBanner.value = "Grant Microphone permission first to speak to JARVIS."
            return
        }
        _statusBanner.value = null
        _aiStreamState.value = AiStreamState.Idle
        _assistantStatus.value = AssistantStatus.LISTENING
        voiceEngine.startDirectCommandCapture()
    }

    fun stopVoiceOrSpeech() {
        voiceEngine.stopSpeaking()
        voiceEngine.stopListening()
        refreshIdleStatus()
    }

    fun dismissBanner() {
        _statusBanner.value = null
    }

    fun clearAiError() {
        if (_aiStreamState.value is AiStreamState.Error) {
            _aiStreamState.value = AiStreamState.Idle
        }
    }

    fun toggleFlashlightQuick(enable: Boolean) {
        val prefs = currentPreferences()
        val res = moduleRegistry.deviceSettingsModule.toggleFlashlight(
            context = appContext,
            enable = enable,
            isHindi = prefs.resolvedLanguageMode() == LanguageMode.HINDI,
            preferredName = prefs.preferredName
        )
        _lastModuleAction.value = res.actionTaken
        _statusBanner.value = res.responseText
        if (prefs.autoSpeakResponses) {
            voiceEngine.speak(res.responseText, res.languageCode)
        }
    }

    fun submitCommand(rawInput: String) {
        val command = rawInput.trim()
        if (command.isBlank()) return

        val prefs = currentPreferences()
        val wakeStripped = WakeWordDetector.match(command)
        val effectiveCommand = if (wakeStripped.detected && wakeStripped.trailingCommand.isNotBlank()) {
            wakeStripped.trailingCommand
        } else {
            command
        }

        val isHindi = when (prefs.resolvedLanguageMode()) {
            LanguageMode.HINDI -> true
            LanguageMode.ENGLISH -> false
            LanguageMode.AUTO -> WakeWordDetector.looksHindiOrHinglish(effectiveCommand)
        }
        val langCode = if (isHindi) "hi-IN" else "en-IN"

        if (JarvisAccessibilityService.instance != null) {
            var spoke = false
            val say: (String) -> Unit = { reply ->
                spoke = true
                _statusBanner.value = reply
                voiceEngine.speak(reply, "hi-IN")
            }
            val handled = try {
                JarvisCommands.handle(effectiveCommand, say)
            } catch (e: Exception) {
                Log.e(TAG, "Local command failed", e)
                say("Ye command nahi chala. Permissions check kijiye")
                true
            }
            if (handled) {
                _aiStreamState.value = AiStreamState.Idle
                if (!spoke) refreshIdleStatus()
                return
            }
        }

        viewModelScope.launch {
            _assistantStatus.value = AssistantStatus.THINKING
            _aiStreamState.value = AiStreamState.Loading
            _statusBanner.value = null

            // 1. Check modular local command plugins first for instant execution.
            val moduleResult = moduleRegistry.routeCommand(
                context = appContext,
                rawCommand = effectiveCommand,
                preferredName = prefs.preferredName,
                languageMode = prefs.resolvedLanguageMode(),
                enabledModuleIds = prefs.enabledModules.toSet()
            )

            // Save user message to Firestore
            val saveUserRes = firestoreRepository.addMessage(
                role = "user",
                content = effectiveCommand,
                languageCode = langCode,
                handledByModule = moduleResult?.moduleId
            )
            if (saveUserRes.isFailure) {
                Log.w(TAG, "User message write failed: ${saveUserRes.exceptionOrNull()?.message}")
            }

            if (moduleResult != null && moduleResult.handled) {
                _lastModuleAction.value = moduleResult.actionTaken
                _aiStreamState.value = AiStreamState.Streaming(moduleResult.responseText)
                firestoreRepository.addMessage(
                    role = "model",
                    content = moduleResult.responseText,
                    languageCode = moduleResult.languageCode,
                    handledByModule = moduleResult.moduleId
                )
                if (prefs.autoSpeakResponses) {
                    voiceEngine.speak(moduleResult.responseText, moduleResult.languageCode)
                } else {
                    refreshIdleStatus()
                }
                refreshTelemetry()
                return@launch
            }

            // 2. Otherwise stream intelligent response via Firebase AI Logic (Gemini).
            try {
                refreshTelemetry()
                val t = _telemetry.value
                val deviceSummary = "${t.deviceModel}, Battery ${t.batteryPercent}% (${if (t.isCharging) "charging" else "discharging"}), RAM ${t.ramUsedPercent}%, Free Storage ${String.format("%.1f", t.freeStorageGb)} GB, Network ${t.networkLabel}."
                val recent = currentMessages()

                val reply = geminiRepository.streamReply(
                    userMessage = effectiveCommand,
                    recentHistory = recent,
                    preferences = prefs,
                    deviceSummary = deviceSummary,
                    onChunk = { accumulated ->
                        _aiStreamState.value = AiStreamState.Streaming(accumulated)
                    }
                )

                if (reply.isNotBlank()) {
                    _lastModuleAction.value = "Gemini AI"
                    val replyLang = if (WakeWordDetector.isDevanagari(reply)) "hi-IN" else langCode
                    firestoreRepository.addMessage(
                        role = "model",
                        content = reply,
                        languageCode = replyLang,
                        handledByModule = "gemini_ai"
                    )
                    if (prefs.autoSpeakResponses) {
                        voiceEngine.speak(reply, replyLang)
                    } else {
                        refreshIdleStatus()
                    }
                } else {
                    _aiStreamState.value = AiStreamState.Error("JARVIS received an empty response.")
                    refreshIdleStatus()
                }
            } catch (e: TimeoutCancellationException) {
                Log.e(TAG, "Gemini request timed out", e)
                _aiStreamState.value = AiStreamState.Error("Request timed out after failover. Please try again.")
                refreshIdleStatus()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.e(TAG, "Gemini AI call failed", e)
                _aiStreamState.value = AiStreamState.Error(
                    e.localizedMessage ?: "Gemini AI connection failed. Check network or App Check status."
                )
                refreshIdleStatus()
            }
        }
    }

    fun replayMessage(message: ConversationMessage) {
        voiceEngine.speak(message.content, message.languageCode)
    }

    fun deleteMessage(messageId: String) {
        viewModelScope.launch {
            val res = firestoreRepository.deleteMessage(messageId)
            if (res.isFailure) {
                _statusBanner.value = "Failed to delete message."
            }
        }
    }

    fun clearHistory() {
        val ids = currentMessages().map { it.id }.filter { it.isNotBlank() }
        if (ids.isEmpty()) return
        viewModelScope.launch {
            val res = firestoreRepository.clearAllMessages(ids)
            if (res.isSuccess) {
                _aiStreamState.value = AiStreamState.Idle
                _statusBanner.value = "Conversation memory cleared."
            } else {
                _statusBanner.value = "Could not clear conversation memory."
            }
        }
    }

    fun updatePreferences(transform: (JarvisPreferences) -> JarvisPreferences) {
        val updated = transform(currentPreferences())
        viewModelScope.launch {
            val res = firestoreRepository.savePreferences(updated)
            if (res.isFailure) {
                _statusBanner.value = "Could not save preferences: ${res.exceptionOrNull()?.message}"
            } else {
                voiceEngine.updateVoicePreferences(
                    languageMode = updated.resolvedLanguageMode(),
                    rate = updated.speechRate.toFloat(),
                    pitch = updated.speechPitch.toFloat(),
                    voiceName = updated.selectedVoiceName
                )
            }
        }
    }

    fun toggleModule(moduleId: String, enabled: Boolean) {
        updatePreferences { prefs ->
            val next = prefs.enabledModules.toMutableSet()
            if (enabled) next.add(moduleId) else next.remove(moduleId)
            prefs.copy(enabledModules = next.toList())
        }
    }

    fun setBackgroundService(enabled: Boolean) {
        val prefs = currentPreferences()
        if (enabled) {
            if (!_hasMicPermission.value) {
                _statusBanner.value = "Grant Microphone permission before starting background wake word service."
                return
            }
            voiceEngine.setContinuousWakeEnabled(false)
            JarvisForegroundService.start(appContext, prefs.resolvedLanguageMode())
            updatePreferences { it.copy(backgroundServiceEnabled = true, wakeWordEnabled = true) }
            _statusBanner.value = "Background wake word service started."
        } else {
            JarvisForegroundService.stop(appContext)
            updatePreferences { it.copy(backgroundServiceEnabled = false) }
            if (prefs.wakeWordEnabled && _hasMicPermission.value) {
                voiceEngine.setContinuousWakeEnabled(true)
            }
            _statusBanner.value = "Background service stopped."
        }
    }

    fun checkForUpdates() {
        val activeCount = currentPreferences().enabledModules.size
        _updateStatus.value = "v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE}) • $activeCount/${modules.size} modules active • Up to date"
    }

    override fun onCleared() {
        voiceEngine.release()
        super.onCleared()
    }
}
