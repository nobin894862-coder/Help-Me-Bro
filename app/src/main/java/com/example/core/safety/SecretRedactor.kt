package com.example.core.safety

/**
 * Enterprise-grade Auto-Redaction engine ensuring PINs, OTPs, passwords,
 * API keys, bearer tokens, emails, and payment card numbers NEVER reach
 * logs, overlay displays, or AI prompts.
 */
object SecretRedactor {
    private val patterns = listOf(
        Regex("AIza[0-9A-Za-z\\-_]{20,}") to "[REDACTED_API_KEY]",
        Regex("\\b(?:sk-[A-Za-z0-9_\\-]{20,}|ghp_[A-Za-z0-9]{20,})\\b") to "[REDACTED_API_KEY]",
        Regex("(?i)(bearer\\s+)[A-Za-z0-9\\-._~+/]+=*") to "$1[REDACTED_TOKEN]",
        Regex("(?i)(password|passwd|pwd|secret|api[_-]?key|token|otp|pin|passcode)\\s*[:=]\\s*\\S+") to "$1=[REDACTED]",
        Regex("(?i)\\b(?:otp|pin|passcode|verification\\s*code|security\\s*code|ওটিপি|পিন)\\b[^\\d\\n]{0,18}\\b\\d{4,8}\\b") to "[REDACTED_OTP_PIN]",
        Regex("\\b(?:4\\d{3}|5[1-5]\\d{2}|3[47]\\d{2}|6(?:011|5\\d{2}))[\\s-]?\\d{4}[\\s-]?\\d{4}[\\s-]?\\d{3,4}\\b") to "[REDACTED_CARD]",
        Regex("\\b\\d{4}[\\s-]\\d{4}[\\s-]\\d{4}[\\s-]\\d{3,4}\\b") to "[REDACTED_CARD]",
        Regex("\\b[A-Za-z0-9._%+-]+@[A-Za-z0-9.-]+\\.[A-Za-z]{2,}\\b") to "[REDACTED_EMAIL]",
        Regex("(?<!\\d)(?:\\+?880|0)1[3-9]\\d{2}[\\s-]?\\d{6}(?!\\d)") to "[REDACTED_PHONE]",
        Regex("\\+\\d{1,3}[\\s-]?\\d{3,4}[\\s-]?\\d{3,4}[\\s-]?\\d{2,4}(?!\\d)") to "[REDACTED_PHONE]",
        Regex("\\b[0-9]{24,}\\b") to "[REDACTED_SECRET]"
    )

    fun redact(input: String): String {
        if (input.isEmpty()) return input
        var result = input
        for ((regex, replacement) in patterns) {
            result = regex.replace(result, replacement)
        }
        return result
    }
}
