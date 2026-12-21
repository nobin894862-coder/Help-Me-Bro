package com.example.core.ai

import com.example.core.agent.WakeWordTrigger

/**
 * Shared wake-word trigger for Phase 1 chat text and future Phase 2 live microphone transcripts.
 */
object HelpMeBroWakeWordDetector : WakeWordTrigger {

    private val wakePatterns = listOf(
        Regex("(?i)\\bhelp\\s*me\\s*bro\\b"),
        Regex("(?i)\\bhelpmebro\\b"),
        Regex("হেল্প\\s*মি\\s*ব্রো")
    )

    val supportedSalutations = listOf("স্যার", "বস", "ভাইয়া")

    override fun matches(input: String): Boolean {
        val cleaned = input.trim()
        if (cleaned.isEmpty()) return false
        return wakePatterns.any { it.containsMatchIn(cleaned) }
    }

    override fun buildGreeting(salutation: String): String {
        val addr = salutation.takeIf { it in supportedSalutations } ?: "ভাইয়া"
        return "$addr, বলুন, কী আমাকে খুঁজছিলেন?"
    }

    fun isPureWakeCall(input: String): Boolean {
        val stripped = wakePatterns.fold(input.trim()) { acc, regex ->
            regex.replace(acc, "")
        }.replace(Regex("[!,.:;?।\\s]+"), "")
        return stripped.length <= 2
    }
}
