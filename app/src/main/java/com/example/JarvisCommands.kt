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

        val group = group(t)
        if (group != null && !prefs(s).getBoolean("on_$group", true)) {
            say("Ye feature System tab mein band hai")
            return true
        }

        if (t == "lock" || listOf("phone lock", "lock phone", "lock the phone", "फोन लॉक", "फ़ोन लॉक")
                .any { it in t }) { s.lock(); return true }
        if (locked) { say("Pehle phone unlock kijiye"); return true }

        when {
            callName(t) != null -> call(s, callName(t)!!, say)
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
            else -> return extra(s, t.trimEnd('.', '?', '!', '।').trim(), say)
        }
        return true
    }

    // "call Ali", "Ali ko call karo", "Ali को कॉल करो"
    private fun callName(t: String): String? {
        val text = t.trim().trimEnd('.', '?', '!', '।').trim()
        val first = Regex("^(?:call|कॉल)\\s+(.+)$").find(text)
        val last = Regex("^(.+?)\\s+(?:ko|को)\\s+(?:call|phone|कॉल|फोन|फ़ोन)(?:\\s+(?:karo|kro|lagao|करो|करें|लगाओ|लगाएं))?$").find(text)
        return (last ?: first)?.groupValues?.get(1)?.trim()
    }

    private fun extra(s: JarvisAccessibilityService, t: String, say: (String) -> Unit): Boolean {
        val audio = s.getSystemService(AudioManager::class.java)
        fun volume(direction: Int) =
            audio.adjustStreamVolume(AudioManager.STREAM_MUSIC, direction, AudioManager.FLAG_SHOW_UI)
        fun media(key: Int) {
            audio.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_DOWN, key))
            audio.dispatchMediaKeyEvent(android.view.KeyEvent(android.view.KeyEvent.ACTION_UP, key))
        }
        fun web(url: String) = s.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))

        val youtube = Regex("^youtube (?:pe|par|पर) (.+?)(?: chalao| search karo| search| चलाओ)?$").find(t)
        val google = Regex("^(?:google|search) (.+)$").find(t)
        val app = Regex("^(?:open|kholo) (.+)$|^(.+?) (?:kholo|खोलो|open karo)$").find(t)

        when {
            youtube != null -> web("https://www.youtube.com/results?search_query=" + Uri.encode(youtube.groupValues[1]))
            google != null -> web("https://www.google.com/search?q=" + Uri.encode(google.groupValues[1]))
            app != null -> {
                val name = app.groupValues[1].ifEmpty { app.groupValues[2] }.trim()
                val pm = s.packageManager
                val apps = pm.queryIntentActivities(
                    Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
                val match = apps.firstOrNull { it.loadLabel(pm).toString().equals(name, true) }
                    ?: apps.firstOrNull { it.loadLabel(pm).toString().contains(name, true) }
                    ?: return false
                val launch = pm.getLaunchIntentForPackage(match.activityInfo.packageName) ?: return false
                s.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            }
            t in listOf("volume up", "volume badhao", "आवाज़ बढ़ाओ", "आवाज बढ़ाओ") -> volume(AudioManager.ADJUST_RAISE)
            t in listOf("volume down", "volume kam karo", "आवाज़ कम करो", "आवाज कम करो") -> volume(AudioManager.ADJUST_LOWER)
            t in listOf("play", "pause", "gaana roko", "गाना रोको") ->
                media(android.view.KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE)
            t in listOf("next song", "agla gaana", "अगला गाना") ->
                media(android.view.KeyEvent.KEYCODE_MEDIA_NEXT)
            t in listOf("back", "peeche", "पीछे") ->
                s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_BACK)
            t in listOf("home", "home screen", "होम") ->
                s.performGlobalAction(android.accessibilityservice.AccessibilityService.GLOBAL_ACTION_HOME)
            "battery" in t || "बैटरी" in t -> {
                val level = s.getSystemService(android.os.BatteryManager::class.java)
                    .getIntProperty(android.os.BatteryManager.BATTERY_PROPERTY_CAPACITY)
                say("Battery $level percent hai")
            }
            t in listOf("time", "time kya hua", "kitne baje", "टाइम क्या हुआ", "कितने बजे") ->
                say("Abhi " + java.text.SimpleDateFormat("h:mm a", java.util.Locale.US).format(java.util.Date()) + " hua hai")
            else -> return false
        }
        return true
    }

    // System tab ke switches ke liye: command kis feature ka hai
    private fun group(t: String): String? {
        val c = t.trimEnd('.', '?', '!', '।').trim()
        fun has(vararg words: String) = words.any { it in c }
        return when {
            callName(c) != null -> "call"
            c == "lock" || has("phone lock", "lock phone", "lock the phone", "फोन लॉक", "फ़ोन लॉक") -> "lock"
            "notification" in c -> "notification"
            ("screen" in c && has("padho", "kya")) || has("scroll ") || c.startsWith("tap ") ||
                c.startsWith("type ") || c in listOf("neeche", "upar", "back", "peeche", "पीछे", "home", "होम") -> "screen"
            has("volume", "आवाज़", "आवाज ", "next song", "gaana", "गाना") || c == "play" || c == "pause" -> "media"
            c.startsWith("open ") || c.startsWith("kholo ") || c.endsWith(" kholo") || c.endsWith(" खोलो") ||
                c.startsWith("google ") || c.startsWith("search ") || c.startsWith("youtube ") -> "apps"
            else -> null
        }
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
