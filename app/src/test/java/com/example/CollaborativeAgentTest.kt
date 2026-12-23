package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.overlay.AgentStatus
import com.example.core.overlay.OverlayAgentHub
import com.example.core.overlay.ScreenFinding
import com.example.data.local.HelpMeBroDatabase
import com.example.data.local.HelpMeBroRepository
import com.example.ui.theme.BanglaAppStrings
import com.example.ui.theme.EnglishAppStrings
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class CollaborativeAgentTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        OverlayAgentHub.resetForNewSession()
        OverlayAgentHub.onInterruptSpeechAndVoice = null
        OverlayAgentHub.onSubmitCorrectionAndRescan = null
        OverlayAgentHub.onRequestScreenScan = null
    }

    @After
    fun tearDown() {
        OverlayAgentHub.resetForNewSession()
    }

    @Test
    fun interruptCurrentWork_cancelsActiveJobStopsSpeechAndTransitionsToPaused() {
        val started = CompletableDeferred<Unit>()
        val scope = OverlayAgentHub.ensureActiveScope()
        val activeJob = scope.launch {
            started.complete(Unit)
            kotlinx.coroutines.delay(10_000L)
        }
        OverlayAgentHub.registerActiveJob(activeJob)
        OverlayAgentHub.setAgentStatus(AgentStatus.PROCESSING)

        var speechStopped = false
        OverlayAgentHub.onInterruptSpeechAndVoice = { speechStopped = true }

        runBlocking { started.await() }
        OverlayAgentHub.interruptCurrentWork("User spoke")

        assertTrue(activeJob.isCancelled)
        assertTrue(speechStopped)
        assertTrue(OverlayAgentHub.isPausedByUser.value)
        assertEquals(AgentStatus.PAUSED, OverlayAgentHub.agentStatus.value)
        assertEquals("User spoke", OverlayAgentHub.pauseReason.value)
    }

    @Test
    fun interruptWithVoiceFlag_switchesToListeningStateInsteadOfPaused() {
        var speechStopped = false
        OverlayAgentHub.onInterruptSpeechAndVoice = { speechStopped = true }

        OverlayAgentHub.interruptCurrentWork("Voice barge-in", keepVoiceInputActive = true)

        assertTrue(speechStopped)
        assertFalse(OverlayAgentHub.isPausedByUser.value)
        assertTrue(OverlayAgentHub.isListeningForCorrection.value)
        assertEquals(AgentStatus.LISTENING, OverlayAgentHub.agentStatus.value)
    }

    @Test
    fun correctionRulePersistence_savesRedactsTogglesAndDeletesInRoom() = runBlocking {
        val db = HelpMeBroDatabase.getInstance(context)
        val repo = HelpMeBroRepository(db.dao())

        val ruleId = repo.addCorrectionRule(
            correctionText = "  এটা সাপোর্ট না, আগের রেজিস্ট্যান্স দেখো  ",
            targetPackage = "com.apexpulse.scanner"
        )
        assertTrue(ruleId > 0L)

        val rulesForPkg = repo.getActiveCorrectionRulesForPackage("com.apexpulse.scanner")
        assertTrue(rulesForPkg.any { it.id == ruleId && it.correctionText.contains("রেজিস্ট্যান্স") })

        // Global rule (empty targetPackage) applies to any app
        val globalId = repo.addCorrectionRule(
            correctionText = "Always prioritize trendline breakouts",
            targetPackage = ""
        )
        val anyAppRules = repo.getActiveCorrectionRulesForPackage("com.other.app")
        assertTrue(anyAppRules.any { it.id == globalId })

        repo.toggleCorrectionRule(ruleId, false)
        val afterDisable = repo.getActiveCorrectionRulesForPackage("com.apexpulse.scanner")
        assertFalse(afterDisable.any { it.id == ruleId })

        repo.deleteCorrectionRule(ruleId)
        repo.deleteCorrectionRule(globalId)
    }

    @Test
    fun submitCorrectionAndPublishFinding_updatesOverlayHubStateCleanly() {
        var capturedText = ""
        var capturedPkg = ""
        var focusRestored = false

        OverlayAgentHub.onSetOverlayFocusable = { focusable ->
            if (!focusable) focusRestored = true
        }
        OverlayAgentHub.onSubmitCorrectionAndRescan = { text, pkg ->
            capturedText = text
            capturedPkg = pkg
        }

        OverlayAgentHub.submitCorrection("Look at 15m resistance", "com.apexpulse.scanner")
        assertEquals("Look at 15m resistance", capturedText)
        assertEquals("com.apexpulse.scanner", capturedPkg)
        assertTrue(focusRestored)

        OverlayAgentHub.publishScreenFinding(
            ScreenFinding(
                targetPackage = "com.apexpulse.scanner",
                headline = "সাপোর্ট জোন চিহ্নিত করলাম",
                details = "স্পষ্ট সাপোর্ট ও ভলিউম কনফার্মেশন দেখা যাচ্ছে।",
                spokenAnnouncement = "সাপোর্ট জোন চিহ্নিত করলাম",
                confidenceLabel = "নিশ্চিত",
                captureMethod = "ACCESSIBILITY_SCREEN_CAPTURE",
                appliedRulesCount = 1
            )
        )

        val finding = OverlayAgentHub.latestFinding.value
        assertNotNull(finding)
        assertEquals("সাপোর্ট জোন চিহ্নিত করলাম", finding?.headline)
        assertEquals(1, finding?.appliedRulesCount)
        assertTrue(BanglaAppStrings.applyCorrectionBtn.isNotBlank())
        assertTrue(EnglishAppStrings.applyCorrectionBtn.isNotBlank())
    }
}
