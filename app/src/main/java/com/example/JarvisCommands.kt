package com.example

import android.app.KeyguardManager
import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.provider.AlarmClock
import android.provider.ContactsContract.CommonDataKinds.Phone

object JarvisCommands {
    private var pendingNumber: String? = null

    fun handle(raw: String, say: (String) -> Unit): Boolean {
        val s = JarvisAccessibilityService.instance
            ?: run { say("Accessibility service on kijiye"); return false }
        val t = raw.lowercase().trim()
        val locked = s.getSystemService(KeyguardManager::class.java).isKeyguardLocked

        pendingNumber?.let { num ->
            pendingNumber = null
            if (t in listOf("haan", "ha", "yes", "हाँ", "हां")) {
                s.startActivity(Intent(Intent.ACTION_CALL, Uri.fromParts("tel", num, null))
                    .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return true
            }
            say("Call cancel")
            return true
        }

        if (t == "lock" || "phone lock" in t) { s.lock(); return true }
        if (locked) { say("Pehle phone unlock kijiye"); return true }

        when {
            t.startsWith("call ") -> call(s, t.removePrefix("call ").trim(), say)
            "screen" in t && ("padho" in t || "kya" in t) ->
                say(s.readScreen().ifBlank { "Kuch padhne layak nahi mila" })
            "notification" in t -> say(JarvisNotifications.instance?.latest()
                ?.ifBlank { "Koi notification nahi" } ?: "Notification access dijiye")
            t == "scroll down" || t == "neeche" -> if (!s.scroll(true)) say("Scroll nahi hua")
            t == "scroll up" || t == "upar" -> if (!s.scroll(false)) say("Scroll nahi hua")
            t.startsWith("tap ") -> if (!s.tap(t.removePrefix("tap "))) say("Button nahi mila")
            t.startsWith("type ") -> if (!s.type(raw.trim().drop(5))) say("Pehle text box chuniye")
            "good night" in t -> goodNight(s, say)
            t.startsWith("yaad rakho ") -> {
                prefs(s).edit().putString("note", raw.trim().drop(11)).apply()
                say("Yaad rakh liya")
            }
            "kya yaad" in t -> say(prefs(s).getString("note", null) ?: "Kuch yaad nahi")
            else -> return false
        }
        return true
    }

    private fun prefs(c: Context) = c.getSharedPreferences("jarvis", Context.MODE_PRIVATE)

    private fun call(c: Context, name: String, say: (String) -> Unit) {
        if (name.isEmpty()) return say("Kisko call karu?")
        c.contentResolver.query(
            Phone.CONTENT_URI, arrayOf(Phone.DISPLAY_NAME, Phone.NUMBER),
            "${Phone.DISPLAY_NAME} LIKE ?", arrayOf("%$name%"), null
        )?.use {
            if (it.moveToFirst()) {
                pendingNumber = it.getString(1)
                val last = pendingNumber!!.takeLast(4)
                return say("${it.getString(0)}, number ke aakhri ank $last. Call karu? Haan ya na")
            }
        }
        say("Contact nahi mila")
    }

    private fun goodNight(s: JarvisAccessibilityService, say: (String) -> Unit) {
        s.startActivity(Intent(AlarmClock.ACTION_SET_ALARM)
            .putExtra(AlarmClock.EXTRA_HOUR, 7)
            .putExtra(AlarmClock.EXTRA_MINUTES, 0)
            .putExtra(AlarmClock.EXTRA_SKIP_UI, true)
            .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        s.getSystemService(AudioManager::class.java).ringerMode = AudioManager.RINGER_MODE_VIBRATE
        say("Good night. 7 baje ka alarm laga diya")
        s.lock()
    }
}
