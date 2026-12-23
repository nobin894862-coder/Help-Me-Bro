package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.agent.ActionConfidenceOutcome
import com.example.core.agent.ActionConfidenceTracker
import com.example.core.agent.AgentCommandIntent
import com.example.core.agent.AgentCommandRouter
import com.example.core.agent.RoutineMacroManager
import com.example.ui.components.ContactDisambiguationGate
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
class ProFeaturesTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        RoutineMacroManager.init(context)
        ActionConfidenceTracker.init(context)
        ActionConfidenceTracker.clearAll(context)
        ContactDisambiguationGate.cancel()
        // Remove any custom macros from previous test runs
        RoutineMacroManager.macros.value.filterNot { it.isBuiltIn }.forEach {
            RoutineMacroManager.deleteCustomMacro(context, it.id)
        }
    }

    @After
    fun tearDown() {
        ActionConfidenceTracker.clearAll(context)
        ContactDisambiguationGate.cancel()
        RoutineMacroManager.macros.value.filterNot { it.isBuiltIn }.forEach {
            RoutineMacroManager.deleteCustomMacro(context, it.id)
        }
    }

    @Test
    fun routineMacroManager_matchesBuiltInsInBanglaAndEnglish() {
        assertEquals("builtin_morning_briefing", RoutineMacroManager.findMatchingMacro("মর্নিং ব্রিফিং")?.id)
        assertEquals("builtin_morning_briefing", RoutineMacroManager.findMatchingMacro("Morning Briefing")?.id)
        assertEquals("builtin_evening_check", RoutineMacroManager.findMatchingMacro("ইভনিং চেক")?.id)
        assertEquals("builtin_evening_check", RoutineMacroManager.findMatchingMacro("evening check")?.id)
        assertEquals("builtin_clean_scan", RoutineMacroManager.findMatchingMacro("দ্রুত স্ক্যান")?.id)

        val parsed = AgentCommandRouter.parseCommandIntent("বস মর্নিং ব্রিফিং দাও")
        assertTrue("Expected RunRoutineMacro, got $parsed", parsed is AgentCommandIntent.RunRoutineMacro)
        assertEquals("builtin_morning_briefing", (parsed as AgentCommandIntent.RunRoutineMacro).macro.id)
    }

    @Test
    fun routineMacroManager_addsRedactsMatchesAndDeletesCustomMacro() {
        val added = RoutineMacroManager.addCustomMacro(
            context = context,
            title = "আমার ফিড +8801712345678",
            triggerPhrase = "ফিড খোলো",
            commandSequence = "ফেসবুক ওপেন করে নিচে স্ক্রল করো"
        )
        assertNotNull(added)
        val macro = added!!
        assertFalse(macro.titleBn.contains("01712345678"))
        assertTrue(macro.titleBn.contains("[REDACTED_PHONE]"))

        val routed = AgentCommandRouter.parseCommandIntent("দয়া করে ফিড খোলো")
        assertTrue("Expected RunRoutineMacro, got $routed", routed is AgentCommandIntent.RunRoutineMacro)
        assertEquals(macro.id, (routed as AgentCommandIntent.RunRoutineMacro).macro.id)

        RoutineMacroManager.deleteCustomMacro(context, macro.id)
        assertNull(RoutineMacroManager.findMatchingMacro("ফিড খোলো"))
    }

    @Test
    fun contactDisambiguationGate_redactsPhoneDeduplicatesAndHandlesSelectionAndCancel() {
        var selected: String? = null
        var cancelled = false

        ContactDisambiguationGate.requestSelection(
            queryName = "সানাউল্লাহ 01812-345678",
            candidates = listOf(
                "সানাউল্লাহ অফিস (+8801712345678)",
                "সানাউল্লাহ অফিস (+8801712345678)",
                "সানাউল্লাহ কলেজ",
                "Sanaullah 3",
                "Sanaullah 4",
                "Sanaullah 5",
                "Sanaullah 6",
                "Sanaullah 7"
            ),
            onCancelled = { cancelled = true },
            onSelected = { selected = it }
        )

        val pending = ContactDisambiguationGate.pending.value
        assertNotNull(pending)
        assertFalse(pending!!.queryName.contains("01812-345678"))
        assertTrue(pending.queryName.contains("[REDACTED_PHONE]"))
        assertEquals(6, pending.candidates.size)
        assertFalse(pending.candidates[0].contains("01712345678"))
        assertTrue(pending.candidates[0].contains("[REDACTED_PHONE]"))

        ContactDisambiguationGate.selectCandidate(pending.candidates[1])
        assertNull(ContactDisambiguationGate.pending.value)
        assertEquals("সানাউল্লাহ কলেজ", selected)
        assertFalse(cancelled)

        // Now verify cancel flow
        ContactDisambiguationGate.requestSelection(
            queryName = "রহিম",
            candidates = listOf("রহিম ভাই", "রহিম বন্ধু"),
            onCancelled = { cancelled = true },
            onSelected = { selected = it }
        )
        assertNotNull(ContactDisambiguationGate.pending.value)
        ContactDisambiguationGate.cancel()
        assertNull(ContactDisambiguationGate.pending.value)
        assertTrue(cancelled)
    }

    @Test
    fun actionConfidenceTracker_redactsClampsCapsAt30OrdersNewestFirstAndClears() {
        ActionConfidenceTracker.record(
            context = context,
            actionName = "WhatsApp +8801712345678",
            outcome = ActionConfidenceOutcome.SUCCESS,
            confidencePercent = 142,
            summary = "Sent message; OTP 492817 ignored"
        )
        val first = ActionConfidenceTracker.entries.value.first()
        assertFalse(first.actionName.contains("01712345678"))
        assertTrue(first.actionName.contains("[REDACTED_PHONE]"))
        assertEquals(100, first.confidencePercent)

        ActionConfidenceTracker.record(
            context = context,
            actionName = "Negative Clamp Test",
            outcome = ActionConfidenceOutcome.RETRY_NEEDED,
            confidencePercent = -15,
            summary = "Retried"
        )
        val latest = ActionConfidenceTracker.entries.value.first()
        assertEquals("Negative Clamp Test", latest.actionName)
        assertEquals(0, latest.confidencePercent)

        // Add 35 more to confirm cap at 30
        repeat(35) { i ->
            ActionConfidenceTracker.record(
                context = context,
                actionName = "Step $i",
                outcome = ActionConfidenceOutcome.PARTIAL,
                confidencePercent = 70,
                summary = "Summary $i"
            )
        }
        assertEquals(30, ActionConfidenceTracker.entries.value.size)
        assertEquals("Step 34", ActionConfidenceTracker.entries.value.first().actionName)

        ActionConfidenceTracker.clearAll(context)
        assertTrue(ActionConfidenceTracker.entries.value.isEmpty())
    }
}
