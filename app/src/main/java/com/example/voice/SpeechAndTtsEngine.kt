package com.example.voice

import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import android.speech.tts.Voice
import android.util.Log
import com.example.data.LanguageMode
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.util.Locale
import java.util.UUID

private const val TAG = "JarvisVoice"

data class VoiceOption(
    val name: String,
    val label: String,
    val localeTag: String,
    val quality: Int
)

class JarvisVoiceEngine(
    private val context: Context,
    private val onWakeDetected: (trailingCommand: String) -> Unit,
    private val onCommandResult: (transcript: String) -> Unit,
    private val onError: (message: String) -> Unit,
    private val onSpeakingStateChanged: (isSpeaking: Boolean) -> Unit
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val audioManager = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager

    private var speechRecognizer: SpeechRecognizer? = null
    private var tts: TextToSpeech? = null
    private var ttsReady = false
    private var audioFocusRequest: AudioFocusRequest? = null

    private var continuousWakeMode = false
    private var isAwaitingDirectCommand = false
    private var isCurrentlySpeaking = false
    private var currentLanguageMode: LanguageMode = LanguageMode.AUTO
    private var preferredRate = 1.0f
    private var preferredPitch = 0.95f
    private var preferredVoiceName: String? = null
    private var isReleased = false

    private val _rmsDb = MutableStateFlow(0f)
    val rmsDb: StateFlow<Float> = _rmsDb.asStateFlow()

    private val _partialText = MutableStateFlow("")
    val partialText: StateFlow<String> = _partialText.asStateFlow()

    private val _isListening = MutableStateFlow(false)
    val isListening: StateFlow<Boolean> = _isListening.asStateFlow()

    private val _availableVoices = MutableStateFlow<List<VoiceOption>>(emptyList())
    val availableVoices: StateFlow<List<VoiceOption>> = _availableVoices.asStateFlow()

    private val _ttsInitialized = MutableStateFlow(false)
    val ttsInitialized: StateFlow<Boolean> = _ttsInitialized.asStateFlow()

    init {
        initTts()
    }

    private fun initTts() {
        try {
            tts = TextToSpeech(context.applicationContext) { status ->
                if (status == TextToSpeech.SUCCESS) {
                    ttsReady = true
                    _ttsInitialized.value = true
                    refreshAvailableVoices()
                    tts?.setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                        override fun onStart(utteranceId: String?) {
                            isCurrentlySpeaking = true
                            mainHandler.post { onSpeakingStateChanged(true) }
                        }

                        override fun onDone(utteranceId: String?) {
                            finishSpeaking()
                        }

                        @Deprecated("Deprecated in Java")
                        override fun onError(utteranceId: String?) {
                            finishSpeaking()
                        }

                        override fun onError(utteranceId: String?, errorCode: Int) {
                            finishSpeaking()
                        }
                    })
                } else {
                    Log.w(TAG, "TTS initialization returned status=$status")
                }
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to initialize TextToSpeech", e)
        }
    }

    private fun finishSpeaking() {
        isCurrentlySpeaking = false
        abandonAudioFocus()
        mainHandler.post {
            onSpeakingStateChanged(false)
            if (continuousWakeMode && !isReleased) {
                scheduleRestartListening(450L)
            }
        }
    }

    fun updateVoicePreferences(
        languageMode: LanguageMode,
        rate: Float,
        pitch: Float,
        voiceName: String?
    ) {
        currentLanguageMode = languageMode
        preferredRate = rate.coerceIn(0.5f, 2.0f)
        preferredPitch = pitch.coerceIn(0.5f, 2.0f)
        preferredVoiceName = voiceName
    }

    private fun refreshAvailableVoices() {
        val voices = try {
            tts?.voices.orEmpty()
        } catch (_: Exception) {
            emptySet()
        }
        val filtered = voices
            .filter { v ->
                val lang = v.locale.language
                lang == "en" || lang == "hi"
            }
            .sortedWith(compareByDescending<Voice> { it.quality }.thenBy { it.locale.toLanguageTag() })
            .take(18)
            .map { v ->
                val netLabel = if (v.isNetworkConnectionRequired) "Neural/Online" else "Offline"
                VoiceOption(
                    name = v.name,
                    label = "${v.locale.displayName} • $netLabel",
                    localeTag = v.locale.toLanguageTag(),
                    quality = v.quality
                )
            }
        _availableVoices.value = filtered
    }

    fun setContinuousWakeEnabled(enabled: Boolean) {
        // Wake word ab offline engine (service) sunta hai, SpeechRecognizer nahi.
        continuousWakeMode = false
        if (continuousWakeMode && !isCurrentlySpeaking && !isAwaitingDirectCommand) {
            startListeningInternal(directCommand = false)
        } else if (!isAwaitingDirectCommand) {
            stopListening()
        }
    }

    fun startDirectCommandCapture() {
        mainHandler.post {
            stopSpeaking()
            isAwaitingDirectCommand = true
            // Doosre (background) engine ka mic roko, warna dono takrate hain.
            engines.filter { it !== this }.forEach { it.pauseForOtherEngine() }
            onMicNeeded?.invoke()
            startListeningInternal(directCommand = true)
        }
    }

    private fun pauseForOtherEngine() {
        mainHandler.removeCallbacksAndMessages(null)
        isAwaitingDirectCommand = false
        _isListening.value = false
        try {
            speechRecognizer?.destroy()
        } catch (_: Exception) {
        }
        speechRecognizer = null
        if (continuousWakeMode) scheduleRestartListening(1500L)
    }

    private fun otherEngineBusy(): Boolean =
        engines.any { it !== this && (it.isAwaitingDirectCommand || it.isCurrentlySpeaking) }

    fun stopListening() {
        mainHandler.post {
            mainHandler.removeCallbacksAndMessages(null)
            isAwaitingDirectCommand = false
            _isListening.value = false
            _rmsDb.value = 0f
            try {
                speechRecognizer?.cancel()
            } catch (_: Exception) {
            }
        }
    }

    private fun scheduleRestartListening(delayMs: Long) {
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.postDelayed({
            if (!isReleased && continuousWakeMode && !isCurrentlySpeaking && !isAwaitingDirectCommand) {
                startListeningInternal(directCommand = false)
            }
        }, delayMs)
    }

    private fun ensureRecognizer(): SpeechRecognizer? {
        if (!SpeechRecognizer.isRecognitionAvailable(context)) {
            onError("Speech recognition service is unavailable on this device.")
            return null
        }
        if (speechRecognizer == null) {
            speechRecognizer = SpeechRecognizer.createSpeechRecognizer(context).apply {
                setRecognitionListener(recognitionListener)
            }
        }
        return speechRecognizer
    }

    private fun startListeningInternal(directCommand: Boolean) {
        mainHandler.post {
            if (isReleased || isCurrentlySpeaking) return@post
            if (!directCommand && otherEngineBusy()) {
                scheduleRestartListening(1000L)
                return@post
            }
            // Har baar naya recognizer, taaki purana session error 5 na de.
            mainHandler.removeCallbacksAndMessages(null)
            try {
                speechRecognizer?.destroy()
            } catch (_: Exception) {
            }
            speechRecognizer = null
            val recognizer = ensureRecognizer() ?: return@post
            _partialText.value = ""
            isAwaitingDirectCommand = directCommand

            val localeTag = when (currentLanguageMode) {
                LanguageMode.HINDI -> "hi-IN"
                LanguageMode.ENGLISH -> "en-IN"
                LanguageMode.AUTO -> "en-IN"
            }

            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE, localeTag)
                putExtra(RecognizerIntent.EXTRA_LANGUAGE_PREFERENCE, localeTag)
                putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
                putExtra(RecognizerIntent.EXTRA_MAX_RESULTS, 5)
                putExtra(RecognizerIntent.EXTRA_CALLING_PACKAGE, context.packageName)
            }

            // Mic free hone ke liye thoda ruk kar start karo.
            mainHandler.postDelayed({
                if (isReleased || isCurrentlySpeaking || speechRecognizer !== recognizer) return@postDelayed
                try {
                    recognizer.startListening(intent)
                    _isListening.value = true
                } catch (e: Exception) {
                    Log.e(TAG, "Error starting SpeechRecognizer", e)
                    _isListening.value = false
                    if (continuousWakeMode && !directCommand) {
                        scheduleRestartListening(1500L)
                    } else {
                        onError("Could not start microphone listening.")
                    }
                }
            }, 300L)
        }
    }

    init {
        engines.add(this)
    }

    companion object {
        // App aur background service ke engines, taaki mic ek hi use kare.
        private val engines = java.util.concurrent.CopyOnWriteArrayList<JarvisVoiceEngine>()

        // Offline wake word sunne wala isse jaanta hai ki mic kab chhodna hai.
        var onMicNeeded: (() -> Unit)? = null

        fun isMicBusy(): Boolean = engines.any {
            it.isAwaitingDirectCommand || it.isCurrentlySpeaking || it._isListening.value
        }
    }

    private val recognitionListener = object : RecognitionListener {
        override fun onReadyForSpeech(params: Bundle?) {
            _isListening.value = true
        }

        override fun onBeginningOfSpeech() = Unit

        override fun onRmsChanged(rmsdB: Float) {
            _rmsDb.value = ((rmsdB + 2f) / 12f).coerceIn(0f, 1f)
        }

        override fun onBufferReceived(buffer: ByteArray?) = Unit

        override fun onEndOfSpeech() {
            _rmsDb.value = 0f
        }

        override fun onError(error: Int) {
            _isListening.value = false
            _rmsDb.value = 0f
            val wasDirect = isAwaitingDirectCommand
            isAwaitingDirectCommand = false

            when (error) {
                SpeechRecognizer.ERROR_NO_MATCH,
                SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> {
                    if (wasDirect) {
                        onError("No speech detected. Tap the Arc Reactor to try again.")
                    }
                    if (continuousWakeMode) {
                        scheduleRestartListening(if (wasDirect) 1500L else 450L)
                    }
                }
                SpeechRecognizer.ERROR_RECOGNIZER_BUSY -> {
                    if (continuousWakeMode || wasDirect) {
                        scheduleRestartListening(900L)
                    }
                }
                SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> {
                    continuousWakeMode = false
                    onError("Microphone permission is required for voice commands.")
                }
                else -> {
                    if (continuousWakeMode && !wasDirect) {
                        scheduleRestartListening(1400L)
                    } else if (wasDirect) {
                        onError("Voice recognition error (code $error).")
                    }
                }
            }
        }

        override fun onResults(results: Bundle?) {
            _isListening.value = false
            _rmsDb.value = 0f
            val matches = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION).orEmpty()
            val primary = matches.firstOrNull().orEmpty().trim()
            val wasDirect = isAwaitingDirectCommand
            isAwaitingDirectCommand = false

            if (wasDirect) {
                if (primary.isNotBlank()) {
                    val wake = WakeWordDetector.match(primary)
                    val cleanCommand = if (wake.detected && wake.trailingCommand.isNotBlank()) {
                        wake.trailingCommand
                    } else {
                        primary
                    }
                    onCommandResult(cleanCommand)
                }
                return
            }

            // Passive continuous wake-word listening mode
            val matchedWake = matches.firstNotNullOfOrNull { candidate ->
                val result = WakeWordDetector.match(candidate)
                if (result.detected) result else null
            }
            if (matchedWake != null) {
                onWakeDetected(matchedWake.trailingCommand)
            } else if (continuousWakeMode && !isCurrentlySpeaking) {
                scheduleRestartListening(350L)
            }
        }

        override fun onPartialResults(partialResults: Bundle?) {
            val partial = partialResults
                ?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                ?.firstOrNull()
                .orEmpty()
            if (partial.isNotBlank()) {
                _partialText.value = partial
            }
        }

        override fun onEvent(eventType: Int, params: Bundle?) = Unit
    }

    fun speak(text: String, languageCode: String? = null) {
        if (!ttsReady || isReleased || text.isBlank()) return
        mainHandler.post {
            try {
                // Pause passive recognition so JARVIS never hears itself.
                speechRecognizer?.cancel()
                _isListening.value = false

                val engine = tts ?: return@post
                val cleanText = text
                    .replace(Regex("[*#`_]"), "")
                    .replace(Regex("\\s+"), " ")
                    .trim()

                val isHindi = languageCode == "hi-IN" || WakeWordDetector.isDevanagari(cleanText)
                val targetLocale = if (isHindi) Locale.forLanguageTag("hi-IN") else Locale.forLanguageTag("en-IN")
                engine.language = targetLocale
                engine.setSpeechRate(preferredRate)
                engine.setPitch(preferredPitch)

                val selectedVoice = if (!preferredVoiceName.isNullOrBlank()) {
                    engine.voices?.firstOrNull { it.name == preferredVoiceName }
                } else {
                    engine.voices
                        ?.filter { it.locale.language == targetLocale.language }
                        ?.maxByOrNull { it.quality }
                }
                if (selectedVoice != null && selectedVoice.locale.language == targetLocale.language) {
                    engine.voice = selectedVoice
                }

                requestAudioFocus()
                val utteranceId = UUID.randomUUID().toString()
                engine.speak(cleanText, TextToSpeech.QUEUE_FLUSH, null, utteranceId)
            } catch (e: Exception) {
                Log.e(TAG, "TTS speak failed", e)
                finishSpeaking()
            }
        }
    }

    fun stopSpeaking() {
        try {
            tts?.stop()
        } catch (_: Exception) {
        }
        isCurrentlySpeaking = false
        abandonAudioFocus()
        onSpeakingStateChanged(false)
    }

    private fun requestAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val req = AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN_TRANSIENT_MAY_DUCK)
                .setAudioAttributes(
                    AudioAttributes.Builder()
                        .setUsage(AudioAttributes.USAGE_ASSISTANT)
                        .setContentType(AudioAttributes.CONTENT_TYPE_SPEECH)
                        .build()
                )
                .build()
            audioFocusRequest = req
            audioManager.requestAudioFocus(req)
        }
    }

    private fun abandonAudioFocus() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            audioFocusRequest?.let { audioManager.abandonAudioFocusRequest(it) }
            audioFocusRequest = null
        }
    }

    fun release() {
        isReleased = true
        engines.remove(this)
        continuousWakeMode = false
        mainHandler.removeCallbacksAndMessages(null)
        mainHandler.post {
            try {
                speechRecognizer?.destroy()
                speechRecognizer = null
            } catch (_: Exception) {
            }
            try {
                tts?.stop()
                tts?.shutdown()
                tts = null
            } catch (_: Exception) {
            }
            abandonAudioFocus()
        }
    }
}

