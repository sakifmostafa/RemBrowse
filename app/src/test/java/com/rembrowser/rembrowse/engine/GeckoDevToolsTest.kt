package com.rembrowser.rembrowse.engine

import android.text.InputType
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.model.DownloadRequest
import java.io.IOException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.gecko.GeckoAppShell
import org.mozilla.gecko.util.GeckoBundle
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.robolectric.annotation.Config

/** The developer tools of the tabs: what opens and closes them, and what of their messages counts. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class GeckoDevToolsTest {

    private class FakeWindow(
        val tabId: String,
        val page: GeckoDevTools.InspectedPage,
        val says: DevToolsWindow.Listener
    ) : DevToolsWindow {
        override val session = GeckoSession(GeckoSessionSettings.Builder().usePrivateMode(page.session.settings.usePrivateMode).build())
        val told = mutableListOf<Any>()
        var onLeft: (() -> Unit)? = null
        var onPopup: ((hadOne: Boolean) -> Unit)? = null
        var closed = 0

        override fun perform(task: DevToolsTask) { told += task }
        override fun stopPicking() { told += "stop picking" }
        override fun setDark(dark: Boolean) { told += if (dark) "dark" else "light" }
        override fun setAwake(awake: Boolean) { told += if (awake) "awake" else "at rest" }
        override fun closePopup(onAnswer: (hadOne: Boolean) -> Unit) { onPopup = onAnswer }
        override fun leave(onDone: () -> Unit) { onLeft = onDone }
        override fun close() { closed++ }
    }

    private val events = mutableListOf<String>()
    private val downloads = mutableListOf<DownloadRequest>()
    private val listener = object : SessionEventListener {
        override fun onSessionUpdated(tabId: String, update: SessionNavigationUpdate) = Unit
        override fun onNewTabRequested(url: String, openerTabId: String?, isPrivate: Boolean) = Unit
        override fun onPromptDismissed(promptId: String) = Unit
        override fun onDownloadRequested(request: DownloadRequest) { downloads += request }
        override fun onOpenLinkRequested(tabId: String, url: String, inForeground: Boolean) { events += "$tabId opens $url" }
        override fun onDevToolsAttention(tabId: String) { events += "$tabId wants to be seen" }
    }

    private val windows = mutableListOf<FakeWindow>()
    private val timers = mutableListOf<Pair<Long, () -> Unit>>()
    private var privateWindowsClosed = 0
    private val outOfReach = mutableSetOf<String>()
    private val inspected = mutableListOf<Pair<String, Boolean>>()

    /** Whether something is picked in a page, each time that is said to have changed. */
    private val picked = mutableListOf<Pair<String, Boolean>>()
    private val pages = mutableMapOf(
        "a" to GeckoSession(),
        "b" to GeckoSession(),
        "private" to GeckoSession(GeckoSessionSettings.Builder().usePrivateMode(true).build())
    )

    private val tools = GeckoDevTools(
        windows = { tabId, page, says -> FakeWindow(tabId, page, says).also { windows += it } },
        after = { millis, block ->
            val timer = millis to block
            timers += timer
            { timers -= timer }
        },
        pageOf = { tabId -> pages[tabId]?.let { GeckoDevTools.InspectedPage(it, listener) } },
        isFromTheWeb = { tabId -> tabId in pages && tabId !in outOfReach },
        onInspected = { tabId, isInspected -> inspected += tabId to isInspected },
        onPicksInPage = ::notePicking,
        nameOf = { page -> pages.entries.firstOrNull { it.value === page }?.let { "window of ${it.key}" } },
        onPrivateWindowClosed = { privateWindowsClosed++ }
    ).apply { setSeen(pages.keys.toSet()) }

    private fun notePicking(tabId: String) {
        picked += tabId to (tools.open.value[tabId]?.picksInPage == true)
    }

    /** GeckoView looks for the system's accessibility settings as it gets its first session. */
    private fun view(): GeckoView {
        GeckoAppShell.setApplicationContext(ApplicationProvider.getApplicationContext())
        return GeckoView(ApplicationProvider.getApplicationContext())
    }

    private fun ready(tabId: String = "a", task: DevToolsTask = DevToolsTask.Show()): FakeWindow {
        tools.show(tabId, task)
        return windows.last().apply {
            says.onOrderAsked()
            says.onReady()
        }
    }

    @Test
    fun opened_theToolsGetTheTabsPage_andSayWhenTheyAreReady() {
        tools.setDark(true)
        tools.show("a", DevToolsTask.Show(DevTool.CONSOLE))
        val window = windows.single()
        assertEquals(mapOf("a" to DevToolsState()), tools.open.value)
        assertEquals(window.session, tools.sessionOf("a"))
        assertNull(tools.sessionOf("b"))

        val order = window.says.onOrderAsked()!!
        assertEquals("window of a", order.page)
        assertEquals(DevToolsTask.Show(DevTool.CONSOLE), order.task)
        assertTrue(order.isDark)
        assertNull("an order is given once", window.says.onOrderAsked())

        window.says.onReady()
        assertEquals(mapOf("a" to DevToolsState(isReady = true)), tools.open.value)
        assertEquals("nothing waits any more", emptyList<Any>(), timers)
        assertEquals(emptyList<Any>(), window.told)
    }

    @Test
    fun whoeverHearsThatTheyOpen_findsTheirSession() {
        val found = mutableListOf<GeckoSession?>()
        // Runs within the change itself, as what a view model collects does on the main thread
        val hearing = CoroutineScope(Dispatchers.Unconfined).launch {
            tools.open.collect { open -> open.keys.mapTo(found) { tools.sessionOf(it) } }
        }
        tools.show("a")
        hearing.cancel()
        assertEquals(listOf<GeckoSession?>(windows.single().session), found)
    }

    @Test
    fun aTabWithoutAPage_hasNoTools() {
        assertFalse(tools.canInspect("start page"))
        assertFalse(tools.show("start page"))
        assertEquals(emptyList<Any>(), windows)
        assertEquals(emptyMap<String, DevToolsState>(), tools.open.value)
    }

    @Test
    fun onAPageOfTheEnginesOwn_theyDontOpen_butThoseOpenGoOn() {
        assertTrue(tools.canInspect("a"))
        outOfReach += "a"
        assertFalse(tools.canInspect("a"))
        assertFalse(tools.show("a"))
        assertEquals(emptyList<Any>(), windows)

        outOfReach -= "a"
        val window = ready()
        outOfReach += "a"
        assertTrue("they wait for the next page from the web", tools.show("a", DevToolsTask.Show(DevTool.CONSOLE)))
        assertEquals(listOf<Any>(DevToolsTask.Show(DevTool.CONSOLE)), window.told)
    }

    @Test
    fun theTabIsSpared_forAsLongAsItsToolsAreOpen() {
        ready()
        assertEquals(listOf("a" to true), inspected)
        tools.close("a")
        assertEquals(listOf("a" to true, "a" to false), inspected)
        tools.show("b")
        windows.last().says.onEnded(failed = true)
        assertEquals(listOf("b" to true, "b" to false), inspected.drop(2))
    }

    @Test
    fun aView_showsTheTools_whicheverOfTheTwoIsThereFirst() {
        val view = view()
        tools.attach("a", view)
        assertNull(view.session)
        tools.show("a")
        assertSame(windows.single().session, view.session)
        tools.attach("a", view)
        assertSame("as often as the screen says so", windows.single().session, view.session)

        val next = view()
        tools.attach("a", next)
        assertNull("a session has one view", view.session)
        assertSame(windows.single().session, next.session)
        tools.detach(view)
        assertSame("the one that went had been replaced", windows.single().session, next.session)
        tools.detach(next)
        assertNull(next.session)
        assertEquals("they stay open", setOf("a"), tools.open.value.keys)
    }

    @Test
    fun toolsThatClose_leaveTheirViewAtOnce_andNewOnesComeIntoIt() {
        val view = view()
        tools.attach("a", view)
        ready()
        tools.close("a")
        assertNull("nobody presses anything in it any more", view.session)
        ready()
        assertSame(windows.last().session, view.session)
        windows.last().says.onEnded(failed = true)
        assertNull(view.session)
    }

    @Test
    fun toolsNobodySees_rest_onceTheyAreReady() {
        tools.setSeen(setOf("b"))
        tools.show("a")
        val window = windows.single()
        window.says.onOrderAsked()
        tools.setSeen(emptySet())
        assertEquals("they wait for what they have drawn", emptyList<Any>(), window.told)
        window.says.onReady()
        assertEquals(listOf<Any>("at rest"), window.told)
        tools.setSeen(setOf("a", "b"))
        tools.setSeen(setOf("a"))
        assertEquals("told only of a change", listOf<Any>("at rest", "awake"), window.told)
        tools.setSeen(setOf("b"))
        assertEquals(listOf<Any>("at rest", "awake", "at rest"), window.told)
    }

    @Test
    fun aPopup_isClosedByTheToolsThemselves_whichSayWhetherThereWasOne() {
        val answers = mutableListOf<Boolean>()
        tools.closePopup("a") { answers += it }
        assertEquals("without tools", listOf(false), answers)
        tools.show("a")
        tools.closePopup("a") { answers += it }
        assertEquals("nothing is open in what still loads", listOf(false, false), answers)
        windows.single().says.onReady()
        tools.closePopup("a") { answers += it }
        assertEquals(2, answers.size)
        windows.single().onPopup!!(true)
        assertEquals(listOf(false, false, true), answers)
    }

    @Test
    fun askedForAgain_theOpenToolsDoIt() {
        val window = ready()
        assertTrue(tools.show("a", DevToolsTask.InspectPressedElement))
        assertTrue(tools.show("a", DevToolsTask.PickElement))
        assertEquals(listOf<Any>(DevToolsTask.InspectPressedElement, DevToolsTask.PickElement), window.told)
        assertEquals(1, windows.size)
    }

    @Test
    fun askedForAgainWhileTheyLoad_theLastTaskCounts() {
        tools.show("a")
        tools.show("a", DevToolsTask.InspectPressedElement)
        val window = windows.single()
        assertEquals(DevToolsTask.InspectPressedElement, window.says.onOrderAsked()!!.task)
        tools.show("a", DevToolsTask.PickElement)
        assertEquals("nobody listens yet", emptyList<Any>(), window.told)
        window.says.onReady()
        assertEquals(listOf<Any>(DevToolsTask.PickElement), window.told)
    }

    @Test
    fun theLook_isTheOneOfTheMomentTheToolsAreReady() {
        tools.show("a")
        val window = windows.single()
        assertFalse(window.says.onOrderAsked()!!.isDark)
        tools.setDark(true)
        window.says.onReady()
        tools.setDark(true)
        tools.setDark(false)
        assertEquals(listOf<Any>("dark", "light"), window.told)
    }

    @Test
    fun closed_theToolsAreGoneAtOnce_andTheirSessionOnceTheyLetGo() {
        val window = ready()
        tools.close("a")
        assertEquals(emptyMap<String, DevToolsState>(), tools.open.value)
        assertNull(tools.sessionOf("a"))
        assertEquals(0, window.closed)
        window.onLeft!!()
        assertEquals(1, window.closed)
        window.says.onEnded(failed = false)
        assertEquals("only once", 1, window.closed)
        assertEquals(emptyList<Any>(), timers)
        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun closedToolsThatDontAnswer_areClosedAnyway() {
        val window = ready()
        tools.close("a")
        val (millis, giveUp) = timers.single()
        assertEquals(GeckoDevTools.LEAVING_MILLIS, millis)
        giveUp()
        assertEquals(1, window.closed)
    }

    @Test
    fun openedAgainWhileTheOldOnesLeave_theNewOnesStay() {
        val old = ready()
        tools.close("a")
        val new = ready()
        old.onLeft!!()
        old.says.onEnded(failed = false)
        old.says.onPicking(true)
        assertEquals(mapOf("a" to DevToolsState(isReady = true)), tools.open.value)
        assertEquals(new.session, tools.sessionOf("a"))
        assertEquals(0, new.closed)
    }

    @Test
    fun aPageThatIsGone_takesItsToolsWithIt() {
        val window = ready("a")
        ready("b")
        tools.onPageGone("a")
        assertEquals(setOf("b"), tools.open.value.keys)
        window.onLeft!!()
        assertEquals(1, window.closed)
        assertEquals("the user did nothing wrong", emptyList<String>(), events)
    }

    @Test
    fun toolsThatDontOpen_areSaidToHaveFailed() {
        tools.show("a")
        val (millis, giveUp) = timers.single()
        assertEquals(GeckoDevTools.OPENING_MILLIS, millis)
        giveUp()
        val failed = DevToolsState(hasFailed = true)
        assertEquals(mapOf("a" to failed), tools.open.value)
        assertNull(tools.sessionOf("a"))
        assertEquals(1, windows.single().closed)

        tools.show("b")
        windows.last().says.onEnded(failed = true)
        assertEquals(mapOf("a" to failed, "b" to failed), tools.open.value)
        assertEquals("the wait is over", emptyList<Any>(), timers)
    }

    @Test
    fun toolsThatFailed_areThereUntilTheyAreClosed_orOpenAfterAll() {
        tools.show("a")
        windows.last().says.onEnded(failed = true)
        tools.show("a", DevToolsTask.PickElement)
        assertEquals(2, windows.size)
        assertEquals(mapOf("a" to DevToolsState()), tools.open.value)
        assertEquals(DevToolsTask.PickElement, windows.last().says.onOrderAsked()!!.task)
        windows.last().says.onReady()
        assertEquals(mapOf("a" to DevToolsState(isReady = true)), tools.open.value)

        tools.show("b")
        windows.last().says.onEnded(failed = true)
        tools.close("b")
        assertEquals(setOf("a"), tools.open.value.keys)
        tools.show("b")
        windows.last().says.onEnded(failed = true)
        tools.onPageGone("b")
        assertEquals("nor do they outlive their page", setOf("a"), tools.open.value.keys)
    }

    @Test
    fun toolsClosedBeforeTheyHadTheirOrder_areClosedAtOnce() {
        tools.show("a")
        tools.close("a")
        assertEquals(1, windows.single().closed)
        assertNull(windows.single().onLeft)
        assertEquals(emptyList<Any>(), timers)
        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun toolsClosedWhileTheyOpen_finishUnseen_andLetGoThen() {
        tools.show("a")
        val window = windows.single()
        window.says.onOrderAsked()
        tools.show("a", DevToolsTask.PickElement)
        tools.close("a")
        assertEquals(emptyMap<String, DevToolsState>(), tools.open.value)
        assertEquals("cut off here, they would never let go", 0, window.closed)
        assertEquals(listOf(GeckoDevTools.OPENING_MILLIS), timers.map { it.first })

        window.says.onReady()
        assertEquals("nothing is asked of them any more", emptyList<Any>(), window.told)
        assertEquals(emptyMap<String, DevToolsState>(), tools.open.value)
        assertEquals("the time limit still holds", 1, timers.size)
        window.onLeft!!()
        assertEquals(1, window.closed)
        assertEquals(emptyList<Any>(), timers)
        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun toolsClosedWhileTheyOpen_mayStillFail() {
        tools.show("a")
        val window = windows.single()
        window.says.onOrderAsked()
        tools.close("a")
        window.says.onEnded(failed = true)
        assertEquals(1, window.closed)
        assertEquals(emptyList<Any>(), timers)
        assertEquals("nobody waits for them", emptyMap<String, DevToolsState>(), tools.open.value)
    }

    @Test
    fun whenThePageIsGoneBeforeTheOrder_thereIsNone() {
        tools.show("a")
        pages.clear()
        assertNull(windows.single().says.onOrderAsked())
    }

    @Test
    fun picking_isInTheState_untilItEnds() {
        val window = ready()
        tools.stopPicking("a")
        window.says.onPicking(true)
        assertTrue(tools.open.value.getValue("a").isPicking)
        tools.stopPicking("a")
        assertFalse("A page that hangs never answers", tools.open.value.getValue("a").isPicking)
        window.says.onPicking(false)
        tools.stopPicking("a")
        assertEquals("asked for only while it goes on", listOf<Any>("stop picking"), window.told)
        window.says.onPicking(true)
        window.says.onPicking(false)
        assertFalse(tools.open.value.getValue("a").isPicking)
    }

    @Test
    fun onAPageOutOfReach_nothingIsPicked_untilTheTabIsOnAnother() {
        val window = ready()
        window.says.onPicking(true)
        assertTrue(tools.open.value.getValue("a").picksInPage)
        window.says.onPageChanged(isFromTheWeb = false)
        assertFalse(tools.open.value.getValue("a").picksInPage)
        window.says.onPageChanged(isFromTheWeb = true)
        assertTrue(tools.open.value.getValue("a").picksInPage)
    }

    @Test
    fun whetherAPagesClicksAreForThePicking_isSaidWhenItChanges_alsoWhenTheToolsGo() {
        val window = ready()
        assertEquals("Not for what else is new", emptyList<Any>(), picked)
        window.says.onPicking(true)
        window.says.onPageChanged(isFromTheWeb = false)
        window.says.onPageChanged(isFromTheWeb = true)
        window.says.onPicking(false)
        assertEquals(listOf("a" to true, "a" to false, "a" to true, "a" to false), picked)

        picked.clear()
        window.says.onPicking(true)
        tools.close("a")
        assertEquals("Closed while picking", listOf("a" to true, "a" to false), picked)
        window.says.onPicking(false)
        assertEquals("What they say while they leave is of no page", 2, picked.size)

        picked.clear()
        ready("b").says.run {
            onPicking(true)
            onEnded(failed = true)
        }
        assertEquals(listOf("b" to true, "b" to false), picked)
    }

    @Test
    fun aPageThatIsNotFromTheWeb_isInTheState() {
        val window = ready()
        window.says.onPageChanged(isFromTheWeb = false)
        assertTrue(tools.open.value.getValue("a").isPageOutOfReach)
        window.says.onPageChanged(isFromTheWeb = true)
        assertFalse(tools.open.value.getValue("a").isPageOutOfReach)
    }

    @Test
    fun toolsForAPageTheyCantShow_waitForOneTheyCan_andHaveTheWholeTimeThen() {
        tools.show("a")
        val window = windows.single()
        window.says.onOrderAsked()
        window.says.onPageChanged(isFromTheWeb = false)
        assertEquals(mapOf("a" to DevToolsState(isPageOutOfReach = true)), tools.open.value)
        assertEquals("the user may take any time", emptyList<Any>(), timers)

        window.says.onPageChanged(isFromTheWeb = true)
        assertEquals(listOf(GeckoDevTools.OPENING_MILLIS), timers.map { it.first })
        window.says.onReady()
        assertEquals(mapOf("a" to DevToolsState(isReady = true)), tools.open.value)
        assertEquals(emptyList<Any>(), timers)

        window.says.onPageChanged(isFromTheWeb = false)
        window.says.onPageChanged(isFromTheWeb = true)
        assertEquals("they are open already", emptyList<Any>(), timers)
        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun whereThePageGoes_doesntHoldUpToolsThatLeave() {
        tools.show("a")
        val window = windows.single()
        window.says.onOrderAsked()
        tools.close("a")
        window.says.onPageChanged(isFromTheWeb = false)
        window.says.onPageChanged(isFromTheWeb = true)
        assertEquals("the limit for leaving stays", 1, timers.size)
        timers.single().second()
        assertEquals(1, window.closed)
        assertEquals(emptyMap<String, DevToolsState>(), tools.open.value)
        assertEquals(emptyList<String>(), events)
    }

    @Test
    fun attention_isPassedOn_whileTheToolsAreOpen() {
        val window = ready()
        window.says.onAttention()
        tools.close("a")
        window.says.onAttention()
        assertEquals(listOf("a wants to be seen"), events)
    }

    @Test
    fun links_goToTheBrowser_whenTheyAreWebAddresses() {
        val window = ready()
        window.says.onLink("https://example.com/a?b=c")
        window.says.onLink("view-source:https://example.com/")
        for (other in listOf(
            "", "about:config", "chrome://devtools/content/framework/toolbox.xhtml", "javascript:alert(1)", "file:///data/a",
            "view-source:about:config", "view-source:chrome://a/b", "view-source:view-source:https://example.com/", "data:text/html,a"
        )) window.says.onLink(other)
        assertEquals(listOf("a opens https://example.com/a?b=c", "a opens view-source:https://example.com/"), events)
    }

    @Test
    fun aPrivateTabsTools_arePrivate_andCountUntilTheirSessionIsClosed() {
        val window = ready("private")
        assertTrue(window.session.settings.usePrivateMode)
        assertTrue(tools.isPrivateWindowOpen)
        tools.close("private")
        assertTrue("its session is still there", tools.isPrivateWindowOpen)
        assertEquals(0, privateWindowsClosed)
        window.onLeft!!()
        assertFalse(tools.isPrivateWindowOpen)
        assertEquals(1, privateWindowsClosed)

        ready("a")
        assertFalse(tools.isPrivateWindowOpen)
        tools.close("a")
        windows.last().onLeft!!()
        assertEquals("ordinary ones aren't private browsing's business", 1, privateWindowsClosed)
    }

    @Test
    fun aSavedFile_becomesADownloadOfTheTab() {
        val window = ready("private")
        val asked = mutableListOf<Boolean>()
        window.says.onFilePiece(piece("1", "requests.har", "first ", last = false, size = 11)) { asked += it }
        val download = downloads.single()
        assertEquals("requests.har", download.fileName)
        assertEquals("private", download.tabId)
        assertEquals("data:", download.url)
        assertEquals(11L, download.contentLength)
        assertTrue(download.isPrivate)
        assertTrue(download.skipConfirmation)

        val read = ByteArray(6)
        assertEquals(6, download.body!!.read(read))
        assertEquals("the next piece is asked for once this one is read", listOf(true), asked)
        window.says.onFilePiece(piece("1", "requests.har", "again", last = true, size = 11)) { asked += it }
        assertArrayEquals("again".toByteArray(), download.body!!.readBytes())
        assertEquals(1, downloads.size)
    }

    @Test
    fun aFileStillOnItsWay_isBrokenOffWithTheTools() {
        val window = ready()
        window.says.onFilePiece(piece("1", "a.css", "body {", last = false, size = 100)) { }
        tools.close("a")
        val body = downloads.single().body!!
        assertEquals(6, body.read(ByteArray(6)))
        assertThrows(IOException::class.java) { body.read(ByteArray(6)) }

        var wanted: Boolean? = null
        window.says.onFilePiece(piece("2", "b.css", "", last = true, size = 0)) { wanted = it }
        assertEquals("closed tools save nothing more", false, wanted)
        assertEquals(1, downloads.size)
    }

    @Test
    fun aFilesName_isMadeSafe() {
        ready().says.onFilePiece(piece("1", "../../etc/a:b.json", "", last = true, size = 0)) { }
        val name = downloads.single().fileName
        assertFalse(name, "/" in name || ":" in name)
        assertEquals("application/json", downloads.single().mimeType)
    }

    @Test
    fun theEnginesOwnFiles_areKnownInAnyForm() {
        for (address in listOf(
            "chrome://geckoview/content/config.xhtml", "resource://gre/modules/AppConstants.sys.mjs", "moz-src:///toolkit/a.sys.mjs",
            "chrome://global/content/", "resource://android/assets/error.html?https://devtools.example/", "view-source:resource://gre/",
            GeckoDevTools.ADDRESS, "chrome://devtools/content/framework/toolbox.xhtml?type=process", " CHROME://DevTools/content/",
            "chr\nome://dev\ttools/content/", "resource://devtools/client/main.js", "about:devtools-toolbox?id=1", "\u0000chrome://devtools/",
            "chrome:devtools/content/", "chrome:///devtools/content/", "chrome:\\\\devtools\\content", "chrome://%64ev%54ools/content/",
            "chrome://\uFF44evtools/content/", "chrome://dev\u00ADtools/content/", "chrome://x@devtools/content/",
            "chrome:/\t/x:y@devtools:80/content/", "chrome://devtools?x@y",
            "view-source:chrome://devtools/content/", "view-source: View-Source:chrome:devtools/content/"
        )) assertTrue(address, GeckoDevTools.isEngineAddress(address))
        for (address in listOf(
            "https://example.com/chrome://devtools/", "about:config", "", "about:blank", "view-source", "about:neterror?u=chrome://x",
            "https://devtools.example/", "view-source:https://devtools.example/", "https://chrome/", "http://resource:80/",
            "moz-extension://0a1b/chrome.html", "data:text/html,chrome://devtools/", "blob:https://example.com/chrome", "file:///sdcard/chrome:a"
        )) assertFalse(address, GeckoDevTools.isEngineAddress(address))
    }

    @Test
    fun theKeyboardForCode_correctsNothing_andKeepsTheKindOfField() {
        val sentences = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_WEB_EDIT_TEXT or
            InputType.TYPE_TEXT_FLAG_CAP_SENTENCES or InputType.TYPE_TEXT_FLAG_AUTO_CORRECT
        val plain = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD or
            InputType.TYPE_TEXT_FLAG_NO_SUGGESTIONS

        assertEquals(plain, inputTypeForCode(sentences))
        // Enter starts a new line where the field has several
        assertEquals(
            plain or InputType.TYPE_TEXT_FLAG_MULTI_LINE,
            inputTypeForCode(sentences or InputType.TYPE_TEXT_FLAG_MULTI_LINE)
        )
        assertEquals(InputType.TYPE_CLASS_NUMBER, inputTypeForCode(InputType.TYPE_CLASS_NUMBER))
        assertEquals(InputType.TYPE_NULL, inputTypeForCode(InputType.TYPE_NULL))
    }

    @Test
    fun anOrder_isWrittenAsTheToolsReadIt() {
        val order = GeckoDevToolsWindows.bundleOf(DevToolsWindow.Order("the page", DevToolsTask.Show(DevTool.NETWORK), isDark = true))
        assertEquals("the page", order.getString("page"))
        assertEquals("netmonitor", order.getString("tool"))
        assertTrue(order.getBoolean("dark"))
        assertFalse(order.getBoolean("inspect") || order.getBoolean("pick"))
        val inspect = GeckoDevToolsWindows.bundleOf(DevToolsWindow.Order("p", DevToolsTask.InspectPressedElement, isDark = false))
        assertTrue(inspect.getBoolean("inspect") && !inspect.getBoolean("pick") && inspect.getString("tool") == null)
        assertTrue(GeckoDevToolsWindows.bundleOf(DevToolsWindow.Order("p", DevToolsTask.PickElement, isDark = false)).getBoolean("pick"))
    }

    @Test
    fun whatTheToolsSay_isUnderstood_andNonsenseIgnored() {
        val window = ready()
        fun say(what: String?, more: GeckoBundle.() -> Unit = {}) =
            GeckoDevToolsWindows.onEvent(GeckoBundle().apply { putString("what", what); more() }, window.says)
        say("picking") { putBoolean("on", true) }
        say("page") { putBoolean("web", false) }
        say("raise")
        say("link") { putString("address", "https://example.com/") }
        say("link")
        say("something new")
        say(null)
        assertEquals(DevToolsState(isReady = true, isPicking = true, isPageOutOfReach = true), tools.open.value["a"])
        assertEquals(listOf("a wants to be seen", "a opens https://example.com/"), events)
        say("closed")
        assertEquals(emptyMap<String, DevToolsState>(), tools.open.value)
    }

    @Test
    fun aPieceOfAFile_isReadFromItsMessage() {
        assertNull(GeckoDevToolsWindows.filePieceFrom(GeckoBundle()))
        val piece = GeckoDevToolsWindows.filePieceFrom(
            GeckoBundle().apply { putString("id", "1"); putString("name", "a.txt"); putInt("size", 7); putBoolean("last", true) }
        )!!
        assertEquals(7L, piece.fileSize)
        assertEquals("an empty file has no bytes in its message", 0, piece.bytes.size)
        assertTrue(piece.isLast)
    }

    private fun piece(id: String, name: String, text: String, last: Boolean, size: Long) =
        DevToolsWindow.FilePiece(id, name, size, text.toByteArray(), last)
}
