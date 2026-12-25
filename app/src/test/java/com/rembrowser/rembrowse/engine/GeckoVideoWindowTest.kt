package com.rembrowser.rembrowse.engine

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoSession
import org.robolectric.annotation.Config

/** A video shown apart from its page: who may ask for it, and what is said when there is none. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class GeckoVideoWindowTest {

    private class FakeSessions : VideoSessions {
        var done: () -> Unit = {}
        var failed: (Throwable?) -> Unit = {}
        var gone: (GeckoSession) -> Unit = {}
        val exited = mutableListOf<GeckoSession>()
        val closed = mutableListOf<GeckoSession>()

        override fun request(source: GeckoSession, onDone: () -> Unit, onError: (Throwable?) -> Unit) {
            done = onDone
            failed = onError
        }

        override fun exit(source: GeckoSession) { exited += source }

        override fun open(source: GeckoSession, token: String, onGone: (GeckoSession) -> Unit): GeckoSession {
            gone = onGone
            return GeckoSession()
        }

        override fun close(session: GeckoSession) { closed += session }
    }

    private val sessions = FakeSessions()
    private val window = GeckoVideoWindow(sessions)
    private val page = GeckoSession()
    private val delegate = window.delegateFor("a")
    private var nothing = 0

    private fun ask() = window.request("a", page) { nothing++ }
    private fun shown(): GeckoVideoWindow.Player {
        ask()
        delegate.onEnterPictureInPicture(page, "token")
        sessions.done()
        return window.player.value!!
    }

    @Test
    fun askedForByTheUser_theVideoIsShown_untilClosed() {
        val player = shown()
        assertEquals("a", player.tabId)
        window.close()
        assertNull(window.player.value)
        assertSame(page, sessions.exited.single())
        assertSame(player.session, sessions.closed.single())
        assertEquals(0, nothing)
    }

    @Test
    fun aPageCantOpenTheWindowItself() {
        delegate.onEnterPictureInPicture(page, "token")
        assertNull(window.player.value)
        assertSame(page, sessions.exited.single())
    }

    @Test
    fun whenNothingPlays_orTheEngineFails_theUserIsToldOnce() {
        ask()
        sessions.done()
        assertEquals(1, nothing)

        ask()
        delegate.onEnterPictureInPicture(page, "token")
        // The engine takes it back before it fails
        delegate.onExitPictureInPicture(page)
        sessions.failed(IllegalStateException())
        assertEquals(2, nothing)
        assertNull(window.player.value)
    }

    @Test
    fun closedByTheUserBeforeTheAnswer_nothingIsSaid() {
        ask()
        delegate.onEnterPictureInPicture(page, "token")
        window.close()
        sessions.failed(IllegalStateException())
        assertEquals(0, nothing)
    }

    @Test
    fun itGoesWithItsVideo_itsTab_orItsProcess() {
        shown()
        delegate.onExitPictureInPicture(GeckoSession())
        assertTrue("Another page's end is not its own", window.player.value != null)
        delegate.onExitPictureInPicture(page)
        assertNull(window.player.value)
        shown()
        window.onSourceClosed(page)
        assertNull(window.player.value)
        val player = shown()
        sessions.gone(player.session)
        assertNull(window.player.value)
    }
}
