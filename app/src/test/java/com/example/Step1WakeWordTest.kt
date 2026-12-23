package com.example

import android.content.Context
import android.content.Intent
import androidx.test.core.app.ApplicationProvider
import com.example.core.ai.AgentIdentityConfig
import com.example.core.ai.AgentLanguage
import com.example.core.ai.LocalWakeWordEngine
import com.example.core.ai.OfflineAvailabilityResult
import com.example.core.ai.StrictLocalWakeWordMatcher
import com.example.core.ai.WakeWordListenStatus
import com.example.core.ai.WakeWordStateHolder
import com.example.core.service.BootCompletedReceiver
import com.example.core.service.WakeWordForegroundService
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class Step1WakeWordTest {

    @Test
    fun strictWakeWordMatcher_triggersOnlyOnEnglishHelpMeBro() {
        assertTrue(StrictLocalWakeWordMatcher.matches("Help Me Bro"))
        assertTrue(StrictLocalWakeWordMatcher.matches("hey help me bro please"))
        assertTrue(StrictLocalWakeWordMatcher.matches("helpmebro"))

        assertFalse(StrictLocalWakeWordMatcher.matches("হেল্প মি ব্রো"))
        assertFalse(StrictLocalWakeWordMatcher.matches("hello bro"))
        assertFalse(StrictLocalWakeWordMatcher.matches(""))
    }

    @Test
    fun agentIdentityConfig_formatsExactBanglaAndEnglishBossResponses() {
        assertEquals(
            "হ্যাঁ বস, বলুন, কীভাবে সাহায্য করতে পারি?",
            AgentIdentityConfig.wakeResponse(AgentLanguage.BENGALI)
        )
        assertEquals(
            "Yes boss, how can I help?",
            AgentIdentityConfig.wakeResponse(AgentLanguage.ENGLISH)
        )
        assertEquals("এজেন্ট শুনছে", AgentIdentityConfig.NOTIFICATION_LISTENING_TEXT)
        assertEquals("বন্ধ করুন", AgentIdentityConfig.NOTIFICATION_STOP_ACTION_TEXT)
        assertEquals("অফলাইন প্যাক নেই", AgentIdentityConfig.OFFLINE_PACK_MISSING_TEXT)
    }

    @Test
    fun localWakeWordEngine_neverFallsBackToServerAndShowsOfflinePackMissing() = runBlocking {
        val context = ApplicationProvider.getApplicationContext<Context>()
        val engine = LocalWakeWordEngine(context)

        val result = engine.verifyStrictOfflineAvailability()
        assertTrue(result is OfflineAvailabilityResult.Unavailable)
        assertEquals(
            "অফলাইন প্যাক নেই",
            (result as OfflineAvailabilityResult.Unavailable).message
        )

        WakeWordStateHolder.setOfflinePackMissing()
        val state = WakeWordStateHolder.uiState.value
        assertFalse(state.isServiceRunning)
        assertTrue(state.status is WakeWordListenStatus.OfflinePackMissing)
        assertEquals(
            "অফলাইন প্যাক নেই",
            (state.status as WakeWordListenStatus.OfflinePackMissing).message
        )
    }

    @Test
    fun bootCompletedReceiver_neverAutoStartsWakeWordService() {
        val context = ApplicationProvider.getApplicationContext<android.app.Application>()
        val receiver = BootCompletedReceiver()
        receiver.onReceive(context, Intent(Intent.ACTION_BOOT_COMPLETED))

        val nextService = shadowOf(context).nextStartedService
        // WakeWordForegroundService must NEVER be auto-started on boot
        assertTrue(
            nextService == null ||
                nextService.component?.className != WakeWordForegroundService::class.java.name
        )
        assertNull(
            if (nextService?.component?.className == WakeWordForegroundService::class.java.name) nextService else null
        )
    }
}
