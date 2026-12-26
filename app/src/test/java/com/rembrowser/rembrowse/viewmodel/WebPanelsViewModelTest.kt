package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.data.ClosedTabStore
import com.rembrowser.rembrowse.engine.ClickedLink
import com.rembrowser.rembrowse.engine.SessionEventListener
import com.rembrowser.rembrowse.engine.SessionNavigationUpdate
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeWebPanelStore
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.ClosedTab
import com.rembrowser.rembrowse.model.DeclaredSiteIcon
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.model.MediaCommand
import com.rembrowser.rembrowse.model.PageMenuAction
import com.rembrowser.rembrowse.model.PagePrompt
import com.rembrowser.rembrowse.model.PermissionAnswer
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.ReaderState
import com.rembrowser.rembrowse.model.SitePermissionKind
import com.rembrowser.rembrowse.model.TabMedia
import com.rembrowser.rembrowse.model.TabSound
import com.rembrowser.rembrowse.model.WebPanel
import com.rembrowser.rembrowse.model.WebPanels
import com.rembrowser.rembrowse.model.ZoomChange
import com.rembrowser.rembrowse.model.activePageId
import com.rembrowser.rembrowse.model.forTabRail
import com.rembrowser.rembrowse.model.page
import com.rembrowser.rembrowse.model.tabsOf
import java.io.File
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/** The web panels: what their pages can do as a tab's can, and where they are left out. */
class WebPanelsViewModelTest {

    private val chat = WebPanel("chat", "https://chat.example/", "Chat", width = 400)
    private val music = WebPanel("music", "https://music.example/", "Music", desktopMode = true)

    private val engine = FakeBrowserEngine()
    private val tabs = FakeBrowserStateRepository(PersistedBrowserState(tabs = listOf(BrowserTab("one", "https://one.example/", "One"))))
    private val store = FakeWebPanelStore(chat, music)
    private val closed = object : ClosedTabStore {
        var saved = emptyList<ClosedTab>()
        override fun load() = saved
        override fun save(tabs: List<ClosedTab>) {
            saved = tabs
        }
    }
    private val browser = BrowserViewModel(engine, tabs, closedTabStore = closed, webPanelStore = store)
    private val panels = browser.webPanels

    private val state get() = browser.uiState.value
    private fun session(id: String) = engine.sessions.getValue(id)

    /** Shows [panel], with its first page there. */
    private fun open(panel: WebPanel, title: String = panel.name) {
        panels.show(panel.id)
        session(panel.id).simulatePageLoad(panel.address, title, canGoBack = false)
    }

    @Test
    fun afterAStart_nothingOfAPanelIsLoaded_untilItIsShown() {
        assertEquals(listOf(chat, music), state.panels.all)
        assertNull(state.panels.shown)
        assertEquals(setOf("one"), engine.sessions.keys)
        assertEquals("What the engine keeps of them stays", setOf("one", "chat", "music"), engine.restoredTabs)

        panels.show("music")
        assertEquals(listOf("https://music.example/"), session("music").loadedUrls)
        assertTrue("As it was set", session("music").desktopModeEnabled)
        assertFalse(session("music").isPrivate)
        assertNull(engine.sessions["chat"])

        panels.show("chat")
        assertFalse("New ones ask for the phone version", session("chat").desktopModeEnabled)
        assertEquals("One at a time", "chat", state.panels.shownId)
        assertFalse(session("music").visibleState)
    }

    @Test
    fun hidden_itsPageGoesOn_asThatOfATabBehind() {
        open(chat)
        assertTrue(session("chat").visibleState)
        assertTrue("The page beside it as well", session("one").visibleState)

        panels.hide()
        assertFalse(session("chat").isClosed)
        assertFalse(session("chat").visibleState)

        session("chat").simulateMedia(TabMedia(playing = true))
        assertTrue(session("chat").keepsPlayingState)
        assertEquals("Its icon says so", TabSound.PLAYING, state.forTabRail().tabSounds["chat"])
        session("chat").simulateRecording(true)
        assertTrue("A call", session("chat").visibleState)
        session("chat").simulateRecording(false)

        val before = session("chat")
        panels.show("chat")
        assertSame("Where it was left", before, session("chat"))
        assertEquals(1, before.loadedUrls.size)
        browser.setWindowShown(false)
        assertFalse(before.visibleState)
        assertTrue("Music goes on when the window is put away", before.keepsPlayingState)
    }

    @Test
    fun aPanelsPage_isNoneOfTheTabs_whateverItDoes() {
        open(chat, title = "(3) Somebody")
        session("chat").simulatePageLoad("https://chat.example/friends", "Friends")
        assertEquals("https://chat.example/friends", state.panels.shownPage?.url)
        assertEquals("Friends", state.panels.shownPage?.title)
        assertTrue(state.panels.shownPage!!.canGoBack)

        assertEquals(listOf("one"), state.tabs.map { it.id })
        assertEquals("one", state.activeTabId)
        assertEquals("https://one.example/", state.addressBarInput)
        assertTrue(browser.history.value.none { "chat.example" in it.url })
        assertEquals("Its address stays as it was added", listOf(chat, music), store.saved)

        val page = session("chat")
        panels.remove("chat")
        assertTrue(page.isClosed)
        assertTrue(browser.closedTabs.value.isEmpty() && closed.saved.isEmpty())
        assertFalse("chat" in tabs.storedState.toString())
    }

    @Test
    fun aPageBecomesAPanel_andItsTabStays() {
        val tab = browser.openNewTab("https://notes.example/list")
        session(tab).simulatePageLoad("https://notes.example/list", "Shopping - Notes")
        val id = panels.addPageOf(tab)
        assertEquals("https://notes.example/list", state.panels.shown?.address)
        assertEquals(id, state.panels.shownId)
        assertEquals(3, store.saved.size)
        assertEquals("Notes", store.saved.last().name)
        assertFalse(store.saved.last().desktopMode)
        assertTrue(state.tabs.any { it.id == tab })

        panels.hide()
        assertEquals("There is one at that address", id, panels.addPageOf(tab))
        assertEquals(3, state.panels.all.size)
        assertEquals(id, state.panels.shownId)
    }

    @Test
    fun aPrivatePage_theStartPageAndRemBrowsesOwn_cantBecomeOne() {
        val secret = browser.openNewTab("https://secret.example/", isPrivate = true)
        assertNull(panels.addPageOf(secret))
        assertNull(panels.addPageOf(browser.openNewTab()))
        browser.openSettings()
        assertNull(panels.addPageOf(state.activeTabId!!))
        assertNull(panels.addPageOf("chat"))
        assertNull(panels.addPageOf("gone"))
        assertEquals(listOf(chat, music), store.saved)
        assertNull(panels.notice.value)
    }

    @Test
    fun aTypedAddress_becomesAPanel_butNeverASearch() {
        assertNull(panels.addTyped("what is the weather", ""))
        assertNull(panels.addTyped("rem://settings", ""))
        val id = panels.addTyped(" dictionary.example ", "")
        assertEquals("https://dictionary.example", state.panels[id]?.address?.trimEnd('/'))
        assertEquals("dictionary.example", state.panels[id]?.name)
        val words = panels.addTyped("https://user:secret@words.example/", " Words ")
        assertEquals("Words", state.panels[words]?.name)
        assertEquals("https://words.example/", store.saved.last().address)
    }

    @Test
    fun thereIsRoomForEight() {
        repeat(WebPanels.MAX_PANELS - 2) { assertNotNull(panels.addTyped("https://site$it.example/", "")) }
        assertNull(panels.addTyped("https://another.example/", ""))
        assertEquals(WebPanelNotice.NoRoom, panels.notice.value)
        assertEquals("One that is there opens all the same", "chat", panels.addTyped("https://chat.example/", ""))
    }

    @Test
    fun aRemovedPanel_canBeHadBack_asItWas() {
        open(chat)
        session("chat").simulatePrompt(PagePrompt.Alert("q", "chat", null, "Hello", onDismiss = {}))
        panels.setWidth("chat", 555)
        panels.saveWidth()
        panels.setDesktopMode("chat", true)
        assertTrue(session("chat").desktopModeEnabled && state.panels.shownPage!!.desktopMode)

        panels.remove("chat")
        assertEquals(WebPanelNotice.Removed("Chat"), panels.notice.value)
        assertNull(state.panels.shown)
        assertTrue(state.pendingPrompts.isEmpty())
        assertEquals(listOf(music), store.saved)

        panels.undoRemoval()
        assertNull(panels.notice.value)
        assertEquals(listOf(chat.copy(width = 555, desktopMode = true), music), store.saved)
        assertNull("Only its icon, until it is shown", state.panels.shown)

        panels.remove("music")
        panels.dismissNotice()
        panels.undoRemoval()
        assertEquals("The notice has gone", 1, store.saved.size)
    }

    @Test
    fun itsWidth_isSavedOnceTheEdgeIsLetGo() {
        val saves = store.saveCount
        for (width in listOf(410, 430, 9000)) panels.setWidth("chat", width)
        assertEquals(WebPanel.MAX_WIDTH, state.panels["chat"]?.width)
        assertEquals(saves, store.saveCount)
        panels.saveWidth()
        assertEquals(WebPanel.MAX_WIDTH, store.saved.first().width)
    }

    @Test
    fun aWindowItsPageOpens_isAnOrdinaryTab_andClosingBringsBackWhatWasThere() {
        browser.openNewTab("https://two.example/")
        val before = state.activeTabId
        open(chat)
        session("chat").simulateNewTab("https://login.example/")
        val popup = state.activeTabId!!
        assertTrue("Its page is handed to the one that opened it", popup in engine.sessions)
        assertEquals("https://login.example/", state.activeTab?.url)
        assertFalse(state.activeTab!!.isPrivate)
        assertEquals("The panel stays beside it", "chat", state.panels.shownId)
        assertEquals("Keys are about the new page", popup, state.activePageId)

        session(popup).simulateCloseRequest()
        assertEquals(before, state.activeTabId)
        assertEquals("chat", state.panels.shownId)
        assertTrue(browser.closedTabs.value.isEmpty())

        // A page can't close its own panel
        session("chat").simulateCloseRequest()
        assertEquals("chat", state.panels.shownId)
    }

    @Test
    fun whereItLiesOverThePages_aTabTakesItsPlace_andGivesItBack() {
        panels.isOverPages = true
        open(chat)
        session("chat").simulateOpenLink("https://news.example/", inForeground = true)
        val link = state.activeTabId!!
        assertNull("It would hide the page", state.panels.shown)
        assertTrue(state.canNavigateBack(state.activeTab))
        browser.goBack(pageFirst = true)
        assertEquals("one", state.activeTabId)
        assertEquals("chat", state.panels.shownId)
        assertFalse(state.tabs.any { it.id == link })

        // A sign-in in a window of its own, done while the user is elsewhere
        session("chat").simulateNewTab("https://login.example/")
        val popup = state.activeTabId!!
        val other = browser.openNewTab("https://other.example/")
        session(popup).simulateCloseRequest()
        assertNull(state.panels.shown)
        assertEquals(other, state.activeTabId)

        // And done in front of them, while an address is being typed
        val before = state.activeTabId
        panels.show("chat")
        session("chat").simulateNewTab("https://login.example/")
        browser.onAddressBarFocusChange(true)
        session(state.activeTabId!!).simulateCloseRequest()
        assertNull("It would lie over that", state.panels.shown)
        assertEquals(before, state.activePageId)
    }

    /** What is under it then would be typed or looked at unseen. */
    @Test
    fun whereItLiesOverThePages_itGivesWayToWhatIsDoneThere() {
        val done = mapOf(
            "an address" to { browser.onAddressBarFocusChange(true) },
            "Find in page" to { browser.openFindInPage("one") },
            "a split" to { browser.splitCurrentTab() },
            "the same split" to { browser.splitCurrentTab() },
            "another layout" to { browser.setLayoutMode(LayoutMode.SPLIT_2X1) }
        )
        for (isOver in listOf(true, false)) {
            for ((what, act) in done) {
                browser.onAddressBarFocusChange(false)
                panels.isOverPages = isOver
                open(chat)
                act()
                assertEquals("$what, over $isOver", "chat".takeUnless { isOver }, state.panels.shownId)
            }
        }

        // Nothing is done there: its own page is searched, and a start page has nothing to find
        panels.isOverPages = true
        open(chat)
        browser.openFindInPage("chat")
        assertEquals("chat", state.panels.shownId)
        val start = browser.openTabInBackground("", null)
        browser.openFindInPage(start)
        assertEquals("chat", state.panels.shownId)
        browser.onAddressBarFocusChange(false)
        assertEquals("chat", state.panels.shownId)
    }

    @Test
    fun whereItLiesOverThePages_itDoesntComeBack_whileAnotherIsShown() {
        panels.isOverPages = true
        open(chat)
        session("chat").simulateNewTab("https://login.example/")
        val popup = state.activeTabId!!
        open(music)
        session(popup).simulateCloseRequest()
        assertEquals("one", state.activeTabId)
        assertEquals("The user is in this one now", "music", state.activePageId)
        assertNull(state.page(popup))
    }

    @Test
    fun whereItLiesOverThePages_goingToATabPutsItAway_butOneThatClosesDoesnt() {
        val two = browser.openNewTab("https://two.example/")
        panels.isOverPages = true
        panels.show("chat")
        browser.closeTab(two)
        assertEquals("Nobody went anywhere", "chat", state.panels.shownId)
        browser.selectTab("one")
        assertNull("The tab in front was asked for", state.panels.shown)
        panels.show("chat")
        browser.openNewTab()
        assertNull(state.panels.shown)

        panels.isOverPages = false
        panels.show("chat")
        browser.selectTab("one")
        assertEquals("Beside the pages it stays", "chat", state.panels.shownId)
        assertEquals("one", state.activePageId)
    }

    @Test
    fun hidden_itsPagesNewTabStaysBehind() {
        open(chat)
        panels.hide()
        session("chat").simulateNewTab("about:blank")
        assertEquals("one", state.activeTabId)
        val tab = state.tabs.last()
        assertEquals("about:blank", tab.url)
        assertFalse("The page fills it", tab.isNewTabPage)
        session(tab.id).simulateCloseRequest()
        assertEquals(listOf("one"), state.tabs.map { it.id })
    }

    /** Seconds after it was clicked, say: a password may be half typed in the page or the terminal by then. */
    @Test
    fun aWindowThatAPageOpens_leavesTheUserWhereTheyAre() {
        fun assertStays(where: String, url: String) {
            assertEquals("The tab in front of $where", "one", state.activeTabId)
            assertEquals("Behind it", url, state.tabs.last().url)
        }
        open(chat)
        browser.focusPane(0)
        session("chat").simulateNewTab("https://login.example/")
        assertStays("a user in the page", "https://login.example/")
        session("chat").simulateOpenLink("https://news.example/", inForeground = true)
        assertStays("a user in the page", "https://news.example/")
        assertEquals("one", state.activePageId)

        browser.focusPane(WebPanels.PANE)
        session("one").simulateNewTab("https://pay.example/")
        assertStays("a user in the panel", "https://pay.example/")
        assertEquals("chat", state.activePageId)
        val window = state.tabs.last()
        assertTrue("The page has the window it asked for", window.id in engine.sessions)
        assertEquals("And Back leads there from it", "one", window.openerTabId)

        panels.isOverPages = true
        session("one").simulateNewTab("https://pay.example/again")
        assertStays("a user in a panel over the page", "https://pay.example/again")
        assertEquals("chat", state.activePageId)

        // The user has gone nowhere: it comes in front as always
        session("chat").simulateNewTab("https://login.example/now")
        assertEquals("https://login.example/now", state.activeTab?.url)
    }

    /** As a payment's does, once it has gone through. */
    @Test
    fun aWindowThatClosesItself_leavesTheUserWhereTheyAre() {
        for (isOver in listOf(false, true)) {
            panels.isOverPages = isOver
            session("one").simulateNewTab("https://pay.example/")
            val window = state.activeTabId!!
            open(chat)
            session(window).simulateCloseRequest()
            assertEquals("one", state.activeTabId)
            assertEquals("In the panel, over the pages: $isOver", "chat", state.activePageId)
            panels.hide()
        }
        // Or gives its pane back, as what it opened for is a file
        panels.isOverPages = false
        open(chat)
        engine.holdLoadsOfNewSessions = true
        browser.openLinkBeside("https://files.example/a.zip", "one")
        browser.focusPane(1)
        val beside = state.activeTabId!!
        browser.focusPane(WebPanels.PANE)
        session(beside).simulateDownload("https://files.example/a.zip", "a.zip")
        assertEquals("one", state.activeTabId)
        assertEquals("chat", state.activePageId)
    }

    @Test
    fun itsLinksOpenBesideTheTabInFront_butTakeNothingFromIt() {
        browser.setOpenNewTabsNextToCurrent(true)
        val secret = browser.openNewTab("https://secret.example/", isPrivate = true)
        browser.openNewTab("https://last.example/")
        browser.selectTab(secret)
        open(chat)
        session("chat").simulateOpenLink("https://news.example/")
        assertEquals(secret, state.activeTabId)
        val behind = state.tabs[state.tabs.indexOfFirst { it.id == secret } + 1]
        assertEquals("https://news.example/", behind.url)
        assertFalse("The panel isn't private", behind.isPrivate)
        assertTrue("A tab asks for what Settings say", behind.desktopMode)

        session("chat").simulateOpenLink("https://front.example/", inForeground = true)
        assertFalse(state.activeTab!!.isPrivate)
        assertEquals("https://front.example/", state.activeTab?.url)
    }

    @Test
    fun aLinkInAGroupedTabsPlace_joinsNoGroup() {
        browser.createTabGroup("one", "Mine", "teal")
        open(chat)
        session("chat").simulateOpenLink("https://news.example/", inForeground = true)
        assertNull(state.activeTab?.groupId)
        assertNotNull(state.page("one")?.groupId)
    }

    @Test
    fun whetherALinkLeaves_isAskedOfPanelsOnly() {
        open(chat)
        val listener: SessionEventListener = session("chat").listener
        assertTrue(listener.leavesByLink("chat", "https://news.example/"))
        assertFalse(listener.leavesByLink("chat", "https://chat.example/friends"))
        assertFalse("A tab goes where its links lead", listener.leavesByLink("one", "https://news.example/"))
        session("chat").simulatePageLoad("https://login.example/", "Sign in")
        assertFalse("In the middle of a sign-in", listener.leavesByLink("chat", "https://login.example/forgotten"))
    }

    @Test
    fun itsPagesMenu_isAboutItsPage() {
        open(chat)
        fun choose(action: PageMenuAction, linkUrl: String? = null) {
            session("chat").simulateContextMenu(linkUrl = linkUrl)
            assertEquals("chat", browser.pageMenu.value?.tabId)
            browser.onPageMenuAction(action)
        }
        choose(PageMenuAction.RELOAD)
        choose(PageMenuAction.FORWARD)
        choose(PageMenuAction.PRINT)
        session("chat").simulatePageLoad("https://chat.example/friends", "Friends")
        choose(PageMenuAction.BACK)
        session("chat").run { assertEquals(listOf(1, 1, 1, 1), listOf(reloadCount, goForwardCount, printCount, goBackCount)) }
        choose(PageMenuAction.FIND_IN_PAGE)
        assertEquals("chat", browser.findInPage.value?.tabId)
        choose(PageMenuAction.BOOKMARK)
        assertEquals("https://chat.example/friends", state.bookmarks.single().url)

        choose(PageMenuAction.OPEN_LINK_IN_PRIVATE_TAB, "https://a.example/")
        assertTrue(state.tabs.last().isPrivate)
        choose(PageMenuAction.OPEN_LINK_IN_SPLIT, "https://b.example/")
        assertEquals("Among the panes", listOf("https://one.example/", "https://b.example/"), state.paneTabIds.map { state.page(it)?.url })
        assertEquals("one", state.activeTabId)
        assertEquals("chat", state.panels.shownId)

        session("one").run { assertEquals(listOf(0, 0, 0), listOf(reloadCount, printCount, goBackCount)) }
        panels.hide()
        session("chat").simulateContextMenu()
        assertNull("Nobody can have clicked it", browser.pageMenu.value)
    }

    private fun openLinkBeside(url: String) {
        session("chat").simulateContextMenu(linkUrl = url)
        browser.onPageMenuAction(PageMenuAction.OPEN_LINK_BESIDE)
    }

    @Test
    fun openLinkBeside_opensItAmongThePanes_andLeavesTheFocusInThePanel() {
        browser.createTabGroup("one", "Mine", "teal")
        open(chat)
        openLinkBeside("https://a.example/")
        val beside = state.page(state.paneTabIds.last())!!
        assertEquals("Beside the page in front", listOf("one", beside.id), state.paneTabIds)
        assertEquals("https://a.example/", beside.url)
        assertNull("The panel is in no group", beside.groupId)
        assertTrue("A tab asks for what Settings say", beside.desktopMode)
        assertEquals("one", state.activeTabId)
        assertEquals("chat", state.panels.shownId)
        assertTrue(state.panels.isActive)

        openLinkBeside("https://b.example/")
        assertEquals("In the same pane again", listOf("one", beside.id), state.paneTabIds)
        assertEquals("https://b.example/", state.page(beside.id)?.url)

        session(beside.id).simulatePageLoad("https://b.example/", "B", canGoBack = false)
        browser.goBack(1)
        assertEquals("Back on its first page closes it with its pane", listOf("one"), state.paneTabIds)
        assertEquals("chat", state.panels.shownId)
    }

    @Test
    fun openLinkBeside_keepsAPrivatePageAndThePanelApart() {
        val secret = browser.openNewTab("https://secret.example/", isPrivate = true)
        browser.createWorkspace("Second", "star")
        val here = state.workspaceId
        browser.openNewTab("https://hidden.example/", isPrivate = true)
        val hidden = state.activeTabId!!
        browser.splitCurrentTab(currentOnLeft = false)
        browser.focusPane(0)
        val inFront = state.activeTabId!!
        open(chat)
        openLinkBeside("https://a.example/")
        val opened = state.page(state.paneTabIds.last())!!
        assertEquals("https://a.example/", opened.url)
        assertFalse("The panel isn't private", opened.isPrivate)
        assertEquals("In the workspace in front", here, opened.workspaceId)
        assertEquals(inFront, state.activeTabId)
        for (id in listOf(secret, hidden)) assertNotNull("Still open", state.page(id))
        assertEquals("https://hidden.example/", state.page(hidden)?.url)
    }

    /** As on a phone: it would open where nobody sees it. */
    @Test
    fun whereThePanelLiesOverThePages_itGivesWay_toWhatOpensBesideIt() {
        for (action in listOf(PageMenuAction.OPEN_LINK_BESIDE, PageMenuAction.OPEN_LINK_IN_SPLIT)) {
            open(chat)
            panels.isOverPages = true
            session("chat").simulateContextMenu(linkUrl = "https://$action.example/")
            browser.onPageMenuAction(action)
            assertNull("$action", state.panels.shownId)
            assertEquals("$action", "https://$action.example/", state.page(state.paneTabIds[1])?.url)
            browser.closePane(1)
        }
    }

    /** "Open links beside" is the tab's in front, whoever has the keys. */
    @Test
    fun openLinksBeside_isNeverOnInAPanel() {
        open(chat)
        browser.toggleLinksBeside()
        assertTrue(state.page("one")!!.opensLinksBeside)
        assertFalse(state.panels.shownPage!!.opensLinksBeside)
        assertEquals("What the engine takes clicks of", setOf("one"), engine.tabsWithLinksBeside)

        // Should one from the panel come all the same, the page has it back, and it goes its usual way
        assertEquals(listOf(null), session("chat").simulateLinkClick("https://news.example/"))
        assertEquals(1, state.tabs.size)
        session("chat").simulateOpenLink("https://news.example/", inForeground = true)
        assertEquals("Not beside the tab, but in its place", 1, state.paneCount)
        assertEquals("https://news.example/", state.activeTab?.url)
        assertEquals("https://one.example/", state.page("one")?.url)
    }

    @Test
    fun theFindBar_searchesThePanel_andGoesWithIt() {
        open(chat)
        browser.openFindInPage("chat")
        browser.updateFindQuery("hello")
        assertEquals("hello", session("chat").finds.single().first)
        browser.focusPane(0)
        assertNotNull("It stays while the panel does", browser.findInPage.value)
        panels.hide()
        assertNull(browser.findInPage.value)
        assertEquals(1, session("chat").findClearCount)
        browser.openFindInPage()
        assertEquals("one", browser.findInPage.value?.tabId)
    }

    @Test
    fun itsPageFillsTheWindow_onlyWhileTheUserIsInIt() {
        open(chat)
        session("chat").simulateFullScreen(true)
        assertEquals("chat", state.fullscreenTabId)
        assertFalse("Nobody sees the page behind", session("one").visibleState)
        assertTrue(session("chat").visibleState)
        session("chat").simulateFullScreen(false)
        assertTrue(session("one").visibleState)

        // Typed into a terminal beside it, say
        browser.focusPane(0)
        session("chat").simulateFullScreen(true)
        assertNull(state.fullscreenTabId)
        assertEquals(1, session("chat").exitFullScreenCount)
        // The other way round
        panels.setActive(true)
        session("one").simulateFullScreen(true)
        assertNull(state.fullscreenTabId)

        session("chat").simulateFullScreen(true)
        browser.openNewTab("https://two.example/")
        assertNull("Another page is in front", state.fullscreenTabId)
        panels.setActive(true)
        session("chat").simulateFullScreen(true)
        panels.hide()
        assertNull(state.fullscreenTabId)
        assertFalse(session("chat").visibleState)
    }

    @Test
    fun aPageThatFillsTheWindow_leavesNothingOfThePanel_untilItEnds() {
        open(chat)
        browser.focusPane(0)
        session("one").simulateFullScreen(true)
        assertEquals("one", state.fullscreenTabId)
        assertFalse(session("chat").visibleState)
        assertFalse(browser.isPageOnScreen("chat"))
        for (wanted in listOf({ panels.toggleLast(); Unit }, { panels.toggle("chat") })) {
            wanted()
            assertEquals("Out of sight, it is what is asked for", "chat", state.panels.shownId)
            assertNull(state.fullscreenTabId)
            assertTrue(session("chat").visibleState)
            wanted()
            assertNull(state.panels.shown)

            open(chat)
            browser.focusPane(0)
            session("one").simulateFullScreen(true)
        }
    }

    @Test
    fun reload_asksItsSiteAgain_whereNothingCame() {
        panels.show("chat")
        session("chat").simulatePageLoad(BrowserTab.NEW_TAB_URL, "", canGoBack = false)
        browser.reloadOrStop(WebPanels.PANE)
        assertEquals(listOf(chat.address, chat.address), session("chat").loadedUrls)
        assertEquals("There is no page to load again", 0, session("chat").reloadCount)
    }

    @Test
    fun theSystemsBack_isThePagesFirst_thenGoesBack_thenPutsThePanelAway() {
        open(chat)
        session("chat").simulatePageLoad("https://chat.example/friends", "Friends")
        session("chat").pageTakesBack = true
        browser.goBack(WebPanels.PANE, pageFirst = true)
        assertEquals(0, session("chat").goBackCount)
        session("chat").pageTakesBack = false
        browser.goBack(WebPanels.PANE, pageFirst = true)
        assertEquals(1, session("chat").goBackCount)
        session("chat").simulateHistoryMove("https://chat.example/", canGoBack = false, canGoForward = true)

        browser.goBack(WebPanels.PANE)
        assertEquals("Alt+Left only ever goes back", "chat", state.panels.shownId)
        browser.goBack(WebPanels.PANE, pageFirst = true)
        assertNull(state.panels.shown)
        assertEquals("Never the page beside it", 0, session("one").goBackCount)
    }

    @Test
    fun aBackTheHiddenPanelAnswersLate_takesNothingElseAway() {
        open(chat)
        session("chat").answersBackLater = true
        browser.goBack(WebPanels.PANE, pageFirst = true)
        panels.show("music")
        session("chat").answerBack(handled = false)
        assertEquals("music", state.panels.shownId)
    }

    @Test
    fun reloadAndPrint_areAboutThePanel_whenToldSo() {
        open(chat)
        browser.reloadOrStop(WebPanels.PANE)
        browser.reload(WebPanels.PANE)
        browser.printPage(WebPanels.PANE)
        session("chat").run { assertEquals(listOf(2, 1), listOf(reloadCount, printCount)) }
        panels.hide()
        browser.reload(WebPanels.PANE)
        browser.printPage(WebPanels.PANE)
        assertEquals(2, session("chat").reloadCount)
        assertEquals(0, session("one").reloadCount)
    }

    @Test
    fun aNotification_opensThePanelItCameFrom() {
        open(chat)
        session("chat").simulateMoveWithin("https://chat.example/k/#friend")
        panels.hide()
        assertEquals("chat", browser.showTabForSite("https://chat.example/"))
        assertEquals("chat", state.panels.shownId)
        assertEquals("No new tab", listOf("one"), state.tabs.map { it.id })

        assertEquals("Not opened since the start", "music", browser.showTabForSite("https://music.example/player"))
        assertEquals("music", state.panels.shownId)
        browser.showTabForSite("https://other.example/")
        assertEquals("https://other.example/", state.activeTab?.url)
    }

    @Test
    fun aNotification_isForTheTab_whenThatIsThePageItCameFrom() {
        open(chat)
        val tab = browser.openNewTab("https://chat.example/room")
        browser.selectTab("one")
        assertEquals(tab, browser.showTabForSite("https://chat.example/room"))
        assertEquals("chat", browser.showTabForSite("https://chat.example/"))
        // Either could have sent it: the one used last
        assertEquals("chat", browser.showTabForSite("https://chat.example/elsewhere"))
        browser.selectTab(tab)
        assertEquals(tab, browser.showTabForSite("https://chat.example/elsewhere"))
        // A panel that is on another site by now is still where that site belongs
        session("chat").simulatePageLoad("https://login.example/", "Signed out")
        browser.closeTab(tab)
        assertEquals("chat", browser.showTabForSite("https://chat.example/elsewhere"))
    }

    @Test
    fun theMediaControls_showThePanelThatPlays() {
        open(music)
        session("music").simulateMedia(TabMedia(playing = true))
        panels.hide()
        browser.performMedia("music", MediaCommand.Mute(true))
        assertEquals(1, session("music").mediaCommands.size)
        assertEquals("music", browser.showTab("music"))
        assertEquals("music", state.panels.shownId)
        panels.remove("music")
        assertTrue(browser.tabMedia.value.isEmpty() && state.tabSounds.isEmpty())
        assertNull(browser.showTab("music"))
    }

    @Test
    fun aVideoOfItsInASmallWindow_goesOnAlone() {
        open(chat)
        browser.setPictureInPicture("chat")
        assertTrue(session("chat").visibleState)
        assertFalse(session("one").visibleState)
        assertTrue(browser.isPageOnScreen("chat") && !browser.isPageOnScreen("one"))
    }

    @Test
    fun whatItsPageAsksFor_isAskedInThePanel() {
        open(chat)
        val microphone = setOf(SitePermissionKind.MICROPHONE)
        val ask = engine.simulatePermissionRequest("chat", "https://chat.example", microphone)
        assertEquals("chat", browser.permissionRequests.value.single().tabId)
        browser.answerPermission(ask.id, PermissionAnswer.ALLOW_ONCE)
        assertEquals(PermissionAnswer.ALLOW_ONCE, ask.answer)
        assertEquals(PermissionAnswer.ALLOW_ONCE, engine.simulatePermissionRequest("chat", "https://chat.example", microphone).answer)

        val waiting = engine.simulatePermissionRequest("chat", "https://chat.example", setOf(SitePermissionKind.CAMERA))
        panels.remove("chat")
        assertEquals(PermissionAnswer.DISMISS, waiting.answer)
        assertTrue(browser.permissionRequests.value.isEmpty())
    }

    @Test
    fun anExtension_cantCloseOrChooseAPanelAsATab() {
        open(chat)
        assertFalse("It isn't told of a tab that isn't one", session("chat").focusedForExtensionsState)
        assertTrue(session("one").focusedForExtensionsState)
        browser.closeTab("chat")
        browser.selectTab("chat")
        browser.selectTab("music")
        assertEquals("chat", state.panels.shownId)
        assertFalse(session("chat").isClosed)
        assertEquals("one", state.activeTabId)
    }

    @Test
    fun theSamePanels_areInEveryWorkspace() {
        open(chat)
        browser.createWorkspace("Work", "work")
        assertEquals("chat", state.panels.shownId)
        assertTrue(session("chat").visibleState)
        assertEquals(listOf(chat, music), state.panels.all)
        assertTrue(state.tabsOf().none { it.id == "chat" })
    }

    @Test
    fun aNewerWindow_hasThePanels_andTheOlderOneSavesNoMore() {
        open(chat)
        browser.handOver()
        val newer = BrowserViewModel(FakeBrowserEngine(), tabs, webPanelStore = store)
        newer.webPanels.remove("music")
        panels.setDesktopMode("chat", true)
        assertEquals(listOf(chat), store.saved)
    }

    /**
     * Each thing a page can tell the browser, told by a page in a panel. A new one fails here until
     * someone has said what it does in a panel.
     */
    @Test
    fun everythingAPageTells_isKnownToWorkInAPanel() {
        val before = state.tabs
        val told = mutableSetOf<String>()
        fun tell(name: String, event: SessionEventListener.() -> Unit) {
            panels.show("chat")
            session("chat").listener.event()
            told += name
        }
        tell("onSessionUpdated") { onSessionUpdated("chat", SessionNavigationUpdate(url = "https://chat.example/a", title = "A", isSecure = true, crashed = true)) }
        assertEquals("https://chat.example/a", state.panels.shownPage?.url)
        assertTrue(state.panels.shownPage!!.isSecure && state.panels.shownPage!!.crashed)
        tell("onPromptRequested") { onPromptRequested(PagePrompt.Alert("q", "chat", null, "Hello", onDismiss = {})) }
        assertEquals("q", state.visiblePrompt?.id)
        tell("onPromptDismissed") { onPromptDismissed("q") }
        assertNull(state.visiblePrompt)
        tell("onMediaChanged") { onMediaChanged("chat", TabMedia(playing = true)) }
        assertEquals(TabSound.PLAYING, state.tabSounds["chat"])
        tell("onReaderChanged") { onReaderChanged("chat", ReaderState.AVAILABLE) }
        assertEquals(ReaderState.AVAILABLE, state.panels.shownPage?.reader)
        tell("onSiteIconsDeclared") { onSiteIconsDeclared("chat", "https://chat.example/", listOf(DeclaredSiteIcon("https://chat.example/icon.png"))) }
        assertTrue("https://chat.example" in browser.declaredSiteIcons.value)
        tell("onZoomRequested") { onZoomRequested("chat", ZoomChange.LARGER) }
        assertTrue(engine.pageZoom!!.second.keys.single().startsWith("chat"))
        val pdf = File.createTempFile("page", ".pdf")
        tell("onPrintReady") { onPrintReady("chat", pdf.path, "Chat") }
        assertEquals("chat", browser.printPreview.value?.tabId)
        browser.dismissPrintPreview()
        tell("onFullScreenChanged") { onFullScreenChanged("chat", true) }
        assertEquals("chat", state.fullscreenTabId)
        session("chat").simulateFullScreen(false)
        tell("onCloseRequested") { onCloseRequested("chat") }
        assertEquals("chat", state.panels.shownId)
        var window: String? = "not answered"
        tell("onLinkClicked") { onLinkClicked("chat", ClickedLink("https://a.example/") { window = it }) }
        assertNull("The page has its click back", window)

        // Told in full by a test of its own above, or not about a page
        told += setOf("onNewTabRequested", "onOpenLinkRequested", "leavesByLink", "onContextMenuRequested")
        told += setOf("onRecordingChanged", "onCaptureDevicesChanged", "onPermissionRequested", "onPermissionRequestWithdrawn")
        told += setOf("onSitePermissionsChanged")
        // By its id alone, wherever it is
        told += "onDownloadRequested"
        // Panels have neither the reader nor developer tools
        told += setOf("onReaderFailed", "onDevToolsAttention")

        assertEquals(before, state.tabs)
        // Kotlin adds some of its own for the defaults
        val all = SessionEventListener::class.java.methods.map { it.name }.filterNot { '$' in it }.toSet()
        assertEquals("Does it work in a panel?", emptySet<String>(), all - told)
        assertEquals("No such event any more", emptySet<String>(), told - all)
    }

    /** Whatever happens in whatever order: no panel is ever a tab, and none is lost or saved by accident. */
    @Test
    fun noPanelIsEverAmongTheTabs_norATabAmongThePanels() {
        repeat(60) { seed ->
            val random = Random(seed)
            val engine = FakeBrowserEngine()
            val tabs = FakeBrowserStateRepository(PersistedBrowserState(tabs = listOf(BrowserTab("one", "https://one.example/"))))
            val store = FakeWebPanelStore(chat, music)
            var id = 0
            val browser = BrowserViewModel(engine, tabs, idGenerator = { "tab-${++id}" }, webPanelStore = store)
            val steps = mutableListOf<String>()
            fun <T> List<T>.any() = if (isEmpty()) null else this[random.nextInt(size)]
            repeat(80) {
                val state = browser.uiState.value
                val panel = state.panels.all.any()?.id
                val tab = state.tabs.any()!!.id
                val live = engine.sessions.values.filterNot { it.isClosed }.any()
                val step = random.nextInt(27)
                steps += "$step"
                when (step) {
                    0 -> browser.openNewTab("https://t${random.nextInt(5)}.example/")
                    1 -> browser.closeTab(tab)
                    2 -> browser.selectTab(tab)
                    3 -> panel?.let(browser.webPanels::show)
                    4 -> browser.webPanels.hide()
                    5 -> browser.webPanels.toggleLast()
                    6 -> browser.webPanels.addPageOf(tab)
                    7 -> if (random.nextInt(3) == 0) panel?.let(browser.webPanels::remove)
                    8 -> browser.webPanels.undoRemoval()
                    9 -> live?.simulateNewTab("https://p${random.nextInt(5)}.example/")
                    10 -> live?.simulateOpenLink("https://l${random.nextInt(5)}.example/", inForeground = random.nextBoolean())
                    11 -> live?.simulateCloseRequest()
                    12 -> live?.simulatePageLoad("https://${live.tabId}.example/${random.nextInt(9)}", "Title")
                    13 -> live?.simulateFullScreen(random.nextBoolean())
                    14 -> live?.simulateMedia(TabMedia(playing = random.nextBoolean()))
                    15 -> browser.webPanels.isOverPages = random.nextBoolean()
                    16 -> browser.goBack(if (random.nextBoolean()) WebPanels.PANE else state.activePaneIndex, pageFirst = random.nextBoolean())
                    17 -> panel?.let { browser.openBeside("https://b.example/", it) }
                    18 -> browser.createWorkspace("W", "work")
                    19 -> browser.goToWorkspace(state.workspaces.any()!!.id)
                    20 -> browser.createTabGroup(tab, "G", "teal")
                    21 -> browser.reopenClosedTab()
                    22 -> panel?.let { if (random.nextBoolean()) browser.webPanels.openAsTab(it) else browser.webPanels.goToStart(it) }
                    23 -> panel?.let { browser.closeTab(it); browser.selectTab(it); browser.showTab(it) }
                    24 -> browser.showTabForSite("https://${panel ?: tab}.example/")
                    25 -> browser.openNewTab("https://secret.example/", isPrivate = true)
                    26 -> browser.focusPane(random.nextInt(state.paneCount))
                }
                val now = browser.uiState.value
                val why = "seed $seed after ${steps.joinToString()}"
                val panelIds = now.panels.all.map { it.id }.toSet()
                val tabIds = now.tabs.map { it.id }
                assertTrue(why, tabIds.none { it in panelIds || it.startsWith("panel-") || it == "chat" || it == "music" })
                assertTrue(why, now.paneTabIds.all { it in tabIds })
                assertTrue(why, now.panels.pages.keys.all { it in panelIds } && now.panels.pages.all { (key, page) -> key == page.id })
                assertTrue(why, now.panels.shownId == null || now.panels.shownId in now.panels.pages)
                assertTrue(why, now.panels.all.size <= WebPanels.MAX_PANELS && now.panels.all.none { "secret" in it.address })
                assertEquals(why, now.panels.all, store.saved)
                assertTrue(why, now.fullscreenTabId == null || now.fullscreenTabId == now.activePageId)
                val saved = tabs.storedState
                assertTrue(why, (saved.tabs.map { it.id } + saved.layout?.tabIds.orEmpty() + saved.paneTabIds).none { it in panelIds })
                assertTrue(why, browser.closedTabs.value.none { it.id in panelIds })
                assertTrue(why, browser.history.value.none { "://chat." in it.url || "://music." in it.url || "://panel-" in it.url })
                // Whatever is on screen runs, and only that, apart from what plays
                engine.sessions.values.filterNot { it.isClosed }.forEach {
                    assertEquals(why, browser.isPageOnScreen(it.tabId), it.visibleState)
                    assertNotNull(why, now.page(it.tabId))
                }
            }
        }
    }
}
