package com.example

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import com.example.core.safety.AppSecurityManager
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
class AppSecurityTest {

    private lateinit var context: Context

    @Before
    fun setUp() {
        context = ApplicationProvider.getApplicationContext<Context>()
        AppSecurityManager.init(context)
        AppSecurityManager.removeMasterPin(context)
        AppSecurityManager.unlinkOwnerAccount(context)
    }

    @Test
    fun masterPinSetupAndVerificationWorks() {
        assertFalse(AppSecurityManager.isPinSet(context))
        AppSecurityManager.setMasterPin(context, "4920")
        assertTrue(AppSecurityManager.isPinSet(context))

        // Incorrect PIN fails
        assertFalse(AppSecurityManager.verifyPin(context, "0000"))
        assertEquals(1, AppSecurityManager.failedAttempts.value)

        // Correct PIN succeeds and resets failed attempts
        assertTrue(AppSecurityManager.verifyPin(context, "4920"))
        assertEquals(0, AppSecurityManager.failedAttempts.value)
        assertFalse(AppSecurityManager.isAppLocked.value)
    }

    @Test
    fun fiveFailedAttemptsTriggersLockout() {
        AppSecurityManager.setMasterPin(context, "1234")

        for (i in 1..4) {
            assertFalse(AppSecurityManager.verifyPin(context, "9999"))
            assertEquals(i, AppSecurityManager.failedAttempts.value)
            assertEquals(0L, AppSecurityManager.lockoutUntilMs.value)
        }

        // 5th failed attempt triggers 30-sec lockout
        assertFalse(AppSecurityManager.verifyPin(context, "9999"))
        assertEquals(5, AppSecurityManager.failedAttempts.value)
        assertTrue(AppSecurityManager.lockoutUntilMs.value > System.currentTimeMillis())

        // Even correct PIN is rejected during lockout window
        assertFalse(AppSecurityManager.verifyPin(context, "1234"))
    }

    @Test
    fun ownerProfileLinkAndHealthScore() {
        AppSecurityManager.linkOwnerAccount(
            context = context,
            email = "nobin894862@gmail.com",
            name = "নোবিন",
            phone = "+8801700000000",
            provider = "GOOGLE"
        )

        val profile = AppSecurityManager.ownerProfile.value
        assertTrue(profile.isLinked)
        assertEquals("nobin894862@gmail.com", profile.email)
        assertEquals("নোবিন", profile.name)
        assertEquals("GOOGLE", profile.authProvider)

        val score = AppSecurityManager.getSecurityHealthScore(context)
        assertTrue("Security score should be >= 50 with owner linked", score >= 50)
    }

    @Test
    fun flagSecureAntiSnoopToggle() {
        AppSecurityManager.toggleFlagSecure(context, false)
        assertFalse(AppSecurityManager.securityConfig.value.flagSecureAntiSnoop)

        AppSecurityManager.toggleFlagSecure(context, true)
        assertTrue(AppSecurityManager.securityConfig.value.flagSecureAntiSnoop)
    }

    @Test
    fun ownerPhotoAndCustomCockpitBackdropManagement() {
        assertEquals("", AppSecurityManager.ownerProfile.value.photoUri)
        assertEquals("", AppSecurityManager.securityConfig.value.customCockpitThemePhotoUri)

        // Set owner photo
        val samplePhotoUri = "content://media/external/images/media/42"
        AppSecurityManager.setOwnerPhotoUri(context, samplePhotoUri)
        assertEquals(samplePhotoUri, AppSecurityManager.ownerProfile.value.photoUri)

        // Set custom theme photo
        val sampleThemeUri = "content://media/external/images/media/99"
        AppSecurityManager.setCustomCockpitThemePhotoUri(context, sampleThemeUri)
        assertEquals(sampleThemeUri, AppSecurityManager.securityConfig.value.customCockpitThemePhotoUri)

        // Reset theme photo
        AppSecurityManager.resetCustomCockpitThemePhoto(context)
        assertEquals("", AppSecurityManager.securityConfig.value.customCockpitThemePhotoUri)
    }
}
