package com.example.modules

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.RingtoneManager
import android.net.Uri
import android.os.BatteryManager
import android.os.Handler
import android.os.Looper
import android.provider.AlarmClock
import com.example.JarvisAccessibilityService
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/** Briefing, reminder, phone dhoondo aur emergency SMS. */
class ExtrasModule : JarvisModule {
    override val id = "extras"
    override val name = "Extras"
    override val description = "Good morning briefing, reminder, phone dhoondo, SOS."
    override val version = "1.0.0"
    override val category = "Assistant"
    override val sampleCommandsEn = listOf("Good morning", "20 minute baad yaad dilana", "Kahan ho", "SOS number 9876543210")
    override val sampleCommandsHi = listOf("गुड मॉर्निंग", "कहाँ हो")

    private val reminder = Regex("(\\d+)\\s*(minute|min|मिनट|ghante|ghanta|hour|घंटे)\\S*\\s+(?:baad|बाद)")
    private val sosSet = Regex("sos number\\s+([+\\d ]{8,})")

    override suspend fun tryHandle(commandContext: ModuleCommandContext): ModuleCommandResult? {
        val app = commandContext.context
        val prefs = app.getSharedPreferences("jarvis", Context.MODE_PRIVATE)
        if (!prefs.getBoolean("on_extras", true)) return null
        val t = commandContext.normalizedCommand.trimEnd('.', '?', '!', '।').trim()
        val starter: Context = JarvisAccessibilityService.instance ?: app
        fun open(i: Intent) = starter.startActivity(i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

        val reply = try {
            val wait = reminder.find(t)
            val number = sosSet.find(t)?.groupValues?.get(1)?.replace(" ", "")
            when {
                t.startsWith("good morning") || t.contains("गुड मॉर्निंग") -> {
                    val time = SimpleDateFormat("h:mm a, d MMMM", Locale.getDefault()).format(Date())
                    val battery = (app.getSystemService(Context.BATTERY_SERVICE) as BatteryManager)
                        .getIntProperty(BatteryManager.BATTERY_PROPERTY_CAPACITY)
                    "Good morning. Abhi $time hai, battery $battery percent."
                }
                wait != null && (t.contains("yaad") || t.contains("याद")) -> {
                    val (amount, unit) = wait.destructured
                    val hours = unit.startsWith("gh") || unit == "hour" || unit == "घंटे"
                    open(Intent(AlarmClock.ACTION_SET_TIMER)
                        .putExtra(AlarmClock.EXTRA_LENGTH, amount.toInt() * if (hours) 3600 else 60)
                        .putExtra(AlarmClock.EXTRA_MESSAGE, t)
                        .putExtra(AlarmClock.EXTRA_SKIP_UI, true))
                    "Theek hai, yaad dila dunga"
                }
                t == "kahan ho" || t == "कहाँ हो" || t.contains("phone dhundo") -> {
                    val audio = app.getSystemService(Context.AUDIO_SERVICE) as AudioManager
                    audio.setStreamVolume(AudioManager.STREAM_ALARM, audio.getStreamMaxVolume(AudioManager.STREAM_ALARM), 0)
                    val tone = RingtoneManager.getRingtone(app, RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM))
                    @Suppress("DEPRECATION")
                    tone.streamType = AudioManager.STREAM_ALARM
                    tone.play()
                    Handler(Looper.getMainLooper()).postDelayed({ tone.stop() }, 10000L)
                    "Main yahan hoon"
                }
                number != null -> {
                    prefs.edit().putString("sos_number", number).apply()
                    "SOS number save ho gaya"
                }
                t == "sos" || t == "emergency" || t.contains("bachao") -> {
                    val saved = prefs.getString("sos_number", null)
                    if (saved == null) "Pehle boliye: SOS number, phir number"
                    else {
                        open(Intent(Intent.ACTION_SENDTO, Uri.parse("smsto:$saved"))
                            .putExtra("sms_body", "Emergency! Mujhe madad chahiye. Mujhe call karo."))
                        "Message taiyaar hai, Send dabaiye"
                    }
                }
                else -> return null
            }
        } catch (e: Exception) {
            "Ye kaam nahi ho paya"
        }
        return ModuleCommandResult(true, id, reply)
    }
}
