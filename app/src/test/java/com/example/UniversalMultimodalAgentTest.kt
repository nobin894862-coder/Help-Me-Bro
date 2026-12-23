package com.example

import android.content.Context
import android.graphics.Bitmap
import androidx.test.core.app.ApplicationProvider
import com.example.core.agent.AgentCommandIntent
import com.example.core.agent.AgentCommandRouter
import com.example.core.agent.GlobalSystemActionBridge
import com.example.core.agent.NormalizedBounds
import com.example.core.agent.OverlayZoneMarker
import com.example.core.agent.SemanticRole
import com.example.core.agent.SemanticScreenModel
import com.example.core.agent.SemanticUiElement
import com.example.core.agent.ZoneType
import com.example.core.ai.DirectGeminiRestClient
import com.example.core.overlay.OverlayAgentHub
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config

@RunWith(RobolectricTestRunner::class)
@Config(sdk = [36])
class UniversalMultimodalAgentTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext()
        OverlayAgentHub.resetForNewSession()
    }

    @After
    fun tearDown() {
        OverlayAgentHub.resetForNewSession()
    }

    @Test
    fun commandRouter_parsesBanglaAndEnglishCommandsAccurately() {
        assertEquals(
            AgentCommandIntent.Scroll(forward = true),
            AgentCommandRouter.parseCommandIntent("নিচে স্ক্রল করো")
        )
        assertEquals(
            AgentCommandIntent.Scroll(forward = false),
            AgentCommandRouter.parseCommandIntent("scroll up please")
        )
        assertEquals(
            AgentCommandIntent.AdjustBrightness(deltaPercent = -20),
            AgentCommandRouter.parseCommandIntent("ব্রাইটনেস কমাও")
        )
        assertEquals(
            AgentCommandIntent.AdjustBrightness(deltaPercent = 20),
            AgentCommandRouter.parseCommandIntent("increase brightness")
        )
        assertEquals(
            AgentCommandIntent.AdjustVolume(deltaPercent = -20),
            AgentCommandRouter.parseCommandIntent("ভলিউম কমাও")
        )
        assertEquals(
            AgentCommandIntent.AdjustVolume(deltaPercent = 20),
            AgentCommandRouter.parseCommandIntent("volume up")
        )
        assertEquals(
            AgentCommandIntent.OpenWifiPanel,
            AgentCommandRouter.parseCommandIntent("WiFi প্যানেল খোলো")
        )
        assertEquals(
            AgentCommandIntent.DualCameraScan,
            AgentCommandRouter.parseCommandIntent("ক্যামেরা দিয়ে স্ক্রিন দেখো")
        )
        assertEquals(
            AgentCommandIntent.ClickElement("Confirm"),
            AgentCommandRouter.parseCommandIntent("'Confirm' ক্লিক করো")
        )
        val correction = AgentCommandRouter.parseCommandIntent("এটা সাপোর্ট না, রেজিস্ট্যান্স")
        assertTrue(correction is AgentCommandIntent.Correction)
    }

    @Test
    fun buildZonesFromSemanticScreen_mapsNormalAppsAndBlocksSensitiveBankingApps() {
        val sampleElements = listOf(
            SemanticUiElement(
                semanticId = "btn_1",
                label = "Confirm Trade",
                role = SemanticRole.BUTTON,
                bounds = NormalizedBounds(40, 200, 320, 280),
                isClickable = true,
                isScrollable = false,
                isEditable = false,
                isEnabled = true,
                depth = 1
            ),
            SemanticUiElement(
                semanticId = "inp_1",
                label = "Amount",
                role = SemanticRole.TEXT_INPUT,
                bounds = NormalizedBounds(40, 300, 360, 360),
                isClickable = true,
                isScrollable = false,
                isEditable = true,
                isEnabled = true,
                depth = 1
            ),
            SemanticUiElement(
                semanticId = "modal_1",
                label = "Confirm Dialog",
                role = SemanticRole.MODAL_DIALOG,
                bounds = NormalizedBounds(20, 180, 420, 500),
                isClickable = false,
                isScrollable = false,
                isEditable = false,
                isEnabled = true,
                depth = 0
            ),
            SemanticUiElement(
                semanticId = "txt_skip",
                label = "Plain Label",
                role = SemanticRole.TEXT_LABEL,
                bounds = NormalizedBounds(40, 400, 200, 430),
                isClickable = false,
                isScrollable = false,
                isEditable = false,
                isEnabled = true,
                depth = 2
            )
        )

        val normalModel = SemanticScreenModel(
            packageName = "com.example.chartviewer",
            windowSignature = "sig_1",
            hasModalPrompt = true,
            scrollableCount = 0,
            elements = sampleElements,
            navigationChangedFromPrevious = false
        )
        val normalZones = GlobalSystemActionBridge.buildZonesFromSemanticScreen(normalModel)
        assertEquals(3, normalZones.size)
        assertEquals(ZoneType.BUTTON, normalZones[0].zoneType)
        assertEquals(ZoneType.INPUT, normalZones[1].zoneType)
        assertEquals(ZoneType.MODAL, normalZones[2].zoneType)

        val bankingModel = normalModel.copy(packageName = "com.bKash.customerapp")
        val bankingZones = GlobalSystemActionBridge.buildZonesFromSemanticScreen(bankingModel)
        assertTrue(bankingZones.isEmpty())
    }

    @Test
    fun overlayAgentHub_redactsZonesAndClearsOnSensitiveShieldOrEmergencyStop() {
        var lastCallbackVisible = false
        var lastCallbackCount = -1
        OverlayAgentHub.onUpdateZoneOverlayWindow = { zones, visible ->
            lastCallbackCount = zones.size
            lastCallbackVisible = visible
        }

        val zoneWithSecret = OverlayZoneMarker(
            id = "z1",
            label = "OTP 123456 token",
            zoneType = ZoneType.CHART_SUPPORT,
            left = 100f,
            top = 200f,
            right = 400f,
            bottom = 350f,
            isNormalized1000 = true
        )
        OverlayAgentHub.publishDetectedZones(listOf(zoneWithSecret))
        assertEquals(1, OverlayAgentHub.detectedZones.value.size)
        assertTrue(lastCallbackVisible)
        assertEquals(1, lastCallbackCount)
        assertFalse(OverlayAgentHub.detectedZones.value.first().label.contains("123456"))

        OverlayAgentHub.setSensitiveAppBlocked(true, "com.bKash.customerapp")
        assertTrue(OverlayAgentHub.detectedZones.value.isEmpty())
        assertFalse(lastCallbackVisible)
        assertEquals(0, lastCallbackCount)

        OverlayAgentHub.setSensitiveAppBlocked(false, "")
        OverlayAgentHub.publishDetectedZones(listOf(zoneWithSecret))
        assertEquals(1, OverlayAgentHub.detectedZones.value.size)

        OverlayAgentHub.stopAllOperations(context)
        assertTrue(OverlayAgentHub.detectedZones.value.isEmpty())
        assertFalse(lastCallbackVisible)

        OverlayAgentHub.onUpdateZoneOverlayWindow = null
    }

    @Test
    fun overlayAgentHub_togglesZoneMarkersAndAutoBargeInState() {
        OverlayAgentHub.setShowZoneMarkers(false)
        assertFalse(OverlayAgentHub.showZoneMarkers.value)
        OverlayAgentHub.setShowZoneMarkers(true)
        assertTrue(OverlayAgentHub.showZoneMarkers.value)

        OverlayAgentHub.setAutoBargeInEnabled(false)
        assertFalse(OverlayAgentHub.autoBargeInEnabled.value)
        OverlayAgentHub.setAutoBargeInEnabled(true)
        assertTrue(OverlayAgentHub.autoBargeInEnabled.value)
    }

    @Test
    fun directGeminiRestClient_embedsBothScreenAndCameraBitmapsInDualStreamPayload() {
        val screenBmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val cameraBmp = Bitmap.createBitmap(16, 16, Bitmap.Config.ARGB_8888)
        val client = DirectGeminiRestClient()
        val payload = client.buildChatPayloadJson(
            systemPromptText = "System",
            historyMessages = emptyList(),
            userPromptText = "Analyze both",
            attachedBitmap = screenBmp,
            extraBitmaps = listOf(cameraBmp)
        )
        val parts = payload.getJSONArray("contents").getJSONObject(0).getJSONArray("parts")
        var inlineImageCount = 0
        for (i in 0 until parts.length()) {
            if (parts.getJSONObject(i).has("inlineData")) {
                inlineImageCount++
            }
        }
        assertEquals(2, inlineImageCount)
        screenBmp.recycle()
        cameraBmp.recycle()
    }
}
