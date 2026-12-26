package com.rembrowser.rembrowse.engine

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.ArrivedPage
import org.mozilla.geckoview.ArrivedPage.KEPT_ERROR
import org.mozilla.geckoview.ArrivedPage.NEW
import org.mozilla.geckoview.ArrivedPage.NEW_ERROR
import org.mozilla.geckoview.ArrivedPage.SAME
import org.mozilla.geckoview.GeckoSession.SessionState
import org.robolectric.annotation.Config

/** The page a tab is on, and where it goes on after that page's process ended. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class TabPageTest {

    private val a = "https://a.example/"
    private val b = "https://b.example/"
    private val file = "https://a.example/report.zip"
    private val blank = "about:blank"

    private var now = 1_000_000L
    private val page = TabPage { now }

    /** A state as the engine collects it, on entry [on] of [addresses] and scrolled down. */
    private fun state(vararg addresses: String, on: Int = addresses.lastIndex): SessionState {
        val entries = addresses.joinToString { """{"url":"$it","title":"t"}""" }
        return SessionState.fromString(
            // The engine counts from 1
            """{"history":{"index":${on + 1},"entries":[$entries]},"scrolldata":{"scroll":"0,3000"}}"""
        )!!
    }

    /** A tab opened for the first of [pages] that went on to the others. */
    private fun visited(vararg pages: String) {
        page.opensOn(pages.first(), byPage = false)
        pages.forEach { page.arrived(it, NEW) }
    }

    private fun TabPage.Start?.check(pages: List<String>, on: Int, address: String?, scrolls: Boolean) {
        assertEquals("history", pages, this!!.state?.map { it.uri }.orEmpty())
        if (pages.isNotEmpty()) assertEquals("current page", on, state!!.currentIndex)
        assertEquals("loaded on top", address, this.address)
        assertEquals("scrolled", scrolls, state?.let { JSONObject(it.toString()!!).has("scrolldata") } ?: false)
    }

    @Test
    fun aPageInTheCollectedState_comesBackAsItWas() {
        visited(a, b)
        page.collected(state(a, b))
        page.processEnded(onScreen = true)
        page.comeBack().check(listOf(a, b), on = 1, address = null, scrolls = true)
    }

    @Test
    fun aPageTheEngineHadNotCollectedYet_isLoadedOnTopOfTheHistory_atItsTop() {
        visited(a, b)
        page.collected(state(a))
        page.processEnded(onScreen = true)
        page.comeBack().check(listOf(a), on = 0, address = b, scrolls = false)
    }

    @Test
    fun aNewTab_comesBackToThePageItWasOpenedFor() {
        page.sentTo(a)
        // The blank page of a window that had only just opened is not worth going Back to
        page.collected(state(blank))
        page.processEnded(onScreen = true)
        page.comeBack().check(emptyList(), on = 0, address = a, scrolls = false)
    }

    /** Another document as the engine reports one: its address, and right after it whether it is secure. */
    private fun TabPage.shows(url: String, what: ArrivedPage = NEW): Boolean {
        val isAnother = arrived(url, what)
        secured(what == NEW)
        return isAnother
    }

    @Test
    fun aPageOfAnotherSite_isAnother_andSaysNothingOfItselfYet() {
        visited(a)
        page.secured(true)
        page.started(b)
        assertTrue("Only the engine knows about the next page", page.isSecure)
        assertTrue(page.arrived(b, NEW))
        assertFalse(page.isSecure)
        page.secured(true)
        assertTrue(page.isSecure)
        assertEquals(b, page.target)
    }

    @Test
    fun aPageOfTheSameSite_isAnother_unlessTheOneThereMovedOrIsLoadedAgain() {
        visited(a)
        page.secured(true)
        page.started("${a}next")
        assertTrue(page.arrived("${a}next", NEW))
        assertTrue("As its site was, until it says so itself", page.isSecure)
        page.secured(true)
        assertNull(page.stopped())

        page.started("${a}next")
        assertFalse("Loaded again, it keeps its title", page.shows("${a}next"))
        assertNull(page.stopped())
        assertFalse(page.arrived("${a}moved", SAME))
    }

    @Test
    fun aPageThatMovesWithinItself_isTheSamePage_alsoWhileAnotherLoads() {
        visited(a)
        page.secured(true)
        assertFalse(page.arrived("$a#part", SAME))
        assertTrue("It is as secure as it was", page.isSecure)

        page.started(file)
        assertFalse(page.arrived("${a}moved", SAME))
        page.gotFile()
        assertNull(page.stopped())
        assertEquals("${a}moved", page.address)
    }

    @Test
    fun aSavedTabsOwnPage_isNoOtherPage_soItKeepsItsTitle() {
        page.opensOn(a, byPage = false)
        page.started(a)
        assertFalse(page.arrived(a, NEW))

        // Sent on by its site
        val moved = TabPage { now }
        moved.opensOn(a, byPage = false)
        moved.started(a)
        assertTrue(moved.arrived("${a}login", NEW))
    }

    @Test
    fun whatThePageShownSaysOfItself_isNotSaidOfTheAddressTyped() {
        visited(a)
        page.secured(false)
        assertTrue(page.isAtAddress)
        page.sentTo(b)
        page.started(b)
        assertFalse(page.isAtAddress)
        page.secured(true)
        assertEquals("The page shown stays", a, page.stopped())
        assertTrue(page.isAtAddress)
        assertTrue("What it said meanwhile is not lost", page.isSecure)

        // Its own address again
        page.sentTo(a)
        assertTrue(page.isAtAddress)
        page.started(a)
        assertEquals("The app has to hear about it", a, page.stopped())
    }

    @Test
    fun aPageThatNeverComes_leavesTheTabWhereItWas() {
        visited(a)
        // Typed, and stopped by the user or answered with nothing
        page.sentTo(b)
        page.started(b)
        assertEquals(a, page.stopped())
        assertEquals(a, page.target)
        assertNull("Said once", page.stopped())

        // A link: the app never said that the tab was elsewhere
        page.started(b)
        assertNull(page.stopped())
        assertEquals(a, page.address)
    }

    @Test
    fun aPageThatCame_isWhereTheTabIs() {
        visited(a)
        page.sentTo(b)
        page.started(b)
        page.arrived(b, NEW)
        assertNull(page.stopped())
        assertEquals(b, page.address)
    }

    @Test
    fun aLoadGivenUpForAnother_saysNothing() {
        visited(a)
        page.sentTo(b)
        page.started(b)
        page.sentTo("https://c.example/")
        assertNull("The first one's end", page.stopped())
        assertEquals("https://c.example/", page.target)
    }

    @Test
    fun aPageThatFailed_isShownAsAnError() {
        visited(a)
        page.sentTo(b)
        page.started(b)
        page.failed()
        assertNull("The error page is still to come", page.stopped())
        val awaited = page.awaitedErrorPage!!
        assertTrue(page.shows(b, NEW_ERROR))
        assertEquals(b, page.address)
        assertNull("It came", page.errorPageOverdue(awaited))

        // An address no page can start loading for
        page.failed()
        assertNull(page.stopped())
        assertNull(page.awaitedErrorPage)
    }

    @Test
    fun aFailureThePageShownMadeUp_doesNotKeepTheAddressTyped() {
        visited(a)
        page.sentTo(b)
        page.started(b)
        // The page asks for something the engine refuses, and stops the load
        page.failed()
        assertNull(page.stopped())
        val awaited = page.awaitedErrorPage!!
        // Whatever it starts then says nothing of the address typed
        page.started("https://c.example/")
        assertEquals(a, page.errorPageOverdue(awaited))
        assertEquals(a, page.address)
        assertNull("Said once", page.errorPageOverdue(awaited))

        // Another address typed meanwhile is not taken back
        page.sentTo(b)
        page.started(b)
        page.failed()
        assertNull(page.stopped())
        val first = page.awaitedErrorPage!!
        page.sentTo("https://d.example/")
        assertNull(page.errorPageOverdue(first))
        assertEquals("https://d.example/", page.target)
    }

    @Test
    fun aPageLeftForOneThatFailed_isNotAskedAgain() {
        visited(a)
        page.sentTo(b)
        assertFalse(page.isLeftForErrorPage)
        page.agreedToLeave()
        page.started(b)
        assertFalse("Another load may have started", page.isLeftForErrorPage)
        page.failed()
        page.stopped()
        assertTrue(page.isLeftForErrorPage)
        page.shows(b, NEW_ERROR)
        assertFalse(page.isLeftForErrorPage)

        // Nothing came: the page shown is asked anew
        page.agreedToLeave()
        page.started(a)
        page.stopped()
        page.started(a)
        page.failed()
        assertFalse(page.isLeftForErrorPage)
    }

    /** The page at [url] can't be loaded, as the engine reports it. */
    private fun TabPage.fails(url: String) {
        started(url)
        failed()
        assertNull("The error page is still to come", stopped())
        shows(url, NEW_ERROR)
    }

    /** The page at [url] loads, as the engine reports it. */
    private fun TabPage.comes(url: String) {
        started(url)
        shows(url)
        stopped()
    }

    @Test
    fun anErrorPage_standsAtTheAddressThatFailed_untilThePageItselfComes() {
        visited(a)
        assertFalse(page.isOnErrorPage)
        page.sentTo(b)
        page.fails(b)
        assertTrue(page.isOnErrorPage)

        // Sent elsewhere, it isn't the error page of the address the app shows
        page.sentTo(a)
        assertFalse(page.isOnErrorPage)
        page.sentTo(b)
        assertTrue(page.isOnErrorPage)

        // Loaded again: without success, and then with
        page.fails(b)
        assertTrue(page.isOnErrorPage)
        page.started(b)
        assertTrue("Another page, though at the same address", page.shows(b))
        assertFalse(page.isOnErrorPage)
        page.started(b)
        assertFalse("Loaded again", page.shows(b))
        // Without success this time: the title it had is still that page's
        page.started(b)
        page.failed()
        page.stopped()
        assertFalse(page.shows(b, NEW_ERROR))
        assertTrue(page.isOnErrorPage)
    }

    @Test
    fun anErrorPageThatMovesWithinItself_isStillOne() {
        visited(a)
        page.fails(b)
        assertFalse(page.arrived("$b#part", SAME))
        assertTrue(page.isOnErrorPage)
        assertEquals("$b#part", page.address)

        // One the engine had kept, sent there by an extension: that is all that comes of it
        backOnErrorPage()
        page.begins("$b#part")
        assertTrue(page.isMovingOn)
        assertFalse(page.arrived("$b#part", SAME))
        assertFalse(page.isMovingOn)
        assertTrue(page.isOnErrorPage)
    }

    @Test
    fun theLock_doesNotGoOverToAnErrorPageOfTheSameSite_norFromOne() {
        visited(a)
        page.secured(true)
        page.started(a)
        page.failed()
        page.stopped()
        page.arrived(a, NEW_ERROR)
        assertFalse("The page there was secure, this one hasn't said", page.isSecure)
        // As the engine says it, though it is no page of the site
        page.secured(true)
        page.started(a)
        page.arrived(a, NEW)
        assertFalse(page.isSecure)
        page.secured(true)
        assertTrue(page.isSecure)
    }

    /** It would be loaded again, and what was typed there lost. */
    @Test
    fun aPageThatCame_isNeverTakenForAnErrorPage() {
        visited(a)
        // A frame failed while the page was on its way
        page.started(b)
        page.failed()
        page.shows(b)
        assertFalse(page.isOnErrorPage)

        // Or after it came, and with the page's own address, as a hidden one for signing in has
        page.failed()
        page.arrived("$b#part", SAME)
        assertFalse(page.isOnErrorPage)

        // Loaded again without success, but the user stays on it
        page.started(b)
        page.failed()
        page.stopped()
        page.stayed()
        page.arrived("$b#part", SAME)
        assertFalse(page.isOnErrorPage)
        assertTrue(page.isTitled("$b#part"))
    }

    @Test
    fun anErrorPageWhoseProcessEnded_isLoadedAnew_soItIsNoneMeanwhile() {
        visited(a)
        page.fails(a)
        page.processEnded(onScreen = false)
        page.comeBack()
        assertFalse(page.isOnErrorPage)
        page.started(a)
        page.shows(a)
        assertFalse(page.isOnErrorPage)
    }

    /** The page [a], then [b], which can't be loaded, and [a] again: Back leads to the error page. */
    private fun leftErrorPage() {
        page.canGoBack = true
        page.comes(a)
        page.fails(b)
        page.comes(a)
        assertFalse(page.isOnErrorPage)
    }

    /** The engine puts it back on screen. It says of it what it is, but never that loading ended. */
    private fun backOnErrorPage() {
        leftErrorPage()
        page.goes(-1)
        page.started(b)
        assertTrue("Its title isn't the last page's", page.shows(b, KEPT_ERROR))
        assertTrue(page.isOnErrorPage)
        assertFalse(page.isMovingOn)
    }

    @Test
    fun anErrorPageTheEngineKept_isOneAgain_untilItsAddressLoads() {
        backOnErrorPage()
        // Loaded again, without a page start this time: without success, and then with
        page.begins(b)
        page.failed()
        assertNull(page.stopped())
        page.shows(b, NEW_ERROR)
        assertTrue(page.isOnErrorPage)
        page.started(b)
        assertTrue("Another page, though at the same address", page.shows(b))
        assertFalse(page.isOnErrorPage)
    }

    /** The engine puts it on screen at once, and reports no start for it then. */
    @Test
    fun anErrorPageGoneBackTo_whileAnotherPageLoads_isKnownAsWell() {
        leftErrorPage()
        page.started("https://c.example/")
        page.goes(-1)
        assertTrue(page.shows(b, KEPT_ERROR))
        assertTrue(page.isOnErrorPage)
        assertEquals(b, page.address)
        assertEquals(false, page.isLoadingOnArrival)
        // Nor for the page left, where a page went back by itself
        page.shows(a)
        page.started("https://c.example/")
        page.shows(b, KEPT_ERROR)
        assertTrue(page.isOnErrorPage)
    }

    @Test
    fun anErrorPageTheEngineKept_isNotLoading_thoughItIsPaintedAndNeverEnds() {
        backOnErrorPage()
        assertEquals(false, page.isLoadingOnArrival)
        // On a screen the engine counts its painting as progress, and that is the last it says of it
        assertFalse(page.isProgress(80))
        assertTrue(page.isProgress(100))
    }

    @Test
    fun whatFollowsAnErrorPageTheEngineKept_isLoading_fromWhenItIsAskedForUntilItEnds() {
        // The page itself, by its Try again: no start is reported, only that it is about to begin
        backOnErrorPage()
        assertFalse(page.reportsNextStart)
        page.begins(b)
        assertTrue(page.isMovingOn)
        page.shows(b)
        assertEquals(true, page.isLoadingOnArrival)
        assertTrue(page.isProgress(80))
        assertTrue("From here on as ever", page.reportsNextStart)
        assertNull(page.stopped())
        assertFalse(page.isMovingOn)

        // One that can't be loaded either, and the start page: both are there at once
        for ((next, what) in listOf("https://c.example/" to NEW_ERROR, blank to NEW)) {
            page.comes(a)
            page.fails(b)
            page.comes(a)
            page.canGoBack = true
            assertTrue(page.goes(-1))
            page.started(b)
            page.shows(b, KEPT_ERROR)
            assertFalse(page.reportsNextStart)
            page.sentTo(next)
            if (what == NEW_ERROR) page.failed()
            page.stopped()
            page.shows(next, what)
            assertEquals(next, false, page.isLoadingOnArrival)
        }
    }

    /** Stopped by the user, or answered with nothing. The engine reports only that it ended. */
    @Test
    fun anAddressThatNeverComes_afterAnErrorPageTheEngineKept_leavesTheTabOnIt() {
        backOnErrorPage()
        page.sentTo("https://c.example/")
        assertFalse(page.isOnErrorPage)
        assertEquals(b, page.stopped())
        assertEquals(b, page.address)
        assertTrue(page.isOnErrorPage)
        assertTrue("The engine is done with the page it kept, and says when the next one starts", page.reportsNextStart)
        page.sentTo("https://c.example/")
        page.started("https://c.example/")
        page.shows("https://c.example/")
        assertNull(page.isLoadingOnArrival)

        // The same with a page gone back to: the user's Back is over, too
        backOnErrorPage()
        assertTrue(page.goes(-1))
        assertTrue(page.isMovingOn)
        assertNull(page.stopped())
        assertFalse(page.isMovingOn)
        assertTrue(page.isOnErrorPage)
    }

    @Test
    fun anyOtherPage_isLoading_asTheEngineSays() {
        visited(a)
        assertNull(page.isLoadingOnArrival)
        page.begins(b)
        assertFalse("It says so when that starts", page.isMovingOn)
        page.started(b)
        assertTrue(page.isMovingOn && page.isProgress(15))
        page.shows(b)
        assertNull("Told by its start and its end", page.isLoadingOnArrival)
        page.arrived("${b}part", SAME)
        assertNull("Nor by a page moving within itself", page.isLoadingOnArrival)

        // With nothing to go to, nothing starts
        page.canGoForward = false
        assertFalse(page.goes(1))
    }

    @Test
    fun anErrorPageAPageItselfWentBackTo_isKnownAsWell() {
        leftErrorPage()
        page.started(b)
        page.shows(b, KEPT_ERROR)
        assertTrue(page.isOnErrorPage)
    }

    @Test
    fun aPageAtAnAddressThatFailedBefore_isAPageAtOnce() {
        // By a link or by Back, once there is a connection again, or where the user sent the tab
        val ways = listOf<() -> Unit>({}, { page.goes(-1) }, { page.sentTo(b) })
        for (goes in ways) {
            leftErrorPage()
            goes()
            page.started(b)
            assertTrue(page.shows(b))
            assertFalse(page.isOnErrorPage)
            assertNull("It loads as any other", page.isLoadingOnArrival)
            assertTrue(page.isSecure)
            assertNull(page.stopped())
        }
    }

    @Test
    fun aFailureWithoutAPageStart_isOneToo() {
        // After an error page the engine had kept
        backOnErrorPage()
        page.sentTo("https://c.example/")
        page.failed()
        assertNull(page.stopped())
        page.shows("https://c.example/", NEW_ERROR)
        assertTrue(page.isOnErrorPage)

        // At a port the engine doesn't connect to
        page.comes(a)
        page.failed()
        assertTrue(page.shows("https://a.example:22/", NEW_ERROR))
        assertTrue(page.isOnErrorPage)
    }

    @Test
    fun aFileFromAnErrorPagesAddress_leavesTheErrorPage() {
        backOnErrorPage()
        page.begins(b)
        page.gotFile()
        assertNull(page.stopped())
        assertTrue(page.isOnErrorPage)

        // The same with a file from an address typed there, when it has been gone back to again
        page.shows(b, KEPT_ERROR)
        page.sentTo(file)
        page.gotFile()
        assertEquals(b, page.stopped())
        assertTrue(page.isOnErrorPage)
    }

    @Test
    fun aPageThatMovesWithinItself_toAnAddressThatFailed_isNoErrorPage_norIsOneInANewWindow() {
        page.fails("${a}part")
        page.comes(a)
        page.arrived("${a}part", SAME)
        assertFalse(page.isOnErrorPage)

        // What the engine had kept went with the window
        backOnErrorPage()
        page.processEnded(onScreen = true)
        page.comeBack()
        assertFalse(page.isOnErrorPage)
        assertTrue(page.reportsNextStart)
    }

    @Test
    fun anAddressWithAPlaceInThePage_isLoadedPastTheCache_onlyFromAnErrorPage() {
        visited(a)
        assertFalse(page.needsFreshLoad("$a#part"))
        page.fails("$b#part")
        assertTrue(page.needsFreshLoad("$b#part"))
        assertFalse("The engine loads this one anyway", page.needsFreshLoad(b))
        page.sentTo("$b#part")
        assertTrue("It is still on screen", page.needsFreshLoad("$b#part"))
        page.comes("$b#part")
        assertFalse(page.needsFreshLoad("$b#part"))
    }

    @Test
    fun aTitle_isThatOfThePageThatCame_neverOfOneStillToCome() {
        page.opensOn(a, byPage = false)
        assertTrue("Saved with the tab", page.isTitled(a))
        page.shows(a)
        assertTrue(page.isTitled(a))

        page.sentTo(b)
        assertFalse(page.isTitled(b))
        assertTrue("While the app still shows the page it is on", page.isTitled(a))
        page.started(b)
        page.shows(b)
        assertTrue(page.isTitled(b))

        // Back shows where it leads before that page is there
        page.canGoBack = true
        page.goes(-1)
        page.started(a)
        assertFalse(page.isTitled(a))
        page.shows(a)
        assertTrue(page.isTitled(a))
    }

    @Test
    fun backAndForward_showWhereTheyLeadAtOnce() {
        // Before the engine collected anything
        visited(a, b)
        page.canGoBack = true
        page.goes(-1)
        assertTrue(page.started(a))
        assertEquals(a, page.target)
        assertFalse("The page shown is still the one left", page.isAtAddress)
        assertTrue(page.arrived(a, NEW))
        assertTrue(page.isAtAddress)

        page.canGoForward = true
        page.goes(1)
        assertTrue(page.started(b))
        // Stopped, or the page asked and the user stays
        assertEquals(a, page.stopped())
        assertEquals(a, page.address)

        // After a start of the app. The engine passes over a page that added itself.
        val restored = TabPage { now }
        restored.opensOn(b, byPage = false)
        restored.arrived(b, NEW)
        restored.collected(state(a, "${a}added", b))
        restored.canGoBack = true
        restored.goes(-1)
        assertTrue(restored.started(a))
    }

    @Test
    fun backWhileAnotherPageLoads_orPressedAgain_showsWhereItLeads() {
        val c = "https://c.example/"
        visited(a, b, c)
        page.canGoBack = true
        page.sentTo("https://d.example/")
        page.started("https://d.example/")
        page.goes(-1)
        assertEquals("The end of that page", c, page.stopped())
        assertTrue(page.started(b))

        page.goes(-1)
        page.arrived(b, NEW)
        assertTrue(page.started(a))
    }

    @Test
    fun aPageGoingBackByItself_takesTheLockAway_untilTheEngineSaysWhichPageIsThere() {
        visited(a, b)
        page.shows(b)
        page.stopped()
        assertTrue(page.isSecure)
        // history.back(), in the page or a frame of it. The page of a may be on screen from now on.
        assertFalse(page.started(a))
        assertFalse("b's lock is not for what may be a's page", page.isSecure)
        page.shows(a)
        assertTrue(page.isSecure)

        // Only a link to b after all, and nothing came of it
        page.started(b)
        assertFalse(page.isSecure)
        page.stopped()
        assertTrue(page.isSecure)
        // Pages of the same site, or one never seen, can't be mistaken for another
        page.started("${a}next")
        assertTrue(page.isSecure)
        page.started("https://c.example/")
        assertTrue(page.isSecure)
    }

    @Test
    fun backWhileThePageShownStillLoads_takesTheLockAway_asTheEngineReportsNoStart() {
        visited(a, b)
        page.canGoBack = true
        page.started(b)
        page.shows(b)
        assertTrue(page.isSecure)
        page.goes(-1)
        assertFalse(page.isSecure)
        page.arrived("$b#moved", SAME)
        assertFalse("b moving within itself says nothing of what comes after it", page.isSecure)
        page.shows(a)
        assertTrue(page.isSecure)

        // Back led nowhere
        page.started(a)
        page.goes(-1)
        page.stopped()
        assertTrue(page.isSecure)

        // The page asked, and the user stays
        page.canGoForward = true
        page.started(a)
        page.goes(1)
        page.stayed()
        assertTrue(page.isSecure)
    }

    /** A page that may be left hears of no on-screen keyboard: the engine would keep it with that height. */
    @Test
    fun aTab_isMovingOn_untilAnotherPageIsThere_orItStays() {
        visited(a)
        assertFalse(page.isMovingOn)
        fun TabPage.isMovingOnFrom(move: TabPage.() -> Unit, until: TabPage.() -> Unit) {
            move()
            assertTrue(isMovingOn)
            until()
            assertFalse(isMovingOn)
        }

        // The user sends it on, and the page comes. That goes on loading, but it is there
        page.isMovingOnFrom({ sentTo(b) }) { started(b); arrived(b, NEW) }
        // A link within the site
        page.isMovingOnFrom({ started("${b}next") }) {
            arrived("$b#moved", SAME)
            assertTrue("The page still there has moved within itself", isMovingOn)
            arrived("${b}next", NEW)
        }
        // Nothing came of it, or a file
        page.isMovingOnFrom({ sentTo(a); started(a) }) { stopped() }
        page.isMovingOnFrom({ started(file); gotFile() }) { stopped() }

        // It fails: the page is still there when loading has ended, and left for one that says so
        page.isMovingOnFrom({ sentTo(a); started(a) }) {
            failed()
            stopped()
            assertTrue(isMovingOn)
            arrived(a, NEW_ERROR)
        }

        // Back, to another page and to a place in the same one, and Back from a page that asks and is kept
        page.canGoBack = true
        page.isMovingOnFrom({ goes(-1) }) { started(b); arrived(b, NEW); stopped() }
        page.isMovingOnFrom({ goes(-1) }) { arrived("$b#top", SAME) }
        page.isMovingOnFrom({ goes(-1) }) { stayed() }
        // The engine doesn't report where Back leads while the page shown is still loading
        page.started(b)
        page.shows(b)
        page.isMovingOnFrom({ goes(-1) }) {
            arrived("$b#moved", SAME)
            assertTrue(isMovingOn)
            shows(a)
        }
    }

    @Test
    fun aPageLoadedMeanwhile_isNotWhereBackLeads() {
        visited(a, b)
        page.canGoBack = true
        page.goes(-1)
        assertFalse(page.started("https://c.example/"))
        assertTrue(page.started(a))
        page.arrived(a, NEW)
        assertFalse("One page for one press", page.started(b))

        // The user stayed after all, the page only moved within itself, or there was none to go to
        page.goes(-1)
        assertNull(page.stayed())
        assertFalse(page.started(b))
        page.goes(-1)
        page.arrived("$a#top", SAME)
        assertFalse(page.started(b))
        page.canGoBack = false
        page.goes(-1)
        assertFalse(page.started(b))
    }

    @Test
    fun homeBeforeTheFirstPageCame_leadsToTheStartPage() {
        page.opensOn(a, byPage = false)
        page.started(a)
        page.sentTo(blank)
        assertNull("The page's end", page.stopped())
        // The engine leaves out the address of a window's first page when that is a blank one
        page.started(blank)
        assertEquals(blank, page.stopped())
        assertNull("Said once", page.stopped())
        assertEquals(blank, page.address)

        // It is a start page like any other
        page.sentTo(b)
        page.started(b)
        assertNull(page.stopped())
        assertEquals(b, page.address)
    }

    @Test
    fun aPagesOwnBlankPage_neverStandsUnderAnotherAddress() {
        // The page sends its tab there, by a script of a window it opened, say. That script can
        // write on the blank page, and stop whatever is loaded over it.
        visited(a)
        page.started(blank)
        assertTrue(page.arrived(blank, NEW))
        page.sentTo(b)
        page.started(b)
        assertEquals(blank, page.stopped())
        // Nor when the user goes back to it
        page.sentTo(b)
        page.started(b)
        page.arrived(b, NEW)
        page.canGoBack = true
        page.goes(-1)
        assertTrue(page.started(blank))
        page.arrived(blank, NEW)
        page.sentTo(b)
        page.started(b)
        assertEquals(blank, page.stopped())
        // Also from a page that is gone
        val gone = TabPage { now }
        gone.opensOn(b, byPage = false)
        gone.arrived(b, NEW)
        gone.collected(state(blank, b))
        gone.processEnded(onScreen = true)
        assertEquals(0, gone.move(-1)!!.state!!.currentIndex)
        assertTrue(gone.started(blank))
        gone.arrived(blank, NEW)
        gone.sentTo(b)
        gone.started(b)
        assertEquals(blank, gone.stopped())

        // The start page is the app's own, and drawn by it: an address typed there can stay
        page.sentTo(blank)
        page.arrived(blank, NEW)
        page.sentTo(b)
        page.started(b)
        assertNull(page.stopped())
        assertEquals(b, page.address)
    }

    @Test
    fun aWindowThePageOpened_neverStandsUnderAnAddressTypedThere() {
        for (openedFor in listOf(a, blank)) {
            val popup = TabPage { now }
            popup.opensOn(openedFor, byPage = true)
            popup.arrived(blank, NEW)
            assertEquals(openedFor, popup.address)
            popup.sentTo(b)
            popup.started(b)
            assertEquals(blank, popup.stopped())
        }
    }

    @Test
    fun aFile_leavesTheTabWhereItWas() {
        visited(a)
        page.sentTo(file)
        page.started(file)
        page.gotFile()
        assertEquals(a, page.stopped())
        page.started(file)
        page.gotFile()
        assertNull("A link to it", page.stopped())
        // One from a frame, or a link that only saves
        page.gotFile()
        assertNull(page.stopped())
        assertEquals(a, page.target)
    }

    @Test
    fun aFileInATabWithNothingToShow_leavesTheStartPage() {
        page.sentTo(file)
        page.started(file)
        page.gotFile()
        assertEquals(blank, page.stopped())
        assertNull(page.stopped())
        page.comeBack().check(emptyList(), on = 0, address = blank, scrolls = false)

        val start = TabPage { now }
        start.sentTo(blank)
        start.arrived(blank, NEW)
        start.sentTo(file)
        start.started(file)
        start.gotFile()
        assertEquals(blank, start.stopped())
        assertEquals(blank, start.address)
    }

    @Test
    fun aFileForThePageOnScreen_doesNotKeepTheNextPageFromComing() {
        visited(a)
        page.sentTo(b)
        page.started(b)
        page.gotFile()
        assertTrue(page.arrived(b, NEW))
        assertNull(page.stopped())
        assertEquals(b, page.address)
    }

    @Test
    fun aTabWithNothingToShow_keepsAnAddressNoPageCameFrom() {
        for (from in listOf(null, blank)) {
            val tab = TabPage { now }
            from?.let {
                tab.sentTo(it)
                tab.arrived(it, NEW)
            }
            tab.sentTo(a)
            tab.started(a)
            assertNull("It can be tried again", tab.stopped())
            // The engine says so too, a moment before it says that the page's process ended
            tab.processEnded(onScreen = true)
            assertEquals(a, tab.comeBack().address)
        }
    }

    @Test
    fun stayingOnAPageThatAsked_isWhereTheTabIs() {
        visited(a)
        page.collected(state(a))
        // Home, and a typed address
        for (address in listOf(blank, b)) {
            page.sentTo(address)
            assertEquals(a, page.stayed())
            assertNull(page.stayed())
            page.processEnded(onScreen = false)
            page.comeBack().check(listOf(a), on = 0, address = null, scrolls = true)
            assertEquals("What the new window is opened for", a, page.target)
            page.arrived(a, NEW)
        }
    }

    @Test
    fun aPageWhoseProcessEndsWhileAnotherLoads_comesBackItself() {
        visited(a)
        page.collected(state(a))
        page.sentTo(b)
        page.processEnded(onScreen = true)
        page.comeBack().check(listOf(a), on = 0, address = null, scrolls = true)
    }

    @Test
    fun theStartPage_staysTheStartPage() {
        page.sentTo(blank)
        page.arrived(blank, NEW)
        page.comeBack().check(emptyList(), on = 0, address = blank, scrolls = false)

        // Reached with Home, before the engine collected it
        visited(a, blank)
        page.collected(state(a))
        page.comeBack().check(listOf(a), on = 0, address = blank, scrolls = false)
    }

    @Test
    fun aWindowThePageOpened_goesOnToItsPage_unlessItIsMeantToStayBlank() {
        // The engine opens these itself and reports the blank page they are on first
        page.opensOn(a, byPage = true)
        page.arrived(blank, NEW)
        assertEquals(a, page.comeBack().address)

        for (written in listOf("", blank, "javascript:open()")) {
            val popup = TabPage { now }
            popup.opensOn(written, byPage = true)
            popup.arrived(blank, NEW)
            popup.collected(state(blank))
            popup.comeBack().check(listOf(blank), on = 0, address = null, scrolls = true)
        }
    }

    @Test
    fun aNewWindowsStateFromBeforeItsPageCame_doesNotReplaceTheHistory() {
        visited(a, b)
        page.collected(state(a, b))
        page.collected(state(blank))
        page.collected(SessionState.fromString("{}")!!)
        page.comeBack().check(listOf(a, b), on = 1, address = null, scrolls = true)
    }

    @Test
    fun aPageGoneBackTo_keepsItsPlaceInTheHistory() {
        visited(a, b, a)
        page.collected(state(a, b))
        // A link to the page before is a new visit
        page.comeBack().check(listOf(a, b), on = 1, address = a, scrolls = false)

        val back = TabPage { now }
        back.sentTo(b)
        back.collected(state(a, b))
        back.arrived(a, NEW)
        back.canGoForward = true
        back.comeBack().check(listOf(a, b), on = 0, address = null, scrolls = false)
        // The state is on that page from now on
        back.comeBack().check(listOf(a, b), on = 0, address = null, scrolls = false)
    }

    @Test
    fun aPasswordInTheAddress_isNoReasonToLoadThePageOnTop() {
        // The engine reports the address without it
        visited("https://a.example/@me?to=b@c")
        val collected = state("https://user:p%40ss@a.example/@me?to=b@c")
        page.collected(collected)
        assertSame(collected, page.comeBack().state)
        assertNull(page.comeBack().address)

        // A backslash ends the site as a slash does, so this has none
        assertEquals("https://a.example\\@b.example/", "https://a.example\\@b.example/".withoutUserInfo())
    }

    @Test
    fun aPageOnScreenThatEndsAgainSoon_waitsForTheUser() {
        visited(a)
        assertFalse(page.isGone)
        page.processEnded(onScreen = true)
        assertTrue(page.isGone)
        assertFalse("The first time it comes back by itself", page.waitsForUser)

        page.comeBack()
        assertFalse(page.isGone)
        now += 9_999
        page.processEnded(onScreen = true)
        assertTrue(page.isGone)
        assertTrue(page.waitsForUser)

        // Reloaded by the user; it holds for a while this time
        page.comeBack()
        assertFalse(page.waitsForUser)
        now += 10_000
        page.processEnded(onScreen = true)
        assertFalse(page.waitsForUser)
    }

    @Test
    fun aPageOutOfSight_neverWaitsForTheUser() {
        visited(a)
        page.processEnded(onScreen = true)
        page.comeBack()
        page.processEnded(onScreen = false)
        assertTrue(page.isGone)
        assertFalse("It comes back when it is shown", page.waitsForUser)
    }

    @Test
    fun goingElsewhereFromAPageThatIsGone_keepsTheHistory() {
        visited(a, b)
        page.collected(state(a, b))
        page.processEnded(onScreen = true)
        page.goOnTo("https://c.example/").check(listOf(a, b), on = 1, address = "https://c.example/", scrolls = false)
        assertFalse(page.isGone)
        assertEquals("https://c.example/", page.target)

        // The page's own address: the same as reloading it
        visited(a, b)
        val collected = state(a, b)
        page.collected(collected)
        page.processEnded(onScreen = true)
        assertSame(collected, page.goOnTo(b).state)

        val fresh = TabPage { now }
        fresh.sentTo(a)
        fresh.goOnTo(b).check(emptyList(), on = 0, address = b, scrolls = false)
    }

    @Test
    fun afterAPageThatIsGone_nothingIsShownUntilTheNextPageComes() {
        fun goneFrom(next: TabPage.() -> TabPage.Start?) = TabPage { now }.apply {
            opensOn(a, byPage = false)
            arrived(a, NEW)
            arrived(b, NEW)
            collected(state(a, b))
            processEnded(onScreen = true)
            checkNotNull(next())
        }
        // Reload, a typed address, Back
        for (next in listOf<TabPage.() -> TabPage.Start?>({ comeBack() }, { goOnTo("https://c.example/") }, { move(-1) })) {
            val tab = goneFrom(next)
            val expected = tab.target
            tab.started(expected!!)
            assertNull("The page that is gone is not there to stay on", tab.stopped())
            assertEquals(expected, tab.address)
        }
        // The page brought back keeps its title
        assertFalse(goneFrom { comeBack() }.arrived(b, NEW))
        assertTrue(goneFrom { move(-1) }.arrived(a, NEW))
    }

    @Test
    fun backAndForwardFromAPageThatIsGone_leadToThePagesAroundIt() {
        val c = "https://c.example/"
        fun onB() = TabPage { now }.apply {
            sentTo(b)
            arrived(b, NEW)
            collected(state(a, b, c, on = 1))
            processEnded(onScreen = true)
        }
        onB().move(-1).check(listOf(a, b, c), on = 0, address = null, scrolls = false)
        onB().move(1).check(listOf(a, b, c), on = 2, address = null, scrolls = false)

        // Collected before the page that is gone: its own page is the one before
        visited(a, b)
        page.collected(state(a))
        page.processEnded(onScreen = true)
        assertNull("Nothing comes after it", page.move(1))
        assertTrue("Nothing was done", page.isGone)
        page.move(-1).check(listOf(a), on = 0, address = null, scrolls = true)
        assertFalse(page.isGone)
        assertEquals(a, page.target)
    }

    @Test
    fun withNothingKnownBefore_backLeadsNowhere() {
        visited(a)
        assertNull(page.move(-1))
        page.collected(state(a))
        assertNull(page.move(-1))
    }
}
