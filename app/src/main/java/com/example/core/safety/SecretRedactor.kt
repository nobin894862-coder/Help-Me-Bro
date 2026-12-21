package com.example.core.safety

/**
 * Ensures passwords, API keys, bearer tokens, and secrets are NEVER logged or shown on screen.
 */
object SecretRedactor {
    private val patterns = listOf(
        Regex("AIza[0-9A-Za-z\\-_]{20,}") to "[REDACTED_API_KEY]",
        Regex("(?i)(bearer\\s+)[A-Za-z0-9\\-._~+/]+=*") to "$1[REDACTED_TOKEN]",
        Regex("(?i)(password|passwd|pwd|secret|api[_-]?key|token|otp|pin)\\s*[:=]\\s*\\S+") to "$1=[REDACTED]",
        Regex("\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\\b") to "[REDACTED_EMAIL]",
        Regex("\\b[0-9]{24,}\\b") to "[REDACTED_SECRET]"
    )

    fun redact(input: String): String {
        var result = input
        for ((regex, replacement) in patterns) {
            result = regex.replace(result, replacement)
        }
        return result
    }
}
