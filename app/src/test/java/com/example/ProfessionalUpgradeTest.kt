package com.example

import android.content.Context
import androidx.room.Room
import androidx.test.core.app.ApplicationProvider
import com.example.core.agent.ActionPlanPreviewGate
import com.example.core.agent.IntelligentRetryExecutor
import com.example.core.agent.NormalizedBounds
import com.example.core.agent.SemanticRole
import com.example.core.agent.SemanticScreenModel
import com.example.core.agent.SemanticUiElement
import com.example.core.ai.AgentLanguage
import com.example.data.local.CallScreeningEntity
import com.example.data.local.ExpenseEntity
import com.example.data.local.HelpMeBroDatabase
import com.example.data.local.NumberIntelEntity
import com.example.data.local.SocialCommentEntity
import com.example.data.local.VoiceMemoEntity
import com.example.ui.theme.appStringsFor
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.runBlocking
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
class ProfessionalUpgradeTest {

    private lateinit var context: Context
    private lateinit var db: HelpMeBroDatabase

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        db = Room.inMemoryDatabaseBuilder(context, HelpMeBroDatabase::class.java)
            .allowMainThreadQueries()
            .build()
        ActionPlanPreviewGate.cancelPendingPlan()
    }

    @After
    fun tearDown() {
        db.close()
        ActionPlanPreviewGate.cancelPendingPlan()
    }

    @Test
    fun postActionVerification_detectsUnchangedVsChangedScreens() {
        val button = SemanticUiElement(
            semanticId = "btn_save",
            label = "Save",
            role = SemanticRole.BUTTON,
            bounds = NormalizedBounds(100, 200, 300, 280),
            isClickable = true,
            isScrollable = false,
            isEditable = false,
            isEnabled = true,
            depth = 2
        )
        val before = SemanticScreenModel(
            packageName = "com.example.demo",
            windowSignature = "sig_v1",
            hasModalPrompt = false,
            scrollableCount = 0,
            elements = listOf(button),
            navigationChangedFromPrevious = false
        )
        val identicalAfter = before.copy()
        assertFalse(IntelligentRetryExecutor.hasPostActionStateChanged(before, identicalAfter, button))

        val changedSignatureAfter = before.copy(windowSignature = "sig_v2")
        assertTrue(IntelligentRetryExecutor.hasPostActionStateChanged(before, changedSignatureAfter, button))

        val changedPackageAfter = before.copy(packageName = "com.example.other")
        assertTrue(IntelligentRetryExecutor.hasPostActionStateChanged(before, changedPackageAfter, button))

        assertTrue(IntelligentRetryExecutor.hasPostActionStateChanged(before, null, button))
    }

    @Test
    fun actionPlanPreviewGate_blocksExecutionUntilApprovedAndRedactsSecrets() {
        var executed = false
        var cancelled = false

        ActionPlanPreviewGate.requestPlanApproval(
            planId = "plan_1",
            titleBn = "অ্যাকশন প্ল্যান",
            titleEn = "Action Plan",
            stepsBn = listOf("OTP 482910 কখনো পাঠানো হবে না", "স্ক্রিন যাচাই করা হবে"),
            stepsEn = listOf("Never send OTP 482910", "Verify screen"),
            onCancelled = { cancelled = true },
            onApproved = { executed = true }
        )

        val pending = ActionPlanPreviewGate.pendingPlan.value
        assertNotNull(pending)
        assertFalse(executed)
        assertFalse(pending!!.stepsEn.first().contains("482910"))

        ActionPlanPreviewGate.cancelPendingPlan()
        assertNull(ActionPlanPreviewGate.pendingPlan.value)
        assertTrue(cancelled)
        assertFalse(executed)

        ActionPlanPreviewGate.requestPlanApproval(
            planId = "plan_2",
            titleBn = "দ্বিতীয় প্ল্যান",
            titleEn = "Second Plan",
            stepsBn = listOf("ধাপ ১"),
            stepsEn = listOf("Step 1"),
            onApproved = { executed = true }
        )
        ActionPlanPreviewGate.approvePendingPlan()
        assertTrue(executed)
        assertNull(ActionPlanPreviewGate.pendingPlan.value)
    }

    @Test
    fun toolsDao_persistsAllFiveSubScreenRecordTypes() = runBlocking {
        val dao = db.toolsDao()

        val callId = dao.insertCallRecord(
            CallScreeningEntity(
                callerNumber = "+8801711111111",
                callerName = "Test Caller",
                transcript = "Safe call note",
                intentLevel = "GREEN",
                summary = "Normal"
            )
        )
        dao.resolveCallRecord(callId)
        val calls = dao.observeCallRecords().first()
        assertEquals(1, calls.size)
        assertTrue(calls.first().isResolved)
        dao.deleteCallRecord(callId)
        assertTrue(dao.observeCallRecords().first().isEmpty())

        val expId = dao.insertExpense(
            ExpenseEntity(title = "Internet Bill", amount = 800.0, category = "Bills", note = "Monthly")
        )
        assertEquals(800.0, dao.observeExpenses().first().first().amount, 0.001)
        dao.deleteExpense(expId)
        assertTrue(dao.observeExpenses().first().isEmpty())

        val memoId = dao.insertVoiceMemo(
            VoiceMemoEntity(
                title = "Morning Plan",
                transcript = "Review demo setup at 10am",
                aiSummary = "Review demo setup",
                actionItems = "1. Check demo setup",
                isAiGenerated = true
            )
        )
        assertTrue(dao.observeVoiceMemos().first().first().isAiGenerated)
        dao.deleteVoiceMemo(memoId)
        assertTrue(dao.observeVoiceMemos().first().isEmpty())

        val socialId = dao.insertSocialComment(
            SocialCommentEntity(
                platform = "FACEBOOK",
                commenterName = "Rakib",
                commentText = "Nice app!",
                draftedReplyPrimary = "Thank you!"
            )
        )
        dao.approveSocialComment(socialId)
        assertTrue(dao.observeSocialComments().first().first().isApproved)
        dao.deleteSocialComment(socialId)
        assertTrue(dao.observeSocialComments().first().isEmpty())

        val intelId = dao.insertNumberIntel(
            NumberIntelEntity(
                phoneNumber = "+8801712345678",
                operatorName = "Grameenphone",
                region = "Bangladesh (Mobile Prefix)",
                riskLevel = "SAFE",
                summary = "Valid prefix"
            )
        )
        assertEquals("Grameenphone", dao.observeNumberIntel().first().first().operatorName)
        dao.deleteNumberIntel(intelId)
        assertTrue(dao.observeNumberIntel().first().isEmpty())
    }

    @Test
    fun appStringsFor_returnsDistinctBilingualLabels() {
        val bn = appStringsFor(AgentLanguage.BENGALI)
        val en = appStringsFor(AgentLanguage.ENGLISH)
        assertEquals(AgentLanguage.BENGALI, bn.language)
        assertEquals(AgentLanguage.ENGLISH, en.language)
        assertTrue(bn.consentConfirmBtn != en.consentConfirmBtn)
        assertTrue(bn.logsScreenTitle != en.logsScreenTitle)
    }
}
