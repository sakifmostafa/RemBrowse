package com.rembrowser.rembrowse.engine

import android.os.Handler
import android.os.Looper
import java.util.concurrent.TimeUnit
import org.junit.Assert.assertEquals
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.robolectric.RobolectricTestRunner
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * A page that another one opened (`window.open`) is told whether anybody sees it once its window is
 * there, which Gecko opens itself a little later. Until it is told, it takes itself for seen: every
 * window starts active (geckoview.js, `docShellIsActive = true`).
 *
 * The handle here is the real one, its session one that only notes what it is told.
 */
@RunWith(RobolectricTestRunner::class)
@Config(sdk = [34])
class AdoptedPageTest {

    private class Session : GeckoSession() {
        var isThere = false
        val told = mutableListOf<Boolean>()
        override fun isOpen() = isThere
        override fun setActive(active: Boolean) { told += active }
    }

    /** Never started, for a handle that needs one only to open windows itself. It can't be made any other way. */
    private val runtime: GeckoRuntime = run {
        val unsafe = Class.forName("sun.misc.Unsafe")
        val instance = unsafe.getDeclaredField("theUnsafe").apply { isAccessible = true }.get(null)
        unsafe.getMethod("allocateInstance", Class::class.java).invoke(instance, GeckoRuntime::class.java) as GeckoRuntime
    }

    private val session = Session()
    private val page = GeckoSessionHandle(
        tabId = "popup",
        runtime = runtime,
        session = session,
        mainHandler = Handler(Looper.getMainLooper()),
        listener = object : SessionEventListener {
            override fun onSessionUpdated(tabId: String, update: SessionNavigationUpdate) = Unit
            override fun onNewTabRequested(url: String, openerTabId: String?, isPrivate: Boolean) = Unit
            override fun onPromptDismissed(promptId: String) = Unit
            override fun onCloseRequested(tabId: String) = Unit
        },
        onFocused = {},
        shownIn = { null }
    ).apply { awaitingGeckoOpen = true }

    private fun aWhile() = ShadowLooper.idleMainLooper(300, TimeUnit.MILLISECONDS)

    private fun geckoOpensIt() {
        session.isThere = true
        aWhile()
    }

    @Test
    fun aPageOpenedOutOfSight_isToldSo_onceItsWindowIsThere() {
        page.setVisible(false)
        aWhile()
        assertEquals("Nobody to tell yet", emptyList<Boolean>(), session.told)
        geckoOpensIt()
        assertEquals(listOf(false), session.told)
    }

    @Test
    fun aPageOpenedInFront_isToldThat() {
        page.setVisible(true)
        geckoOpensIt()
        assertEquals(listOf(true), session.told)
    }

    @Test
    fun aPageThatWentOutOfSight_orCameIntoIt_beforeItsWindowWasThere_isToldHowItIsNow() {
        page.setVisible(true)
        page.setVisible(false)
        geckoOpensIt()
        assertEquals("Said once", listOf(false), session.told)
        page.setVisible(true)
        assertEquals(listOf(false, true), session.told)
    }

    @Test
    fun aPageClosedBeforeThat_isToldNothing() {
        page.setVisible(false)
        page.close()
        geckoOpensIt()
        assertEquals(emptyList<Boolean>(), session.told)
    }
}
