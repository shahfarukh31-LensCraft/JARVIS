package com.example.voice

import android.media.AudioFormat
import android.media.AudioRecord
import android.media.MediaRecorder
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import org.vosk.Recognizer
import org.vosk.android.RecognitionListener
import kotlin.concurrent.thread
import kotlin.math.abs

/** Ek hi mic se "Jarvis" aur do taali, dono sunta hai. */
class ClapSpeechService(private val recognizer: Recognizer, private val onClap: () -> Unit) {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var running = false
    private var worker: Thread? = null

    @Suppress("MissingPermission")
    fun startListening(listener: RecognitionListener) {
        val min = AudioRecord.getMinBufferSize(16000, AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT)
        val mic = AudioRecord(MediaRecorder.AudioSource.VOICE_RECOGNITION, 16000,
            AudioFormat.CHANNEL_IN_MONO, AudioFormat.ENCODING_PCM_16BIT, maxOf(min, 16000))
        check(mic.state == AudioRecord.STATE_INITIALIZED) { mic.release(); "Mic busy" }
        mic.startRecording()
        running = true
        worker = thread {
            val buffer = ShortArray(800) // 50 ms
            var noise = 1000.0
            var firstClap = 0L
            var wasLoud = false
            while (running) {
                val n = mic.read(buffer, 0, buffer.size)
                if (n < 0) break
                if (n == 0) continue
                var peak = 0
                var sum = 0.0
                for (i in 0 until n) { val v = abs(buffer[i].toInt()); peak = maxOf(peak, v); sum += v }
                // Taali: achanak tez aur bahut chhoti awaaz
                val loud = peak > 14000 && peak > noise * 8
                if (loud && !wasLoud) {
                    val now = SystemClock.elapsedRealtime()
                    if (now - firstClap in 150..700) {
                        firstClap = 0L
                        main.post { if (running) onClap() }
                    } else firstClap = now
                }
                wasLoud = loud
                noise = noise * 0.95 + (sum / n) * 0.05
                val done = recognizer.acceptWaveForm(buffer, n)
                val text = if (done) recognizer.result else recognizer.partialResult
                main.post { if (running) { if (done) listener.onResult(text) else listener.onPartialResult(text) } }
            }
            mic.stop()
            mic.release()
        }
    }

    fun stop() {
        running = false
        worker?.join(500)
    }

    fun shutdown() = stop()
}
