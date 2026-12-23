package com.example

import android.content.Context
import androidx.compose.ui.graphics.Color
import androidx.test.core.app.ApplicationProvider
import com.example.core.agent.IntelligentRetryExecutor
import com.example.core.agent.NormalizedBounds
import com.example.core.agent.RetryOutcome
import com.example.core.agent.SemanticRole
import com.example.core.agent.SemanticUiElement
import com.example.core.agent.UniversalUiTraversalEngine
import com.example.core.overlay.AgentStatus
import com.example.core.overlay.OverlayAgentHub
import com.example.core.safety.IntegrityStatus
import com.example.core.safety.SystemIntegrityMonitor
import com.example.ui.theme.CobaltPrimary
import com.example.ui.theme.InkPrimary
import com.example.ui.theme.PureWhiteCanvas
import com.example.ui.theme.PureWhiteSurface
import kotlinx.coroutines.runBlocking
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
class AutonomousAgentResilienceTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        OverlayAgentHub.resetForNewSession()
        IntelligentRetryExecutor.clearHistory(context)
    }

    @Test
    fun whiteProfessionalTheme_usesLightCanvasAndHighContrastInk() {
        assertEquals(Color(0xFFF8FAFC), PureWhiteCanvas)
        assertEquals(Color(0xFFFFFFFF), PureWhiteSurface)
        assertEquals(Color(0xFF0F172A), InkPrimary)
        assertEquals(Color(0xFF0F52BA), CobaltPrimary)
    }

    @Test
    fun universalUiTraversal_matchesElementsVisuallyAndDetectsNavigationOrModals() {
        val initialElements = listOf(
            SemanticUiElement(
                semanticId = "btn_1",
                label = "নিশ্চিত করুন",
                role = SemanticRole.BUTTON,
                bounds = NormalizedBounds(100, 800, 400, 900),
                isClickable = true,
                isScrollable = false,
                isEditable = false,
                isEnabled = true,
                depth = 2
            ),
            SemanticUiElement(
                semanticId = "list_1",
                label = "Recent Orders",
                role = SemanticRole.LIST_CONTAINER,
                bounds = NormalizedBounds(0, 200, 1080, 760),
                isClickable = false,
                isScrollable = true,
                isEditable = false,
                isEnabled = true,
                depth = 1
            ),
            SemanticUiElement(
                semanticId = "otp_leak",
                label = "OTP: 554433",
                role = SemanticRole.TEXT_LABEL,
                bounds = NormalizedBounds(40, 120, 600, 180),
                isClickable = false,
                isScrollable = false,
                isEditable = false,
                isEnabled = true,
                depth = 2
            )
        )

        val screen1 = UniversalUiTraversalEngine.buildModelFromElements(
            packageName = "com.demo.shop",
            elements = initialElements,
            hasModalPrompt = true
        )

        assertTrue(screen1.hasModalPrompt)
        assertEquals(1, screen1.scrollableCount)

        val matched = UniversalUiTraversalEngine.findBestMatchingElement(
            model = screen1,
            query = "নিশ্চিত",
            preferredRole = SemanticRole.BUTTON
        )
        assertNotNull(matched)
        assertEquals("btn_1", matched?.semanticId)

        val summaryLines = UniversalUiTraversalEngine.buildAiSummaryLines(screen1)
        assertTrue(summaryLines.any { it.contains("MODAL_PROMPT_ACTIVE") })
        assertTrue(summaryLines.none { it.contains("554433") })

        val screen2 = UniversalUiTraversalEngine.buildModelFromElements(
            packageName = "com.demo.shop",
            elements = listOf(
                matched!!.copy(label = "Checkout Complete")
            ),
            previousSignature = screen1.windowSignature
        )
        assertTrue(screen2.navigationChangedFromPrevious)
    }

    @Test
    fun intelligentRetryExecutor_recoversOnRetryAndPausesAfterThreeFailures() = runBlocking {
        var transientCount = 0
        var fallbackCalls = 0

        val recovered = IntelligentRetryExecutor.executeWithRetry(
            context = context,
            actionName = "Click Submit",
            targetPackage = "com.demo.shop",
            maxAttempts = 3,
            retryDelayMs = 0L,
            onFallbackBeforeRetry = { _, _ -> fallbackCalls++ }
        ) { attempt ->
            transientCount++
            if (attempt < 2) throw IllegalStateException("Element obscured")
            "OK_ON_SECOND"
        }

        assertTrue(recovered is RetryOutcome.Success)
        assertEquals("OK_ON_SECOND", (recovered as RetryOutcome.Success).value)
        assertEquals(2, recovered.attemptsUsed)
        assertEquals(1, fallbackCalls)

        val failed = IntelligentRetryExecutor.executeWithRetry(
            context = context,
            actionName = "Find Checkout",
            targetPackage = "com.demo.shop",
            maxAttempts = 3,
            retryDelayMs = 0L
        ) {
            throw NoSuchElementException("Target obscured")
        }

        assertTrue(failed is RetryOutcome.PausedWithAlert)
        val alert = (failed as RetryOutcome.PausedWithAlert).alert
        assertEquals(3, alert.attemptsUsed)
        assertTrue(alert.titleBn.contains("৩") || alert.titleBn.contains("3"))
        assertTrue(alert.recoveryGuideBn.isNotBlank())
        assertEquals(AgentStatus.PAUSED, OverlayAgentHub.agentStatus.value)
        assertTrue(OverlayAgentHub.isPausedByUser.value)
        assertNotNull(IntelligentRetryExecutor.state.value.lastDiagnosticAlert)

        val blocked = IntelligentRetryExecutor.executeWithRetry(
            context = context,
            actionName = "Tap Wallet",
            targetPackage = "com.bKash.customerapp",
            retryDelayMs = 0L
        ) {
            "SHOULD_NOT_RUN"
        }
        assertTrue(blocked is RetryOutcome.Blocked)
    }

    @Test
    fun systemIntegrityMonitor_detectsDegradationAndClearsOnRecovery() {
        val healthy = SystemIntegrityMonitor.evaluateHealthNow(
            context = context,
            emitNotificationOnDegradation = false,
            overrideAccessibilityReady = true,
            overrideAiReady = true,
            overrideVaultReady = true,
            overrideOverlayReady = true
        )
        assertEquals(IntegrityStatus.HEALTHY, healthy.status)
        assertFalse(SystemIntegrityMonitor.shouldShowBanner(healthy))

        val degraded = SystemIntegrityMonitor.evaluateHealthNow(
            context = context,
            emitNotificationOnDegradation = false,
            overrideAccessibilityReady = false,
            overrideAiReady = false,
            overrideVaultReady = true,
            overrideOverlayReady = true
        )
        assertEquals(IntegrityStatus.DEGRADED, degraded.status)
        assertTrue(SystemIntegrityMonitor.shouldShowBanner(degraded))
        assertTrue(degraded.issues.any { it.code == "ACCESSIBILITY_DISCONNECTED" })
        assertTrue(degraded.issues.any { it.code == "AI_NOT_CONFIGURED" })

        val recovered = SystemIntegrityMonitor.evaluateHealthNow(
            context = context,
            emitNotificationOnDegradation = false,
            overrideAccessibilityReady = true,
            overrideAiReady = true,
            overrideVaultReady = true,
            overrideOverlayReady = true
        )
        assertEquals(IntegrityStatus.HEALTHY, recovered.status)
        assertFalse(SystemIntegrityMonitor.shouldShowBanner(recovered))
    }
}
