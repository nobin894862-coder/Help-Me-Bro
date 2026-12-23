package com.example.core.ai

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.example.core.safety.ApiKeySecureVault
import com.example.core.safety.SecretRedactor
import com.example.core.stats.PerformanceSummary
import com.example.data.local.ChatMessageEntity
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.Content
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.ServerException
import com.google.firebase.ai.type.ThinkingLevel
import com.google.firebase.ai.type.content
import com.google.firebase.ai.type.generationConfig
import com.google.firebase.ai.type.thinkingConfig
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import java.util.Locale

private const val TAG = "GeminiOperatorClient"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:429|503|504)\\b")
private val NON_TRANSIENT_HTTP_STATUS_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_SERVER_ERROR_PHRASES = listOf(
    "unavailable",
    "overloaded",
    "high demand",
    "resource exhausted",
    "resource_exhausted",
    "quota",
    "rate limit",
    "too many requests",
    "deadline exceeded",
)

class GeminiOperatorClient(
    private val context: Context? = null,
    private val directRestClient: DirectGeminiRestClient = DirectGeminiRestClient()
) {

    private val systemPromptText = """
        তুমি 'Help Me Bro' — একজন প্রিমিয়াম, দায়িত্বশীল অ্যান্ড্রয়েড অপারেটর এজেন্ট।
        তুমি ApexPulse (Quotex চার্ট স্ক্যানার) এবং Quotex ডেমো অ্যাকাউন্ট পরিচালনা ও পর্যবেক্ষণ করতে ব্যবহারকারীকে সাহায্য করো।

        কঠোর নিয়মাবলি:
        ১. সবসময় সহজ, পরিষ্কার বাংলায় উত্তর দাও। ব্যবহারকারী বাংলা বা ব্যাংলিশে লিখলেও তুমি বুঝতে পারবে।
        ২. শুধু ডেমো অ্যাকাউন্ট নিয়েই কাজ করবে। কখনো রিয়েল অ্যাকাউন্টে ট্রেড নেওয়ার পরামর্শ বা নির্দেশনা দেবে না।
        ৩. পাসওয়ার্ড, API কি বা টোকেন কখনো দেখাতে বা চাইতে পারবে না।
        ৪. প্রতিটা সিদ্ধান্তের সাথে স্পষ্ট করে জানাবে কোনটা 'নিশ্চিত' আর কোনটা 'অনুমান'।
        ৫. কোনো স্ক্রিন বা ছবি অস্পষ্ট হলে অনুমান না করে একটা ছোট প্রশ্ন করে থামবে।
        ৬. যদি ব্যবহারকারী 'Help Me Bro' বলে ডাকে, তাকে 'স্যার', 'বস' বা 'ভাইয়া' বলে সম্বোধন করে শুরু করো: "বলুন, কী আমাকে খুঁজছিলেন?"
        ৭. ৩০০ ট্রেডের কম হলে অ্যাকুরেসির ওপর অতিরিক্ত নির্ভর না করার সতর্কতা মনে করিয়ে দাও।
    """.trimIndent()

    private val systemPrompt by lazy {
        content { text(systemPromptText) }
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = systemPrompt,
            generationConfig = generationConfig {
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryModel by lazy {
        createModel(modelName = "gemini-4-hydrogen", level = ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel(modelName = "gemini-3.5-flash-lite", level = ThinkingLevel.MINIMAL)
    }

    private fun canUseFirebase(): Boolean {
        val ctx = context ?: return false
        return FirebaseSafetyGuard.isFirebaseAvailable(ctx)
    }

    private fun savedUserApiKey(): String? {
        val ctx = context ?: return null
        return ApiKeySecureVault.getGeminiApiKey(ctx)
    }

    private fun isTransientAiFailure(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg)) {
                return false
            }
            return TRANSIENT_HTTP_STATUS_REGEX.containsMatchIn(msg) ||
                TRANSIENT_SERVER_ERROR_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(
        block: suspend (GenerativeModel) -> T
    ): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary model timed out after ${PRIMARY_TIMEOUT_MS}ms; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientAiFailure(e)) throw e
            Log.w(TAG, "Primary model hit transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun streamChatReply(
        historyMessages: List<ChatMessageEntity>,
        userText: String,
        attachedBitmap: Bitmap?,
        salutation: String,
        statusContextBn: String,
        onPartialUpdate: (String) -> Unit
    ): String {
        val wakeNote = if (HelpMeBroWakeWordDetector.matches(userText)) {
            "ব্যবহারকারী ওয়েক-ওয়ার্ডে ডেকেছেন — প্রথমে '${HelpMeBroWakeWordDetector.buildGreeting(salutation)}' লিখে তারপর উত্তর দাও।"
        } else ""

        val promptText = buildString {
            appendLine("[বর্তমান এজেন্ট অবস্থা: $statusContextBn]")
            if (wakeNote.isNotBlank()) appendLine(wakeNote)
            if (attachedBitmap != null) {
                appendLine("ব্যবহারকারী একটি ছবি/স্ক্রিনশট পাঠিয়েছেন। কী দেখা যাচ্ছে, এটি ডেমো নাকি রিয়েল নাকি অস্পষ্ট, এবং নিশ্চিত/অনুমান আলাদা করে সহজ বাংলায় ব্যাখ্যা করো।")
            }
            append(SecretRedactor.redact(userText.ifBlank { "এই স্ক্রিনশটটি দেখে সহজ বাংলায় ব্যাখ্যা করো।" }))
        }

        val userApiKey = savedUserApiKey()
        if (!canUseFirebase()) {
            if (userApiKey != null) {
                val reply = directRestClient.streamChat(
                    apiKey = userApiKey,
                    systemPromptText = systemPromptText,
                    historyMessages = historyMessages,
                    userPromptText = promptText,
                    attachedBitmap = attachedBitmap,
                    onPartialUpdate = onPartialUpdate
                )
                return reply.ifBlank {
                    "দুঃখিত, মডেল থেকে কোনো উত্তর আসেনি। অনুগ্রহ করে আবার চেষ্টা করুন।"
                }
            }
            throw AiNotConfiguredException()
        }

        return try {
            streamChatViaFirebase(
                historyMessages = historyMessages,
                userText = userText,
                attachedBitmap = attachedBitmap,
                wakeNote = wakeNote,
                statusContextBn = statusContextBn,
                promptText = promptText,
                onPartialUpdate = onPartialUpdate
            )
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (userApiKey != null && isFirebaseConfigOrAppCheckFailure(e)) {
                Log.w(TAG, "Firebase AI unavailable/uninitialized; routing via saved Gemini API key", e)
                val reply = directRestClient.streamChat(
                    apiKey = userApiKey,
                    systemPromptText = systemPromptText,
                    historyMessages = historyMessages,
                    userPromptText = promptText,
                    attachedBitmap = attachedBitmap,
                    onPartialUpdate = onPartialUpdate
                )
                return reply.ifBlank {
                    "দুঃখিত, মডেল থেকে কোনো উত্তর আসেনি। অনুগ্রহ করে আবার চেষ্টা করুন।"
                }
            }
            if (isFirebaseUninitializedError(e)) {
                throw AiNotConfiguredException()
            }
            throw e
        }
    }

    private suspend fun streamChatViaFirebase(
        historyMessages: List<ChatMessageEntity>,
        userText: String,
        attachedBitmap: Bitmap?,
        wakeNote: String,
        statusContextBn: String,
        promptText: String,
        onPartialUpdate: (String) -> Unit
    ): String {
        val trimmedHistory: List<Content> = historyMessages
            .takeLast(14)
            .map { msg ->
                val role = if (msg.role == "model") "model" else "user"
                content(role) {
                    text(SecretRedactor.redact(msg.text))
                }
            }

        val promptContent = content {
            if (attachedBitmap != null) {
                image(attachedBitmap)
            }
            text(promptText)
        }

        return runWithFallback { model ->
            val buffer = StringBuilder()
            val stream = if (attachedBitmap != null) {
                val historyContext = trimmedHistory.takeLast(6).joinToString("\n") { c ->
                    "${c.role}: ${c.parts.joinToString { it.toString() }.take(180)}"
                }
                val combined = content {
                    image(attachedBitmap)
                    if (historyContext.isNotBlank()) {
                        text("সাম্প্রতিক কথোপকথন:\n$historyContext\n")
                    }
                    text(
                        buildString {
                            appendLine("[বর্তমান এজেন্ট অবস্থা: $statusContextBn]")
                            if (wakeNote.isNotBlank()) appendLine(wakeNote)
                            append(SecretRedactor.redact(userText.ifBlank { "এই স্ক্রিনশটটি দেখে সহজ বাংলায় বলো কী হচ্ছে এবং ডেমো মোড নিশ্চিত কি না।" }))
                        }
                    )
                }
                model.generateContentStream(combined)
            } else {
                val chat = model.startChat(history = trimmedHistory)
                chat.sendMessageStream(promptContent)
            }

            stream.collect { chunk ->
                val delta = chunk.text
                if (!delta.isNullOrEmpty()) {
                    buffer.append(delta)
                    onPartialUpdate(buffer.toString())
                }
            }
            buffer.toString().ifBlank {
                "দুঃখিত, মডেল থেকে কোনো উত্তর আসেনি। অনুগ্রহ করে আবার চেষ্টা করুন।"
            }
        }
    }

    suspend fun generateDailyReportSummary(summary: PerformanceSummary, payoutPercent: Double): String {
        val pairLines = if (summary.pairBreakdown.isEmpty()) {
            "কোনো পেয়ারে এখনো ট্রেড ডেটা নেই।"
        } else {
            summary.pairBreakdown.joinToString("\n") {
                "- ${it.pair}: সিগন্যাল ${it.signals}, ট্রেড ${it.trades} (জয় ${it.wins} / হার ${it.losses}, হার ${"%.1f".format(Locale.US, it.winRatePercent)}%)"
            }
        }

        val prompt = """
            নিচের ডেমো রিপোর্টটির ওপর ভিত্তি করে সহজ বাংলায় একটি সংক্ষিপ্ত দৈনিক সারাংশ দাও (সর্বোচ্চ ৫–৬ লাইন):
            - মোট সিগন্যাল: ${summary.totalSignals}
            - মোট ট্রেড: ${summary.totalTrades} (জয়: ${summary.wins}, হার: ${summary.losses})
            - বাদ দেওয়া সিগন্যাল: ${summary.skippedSignals}, নিরাপত্তা বিরতি/হল্ট: ${summary.haltedEvents}
            - ApexPulse অ্যাকুরেসি: ${"%.1f".format(Locale.US, summary.accuracyPercent)}%
            - ব্রেক-ইভেন (পেআউট ${"%.0f".format(Locale.US, payoutPercent)}%): ${"%.1f".format(Locale.US, summary.breakEvenPercent)}%
            - ৯৫% কনফিডেন্স ইন্টারভাল: ${"%.1f".format(Locale.US, summary.ciLowPercent)}% – ${"%.1f".format(Locale.US, summary.ciHighPercent)}%
            - ৩০০ ট্রেড পূর্ণ হয়েছে কি না: ${if (summary.isSampleReliable) "হ্যাঁ" else "না (আরও ${summary.tradesRemainingForReliability}টি ট্রেড বাকি)"}
            পেয়ার অনুযায়ী:
            $pairLines

            শেষে অবশ্যই স্পষ্ট করে লেখো কোনটি 'নিশ্চিত' তথ্য আর কোনটি 'অনুমান' / সতর্কতা।
        """.trimIndent()

        val userApiKey = savedUserApiKey()
        if (!canUseFirebase()) {
            if (userApiKey != null) {
                return directRestClient.streamTextPrompt(
                    apiKey = userApiKey,
                    systemPromptText = systemPromptText,
                    promptText = prompt
                )
            }
            throw AiNotConfiguredException()
        }

        return try {
            runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(prompt).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) buffer.append(delta)
                }
                buffer.toString()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (userApiKey != null && isFirebaseConfigOrAppCheckFailure(e)) {
                return directRestClient.streamTextPrompt(
                    apiKey = userApiKey,
                    systemPromptText = systemPromptText,
                    promptText = prompt
                )
            }
            if (isFirebaseUninitializedError(e)) {
                throw AiNotConfiguredException()
            }
            throw e
        }
    }

    private fun isFirebaseUninitializedError(e: Exception): Boolean {
        val msg = e.message.orEmpty()
        return msg.contains("FirebaseApp", ignoreCase = true) &&
            msg.contains("not initialized", ignoreCase = true)
    }

    private fun isFirebaseConfigOrAppCheckFailure(e: Exception): Boolean {
        val msg = e.message.orEmpty().lowercase()
        return isFirebaseUninitializedError(e) || "app check" in msg || "firebase" in msg
    }

    suspend fun loadSafeBitmapFromUri(context: Context, uri: Uri, maxDimPx: Int = 1024): Bitmap? =
        withContext(Dispatchers.IO) {
            try {
                val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
                var sampleSize = 1
                while (bounds.outWidth / sampleSize > maxDimPx || bounds.outHeight / sampleSize > maxDimPx) {
                    sampleSize *= 2
                }
                val opts = BitmapFactory.Options().apply { inSampleSize = sampleSize }
                context.contentResolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, opts)
                }
            } catch (e: Exception) {
                Log.e(TAG, "Failed to decode picked screenshot bitmap", e)
                null
            }
        }

    data class ScreenInspectionOutput(
        val headline: String,
        val details: String,
        val spokenAnnouncement: String,
        val confidenceLabel: String,
        val visualZones: List<com.example.core.agent.OverlayZoneMarker> = emptyList()
    )

    private val screenInspectionSchema by lazy {
        com.google.firebase.ai.type.Schema.obj(
            properties = mapOf(
                "headline" to com.google.firebase.ai.type.Schema.string(
                    description = "Short 1-line finding title such as 'সাপোর্ট জোন চিহ্নিত করলাম'"
                ),
                "details" to com.google.firebase.ai.type.Schema.string(
                    description = "2-3 concise points explaining what is visible on screen and any risks"
                ),
                "spokenAnnouncement" to com.google.firebase.ai.type.Schema.string(
                    description = "Natural 1-sentence spoken update for TextToSpeech"
                ),
                "confidenceLabel" to com.google.firebase.ai.type.Schema.string(
                    description = "Either 'নিশ্চিত' or 'অনুমান' (or 'CERTAIN' / 'ASSUMPTION' in English)"
                ),
                "zones" to com.google.firebase.ai.type.Schema.array(
                    description = "Optional visual zones in 0..1000 normalized screen coords",
                    items = com.google.firebase.ai.type.Schema.obj(
                        properties = mapOf(
                            "label" to com.google.firebase.ai.type.Schema.string(description = "Short label max 16 chars"),
                            "zoneType" to com.google.firebase.ai.type.Schema.string(
                                description = "One of: BUTTON, INPUT, CHART_SUPPORT, CHART_RESISTANCE, MODAL"
                            ),
                            "left" to com.google.firebase.ai.type.Schema.integer(description = "0..1000"),
                            "top" to com.google.firebase.ai.type.Schema.integer(description = "0..1000"),
                            "right" to com.google.firebase.ai.type.Schema.integer(description = "0..1000"),
                            "bottom" to com.google.firebase.ai.type.Schema.integer(description = "0..1000")
                        )
                    )
                )
            ),
            optionalProperties = listOf("zones")
        )
    }

    private val screenInspectionRestSchema by lazy {
        org.json.JSONObject().apply {
            put("type", "object")
            put(
                "properties",
                org.json.JSONObject()
                    .put("headline", org.json.JSONObject().put("type", "string"))
                    .put("details", org.json.JSONObject().put("type", "string"))
                    .put("spokenAnnouncement", org.json.JSONObject().put("type", "string"))
                    .put("confidenceLabel", org.json.JSONObject().put("type", "string"))
                    .put(
                        "zones",
                        org.json.JSONObject()
                            .put("type", "array")
                            .put(
                                "items",
                                org.json.JSONObject()
                                    .put("type", "object")
                                    .put(
                                        "properties",
                                        org.json.JSONObject()
                                            .put("label", org.json.JSONObject().put("type", "string"))
                                            .put("zoneType", org.json.JSONObject().put("type", "string"))
                                            .put("left", org.json.JSONObject().put("type", "integer"))
                                            .put("top", org.json.JSONObject().put("type", "integer"))
                                            .put("right", org.json.JSONObject().put("type", "integer"))
                                            .put("bottom", org.json.JSONObject().put("type", "integer"))
                                    )
                            )
                    )
            )
            put(
                "required",
                org.json.JSONArray()
                    .put("headline")
                    .put("details")
                    .put("spokenAnnouncement")
                    .put("confidenceLabel")
            )
        }
    }

    suspend fun inspectScreenMultimodal(
        packageName: String,
        visibleTexts: List<String>,
        screenshotBitmap: Bitmap?,
        correctionRules: List<String>,
        extraUserPrompt: String?,
        language: AgentLanguage,
        cameraBitmap: Bitmap? = null
    ): ScreenInspectionOutput {
        val langInstruction = if (language == AgentLanguage.ENGLISH) {
            "Respond in clear, concise English."
        } else {
            "সবসময় সহজ, স্পষ্ট বাংলায় উত্তর দাও।"
        }
        val rulesBlock = if (correctionRules.isEmpty()) {
            "None"
        } else {
            correctionRules.joinToString("\n") { "- ${SecretRedactor.redact(it)}" }
        }
        val textPreview = visibleTexts.take(40).joinToString(" | ").ifBlank { "No UI texts captured" }
        val userPromptText = buildString {
            appendLine(langInstruction)
            appendLine("Active app package: ${packageName.ifBlank { "unknown" }}")
            appendLine("Saved user correction rules (STRICT PRIORITY — obey these overrides):")
            appendLine(rulesBlock)
            if (!extraUserPrompt.isNullOrBlank()) {
                appendLine("Immediate user instruction / correction: ${SecretRedactor.redact(extraUserPrompt)}")
            }
            appendLine("Visible UI texts (password fields redacted): $textPreview")
            appendLine(
                when {
                    screenshotBitmap != null && cameraBitmap != null ->
                        "Dual-stream mode: Image 1 is the active app screen, Image 2 is the live camera photo. Analyze both together and explain how they relate."
                    cameraBitmap != null ->
                        "Analyze the live camera photo carefully (screen capture skipped or shielded)."
                    screenshotBitmap != null ->
                        "Analyze the attached live screenshot together with the UI text and correction rules. Include up to 5 key zones (CHART_SUPPORT, CHART_RESISTANCE, BUTTON, INPUT, MODAL) with 0..1000 normalized bounds."
                    else ->
                        "Analyze based on the UI text and correction rules (no bitmap captured on this step)."
                }
            )
        }

        val primaryBitmap = screenshotBitmap ?: cameraBitmap
        val extraBitmaps = if (screenshotBitmap != null && cameraBitmap != null) listOf(cameraBitmap) else emptyList()

        val userApiKey = savedUserApiKey()
        if (!canUseFirebase()) {
            if (userApiKey != null) {
                val rawJson = directRestClient.generateStructuredJson(
                    apiKey = userApiKey,
                    systemPromptText = systemPromptText,
                    userPromptText = userPromptText,
                    attachedBitmap = primaryBitmap,
                    jsonSchema = screenInspectionRestSchema,
                    extraBitmaps = extraBitmaps
                )
                return parseScreenInspectionOutput(rawJson, language)
            }
            throw AiNotConfiguredException()
        }

        return try {
            val primaryJsonModel = Firebase.ai.generativeModel(
                modelName = "gemini-4-hydrogen",
                systemInstruction = systemPrompt,
                generationConfig = generationConfig {
                    responseMimeType = "application/json"
                    responseSchema = screenInspectionSchema
                    maxOutputTokens = 4096
                    thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.LOW }
                }
            )
            val fallbackJsonModel = Firebase.ai.generativeModel(
                modelName = "gemini-3.5-flash-lite",
                systemInstruction = systemPrompt,
                generationConfig = generationConfig {
                    responseMimeType = "application/json"
                    responseSchema = screenInspectionSchema
                    maxOutputTokens = 4096
                    thinkingConfig = thinkingConfig { thinkingLevel = ThinkingLevel.MINIMAL }
                }
            )

            val rawJson = try {
                withTimeout(PRIMARY_TIMEOUT_MS) {
                    streamInspectionModel(primaryJsonModel, primaryBitmap, extraBitmaps, userPromptText)
                }
            } catch (e: TimeoutCancellationException) {
                currentCoroutineContext().ensureActive()
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    streamInspectionModel(fallbackJsonModel, primaryBitmap, extraBitmaps, userPromptText)
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (!isTransientAiFailure(e)) throw e
                withTimeout(FALLBACK_TIMEOUT_MS) {
                    streamInspectionModel(fallbackJsonModel, primaryBitmap, extraBitmaps, userPromptText)
                }
            }
            parseScreenInspectionOutput(rawJson, language)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (userApiKey != null && isFirebaseConfigOrAppCheckFailure(e)) {
                val rawJson = directRestClient.generateStructuredJson(
                    apiKey = userApiKey,
                    systemPromptText = systemPromptText,
                    userPromptText = userPromptText,
                    attachedBitmap = primaryBitmap,
                    jsonSchema = screenInspectionRestSchema,
                    extraBitmaps = extraBitmaps
                )
                return parseScreenInspectionOutput(rawJson, language)
            }
            if (isFirebaseUninitializedError(e)) {
                throw AiNotConfiguredException()
            }
            throw e
        }
    }

    private suspend fun streamInspectionModel(
        model: GenerativeModel,
        bitmap: Bitmap?,
        extraBitmaps: List<Bitmap>,
        promptText: String
    ): String {
        val reqContent = content {
            if (bitmap != null) image(bitmap)
            extraBitmaps.forEach { image(it) }
            text(promptText)
        }
        val buffer = StringBuilder()
        model.generateContentStream(reqContent).collect { chunk ->
            val delta = chunk.text
            if (!delta.isNullOrEmpty()) buffer.append(delta)
        }
        return buffer.toString()
    }

    private fun parseScreenInspectionOutput(rawJson: String, language: AgentLanguage): ScreenInspectionOutput {
        val fallbackHeadline = if (language == AgentLanguage.ENGLISH) "Screen inspected" else "স্ক্রিন পর্যবেক্ষণ সম্পন্ন"
        val fallbackCertainty = if (language == AgentLanguage.ENGLISH) "ASSUMPTION" else "অনুমান"
        return try {
            val obj = org.json.JSONObject(rawJson)
            val headline = SecretRedactor.redact(obj.optString("headline", fallbackHeadline).ifBlank { fallbackHeadline })
            val details = SecretRedactor.redact(obj.optString("details", "").ifBlank { headline })
            val spoken = SecretRedactor.redact(obj.optString("spokenAnnouncement", headline).ifBlank { headline })
            val conf = SecretRedactor.redact(obj.optString("confidenceLabel", fallbackCertainty).ifBlank { fallbackCertainty })
            val zonesArr = obj.optJSONArray("zones")
            val zones = buildList {
                if (zonesArr != null) {
                    for (i in 0 until zonesArr.length().coerceAtMost(8)) {
                        val zo = zonesArr.optJSONObject(i) ?: continue
                        val label = SecretRedactor.redact(zo.optString("label")).take(18)
                        val typeStr = zo.optString("zoneType", "BUTTON").uppercase(Locale.ROOT)
                        val zType = runCatching {
                            com.example.core.agent.ZoneType.valueOf(typeStr)
                        }.getOrDefault(com.example.core.agent.ZoneType.BUTTON)
                        val l = zo.optDouble("left", 0.0).toFloat().coerceIn(0f, 980f)
                        val t = zo.optDouble("top", 0.0).toFloat().coerceIn(0f, 980f)
                        val r = zo.optDouble("right", 0.0).toFloat().coerceIn(l + 15f, 1000f)
                        val b = zo.optDouble("bottom", 0.0).toFloat().coerceIn(t + 15f, 1000f)
                        if (label.isNotBlank()) {
                            add(
                                com.example.core.agent.OverlayZoneMarker(
                                    id = "ai_zone_$i",
                                    label = label,
                                    zoneType = zType,
                                    left = l,
                                    top = t,
                                    right = r,
                                    bottom = b,
                                    isNormalized1000 = true,
                                    confidence = conf
                                )
                            )
                        }
                    }
                }
            }
            ScreenInspectionOutput(
                headline = headline,
                details = details,
                spokenAnnouncement = spoken,
                confidenceLabel = conf,
                visualZones = zones
            )
        } catch (_: Exception) {
            val cleaned = SecretRedactor.redact(rawJson.trim()).ifBlank { fallbackHeadline }
            ScreenInspectionOutput(
                headline = cleaned.take(72),
                details = cleaned,
                spokenAnnouncement = cleaned.take(140),
                confidenceLabel = fallbackCertainty
            )
        }
    }

    data class VoiceMemoSummaryResult(
        val title: String,
        val summary: String,
        val actionItems: String
    )

    suspend fun summarizeVoiceMemo(
        transcript: String,
        language: AgentLanguage
    ): VoiceMemoSummaryResult {
        val redacted = SecretRedactor.redact(transcript.trim())
        val isEn = language == AgentLanguage.ENGLISH
        val promptText = if (isEn) {
            """
            Analyze the following voice memo transcript and return JSON with keys:
            - "title": short clear title (max 7 words)
            - "summary": concise 1-2 sentence summary
            - "actionItems": numbered actionable to-do list (newline separated, or "None" if no action)
            Transcript: "$redacted"
            Never include secrets, PINs, OTPs, or passwords.
            """.trimIndent()
        } else {
            """
            নিচের ভয়েস নোটের ট্রান্সক্রিপ্ট বিশ্লেষণ করে শুধু JSON ফরম্যাটে উত্তর দাও:
            - "title": সংক্ষিপ্ত শিরোনাম (সর্বোচ্চ ৬ শব্দ)
            - "summary": ১-২ বাক্যে মূল সারাংশ (সহজ বাংলায়)
            - "actionItems": করণীয় কাজের তালিকা (১. ... ২. ..., আলাদা লাইনে; না থাকলে "কোনো আলাদা কাজ নেই")
            ট্রান্সক্রিপ্ট: "$redacted"
            কখনো পিন, পাসওয়ার্ড বা ওটিপি প্রকাশ করবে না।
            """.trimIndent()
        }

        val memoSchema = org.json.JSONObject()
            .put("type", "OBJECT")
            .put(
                "properties",
                org.json.JSONObject()
                    .put("title", org.json.JSONObject().put("type", "STRING"))
                    .put("summary", org.json.JSONObject().put("type", "STRING"))
                    .put("actionItems", org.json.JSONObject().put("type", "STRING"))
            )
            .put("required", org.json.JSONArray().put("title").put("summary").put("actionItems"))

        val userApiKey = savedUserApiKey()
        val raw = if (!canUseFirebase()) {
            if (userApiKey != null) {
                directRestClient.generateStructuredJson(
                    apiKey = userApiKey,
                    systemPromptText = systemPromptText,
                    userPromptText = promptText,
                    attachedBitmap = null,
                    jsonSchema = memoSchema
                )
            } else {
                throw AiNotConfiguredException()
            }
        } else {
            try {
                runWithFallback { model ->
                    val buffer = StringBuilder()
                    model.generateContentStream(promptText).collect { chunk ->
                        val delta = chunk.text
                        if (!delta.isNullOrEmpty()) buffer.append(delta)
                    }
                    buffer.toString()
                }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                if (userApiKey != null && isFirebaseConfigOrAppCheckFailure(e)) {
                    directRestClient.generateStructuredJson(
                        apiKey = userApiKey,
                        systemPromptText = systemPromptText,
                        userPromptText = promptText,
                        attachedBitmap = null,
                        jsonSchema = memoSchema
                    )
                } else if (isFirebaseUninitializedError(e)) {
                    throw AiNotConfiguredException()
                } else {
                    throw e
                }
            }
        }

        return parseVoiceMemoSummary(raw, redacted, isEn)
    }

    private fun parseVoiceMemoSummary(
        rawText: String,
        fallbackTranscript: String,
        isEn: Boolean
    ): VoiceMemoSummaryResult {
        val defaultTitle = if (isEn) "Voice Memo" else "ভয়েস নোট"
        val cleaned = rawText
            .removePrefix("```json")
            .removePrefix("```")
            .removeSuffix("```")
            .trim()
        val jsonCandidate = if (cleaned.contains("{") && cleaned.contains("}")) {
            cleaned.substring(cleaned.indexOf('{'), cleaned.lastIndexOf('}') + 1)
        } else cleaned

        return try {
            val obj = org.json.JSONObject(jsonCandidate)
            VoiceMemoSummaryResult(
                title = SecretRedactor.redact(obj.optString("title", defaultTitle)).ifBlank { defaultTitle },
                summary = SecretRedactor.redact(obj.optString("summary", fallbackTranscript.take(160)))
                    .ifBlank { fallbackTranscript.take(160) },
                actionItems = SecretRedactor.redact(obj.optString("actionItems", ""))
            )
        } catch (_: Exception) {
            VoiceMemoSummaryResult(
                title = defaultTitle,
                summary = SecretRedactor.redact(cleaned.ifBlank { fallbackTranscript.take(180) }),
                actionItems = ""
            )
        }
    }
}
