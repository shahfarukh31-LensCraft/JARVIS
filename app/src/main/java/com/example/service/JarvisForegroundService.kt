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
    private var speechService: SpeechService? = null
    private var pausedUntil = 0L
    private var destroyed = false
    private val handler = Handler(Looper.getMainLooper())

    // Mic khaali ho to suno, Jarvis bol/sun raha ho to mic chhod do.
    private val micWatcher = object : Runnable {
        override fun run() {
            if (JarvisVoiceEngine.isMicBusy()) {
                stopWakeListening()
            } else if (speechService == null && SystemClock.elapsedRealtime() >= pausedUntil) {
                startWakeListening()
            }
            handler.postDelayed(this, 700L)
        }
    }

    private val wakeListener = object : RecognitionListener {
        override fun onPartialResult(hypothesis: String?) = Unit

        override fun onResult(hypothesis: String?) {
            val text = try {
                JSONObject(hypothesis.orEmpty()).optString("text")
            } catch (_: Exception) {
                ""
            }
            if ("jarvis" in text && speechService != null) {
                stopWakeListening()
                pausedUntil = SystemClock.elapsedRealtime() + 6000L
                handleWakeWord("")
            }
        }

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
            val recognizer = Recognizer(loaded, 16000f, "[\"jarvis\", \"hey jarvis\", \"[unk]\"]")
            speechService = SpeechService(recognizer, 16000f).also { it.startListening(wakeListener) }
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
        model?.close()
        model = null
        JarvisVoiceEngine.onMicNeeded = null
        JarvisServiceBridge.setRunning(false)
        super.onDestroy()
    }

    companion object {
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

