package com.example

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.core.ai.AgentLanguage
import com.example.core.ai.AiNotConfiguredException
import com.example.core.ai.DirectGeminiRestClient
import com.example.core.ai.FirebaseSafetyGuard
import com.example.core.ai.GeminiOperatorClient
import com.example.core.ai.configureAppCheck
import com.example.core.assistant.ContentWriterClient
import com.example.core.safety.ApiKeySecureVault
import com.example.core.safety.SecretRedactor
import com.example.core.stats.PerformanceSummary
import com.example.data.local.ChatMessageEntity
import com.example.ui.theme.BanglaAppStrings
import com.example.ui.theme.EnglishAppStrings
import com.example.ui.theme.appStringsFor
import com.google.firebase.FirebaseApp
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class FirebaseGuardAndApiKeyTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        clearAllFirebaseApps()
        ApiKeySecureVault.clearGeminiApiKey(context)
    }

    @After
    fun tearDown() {
        ApiKeySecureVault.clearGeminiApiKey(context)
        clearAllFirebaseApps()
    }

    private fun clearAllFirebaseApps() {
        FirebaseApp.getApps(context).toList().forEach { app ->
            try {
                app.delete()
            } catch (_: Exception) {
            }
        }
    }

    @Test
    fun firebaseSafetyGuard_reportsUnavailableWhenNoAppsInitialized_andConfigureAppCheckNeverThrows() {
        clearAllFirebaseApps()
        assertFalse(FirebaseSafetyGuard.isFirebaseAvailable(context))

        // Must never throw even if google-services resources are missing or Firebase is uninitialized
        configureAppCheck(context, Intent())
        assertTrue(true)
    }

    @Test
    fun apiKeySecureVault_savesMasksAndClearsWithoutExposingRawKey() {
        val sampleKey = "AIzaSyTestExampleKey987654321"
        ApiKeySecureVault.saveGeminiApiKey(context, "  $sampleKey  ")

        assertTrue(ApiKeySecureVault.hasConfiguredKey.value)
        assertEquals(sampleKey, ApiKeySecureVault.getGeminiApiKey(context))

        val preview = ApiKeySecureVault.maskedKeyPreview.value
        assertTrue(preview.startsWith("AIza"))
        assertTrue(preview.endsWith("4321"))
        assertFalse(preview.contains("TestExampleKey"))

        ApiKeySecureVault.clearGeminiApiKey(context)
        assertFalse(ApiKeySecureVault.hasConfiguredKey.value)
        assertNull(ApiKeySecureVault.getGeminiApiKey(context))
        assertEquals("", ApiKeySecureVault.maskedKeyPreview.value)
    }

    @Test
    fun aiClients_throwAiNotConfiguredInsteadOfFirebaseCrashWhenBothMissing() = runBlocking {
        clearAllFirebaseApps()
        ApiKeySecureVault.clearGeminiApiKey(context)

        val operatorClient = GeminiOperatorClient(context)
        var chatThrewConfigured = false
        try {
            operatorClient.streamChatReply(
                historyMessages = emptyList(),
                userText = "Hello",
                attachedBitmap = null,
                salutation = "বস",
                statusContextBn = "প্রস্তুত",
                onPartialUpdate = {}
            )
        } catch (e: AiNotConfiguredException) {
            chatThrewConfigured = true
        }
        assertTrue("Chat must throw AiNotConfiguredException when unconfigured", chatThrewConfigured)

        var reportThrewConfigured = false
        try {
            operatorClient.generateDailyReportSummary(
                summary = PerformanceSummary(
                    totalSignals = 0,
                    totalTrades = 0,
                    wins = 0,
                    losses = 0,
                    skippedSignals = 0,
                    haltedEvents = 0,
                    accuracyPercent = 0.0,
                    breakEvenPercent = 54.05,
                    ciLowPercent = 0.0,
                    ciHighPercent = 0.0,
                    isSampleReliable = false,
                    tradesRemainingForReliability = 300,
                    pairBreakdown = emptyList()
                ),
                payoutPercent = 85.0
            )
        } catch (e: AiNotConfiguredException) {
            reportThrewConfigured = true
        }
        assertTrue("Report must throw AiNotConfiguredException when unconfigured", reportThrewConfigured)

        val writerClient = ContentWriterClient(context)
        var writerThrewConfigured = false
        try {
            writerClient.generateDrafts(
                topic = "Morning update",
                attachedBitmap = null,
                platform = "FACEBOOK",
                useBanglish = false,
                shortStyle = true,
                honestDirectTone = true
            )
        } catch (e: AiNotConfiguredException) {
            writerThrewConfigured = true
        }
        assertTrue("Writer must throw AiNotConfiguredException when unconfigured", writerThrewConfigured)
    }

    @Test
    fun directGeminiRestClient_buildsChatAndStructuredJsonPayloadsProperly() {
        val client = DirectGeminiRestClient()
        val history = listOf(
            ChatMessageEntity(role = "user", text = "hi"),
            ChatMessageEntity(role = "model", text = "hello boss")
        )
        val chatPayload = client.buildChatPayloadJson(
            systemPromptText = "System rules",
            historyMessages = history,
            userPromptText = "analyze AIzaSyFakeKeyInsideText12345678",
            attachedBitmap = null
        )

        assertNotNull(chatPayload.optJSONObject("systemInstruction"))
        val contents = chatPayload.getJSONArray("contents")
        assertEquals(3, contents.length())
        val lastUserText = contents.getJSONObject(2).getJSONArray("parts").getJSONObject(0).getString("text")
        assertFalse(lastUserText.contains("AIzaSyFakeKeyInsideText"))
        assertEquals(SecretRedactor.redact("analyze AIzaSyFakeKeyInsideText12345678"), lastUserText)

        val schema = JSONObject().put("type", "object")
        val structuredPayload = client.buildStructuredJsonPayload(
            systemPromptText = "Writer",
            userPromptText = "Write post",
            attachedBitmap = null,
            jsonSchema = schema
        )
        val genConfig = structuredPayload.getJSONObject("generationConfig")
        assertEquals("application/json", genConfig.getString("responseMimeType"))
        assertEquals("object", genConfig.getJSONObject("responseJsonSchema").getString("type"))
    }

    @Test
    fun localization_containsHelpfulBanglaAndEnglishApiKeyGuidance() {
        val bn = appStringsFor(AgentLanguage.BENGALI)
        val en = appStringsFor(AgentLanguage.ENGLISH)

        assertEquals(BanglaAppStrings.aiKeyMissingHelpMessage, bn.aiKeyMissingHelpMessage)
        assertTrue(bn.aiKeyMissingHelpMessage.contains("API Key"))
        assertEquals(EnglishAppStrings.aiKeyMissingHelpMessage, en.aiKeyMissingHelpMessage)
        assertTrue(en.aiKeyMissingHelpMessage.contains("Settings"))
    }
}
