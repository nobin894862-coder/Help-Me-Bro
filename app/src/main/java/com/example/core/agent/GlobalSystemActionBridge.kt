package com.example.core.agent

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.net.Uri
import android.os.Build
import android.provider.Settings
import com.example.core.safety.SecretRedactor
import com.example.core.safety.SensitiveAppGuard
import java.util.Locale

enum class ZoneType {
    BUTTON,
    INPUT,
    CHART_SUPPORT,
    CHART_RESISTANCE,
    MODAL,
    SCROLLABLE
}

/**
 * Dynamic visual overlay box rendered over third-party apps in a pass-through Compose window.
 * If [isNormalized1000] is true, coordinates are in 0..1000 relative screen space;
 * otherwise they are screen pixel bounds derived directly from AccessibilityNodeInfo.
 */
data class OverlayZoneMarker(
    val id: String,
    val label: String,
    val zoneType: ZoneType,
    val left: Float,
    val top: Float,
    val right: Float,
    val bottom: Float,
    val isNormalized1000: Boolean = false,
    val confidence: String = "নিশ্চিত"
)

sealed interface AgentCommandIntent {
    data class Scroll(val forward: Boolean) : AgentCommandIntent
    data class ClickElement(val targetLabel: String) : AgentCommandIntent
    data class AdjustBrightness(val deltaPercent: Int) : AgentCommandIntent
    data class AdjustVolume(val deltaPercent: Int) : AgentCommandIntent
    data object OpenWifiPanel : AgentCommandIntent
    data object DualCameraScan : AgentCommandIntent
    data class OpenApp(val appQuery: String) : AgentCommandIntent
    data class OpenAppAndScroll(val appQuery: String, val forward: Boolean) : AgentCommandIntent
    data class ComposeWhatsAppMessage(val recipientQuery: String, val messageText: String) : AgentCommandIntent
    data class RunRoutineMacro(val macro: RoutineMacro) : AgentCommandIntent
    data class TranslateScreen(val query: String = "") : AgentCommandIntent
    data class RecallScreenMemory(val query: String = "") : AgentCommandIntent
    data class Correction(val text: String) : AgentCommandIntent
}

object AgentCommandRouter {

    private val quotedClickRegex = Regex("['\"]([^'\"]{2,40})['\"]")
    private val enSendWhatsAppRegex = Regex(
        "(?i)(?:send|message|msg|text)\\s+(?:['\"]([^'\"]+)['\"]|(.+?))\\s+(?:to)\\s+([A-Za-z0-9._\\s\\u0980-\\u09FF]{2,32}?)(?:\\s+(?:on|via|in)\\s+(?:whatsapp|wa))?$"
    )
    private val enWhatsAppToRegex = Regex(
        "(?i)(?:open\\s+)?(?:whatsapp|wa)\\s+(?:and\\s+)?(?:send|message|msg|text)\\s+([A-Za-z0-9._\\s\\u0980-\\u09FF]{2,28}?)\\s+['\"]?([^'\"]{2,160})['\"]?$"
    )
    private val bnWhatsAppRegex = Regex(
        "(?i)(?:হোয়াটসঅ্যাপ|হোয়াটসঅ্যাপ|ওয়াটসঅ্যাপ|whatsapp|wa).*?(?:খুলে|ওপেন করে|খোলো|গিয়ে|গিয়ে|এ|তে)?\\s*([A-Za-z0-9\\u0980-\\u09FF]+(?:\\s+[A-Za-z0-9\\u0980-\\u09FF]+){0,2}?)কে\\s+(.+?)\\s*(?:পাঠাও|পাঠিয়ে দাও|পাঠিয়ে দাও|মেসেজ দাও|লিখে দাও|বলো|লিখো|সেন্ড করো)"
    )
    private val bnWhatsAppRecipientFirstRegex = Regex(
        "(?i)([A-Za-z0-9\\u0980-\\u09FF]+(?:\\s+[A-Za-z0-9\\u0980-\\u09FF]+){0,2}?)কে\\s+(?:হোয়াটসঅ্যাপ|হোয়াটসঅ্যাপ|ওয়াটসঅ্যাপ|whatsapp|wa)(?:[-\\s]*(?:এ|তে))?\\s+(.+?)\\s*(?:পাঠাও|পাঠিয়ে দাও|পাঠিয়ে দাও|মেসেজ দাও|লিখে দাও|বলো|লিখো|সেন্ড করো)"
    )

    /**
     * Parses spoken or typed Bengali/English instructions into structured intents.
     * Unmatched instructions safely become collaborative Correction rules.
     */
    fun parseCommandIntent(rawInput: String): AgentCommandIntent {
        val redacted = SecretRedactor.redact(rawInput.trim())
        val lower = redacted.lowercase(Locale.ROOT)

        // 0. Saved / Built-in Voice Routine Macros ("মর্নিং ব্রিফিং", "ইভনিং চেক", custom shortcuts)
        RoutineMacroManager.findMatchingMacro(redacted)?.let { macro ->
            return AgentCommandIntent.RunRoutineMacro(macro)
        }

        // 0.2 Encrypted 7-day Screen Memory lookup ("আগে কী দেখেছিলাম?", "what did I see earlier")
        if (containsAny(
                lower,
                "আগে কী দেখেছিলাম", "আগে কি দেখেছিলাম", "গতকাল কী দেখেছিলাম", "গতকাল কি দেখেছিলাম",
                "স্ক্রিন মেমোরি", "আগের স্ক্রিন", "earlier screen", "what did i see", "screen memory", "remember screen"
            )
        ) {
            return AgentCommandIntent.RecallScreenMemory(redacted)
        }

        // 0.4 Bengali Screen / Document Translator ("বাংলায় অনুবাদ করো", "বাংলায় পড়ে শোনাও", "translate screen")
        if (containsAny(
                lower,
                "বাংলায় অনুবাদ", "বাংলায় অনুবাদ", "বাংলায় পড়ে শোনাও", "বাংলায় পড়ে শোনাও",
                "বাংলায় বুঝিয়ে বলো", "বাংলায় বুঝিয়ে বলো", "translate screen", "read in bangla",
                "translate this", "read document", "ডকুমেন্ট পড়ো", "বিল পড়ো", "এটার মানে বাংলায়"
            )
        ) {
            return AgentCommandIntent.TranslateScreen(redacted)
        }

        // 0.6 Natural follow-up scroll ("আরেকটু নিচে যাও", "scroll more")
        if (FollowUpContextMemory.isFollowUpScrollPhrase(lower)) {
            val scrollUp = containsAny(lower, "উপর", "ওপর", "up", "back")
            return AgentCommandIntent.Scroll(forward = !scrollUp)
        }

        // 1. WhatsApp assisted message compose (stops strictly before Send for approval!)
        val mentionsWhatsApp = containsAny(
            lower,
            "whatsapp", "হোয়াটসঅ্যাপ", "হোয়াটসঅ্যাপ", "ওয়াটসঅ্যাপ"
        )
        if (mentionsWhatsApp && containsAny(lower, "পাঠাও", "পাঠিয়ে", "পাঠিয়ে", "মেসেজ", "সেন্ড", "send", "message", "msg", "text")) {
            bnWhatsAppRegex.find(redacted)?.let { m ->
                val recipient = cleanRecipient(m.groupValues[1])
                val message = m.groupValues[2].trim().trim('\'', '"')
                if (recipient.length >= 2 && message.isNotEmpty()) {
                    return AgentCommandIntent.ComposeWhatsAppMessage(recipient, message)
                }
            }
            bnWhatsAppRecipientFirstRegex.find(redacted)?.let { m ->
                val recipient = cleanRecipient(m.groupValues[1])
                val message = m.groupValues[2].trim().trim('\'', '"')
                if (recipient.length >= 2 && message.isNotEmpty()) {
                    return AgentCommandIntent.ComposeWhatsAppMessage(recipient, message)
                }
            }
            enSendWhatsAppRegex.find(redacted)?.let { m ->
                val msg = (m.groupValues[1].ifBlank { m.groupValues[2] }).trim().trim('\'', '"')
                val recipient = cleanRecipient(m.groupValues[3])
                if (recipient.length >= 2 && msg.isNotEmpty()) {
                    return AgentCommandIntent.ComposeWhatsAppMessage(recipient, msg)
                }
            }
            enWhatsAppToRegex.find(redacted)?.let { m ->
                val recipient = cleanRecipient(m.groupValues[1])
                val msg = m.groupValues[2].trim().trim('\'', '"')
                if (recipient.length >= 2 && msg.isNotEmpty()) {
                    return AgentCommandIntent.ComposeWhatsAppMessage(recipient, msg)
                }
            }
        }

        // 2. Dual-stream Camera + Screen (ignore plain "camera open" so app launcher handles it)
        val hasOpenVerb = containsAny(lower, "ওপেন", "খোলো", "খোল", "চালু করো", "open", "launch", "start")
        val hasScrollVerb = containsAny(lower, "স্ক্রল", "scroll", "নিচের ফিড", "ফিড দেখা")
        val mentionsCamera = containsAny(
            lower,
            "ক্যামেরা", "camera", "ডুয়াল স্ক্যান", "dual scan", "dual stream", "ক্যামেরা দিয়ে"
        )
        if (mentionsCamera && !(hasOpenVerb && !containsAny(lower, "দিয়ে", "দিয়ে", "স্ক্যান", "scan", "screen", "স্ক্রিন", "ডুয়াল", "dual", "একসাথে"))) {
            return AgentCommandIntent.DualCameraScan
        }

        // 3. WiFi / Internet panel
        if (
            containsAny(
                lower,
                "wifi", "wi-fi", "ওয়াইফাই", "ওয়াইফাই", "ইন্টারনেট প্যানেল", "internet panel"
            ) && containsAny(
                lower,
                "খোল", "অন", "অফ", "বন্ধ", "চালু", "টগল", "open", "toggle", "on", "off", "panel", "setting", "সেটিং"
            )
        ) {
            return AgentCommandIntent.OpenWifiPanel
        }

        // 4. Brightness control
        if (containsAny(lower, "ব্রাইটনেস", "আলো", "brightness")) {
            val down = containsAny(lower, "কমা", "কম", "নিচু", "dim", "down", "decrease", "lower", "reduce")
            val up = containsAny(lower, "বাড়া", "বাড়া", "বেশি", "up", "increase", "bright", "raise")
            if (down || up) {
                return AgentCommandIntent.AdjustBrightness(if (down) -20 else 20)
            }
        }

        // 5. Volume control
        if (containsAny(lower, "ভলিউম", "সাউন্ড", "আওয়াজ", "volume", "sound")) {
            val down = containsAny(lower, "কমা", "কম", "মিউট", "down", "decrease", "lower", "mute", "reduce")
            val up = containsAny(lower, "বাড়া", "বাড়া", "বেশি", "up", "increase", "louder", "raise")
            if (down || up) {
                return AgentCommandIntent.AdjustVolume(if (down) -20 else 20)
            }
        }

        // 6. Compound Open App + Scroll (e.g. "ফেসবুক ওপেন করে নিচে স্ক্রল করো")
        if (hasOpenVerb && hasScrollVerb) {
            val appQuery = extractAppQuery(redacted)
            if (appQuery.length >= 2) {
                val scrollUp = containsAny(lower, "উপর", "ওপর", "পেছন", "up", "back", "previous")
                return AgentCommandIntent.OpenAppAndScroll(appQuery = appQuery, forward = !scrollUp)
            }
        }

        // 7. Universal Open App (e.g. "ফেসবুক ওপেন করো", "open YouTube")
        if (hasOpenVerb) {
            val appQuery = extractAppQuery(redacted)
            if (appQuery.length >= 2) {
                return AgentCommandIntent.OpenApp(appQuery)
            }
        }

        // 8. Dynamic UI Scroll
        if (hasScrollVerb) {
            val scrollUp = containsAny(lower, "উপর", "ওপর", "পেছন", "up", "back", "previous")
            return AgentCommandIntent.Scroll(forward = !scrollUp)
        }

        // 9. Dynamic UI Click / Tap
        if (containsAny(lower, "ক্লিক", "ট্যাপ", "চাপো", "click", "tap", "press")) {
            val quoted = quotedClickRegex.find(redacted)?.groupValues?.getOrNull(1)?.trim()
            val cleaned = if (!quoted.isNullOrBlank()) {
                quoted
            } else {
                redacted
                    .replace(Regex("(?i)\\b(click|tap|press|on|the|button)\\b"), "")
                    .replace(Regex("(ক্লিক|ট্যাপ|চাপো|করো|দাও|বাটন|বাটনে)"), "")
                    .trim()
            }
            if (cleaned.length >= 2) {
                return AgentCommandIntent.ClickElement(cleaned)
            }
        }

        return AgentCommandIntent.Correction(redacted)
    }

    private fun extractAppQuery(text: String): String {
        val canonical = InstalledAppLauncher.canonicalAppKey(text)
        if (canonical != null) return canonical
        return text
            .replace(Regex("(?i)\\b(open|launch|start|app|the|my|please|and|scroll|down|up|feed|show|me)\\b"), " ")
            .replace(Regex("(আমার|একটু|ওপেন|খুলে|খোলো|খোল|চালু|করে|করো|দাও|অ্যাপ|অ্যাপটি|টি|টা|নিচে|উপরে|ওপরে|স্ক্রল|ফিড|গুলো|দেখাও|দেখাবে|দেখো)"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun cleanRecipient(raw: String): String {
        return raw
            .replace(Regex("(?i)\\bwhatsapp\\b"), " ")
            .replace(Regex("(আমার|ওপেন|খুলে|খোলো|করে|বন্ধু|ফ্রেন্ড|ফ্রেন্ডকে|গিয়ে|গিয়ে|এবং|তার|তাকে|হোয়াটসঅ্যাপ|হোয়াটসঅ্যাপ|ওয়াটসঅ্যাপ)"), " ")
            .replace(Regex("\\s+"), " ")
            .trim()
    }

    private fun containsAny(text: String, vararg tokens: String): Boolean {
        return tokens.any { text.contains(it) }
    }
}

data class SystemActionResult(
    val success: Boolean,
    val messageBn: String,
    val messageEn: String
)

/**
 * Global System Action Bridge for zero-trust approved device controls:
 * - Brightness: direct WRITE_SETTINGS adjustment with safe Settings fallback if ungranted.
 * - Volume: direct AudioManager STREAM_MUSIC adjustment.
 * - WiFi/Internet: compliant Android 10+ Settings.Panel.ACTION_INTERNET_CONNECTIVITY.
 */
object GlobalSystemActionBridge {

    fun adjustBrightness(context: Context, deltaPercent: Int): SystemActionResult {
        val appCtx = context.applicationContext
        if (!Settings.System.canWrite(appCtx)) {
            return try {
                val intent = Intent(
                    Settings.ACTION_MANAGE_WRITE_SETTINGS,
                    Uri.parse("package:${appCtx.packageName}")
                ).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                appCtx.startActivity(intent)
                SystemActionResult(
                    success = false,
                    messageBn = "ব্রাইটনেস সরাসরি বদলাতে 'Modify System Settings' অনুমতি দিন। সেটিংস পাতা খোলা হয়েছে।",
                    messageEn = "Grant 'Modify System Settings' permission to adjust brightness directly. Settings opened."
                )
            } catch (_: Exception) {
                SystemActionResult(
                    success = false,
                    messageBn = "ব্রাইটনেস সেটিংস খোলা যায়নি।",
                    messageEn = "Unable to open brightness settings."
                )
            }
        }

        return try {
            Settings.System.putInt(
                appCtx.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS_MODE,
                Settings.System.SCREEN_BRIGHTNESS_MODE_MANUAL
            )
            val current = Settings.System.getInt(
                appCtx.contentResolver,
                Settings.System.SCREEN_BRIGHTNESS,
                128
            )
            val deltaRaw = (deltaPercent * 255) / 100
            val next = (current + deltaRaw).coerceIn(15, 255)
            Settings.System.putInt(appCtx.contentResolver, Settings.System.SCREEN_BRIGHTNESS, next)
            val nextPct = (next * 100) / 255
            SystemActionResult(
                success = true,
                messageBn = "ব্রাইটনেস $nextPct%-এ পরিবর্তন করা হয়েছে।",
                messageEn = "Brightness adjusted to $nextPct%."
            )
        } catch (e: Exception) {
            SystemActionResult(
                success = false,
                messageBn = "ব্রাইটনেস পরিবর্তন ব্যর্থ: ${SecretRedactor.redact(e.localizedMessage.orEmpty())}",
                messageEn = "Failed to change brightness: ${SecretRedactor.redact(e.localizedMessage.orEmpty())}"
            )
        }
    }

    fun adjustVolume(context: Context, deltaPercent: Int): SystemActionResult {
        return try {
            val audio = context.getSystemService(Context.AUDIO_SERVICE) as AudioManager
            val max = audio.getStreamMaxVolume(AudioManager.STREAM_MUSIC).coerceAtLeast(1)
            val current = audio.getStreamVolume(AudioManager.STREAM_MUSIC)
            val step = ((deltaPercent / 100f) * max).toInt().let {
                if (it == 0) (if (deltaPercent >= 0) 1 else -1) else it
            }
            val next = (current + step).coerceIn(0, max)
            audio.setStreamVolume(AudioManager.STREAM_MUSIC, next, AudioManager.FLAG_SHOW_UI)
            val nextPct = (next * 100) / max
            SystemActionResult(
                success = true,
                messageBn = "মিডিয়া ভলিউম $nextPct%-এ সেট করা হয়েছে।",
                messageEn = "Media volume set to $nextPct%."
            )
        } catch (e: Exception) {
            SystemActionResult(
                success = false,
                messageBn = "ভলিউম পরিবর্তন ব্যর্থ: ${SecretRedactor.redact(e.localizedMessage.orEmpty())}",
                messageEn = "Failed to adjust volume: ${SecretRedactor.redact(e.localizedMessage.orEmpty())}"
            )
        }
    }

    fun openWifiPanel(context: Context): SystemActionResult {
        return try {
            val intent = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.Q) {
                Intent(Settings.Panel.ACTION_INTERNET_CONNECTIVITY)
            } else {
                Intent(Settings.ACTION_WIFI_SETTINGS)
            }.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            context.startActivity(intent)
            SystemActionResult(
                success = true,
                messageBn = "WiFi ও ইন্টারনেট কন্ট্রোল প্যানেল খোলা হয়েছে।",
                messageEn = "Opened the WiFi & Internet panel."
            )
        } catch (_: Exception) {
            try {
                context.startActivity(
                    Intent(Settings.ACTION_WIFI_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                )
                SystemActionResult(
                    success = true,
                    messageBn = "WiFi সেটিংস খোলা হয়েছে।",
                    messageEn = "Opened WiFi settings."
                )
            } catch (_: Exception) {
                SystemActionResult(
                    success = false,
                    messageBn = "WiFi প্যানেল খোলা যায়নি।",
                    messageEn = "Unable to open WiFi panel."
                )
            }
        }
    }

    /**
     * Converts live Accessibility semantic nodes into clean visual marker bounds.
     * Strictly returns empty list on sensitive banking/payment apps.
     */
    fun buildZonesFromSemanticScreen(model: SemanticScreenModel?): List<OverlayZoneMarker> {
        if (model == null || SensitiveAppGuard.isSensitivePackage(model.packageName)) {
            return emptyList()
        }
        return model.elements
            .filter { el ->
                el.bounds.isVisibleOnScreen &&
                    el.bounds.width >= 36 &&
                    el.bounds.height >= 28 &&
                    el.label.isNotBlank() &&
                    el.role != SemanticRole.TEXT_LABEL &&
                    el.role != SemanticRole.LIST_CONTAINER
            }
            .take(10)
            .mapIndexed { idx, el ->
                val zType = when (el.role) {
                    SemanticRole.BUTTON, SemanticRole.LINK_OR_TAB -> ZoneType.BUTTON
                    SemanticRole.TEXT_INPUT -> ZoneType.INPUT
                    SemanticRole.MODAL_DIALOG -> ZoneType.MODAL
                    SemanticRole.SCROLLABLE -> ZoneType.SCROLLABLE
                    else -> ZoneType.BUTTON
                }
                OverlayZoneMarker(
                    id = "ui_${el.semanticId}_$idx",
                    label = SecretRedactor.redact(el.label).take(18),
                    zoneType = zType,
                    left = el.bounds.left.toFloat(),
                    top = el.bounds.top.toFloat(),
                    right = el.bounds.right.toFloat(),
                    bottom = el.bounds.bottom.toFloat(),
                    isNormalized1000 = false,
                    confidence = "নিশ্চিত"
                )
            }
    }
}
