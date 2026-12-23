package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.ai.AgentLanguage
import com.example.core.ai.WakeWordStateHolder
import com.example.core.overlay.AgentStatus
import com.example.core.overlay.OverlayAgentHub
import com.example.core.overlay.SubAgentNode
import com.example.core.overlay.ThoughtLog
import com.example.ui.theme.appStringsFor
import kotlinx.coroutines.isActive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class OverlayAndLocalizationTest {

    @Before
    fun setUp() {
        OverlayAgentHub.resetForNewSession()
        OverlayAgentHub.onStopAudioAndServices = null
        OverlayAgentHub.onRemoveOverlayAndNotifyOverride = null
    }

    @Test
    fun agentStatus_containsAllSixRequiredStates() {
        val names = AgentStatus.entries.map { it.name }.toSet()
        assertEquals(setOf("IDLE", "LISTENING", "PROCESSING", "SPEAKING", "PAUSED", "CRITICAL"), names)
    }

    @Test
    fun subAgentNodeAndThoughtLog_storeExpectedFields() {
        val node = SubAgentNode(
            id = "trading_op",
            name = "Trading Operator (Demo)",
            status = AgentStatus.PROCESSING,
            activeTask = "Scanning EUR/USD"
        )
        assertEquals("trading_op", node.id)
        assertEquals(AgentStatus.PROCESSING, node.status)

        val log = ThoughtLog(thought = "Safety check active")
        assertTrue(log.timestamp > 0L)
        assertEquals("Safety check active", log.thought)
        assertTrue(log.formattedTime().matches(Regex("\\d{2}:\\d{2}:\\d{2}")))
    }

    @Test
    fun stopAllOperations_cancelsScopeStopsAudioAndLogsSafetyOverride() {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val scopeBefore = OverlayAgentHub.subAgentScope
        assertTrue(scopeBefore.isActive)

        var audioStopped = false
        var overlayRemovedAndNotified = false
        OverlayAgentHub.onStopAudioAndServices = { audioStopped = true }
        OverlayAgentHub.onRemoveOverlayAndNotifyOverride = { overlayRemovedAndNotified = true }
        OverlayAgentHub.setOverlayVisible(true)
        OverlayAgentHub.setServiceRunning(true)

        OverlayAgentHub.stopAllOperations(context)

        assertFalse(scopeBefore.isActive)
        assertNotSame(scopeBefore, OverlayAgentHub.subAgentScope)
        assertTrue(OverlayAgentHub.subAgentScope.isActive)
        assertTrue(audioStopped)
        assertTrue(overlayRemovedAndNotified)
        assertEquals(AgentStatus.CRITICAL, OverlayAgentHub.agentStatus.value)
        assertFalse(OverlayAgentHub.isOverlayVisible.value)
        assertFalse(OverlayAgentHub.isServiceRunning.value)
        assertTrue(
            OverlayAgentHub.thoughtLogs.value.first().thought.contains("SYSTEM STOPPED BY SAFETY OVERRIDE")
        )
    }

    @Test
    fun fullAppLocalization_switchesTabsAndStringsBetweenBanglaAndEnglish() {
        val context = ApplicationProvider.getApplicationContext<Context>()

        WakeWordStateHolder.setLanguage(context, AgentLanguage.BENGALI)
        val bn = appStringsFor(WakeWordStateHolder.uiState.value.selectedLanguage)
        assertEquals("ট্রেড", bn.tabTrade)
        assertEquals("ওয়েক/ওভারলে", bn.tabWakeOverlay)
        assertEquals("সেটিংস ও সেফটি", bn.subTabSettings)

        WakeWordStateHolder.setLanguage(context, AgentLanguage.ENGLISH)
        val en = appStringsFor(WakeWordStateHolder.uiState.value.selectedLanguage)
        assertEquals("Trade", en.tabTrade)
        assertEquals("Overlay", en.tabWakeOverlay)
        assertEquals("Settings", en.subTabSettings)
        assertEquals("SYSTEM STOPPED BY SAFETY OVERRIDE", en.overlayNotifStopped)
        assertEquals("Help Me Bro Listening", en.overlayNotifListening)
    }
}
