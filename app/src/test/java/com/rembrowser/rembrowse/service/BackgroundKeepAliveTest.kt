package com.rembrowser.rembrowse.service

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** When RemBrowse keeps itself running in the background, and what its notification says. */
class BackgroundKeepAliveTest {

    private class RecordingControl : KeepAliveServiceControl {
        val calls = mutableListOf<String>()
        override fun show(reasons: KeepAliveReasons) {
            calls += "show ${reasons.sshSessions} ${reasons.keepingPages}"
        }
        override fun stop() {
            calls += "stop"
        }
    }

    private val control = RecordingControl()
    private val keepAlive = BackgroundKeepAlive(control)

    @Test
    fun reasons_sshSessionsAlwaysCount_pagesOnlyWithTheSettingAndTheWindowAway() {
        assertNull(KeepAliveReasons.of(openSshSessions = 0, keepPagesSetting = false, windowShown = true))
        assertNull(KeepAliveReasons.of(openSshSessions = 0, keepPagesSetting = false, windowShown = false))
        assertNull("On screen, the window keeps pages running", KeepAliveReasons.of(0, keepPagesSetting = true, windowShown = true))
        assertEquals(KeepAliveReasons(0, true), KeepAliveReasons.of(0, keepPagesSetting = true, windowShown = false))
        assertEquals("On screen too", KeepAliveReasons(2, false), KeepAliveReasons.of(2, keepPagesSetting = false, windowShown = true))
        assertEquals(KeepAliveReasons(1, false), KeepAliveReasons.of(1, keepPagesSetting = true, windowShown = true))
        assertEquals(KeepAliveReasons(3, true), KeepAliveReasons.of(3, keepPagesSetting = true, windowShown = false))
    }

    @Test
    fun aSessionStartsTheService_eachChangeUpdatesIt_andTheLastOneStopsIt() {
        keepAlive.setOpenSshSessions(1)
        keepAlive.setOpenSshSessions(2)
        keepAlive.setWindowShown(false)
        keepAlive.setOpenSshSessions(1)
        keepAlive.setOpenSshSessions(0)
        assertEquals(listOf("show 1 false", "show 2 false", "show 1 false", "stop"), control.calls)
        assertNull(keepAlive.current)
    }

    @Test
    fun withTheSettingOff_leavingTheScreenStartsNothing() {
        keepAlive.setWindowShown(false)
        keepAlive.setWindowShown(true)
        keepAlive.setWindowShown(false)
        assertTrue(control.calls.isEmpty())
    }

    @Test
    fun withTheSettingOn_theServiceRunsOnlyWhileTheWindowIsAway() {
        keepAlive.setKeepPagesSetting(true)
        assertTrue("On screen: nothing to keep", control.calls.isEmpty())
        keepAlive.setWindowShown(false)
        keepAlive.setWindowShown(true)
        assertEquals(listOf("show 0 true", "stop"), control.calls)

        // Turned off while away: the service stops at once
        keepAlive.setWindowShown(false)
        keepAlive.setKeepPagesSetting(false)
        assertEquals(listOf("show 0 true", "stop", "show 0 true", "stop"), control.calls)
    }

    @Test
    fun sessionsAndPagesTogether_theServiceStaysUntilNeitherNeedsIt() {
        keepAlive.setKeepPagesSetting(true)
        keepAlive.setOpenSshSessions(1)
        keepAlive.setWindowShown(false)
        keepAlive.setOpenSshSessions(0)
        assertEquals("Pages still need it", KeepAliveReasons(0, true), keepAlive.current)
        keepAlive.setWindowShown(true)
        assertEquals(listOf("show 1 false", "show 1 true", "show 0 true", "stop"), control.calls)
    }

    @Test
    fun disconnectAll_goesToWhoeverOwnsTheTerminals() {
        var asked = 0
        keepAlive.disconnectAll()
        keepAlive.onDisconnectAll = { asked++ }
        keepAlive.disconnectAll()
        assertEquals(1, asked)
    }

    @Test
    fun theNotificationNamesTheSessions_andSaysWhenPagesAreKeptToo() {
        assertEquals("RemBrowse: 1 SSH session open", KeepAliveText.of(KeepAliveReasons(1, false)).title)
        assertEquals("RemBrowse: 3 SSH sessions open", KeepAliveText.of(KeepAliveReasons(3, true)).title)
        assertTrue(KeepAliveText.of(KeepAliveReasons(3, true)).body.contains("Pages are kept running"))
        val pages = KeepAliveText.of(KeepAliveReasons(0, true))
        assertEquals("RemBrowse: pages kept running", pages.title)
        assertTrue(pages.body.contains("Settings → Tabs"))
    }
}
