package com.rembrowser.rembrowse.data

import android.app.AlarmManager
import android.app.Application
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Intent
import android.os.Looper
import android.os.SystemClock
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import java.time.Duration
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.Implementation
import org.robolectric.annotation.Implements
import org.robolectric.shadows.ShadowClipboardManager

/** A password on the clipboard: marked for Android, and gone after a minute. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class PasswordClipboardTest {

    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val android = app.getSystemService(ClipboardManager::class.java)
    private val alarms = shadowOf(app.getSystemService(AlarmManager::class.java))
    private val clipboard = AndroidPasswordClipboard(app)

    private val onIt: String? get() = android.primaryClip?.getItemAt(0)?.text?.toString()
    private fun pass(seconds: Long) = shadowOf(Looper.getMainLooper()).idleFor(Duration.ofSeconds(seconds))
    private fun alarmGoesOff() = PasswordClipboardReceiver().onReceive(app, Intent())

    @Test
    fun aPassword_isMarkedAsSensitive_andLeavesAfterAMinute() {
        clipboard.copy("hunter2")
        assertEquals("hunter2", onIt)
        val description = android.primaryClipDescription!!
        assertTrue(description.extras!!.getBoolean(ClipDescription.EXTRA_IS_SENSITIVE))
        assertEquals("Nothing beside it says what it is for", "", description.label)

        pass(59)
        assertEquals("hunter2", onIt)
        pass(1)
        assertFalse(android.hasPrimaryClip())
        assertTrue("The alarm isn't needed any more", alarms.scheduledAlarms.isEmpty())
    }

    @Test
    fun whatWasCopiedSince_stays() {
        clipboard.copy("hunter2")
        android.setPrimaryClip(ClipData.newPlainText("", "a recipe"))
        pass(60)
        assertEquals("a recipe", onIt)
    }

    @Test
    fun copiedAgain_itHasItsWholeMinute() {
        clipboard.copy("hunter2")
        pass(40)
        clipboard.copy("correct horse")
        pass(40)
        assertEquals("correct horse", onIt)
        assertEquals("One alarm at a time", 1, alarms.scheduledAlarms.size)
        pass(20)
        assertFalse(android.hasPrimaryClip())
    }

    @Test
    fun withRemBrowseStopped_anAlarmDoesIt() {
        clipboard.copy("hunter2")
        val alarm = alarms.scheduledAlarms.single()
        assertEquals(AlarmManager.ELAPSED_REALTIME, alarm.type)
        assertTrue("Battery Saver holds other alarms back until RemBrowse is opened again", alarm.isAllowWhileIdle)
        assertEquals(SystemClock.elapsedRealtime() + 60_000, alarm.triggerAtMs)
        val intent = shadowOf(alarm.operation).savedIntent
        assertEquals(PasswordClipboardReceiver::class.java.name, intent.component!!.className)
        assertEquals("The alarm knows nothing of it", null, intent.extras)

        alarmGoesOff()
        assertFalse(android.hasPrimaryClip())
    }

    @Test
    fun theAlarm_leavesAloneWhatWasCopiedSince() {
        clipboard.copy("hunter2")
        android.setPrimaryClip(ClipData.newPlainText("", "a recipe"))
        alarmGoesOff()
        assertEquals("a recipe", onIt)
    }

    /** Android tells only the app in front what is on the clipboard. */
    @Implements(ClipboardManager::class)
    class ClipboardFromTheBackground : ShadowClipboardManager() {
        @Implementation
        public override fun getPrimaryClipDescription(): ClipDescription? = null
    }

    @Test
    @Config(shadows = [ClipboardFromTheBackground::class])
    fun inTheBackground_itIsClearedWithoutLooking() {
        clipboard.copy("hunter2")
        assertTrue(android.hasPrimaryClip())
        pass(60)
        assertFalse(android.hasPrimaryClip())
    }
}
