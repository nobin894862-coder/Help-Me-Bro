package com.example.core.ai

import android.graphics.Bitmap
import android.util.Base64
import android.util.Log
import com.example.core.safety.SecretRedactor
import com.example.data.local.ChatMessageEntity
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.TimeoutCancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import okhttp3.MediaType.Companion.toMediaType
import okhttp3.OkHttpClient
import okhttp3.Request
import okhttp3.RequestBody.Companion.toRequestBody
import org.json.JSONArray
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.IOException
import java.util.concurrent.TimeUnit

private const val TAG = "DirectGeminiRestClient"
private const val BASE_URL = "https://generativelanguage.googleapis.com/v1beta/models"
private const val PRIMARY_MODEL = "gemini-3.8-flash"
private const val FALLBACK_MODEL = "gemini-3.5-flash-lite"
private const val PRIMARY_TIMEOUT_MS = 25_000L
private const val FALLBACK_TIMEOUT_MS = 35_000L

class DirectGeminiApiException(
    val httpCode: Int,
    override val message: String
) : IOException(message)

/**
 * Direct Gemini Developer REST API client used when FirebaseApp is unavailable
 * (for example, builds without google-services.json) and the user has provided
 * their own Gemini API key in Settings / EncryptedSharedPreferences.
 */
class DirectGeminiRestClient(
    private val httpClient: OkHttpClient = OkHttpClient.Builder()
        .connectTimeout(15, TimeUnit.SECONDS)
        .readTimeout(45, TimeUnit.SECONDS)
        .writeTimeout(20, TimeUnit.SECONDS)
        .build()
) {

    suspend fun streamChat(
        apiKey: String,
        systemPromptText: String,
        historyMessages: List<ChatMessageEntity>,
        userPromptText: String,
        attachedBitmap: Bitmap?,
        onPartialUpdate: (String) -> Unit
    ): String {
        val body = buildChatPayloadJson(
            systemPromptText = systemPromptText,
            historyMessages = historyMessages,
            userPromptText = userPromptText,
            attachedBitmap = attachedBitmap
        )
        return executeWithModelFailover(apiKey = apiKey, bodyJson = body, onPartialUpdate = onPartialUpdate)
    }

    suspend fun streamTextPrompt(
        apiKey: String,
        systemPromptText: String,
        promptText: String,
        onPartialUpdate: (String) -> Unit = {}
    ): String {
        val body = buildChatPayloadJson(
            systemPromptText = systemPromptText,
            historyMessages = emptyList(),
            userPromptText = promptText,
            attachedBitmap = null
        )
        return executeWithModelFailover(apiKey = apiKey, bodyJson = body, onPartialUpdate = onPartialUpdate)
    }

    suspend fun generateStructuredJson(
        apiKey: String,
        systemPromptText: String,
        userPromptText: String,
        attachedBitmap: Bitmap?,
        jsonSchema: JSONObject,
        extraBitmaps: List<Bitmap> = emptyList()
    ): String {
        val body = buildStructuredJsonPayload(
            systemPromptText = systemPromptText,
            userPromptText = userPromptText,
            attachedBitmap = attachedBitmap,
            jsonSchema = jsonSchema,
            extraBitmaps = extraBitmaps
        )
        return executeWithModelFailover(apiKey = apiKey, bodyJson = body, onPartialUpdate = {})
    }

    private suspend fun executeWithModelFailover(
        apiKey: String,
        bodyJson: JSONObject,
        onPartialUpdate: (String) -> Unit
    ): String {
        try {
            return withTimeout(PRIMARY_TIMEOUT_MS) {
                streamSseRequest(
                    apiKey = apiKey,
                    modelName = PRIMARY_MODEL,
                    payload = bodyJson,
                    onPartialUpdate = onPartialUpdate
                )
            }
        } catch (e: TimeoutCancellationException) {
            currentCoroutineContext().ensureActive()
            Log.w(TAG, "Primary REST model timed out; falling back to $FALLBACK_MODEL", e)
        } catch (e: CancellationException) {
            throw e
        } catch (e: DirectGeminiApiException) {
            if (e.httpCode == 401 || e.httpCode == 403 || e.httpCode == 400) {
                throw e
            }
            Log.w(TAG, "Primary REST model failed (HTTP ${e.httpCode}); falling back", e)
        } catch (e: Exception) {
            Log.w(TAG, "Primary REST model transient failure; falling back", e)
        }

        return withTimeout(FALLBACK_TIMEOUT_MS) {
            streamSseRequest(
                apiKey = apiKey,
                modelName = FALLBACK_MODEL,
                payload = bodyJson,
                onPartialUpdate = onPartialUpdate
            )
        }
    }

    private suspend fun streamSseRequest(
        apiKey: String,
        modelName: String,
        payload: JSONObject,
        onPartialUpdate: (String) -> Unit
    ): String = withContext(Dispatchers.IO) {
        val url = "$BASE_URL/$modelName:streamGenerateContent?alt=sse"
        val request = Request.Builder()
            .url(url)
            .addHeader("x-goog-api-key", apiKey.trim())
            .addHeader("Content-Type", "application/json")
            .post(payload.toString().toRequestBody("application/json; charset=utf-8".toMediaType()))
            .build()

        val accumulated = StringBuilder()
        httpClient.newCall(request).execute().use { response ->
            if (!response.isSuccessful) {
                val errBody = response.body?.string().orEmpty()
                val safeMsg = SecretRedactor.redact(extractApiErrorMessage(errBody, response.code))
                throw DirectGeminiApiException(response.code, safeMsg)
            }

            val body = response.body ?: throw IOException("Empty response from Gemini API")
            body.source().use { source ->
                while (!source.exhausted()) {
                    currentCoroutineContext().ensureActive()
                    val line = source.readUtf8Line() ?: break
                    if (!line.startsWith("data:")) continue
                    val jsonPart = line.removePrefix("data:").trim()
                    if (jsonPart.isEmpty() || jsonPart == "[DONE]") continue

                    val chunkText = parseSseChunkText(jsonPart)
                    if (chunkText.isNotEmpty()) {
                        accumulated.append(chunkText)
                        onPartialUpdate(accumulated.toString())
                    }
                }
            }
        }
        accumulated.toString()
    }

    internal fun buildChatPayloadJson(
        systemPromptText: String,
        historyMessages: List<ChatMessageEntity>,
        userPromptText: String,
        attachedBitmap: Bitmap?,
        extraBitmaps: List<Bitmap> = emptyList()
    ): JSONObject {
        val contents = JSONArray()

        if (attachedBitmap == null && extraBitmaps.isEmpty()) {
            historyMessages.takeLast(14).forEach { msg ->
                val role = if (msg.role == "model") "model" else "user"
                val textPart = JSONObject().put("text", SecretRedactor.redact(msg.text))
                contents.put(
                    JSONObject()
                        .put("role", role)
                        .put("parts", JSONArray().put(textPart))
                )
            }
        }

        val currentParts = JSONArray()
        if (attachedBitmap != null) {
            currentParts.put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", "image/jpeg")
                        .put("data", encodeBitmapBase64(attachedBitmap))
                )
            )
        }
        extraBitmaps.forEach { extra ->
            currentParts.put(
                JSONObject().put(
                    "inlineData",
                    JSONObject()
                        .put("mimeType", "image/jpeg")
                        .put("data", encodeBitmapBase64(extra))
                )
            )
        }
        currentParts.put(JSONObject().put("text", SecretRedactor.redact(userPromptText)))

        contents.put(
            JSONObject()
                .put("role", "user")
                .put("parts", currentParts)
        )

        return JSONObject().apply {
            if (systemPromptText.isNotBlank()) {
                put(
                    "systemInstruction",
                    JSONObject().put(
                        "parts",
                        JSONArray().put(JSONObject().put("text", systemPromptText))
                    )
                )
            }
            put("contents", contents)
        }
    }

    internal fun buildStructuredJsonPayload(
        systemPromptText: String,
        userPromptText: String,
        attachedBitmap: Bitmap?,
        jsonSchema: JSONObject,
        extraBitmaps: List<Bitmap> = emptyList()
    ): JSONObject {
        val payload = buildChatPayloadJson(
            systemPromptText = systemPromptText,
            historyMessages = emptyList(),
            userPromptText = userPromptText,
            attachedBitmap = attachedBitmap,
            extraBitmaps = extraBitmaps
        )
        val genConfig = JSONObject()
            .put("responseMimeType", "application/json")
            .put("responseJsonSchema", jsonSchema)
            .put("maxOutputTokens", 4096)
        payload.put("generationConfig", genConfig)
        return payload
    }

    private fun parseSseChunkText(jsonLine: String): String {
        return try {
            val root = JSONObject(jsonLine)
            val candidates = root.optJSONArray("candidates") ?: return ""
            if (candidates.length() == 0) return ""
            val content = candidates.optJSONObject(0)?.optJSONObject("content") ?: return ""
            val parts = content.optJSONArray("parts") ?: return ""
            buildString {
                for (i in 0 until parts.length()) {
                    val part = parts.optJSONObject(i) ?: continue
                    if (part.optBoolean("thought", false)) continue
                    val t = part.optString("text", "")
                    if (t.isNotEmpty()) append(t)
                }
            }
        } catch (_: Exception) {
            ""
        }
    }

    private fun extractApiErrorMessage(rawBody: String, httpCode: Int): String {
        return try {
            val root = JSONObject(rawBody)
            val msg = root.optJSONObject("error")?.optString("message").orEmpty()
            if (msg.isNotBlank()) msg else "Gemini API HTTP $httpCode"
        } catch (_: Exception) {
            "Gemini API HTTP $httpCode"
        }
    }

    private fun encodeBitmapBase64(bitmap: Bitmap): String {
        val out = ByteArrayOutputStream()
        bitmap.compress(Bitmap.CompressFormat.JPEG, 82, out)
        return Base64.encodeToString(out.toByteArray(), Base64.NO_WRAP)
    }
}
