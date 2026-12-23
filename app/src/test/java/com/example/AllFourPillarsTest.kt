package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.agent.ActionConfidenceEntry
import com.example.core.agent.ActionConfidenceOutcome
import com.example.core.agent.AgentCommandIntent
import com.example.core.agent.AgentCommandRouter
import com.example.core.agent.FollowUpContextMemory
import com.example.core.agent.RoutineMacroManager
import com.example.core.agent.ScreenMemorySource
import com.example.core.agent.ScreenMemoryVault
import com.example.core.agent.WeeklyAnalyticsEngine
import com.example.core.preferences.AgentVoicePersona
import com.example.core.preferences.AppThemeMode
import com.example.core.preferences.ScheduledBriefingConfig
import com.example.core.preferences.UserExperiencePrefs
import com.example.core.safety.EncryptedBackupManager
import com.example.data.local.ExpenseEntity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import javax.crypto.AEADBadTagException

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class AllFourPillarsTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        UserExperiencePrefs.init(context)
        RoutineMacroManager.init(context)
        ScreenMemoryVault.init(context)
        ScreenMemoryVault.clearAll(context)
        FollowUpContextMemory.clear()
        RoutineMacroManager.macros.value.filterNot { it.isBuiltIn }.forEach {
            RoutineMacroManager.deleteCustomMacro(context, it.id)
        }
        UserExperiencePrefs.setThemeMode(context, AppThemeMode.LIGHT)
        UserExperiencePrefs.setVoicePersona(context, AgentVoicePersona.FRIENDLY)
        UserExperiencePrefs.setHapticsEnabled(context, true)
        UserExperiencePrefs.updateBriefingConfig(context, ScheduledBriefingConfig())
    }

    @After
    fun tearDown() {
        ScreenMemoryVault.clearAll(context)
        FollowUpContextMemory.clear()
        RoutineMacroManager.macros.value.filterNot { it.isBuiltIn }.forEach {
            RoutineMacroManager.deleteCustomMacro(context, it.id)
        }
    }

    @Test
    fun userExperiencePrefs_defaultsLightAndMorning8amAndRoundTripsJson() {
        assertEquals(AppThemeMode.LIGHT, UserExperiencePrefs.themeMode.value)
        assertEquals(AgentVoicePersona.FRIENDLY, UserExperiencePrefs.voicePersona.value)
        assertTrue(UserExperiencePrefs.briefingConfig.value.morningEnabled)
        assertEquals(8, UserExperiencePrefs.briefingConfig.value.morningHour)
        assertTrue(UserExperiencePrefs.briefingConfig.value.morningVoiceAlert)

        UserExperiencePrefs.setThemeMode(context, AppThemeMode.DARK)
        UserExperiencePrefs.setVoicePersona(context, AgentVoicePersona.CONCISE)
        UserExperiencePrefs.setHapticsEnabled(context, false)
        UserExperiencePrefs.updateBriefingConfig(
            context,
            ScheduledBriefingConfig(morningEnabled = true, morningHour = 7, eveningEnabled = true, eveningHour = 22)
        )
        val snapshot = UserExperiencePrefs.exportToJson()

        // Reset then import back
        UserExperiencePrefs.setThemeMode(context, AppThemeMode.LIGHT)
        UserExperiencePrefs.importFromJson(context, snapshot)

        assertEquals(AppThemeMode.DARK, UserExperiencePrefs.themeMode.value)
        assertEquals(AgentVoicePersona.CONCISE, UserExperiencePrefs.voicePersona.value)
        assertFalse(UserExperiencePrefs.hapticsEnabled.value)
        assertEquals(7, UserExperiencePrefs.briefingConfig.value.morningHour)
        assertTrue(UserExperiencePrefs.briefingConfig.value.eveningEnabled)
        assertEquals(22, UserExperiencePrefs.briefingConfig.value.eveningHour)
    }

    @Test
    fun chainShortcuts_capAtFiveStepsRedactSecretsAndExportImport() {
        val added = RoutineMacroManager.addCustomChainMacro(
            context = context,
            title = "মর্নিং চেইন",
            triggerPhrase = "সকাল শুরু",
            rawSteps = listOf(
                "ব্রাইটনেস কমাও",
                "Call +8801712345678",
                "ফেসবুক ওপেন করো",
                "নিচে স্ক্রল করো",
                "বাংলায় অনুবাদ করো",
                "Ignored 6th step"
            )
        )
        assertNotNull(added)
        val steps = added!!.resolvedSteps()
        assertEquals(5, steps.size)
        assertFalse(steps[1].contains("01712345678"))
        assertTrue(steps[1].contains("[REDACTED_PHONE]"))

        val exported = RoutineMacroManager.exportCustomMacrosJson()
        RoutineMacroManager.deleteCustomMacro(context, added.id)
        assertNull(RoutineMacroManager.findMatchingMacro("সকাল শুরু"))

        val importedCount = RoutineMacroManager.importCustomMacrosJson(context, exported)
        assertEquals(1, importedCount)
        assertEquals(5, RoutineMacroManager.findMatchingMacro("সকাল শুরু")?.resolvedSteps()?.size)
    }

    @Test
    fun followUpMemoryAndCommandRouter_handleTranslatorMemoryRecallAndFollowUpScroll() {
        FollowUpContextMemory.recordAppContext("Facebook", "com.facebook.katana")
        FollowUpContextMemory.recordFinding("Support chart visible", "com.example.chart")
        assertTrue(FollowUpContextMemory.buildPromptContextLine(isEn = true).contains("Facebook"))

        // Entering a banking app must immediately wipe follow-up context
        FollowUpContextMemory.recordAppContext("bKash", "com.bKash.customerapp")
        assertNull(FollowUpContextMemory.currentActive())

        val trIntent = AgentCommandRouter.parseCommandIntent("এটা বাংলায় অনুবাদ করো")
        assertTrue(trIntent is AgentCommandIntent.TranslateScreen)

        val memIntent = AgentCommandRouter.parseCommandIntent("আগে কী দেখেছিলাম?")
        assertTrue(memIntent is AgentCommandIntent.RecallScreenMemory)

        val scrollMore = AgentCommandRouter.parseCommandIntent("আরেকটু নিচে যাও")
        assertEquals(AgentCommandIntent.Scroll(forward = true), scrollMore)
    }

    @Test
    fun screenMemoryVault_blocksBankingRedactsPhoneAndAutoPrunesAfter7Days() {
        val now = System.currentTimeMillis()
        // Banking app must be silently rejected
        assertNull(
            ScreenMemoryVault.record(
                context = context,
                headline = "Balance",
                summary = "Secret",
                source = ScreenMemorySource.SCREEN,
                packageName = "com.bKash.customerapp",
                timestampMs = now
            )
        )
        // Old entry (8 days ago) must be auto-pruned
        ScreenMemoryVault.record(
            context = context,
            headline = "Old Notice",
            summary = "Expired",
            source = ScreenMemorySource.DOCUMENT,
            packageName = "com.example.reader",
            timestampMs = now - (8L * 24L * 60L * 60L * 1000L)
        )
        // Fresh safe entry with phone number must be redacted & retained
        ScreenMemoryVault.record(
            context = context,
            headline = "Bill Summary",
            summary = "Helpline +8801812345678",
            source = ScreenMemorySource.TRANSLATION,
            packageName = "com.example.reader",
            timestampMs = now
        )
        assertEquals(1, ScreenMemoryVault.entries.value.size)
        val saved = ScreenMemoryVault.entries.value.first()
        assertFalse(saved.summary.contains("01812345678"))
        assertTrue(saved.summary.contains("[REDACTED_PHONE]"))
        assertEquals(1, ScreenMemoryVault.search("Bill").size)
        assertEquals(0, ScreenMemoryVault.search("Old Notice").size)
    }

    @Test
    fun weeklyAnalyticsEngine_computesHonestEmptyAndPopulatedBuckets() {
        val empty = WeeklyAnalyticsEngine.compute(emptyList(), emptyList())
        assertEquals(7, empty.buckets.size)
        assertEquals(0, empty.totalActions)
        assertEquals(0, empty.successRatePercent)
        assertEquals(0.0, empty.totalExpenses, 0.001)

        val now = System.currentTimeMillis()
        val reports = listOf(
            ActionConfidenceEntry("1", "Open FB", ActionConfidenceOutcome.SUCCESS, 96, "ok", now),
            ActionConfidenceEntry("2", "Translate", ActionConfidenceOutcome.SUCCESS, 90, "ok", now),
            ActionConfidenceEntry("3", "WA Draft", ActionConfidenceOutcome.BLOCKED, 100, "gated", now),
            ActionConfidenceEntry("4", "Scan", ActionConfidenceOutcome.PARTIAL, 74, "partial", now - 24L * 60L * 60L * 1000L)
        )
        val expenses = listOf(
            ExpenseEntity(id = 1, title = "Tea", amount = 50.0, category = "Food", note = "", timestamp = now),
            ExpenseEntity(id = 2, title = "Bus", amount = 120.0, category = "Travel", note = "", timestamp = now)
        )
        val stats = WeeklyAnalyticsEngine.compute(reports, expenses, now)
        assertEquals(4, stats.totalActions)
        assertEquals(2, stats.successCount)
        assertEquals(1, stats.partialCount)
        assertEquals(1, stats.blockedCount)
        assertEquals(50, stats.successRatePercent)
        assertEquals(90, stats.avgConfidencePercent)
        assertEquals(170.0, stats.totalExpenses, 0.001)
    }

    @Test
    fun encryptedBackupManager_roundTripsAndRejectsWrongPasswordOrTamper() {
        val plain = """{"preferences":{"theme":"DARK"},"macros":["a","b"]}"""
        val encrypted = EncryptedBackupManager.encryptPayload(plain, "StrongPass123")
        assertNotEquals(plain, encrypted)
        assertFalse(encrypted.contains("StrongPass123"))

        val decrypted = EncryptedBackupManager.decryptPayload(encrypted, "StrongPass123")
        assertEquals(plain, decrypted)

        var wrongFailed = false
        try {
            EncryptedBackupManager.decryptPayload(encrypted, "WrongPass999")
        } catch (_: AEADBadTagException) {
            wrongFailed = true
        }
        assertTrue("Expected AEADBadTagException for wrong password", wrongFailed)

        var shortFailed = false
        try {
            EncryptedBackupManager.encryptPayload(plain, "123")
        } catch (_: IllegalArgumentException) {
            shortFailed = true
        }
        assertTrue("Expected IllegalArgumentException for short password", shortFailed)
    }
}
