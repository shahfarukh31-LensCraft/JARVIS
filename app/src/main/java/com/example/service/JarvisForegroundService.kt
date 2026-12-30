package com.example.service

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.Bundle
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import android.speech.tts.UtteranceProgressListener
import com.example.JarvisAccessibilityService
import com.example.JarvisCommands
import com.example.data.GeminiAiRepository
import com.example.data.JarvisPreferences
import com.example.modules.ModuleRegistry
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.util.Locale
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.provider.Settings
import android.widget.Toast
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationCompat
import com.example.MainActivity
import com.example.R
import com.example.data.LanguageMode
import com.example.voice.JarvisVoiceEngine
import org.json.JSONObject
import org.vosk.Model
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import org.vosk.android.SpeechService
import org.vosk.android.StorageService
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

private const val TAG = "JarvisFgService"
private const val CHANNEL_ID = "jarvis_wake_channel"
private const val NOTIFICATION_ID = 2301

object JarvisServiceBridge {
    private val _isRunning = MutableStateFlow(false)
    val isRunning: StateFlow<Boolean> = _isRunning.asStateFlow()

    private val _lastBackgroundWake = MutableStateFlow<String?>(null)
    val lastBackgroundWake: StateFlow<String?> = _lastBackgroundWake.asStateFlow()

    private val _pendingCommand = MutableStateFlow<String?>(null)
    val pendingCommand: StateFlow<String?> = _pendingCommand.asStateFlow()

    fun setRunning(running: Boolean) {
        _isRunning.value = running
    }

    fun emitWakeCommand(command: String) {
        _lastBackgroundWake.value = "JARVIS wake detected"
        _pendingCommand.value = command
    }

    fun consumePendingCommand(): String? {
        val value = _pendingCommand.value
        _pendingCommand.value = null
        return value
    }
}

class JarvisForegroundService : Service() {

    private var model: Model? = null
    private var modelLoading = false
    private var speechService: com.example.voice.ClapSpeechService? = null
    private var pausedUntil = 0L
    private var destroyed = false
    private var busy = false // Jarvis bol ya sun raha hai
    private var listenAfterSpeech = false
    private var speakingAnswer = false // bolte waqt "Jarvis"/"stop" suno
    private var waitingYesNo = false
    private var chatting = false // jawab ke baad agla sawaal suno
    private val history = ArrayDeque<String>()
    private var lastChat = 0L
    private val batteryReceiver = object : android.content.BroadcastReceiver() {
        override fun onReceive(context: android.content.Context?, intent: Intent?) {
            if (busy || !on("on_battery")) return
            busy = true
            speak("सर, बैटरी कम है, चार्ज कर लीजिए", listenNext = false)
        }
    }
    private var retried = false
    private var quick = false // "Jarvis <command>" ek saans mein
    private val queue = ArrayDeque<String>()
    private val replies = mutableListOf<String>()
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var job: Job? = null
    private val quickTimeout = Runnable { askForCommand() }
    private var tts: TextToSpeech? = null
    private var commandRecognizer: SpeechRecognizer? = null
    private var languageMode = LanguageMode.AUTO
    private val busyTimeout = Runnable { finishCommand() }
    private val handler = Handler(Looper.getMainLooper())

    // Mic khaali ho to suno, Jarvis bol/sun raha ho to mic chhod do.
    private val micWatcher = object : Runnable {
        override fun run() {
            if ((busy && !speakingAnswer) || JarvisVoiceEngine.isMicBusy()) {
                stopWakeListening()
            } else if (speechService == null && SystemClock.elapsedRealtime() >= pausedUntil) {
                startWakeListening()
            }
            handler.postDelayed(this, 700L)
        }
    }

    private val wakeListener = object : RecognitionListener {
        // Partial result se turant pakdo, poora vaakya khatam hone ka intezaar nahi
        override fun onPartialResult(hypothesis: String?) = heardWake(hypothesis, "partial")

        override fun onResult(hypothesis: String?) = heardWake(hypothesis, "text")

        override fun onFinalResult(hypothesis: String?) = Unit

        override fun onError(exception: Exception?) {
            Log.w(TAG, "Wake word error", exception)
            stopWakeListening()
            pausedUntil = SystemClock.elapsedRealtime() + 3000L
        }

        override fun onTimeout() = Unit
    }

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onCreate() {
        super.onCreate()
        createNotificationChannel()
        JarvisVoiceEngine.onMicNeeded = { stopWakeListening() }
        registerReceiver(batteryReceiver, android.content.IntentFilter(Intent.ACTION_BATTERY_LOW))
        tts = TextToSpeech(this) { status ->
            if (status == TextToSpeech.SUCCESS) tts?.language = Locale.forLanguageTag("hi-IN")
        }.apply {
            setOnUtteranceProgressListener(object : UtteranceProgressListener() {
                override fun onStart(utteranceId: String?) = Unit
                override fun onDone(utteranceId: String?) { handler.post { afterSpeech() } }
                @Deprecated("Deprecated in Java")
                override fun onError(utteranceId: String?) { handler.post { afterSpeech() } }
            })
        }
    }

    private fun on(key: String) = getSharedPreferences("jarvis", MODE_PRIVATE).getBoolean(key, true)

    private fun heardWake(hypothesis: String?, key: String) {
        val text = try {
            JSONObject(hypothesis.orEmpty()).optString(key)
        } catch (_: Exception) {
            ""
        }
        if (speechService == null) return
        // "Bina Ruke" off: sirf poora, saaf "Jarvis" maano (galat jaagna kam)
        if (!speakingAnswer && !on("on_quick") && (key == "partial" || !clearWake(hypothesis))) return
        val interrupt = speakingAnswer && on("on_stop")
        if (interrupt && "stop" in text && "jarvis" !in text) {
            tts?.stop()
            finishCommand()
        } else if ("jarvis" in text && (!busy || interrupt)) {
            stopWakeListening()
            tts?.stop()
            finishCommand()
            startBackgroundCommand()
        }
    }

    private fun clearWake(hypothesis: String?): Boolean = try {
        val json = JSONObject(hypothesis.orEmpty())
        val words = json.optJSONArray("result")
        json.optString("text") in listOf("jarvis", "hey jarvis") && words != null &&
            (0 until words.length()).all { words.getJSONObject(it).optDouble("conf") >= 0.9 }
    } catch (_: Exception) {
        false
    }

    // Beep aur turant suno; kuch na bolein to "बोलिए सर"
    private fun startBackgroundCommand() {
        if (JarvisAccessibilityService.instance == null) {
            handleWakeWord("")
            return
        }
        busy = true
        if (on("on_quick")) {
            quick = true
            beep()
            listenForCommand()
            handler.postDelayed(busyTimeout, 15000L)
            handler.postDelayed(quickTimeout, 6000L)
        } else {
            askForCommand()
        }
    }

    private fun askForCommand() {
        quick = false
        commandRecognizer?.destroy()
        commandRecognizer = null
        // Kuch bolna nahi, sirf beep aur suno
        speakingAnswer = false
        handler.removeCallbacks(busyTimeout)
        handler.postDelayed(busyTimeout, 15000L)
        listenForCommand()
    }

    private fun beep() {
        val tone = android.media.ToneGenerator(android.media.AudioManager.STREAM_MUSIC, 80)
        tone.startTone(android.media.ToneGenerator.TONE_PROP_BEEP, 120)
        handler.postDelayed({ tone.release() }, 250L)
    }

    private fun speak(text: String, listenNext: Boolean) {
        listenAfterSpeech = listenNext
        speakingAnswer = !listenNext || chatting
        handler.removeCallbacks(busyTimeout)
        handler.postDelayed(busyTimeout, 15000L + text.length * 100L)
        val result = tts?.speak(text, TextToSpeech.QUEUE_FLUSH, null, "jarvis_bg")
        if (result != TextToSpeech.SUCCESS) afterSpeech()
    }

    private fun afterSpeech() {
        if (!busy || destroyed) return
        if (listenAfterSpeech) {
            speakingAnswer = false
            stopWakeListening()
            listenForCommand()
        } else finishCommand()
    }

    private fun listenForCommand() {
        commandRecognizer?.destroy()
        val recognizer = SpeechRecognizer.createSpeechRecognizer(this)
        commandRecognizer = recognizer
        recognizer.setRecognitionListener(object : android.speech.RecognitionListener {
            override fun onResults(results: Bundle?) {
                val heard = results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)
                    ?.firstOrNull().orEmpty().trim()
                handler.removeCallbacks(quickTimeout)
                if (heard.isBlank()) notHeard() else onHeard(heard)
            }
            override fun onError(error: Int) {
                Log.w(TAG, "Command listen error $error")
                handler.removeCallbacks(quickTimeout)
                notHeard()
            }
            override fun onReadyForSpeech(params: Bundle?) { if (!quick) beep() }
            override fun onBeginningOfSpeech() { handler.removeCallbacks(quickTimeout) }
            override fun onRmsChanged(rmsdB: Float) = Unit
            override fun onBufferReceived(buffer: ByteArray?) = Unit
            override fun onEndOfSpeech() = Unit
            override fun onPartialResults(partialResults: Bundle?) = Unit
            override fun onEvent(eventType: Int, params: Bundle?) = Unit
        })
        val tag = if (languageMode == LanguageMode.HINDI) "hi-IN" else "en-IN"
        recognizer.startListening(Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, tag)
        })
    }

    private fun notHeard() {
        if (chatting) finishCommand()
        else if (quick) askForCommand()
        else if (waitingYesNo && !retried) {
            retried = true
            speak("सुनाई नहीं दिया, हाँ या ना?", listenNext = true)
        } else {
            JarvisCommands.cancelPending()
            waitingYesNo = false
            queue.clear()
            finishCommand() // chup-chaap band
        }
    }

    private fun onHeard(heard: String) {
        quick = false
        chatting = false
        val command = heard.replace(Regex("^(?:hey |ok )?(?:jarvis|जार्विस)[ ,]*", RegexOption.IGNORE_CASE), "").trim()
        if (command.isEmpty()) return askForCommand()
        if (command.lowercase() in listOf("stop", "ruko", "chup", "bas", "bas karo", "बस करो", "रुको", "चुप", "बस")) return finishCommand()
        if (!waitingYesNo) {
            queue.clear()
            replies.clear()
            val parts = command.split(Regex("\\s+(?:aur|and|phir|fir|then|और|फिर)\\s+", RegexOption.IGNORE_CASE))
            if (on("on_multi") && parts.size > 1 && parts.all { JarvisCommands.isCommand(it) }) queue.addAll(parts)
            else queue.add(command)
            runQueue()
        } else {
            // haan / na ka jawab
            waitingYesNo = false
            replies.clear()
            var reply: String? = null
            try {
                JarvisCommands.handle(command) { reply = it }
            } catch (e: Exception) {
                Log.w(TAG, "Call failed", e)
                reply = "कॉल नहीं लगा, Phone permission check कीजिए"
            }
            reply?.let { replies.add(it) }
            runQueue()
        }
    }

    // Ek ek karke saare command chalao, app khole bina
    private fun runQueue() {
        handler.removeCallbacks(busyTimeout)
        handler.postDelayed(busyTimeout, 60000L)
        job = scope.launch {
            var planned = false
            var talked = false
            while (queue.isNotEmpty()) {
                val command = queue.removeFirst()
                var reply: String? = null
                var handled = false
                try {
                    handled = JarvisCommands.handle(command) { reply = it }
                    if (!handled) {
                        val prefs = JarvisPreferences(languageMode = languageMode.name)
                        val module = ModuleRegistry().routeCommand(
                            context = this@JarvisForegroundService,
                            rawCommand = command,
                            preferredName = prefs.preferredName,
                            languageMode = languageMode,
                            enabledModuleIds = prefs.enabledModules.toSet()
                        )
                        if (module != null && module.handled) reply = module.responseText
                        else {
                            val answer = askGemini(command, prefs, !planned && on("on_smart"))
                            val steps = answer.lines().map { it.trim() }
                                .filter { it.startsWith("CMD:") }.map { it.removePrefix("CMD:").trim() }
                                .filter { SAFE_COMMAND.matches(it.lowercase()) }.take(5)
                            if (!planned && steps.isNotEmpty()) {
                                planned = true
                                steps.asReversed().forEach { queue.addFirst(it) }
                            } else {
                                reply = answer
                                talked = true
                                remember("User: $command\nJarvis: $answer")
                            }
                        }
                    }
                } catch (e: CancellationException) {
                    throw e
                } catch (e: Exception) {
                    Log.w(TAG, "Command failed: $command", e)
                    reply = "ये काम नहीं हो पाया"
                }
                val answer = reply
                if (answer != null && answer.endsWith("Haan ya na")) {
                    waitingYesNo = true
                    retried = false
                    speak(answer, listenNext = true)
                    return@launch
                }
                answer?.let { replies.add(it) }
                if (queue.isNotEmpty()) delay(1200L)
            }
            val follow = on("on_follow") &&
                !(getSystemService(AUDIO_SERVICE) as android.media.AudioManager).isMusicActive
            if (replies.isEmpty()) {
                if (follow) {
                    // Dobara "Jarvis" bole bina agla command
                    chatting = true
                    speakingAnswer = false
                    handler.removeCallbacks(busyTimeout)
                    handler.postDelayed(busyTimeout, 15000L)
                    stopWakeListening()
                    listenForCommand()
                } else finishCommand()
            } else {
                chatting = follow || (talked && on("on_chat"))
                speak(replies.joinToString(". "), listenNext = chatting)
            }
        }
    }

    private suspend fun askGemini(command: String, prefs: JarvisPreferences, plan: Boolean): String {
        val question = if (!plan) command else """
            User ne phone se kaha: "$command"
            Agar matlab phone par kaam karwana hai, to sirf in commands mein se line by line likho, har line "CMD: " se shuru:
            open <app name>, call <contact name>, lock phone, volume up, volume down, play, pause, next song,
            home, back, youtube pe <query>, google <query>, torch on, torch off
            Warna normal chhota jawab do.
        """.trimIndent()
        // Pichhli baatein (10 minute tak) aur "yaad rakho" wala note saath bhejo
        if (SystemClock.elapsedRealtime() - lastChat > 600_000L) history.clear()
        val note = getSharedPreferences("jarvis", MODE_PRIVATE).getString("note", null)
        val prompt = buildString {
            append("Insaan ki tarah chhoti baatcheet karo; zaroorat ho to ek salah do.\n")
            if (note != null) append("User ne yaad rakhne ko kaha: $note\n")
            if (history.isNotEmpty()) append("Pichhli baat:\n${history.joinToString("\n")}\n")
            append(question)
        }
        return GeminiAiRepository().streamReply(prompt, emptyList(), prefs, "Android phone") {}
    }

    private fun remember(turn: String) {
        history.addLast(turn)
        while (history.size > 6) history.removeFirst()
        lastChat = SystemClock.elapsedRealtime()
    }

    private fun finishCommand() {
        chatting = false
        handler.removeCallbacks(busyTimeout)
        handler.removeCallbacks(quickTimeout)
        job?.cancel()
        if (waitingYesNo) JarvisCommands.cancelPending()
        commandRecognizer?.destroy()
        commandRecognizer = null
        queue.clear()
        busy = false
        quick = false
        waitingYesNo = false
        speakingAnswer = false
        pausedUntil = SystemClock.elapsedRealtime() + 1500L
    }

    private fun loadModel() {
        if (model != null || modelLoading) return
        modelLoading = true
        StorageService.unpack(
            this, "model-en-us", "model",
            { loaded ->
                modelLoading = false
                if (destroyed) loaded.close() else model = loaded
            },
            { error ->
                modelLoading = false
                Log.e(TAG, "Wake word model load failed", error)
                Toast.makeText(this, "Wake word model load nahi hua", Toast.LENGTH_LONG).show()
            }
        )
    }

    private fun startWakeListening() {
        val loaded = model ?: return
        try {
            val recognizer = Recognizer(loaded, 16000f, "[\"jarvis\", \"hey jarvis\", \"stop\", \"[unk]\"]")
            recognizer.setWords(true)
            speechService = com.example.voice.ClapSpeechService(recognizer) {
                val playing = (getSystemService(AUDIO_SERVICE) as android.media.AudioManager).isMusicActive
                if (on("on_clap") && !busy && !playing) {
                    stopWakeListening()
                    startBackgroundCommand()
                }
            }.also { it.startListening(wakeListener) }
        } catch (e: Exception) {
            Log.e(TAG, "Could not start wake word", e)
            pausedUntil = SystemClock.elapsedRealtime() + 3000L
        }
    }

    private fun stopWakeListening() {
        val running = speechService ?: return
        speechService = null
        running.stop()
        running.shutdown()
    }

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        if (intent?.action == ACTION_STOP) {
            stopSelf()
            return START_NOT_STICKY
        }

        intent?.getStringExtra(EXTRA_LANGUAGE_MODE)?.let { name ->
            languageMode = LanguageMode.values().firstOrNull { it.name == name } ?: LanguageMode.AUTO
        }

        val notification = buildNotification()
        try {
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                startForeground(
                    NOTIFICATION_ID,
                    notification,
                    ServiceInfo.FOREGROUND_SERVICE_TYPE_MICROPHONE
                )
            } else {
                startForeground(NOTIFICATION_ID, notification)
            }
        } catch (e: Exception) {
            Log.e(TAG, "Failed to start microphone foreground service", e)
            stopSelf()
            return START_NOT_STICKY
        }

        JarvisServiceBridge.setRunning(true)
        loadModel()
        handler.removeCallbacks(micWatcher)
        handler.post(micWatcher)

        return START_STICKY
    }

    private fun handleWakeWord(trailingCommand: String) {
        JarvisServiceBridge.emitWakeCommand(trailingCommand)
        val launchIntent = Intent(this, MainActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
            putExtra(EXTRA_WAKE_TRIGGERED, true)
            if (trailingCommand.isNotBlank()) {
                putExtra(EXTRA_WAKE_COMMAND, trailingCommand)
            }
        }
        // Doosre app ke upar se khulne ke liye "Appear on top" chahiye.
        if (!Settings.canDrawOverlays(this)) {
            val manager = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            manager.notify(NOTIFICATION_ID, buildWakeAlertNotification(trailingCommand))
        }
        try {
            startActivity(launchIntent)
        } catch (e: Exception) {
            Log.w(TAG, "Could not foreground MainActivity from background (Android 10+ BAL rules)", e)
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.notify(NOTIFICATION_ID, buildWakeAlertNotification(trailingCommand))
        }
    }

    private fun createNotificationChannel() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                getString(R.string.service_channel_name),
                NotificationManager.IMPORTANCE_LOW
            ).apply {
                description = getString(R.string.service_channel_desc)
                setShowBadge(false)
            }
            val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
            nm.createNotificationChannel(channel)
        }
    }

    private fun buildNotification(): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            0,
            Intent(this, MainActivity::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val stopIntent = PendingIntent.getService(
            this,
            1,
            Intent(this, JarvisForegroundService::class.java).setAction(ACTION_STOP),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle(getString(R.string.service_notification_title))
            .setContentText(getString(R.string.service_notification_body))
            .setContentIntent(openIntent)
            .setOngoing(true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .setCategory(NotificationCompat.CATEGORY_SERVICE)
            .addAction(0, getString(R.string.service_action_open), openIntent)
            .addAction(0, getString(R.string.service_action_stop), stopIntent)
            .build()
    }

    private fun buildWakeAlertNotification(command: String): Notification {
        val openIntent = PendingIntent.getActivity(
            this,
            2,
            Intent(this, MainActivity::class.java).apply {
                addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
                putExtra(EXTRA_WAKE_TRIGGERED, true)
                putExtra(EXTRA_WAKE_COMMAND, command)
            },
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        val text = if (command.isNotBlank()) "Heard: \"$command\"" else "Tap to speak to JARVIS"
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_launcher_foreground)
            .setContentTitle("JARVIS Wake Word Detected")
            .setContentText(text)
            .setContentIntent(openIntent)
            .setFullScreenIntent(openIntent, true)
            .setAutoCancel(true)
            .setPriority(NotificationCompat.PRIORITY_HIGH)
            .build()
    }

    override fun onDestroy() {
        destroyed = true
        handler.removeCallbacks(micWatcher)
        stopWakeListening()
        finishCommand()
        unregisterReceiver(batteryReceiver)
        tts?.shutdown()
        scope.cancel()
        tts = null
        model?.close()
        model = null
        JarvisVoiceEngine.onMicNeeded = null
        JarvisServiceBridge.setRunning(false)
        super.onDestroy()
    }

    companion object {
        // Gemini ke banaye command mein se sirf yahi chalenge
        private val SAFE_COMMAND = Regex("(?:open|call|google|youtube pe) .+|lock phone|volume up|volume down|" +
            "play|pause|next song|home|back|torch on|torch off")
        const val ACTION_START = "com.example.action.START_JARVIS"
        const val ACTION_STOP = "com.example.action.STOP_JARVIS"
        const val EXTRA_LANGUAGE_MODE = "extra_language_mode"
        const val EXTRA_WAKE_TRIGGERED = "extra_wake_triggered"
        const val EXTRA_WAKE_COMMAND = "extra_wake_command"

        fun start(context: Context, languageMode: LanguageMode) {
            val intent = Intent(context, JarvisForegroundService::class.java).apply {
                action = ACTION_START
                putExtra(EXTRA_LANGUAGE_MODE, languageMode.name)
            }
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
        }

        fun stop(context: Context) {
            val intent = Intent(context, JarvisForegroundService::class.java).apply {
                action = ACTION_STOP
            }
            context.startService(intent)
        }
    }
}



