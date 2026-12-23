package com.example.core.agent

import com.example.core.safety.SecretRedactor
import com.example.core.safety.SensitiveAppGuard
import java.util.Locale

data class ConversationContextSnapshot(
    val lastAppQuery: String = "",
    val lastPackageName: String = "",
    val lastFindingHeadline: String = "",
    val lastScrollForward: Boolean = true,
    val updatedAtMs: Long = 0L
)

/**
 * Rolling in-session conversation context memory (auto-expires after 10 minutes).
 * Lets the user speak natural follow-ups like "আরেকটু নিচে যাও" or "এটা বাংলায় বলো"
 * without repeating the app name. Strictly cleared on sensitive banking apps or STOP.
 */
object FollowUpContextMemory {
    private const val TTL_MS = 10 * 60 * 1000L

    @Volatile
    private var snapshot = ConversationContextSnapshot()

    fun recordAppContext(appQuery: String, packageName: String = "") {
        if (packageName.isNotBlank() && SensitiveAppGuard.isSensitivePackage(packageName)) {
            clear()
            return
        }
        snapshot = snapshot.copy(
            lastAppQuery = SecretRedactor.redact(appQuery.trim()).take(40),
            lastPackageName = packageName.trim(),
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun recordScrollDirection(forward: Boolean) {
        snapshot = snapshot.copy(
            lastScrollForward = forward,
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun recordFinding(headline: String, packageName: String = "") {
        if (packageName.isNotBlank() && SensitiveAppGuard.isSensitivePackage(packageName)) {
            clear()
            return
        }
        snapshot = snapshot.copy(
            lastFindingHeadline = SecretRedactor.redact(headline.trim()).take(120),
            lastPackageName = packageName.ifBlank { snapshot.lastPackageName },
            updatedAtMs = System.currentTimeMillis()
        )
    }

    fun currentActive(nowMs: Long = System.currentTimeMillis()): ConversationContextSnapshot? {
        val snap = snapshot
        if (snap.updatedAtMs == 0L || nowMs - snap.updatedAtMs > TTL_MS) return null
        return snap
    }

    fun isFollowUpScrollPhrase(rawLower: String): Boolean {
        return rawLower.contains("আরেকটু নিচে") ||
            rawLower.contains("আরও নিচে") ||
            rawLower.contains("আবার নিচে") ||
            rawLower.contains("আরেকটু উপরে") ||
            rawLower.contains("আরও উপরে") ||
            rawLower.contains("scroll more") ||
            rawLower.contains("keep scrolling") ||
            rawLower.contains("more down") ||
            rawLower.contains("more up")
    }

    fun buildPromptContextLine(isEn: Boolean, nowMs: Long = System.currentTimeMillis()): String {
        val ctx = currentActive(nowMs) ?: return ""
        val parts = buildList {
            if (ctx.lastAppQuery.isNotBlank()) add("app=${ctx.lastAppQuery}")
            if (ctx.lastFindingHeadline.isNotBlank()) add("previous=${ctx.lastFindingHeadline}")
        }
        if (parts.isEmpty()) return ""
        return if (isEn) {
            "Follow-up context: ${parts.joinToString(", ")}."
        } else {
            "আগের প্রসঙ্গ: ${parts.joinToString(", ")}।"
        }
    }

    fun clear() {
        snapshot = ConversationContextSnapshot()
    }
}
