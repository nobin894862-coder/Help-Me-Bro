package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.agent.AgentCommandIntent
import com.example.core.agent.AgentCommandRouter
import com.example.core.agent.InstalledAppLauncher
import com.example.core.agent.ScreenSnapshot
import com.example.core.overlay.OverlayAgentHub
import com.example.core.safety.AppSecurityManager
import com.example.core.safety.SecretRedactor
import com.example.core.safety.SensitiveAppGuard
import com.example.core.service.AccessibilityBridge
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class SecurityAndAppControlTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        OverlayAgentHub.resetForNewSession()
        AppSecurityManager.removeMasterPin(context)
        AccessibilityBridge.clearSensitiveCache()
    }

    @After
    fun tearDown() {
        OverlayAgentHub.resetForNewSession()
        AppSecurityManager.removeMasterPin(context)
        AccessibilityBridge.clearSensitiveCache()
    }

    @Test
    fun secretRedactor_masksPhoneNumbersWithoutBreakingPricesOrYears() {
        val raw = "Call +8801712345678 or 01812-345678 or +1 415 555 0199 at EURUSD 1.0845 in 2026"
        val masked = SecretRedactor.redact(raw)
        assertFalse(masked.contains("01712345678"))
        assertFalse(masked.contains("01812-345678"))
        assertFalse(masked.contains("415 555 0199"))
        assertTrue(masked.contains("[REDACTED_PHONE]"))
        assertTrue(masked.contains("1.0845"))
        assertTrue(masked.contains("2026"))
    }

    @Test
    fun appSecurityManager_usesSaltedPbkdf2AndEnforcesLockout() {
        AppSecurityManager.setMasterPin(context, "4829")
        assertTrue(AppSecurityManager.isPinSet(context))
        assertFalse(AppSecurityManager.verifyPin(context, "1111"))
        assertTrue(AppSecurityManager.verifyPin(context, "4829"))

        // Trigger 5-attempt lockout
        repeat(5) {
            assertFalse(AppSecurityManager.verifyPin(context, "0000"))
        }
        assertTrue(AppSecurityManager.lockoutUntilMs.value > System.currentTimeMillis())
        assertFalse(AppSecurityManager.verifyPin(context, "4829"))
    }

    @Test
    fun sensitiveAppGuard_blocksBankingAndAllowsSelfPackages() {
        assertTrue(SensitiveAppGuard.isSensitivePackage("com.bKash.customerapp"))
        assertTrue(SensitiveAppGuard.isSensitivePackage("com.konasl.nagad"))
        assertFalse(SensitiveAppGuard.isSensitivePackage("com.example"))
        assertFalse(SensitiveAppGuard.isSensitivePackage("com.aistudio.helpmebro.qxvknm"))

        assertTrue(InstalledAppLauncher.isKnownSensitiveQuery("বিকাশ"))
        assertTrue(InstalledAppLauncher.isKnownSensitiveQuery("Nagad"))
        assertFalse(InstalledAppLauncher.isKnownSensitiveQuery("Facebook"))
        assertFalse(InstalledAppLauncher.isKnownSensitiveQuery("WhatsApp"))
    }

    @Test
    fun accessibilityBridge_clearsSensitiveCachedSnapshotImmediately() {
        AccessibilityBridge.publishSnapshot(
            ScreenSnapshot(packageName = "com.example.demo", visibleTexts = listOf("Chart"))
        )
        assertEquals("com.example.demo", AccessibilityBridge.latestSnapshot.value?.packageName)
        AccessibilityBridge.clearSensitiveCache()
        assertNull(AccessibilityBridge.latestSnapshot.value)
        assertNull(AccessibilityBridge.latestSemanticScreen.value)
        assertNull(AccessibilityBridge.latestVisualFrame.value)
    }

    @Test
    fun commandRouter_parsesOpenAppCompoundScrollAndWhatsAppCompose() {
        assertEquals(
            AgentCommandIntent.OpenApp("facebook"),
            AgentCommandRouter.parseCommandIntent("আমার ফেসবুক ওপেন করো")
        )
        assertEquals(
            AgentCommandIntent.OpenApp("youtube"),
            AgentCommandRouter.parseCommandIntent("open YouTube")
        )
        assertEquals(
            AgentCommandIntent.OpenAppAndScroll("facebook", forward = true),
            AgentCommandRouter.parseCommandIntent("ফেসবুক ওপেন করে নিচে স্ক্রল করো")
        )
        val waBn = AgentCommandRouter.parseCommandIntent("WhatsApp ওপেন করে সানাউল্লাহকে How are you পাঠাও")
        assertTrue("Expected ComposeWhatsAppMessage, got $waBn", waBn is AgentCommandIntent.ComposeWhatsAppMessage)
        val waBnCmd = waBn as AgentCommandIntent.ComposeWhatsAppMessage
        assertEquals("সানাউল্লাহ", waBnCmd.recipientQuery)
        assertEquals("How are you", waBnCmd.messageText)

        val waEn = AgentCommandRouter.parseCommandIntent("open WhatsApp and send How are you to Sanaullah")
        assertTrue("Expected ComposeWhatsAppMessage, got $waEn", waEn is AgentCommandIntent.ComposeWhatsAppMessage)
        val waEnCmd = waEn as AgentCommandIntent.ComposeWhatsAppMessage
        assertEquals("Sanaullah", waEnCmd.recipientQuery)
        assertEquals("How are you", waEnCmd.messageText)

        // Plain open camera routes to app launcher; dual scan routes to DualCameraScan
        assertEquals(
            AgentCommandIntent.OpenApp("camera"),
            AgentCommandRouter.parseCommandIntent("open camera")
        )
        assertEquals(
            AgentCommandIntent.DualCameraScan,
            AgentCommandRouter.parseCommandIntent("ক্যামেরা দিয়ে স্ক্রিন দেখো")
        )
    }

    @Test
    fun overlayAgentHub_liveStepRedactsPhoneAndClearsOnStopOrInterrupt() {
        OverlayAgentHub.updateLiveStep(
            title = "WhatsApp",
            stepIndex = 2,
            totalSteps = 4,
            detail = "Searching +8801712345678..."
        )
        val step = OverlayAgentHub.liveStepProgress.value
        assertEquals(2, step?.stepIndex)
        assertEquals(4, step?.totalSteps)
        assertFalse(step?.detail.orEmpty().contains("01712345678"))
        assertTrue(step?.detail.orEmpty().contains("[REDACTED_PHONE]"))

        OverlayAgentHub.interruptCurrentWork("User tapped pause")
        assertNull(OverlayAgentHub.liveStepProgress.value)

        OverlayAgentHub.updateLiveStep("Facebook", 1, 2, "Opening...")
        OverlayAgentHub.stopAllOperations(context)
        assertNull(OverlayAgentHub.liveStepProgress.value)
    }
}
