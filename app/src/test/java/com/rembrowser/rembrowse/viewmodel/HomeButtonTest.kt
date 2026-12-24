package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.HomePage
import com.rembrowser.rembrowse.model.LayoutMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** The Home button and Alt+Home ([BrowserViewModel.goHome]), and the settings behind them. */
class HomeButtonTest {

    private lateinit var engine: FakeBrowserEngine
    private lateinit var repository: FakeBrowserStateRepository
    private lateinit var viewModel: BrowserViewModel
    private var idCounter = 0

    @Before
    fun setUp() {
        idCounter = 0
        engine = FakeBrowserEngine()
        repository = FakeBrowserStateRepository()
        viewModel = BrowserViewModel(
            engine = engine,
            repository = repository,
            idGenerator = { "tab-${++idCounter}" }
        )
    }

    /** The first tab on [url], as if typed into the address bar and loaded. */
    private fun onAPage(url: String = "https://example.org/article"): String {
        val tabId = viewModel.uiState.value.activeTabId!!
        viewModel.navigatePane(0, url)
        engine.sessions.getValue(tabId).simulatePageLoad(url, "Article", canGoBack = false)
        return tabId
    }

    @Test
    fun settings_showTheButtonAndGoToTheStartPageByDefault() {
        val settings = viewModel.uiState.value.settings
        assertTrue(settings.showHomeButton)
        assertEquals(HomePage.START_PAGE, settings.homePage)
        assertEquals(BrowserTab.NEW_TAB_URL, settings.homePageUrl)
    }

    @Test
    fun goHome_toTheStartPage_showsItInTheSameTab_andBackReturns() {
        val tabId = onAPage()
        val session = engine.sessions.getValue(tabId)

        viewModel.goHome()

        val state = viewModel.uiState.value
        val tab = state.activeTab!!
        assertEquals(tabId, tab.id)
        assertTrue("The start page shows", tab.isNewTabPage)
        assertEquals("", state.addressBarInput)
        assertEquals(1, state.tabs.size)
        // A load in the tab's own session, so the article stays in its history
        assertSame(session, engine.sessions.getValue(tabId))
        assertFalse(session.isClosed)
        assertEquals(BrowserTab.NEW_TAB_URL, session.loadedUrls.last())

        // GeckoView (Firefox 151 and later, bug 1706538) keeps a non-initial about:blank in the
        // tab's history, so it reports the start page as a page that can go back. The fake
        // engine assumes nothing: the report is made here.
        session.simulateHistoryMove(BrowserTab.NEW_TAB_URL, canGoBack = true, canGoForward = false)
        assertTrue(viewModel.uiState.value.activeTab!!.isNewTabPage)
        assertTrue(viewModel.uiState.value.canNavigateBack(viewModel.uiState.value.activeTab))

        viewModel.goBack()
        assertEquals(1, session.goBackCount)
        session.simulateHistoryMove("https://example.org/article", canGoBack = false, canGoForward = true)
        val back = viewModel.uiState.value
        assertFalse(back.activeTab!!.isNewTabPage)
        assertEquals("https://example.org/article", back.addressBarInput)
    }

    @Test
    fun goHome_onTheStartPage_doesNothing() {
        val tabId = viewModel.uiState.value.activeTabId!!
        val loads = engine.sessions.getValue(tabId).loadedUrls.size

        viewModel.goHome()

        assertEquals(loads, engine.sessions.getValue(tabId).loadedUrls.size)
        assertTrue(viewModel.uiState.value.activeTab!!.isNewTabPage)
    }

    @Test
    fun goHome_beforeTheTabsFirstPageCame_showsTheStartPage() {
        viewModel.openNewTab("https://slow.example/")
        val session = engine.sessions.getValue(viewModel.uiState.value.activeTabId!!)
        session.holdLoads = true
        session.simulatePageStart("https://slow.example/")

        viewModel.goHome()
        assertEquals(BrowserTab.NEW_TAB_URL, session.loadedUrls.last())
        // The engine reports no address for it: the tab has shown nothing else yet
        session.simulatePageStart(BrowserTab.NEW_TAB_URL)
        session.simulateStillThere(BrowserTab.NEW_TAB_URL)

        val state = viewModel.uiState.value
        assertTrue(state.activeTab!!.isNewTabPage)
        assertFalse(state.activeTab!!.isLoading)
        assertEquals("", state.addressBarInput)
        assertEquals(BrowserTab.NEW_TAB_URL, repository.storedState.tabs.last().url)
    }

    @Test
    fun backFromTheStartPage_showsThatAPageIsLoading_andCanBeStopped() {
        val session = engine.sessions.getValue(onAPage())
        viewModel.goHome()
        session.simulateHistoryMove(BrowserTab.NEW_TAB_URL, canGoBack = true, canGoForward = false)
        val reloads = session.reloadCount
        viewModel.reloadOrStop()
        assertEquals("The start page has nothing to reload", reloads, session.reloadCount)
        assertEquals(0, session.stopCount)

        viewModel.goBack()
        session.simulatePageStart("https://example.org/article")
        val loading = viewModel.uiState.value.activeTab!!
        assertTrue("Until the page is there", loading.isNewTabPage)
        assertTrue(loading.isLoading)

        viewModel.reloadOrStop()
        assertEquals(1, session.stopCount)
    }

    @Test
    fun goHome_fromATabAPageOpened_makesItAnOrdinaryStartPage() {
        val openerId = onAPage()
        engine.sessions.getValue(openerId).simulateNewTab("https://popup.example")
        val popupId = viewModel.uiState.value.activeTabId!!
        assertTrue(viewModel.uiState.value.activeTab!!.openedByPage)

        viewModel.goHome()

        val popup = viewModel.uiState.value.tabs.first { it.id == popupId }
        assertTrue("Shows the start page, not a blank web page", popup.isNewTabPage)
        assertFalse(popup.openedByPage)
        assertEquals(null, popup.openerTabId)
    }

    @Test
    fun goHome_fromSettings_opensHomeBesideIt_andShowsIt() {
        onAPage()
        viewModel.openSettings()
        val settingsTab = viewModel.uiState.value.activeTab!!
        assertTrue(settingsTab.isSettingsPage)

        viewModel.goHome()

        val state = viewModel.uiState.value
        assertTrue("Settings stays, to come back to", state.tabs.any { it.id == settingsTab.id && it.isSettingsPage })
        assertTrue(state.activeTab!!.isNewTabPage)
        assertTrue(state.activeTab!!.id != settingsTab.id)
    }

    @Test
    fun goHome_toACustomAddress_loadsItInTheTab() {
        val tabId = onAPage()
        assertTrue(viewModel.setCustomHomePage("example.com/home"))

        viewModel.goHome()

        val tab = viewModel.uiState.value.activeTab!!
        assertEquals(tabId, tab.id)
        assertEquals("https://example.com/home", tab.url)
        assertEquals("https://example.com/home", engine.sessions.getValue(tabId).loadedUrls.last())
    }

    @Test
    fun goHome_inASplit_goesHomeInTheGivenPane() {
        onAPage()
        viewModel.setLayoutMode(LayoutMode.SPLIT_1X2)
        val rightTabId = viewModel.uiState.value.paneTabIds[1]
        viewModel.navigatePane(1, "https://right.example")
        assertTrue(viewModel.setCustomHomePage("home.example"))

        viewModel.goHome(paneIndex = 1)

        val state = viewModel.uiState.value
        assertEquals("https://home.example", state.tabs.first { it.id == rightTabId }.url)
        assertEquals("https://example.org/article", state.tabForPane(0)!!.url)
    }

    @Test
    fun goHome_inANewTab_opensItInTheBackgroundWhereSettingsPutNewTabs() {
        val first = onAPage()
        viewModel.openNewTab("https://second.example")
        viewModel.selectTab(first)

        viewModel.goHome(inNewTab = true)

        var state = viewModel.uiState.value
        assertEquals(3, state.tabs.size)
        assertTrue("At the end of the list by default", state.tabs[2].isNewTabPage)
        assertFalse(state.tabs[2].openedByPage)
        assertEquals("The current tab stays in front", first, state.activeTabId)
        assertEquals("https://example.org/article", state.activeTab!!.url)

        viewModel.setOpenNewTabsNextToCurrent(true)
        viewModel.goHome(inNewTab = true)
        state = viewModel.uiState.value
        assertEquals(4, state.tabs.size)
        assertTrue("Right after the current tab", state.tabs[1].isNewTabPage)
        assertEquals(first, state.activeTabId)
    }

    @Test
    fun goHome_inANewTab_asksForSitesAsTheCurrentTabDoes() {
        val first = onAPage()
        viewModel.toggleDesktopMode()
        assertFalse(viewModel.uiState.value.tabs.first { it.id == first }.desktopMode)
        assertTrue(viewModel.setCustomHomePage("example.com"))

        viewModel.goHome(inNewTab = true)

        val home = viewModel.uiState.value.tabs.last()
        assertFalse(home.desktopMode)
        assertFalse(engine.sessions.getValue(home.id).desktopModeEnabled)
    }

    @Test
    fun goHome_whileThePageRefusesToBeLeft_keepsThePageAsItIs() {
        val tabId = onAPage()
        val session = engine.sessions.getValue(tabId)
        session.holdLoads = true

        viewModel.goHome()

        assertEquals(BrowserTab.NEW_TAB_URL, session.loadedUrls.last())
        var tab = viewModel.uiState.value.activeTab!!
        assertEquals("Nothing changes until the engine gets there", "https://example.org/article", tab.url)
        assertEquals("Article", tab.title)
        assertEquals("https://example.org/article", viewModel.uiState.value.addressBarInput)

        // A late report from the page that stayed (a move within it) is just that page
        session.simulateHistoryMove("https://example.org/article#comments", canGoBack = false, canGoForward = false)
        tab = viewModel.uiState.value.activeTab!!
        assertFalse(tab.isNewTabPage)
        assertTrue(tab.isWebPage)
        assertEquals("https://example.org/article#comments", tab.url)
    }

    @Test
    fun goHome_inATabAPageOpened_staysThatTabUntilTheStartPageArrives() {
        val openerId = onAPage()
        engine.sessions.getValue(openerId).simulateNewTab("https://popup.example")
        val popupId = viewModel.uiState.value.activeTabId!!
        val popup = engine.sessions.getValue(popupId)
        popup.holdLoads = true

        viewModel.goHome()
        assertTrue(viewModel.uiState.value.activeTab!!.openedByPage)

        // Another page arrives instead (a redirect, a page's own navigation): still its tab
        popup.simulatePageLoad("https://popup.example/next", "Next")
        assertTrue(viewModel.uiState.value.activeTab!!.openedByPage)

        // A start page reported later, without Home, is a page's blank window, as before
        popup.simulateHistoryMove(BrowserTab.NEW_TAB_URL, canGoBack = true, canGoForward = false)
        assertTrue(viewModel.uiState.value.activeTab!!.openedByPage)
        assertFalse(viewModel.uiState.value.activeTab!!.isNewTabPage)
    }

    @Test
    fun goHome_inATerminal_opensHomeBesideIt() {
        onAPage()
        val terminalId = viewModel.openTerminal()
        assertTrue(viewModel.uiState.value.activeTab!!.isTerminal)

        viewModel.goHome()

        val state = viewModel.uiState.value
        assertTrue("The terminal stays", state.tabs.any { it.id == terminalId && it.isTerminal })
        assertEquals(3, state.tabs.size)
        assertTrue("Home is shown", state.activeTab!!.isNewTabPage)
    }

    @Test
    fun goHome_dropsAnAddressBeingTyped_andShowsTheNewPage() {
        onAPage()
        assertTrue(viewModel.setCustomHomePage("home.example"))
        viewModel.onAddressBarFocusChange(true)
        viewModel.onAddressBarChange("half typed")

        viewModel.goHome()

        var state = viewModel.uiState.value
        assertFalse(state.isAddressBarFocused)
        assertEquals("https://home.example", state.addressBarInput)

        viewModel.setHomePage(HomePage.START_PAGE)
        viewModel.onAddressBarFocusChange(true)
        viewModel.onAddressBarChange("more typing")
        viewModel.goHome()
        state = viewModel.uiState.value
        assertFalse(state.isAddressBarFocused)
        assertEquals("The start page's empty address", "", state.addressBarInput)
    }

    @Test
    fun goHome_inANewTab_withACustomAddress_startsLoadingIt() {
        onAPage()
        assertTrue(viewModel.setCustomHomePage("https://example.com/"))

        viewModel.goHome(inNewTab = true)

        val home = viewModel.uiState.value.tabs.last()
        assertEquals("https://example.com/", home.url)
        assertTrue(engine.sessions.containsKey(home.id))
        assertEquals("https://example.com/", engine.sessions.getValue(home.id).loadedUrls.first())
    }

    @Test
    fun setCustomHomePage_refusesWhatIsNotAWebAddress_andKeepsTheLastOne() {
        assertFalse(viewModel.setCustomHomePage(""))
        assertFalse(viewModel.setCustomHomePage("   "))
        assertEquals(HomePage.START_PAGE, viewModel.uiState.value.settings.homePage)

        assertTrue(viewModel.setCustomHomePage("example.com"))
        assertFalse(viewModel.setCustomHomePage("what to cook tonight"))
        assertFalse(viewModel.setCustomHomePage("rem://settings"))
        assertFalse(viewModel.setCustomHomePage("javascript:alert(1)"))

        val settings = viewModel.uiState.value.settings
        assertEquals(HomePage.CUSTOM, settings.homePage)
        assertEquals("https://example.com", settings.customHomePageUrl)
        assertEquals("https://example.com", repository.storedState.settings.customHomePageUrl)
    }

    @Test
    fun customChosenWithNoAddressSaved_stillGoesToTheStartPage() {
        viewModel.setShowHomeButton(true)
        viewModel.setHomePage(HomePage.CUSTOM)
        val tabId = onAPage()

        viewModel.goHome()

        assertTrue(viewModel.uiState.value.tabs.first { it.id == tabId }.isNewTabPage)
        assertTrue(repository.storedState.settings.showHomeButton)
        assertEquals(HomePage.CUSTOM, repository.storedState.settings.homePage)
    }
}
