package com.example.modules

import android.content.Context
import android.content.Intent
import android.net.Uri
import com.example.JarvisAccessibilityService

/** Map route aur "X search karo". */
class NavigationModule : JarvisModule {
    override val id = "navigation"
    override val name = "Maps & Search"
    override val description = "Jagah ka naam bolte hi Google Maps navigation; web search."
    override val version = "1.0.0"
    override val category = "Navigation"
    override val sampleCommandsEn = listOf("Navigate to Pali", "Mujhe Pali jana hai")
    override val sampleCommandsHi = listOf("मुझे पाली जाना है", "पाली का रास्ता दिखाओ")

    private val routes = listOf(
        "^(?:navigate to|route to)\\s+(.+)$",
        "^(?:mujhe |muje |मुझे )?(.+?)\\s+(?:jana|jaana|जाना)\\s*(?:hai|he|h|है)?$",
        "^(.+?)\\s+(?:ka|का)\\s+(?:rasta|raasta|route|रास्ता)(?:\\s+(?:dikhao|batao|banao|दिखाओ|बताओ|बनाओ))?$"
    ).map { Regex(it) }
    private val search = Regex("^(.+?)\\s+(?:search karo|search kro|सर्च करो)$")

    override suspend fun tryHandle(commandContext: ModuleCommandContext): ModuleCommandResult? {
        val app = commandContext.context
        if (!app.getSharedPreferences("jarvis", Context.MODE_PRIVATE).getBoolean("on_map", true)) return null
        val t = commandContext.normalizedCommand.trimEnd('.', '?', '!', '।').trim()
        val place = routes.firstNotNullOfOrNull { it.find(t)?.groupValues?.get(1)?.trim() }
        val query = search.find(t)?.groupValues?.get(1)?.trim()
        val uri = when {
            place != null -> Uri.parse("google.navigation:q=" + Uri.encode(place))
            query != null -> Uri.parse("https://www.google.com/search?q=" + Uri.encode(query))
            else -> return null
        }
        // Accessibility context se background mein bhi activity khulti hai
        val starter: Context = JarvisAccessibilityService.instance ?: app
        val reply = try {
            starter.startActivity(Intent(Intent.ACTION_VIEW, uri).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
            if (place != null) "$place ka rasta khol raha hoon" else "Search kar raha hoon"
        } catch (e: Exception) {
            "Maps ya browser nahi khul paya"
        }
        return ModuleCommandResult(true, id, reply)
    }
}
