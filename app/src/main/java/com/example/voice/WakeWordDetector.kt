package com.example.voice

data class WakeWordMatch(
    val detected: Boolean,
    val trailingCommand: String
)

object WakeWordDetector {

    private val wakeRegex = Regex(
        """(?i)(?:^|\b)(?:hey\s+|ok\s+|okay\s+|hello\s+|hi\s+|हे\s+|ओके\s+)?(?:j\.?a\.?r\.?v\.?i\.?s\.?|jarvish|jarves|जार्विस|जर्विस|जारविस)(?:[\s,.:;!?]+|$)"""
    )

    private val hinglishKeywords = listOf(
        "kholo", "band karo", "chalu karo", "batao", "kitna", "kitni", "kya",
        "kaise", "samay", "aawaz", "badhao", "kam karo", "mera", "meri", "tum",
        "aap", "namaste", "shukriya", "hindi mein", "hindi me", "jala do"
    )

    fun match(transcript: String): WakeWordMatch {
        val cleaned = transcript.trim()
        if (cleaned.isEmpty()) return WakeWordMatch(false, "")
        val matchResult = wakeRegex.find(cleaned) ?: return WakeWordMatch(false, "")
        val trailing = cleaned.substring(matchResult.range.last + 1).trim()
            .trimStart(',', '.', ':', ';', '!', '?')
            .trim()
        return WakeWordMatch(detected = true, trailingCommand = trailing)
    }

    fun isDevanagari(text: String): Boolean =
        text.any { it in '\u0900'..'\u097F' }

    fun looksHindiOrHinglish(text: String): Boolean {
        if (isDevanagari(text)) return true
        val lower = text.lowercase()
        return hinglishKeywords.any { lower.contains(it) }
    }
}
