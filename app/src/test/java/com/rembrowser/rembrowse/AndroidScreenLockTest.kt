package com.rembrowser.rembrowse

import android.app.Application
import android.app.KeyguardManager
import android.hardware.biometrics.BiometricManager.Authenticators.BIOMETRIC_STRONG
import android.hardware.biometrics.BiometricManager.Authenticators.DEVICE_CREDENTIAL
import android.hardware.biometrics.BiometricPrompt
import android.os.Looper
import androidx.activity.ComponentActivity
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowBiometricPrompt

/** The device's screen lock, asked for with Android's own dialog. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class AndroidScreenLockTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val lock = AndroidScreenLock(app)
    private val controller = Robolectric.buildActivity(ComponentActivity::class.java)
    private val answers = mutableListOf<Boolean>()

    private fun ask(detail: String? = null) {
        lock.ask("Show the password", detail) { answers += it }
        idle()
    }

    private fun idle() = shadowOf(Looper.getMainLooper()).idle()

    @Test
    fun aDeviceWithoutAPin_hasNone() {
        assertFalse(lock.isSet)
        shadowOf(app.getSystemService(KeyguardManager::class.java)).setIsDeviceSecure(true)
        assertTrue(lock.isSet)
    }

    @Test
    fun aFingerOrThePin_opensIt_andAWrongFingerIsNoAnswer() {
        lock.attach(controller.setup().get())
        ask()
        val prompt = ShadowBiometricPrompt.getCurrentPrompt()!!
        assertEquals("Show the password", prompt.title)
        assertNull(prompt.description)
        assertEquals(BIOMETRIC_STRONG or DEVICE_CREDENTIAL, prompt.allowedAuthenticators)

        ShadowBiometricPrompt.failCurrentSessionOnce()
        idle()
        assertTrue(answers.isEmpty())
        ShadowBiometricPrompt.authenticateCurrentSessionSuccessfully()
        idle()
        assertEquals(listOf(true), answers)
    }

    @Test
    fun itSaysMoreBelowTheTitle() {
        lock.attach(controller.setup().get())
        ask(detail = "Sync server: sync.example.com")
        assertEquals("Sync server: sync.example.com", ShadowBiometricPrompt.getCurrentPrompt()!!.description)
    }

    @Test
    fun goingBack_leavesItShut() {
        lock.attach(controller.setup().get())
        ask()
        ShadowBiometricPrompt.authenticateCurrentSessionWithError(BiometricPrompt.BIOMETRIC_ERROR_USER_CANCELED, "")
        idle()
        assertEquals(listOf(false), answers)
    }

    @Test
    fun comingBackFromTheFilePicker_itIsAskedForOnceTheWindowIsInFront() {
        lock.attach(controller.create().start().get())
        ask()
        assertNull("Android would say nothing, now or later", ShadowBiometricPrompt.getCurrentPrompt())
        controller.resume()
        idle()
        ShadowBiometricPrompt.authenticateCurrentSessionSuccessfully()
        idle()
        assertEquals(listOf(true), answers)
    }

    @Test
    fun withoutAWindow_itStaysShut() {
        val activity = controller.setup().get()
        lock.attach(activity)
        // The window that came up in its place stays
        lock.detach(Robolectric.buildActivity(ComponentActivity::class.java).get())
        ask()
        ShadowBiometricPrompt.authenticateCurrentSessionSuccessfully()
        idle()
        assertEquals(listOf(true), answers)

        lock.detach(activity)
        ask()
        assertEquals(listOf(true, false), answers)
    }
}
