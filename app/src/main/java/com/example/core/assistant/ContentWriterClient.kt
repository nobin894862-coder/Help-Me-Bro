package com.example.core.assistant

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.net.Uri
import android.util.Log
import com.example.core.ai.AiNotConfiguredException
import com.example.core.ai.DirectGeminiRestClient
import com.example.core.ai.FirebaseSafetyGuard
import com.example.core.safety.ApiKeySecureVault
import com.example.core.safety.SecretRedactor
import com.google.firebase.Firebase
import com.google.firebase.ai.GenerativeModel
import com.google.firebase.ai.ai
import com.google.firebase.ai.type.QuotaExceededException
import com.google.firebase.ai.type.RequestTimeoutException
import com.google.firebase.ai.type.Schema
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
import org.json.JSONArray
import org.json.JSONObject

private const val TAG = "ContentWriterClient"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

private val NON_TRANSIENT_HTTP_REGEX = Regex("\\b(?:400|401|403)\\b")
private val TRANSIENT_HTTP_REGEX = Regex("\\b(?:429|503|504)\\b")
private val TRANSIENT_PHRASES = listOf(
    "unavailable", "overloaded", "high demand", "resource exhausted",
    "resource_exhausted", "quota", "rate limit", "too many requests", "deadline exceeded"
)

data class PostDraftOption(
    val id: String,
    val title: String,
    val caption: String,
    val hashtags: List<String> = emptyList(),
    val reelsHook: String = "",
    val imageMatchScorePercent: Int,
    val imageMatchReasonBn: String,
    val honestNoteBn: String,
    val isRecommended: Boolean,
    val platform: String = "FACEBOOK"
)

data class PostDraftResult(
    val platform: String,
    val overallImageCheckBn: String,
    val options: List<PostDraftOption>
)

/**
 * Generates 3 honest, non-sycophantic Facebook or Instagram post drafts.
 * Uses Firebase AI Logic when FirebaseApp is available; otherwise routes through
 * DirectGeminiRestClient using the user's API key from ApiKeySecureVault.
 */
class ContentWriterClient(
    private val context: Context? = null,
    private val directRestClient: DirectGeminiRestClient = DirectGeminiRestClient()
) {

    private val draftsSchema by lazy {
        Schema.obj(
            mapOf(
                "overallImageCheckBn" to Schema.string(
                    "Honest 1-2 sentence Bengali assessment of whether the attached photo matches the topic, or stating no photo was provided."
                ),
                "options" to Schema.array(
                    Schema.obj(
                        mapOf(
                            "title" to Schema.string("Short crisp post headline or hook"),
                            "caption" to Schema.string("Ready-to-post caption formatted for target platform"),
                            "hashtags" to Schema.array(Schema.string("Relevant hashtag with #")),
                            "reelsHook" to Schema.string("First 3-second visual or audio hook for Instagram Reel/Post"),
                            "imageMatchScorePercent" to Schema.integer("Honest match score 0-100"),
                            "imageMatchReasonBn" to Schema.string("Short Bengali reason for the image match score"),
                            "honestNoteBn" to Schema.string("Direct, non-flattering critique or tip"),
                            "isRecommended" to Schema.boolean("True for only the strongest option")
                        )
                    )
                )
            )
        )
    }

    private val restJsonSchema: JSONObject by lazy {
        val optionProps = JSONObject()
            .put("title", JSONObject().put("type", "string"))
            .put("caption", JSONObject().put("type", "string"))
            .put(
                "hashtags",
                JSONObject()
                    .put("type", "array")
                    .put("items", JSONObject().put("type", "string"))
            )
            .put("reelsHook", JSONObject().put("type", "string"))
            .put("imageMatchScorePercent", JSONObject().put("type", "integer"))
            .put("imageMatchReasonBn", JSONObject().put("type", "string"))
            .put("honestNoteBn", JSONObject().put("type", "string"))
            .put("isRecommended", JSONObject().put("type", "boolean"))

        val optionSchema = JSONObject()
            .put("type", "object")
            .put("properties", optionProps)
            .put(
                "required",
                JSONArray(
                    listOf(
                        "title", "caption", "hashtags", "reelsHook",
                        "imageMatchScorePercent", "imageMatchReasonBn",
                        "honestNoteBn", "isRecommended"
                    )
                )
            )

        JSONObject()
            .put("type", "object")
            .put(
                "properties",
                JSONObject()
                    .put("overallImageCheckBn", JSONObject().put("type", "string"))
                    .put(
                        "options",
                        JSONObject()
                            .put("type", "array")
                            .put("items", optionSchema)
                    )
            )
            .put("required", JSONArray(listOf("overallImageCheckBn", "options")))
    }

    private val systemPromptText = """
        তুমি 'Help Me Bro'-এর কনটেন্ট রাইটার সাব-এজেন্ট।
        কাজ: ব্যবহারকারীর দেওয়া বিষয়, নির্বাচিত প্ল্যাটফর্ম (Facebook বা Instagram) এবং ছবির ওপর ভিত্তি করে ৩টি পোস্টের খসড়া তৈরি করো।
        কঠোর নিয়ম:
        ১. অকারণ প্রশংসা বা তোষামোদ করবে না। সরাসরি ও সৎভাবে বলবে।
        ২. ছবিটি বিষয়ের সাথে না মিললে বা ঝাপসা/অপ্রাসঙ্গিক হলে তা 'overallImageCheckBn' ও 'honestNoteBn'-এ স্পষ্টভাবে বলবে।
        ৩. প্ল্যাটফর্ম Instagram হলে প্রথম ৩ সেকেন্ডের আকর্ষণীয় রিলস হুক ('reelsHook') এবং ৫–৮টি ট্রেন্ডিং হ্যাশট্যাগ ('hashtags') তৈরি করো।
        ৪. প্ল্যাটফর্ম Facebook হলে শক্তিশালী শিরোনাম এবং শেয়ারযোগ্য সাবলীল ক্যাপশন দাও।
        ৫. পাসওয়ার্ড, ফোন নম্বর, ওটিপি বা ব্যক্তিগত ঠিকানা কখনো ক্যাপশনে যোগ করবে না।
        ৬. কেবল নির্ধারিত JSON ফরম্যাটে উত্তর দাও।
    """.trimIndent()

    private val systemPrompt by lazy {
        content { text(systemPromptText) }
    }

    private fun createModel(modelName: String, level: ThinkingLevel): GenerativeModel =
        Firebase.ai.generativeModel(
            modelName = modelName,
            systemInstruction = systemPrompt,
            generationConfig = generationConfig {
                responseMimeType = "application/json"
                responseSchema = draftsSchema
                maxOutputTokens = 4096
                thinkingConfig = thinkingConfig {
                    thinkingLevel = level
                }
            }
        )

    private val primaryModel by lazy {
        createModel("gemini-4-hydrogen", ThinkingLevel.LOW)
    }

    private val fallbackModel by lazy {
        createModel("gemini-3.5-flash-lite", ThinkingLevel.MINIMAL)
    }

    private fun canUseFirebase(): Boolean {
        val ctx = context ?: return false
        return FirebaseSafetyGuard.isFirebaseAvailable(ctx)
    }

    private fun savedUserApiKey(): String? {
        val ctx = context ?: return null
        return ApiKeySecureVault.getGeminiApiKey(ctx)
    }

    private fun isTransientError(e: Exception): Boolean {
        if (e is RequestTimeoutException || e is QuotaExceededException) return true
        if (e is ServerException) {
            val msg = e.message.orEmpty().lowercase()
            if ("app check" in msg || NON_TRANSIENT_HTTP_REGEX.containsMatchIn(msg)) return false
            return TRANSIENT_HTTP_REGEX.containsMatchIn(msg) || TRANSIENT_PHRASES.any { it in msg }
        }
        return false
    }

    private suspend fun <T> runWithFallback(block: suspend (GenerativeModel) -> T): T {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) { block(primaryModel) }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary writer model timed out; falling back", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (!isTransientError(e)) throw e
            Log.w(TAG, "Primary writer model transient error; falling back", e)
        }
        return withTimeout(FALLBACK_TIMEOUT_MS) { block(fallbackModel) }
    }

    suspend fun generateDrafts(
        topic: String,
        attachedBitmap: Bitmap?,
        platform: String = "FACEBOOK",
        useBanglish: Boolean,
        shortStyle: Boolean,
        honestDirectTone: Boolean
    ): PostDraftResult {
        val safeTopic = SecretRedactor.redact(topic.trim())
        val platformName = if (platform.equals("INSTAGRAM", ignoreCase = true)) "Instagram (Feed / Reels)" else "Facebook"
        val langRule = if (useBanglish) "ব্যাংলিশ (Banglish — বাংলা শব্দ ইংরেজি অক্ষরে)" else "সহজ ও প্রাকৃতিক বাংলা"
        val lengthRule = if (shortStyle) "খুব সংক্ষিপ্ত (১–৩ লাইন)" else "মাঝারি বিস্তারিত (৪–৬ লাইন)"
        val toneRule = if (honestDirectTone) "সৎ, সোজাসাপটা, কোনো অতিরঞ্জিত প্রশংসা নয়" else "ভদ্র, স্বাভাবিক ও ভারসাম্যপূর্ণ"

        val userPromptText = buildString {
            appendLine("টার্গেট প্ল্যাটফর্ম: $platformName")
            appendLine("পোস্টের বিষয়: $safeTopic")
            appendLine("ভাষা: $langRule")
            appendLine("দৈর্ঘ্য: $lengthRule")
            appendLine("ভঙ্গি: $toneRule")
            if (platform.equals("INSTAGRAM", ignoreCase = true)) {
                appendLine("বিশেষ নির্দেশ: ক্যাপশনে লাইন-ব্রেকার দাও, প্রথম বাক্যে রিলস হুক রাখো এবং ৫–৮টি ট্রেন্ডিং হ্যাশট্যাগ প্রদান করো।")
            }
            appendLine(
                if (attachedBitmap != null) {
                    "একটি ছবি সংযুক্ত আছে। ছবিটি ভালোভাবে দেখে বিষয়ের সাথে কতটা মিলছে তা সৎভাবে বিচার করো।"
                } else {
                    "কোনো ছবি সংযুক্ত করা হয়নি — 'imageMatchScorePercent' 0 দাও এবং স্পষ্ট করে বলো যে ছবি ছাড়া খসড়া বানানো হয়েছে।"
                }
            )
            append("ঠিক ৩টি ভিন্ন কোণের (angle) খসড়া দাও এবং সবচেয়ে শক্তিশালী ১টিকে isRecommended = true করো।")
        }

        val userApiKey = savedUserApiKey()
        if (!canUseFirebase()) {
            if (userApiKey != null) {
                val rawJson = directRestClient.generateStructuredJson(
                    apiKey = userApiKey,
                    systemPromptText = systemPromptText,
                    userPromptText = userPromptText,
                    attachedBitmap = attachedBitmap,
                    jsonSchema = restJsonSchema
                )
                return parseDraftResult(rawJson, platform)
            }
            throw AiNotConfiguredException()
        }

        val promptContent = content {
            if (attachedBitmap != null) {
                image(attachedBitmap)
            }
            text(userPromptText)
        }

        val rawJson = try {
            runWithFallback { model ->
                val buffer = StringBuilder()
                model.generateContentStream(promptContent).collect { chunk ->
                    val delta = chunk.text
                    if (!delta.isNullOrEmpty()) buffer.append(delta)
                }
                buffer.toString()
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            val msg = e.message.orEmpty().lowercase()
            val isFirebaseIssue = ("firebaseapp" in msg && "not initialized" in msg) || "app check" in msg
            if (userApiKey != null && isFirebaseIssue) {
                directRestClient.generateStructuredJson(
                    apiKey = userApiKey,
                    systemPromptText = systemPromptText,
                    userPromptText = userPromptText,
                    attachedBitmap = attachedBitmap,
                    jsonSchema = restJsonSchema
                )
            } else if ("firebaseapp" in msg && "not initialized" in msg) {
                throw AiNotConfiguredException()
            } else {
                throw e
            }
        }

        return parseDraftResult(rawJson, platform)
    }

    private fun parseDraftResult(jsonText: String, platform: String): PostDraftResult {
        val root = JSONObject(jsonText)
        val overallCheck = root.optString("overallImageCheckBn", "ছবি যাচাইয়ের তথ্য পাওয়া যায়নি।")
        val arr = root.optJSONArray("options")
        val parsed = mutableListOf<PostDraftOption>()
        if (arr != null) {
            for (i in 0 until arr.length()) {
                val item = arr.optJSONObject(i) ?: continue
                val tagList = mutableListOf<String>()
                val tagsArr = item.optJSONArray("hashtags")
                if (tagsArr != null) {
                    for (t in 0 until tagsArr.length()) {
                        val tag = tagsArr.optString(t, "").trim()
                        if (tag.isNotBlank()) {
                            tagList.add(if (tag.startsWith("#")) tag else "#$tag")
                        }
                    }
                }
                parsed.add(
                    PostDraftOption(
                        id = "draft_${i + 1}",
                        title = item.optString("title", "খসড়া ${i + 1}"),
                        caption = item.optString("caption", ""),
                        hashtags = tagList,
                        reelsHook = item.optString("reelsHook", ""),
                        imageMatchScorePercent = item.optInt("imageMatchScorePercent", 0).coerceIn(0, 100),
                        imageMatchReasonBn = item.optString("imageMatchReasonBn", ""),
                        honestNoteBn = item.optString("honestNoteBn", ""),
                        isRecommended = item.optBoolean("isRecommended", i == 0),
                        platform = platform
                    )
                )
            }
        }
        return PostDraftResult(
            platform = platform,
            overallImageCheckBn = overallCheck,
            options = parsed
        )
    }

    suspend fun loadSafeBitmap(context: Context, uri: Uri, maxDimPx: Int = 1024): Bitmap? =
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
                Log.e(TAG, "Failed to decode picked post image", e)
                null
            }
        }
}
