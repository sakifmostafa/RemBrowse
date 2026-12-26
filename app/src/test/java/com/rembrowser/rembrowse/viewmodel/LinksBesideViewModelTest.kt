package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.data.ClosedTabStore
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.model.BrowserSettings
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.ClosedTab
import com.rembrowser.rembrowse.model.DownloadRequest
import com.rembrowser.rembrowse.model.DropZone
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.model.PageMenuAction
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.TerminalUrls
import com.rembrowser.rembrowse.model.asLine
import com.rembrowser.rembrowse.model.assertWorkspacesHold
import com.rembrowser.rembrowse.model.workspacesFrom
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * "Open links beside" in the browser: where a clicked link goes and what stays as it was, and that
 * it belongs to its tab. A state is written as [asLine] does, tabs by the name of their site.
 */
class LinksBesideViewModelTest {

    private class MemoryClosedTabs : ClosedTabStore {
        var saved: List<ClosedTab> = emptyList()
        override fun load() = saved
        override fun save(tabs: List<ClosedTab>) { saved = tabs }
    }

    private var ids = 0
    private val closed = MemoryClosedTabs()
    private lateinit var engine: FakeBrowserEngine
    private lateinit var repository: FakeBrowserStateRepository
    private lateinit var viewModel: BrowserViewModel

    private val state get() = viewModel.uiState.value

    /** A browser as [line] says, with the focus on the first pane. The tab `terminal` is one, and `settings` shows those. */
    private fun launch(line: String, settings: BrowserSettings = BrowserSettings()) {
        val written = workspacesFrom(line)
        val privateIds = written.tabs.filter { it.isPrivate }.map { it.id }
        repository = FakeBrowserStateRepository(
            PersistedBrowserState(
                tabs = written.tabs.map {
                    when {
                        it.id.startsWith("new") -> it
                        it.id == "terminal" -> it.copy(url = TerminalUrls.BASE)
                        it.id == "settings" -> it.copy(url = BrowserTab.SETTINGS_URL)
                        else -> it.copy(url = page(it.id), title = it.id)
                    }
                },
                paneTabIds = written.paneTabIds,
                layout = written.layout,
                tabGroups = written.tabGroups,
                settings = settings,
                workspaces = written.workspaces,
                workspaceId = written.workspaceId,
                otherPanes = written.otherPanes
            )
        )
        restart()
        assertEquals("As written", privateIds, state.tabs.filter { it.isPrivate }.map { it.id })
    }

    private fun restart() {
        engine = FakeBrowserEngine()
        viewModel = BrowserViewModel(engine, repository, idGenerator = { "n${++ids}" }, closedTabStore = closed)
    }

    private fun page(name: String) = "https://$name.example/"
    private fun nameOf(tab: BrowserTab) = when {
        tab.isNewTabPage -> "new"
        tab.isSettingsPage -> "settings"
        tab.isTerminal -> "terminal"
        else -> tab.url.removePrefix("https://").substringBefore('.')
    }

    private fun panes() = state.paneTabIds.map { id -> nameOf(state.tabs.first { it.id == id }) }
    private fun tab(id: String) = state.tabs.first { it.id == id }
    private fun session(id: String) = engine.sessions.getValue(id)
    private fun idOf(name: String) = state.tabs.first { nameOf(it) == name }.id

    private fun assertLine(expected: String, message: String = "") {
        assertEquals(message, expected, state.asLine(::nameOf))
        assertWorkspacesHold(state, message)
    }

    /** A click on a link to [name] in the tab [from], which has to be taken: the page isn't given it back. */
    private fun click(name: String, from: String = "a") =
        assertEquals("Answered once, and not with a no", listOf(""), session(from).simulateLinkClick(page(name)))

    // --- on and off ---

    @Test
    fun turnedOn_itIsForThatTabOnly_andTurnedOff_forNone() {
        launch(">a! b! c")
        assertEquals(emptySet<String>(), engine.tabsWithLinksBeside)
        viewModel.toggleLinksBeside()
        assertEquals(setOf("a"), engine.tabsWithLinksBeside)
        assertEquals(listOf(true, false, false), state.tabs.map { it.opensLinksBeside })
        viewModel.toggleLinksBeside(paneIndex = 1)
        assertEquals(setOf("a", "b"), engine.tabsWithLinksBeside)
        viewModel.toggleLinksBeside()
        viewModel.toggleLinksBeside(paneIndex = 1)
        assertEquals(emptySet<String>(), engine.tabsWithLinksBeside)
        assertTrue(state.tabs.none { it.opensLinksBeside })
    }

    @Test
    fun remBrowsesOwnPages_haveNoLinksToOpen() {
        launch(">terminal! settings!")
        viewModel.toggleLinksBeside()
        viewModel.toggleLinksBeside(paneIndex = 1)
        assertTrue(state.tabs.none { it.opensLinksBeside })
        assertEquals(emptySet<String>(), engine.tabsWithLinksBeside)
    }

    @Test
    fun onlyPagesOnScreen_areToHandOverTheirLinks() {
        launch(">a! b! c | d!")
        viewModel.toggleLinksBeside()
        viewModel.selectTab("c")
        assertEquals("Out of sight", emptySet<String>(), engine.tabsWithLinksBeside)
        viewModel.selectTab("a")
        assertEquals(setOf("a"), engine.tabsWithLinksBeside)
        viewModel.goToWorkspace("2")
        assertEquals("In another workspace", emptySet<String>(), engine.tabsWithLinksBeside)
        viewModel.goToWorkspace("1")
        assertEquals(setOf("a"), engine.tabsWithLinksBeside)
    }

    // --- where a link goes ---

    @Test
    fun oneLinkAfterAnother_goesToTheTabBeside_andTheListStays() {
        launch(">a! b! c")
        viewModel.toggleLinksBeside()
        val before = state
        listOf("one", "two", "three").forEach { click(it) }

        assertEquals("As links, so that the site hears where from", listOf("one", "two", "three").map(::page), session("b").followedUrls)
        assertLine(">a! three! c")
        assertEquals("The same tab each time", listOf("a", "b"), state.paneTabIds)
        assertEquals("The focus stays, and the address in the bar", listOf("a", page("a")), listOf(state.activeTabId, state.addressBarInput))
        assertEquals("The list isn't loaded again", listOf(page("a")), session("a").loadedUrls)
        assertEquals("Nothing but that tab changed", before.copy(tabs = state.tabs), state)
    }

    @Test
    fun fromThePaneThatIsNotFocused_theFocusStaysToo() {
        launch(">a! b! c!")
        viewModel.toggleLinksBeside(paneIndex = 1)
        click("link", from = "b")
        assertEquals(listOf("a", "b", "link"), panes())
        assertEquals(listOf("a", page("a")), listOf(state.activeTabId, state.addressBarInput))
        // From the last one it goes round to the first, where the focus and the address bar are
        viewModel.toggleLinksBeside(paneIndex = 2)
        click("other", from = "c")
        assertEquals(listOf("other", "b", "link"), panes())
        assertEquals(page("other"), state.addressBarInput)
    }

    @Test
    fun withoutASplit_theFirstLinkMakesOne_andTheNextGoesThere() {
        launch(">a! b")
        viewModel.toggleLinksBeside()
        click("one")
        assertEquals(LayoutMode.SPLIT_1X2, state.layoutMode)
        assertEquals("The page keeps its place", listOf("a", "one"), panes())
        assertEquals("a", state.activeTabId)
        val made = state.paneTabIds[1]
        assertEquals("Loaded once, as a link", listOf("", page("one")), session(made).loadedUrls)
        assertTrue(session(made).visibleState)

        click("two")
        assertEquals(listOf("a", made), state.paneTabIds)
        assertEquals(listOf("one", "two").map(::page), session(made).followedUrls)
        assertLine(">a! b two!")
        assertFalse("Of the two only the first has it on", tab(made).opensLinksBeside)
    }

    @Test
    fun onAPhoneHeldUpright_theNewPaneGoesBelow() {
        launch(">a!")
        viewModel.toggleLinksBeside()
        viewModel.opensPanesBelow = true
        click("one")
        assertEquals(LayoutMode.SPLIT_2X1, state.layoutMode)
        assertEquals(listOf("a", "one"), panes())
    }

    @Test
    fun aNewTab_isAsTheListsIs_andStandsBesideIt() {
        launch(">w:a! w:b c", BrowserSettings(openNewTabsNextToCurrent = true))
        viewModel.toggleDesktopMode()
        val desktop = tab("a").desktopMode
        viewModel.toggleLinksBeside()
        click("one")
        assertLine(">w:a! w:one! w:b c", "In its group, next to it as Settings say")
        assertEquals(desktop, session(idOf("one")).desktopModeEnabled)

        launch(">w:a! w:b c")
        viewModel.toggleLinksBeside()
        click("one")
        assertLine(">w:a! w:b w:one! c", "Else at the group's end")
    }

    @Test
    fun aNewTab_isInTheListsWorkspace() {
        launch("x! | >a! | y!")
        viewModel.toggleLinksBeside()
        click("one")
        assertLine("x! | >a! one! | y!")
    }

    @Test
    fun betweenPrivateAndOrdinary_aTabOfTheRightKindTakesThePane_andTheOtherStaysOpen() {
        launch(">a! b!")
        viewModel.openNewTab(page("secret"), assignToPane = 0, isPrivate = true)
        viewModel.toggleLinksBeside()
        click("one", from = idOf("secret"))
        assertLine(">a b *secret! *one!")
        assertTrue(session(idOf("one")).isPrivate)
        assertEquals("The ordinary one hears nothing of it", listOf(page("b")), session("b").loadedUrls)
        click("two", from = idOf("secret"))
        assertLine(">a b *secret! *two!", "Now there is a private one beside")

        launch(">a! b!")
        viewModel.openNewTab(page("secret"), assignToPane = 1, isPrivate = true)
        viewModel.focusPane(0)
        viewModel.toggleLinksBeside()
        click("one")
        assertLine(">a! b *secret one!", "And the other way round")
        assertFalse(session(idOf("one")).isPrivate)
    }

    @Test
    fun aTerminalAndSettings_arePassedOver_andOnlyLastATabTakesTheirPane() {
        launch(">a! terminal! c!")
        viewModel.toggleLinksBeside()
        click("one")
        assertEquals(listOf("a", "terminal", "one"), panes())

        launch(">a! terminal! settings!")
        viewModel.toggleLinksBeside()
        click("one")
        assertEquals(listOf("a", "one", "settings"), panes())
        assertLine(">a! terminal settings! one!", "The terminal goes on, on the rail")
        click("two")
        assertEquals("And from then on there", listOf("a", "two", "settings"), panes())
    }

    // --- it belongs to the tab ---

    @Test
    fun itMovesWithItsTab() {
        launch(">a! b! c!")
        viewModel.toggleLinksBeside()
        viewModel.swapPanes(0, 1)
        click("one")
        assertEquals("Beside a now is c", listOf("b", "a", "one"), panes())
        viewModel.dropTabOnPane("a", targetPaneIndex = 2, zone = DropZone.RIGHT)
        click("two")
        assertEquals("And at the end it goes round", listOf("two", "one", "a"), panes())
        assertEquals(setOf("a"), engine.tabsWithLinksBeside)
    }

    @Test
    fun shownAlone_theNextLinkMakesTheSplitAgain() {
        launch(">a! b!")
        viewModel.toggleLinksBeside()
        viewModel.maximizePane(0)
        assertEquals(listOf("a"), panes())
        click("one")
        assertEquals(listOf("a", "one"), panes())
        assertLine(">a! b one!")
    }

    @Test
    fun itStaysOn_whenTheTabGoesToAnotherPage_orToAnotherWorkspace() {
        launch(">a! b! | x!")
        viewModel.toggleLinksBeside()
        viewModel.navigatePane(0, page("elsewhere"))
        click("one")
        assertEquals(listOf("elsewhere", "one"), panes())
        viewModel.moveTabToWorkspace("a", "2")
        viewModel.selectTab("a")
        click("two")
        assertLine("one! new! | >x elsewhere! two!", "Where it was, a start page takes its pane")
    }

    @Test
    fun itIsSavedWithItsTab_andOnFromTheStart() {
        launch(">a! b!")
        viewModel.toggleLinksBeside()
        assertEquals(listOf(true, false), repository.storedState.tabs.map { it.opensLinksBeside })
        restart()
        assertEquals("The engine is told at the start", setOf("a"), engine.tabsWithLinksBeside)
        click("one")
        assertEquals(listOf("a", "one"), panes())
        viewModel.toggleLinksBeside()
        assertEquals(listOf(false, false), repository.storedState.tabs.map { it.opensLinksBeside })
    }

    @Test
    fun nothingOfAPrivateTab_isSaved() {
        launch(">a!")
        val secret = viewModel.openNewTab(page("secret"), isPrivate = true)
        viewModel.toggleLinksBeside()
        click("one", from = secret)
        assertTrue(tab(secret).opensLinksBeside)
        assertTrue(repository.storedState.tabs.none { it.opensLinksBeside })
        assertFalse("secret" in repository.storedState.toString() || "one.example" in repository.storedState.toString())
        viewModel.closeTab(secret)
        assertTrue(closed.saved.isEmpty())
    }

    @Test
    fun aClosedTab_hasItOnAgain_whenItIsReopened() {
        launch(">a b! c")
        viewModel.selectTab("a")
        viewModel.toggleLinksBeside()
        viewModel.closeTab("a")
        assertEquals("Closed with its tab", emptySet<String>(), engine.tabsWithLinksBeside)
        val reopened = viewModel.reopenClosedTab()!!
        assertTrue(tab(reopened).opensLinksBeside)
        assertEquals(setOf(reopened), engine.tabsWithLinksBeside)
        viewModel.closeTab("c")
        assertFalse(tab(viewModel.reopenClosedTab()!!).opensLinksBeside)
    }

    // --- clicks that aren't for the browser ---

    @Test
    fun aClickThatCameTooLate_isThePagesAgain() {
        fun answers(change: () -> Unit): List<String?> {
            launch(">a! b! c")
            viewModel.toggleLinksBeside()
            val session = session("a")
            change()
            val before = state
            return session.simulateLinkClick(page("one")).also { assertEquals("Nothing changed", before, state) }
        }
        val no = listOf(null)
        assertEquals("Turned off since", no, answers { viewModel.toggleLinksBeside() })
        assertEquals("Out of sight since", no, answers { viewModel.selectTab("c") })
        assertEquals("Closed since", no, answers { viewModel.closeTab("a") })
        assertEquals("Under a page in fullscreen", no, answers {
            viewModel.focusPane(1)
            session("b").simulateFullScreen(true)
        })
    }

    @Test
    fun fromAPageInFullscreen_theLinkIsSeenBesideIt() {
        launch(">a! b!")
        viewModel.toggleLinksBeside()
        session("a").simulateFullScreen(true)
        click("one")
        assertEquals(null, state.fullscreenTabId)
        assertEquals(1, session("a").exitFullScreenCount)
        assertEquals(listOf("a", "one"), panes())
    }

    // --- a click that comes late, as the page was busy ---

    @Test
    fun aTerminalOrSettingsWithTheFocus_keepsItsPane_andTheLinkGetsOneOfItsOwn() {
        for (inUse in listOf("terminal", "settings")) {
            launch(">a! $inUse! c")
            viewModel.toggleLinksBeside()
            viewModel.focusPane(1)
            val address = state.addressBarInput
            click("one")
            assertEquals(listOf("a", "one", inUse), panes())
            assertEquals("It keeps the focus, and what the address bar says", listOf(inUse, address), listOf(state.activeTabId, state.addressBarInput))
            click("two")
            assertEquals("The next one goes there", listOf("a", "two", inUse), panes())
            assertEquals(inUse, state.activeTabId)
            assertLine(">a! $inUse! c two!")
        }
    }

    @Test
    fun ofTwoOfRemBrowsesOwnPages_theOneInUseStays() {
        for ((inUse, other) in listOf("terminal" to "settings", "settings" to "terminal")) {
            launch(">a! terminal! settings!")
            viewModel.toggleLinksBeside()
            viewModel.selectTab(inUse)
            click("one")
            assertTrue("$inUse in ${panes()}", inUse in panes() && other !in panes() && panes().size == 3)
            assertEquals(inUse, state.activeTabId)
        }
    }

    @Test
    fun aPageOfTheOtherKindWithTheFocus_staysToo() {
        launch(">a! b!")
        val secret = viewModel.openNewTab(page("secret"), assignToPane = 1, isPrivate = true)
        viewModel.toggleLinksBeside(paneIndex = 0)
        click("one")
        assertEquals("What is typed in a private tab goes on there", listOf("a", "one", "secret"), panes())
        assertEquals(secret, state.activeTabId)
        assertFalse(session(idOf("one")).isPrivate)
    }

    // --- Back in a tab made for a link ---

    /** The page of the link [name] has come, the first of its tab. */
    private fun arrived(name: String) = session(idOf(name)).simulatePageLoad(page(name), name, canGoBack = false)

    /** Back in the tab of [name], as the system gives it. */
    private fun back(name: String) {
        viewModel.focusPane(state.paneIndexOf(idOf(name)))
        assertTrue("Back has something to do, so it doesn't leave RemBrowse", state.canNavigateBack(state.activeTab))
        viewModel.goBack(pageFirst = true)
    }

    @Test
    fun backOnItsFirstPage_closesIt_andThePaneMadeForItGoes() {
        launch(">a! b")
        viewModel.toggleLinksBeside()
        click("one")
        back("one")
        assertLine(">a! b", "Before its page came")
        click("one")
        arrived("one")
        back("one")
        assertLine(">a! b", "And after")
        assertEquals("The page with the link is in front", listOf("a", page("a")), listOf(state.activeTabId, state.addressBarInput))
        assertEquals("Its list isn't loaded again", listOf(page("a")), session("a").loadedUrls)
        assertEquals("Closed by the user, so it can be had back", listOf(page("one")), closed.saved.map { it.url }.distinct())
    }

    @Test
    fun backGoesThroughItsPagesFirst() {
        launch(">a!")
        viewModel.toggleLinksBeside()
        click("one")
        arrived("one")
        click("two")
        session(idOf("two")).simulatePageLoad(page("two"), "two", canGoBack = true)
        back("two")
        assertEquals(1, session(idOf("two")).goBackCount)
        assertEquals(listOf("a", "two"), panes())
        session(idOf("two")).simulateHistoryMove(page("one"), canGoBack = false, canGoForward = true)
        back("one")
        assertLine(">a!")
    }

    @Test
    fun back_givesThePaneToTheTabThatWasThere() {
        launch(">a! terminal! c")
        viewModel.toggleLinksBeside()
        click("one")
        assertEquals(listOf("a", "one"), panes())
        back("one")
        assertLine(">a! terminal! c")
        assertEquals("The focus is on the list, not in the terminal", "a", state.activeTabId)

        launch(">a! b!")
        viewModel.openNewTab(page("secret"), assignToPane = 0, isPrivate = true)
        viewModel.toggleLinksBeside()
        click("one", from = idOf("secret"))
        assertEquals(listOf("secret", "one"), panes())
        back("one")
        assertLine(">a b! *secret!")
        assertEquals(idOf("secret"), state.activeTabId)
    }

    @Test
    fun aListOutOfSight_comesBackInThatPane() {
        launch(">a! b")
        viewModel.toggleLinksBeside()
        click("one")
        viewModel.selectTab("b")
        assertEquals(listOf("b", "one"), panes())
        back("one")
        assertLine(">a! b!")
        assertEquals("a", state.activeTabId)
    }

    @Test
    fun aWindowThatItsPageOpens_takesItsPaneOnlyForAWhile() {
        launch(">a! b")
        viewModel.toggleLinksBeside()
        click("one")
        arrived("one")
        viewModel.focusPane(1)
        session(idOf("one")).simulateNewTab(page("popup"))
        session(idOf("popup")).simulateNewTab(page("another"))
        assertEquals(listOf("a", "another"), panes())
        session(idOf("another")).simulateCloseRequest()
        back("popup")
        assertEquals(listOf("a", "one"), panes())
        back("one")
        assertLine(">a! b", "The pane is still that of the link")
    }

    /** The pane is the user's from then on, whatever comes into it. */
    @Test
    fun aPaneTheUserHasPutAnotherTabInSince_stays() {
        for (line in listOf(">a! b", ">a! terminal! b")) {
            launch(line)
            viewModel.toggleLinksBeside()
            click("one")
            viewModel.assignTabToPane(1, "b")
            assertEquals(listOf("a", "b"), panes())
            viewModel.assignTabToPane(1, idOf("one"))
            back("one")
            assertEquals(line, listOf("a", "b"), panes())
            assertEquals("a", state.activeTabId)
        }
    }

    @Test
    fun withTheListClosed_backHasNothingToReturnTo_andItsPageStillClosesWithItsPane() {
        launch(">a! b")
        viewModel.toggleLinksBeside()
        click("one")
        arrived("one")
        viewModel.closeTab("a")
        assertFalse(state.canNavigateBack(tab(idOf("one"))))
        session(idOf("one")).simulateCloseRequest()
        assertLine(">b!")
    }

    @Test
    fun homeMakesItAnOrdinaryTab() {
        launch(">a! terminal!")
        viewModel.toggleLinksBeside()
        click("one")
        val made = idOf("one")
        arrived("one")
        viewModel.goHome(paneIndex = 1)
        session(made).simulateHistoryMove(BrowserTab.NEW_TAB_URL, canGoBack = false, canGoForward = false)
        assertFalse(state.canNavigateBack(tab(made)))
        assertEquals(listOf("a", "new"), panes())
        assertNull("Nor does it know of the tab whose pane it took", tab(made).besidePlace)
    }

    @Test
    fun aPageThatClosesItself_givesThePaneBackToo_alsoInAWorkspaceBehind() {
        launch(">a! terminal! c | x!")
        viewModel.toggleLinksBeside()
        click("one")
        val made = idOf("one")
        arrived("one")
        viewModel.goToWorkspace("2")
        session(made).simulateCloseRequest()
        assertLine("a! terminal! c | >x!")
        assertEquals("x", state.activeTabId)
        assertEquals("Nothing the user closed", emptyList<ClosedTab>(), closed.saved)
    }

    // --- a link that turns out to be a file ---

    /** A click on a link to the file [name], which gets a new tab where no page comes of it. */
    private fun clickOnAFile(name: String = "file"): DownloadRequest {
        val before = state.tabs.map { it.id }
        engine.holdLoadsOfNewSessions = true
        click(name)
        return fileComes(state.tabs.single { it.id !in before }.id, name)
    }

    private fun fileComes(tabId: String, name: String) = session(tabId).simulateDownload(page(name), "$name.zip")

    /** The file is saved, couldn't be, or wasn't wanted. */
    private fun settled(file: DownloadRequest) = viewModel.closeTabLeftBehindByDownload(file)

    @Test
    fun thePaneMadeForAFile_goesAtOnce_andItsTabOnceTheFileIsSaved() {
        launch(">a! b c")
        viewModel.toggleLinksBeside()
        val file = clickOnAFile()
        assertLine(">a! b c file", "And no other tab comes up in it")
        assertEquals("a", state.activeTabId)
        assertFalse("What is being saved goes on", session(file.tabId!!).isClosed)
        settled(file)
        assertLine(">a! b c")
        assertEquals("Nothing the user closed", emptyList<ClosedTab>(), closed.saved)
    }

    @Test
    fun whereATabTookAnothersPane_theOtherIsBackAtOnceAfterAFile() {
        launch(">a! terminal! c")
        viewModel.toggleLinksBeside()
        val file = clickOnAFile()
        assertEquals(listOf("a", "terminal"), panes())
        settled(file)
        assertLine(">a! terminal! c")
    }

    @Test
    fun oneFileAfterAnother_eachHasATabOfItsOwn() {
        for (line in listOf(">a!", ">a! terminal!")) {
            launch(line)
            viewModel.toggleLinksBeside()
            val (first, second) = clickOnAFile("first") to clickOnAFile("second")
            assertLine("$line first second")
            val saving = session(second.tabId!!)
            settled(first)
            assertLine("$line second", "The other one is still being saved")
            assertFalse(saving.isClosed)
            settled(second)
            assertLine(line)
        }
    }

    @Test
    fun aPageClickedWhileAFileIsSaved_staysWhenThatIsDone() {
        launch(">a!")
        viewModel.toggleLinksBeside()
        val file = clickOnAFile()
        click("one")
        assertEquals(listOf("a", "one"), panes())
        settled(file)
        assertLine(">a! one!", "Though nothing of it has shown yet")
    }

    @Test
    fun aTabWithAFile_calledUpAgainAndSentElsewhere_stays() {
        fun calledUp(): DownloadRequest {
            launch(">a!")
            viewModel.toggleLinksBeside()
            return clickOnAFile().also { viewModel.dropTabOnPane(it.tabId!!, targetPaneIndex = 0, DropZone.RIGHT) }
        }
        var file = calledUp()
        click("one")
        assertEquals("It is the pane beside now", listOf("a", "one"), panes())
        settled(file)
        assertEquals("The page on its way isn't lost", listOf("a", "one"), panes())

        file = calledUp()
        viewModel.navigatePane(1, page("typed"))
        settled(file)
        assertEquals(listOf("a", "typed"), panes())

        file = calledUp()
        click("another")
        val another = fileComes(file.tabId!!, "another")
        listOf(another, file).forEach {
            settled(it)
            assertEquals("The user has put it there and used it", listOf("a", "another"), panes())
        }
    }

    /** As after reloading it: the same file is asked for once more. */
    @Test
    fun aTabWithTwoFiles_closesOnceBothAreSaved_whicheverIsFirst() {
        for (order in listOf(listOf(0, 1), listOf(1, 0))) {
            launch(">a!")
            viewModel.toggleLinksBeside()
            val first = clickOnAFile()
            val files = listOf(first, fileComes(first.tabId!!, "file"))
            settled(files[order[0]])
            assertLine(">a! file", "$order: the other is still being saved")
            settled(files[order[1]])
            assertLine(">a!")
        }
    }

    @Test
    fun aFileThatComesLate_putsThePanesBackWhereverTheyAre() {
        fun afterTheClick(line: String, change: (String) -> Unit): DownloadRequest {
            launch(line)
            viewModel.toggleLinksBeside()
            engine.holdLoadsOfNewSessions = true
            click("file")
            val made = idOf("file")
            change(made)
            return fileComes(made, "file")
        }
        var file = afterTheClick(">a! terminal! | x!") { viewModel.goToWorkspace("2") }
        assertLine("a! terminal! file | >x!", "In a workspace left meanwhile")
        assertEquals("x", state.activeTabId)
        settled(file)
        assertLine("a! terminal! | >x!")

        file = afterTheClick(">a! b") { viewModel.closeTab("a") }
        assertLine(">b! file", "With the list closed")
        settled(file)
        assertLine(">b!")

        file = afterTheClick(">a! b") { viewModel.maximizePane(1) }
        assertLine(">a! b file", "Shown alone: the list is what there was to see")
        settled(file)
        assertLine(">a! b")

        file = afterTheClick(">a! b") { viewModel.focusPane(1) }
        assertLine(">a! b file")
        assertEquals("The focus was in its empty pane", "a", state.activeTabId)
        settled(file)

        file = afterTheClick(">a! b") {
            viewModel.splitCurrentTab()
            viewModel.dropTabOnPane("b", targetPaneIndex = 1, DropZone.RIGHT)
        }
        assertEquals("Another pane made since stays, with its focus", listOf("a", "b"), panes())
        assertEquals("b", state.activeTabId)
        settled(file)
        assertLine(">a! b!")
    }

    @Test
    fun aFile_leavesWhatIsBeingTyped() {
        for (pane in 0..1) {
            launch(">a! terminal!")
            viewModel.toggleLinksBeside()
            engine.holdLoadsOfNewSessions = true
            click("file")
            viewModel.focusPane(pane)
            viewModel.onAddressBarFocusChange(true)
            viewModel.onAddressBarChange("half typ")
            val file = fileComes(idOf("file"), "file")
            assertEquals(listOf("a", "terminal"), panes())
            assertEquals("a", state.activeTabId)
            assertFalse("From pane $pane it goes on for the page in front", state.isAddressForTabBefore)
            settled(file)
            assertFalse(state.isAddressForTabBefore)
            assertEquals("half typ", state.addressBarInput)
        }
    }

    @Test
    fun aPageThatCame_andThenOffersAFile_stays() {
        launch(">a!")
        viewModel.toggleLinksBeside()
        click("one")
        arrived("one")
        click("file")
        val file = fileComes(state.paneTabIds[1], "file")
        assertEquals("The tab beside is in use", 2, state.paneCount)
        settled(file)
        assertEquals(2, state.paneCount)
    }

    // --- from the menu of a link ---

    private fun openFromMenu(tabId: String, link: String) {
        session(tabId).simulateContextMenu(linkUrl = page(link))
        viewModel.onPageMenuAction(PageMenuAction.OPEN_LINK_BESIDE)
    }

    @Test
    fun theLinksMenu_opensItBeside_withoutTurningAnythingOn() {
        launch(">a! b! c")
        openFromMenu("a", "one")
        assertLine(">a! one! c")
        assertEquals("a", state.activeTabId)
        openFromMenu("b", "two")
        assertEquals("From there beside is a", listOf("two", "one"), panes())
        assertTrue(state.tabs.none { it.opensLinksBeside })
        assertEquals(emptySet<String>(), engine.tabsWithLinksBeside)

        launch(">a! b")
        openFromMenu("a", "one")
        assertEquals(listOf("a", "one"), panes())
        openFromMenu("a", "two")
        assertEquals("One pane for all of them", listOf("a", "two"), panes())
        back("two")
        assertLine(">a! b", "Back is as after a click")
    }

    @Test
    fun theMenuOfAPrivatePage_opensAPrivateTabBeside() {
        launch(">a! b!")
        val secret = viewModel.openNewTab(page("secret"), assignToPane = 0, isPrivate = true)
        openFromMenu(secret, "one")
        assertLine(">a b *secret! *one!")
        assertTrue(session(idOf("one")).isPrivate)
    }
}
