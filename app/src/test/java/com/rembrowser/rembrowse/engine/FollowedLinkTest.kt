package com.rembrowser.rembrowse.engine

import android.os.Handler
import android.os.Looper
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.ArrivedPage
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.SessionState
import org.robolectric.RobolectricTestRunner
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers

/**
 * A link clicked beside a tab opens in it as a link: the engine loads it, whatever the tab shows. An
 * address the app loads itself counts as typed by the user, and a site trusts that more than a link.
 *
 * The handle here is the real one, its session one that only notes what it is told.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class FollowedLinkTest {

    private val a = "https://a.example/"
    private val b = "https://b.example/page#part"

    /** What the session was told, and what the click was answered with, in order. */
    private val told = mutableListOf<String>()

    private inner class Session : GeckoSession() {
        var name: String? = "first window"
            set(value) {
                field = value
                ReflectionHelpers.setField(GeckoSession::class.java, this, "mId", value)
            }

        /** Whether the page is a PDF. The engine says so once it has dealt with all that it was sent before. */
        val answer = GeckoResult<Boolean>()

        override fun isOpen() = name != null
        override fun open(runtime: GeckoRuntime) {
            name = "next window"
            told += "opened"
        }
        override fun close() { name = null }
        override fun restoreState(state: SessionState) { told += "history of ${state.size}" }
        override fun loadUri(uri: String) { told += "loads $uri itself" }
        override fun load(request: Loader) { told += "loads an address itself" }
        override fun isPdfJs() = answer
        override fun setActive(active: Boolean) = Unit
    }

    /** Never started, for a handle that needs one only to open windows itself. It can't be made any other way. */
    private val runtime: GeckoRuntime = run {
        val unsafe = Class.forName("sun.misc.Unsafe")
        val instance = unsafe.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        unsafe.getMethod("allocateInstance", Class::class.java).invoke(instance, GeckoRuntime::class.java) as GeckoRuntime
    }

    private val session = Session().apply { name = "first window" }
    private val updates = mutableListOf<SessionNavigationUpdate>()
    private val tab = GeckoSessionHandle(
        tabId = "beside",
        runtime = runtime,
        session = session,
        mainHandler = Handler(Looper.getMainLooper()),
        listener = object : SessionEventListener {
            override fun onSessionUpdated(tabId: String, update: SessionNavigationUpdate) { updates += update }
            override fun onNewTabRequested(url: String, openerTabId: String?, isPrivate: Boolean) = Unit
            override fun onPromptDismissed(promptId: String) = Unit
            override fun onCloseRequested(tabId: String) = Unit
        },
        onFocused = {},
        shownIn = { null }
    ).apply { page.opensOn(a, byPage = false) }

    private fun follow(url: String) =
        tab.follow(ClickedLink(url) { window -> told += if (window == null) "left to the page" else "answered '$window'" })

    /** The page's process ends, and its window with it. */
    private fun crash(vararg history: String) {
        if (history.isNotEmpty()) {
            val entries = history.joinToString { """{"url":"$it","title":"t"}""" }
            tab.page.collected(SessionState.fromString("""{"history":{"index":${history.size},"entries":[$entries]}}""")!!)
        }
        tab.page.processEnded(onScreen = true)
        session.name = null
    }

    private fun engineHasDealtWithIt() {
        session.answer.complete(false)
        shadowOf(Looper.getMainLooper()).idle()
    }

    @Test
    fun theEngineLoadsIt() {
        follow(b)
        assertEquals(listOf("answered 'first window'"), told)
        assertEquals(b, tab.page.target)
    }

    @Test
    fun overAnErrorPage_theEngineStillLoadsIt() {
        tab.page.sentTo(b)
        tab.page.started(b)
        tab.page.failed()
        tab.page.arrived(b, ArrivedPage.NEW_ERROR)
        assertTrue("The app itself would have to load it past the cache", tab.page.needsFreshLoad(b))
        follow(b)
        assertEquals(listOf("answered 'first window'"), told)
    }

    @Test
    fun afterACrash_theEngineLoadsIt_onceTheTabHasItsHistoryBack() {
        crash("https://before.example/", a)
        follow(b)
        assertEquals("Named now, the history would come back over the link's page", listOf("opened", "history of 2"), told)
        assertEquals(b, tab.page.target)
        assertEquals("No longer crashed", false, updates.last().crashed)
        engineHasDealtWithIt()
        assertEquals(listOf("opened", "history of 2", "answered 'next window'"), told)
        assertFalse(tab.page.isGone)

        // The page from the history had begun to load, and makes way
        tab.page.started(a)
        assertNull(tab.page.stopped())
        assertEquals(b, tab.page.target)
    }

    @Test
    fun afterACrash_aLinkToThePageThatIsGone_bringsItBack() {
        crash(a)
        follow(a)
        engineHasDealtWithIt()
        assertEquals("With what was typed on it, and once", listOf("opened", "history of 1", "answered ''"), told)
    }

    @Test
    fun aTabThatHasClosed_leavesItToThePage() {
        tab.close()
        follow(b)
        assertEquals(listOf("left to the page"), told)
    }
}
