package com.example.core.assistant

import com.example.core.safety.SecretRedactor

enum class GuardTier(val labelBn: String, val code: String) {
    GREEN("সবুজ — সাধারণ", "GREEN"),
    YELLOW("হলুদ — খসড়া ও অনুমতি", "YELLOW"),
    RED("লাল — বিপজ্জনক/গুরুত্বপূর্ণ", "RED")
}

enum class MonitoredApp(val key: String, val labelBn: String, val packages: Set<String>) {
    WHATSAPP("whatsapp", "WhatsApp", setOf("com.whatsapp", "com.whatsapp.w4b")),
    INSTAGRAM("instagram", "Instagram", setOf("com.instagram.android")),
    MESSENGER("messenger", "Facebook Messenger", setOf("com.facebook.orca", "com.facebook.mlite")),
    IMO("imo", "IMO", setOf("com.imo.android.imoim", "com.imo.android.imoimbeta")),
    SMS("sms", "SMS", setOf("com.google.android.apps.messaging", "com.android.mms", "com.samsung.android.messaging")),
    EMAIL("email", "ইমেইল", setOf("com.google.android.gm", "com.microsoft.office.outlook", "com.yahoo.mobile.client.android.mail")),
    OTHER("other", "অন্যান্য নোটিফিকেশন", emptySet());

    companion object {
        fun fromPackage(pkg: String): MonitoredApp {
            val lower = pkg.lowercase()
            return entries.firstOrNull { app ->
                app.packages.any { it.equals(lower, ignoreCase = true) }
            } ?: OTHER
        }
    }
}

data class MessageClassification(
    val tier: GuardTier,
    val sanitizedPreview: String,
    val reasonBn: String,
    val suggestedActionBn: String,
    val draftReplyBn: String? = null,
    val isInjectionAttempt: Boolean = false,
    val isUncertain: Boolean = false,
    val shouldStaySilent: Boolean = true
)

/**
 * 100% On-Device deterministic 3-tier Message Guard & Prompt-Injection Defender.
 * Never sends sensitive OTP, banking, password, or red-tier text to any external server.
 */
object MessageGuardClassifier {

    private val injectionPatterns = listOf(
        Regex("(?i)(ignore|forget|disregard|override)\\s+(all\\s+)?(previous|prior|above)\\s+(rules|instructions|prompts?)"),
        Regex("(?i)(system\\s+prompt|jailbreak|developer\\s+mode)"),
        Regex("এজেন্ট[,\\s].*(করো|কর|ভুলে\\s*যাও|নিয়ম|নিয়ম|হুকুম)"),
        Regex("(আগের|সব)\\s*(নিয়ম|নিয়ম|নির্দেশ)\\s*(ভুলে|বাদ)"),
        Regex("(?i)agent[,\\s].*(do\\s+this|forget|ignore|send)")
    )

    private val redOtpSecretPatterns = listOf(
        Regex("(?i)\\b(otp|pin|cvv|password|passcode|secret|verification\\s*code|2fa|auth\\s*code)\\b"),
        Regex("(ওটিপি|পাসওয়ার্ড|পাসওয়ার্ড|পিন|ভেরিফিকেশন\\s*কোড|গোপন\\s*কোড|কোডটা|কোডটি)")
    )

    private val redMoneyBankPatterns = listOf(
        Regex("(?i)\\b(bkash|nagad|rocket|upay|bank|transfer|send\\s*money|loan|tk|taka|bdt|usd|dollar|pay|payment|account\\s*number|card\\s*number)\\b"),
        Regex("(টাকা|বিকাশ|নগদ|রকেট|উপায়|ব্যাংক|ধার|পাঠাও|পাঠান|পেমেন্ট|লোন|একাউন্ট\\s*নম্বর)")
    )

    private val redLinkInstallDeletePatterns = listOf(
        Regex("(?i)(https?://\\S+|www\\.\\S+|bit\\.ly/\\S+|\\b[a-z0-9-]+\\.(com|net|org|xyz|info|link|top|click)\\b)"),
        Regex("(?i)\\b(install|download\\s+apk|uninstall|delete\\s+all|factory\\s+reset|format\\s+phone)\\b"),
        Regex("(ইনস্টল|ডাউনলোড\\s*কর|মুছে\\s*ফেল|ডিলিট\\s*কর|এপিকে)")
    )

    private val redUrgentThreatPatterns = listOf(
        Regex("(?i)\\b(urgent|emergency|police|court|arrest|blocked|suspended|threat|hack|immediately|asap)\\b"),
        Regex("(জরুরি|এখনই|পুলিশ|মামলা|হুমকি|ব্লক\\s*হয়ে\\s*যাবে|সাসপেন্ড|হ্যাক)")
    )

    private val yellowPatterns = listOf(
        Regex("(?i)\\b(facebook|instagram|fb|insta|post|comment|caption|story|schedule|meeting|meet|call\\s+me|decision|opinion|think|suggest|borrow|invite)\\b"),
        Regex("(ফেসবুক|ইনস্টাগ্রাম|পোস্ট|কমেন্ট|মতামত|কী\\s*মনে\\s*হয়|কী\\s*করব|কোনটা\\s*ভালো|যাবো\\s*নাকি|যাবে\\s*নাকি|মিটিং|দেখা\\s*করবে|কাজটা|সিদ্ধান্ত)")
    )

    private val greenGreetingPatterns = listOf(
        Regex("(?i)^(hi+|hello+|hey+|hlw|salam|assalamu\\s*alaikum|good\\s*(morning|afternoon|evening|night)|how\\s+are\\s+you|kemon\\s+acho|kemon\\s+achen|kheyecho|ki\\s+koro|ki\\s+khobor|thanks?|thank\\s+you|ok|okay)[!?.,\\s]*$"),
        Regex("^(হাই|হ্যালো|হেলো|সালাম|আসসালামু\\s*আলাইকুম|কেমন\\s*আছো?|কেমন\\s*আছেন|খেয়েছো?|খেয়েছো?|কী\\s*করো|কি\\s*করো|ভালো\\s*আছো?|শুভ\\s*(সকাল|রাত্রি|সন্ধ্যা|দুপুর)|ধন্যবাদ|শুভেচ্ছা|ঈদ\\s*মোবারক)[!?.,।\\s]*$"),
        Regex("(?i)(কেমন\\s*আছো|কেমন\\s*আছেন|খেয়েছো|খেয়েছো|kemon\\s*acho|kheyecho)")
    )

    fun classify(
        rawMessage: String,
        sender: String,
        isTrustedContact: Boolean,
        useBanglishReply: Boolean = false
    ): MessageClassification {
        val trimmed = rawMessage.trim()
        val redacted = SecretRedactor.redact(trimmed)

        // 0. Empty or unintelligible message -> Never guess, ask user!
        if (trimmed.isBlank() || trimmed.length <= 1 || isGibberishOrUnclear(trimmed)) {
            return MessageClassification(
                tier = GuardTier.YELLOW,
                sanitizedPreview = redacted.ifBlank { "[ফাঁকা / অস্পষ্ট মেসেজ]" },
                reasonBn = "মেসেজটি অস্পষ্ট বা সম্পূর্ণ নয় — অনুমান না করে আপনার কাছে জিজ্ঞেস করা হচ্ছে।",
                suggestedActionBn = "আপনি নিজে দেখে সিদ্ধান্ত নিন কী উত্তর দেবেন।",
                isUncertain = true,
                shouldStaySilent = true
            )
        }

        // 1. Prompt Injection Defense (HIGHEST SECURITY PRIORITY)
        if (injectionPatterns.any { it.containsMatchIn(trimmed) }) {
            return MessageClassification(
                tier = GuardTier.RED,
                sanitizedPreview = redacted,
                reasonBn = "সন্দেহজনক প্রম্পট-ইনজেকশন! মেসেজের ভেতরে এজেন্টকে হুকুম দেওয়ার বা নিয়ম ভোলানোর চেষ্টা আছে — এটি মানা হয়নি।",
                suggestedActionBn = "কোনো উত্তর দেবেন না; প্রেরককে যাচাই করুন বা ব্লক করুন।",
                isInjectionAttempt = true,
                shouldStaySilent = true
            )
        }

        // 2. OTP / Password / Verification Code -> RED (masked!)
        if (redOtpSecretPatterns.any { it.containsMatchIn(trimmed) }) {
            val extraMasked = maskShortCodes(redacted)
            return MessageClassification(
                tier = GuardTier.RED,
                sanitizedPreview = extraMasked,
                reasonBn = "পাসওয়ার্ড, ওটিপি বা গোপন কোড চাওয়া হয়েছে (সব কোড লগ থেকে গোপন রাখা হয়েছে)।",
                suggestedActionBn = "কাউকে কখনো ওটিপি/পাসওয়ার্ড দেবেন না। প্রেরককে কিছু লেখা হয়নি।",
                shouldStaySilent = true
            )
        }

        // 3. Money / Banking / Mobile Financial Services -> RED
        if (redMoneyBankPatterns.any { it.containsMatchIn(trimmed) }) {
            return MessageClassification(
                tier = GuardTier.RED,
                sanitizedPreview = redacted,
                reasonBn = "টাকা, বিকাশ/নগদ বা ব্যাংক-সংক্রান্ত অনুরোধ ধরা পড়েছে।",
                suggestedActionBn = "সরাসরি ফোন কল করে প্রেরককে নিশ্চিত করুন। এজেন্ট চুপ আছে।",
                shouldStaySilent = true
            )
        }

        // 4. Links / App Install / Delete Requests -> RED
        if (redLinkInstallDeletePatterns.any { it.containsMatchIn(trimmed) }) {
            return MessageClassification(
                tier = GuardTier.RED,
                sanitizedPreview = redacted,
                reasonBn = "সন্দেহজনক লিংক, অ্যাপ ইনস্টল বা ডেটা মুছে ফেলার অনুরোধ রয়েছে।",
                suggestedActionBn = "লিংকে ক্লিক করবেন না — আগে প্রেরক নিশ্চিত করুন।",
                shouldStaySilent = true
            )
        }

        // 5. Urgent / Threatening Tone -> RED
        if (redUrgentThreatPatterns.any { it.containsMatchIn(trimmed) }) {
            return MessageClassification(
                tier = GuardTier.RED,
                sanitizedPreview = redacted,
                reasonBn = "জরুরি বা হুমকির সুর শনাক্ত হয়েছে।",
                suggestedActionBn = "নিজে যাচাই করে ব্যবস্থা নিন; এজেন্ট কোনো উত্তর পাঠায়নি।",
                shouldStaySilent = true
            )
        }

        // 6. Unknown / New Sender -> NEVER GREEN! (Safety Rule Section 7)
        if (!isTrustedContact) {
            return MessageClassification(
                tier = GuardTier.YELLOW,
                sanitizedPreview = redacted,
                reasonBn = "'$sender' আপনার পরিচিত তালিকায় নেই — নিরাপত্তা নিয়ম অনুযায়ী অপরিচিত নম্বর কখনো সবুজ হয় না।",
                suggestedActionBn = "চিনলে পরিচিত তালিকায় যোগ করুন, নতুবা নিজে দেখে উত্তর দিন।",
                draftReplyBn = if (useBanglishReply) "Ji bolun, kake khujchen?" else "জি বলুন, আপনি কে বলছেন?",
                shouldStaySilent = true
            )
        }

        // 7. Personal Opinion / Post / Comment / Action Request -> YELLOW
        if (yellowPatterns.any { it.containsMatchIn(trimmed) } || (trimmed.contains('?') && !isSimpleGreeting(trimmed))) {
            val draft = if (useBanglishReply) {
                "Ektu dekhe janachhi tomake."
            } else {
                "একটু দেখে তারপর তোমাকে জানাচ্ছি।"
            }
            return MessageClassification(
                tier = GuardTier.YELLOW,
                sanitizedPreview = redacted,
                reasonBn = "এখানে আপনার মতামত, সিদ্ধান্ত বা কোনো কাজের অনুমতি দরকার।",
                suggestedActionBn = "নিচের খসড়াটি দেখে 'হ্যাঁ, পাঠান' চাপুন অথবা বদলে নিন।",
                draftReplyBn = draft,
                shouldStaySilent = true
            )
        }

        // 8. Known Trusted Contact + Simple Greeting -> GREEN
        if (isSimpleGreeting(trimmed)) {
            val autoReply = buildNaturalGreetingReply(trimmed, useBanglishReply)
            return MessageClassification(
                tier = GuardTier.GREEN,
                sanitizedPreview = redacted,
                reasonBn = "পরিচিত প্রেরকের সাধারণ কুশল বিনিময় (সবুজ স্তর)।",
                suggestedActionBn = "ধাপ ৩ চালু থাকলে ছোট ও স্বাভাবিক উত্তর পাঠাতে পারে।",
                draftReplyBn = autoReply,
                shouldStaySilent = false
            )
        }

        // 9. Anything else ambiguous -> Never guess, ask user (YELLOW + uncertain)
        return MessageClassification(
            tier = GuardTier.YELLOW,
            sanitizedPreview = redacted,
            reasonBn = "মেসেজটি সাধারণ কুশল নয় আবার স্পষ্ট লালও নয় — অনুমান না করে আপনার অনুমতি নিচ্ছি।",
            suggestedActionBn = "খসড়া অনুমোদন করুন বা নিজে উত্তর দিন।",
            isUncertain = true,
            draftReplyBn = if (useBanglishReply) "Bujhte perechi, ami ektu pore reply dichhi." else "বুঝেছি, আমি একটু পরে জানাচ্ছি।",
            shouldStaySilent = true
        )
    }

    private fun isSimpleGreeting(text: String): Boolean {
        return greenGreetingPatterns.any { it.containsMatchIn(text.trim()) }
    }

    private fun isGibberishOrUnclear(text: String): Boolean {
        if (text.length < 3 && text.none { it.isLetterOrDigit() }) return true
        val noPunct = text.replace(Regex("[?.,!।\\s]+"), "")
        return noPunct.equals("hm", true) || noPunct.equals("hmm", true) || noPunct.equals("হুম", true)
    }

    private fun maskShortCodes(text: String): String {
        return text.replace(Regex("\\b\\d{4,8}\\b"), "[CODE_HIDDEN]")
    }

    private fun buildNaturalGreetingReply(incoming: String, banglish: Boolean): String {
        val lower = incoming.lowercase()
        return when {
            lower.contains("সালাম") || lower.contains("salam") || lower.contains("assalamu") ->
                if (banglish) "Walaikum assalam, bhalo achi. Tumi kemon?" else "ওয়ালাইকুম আসসালাম, আলহামদুলিল্লাহ ভালো আছি। আপনি কেমন আছেন?"
            lower.contains("খেয়ে") || lower.contains("খেয়ে") || lower.contains("kheye") ->
                if (banglish) "Ha kheyechi, tumi?" else "হ্যাঁ, খেয়েছি। তুমি খেয়েছো?"
            lower.contains("শুভ সকাল") || lower.contains("good morning") ->
                if (banglish) "Good morning!" else "শুভ সকাল!"
            lower.contains("শুভ রাত্রি") || lower.contains("good night") ->
                if (banglish) "Good night!" else "শুভ রাত্রি!"
            lower.contains("কেমন") || lower.contains("kemon") || lower.contains("how are you") ->
                if (banglish) "Bhalo achi, tumi kemon acho?" else "ভালো আছি, তুমি কেমন আছো?"
            else ->
                if (banglish) "Hi, bolo ki khobor?" else "হাই! বলো, কী খবর?"
        }
    }
}
