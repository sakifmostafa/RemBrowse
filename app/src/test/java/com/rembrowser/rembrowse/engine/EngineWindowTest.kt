package com.rembrowser.rembrowse.engine

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class EngineWindowTest {

    private val window = EngineWindow()
    private val page = "https://example.com/"

    @Test
    fun aRepeatedInactive_isToldOnce() {
        // A new window starts active, so the first one always goes out
        assertTrue(window.shouldTell(active = false, inView = false))
        assertFalse(window.shouldTell(active = false, inView = false))
        assertFalse(window.shouldTell(active = false, inView = false))
    }

    @Test
    fun active_isAlwaysTold_andSoIsTheInactiveAfterIt() {
        window.shouldTell(active = false, inView = false)

        assertTrue(window.shouldTell(active = true, inView = false))
        assertTrue(window.shouldTell(active = true, inView = false))
        assertTrue(window.shouldTell(active = false, inView = false))
        assertFalse(window.shouldTell(active = false, inView = false))
    }

    @Test
    fun aSessionInAView_isAlwaysTold_becauseItsViewMayHaveMadeItActive() {
        assertTrue(window.shouldTell(active = false, inView = true))
        assertTrue(window.shouldTell(active = false, inView = true))
    }

    @Test
    fun leavingAView_orANewWindow_isToldAfresh() {
        window.shouldTell(active = false, inView = false)
        window.leftView()
        assertTrue(window.shouldTell(active = false, inView = false))

        assertFalse(window.shouldTell(active = false, inView = false))
        window.opened()
        assertTrue(window.shouldTell(active = false, inView = false))
    }

    @Test
    fun anotherPage_isToldAfresh_soTheEngineCollectsItsState() {
        window.shouldTell(active = false, inView = false)
        window.pageChanged()

        assertTrue(window.shouldTell(active = false, inView = false))
        assertFalse(window.shouldTell(active = false, inView = false))
    }

    @Test
    fun theBlankPageOfANewWindow_isNotTheTabs_whileItsPageIsOnTheWay() {
        window.opened()
        // The engine reports it twice, the page starting and its address, then that it stopped
        assertTrue(window.isOwnBlankPage("about:blank", requested = page))
        assertTrue(window.isOwnBlankPage("about:blank", requested = page))
        window.pageStopped()

        assertFalse(window.isOwnBlankPage(page, requested = page))
    }

    @Test
    fun afterIt_aBlankPageIsReal_evenBeforeTheRequestedPageArrived() {
        // A blank page the engine restored in place of a page whose process died, for one
        window.opened()
        window.pageStopped()

        assertFalse(window.isOwnBlankPage("about:blank", requested = page))
    }

    @Test
    fun aBlankPageThatWasAskedFor_isTheTabs() {
        window.opened()

        assertFalse(window.isOwnBlankPage("about:blank", requested = "about:blank"))
        assertFalse(window.isOwnBlankPage("about:blank", requested = null))
        assertFalse(window.isOwnBlankPage("about:blank", requested = ""))
    }

    @Test
    fun aWindowTheEngineOpenedItself_mayReallyBeBlank() {
        // Opened for a page's script link, which leads nowhere: opened() is not called for these
        assertFalse(window.isOwnBlankPage("about:blank", requested = page))
    }

    @Test
    fun aWindowOpenedAgain_startsOnItsBlankPageAgain() {
        window.opened()
        window.pageStopped()
        window.opened()

        assertTrue(window.isOwnBlankPage("about:blank", requested = page))
    }
}
