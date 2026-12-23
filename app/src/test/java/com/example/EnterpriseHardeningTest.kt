package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.overlay.AgentStatus
import com.example.core.overlay.OverlayAgentHub
import com.example.core.overlay.ScreenFinding
import com.example.core.safety.BlockedAutomatedAction
import com.example.core.safety.EncryptedRuleCache
import com.example.core.safety.HumanConsentGate
import com.example.core.safety.SecretRedactor
import com.example.core.safety.SensitiveAppGuard
import com.example.core.safety.ZeroTrustActionPolicy
import com.example.data.local.AgentCorrectionRuleEntity
import kotlinx.coroutines.Job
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
class EnterpriseHardeningTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        OverlayAgentHub.resetForNewSession()
        EncryptedRuleCache.clearCache(context)
        HumanConsentGate.denyPending()
    }

    @Test
    fun secretRedactor_masksOtpsPinsCardsEmailsAndKeys() {
        val raw = "OTP: 482910 | পিন 4590 | Card 4532-1234-5678-9012 | user@bank.com | AIzaSyDummyKey1234567890"
        val masked = SecretRedactor.redact(raw)

        assertFalse(masked.contains("482910"))
        assertFalse(masked.contains("4590"))
        assertFalse(masked.contains("4532-1234-5678-9012"))
        assertFalse(masked.contains("user@bank.com"))
        assertFalse(masked.contains("AIzaSyDummyKey1234567890"))
        assertTrue(masked.contains("REDACTED"))
    }

    @Test
    fun sensitiveAppGuard_blocksBankingWalletsAndAllowsNormalApps() {
        assertTrue(SensitiveAppGuard.isSensitivePackage("com.bKash.customerapp"))
        assertTrue(SensitiveAppGuard.isSensitivePackage("com.konasl.nagad"))
        assertTrue(SensitiveAppGuard.isSensitivePackage("com.dbbl.mbs.apps.main"))
        assertTrue(SensitiveAppGuard.isSensitivePackage("com.paypal.android.p2pmobile"))
        assertTrue(SensitiveAppGuard.isSensitivePackage("com.x8bit.bitwarden"))
        assertTrue(SensitiveAppGuard.isSensitivePackage("com.acme.mobilebanking"))

        assertFalse(SensitiveAppGuard.isSensitivePackage("com.apexpulse.scanner"))
        assertFalse(SensitiveAppGuard.isSensitivePackage("com.example"))
        assertFalse(SensitiveAppGuard.isSensitivePackage("com.whatsapp"))
    }

    @Test
    fun zeroTrustActionPolicy_blocksAllAutomatedActions() {
        BlockedAutomatedAction.entries.forEach { category ->
            assertTrue(ZeroTrustActionPolicy.isAutomatedActionBlocked(category))
            assertTrue(ZeroTrustActionPolicy.blockedReason(category, isEn = true).isNotBlank())
            assertTrue(ZeroTrustActionPolicy.blockedReason(category, isEn = false).isNotBlank())
        }
    }

    @Test
    fun encryptedRuleCache_syncsAndFiltersByPackageAndEnabled() {
        val rules = listOf(
            AgentCorrectionRuleEntity(
                id = 1L,
                targetPackage = "com.apexpulse.scanner",
                correctionText = "Wait for 2 confirmations (OTP 123456)",
                isEnabled = true
            ),
            AgentCorrectionRuleEntity(
                id = 2L,
                targetPackage = "",
                correctionText = "Global concise voice rule",
                isEnabled = true
            ),
            AgentCorrectionRuleEntity(
                id = 3L,
                targetPackage = "com.other.app",
                correctionText = "Should not match scanner",
                isEnabled = true
            ),
            AgentCorrectionRuleEntity(
                id = 4L,
                targetPackage = "com.apexpulse.scanner",
                correctionText = "Disabled rule",
                isEnabled = false
            )
        )

        EncryptedRuleCache.syncFromRoom(context, rules)
        val activeForScanner = EncryptedRuleCache.getActiveRulesForPackage("com.apexpulse.scanner")

        assertEquals(2, activeForScanner.size)
        assertTrue(activeForScanner.any { it.id == 1L && !it.correctionText.contains("123456") })
        assertTrue(activeForScanner.any { it.id == 2L })
    }

    @Test
    fun humanConsentGate_requiresExplicitApprovalBeforeExecution() {
        var executed = false
        var denied = false

        HumanConsentGate.requestConsent(
            actionId = "test_clear_logs",
            titleBn = "নিশ্চিত করুন",
            titleEn = "Confirm",
            messageBn = "সব মুছবেন?",
            messageEn = "Clear all?",
            isDestructive = true,
            onDenied = { denied = true },
            onApproved = { executed = true }
        )

        assertNotNull(HumanConsentGate.pendingRequest.value)
        assertFalse(executed)

        HumanConsentGate.denyPending()
        assertNull(HumanConsentGate.pendingRequest.value)
        assertFalse(executed)
        assertTrue(denied)

        HumanConsentGate.requestConsent(
            actionId = "test_approve",
            titleBn = "নিশ্চিত করুন",
            titleEn = "Confirm",
            messageBn = "এগিয়ে যাবেন?",
            messageEn = "Proceed?",
            onApproved = { executed = true }
        )
        HumanConsentGate.approvePending()
        assertNull(HumanConsentGate.pendingRequest.value)
        assertTrue(executed)
    }

    @Test
    fun emergencyStop_wipesFindingsCollapsesOrbCancelsJobsAndEntersCritical() {
        val job = Job()
        OverlayAgentHub.registerActiveJob(job)
        OverlayAgentHub.setOverlayVisible(true)
        OverlayAgentHub.setOverlayExpanded(true)
        OverlayAgentHub.setSensitiveAppBlocked(true, "com.bKash.customerapp")
        OverlayAgentHub.publishScreenFinding(
            ScreenFinding(
                targetPackage = "com.example",
                headline = "Test Finding",
                details = "Details",
                spokenAnnouncement = "Spoken"
            )
        )

        assertNotNull(OverlayAgentHub.latestFinding.value)
        assertTrue(OverlayAgentHub.isOverlayExpanded.value)
        assertTrue(OverlayAgentHub.isSensitiveAppBlocked.value)

        OverlayAgentHub.stopAllOperations(context)

        assertTrue(job.isCancelled)
        assertNull(OverlayAgentHub.latestFinding.value)
        assertFalse(OverlayAgentHub.isOverlayExpanded.value)
        assertFalse(OverlayAgentHub.isOverlayVisible.value)
        assertFalse(OverlayAgentHub.isSensitiveAppBlocked.value)
        assertEquals("", OverlayAgentHub.blockedPackageName.value)
        assertEquals(AgentStatus.CRITICAL, OverlayAgentHub.agentStatus.value)
    }
}
