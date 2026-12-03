package com.rembrowser.rembrowse.service

import android.content.Intent
import android.content.pm.ServiceInfo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.RemBrowseApplication
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** The service is only stopped once it is in the foreground: Android crashes an app that stops it sooner. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class KeepAliveServiceTest {

    private val app = ApplicationProvider.getApplicationContext<RemBrowseApplication>()
    private val control = KeepAliveService.control(app)

    private fun nextStart(): Intent? = shadowOf(app).nextStartedService

    @Test
    fun aStopBeforeTheServiceIsLive_waitsForIt_andTheServiceStopsItselfAfterStartForeground() {
        assertTrue(control.show(KeepAliveReasons(1, false)))
        assertEquals(KeepAliveService::class.java.name, nextStart()?.component?.className)

        // The session failed at once: stopped before the service was made, and again between
        // its creation and its start (two separate messages on the main thread)
        control.stop()
        assertNull("Not stopped from outside before startForeground", shadowOf(app).nextStoppedService)
        val controller = Robolectric.buildService(KeepAliveService::class.java).create()
        control.stop()
        val service = shadowOf(controller.get())
        assertFalse("Created but not live: the stop waits", service.isStoppedBySelf)

        // The start arrives with nothing left to keep alive (the keep-alive was never asked)
        assertNull(app.backgroundKeepAlive.current)
        controller.startCommand(0, 1)
        assertEquals(
            "startForeground was called first, as a specialUse service",
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE,
            controller.get().foregroundServiceType
        )
        assertTrue("…and then it stopped itself", service.isForegroundStopped && service.isStoppedBySelf)
        controller.destroy()

        // A later reason starts a new service instead of going to the stopped one
        assertTrue(control.show(KeepAliveReasons(1, false)))
        assertEquals(KeepAliveService::class.java.name, nextStart()?.component?.className)
        Robolectric.buildService(KeepAliveService::class.java).create().startCommand(0, 2).destroy()
    }

    @Test
    fun aSecondShowWhileAStartIsOnItsWay_sendsNoSecondStart() {
        assertTrue(control.show(KeepAliveReasons(1, false)))
        assertNotNull(nextStart())
        assertTrue(control.show(KeepAliveReasons(2, false)))
        assertNull(nextStart())
        Robolectric.buildService(KeepAliveService::class.java).create().startCommand(0, 1).destroy()
    }
}
