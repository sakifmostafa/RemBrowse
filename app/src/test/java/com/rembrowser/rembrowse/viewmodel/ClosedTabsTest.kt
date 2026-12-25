package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.data.ClosedTabStore
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.ClosedTab
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.model.MAX_CLOSED_TABS
import com.rembrowser.rembrowse.model.TerminalTarget
import com.rembrowser.rembrowse.model.canBeReopened
import com.rembrowser.rembrowse.model.holdsPage
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Reopening closed tabs: which are remembered, where they come back, and when they are forgotten. */
class ClosedTabsTest {

    private class MemoryClosedTabs : ClosedTabStore {
        var saved: List<ClosedTab> = emptyList()
        override fun load() = saved
        override fun save(tabs: List<ClosedTab>) { saved = tabs }
    }

    private val engine = FakeBrowserEngine()
    private val repository = FakeBrowserStateRepository()
    private val store = MemoryClosedTabs()
    private var ids = 0
    private val viewModel = browser()

    private fun browser(engine: FakeBrowserEngine = this.engine) = BrowserViewModel(
        engine = engine,
        repository = repository,
        idGenerator = { "tab-${++ids}" },
        closedTabStore = store
    )

    private val state get() = viewModel.uiState.value
    private fun urls() = state.tabs.map { it.url }

    /** Tabs a, b, c... in that order, the last in front; the start page is gone. */
    private fun openPages(vararg names: String) {
        viewModel.navigatePane(0, page(names.first()))
        names.drop(1).forEach { viewModel.openNewTab(page(it)) }
    }

    private fun page(name: String) = "https://$name.example/"
    private fun idOf(name: String) = state.tabs.first { it.url == page(name) }.id

    @Test
    fun aClosedTab_comesBackAtItsOldPlace_inFront() {
        openPages("a", "b", "c")
        engine.sessions.getValue(idOf("b")).simulatePageLoad(page("b"), "Page b")
        viewModel.closeTab(idOf("b"))
        assertEquals(listOf(page("a"), page("c")), urls())

        val reopened = viewModel.reopenClosedTab()

        assertEquals(listOf(page("a"), page("b"), page("c")), urls())
        assertEquals(reopened, state.activeTabId)
        assertEquals("Page b", state.activeTab!!.title)
        assertEquals(listOf(page("b")), engine.sessions.getValue(reopened!!).loadedUrls)
        assertTrue(viewModel.closedTabs.value.isEmpty())
    }

    @Test
    fun closingOthers_isUndoneOneByOne() {
        openPages("a", "b", "c", "d")
        viewModel.closeOtherTabs(idOf("d"))
        assertEquals(listOf(page("d")), urls())

        viewModel.reopenClosedTab()
        assertEquals(listOf(page("c"), page("d")), urls())
        viewModel.reopenClosedTab()
        viewModel.reopenClosedTab()
        assertEquals(listOf("a", "b", "c", "d").map(::page), urls())
        assertNull(viewModel.reopenClosedTab())
        assertEquals(4, state.tabs.size)
    }

    /** RemBrowse ended when a closing was half written: the tab is among the closed ones, and saved as open still. */
    @Test
    fun aTabOpenAtTheStart_isNotOfferedAsClosed_norListedTwiceOnceItCloses() {
        openPages("a", "b", "c")
        viewModel.closeTab(idOf("c"))
        val withB = repository.storedState
        viewModel.closeTab(idOf("b"))
        repository.storedState = withB

        val next = browser(FakeBrowserEngine())
        assertEquals(listOf(page("a"), page("b")), next.uiState.value.tabs.map { it.url })
        assertEquals(listOf(page("c")), next.closedTabs.value.map { it.url })
        next.closeTab(next.uiState.value.tabs.first { it.url == page("b") }.id)
        assertEquals(listOf(page("b"), page("c")), next.closedTabs.value.map { it.url })
    }

    @Test
    fun theOnlyTab_reopened_replacesTheStartPageLeftInItsPlace() {
        openPages("a")
        viewModel.closeTab(idOf("a"))
        assertTrue(state.activeTab!!.isNewTabPage)
        viewModel.reopenClosedTab()
        assertEquals(listOf(page("a")), urls())
        assertEquals(1, engine.sessions.size)
    }

    @Test
    fun inASplit_itOpensInTheFocusedPane_andTheOtherPaneStays() {
        openPages("a", "b", "c")
        viewModel.setLayoutMode(LayoutMode.SPLIT_1X2)
        val before = state.paneTabIds
        val background = state.tabs.first { it.id !in before }
        viewModel.closeTab(background.id)
        val focused = state.activePaneIndex

        val reopened = viewModel.reopenClosedTab()

        assertEquals(LayoutMode.SPLIT_1X2, state.layoutMode)
        assertEquals(reopened, state.paneTabIds[focused])
        assertEquals(before[1 - focused], state.paneTabIds[1 - focused])
    }

    @Test
    fun startPagesSettingsPrivateTabsAndNewTerminals_areNotRemembered() {
        openPages("a")
        viewModel.closeTab(viewModel.openNewTab())
        viewModel.closeTab(viewModel.openNewTab("rem://settings"))
        viewModel.closeTab(viewModel.openNewTab("rem://terminal"))
        viewModel.closeTab(viewModel.openNewTab(page("secret"), isPrivate = true))
        viewModel.closeTab(viewModel.openNewTab("data:text/html,hello"))
        assertTrue(viewModel.closedTabs.value.isEmpty())
    }

    /** What a workspace is deleted without a question for, and what brings one back. */
    @Test
    fun whatATabHolds_andWhetherItCanComeBack() {
        fun check(url: String, holdsPage: Boolean, canBeReopened: Boolean) {
            val tab = BrowserTab("a", url = url)
            assertEquals(url, holdsPage, tab.holdsPage)
            assertEquals(url, canBeReopened, tab.canBeReopened)
            assertEquals("Private: $url", holdsPage, tab.copy(isPrivate = true).holdsPage)
            assertFalse("Private: $url", tab.copy(isPrivate = true).canBeReopened)
        }
        check(page("a"), holdsPage = true, canBeReopened = true)
        check("moz-extension://0c8/options.html", holdsPage = true, canBeReopened = true)
        check("rem://terminal/host/home", holdsPage = true, canBeReopened = true)
        check("rem://terminal/ssh/me@home.example", holdsPage = true, canBeReopened = true)
        check("data:text/html,hello", holdsPage = true, canBeReopened = false)
        check("blob:https://a.example/1", holdsPage = true, canBeReopened = false)
        listOf(BrowserTab.NEW_TAB_URL, BrowserTab.SETTINGS_URL, "rem://terminal", "rem://terminal/host/", "").forEach {
            check(it, holdsPage = false, canBeReopened = false)
        }
    }

    @Test
    fun aPopupThatClosesItself_isNotRemembered() {
        openPages("a")
        engine.sessions.getValue(idOf("a")).simulateNewTab(page("signin"))
        engine.sessions.getValue(idOf("signin")).simulateCloseRequest()
        assertEquals(listOf(page("a")), urls())
        assertTrue(viewModel.closedTabs.value.isEmpty())
    }

    @Test
    fun aTerminalOnAHost_comesBack_andIsToldToConnect() {
        openPages("a")
        val target = TerminalTarget.SavedHost("host-1")
        viewModel.closeTab(viewModel.openTerminal(target))
        var connected: Pair<String, TerminalTarget>? = null
        viewModel.onTerminalReopened = { id, to -> connected = id to to }

        val reopened = viewModel.reopenClosedTab()!!

        assertTrue(state.activeTab!!.isTerminal)
        assertEquals(reopened to target, connected)
        assertFalse("the app draws it: no engine session", reopened in engine.sessions)
    }

    @Test
    fun onlyTheLastOnes_areKept() {
        openPages("a")
        repeat(MAX_CLOSED_TABS + 3) { viewModel.closeTab(viewModel.openNewTab(page("n$it"))) }
        assertEquals(MAX_CLOSED_TABS, viewModel.closedTabs.value.size)
        assertEquals(page("n${MAX_CLOSED_TABS + 2}"), viewModel.closedTabs.value.first().url)
    }

    @Test
    fun oneFurtherDownTheList_canBeReopened() {
        openPages("a", "b", "c")
        val b = idOf("b")
        viewModel.closeTab(b)
        viewModel.closeTab(idOf("c"))
        viewModel.reopenClosedTab(b)
        assertEquals(listOf(page("a"), page("b")), urls())
        assertEquals(listOf(page("c")), viewModel.closedTabs.value.map { it.url })
        assertNull("already open again", viewModel.reopenClosedTab(b))
        viewModel.reopenClosedTab()
        assertEquals("behind the one back before it", listOf(page("a"), page("b"), page("c")), urls())
    }

    @Test
    fun theyOutliveARestart_untilTheHistoryIsCleared() {
        openPages("a", "b")
        viewModel.closeTab(idOf("b"))
        val next = browser(FakeBrowserEngine())
        assertEquals(listOf(page("b")), next.closedTabs.value.map { it.url })

        next.clearHistory()
        assertTrue(next.closedTabs.value.isEmpty())
        assertTrue(store.saved.isEmpty())
    }

    @Test
    fun removingAPageFromTheHistory_removesItHereToo() {
        openPages("a", "b", "c")
        viewModel.closeTab(idOf("b"))
        viewModel.closeTab(idOf("c"))
        viewModel.removeHistoryEntry(page("b"))
        assertEquals(listOf(page("c")), store.saved.map { it.url })
    }

    @Test
    fun withHistoryOff_theyAreKeptInMemoryOnly() {
        viewModel.setKeepHistory(false)
        openPages("a", "b", "c")
        viewModel.closeTab(idOf("b"))
        assertEquals(1, viewModel.closedTabs.value.size)
        assertTrue(store.saved.isEmpty())

        // Nor does turning it back on write down what was closed meanwhile
        viewModel.setKeepHistory(true)
        viewModel.closeTab(idOf("c"))
        assertEquals(listOf(page("c")), store.saved.map { it.url })
        assertEquals(2, viewModel.closedTabs.value.size)
    }

    @Test
    fun withHistoryOff_whatWasSavedBefore_isGoneAtTheNextStart() {
        openPages("a", "b")
        viewModel.closeTab(idOf("b"))
        viewModel.setKeepHistory(false)
        assertTrue(browser(FakeBrowserEngine()).closedTabs.value.isEmpty())
        assertTrue(store.saved.isEmpty())
    }

    @Test
    fun aTabThatOnlySecureConnectionsStopped_comesBackWithItsHttpAddress() {
        openPages("a", "b")
        engine.upgradedTabs += idOf("b")
        viewModel.closeTab(idOf("b"))
        val reopened = viewModel.reopenClosedTab()!!
        assertEquals(listOf("http://b.example/"), engine.sessions.getValue(reopened).loadedUrls)
    }
}
