package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.data.BrowsingHistoryStore
import com.rembrowser.rembrowse.data.DeclaredSiteIconStore
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.DeclaredSiteIcon
import com.rembrowser.rembrowse.model.HistoryEntry
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.model.PageMenuAction
import com.rembrowser.rembrowse.model.ZoomChange
import com.rembrowser.rembrowse.model.hasPrivateTabs
import com.rembrowser.rembrowse.model.showsPrivateTab
import com.rembrowser.rembrowse.model.zoomOf
import com.rembrowser.rembrowse.sync.asSyncedPages
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Private tabs leave nothing behind, and what they open stays private. */
class PrivateTabsTest {

    private var savedHistory: List<HistoryEntry> = emptyList()
    private var savedIcons: Map<String, List<DeclaredSiteIcon>> = emptyMap()
    private val engine = FakeBrowserEngine()
    private val repository = FakeBrowserStateRepository()
    private var ids = 0
    private val viewModel = browser()

    private fun browser(engine: FakeBrowserEngine = this.engine) = BrowserViewModel(
        engine = engine,
        repository = repository,
        idGenerator = { "tab-${++ids}" },
        historyStore = object : BrowsingHistoryStore {
            override fun load() = savedHistory
            override fun save(entries: List<HistoryEntry>) { savedHistory = entries }
        },
        declaredIconStore = object : DeclaredSiteIconStore {
            override fun load() = savedIcons
            override fun save(icons: Map<String, List<DeclaredSiteIcon>>) { savedIcons = icons }
        }
    )

    private val state get() = viewModel.uiState.value
    private fun tab(id: String): BrowserTab = state.tabs.first { it.id == id }
    private fun session(id: String) = engine.sessions.getValue(id)

    /** A private tab in front with a page of its own. */
    private fun openPrivatePage(url: String = SECRET): String {
        val id = viewModel.openNewTab(url, isPrivate = true)
        session(id).simulatePageLoad(url, "Secret page")
        return id
    }

    @Test
    fun aPrivateTab_hasAPrivateSession_andOthersDoNot() {
        val id = openPrivatePage()
        assertTrue(tab(id).isPrivate)
        assertTrue(session(id).isPrivate)
        assertFalse(session(viewModel.openNewTab("https://open.example/")).isPrivate)
    }

    @Test
    fun nothingOfAPrivateTab_isSaved() {
        viewModel.openNewTab("https://open.example/")
        val id = openPrivatePage()
        session(id).simulatePageLoad("https://secret.example/two", "Secret two")
        viewModel.closeTab(id)

        assertFalse(repository.storedState.toString().contains("secret", ignoreCase = true))
        assertFalse(savedHistory.toString().contains("secret", ignoreCase = true))
        assertFalse(viewModel.history.value.toString().contains("secret", ignoreCase = true))
        assertTrue(viewModel.closedTabs.value.isEmpty())
    }

    @Test
    fun theSavedState_neverHoldsAPrivateTabWhileItIsOpen() {
        val states = mutableListOf<String>()
        viewModel.openNewTab("https://open.example/")
        val id = openPrivatePage()
        states += repository.storedState.toString()
        session(id).simulatePageLoad("https://secret.example/two", "Secret two")
        viewModel.toggleDesktopMode()
        states += repository.storedState.toString()

        states.forEach { assertFalse(it, it.contains("secret", ignoreCase = true)) }
    }

    @Test
    fun siteIconsAPrivatePageNames_areNotKept() {
        val id = openPrivatePage()
        val icons = listOf(DeclaredSiteIcon("https://secret.example/icon.png"))
        session(id).listener.onSiteIconsDeclared(id, SECRET, icons)
        assertTrue(viewModel.declaredSiteIcons.value.isEmpty())
        assertTrue(savedIcons.isEmpty())
    }

    @Test
    fun otherDevices_seeNoPrivateTab() {
        openPrivatePage()
        assertNull(state.pageToContinue)
        assertTrue(state.tabs.asSyncedPages().isEmpty())

        val open = viewModel.openNewTab("https://open.example/")
        session(open).simulatePageLoad("https://open.example/", "Open")
        assertEquals("https://open.example/", state.pageToContinue)
        assertEquals(listOf("https://open.example/"), state.tabs.asSyncedPages().map { it.url })
    }

    @Test
    fun aPageAPrivatePageOpens_isPrivate() {
        val id = openPrivatePage()
        session(id).simulateNewTab("https://popup.example/")
        val popup = state.tabs.first { it.url == "https://popup.example/" }
        assertTrue(popup.isPrivate)
        assertTrue(session(popup.id).isPrivate)

        viewModel.selectTab(id)
        session(id).simulateOpenLink("https://link.example/")
        assertTrue(state.tabs.first { it.url == "https://link.example/" }.isPrivate)
    }

    @Test
    fun aLinkFromAnyTab_canOpenInAPrivateTab() {
        val open = viewModel.openNewTab("https://open.example/")
        session(open).simulatePageLoad("https://open.example/", "Open")
        session(open).simulateContextMenu(linkUrl = SECRET)
        viewModel.onPageMenuAction(PageMenuAction.OPEN_LINK_IN_PRIVATE_TAB)

        assertTrue(state.tabs.first { it.url == SECRET }.isPrivate)
        assertEquals("it stays in the background", open, state.activeTabId)
    }

    @Test
    fun homeAndBookmarks_fromAPrivateTab_stayPrivate_andLeaveOtherTabsAlone() {
        val open = viewModel.openNewTab("https://saved.example/")
        session(open).simulatePageLoad("https://saved.example/", "Saved")
        val id = openPrivatePage()

        viewModel.openBookmark("https://saved.example/")
        assertNotEquals(open, state.activeTabId)
        assertTrue(state.activeTab!!.isPrivate)

        viewModel.selectTab(id)
        viewModel.goHome(inNewTab = true)
        assertTrue(state.tabs.filter { it.isNewTabPage && it.id != "tab-1" }.all { it.isPrivate })

        viewModel.selectTab(open)
        viewModel.openBookmark("https://secret.example/")
        assertFalse(state.activeTab!!.isPrivate)
    }

    @Test
    fun aPrivateTab_doesNotComeOnScreenByItself_whileThereIsAnother() {
        val first = state.activeTabId!!
        viewModel.navigatePane(0, "https://one.example/")
        val secret = viewModel.openTabInBackground(SECRET, null, isPrivate = true)
        val two = viewModel.openTabInBackground("https://two.example/", null)
        assertEquals(listOf(first, secret, two), state.tabs.map { it.id })

        viewModel.setLayoutMode(LayoutMode.SPLIT_1X2)
        assertEquals("Nor beside the one in front", listOf(first, two), state.paneTabIds)
        viewModel.setLayoutMode(LayoutMode.SINGLE_1X1)
        viewModel.closeTab(first)
        assertEquals("Though the private one is nearer", two, state.activeTabId)
        viewModel.closeTab(two)
        assertEquals("With no other left", secret, state.activeTabId)
    }

    @Test
    fun aSiteNotification_neverShowsAPrivateTab() {
        val id = openPrivatePage()
        val shown = viewModel.showTabForSite(SECRET)
        assertNotEquals(id, shown)
        assertFalse(tab(shown!!).isPrivate)
    }

    @Test
    fun settingsAndTerminals_openedFromAPrivateStartPage_getTabsOfTheirOwn() {
        val id = viewModel.openNewTab(isPrivate = true)
        viewModel.openSettings()
        assertFalse(state.activeTab!!.isPrivate)
        assertTrue(tab(id).isNewTabPage)
        assertTrue(tab(id).isPrivate)
    }

    @Test
    fun afterARestart_aPrivateTabsPane_hasAnotherTab() {
        val first = state.activeTabId!!
        viewModel.navigatePane(0, "https://one.example/")
        val two = viewModel.openTabInBackground("https://two.example/", null)
        val three = viewModel.openTabInBackground("https://three.example/", null)
        viewModel.setLayoutMode(LayoutMode.SPLIT_1X2)
        viewModel.focusPane(1)
        val secret = openPrivatePage()
        assertEquals(listOf(first, secret), state.paneTabIds)
        val nearest = if (state.tabs.indexOfFirst { it.id == secret } < state.tabs.indexOfFirst { it.id == two }) two else three

        val next = browser(FakeBrowserEngine()).uiState.value
        assertEquals(LayoutMode.SPLIT_1X2, next.layoutMode)
        assertEquals(first, next.paneTabIds[0])
        assertTrue(next.paneTabIds[1] in setOf(nearest, two, three))
        assertEquals(setOf(first, two, three), next.tabs.map { it.id }.toSet())
    }

    @Test
    fun afterARestart_withOnlyPrivateTabs_everyPaneHasAStartPage() {
        val first = state.activeTabId!!
        openPrivatePage()
        viewModel.closeTab(first)
        viewModel.setLayoutMode(LayoutMode.SPLIT_1X2)
        viewModel.focusPane(1)
        val filler = state.activeTab!!
        openPrivatePage("https://secret.example/b")
        viewModel.closeTab(filler.id)
        assertTrue(state.tabs.all { it.isPrivate })

        val next = browser(FakeBrowserEngine()).uiState.value
        assertEquals(LayoutMode.SPLIT_1X2, next.layoutMode)
        assertEquals(2, next.tabs.size)
        assertTrue(next.tabs.all { it.isNewTabPage && !it.isPrivate })
    }

    @Test
    fun theLastPrivateTabClosing_closesItsSession_andIsReportedOnce() {
        var told = 0
        viewModel.onPrivateTabsClosed = { told++ }
        val one = openPrivatePage()
        val two = openPrivatePage("https://secret.example/b")
        val sessions = listOf(session(one), session(two))
        assertTrue(state.showsPrivateTab)

        viewModel.closeTab(one)
        assertEquals(0, told)
        viewModel.closeTab(two)
        assertEquals(1, told)
        assertTrue(sessions.all { it.isClosed })
        assertFalse(state.hasPrivateTabs)
        assertFalse(state.showsPrivateTab)
        assertTrue("no private session is left behind", engine.sessions.values.none { it.isPrivate })
    }

    @Test
    fun aZoomSetInAPrivateTab_countsThereOnly_isNeverSaved_andGoesWithTheLastOne() {
        val open = viewModel.openNewTab("https://secret.example/open")
        session(open).simulatePageLoad("https://secret.example/open", "Open")
        val first = openPrivatePage()
        val second = openPrivatePage()
        viewModel.zoomPage(ZoomChange.LARGER, second)

        assertEquals(110, state.zoomOf(SECRET, isPrivate = true))
        assertEquals("The same site in an ordinary tab", 100, state.zoomOf(SECRET))
        assertEquals(mapOf("secret.example" to 110), engine.privateZoom)
        assertTrue(engine.pageZoom!!.second.isEmpty())
        assertTrue(repository.storedState.settings.siteZoom.isEmpty())

        viewModel.closeTab(second)
        assertEquals("Another private tab is open", 110, state.zoomOf(SECRET, isPrivate = true))
        viewModel.closeTab(first)
        assertEquals(100, state.zoomOf(SECRET, isPrivate = true))
        assertTrue(engine.privateZoom.isEmpty())
        assertTrue(repository.storedState.settings.siteZoom.isEmpty())
    }

    @Test
    fun aBookmarkMadeInAPrivateTab_isKept() {
        openPrivatePage()
        viewModel.toggleBookmarkForActiveTab()
        assertEquals(listOf(SECRET), repository.storedState.bookmarks.map { it.url })
    }

    @Test
    fun aPrivateTabOutOfSight_stillCountsAsOpen_andOneInAnyPaneAsShown() {
        val first = state.activeTabId!!
        val id = openPrivatePage()
        viewModel.selectTab(first)
        assertTrue("the rail and the switcher still list it", state.hasPrivateTabs)
        assertFalse(state.showsPrivateTab)

        viewModel.setLayoutMode(LayoutMode.SPLIT_1X2)
        viewModel.focusPane(1)
        viewModel.selectTab(id)
        viewModel.focusPane(0)
        assertFalse(state.activeTab!!.isPrivate)
        assertTrue("beside the tab in front", state.showsPrivateTab)
    }

    @Test
    fun aPrivatePagesPrintFile_isDeletedWhenThePrintScreenCloses() {
        val id = openPrivatePage()
        val pdf = java.io.File.createTempFile("private", ".pdf")
        fun print() {
            pdf.writeText("%PDF")
            session(id).listener.onPrintReady(id, pdf.path, "Secret", requestedByPage = false)
            assertTrue(viewModel.printPreview.value!!.isPrivate)
        }
        print()
        viewModel.dismissPrintPreview()
        assertFalse("cancelled", pdf.exists())

        print()
        viewModel.downloadHandler = { it.body.close() }
        assertTrue(viewModel.savePrintPreviewAsPdf("Secret"))
        assertFalse("saved", pdf.exists())
    }

    private companion object {
        const val SECRET = "https://secret.example/"
    }
}
