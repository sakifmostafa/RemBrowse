package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.data.ClosedTabStore
import com.rembrowser.rembrowse.data.SharedPrefsBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.model.BrowserSettings
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.BrowserUiState
import com.rembrowser.rembrowse.model.ClosedTab
import com.rembrowser.rembrowse.model.DropZone
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.model.PageMenuAction
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.TabMedia
import com.rembrowser.rembrowse.model.TabSlot
import com.rembrowser.rembrowse.model.Workspace
import com.rembrowser.rembrowse.model.WorkspaceIcons
import com.rembrowser.rembrowse.model.asLine
import com.rembrowser.rembrowse.model.assertWorkspacesHold
import com.rembrowser.rembrowse.model.groupedTabs
import com.rembrowser.rembrowse.model.tabsOf
import com.rembrowser.rembrowse.model.withoutPrivateTabs
import com.rembrowser.rembrowse.model.workspace
import com.rembrowser.rembrowse.model.workspaceRows
import com.rembrowser.rembrowse.model.workspacesFrom
import com.rembrowser.rembrowse.sync.asSyncedPages
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Workspaces in the browser: what opens where, what brings one in front, what closes with one and
 * comes back, and what is saved. A state is written as [asLine] does, tabs by the name of their site.
 */
class WorkspacesViewModelTest {

    private class MemoryClosedTabs : ClosedTabStore {
        var saved: List<ClosedTab> = emptyList()
        override fun load() = saved
        override fun save(tabs: List<ClosedTab>) { saved = tabs }
    }

    private var ids = 0
    private var privateTabsClosed = 0
    private val closed = MemoryClosedTabs()
    private lateinit var engine: FakeBrowserEngine
    private lateinit var repository: FakeBrowserStateRepository
    private lateinit var viewModel: BrowserViewModel

    private val state get() = viewModel.uiState.value

    private fun launch(line: String, collapsed: String = "", settings: BrowserSettings = BrowserSettings()) {
        val written = workspacesFrom(line, collapsed)
        repository = FakeBrowserStateRepository(
            PersistedBrowserState(
                tabs = written.tabs.map { if (it.id.startsWith("new")) it else it.copy(url = page(it.id), title = it.id) },
                paneTabIds = written.paneTabIds,
                activePaneIndex = written.activePaneIndex,
                layout = written.layout,
                tabGroups = written.tabGroups,
                settings = settings,
                workspaces = written.workspaces,
                workspaceId = written.workspaceId,
                otherPanes = written.otherPanes
            )
        )
        restart()
    }

    private fun restart() {
        engine = FakeBrowserEngine()
        viewModel = BrowserViewModel(engine, repository, idGenerator = { "n${++ids}" }, closedTabStore = closed)
        viewModel.onPrivateTabsClosed = { privateTabsClosed++ }
    }

    private val nextToCurrent = BrowserSettings(openNewTabsNextToCurrent = true)

    private fun page(name: String) = "https://$name.example/"
    private fun nameOf(tab: BrowserTab) = when {
        tab.isNewTabPage -> "new"
        tab.isSettingsPage -> "settings"
        else -> tab.url.removePrefix("https://").substringBefore('.')
    }

    private fun BrowserUiState.line() = asLine(::nameOf)
    private fun session(id: String) = engine.sessions.getValue(id)
    private fun idOf(name: String) = state.tabs.first { nameOf(it) == name }.id

    private fun assertLine(expected: String, message: String = "") {
        assertEquals(message, expected, state.line())
        assertWorkspacesHold(state, message)
    }

    // --- one after another in front ---

    @Test
    fun aWorkspace_isLoadedWhenItIsShown_notBefore_andPausesWhenItIsLeft() {
        launch(">a! b | c! d! e")
        assertEquals("Only what is on screen", setOf("a"), engine.sessions.keys)

        viewModel.goToWorkspace("2")
        assertLine("a! b | >c! d! e")
        assertEquals(setOf("a", "c", "d"), engine.sessions.keys)
        assertEquals(listOf(false, true, true), listOf("a", "c", "d").map { session(it).visibleState })
        assertEquals(page("c"), state.addressBarInput)

        viewModel.goToWorkspace("1")
        assertLine(">a! b | c! d! e")
        assertEquals(listOf(true, false, false), listOf("a", "c", "d").map { session(it).visibleState })
    }

    @Test
    fun aWorkspace_comesBackAsItWasLeft_withItsSplitAndItsFocus() {
        launch(">a b c | d")
        viewModel.setLayoutMode(LayoutMode.SPLIT_2X1)
        viewModel.focusPane(1)
        val left = state.layout
        viewModel.stepWorkspace(1)
        viewModel.setLayoutMode(LayoutMode.SPLIT_1X2)
        assertLine("a! b! c | >d! new!", "Filled from its own tabs, and then with a start page")
        viewModel.stepWorkspace(1)
        assertEquals(left, state.layout)
        assertEquals("b", state.activeTabId)
    }

    @Test
    fun ctrlTab_staysInTheWorkspace() {
        launch(">a b | c d")
        viewModel.selectAdjacentTab(1)
        viewModel.selectAdjacentTab(1)
        assertLine(">a! b | c! d")
        viewModel.selectAdjacentTab(-1)
        assertLine(">a b! | c! d")
        launch(">a | c d")
        viewModel.selectAdjacentTab(1)
        assertLine(">a! | c! d", "It has no other")
    }

    // --- choosing a tab that is elsewhere ---

    @Test
    fun aTabElsewhere_bringsItsWorkspaceInFront_withoutLoadingThePageLeftThere() {
        launch(">a | c d")
        viewModel.selectTab("d")
        assertLine("a! | >c d!")
        assertEquals("c would have come on screen for a moment", setOf("a", "d"), engine.sessions.keys)
        assertEquals(page("d"), state.addressBarInput)
    }

    @Test
    fun aTabElsewhere_inAPane_isFocusedThere_andOneInACollapsedGroup_opensIt() {
        launch(">a | c! d! e w:f w:g", collapsed = "w")
        viewModel.selectTab("d")
        assertLine("a! | >c! d! e w:f w:g")
        assertEquals("d", state.activeTabId)
        viewModel.goToWorkspace("1")
        viewModel.selectTab("g")
        assertLine("a! | >c! d e w:f w:g!")
        assertFalse(state.tabGroups.single().isCollapsed)
    }

    @Test
    fun aNotification_goesToTheTabOnItsSite_firstToOneInFront() {
        launch(">a b | c a2")
        viewModel.showTabForSite(page("c"))
        assertLine("a! b | >c! a2")

        launch(">a b | c d")
        viewModel.selectTab("c")
        viewModel.navigatePane(0, page("b") + "inbox")
        viewModel.goToWorkspace("1")
        viewModel.showTabForSite(page("b"))
        assertEquals("The one in front, though the other was used last", "b", state.activeTabId)
        viewModel.showTabForSite(page("nowhere"))
        assertEquals("1", state.workspaceId)
        assertEquals("With none, a new tab here", page("nowhere"), state.activeTab!!.url)

        viewModel.selectTab("b")
        viewModel.showTabForSite(page("b") + "inbox")
        assertEquals("The page it came from, wherever that is", "c", state.activeTabId)
    }

    @Test
    fun aHomeScreenShortcut_andMediaControls_goToTheTabTheyAreAbout() {
        launch(">a | c d")
        viewModel.showTabForPage(page("d"))
        assertLine("a! | >c d!")
        viewModel.showTab("a")
        assertLine(">a! | c d!")
    }

    @Test
    fun aBookmark_opensHere_butTheReadingListFindsItsPageAnywhere() {
        launch(">a | c d")
        viewModel.openBookmark(page("d"))
        assertLine(">a d! | c! d")
        launch(">a | c d")
        viewModel.openBookmark(page("d"), inAnyWorkspace = true)
        assertLine("a! | >c d!")
        viewModel.openBookmark(page("nowhere"), inAnyWorkspace = true)
        assertLine("a! | >c d nowhere!")
    }

    @Test
    fun settings_openHere_onceInEachWorkspace() {
        launch(">a | c")
        viewModel.openSettings()
        viewModel.goToWorkspace("2")
        viewModel.openSettings()
        assertLine("a settings! | >c settings!")
        viewModel.selectTab("c")
        viewModel.openSettings()
        assertLine("a settings! | >c settings!")
    }

    // --- what opens where ---

    @Test
    fun whatTheUserOpens_goesIntoTheWorkspaceInFront() {
        val ways = mapOf<String, () -> Unit>(
            "Ctrl+T" to { viewModel.openNewTab() },
            "a link from another app" to { viewModel.openNewTab(page("x")) },
            "Share" to { viewModel.openShared("Look: " + page("x")) },
            "a page sent from another device" to { viewModel.openSentPage(page("x")) },
            "a private tab" to { viewModel.openNewTab(isPrivate = true) },
            "a terminal" to { viewModel.openTerminal() },
            "a link opened in the background" to { session("b").simulateOpenLink(page("x")) },
            "Home in a new tab" to { viewModel.goHome(inNewTab = true) }
        )
        for (settings in listOf(BrowserSettings(), nextToCurrent)) {
            ways.forEach { (way, open) ->
                launch("a | >b c | d", settings = settings)
                open()
                assertEquals(way, listOf(1, 3, 1), state.workspaces.map { state.tabsOf(it.id).size })
                assertEquals(way, "2", state.workspaceId)
                assertWorkspacesHold(state, way)
            }
        }
        launch("a | >b c | d", settings = nextToCurrent)
        viewModel.openNewTab(page("x"))
        assertLine("a! | >b x! c | d!")
        launch("a | >b c | d")
        viewModel.openNewTab(page("x"))
        assertLine("a! | >b c x! | d!", "At the end of this one, not of the last")
    }

    @Test
    fun whatAPageBehindOpens_goesIntoItsOwnWorkspaceAndGroup_outOfSight() {
        launch(">w:a b | c")
        viewModel.goToWorkspace("2")
        session("a").simulateNewTab(page("popup"))
        assertLine("w:a! w:popup b | >c!")
        assertEquals("The view stays", page("c"), state.addressBarInput)
        assertFalse(session(idOf("popup")).visibleState)
        session("a").simulateNewTab(page("second"))
        assertLine("w:a! w:popup w:second b | >c!", "In the order they were opened")
    }

    @Test
    fun theEngineIsHandedTheTabAPageBehindAskedFor_beforeAnyOther() {
        launch(">a | c")
        viewModel.goToWorkspace("2")
        val before = engine.sessions.keys.toList()
        session("a").simulateNewTab(page("popup"))
        assertEquals(idOf("popup"), (engine.sessions.keys - before.toSet()).first())
    }

    @Test
    fun backInATabThatAPageBehindOpened_returnsToThatPage() {
        launch(">a | c")
        viewModel.goToWorkspace("2")
        session("a").simulateNewTab(page("popup"))
        val popup = idOf("popup")
        viewModel.selectTab(popup)
        assertLine(">a popup! | c!")
        assertTrue(state.canNavigateBack(state.activeTab))
        viewModel.goBack()
        assertLine(">a! | c!")
    }

    @Test
    fun aPopupMovedToAnotherWorkspace_hasNoWayBackToItsPage_andLeavesThatOneAlone() {
        launch(">a | c d")
        session("a").simulateNewTab(page("popup"))
        val popup = idOf("popup")
        viewModel.moveTabToWorkspace(popup, "2")
        viewModel.selectTab(popup)
        assertLine("a! | >c d popup!")
        assertFalse(state.canNavigateBack(state.activeTab))
        session(popup).simulateCloseRequest()
        assertLine("a! | >c d!", "Its neighbour here, not its page there")
    }

    @Test
    fun aPopupThatClosesItselfBehind_leavesThePageThatOpenedItInItsPane() {
        launch(">a b | c")
        session("a").simulateNewTab(page("popup"))
        assertLine(">a b popup! | c!")
        viewModel.goToWorkspace("2")
        session(idOf("popup")).simulateCloseRequest()
        assertLine("a! b | >c!", "Not the neighbour")
        assertEquals("The view stays", page("c"), state.addressBarInput)
        viewModel.goToWorkspace("1")
        assertLine(">a! b | c!")
        assertEquals(page("a"), state.addressBarInput)
    }

    @Test
    fun aPopupThatClosesItselfBehind_inASplit_leavesTheFocusWithThePageThatOpenedIt() {
        launch(">a! b! d! | c")
        session("b").simulateNewTab(page("popup"))
        val popup = idOf("popup")
        viewModel.dropTabOnPane("b", 0, DropZone.CENTER)
        viewModel.focusPane(state.paneIndexOf(popup))
        assertLine(">a b! d! popup! | c!")
        viewModel.goToWorkspace("2")
        session(popup).simulateCloseRequest()
        viewModel.goToWorkspace("1")
        assertEquals("b", state.activeTabId)
        assertTrue(state.line(), "b!" in state.line() && "popup" !in state.line())
    }

    @Test
    fun aPopupThatClosesItself_besideThePaneInUse_leavesTheFocusThere() {
        launch(">a! b! | c")
        session("a").simulateNewTab(page("popup"))
        viewModel.focusPane(state.paneIndexOf("b"))
        session(idOf("popup")).simulateCloseRequest()
        assertLine(">a! b! | c!")
        assertEquals("b", state.activeTabId)
    }

    @Test
    fun backAnsweredByAPageThatIsBehindByThen_showsThePageThatOpenedItThere() {
        launch(">a b | c")
        session("a").simulateNewTab(page("popup"))
        val popup = session(idOf("popup")).apply { answersBackLater = true }
        viewModel.goBack(pageFirst = true)
        viewModel.goToWorkspace("2")
        popup.answerBack(handled = false)
        assertLine("a! b | >c!")
    }

    @Test
    fun aBackThatWaitsForAPagesAnswer_isNotGivenToThePageOfAnotherWorkspace() {
        launch(">a! b | c")
        val first = session("a").apply { answersBackLater = true }
        repeat(2) { viewModel.goBack(pageFirst = true) }
        viewModel.goToWorkspace("2")
        first.answerBack(handled = true)
        assertEquals(1, first.handleBackCount)
        assertEquals(0, session("c").handleBackCount)
        // One pressed there meanwhile is
        viewModel.goToWorkspace("1")
        viewModel.goBack(pageFirst = true)
        viewModel.goToWorkspace("2")
        viewModel.goBack(pageFirst = true)
        first.answerBack(handled = true)
        assertEquals(1, session("c").handleBackCount)
    }

    // --- closing ---

    @Test
    fun aTabClosedBehind_leavesTheViewAlone() {
        launch(">a | c d")
        viewModel.closeTab("c")
        assertLine(">a! | d!")
        viewModel.closeTab("d")
        assertLine(">a! | new!")
        assertEquals("Nothing there was loaded", setOf("a"), engine.sessions.keys)
    }

    @Test
    fun closingTheOthers_andTheLastTab_staysInTheWorkspace() {
        launch(">a b! c | d e")
        viewModel.closeOtherTabs("b")
        assertLine(">b! | d! e")
        viewModel.closeTab("b")
        assertLine(">new! | d! e")
        launch(">a | c d! e f")
        viewModel.closeOtherTabs("e")
        assertLine(">a! | d! e", "Of a tab found elsewhere: those beside it, but not the one left on screen")
    }

    @Test
    fun aClosedTab_comesBackToItsPlaceInItsWorkspace_whichComesInFront() {
        launch(">a b | c d e")
        viewModel.closeTab("d")
        viewModel.closeTab("a")
        viewModel.reopenClosedTab()
        assertLine(">a! b | c! e")
        viewModel.reopenClosedTab()
        assertLine("a! b | >c d! e")
    }

    /** RemBrowse ended when the closings were half written: the tabs are among the closed ones, and saved as open still. */
    @Test
    fun aTabOpenAtTheStart_inWhicheverWorkspace_isNotOfferedAsClosed() {
        launch(">a b | c d e")
        viewModel.closeTab("e")
        val open = repository.storedState
        viewModel.closeTab("b")
        viewModel.closeTab("d")
        repository.storedState = open
        restart()
        assertLine(">a! b | c! d")
        assertEquals(listOf(page("e")), viewModel.closedTabs.value.map { it.url })
    }

    @Test
    fun aClosedTab_goesToItsGroup_whereverThatWentMeanwhile() {
        launch(">a w:b w:c | d")
        viewModel.closeTab("c")
        viewModel.moveTabGroupToWorkspace("w", "2")
        viewModel.reopenClosedTab()
        assertLine("a! | >d w:b w:c!")
    }

    // --- making, changing and deleting ---

    @Test
    fun aNewWorkspace_comesInFront_withAStartPage() {
        launch(">a")
        val id = viewModel.createWorkspace("  Work ", "work")
        assertLine("a! | >new!")
        assertEquals(Workspace(id!!, "Work", "work"), state.workspace)
        assertEquals("", state.addressBarInput)
        assertFalse(session("a").visibleState)
        assertNull("It needs a name", viewModel.createWorkspace("  ", "work"))
        assertEquals("An icon nobody knows", WorkspaceIcons.DEFAULT, viewModel.createWorkspace("X", "rocket").let { state.workspace.iconKey })
    }

    @Test
    fun aNewWorkspace_forATabOrAGroup_holdsJustThat_andTheViewStays() {
        launch(">a! b w:c w:d")
        viewModel.createWorkspace("One", "home", tabId = "b")
        assertLine(">a! w:c w:d | b!")
        viewModel.createWorkspace("Two", "home", groupId = "w")
        assertLine(">a! | b! | w:c! w:d")
        viewModel.createWorkspace("Three", "home", tabId = "a")
        assertLine(">new! | b! | w:c! w:d | a!")
        assertNull("Closed itself while it was being named", viewModel.createWorkspace("X", "home", tabId = "gone"))
        assertNull(viewModel.createWorkspace("X", "home", groupId = "gone"))
        assertEquals(4, state.workspaces.size)
    }

    @Test
    fun whatIsMovedIntoAnEmptyWorkspace_takesThePlaceOfItsStartPage() {
        launch(">a b c w:d w:e | new1")
        viewModel.moveTabToWorkspace("b", "2")
        assertLine(">a! c w:d w:e | b!")
        viewModel.moveTabToWorkspace("c", "2")
        assertLine(">a! w:d w:e | b! c", "It isn't empty any more")

        launch(">a w:d w:e | new1")
        viewModel.moveTabGroupToWorkspace("w", "2")
        assertLine(">a! | w:d! w:e")

        launch(">new1 | b c")
        viewModel.moveTabToWorkspace("c", "1")
        assertLine(">c! | b!", "Also here, in front")
        assertTrue(session("c").visibleState)

        launch(">a b | new1 c")
        viewModel.moveTabToWorkspace("b", "2")
        assertLine(">a! | new! c b", "Not a start page beside others")
    }

    @Test
    fun whatIsMovedToAStartPageInAGroup_leavesTheGroupThere() {
        for ((what, move) in listOf<Pair<String, () -> Unit>>(
            "w:new! b" to { viewModel.moveTabToWorkspace("b", "2") },
            "w:new! x:c x:d" to { viewModel.moveTabGroupToWorkspace("x", "2") }
        )) {
            launch(">a b x:c x:d | w:new1")
            move()
            assertTrue(state.line(), state.line().endsWith("| $what"))
            assertWorkspacesHold(state)
            assertNotNull("The group just made there", state.groupedTabs.group("w"))
        }
    }

    @Test
    fun aWorkspace_isRenamed_andGetsAnotherIcon() {
        launch(">a | b")
        viewModel.renameWorkspace("2", " Reading ")
        viewModel.setWorkspaceIcon("2", "book")
        viewModel.renameWorkspace("2", "   ")
        assertEquals(Workspace("2", "Reading", "book"), state.workspaces[1])
        assertEquals(state.workspaces, repository.storedState.workspaces)
        assertEquals("1", state.workspaceId)
    }

    @Test
    fun aDeletedWorkspace_closesItsTabsAtOnce_andTheNextOneComesInFront() {
        launch("a | >b c! d | e")
        viewModel.selectTab("d")
        viewModel.deleteWorkspace("2")
        assertLine("a! | >e!")
        assertEquals("Neither a nor b was loaded on the way", setOf("e"), engine.sessions.keys)
        viewModel.deleteWorkspace("1")
        viewModel.deleteWorkspace("3")
        assertLine(">e!", "The only one stays")
    }

    @Test
    fun theTabsOfADeletedWorkspace_comeBackInTheirOrder_atTheEndOfTheOneInFront() {
        launch(">a | b w:c w:d e")
        viewModel.deleteWorkspace("2")
        assertLine(">a!")
        repeat(4) { viewModel.reopenClosedTab() }
        assertLine(">a b w:c w:d e!")
        assertEquals("Group w", state.tabGroups.single().name)
        assertNull(viewModel.reopenClosedTab())
    }

    @Test
    fun theTabsOfADeletedWorkspace_goIntoOneMadeAgainWithItsName() {
        launch(">a | b w:c w:d e")
        val name = state.workspaces[1].name
        viewModel.deleteWorkspace("2")
        restart()
        viewModel.createWorkspace(name.uppercase(), "home")
        viewModel.goToWorkspace("1")
        repeat(4) { viewModel.reopenClosedTab() }
        assertLine("a! | >b w:c w:d e!")
    }

    @Test
    fun whateverWasClosed_inWhicheverWorkspace_reopenedInAnyOrder_isAsItWas() {
        // Without what is in front and on screen, which reopening changes
        fun lines() = state.line().filterNot { it in ">!" }
        repeat(300) { seed ->
            val random = Random(seed)
            var tabs = 0
            fun some(group: String) = List(random.nextInt(1, 4)) { "$group${('a' + tabs / 26)}${'a' + tabs++ % 26}" }
            launch(">" + (1..3).joinToString(" | ") { at -> (some("") + some("g$at:") + some("") + some("h$at:") + some("")).joinToString(" ") })
            val before = lines()

            repeat(random.nextInt(1, 16)) {
                // Two stay in each, so that no pane needs a start page
                val own = state.tabsOf(state.workspaces.random(random).id).takeIf { it.size > 2 } ?: return@repeat
                val group = own.random(random).groupId
                when {
                    group == null || own.count { it.groupId != group } < 2 -> viewModel.closeTab(own.random(random).id)
                    else -> viewModel.closeTabGroup(group)
                }
            }
            val left = lines()
            while (viewModel.closedTabs.value.isNotEmpty()) viewModel.reopenClosedTab(viewModel.closedTabs.value.random(random).id)
            assertEquals("seed $seed, from $left", before, lines())
        }
    }

    @Test
    fun aDeletedWorkspace_ofMoreTabsThanAreRemembered_keepsTheFirstOnes() {
        launch(">a | " + (1..120).joinToString(" ") { "t$it" })
        viewModel.deleteWorkspace("2")
        assertEquals((1..100).map { page("t$it") }, viewModel.closedTabs.value.map { it.url })
    }

    // --- private tabs ---

    @Test
    fun privateTabsBehind_areClosedAndNeverSaved_whenTheWindowCloses() {
        launch(">a | c")
        viewModel.goToWorkspace("2")
        val secret = viewModel.openNewTab(page("secret"), isPrivate = true)
        viewModel.createTabGroup(secret, "Hidden plan", "rose")
        viewModel.closeTab("c")
        viewModel.goToWorkspace("1")
        val sessions = engine.sessions.values.toList()
        viewModel.shutdown()
        assertTrue("Every page closes, wherever it is", sessions.size >= 2 && sessions.all { it.isClosed })
        val saved = repository.storedState.toString() + SharedPrefsBrowserStateRepository.encode(repository.storedState)
        assertFalse(saved, "secret" in saved || "Hidden" in saved)

        restart()
        assertLine(">a! | new!")
    }

    @Test
    fun thePrivateTabsAreGone_onlyWithTheLastOne_inWhicheverWorkspace() {
        launch(">a | *p b | *q *r")
        assertEquals(listOf(false, true, true), state.workspaceRows.map { it.hasPrivateTabs })
        viewModel.deleteWorkspace("3")
        assertEquals("One is still open behind", 0, privateTabsClosed)
        viewModel.closeTab("p")
        assertEquals(1, privateTabsClosed)
        assertTrue("None of them can be reopened", viewModel.closedTabs.value.isEmpty())
    }

    @Test
    fun deletingAWorkspace_withTheLastPrivateTabs_endsPrivateBrowsing() {
        launch(">a | *q *r")
        viewModel.deleteWorkspace("2")
        assertEquals(1, privateTabsClosed)
    }

    // --- a page that fills the window, or plays in a small one ---

    @Test
    fun aPageInFullscreen_leavesIt_whenAnotherWorkspaceComesInFront() {
        val ways = mapOf<String, () -> Unit>(
            "the next one" to { viewModel.stepWorkspace(1) },
            "a tab there" to { viewModel.selectTab("d") },
            "a notification" to { viewModel.showTabForSite(page("d")) },
            "a closed tab" to { viewModel.reopenClosedTab() },
            "deleted" to { viewModel.deleteWorkspace("1") }
        )
        ways.forEach { (way, go) ->
            launch(">a! b! | c d e")
            viewModel.closeTab("e")
            val page = session("a")
            page.simulateFullScreen(true)
            assertEquals("a", state.fullscreenTabId)
            go()
            assertEquals(way, "2", state.workspaceId)
            assertNull(way, state.fullscreenTabId)
            assertTrue(way, page.isClosed || page.exitFullScreenCount == 1)
            assertTrue(way, engine.sessions.getValue(state.activeTabId!!).visibleState)
            if (way != "deleted") {
                viewModel.goToWorkspace("1")
                assertEquals(way, "The split is as it was", listOf("a", "b"), state.paneTabIds)
            }
        }
    }

    private fun assertEquals(way: String, message: String, expected: Any?, actual: Any?) = assertEquals("$way: $message", expected, actual)

    @Test
    fun aVideoInASmallWindow_playsOn_whateverComesInFrontBehindIt() {
        launch(">a b | c")
        viewModel.setPictureInPicture("a")
        // An extension shows another tab; the user can't reach the window's own controls now
        viewModel.selectTab("c")
        assertLine("a! b | >c!")
        assertTrue(viewModel.isPageOnScreen("a"))
        assertEquals(listOf(true, false), listOf("a", "c").map { session(it).visibleState })
        viewModel.setPictureInPicture(null)
        assertEquals(listOf(false, true), listOf("a", "c").map { session(it).visibleState })
    }

    @Test
    fun aTabHeardElsewhere_isSaidOfItsWorkspace() {
        launch(">a | c d")
        viewModel.selectTab("d")
        session("d").simulateMedia(TabMedia(playing = true))
        viewModel.goToWorkspace("1")
        assertEquals(listOf(false, true), state.workspaceRows.map { it.isPlaying })
        assertTrue("It plays on", session("d").keepsPlayingState)
    }

    // --- groups in another workspace ---

    @Test
    fun theGroupsRules_reachNoOtherWorkspace() {
        launch(">a w:b | x:c d")
        viewModel.addTabToGroup("a", "x")
        viewModel.moveTab("a", TabSlot(beforeTabId = "d"))
        viewModel.moveTab("a", TabSlot(groupId = "x"))
        assertLine(">w:b a! | x:c! d", "At most to the end of its own")
        viewModel.stepTab("a", 1)
        viewModel.stepTabGroup("w", 1)
        assertLine(">a! w:b | x:c! d")
        viewModel.assignTabToPane(0, "d")
        viewModel.dropTabOnPane("d", 0, DropZone.RIGHT)
        assertLine(">a! w:b | x:c! d", "Nor does a pane take its tabs")
        viewModel.addTabToGroup("d", "x")
        assertLine(">a! w:b | x:c! x:d", "A tab found by searching, in its own")
        viewModel.closeTabGroup("x")
        assertLine(">a! w:b | new!")
    }

    @Test
    fun aNewTabInAGroupElsewhere_opensThere() {
        launch(">a | x:c d")
        viewModel.openNewTabInGroup("x")
        assertLine("a! | >x:c x:new! d")
        assertNull(viewModel.openNewTabInGroup("gone"))
    }

    // --- what is saved, and sent ---

    @Test
    fun everything_isAsItWas_afterARestart() {
        launch(">a! b! w:c | d *p! x:e! | f")
        viewModel.renameWorkspace("3", "Reading")
        viewModel.setSplitRatio("", 0.7f)
        viewModel.commitSplitRatios()
        viewModel.goToWorkspace("3")
        val before = state
        restart()
        assertLine("a! b! w:c | d! x:e! | >f!")
        assertEquals(before.workspaces, state.workspaces)
        assertEquals(before.otherPanes["1"], state.otherPanes["1"])
        assertEquals(before.tabGroups, state.tabGroups)
        viewModel.goToWorkspace("1")
        assertEquals("The split too", 0.7f, state.splitRatios.horizontal)
    }

    @Test
    fun withTabsNotRestored_theWorkspacesStay_eachWithAStartPage() {
        launch("a w:b | >c! d!", settings = BrowserSettings(restoreTabsOnStartup = false))
        assertLine("new! | >new!")
        assertEquals(listOf("Number 1", "Number 2"), state.workspaces.map { it.name })
        assertTrue(state.tabGroups.isEmpty())
    }

    @Test
    fun aSavedLayout_thatNamesATabOfAnotherWorkspace_doesNotShowIt() {
        launch(">a! b | c d")
        val saved = repository.storedState
        repository.storedState = saved.copy(
            layout = null,
            layoutMode = LayoutMode.SPLIT_1X2,
            paneTabIds = listOf("c", "b"),
            otherPanes = mapOf("2" to saved.otherPanes.getValue("2").copy(activePaneIndex = 7))
        )
        restart()
        assertLine(">a! b! | c! d")
        assertEquals(0, state.otherPanes.getValue("2").activePaneIndex)
        repository.storedState = repository.storedState.copy(otherPanes = emptyMap())
        restart()
        assertLine(">a! b! | c! d", "With its panes not saved, its first tab")
    }

    @Test
    fun theUsersOtherDevices_seeTheTabsOfAllWorkspaces_andNoneOfTheirNames() {
        launch(">a | c *p")
        viewModel.renameWorkspace("2", "Birthday surprise")
        val pages = state.tabs.asSyncedPages()
        assertEquals(listOf(page("a"), page("c")), pages.map { it.url })
        assertFalse("Birthday" in pages.toString())
    }

    // --- any sequence of them ---

    @Test
    fun anySequenceOfActions_keepsTheRules_inWhatShowsAndInWhatIsSaved() {
        repeat(80) { seed ->
            val random = Random(seed)
            launch(">a w:b w:c x:d e | f *g", settings = if (random.nextBoolean()) nextToCurrent else BrowserSettings())
            repeat(70) { count ->
                val tab = state.tabs.random(random)
                val group = state.tabGroups.randomOrNull(random)?.id ?: "none"
                val workspace = state.workspaces.random(random).id
                val step = if (random.nextBoolean()) 1 else -1
                val before = state
                val action = random.nextInt(27)
                when (action) {
                    0 -> viewModel.openNewTab(page("p$count"), isPrivate = random.nextInt(3) == 0)
                    1 -> viewModel.openTabInBackground(page("p$count"), tab.id, isPrivate = random.nextInt(3) == 0)
                    2, 3 -> engine.sessions[tab.id]?.simulateNewTab(page("p$count"))
                    4, 5 -> viewModel.closeTab(tab.id)
                    6 -> engine.sessions[tab.id]?.simulateCloseRequest()
                    7, 8 -> viewModel.reopenClosedTab()
                    9 -> viewModel.selectTab(tab.id)
                    10 -> viewModel.selectAdjacentTab(step)
                    11 -> viewModel.createTabGroup(tab.id, "G$count", "blue")
                    12 -> viewModel.addTabToGroup(tab.id, group)
                    13 -> viewModel.moveTab(tab.id, TabSlot(group.takeIf { random.nextBoolean() }, state.tabs.random(random).id))
                    14 -> if (random.nextInt(4) == 0) viewModel.closeTabGroup(group) else viewModel.openNewTabInGroup(group)
                    15 -> viewModel.setLayoutMode(LayoutMode.entries.random(random))
                    16 -> viewModel.dropTabOnPane(tab.id, random.nextInt(state.paneCount), DropZone.entries.random(random))
                    17 -> viewModel.goBack()
                    18, 19 -> viewModel.goToWorkspace(workspace)
                    20 -> viewModel.stepWorkspace(step)
                    21 -> if (state.workspaces.size < 5) {
                        when (random.nextInt(3)) {
                            0 -> viewModel.createWorkspace("W$count", "home")
                            1 -> viewModel.createWorkspace("W$count", "home", tabId = tab.id)
                            else -> viewModel.createWorkspace("W$count", "home", groupId = group)
                        }
                    }
                    22, 23 -> viewModel.moveTabToWorkspace(tab.id, workspace)
                    24 -> viewModel.moveTabGroupToWorkspace(group, workspace)
                    25 -> if (random.nextBoolean()) viewModel.openSettings() else viewModel.closeOtherTabs(tab.id)
                    else -> if (random.nextInt(3) == 0) viewModel.deleteWorkspace(workspace)
                }
                val at = "seed $seed, step $count, action $action on ${tab.id}/$group/$workspace, from ${before.asLine()}"
                assertWorkspacesHold(state, at)
                assertNotNull(at, state.activeTab)

                // Nothing on screen without a page behind it, and no page awake that nobody sees
                engine.sessions.forEach { (id, session) -> assertEquals("$id. $at", id in state.paneTabIds, session.visibleState) }
                assertTrue(at, engine.sessions.keys.all { id -> state.tabs.any { it.id == id } })

                val saved = repository.storedState
                val kept = state.withoutPrivateTabs()
                assertEquals(at, kept.tabs.map { it.asSaved() }, saved.tabs)
                assertEquals(at, kept.tabGroups, saved.tabGroups)
                assertEquals(at, kept.layout to kept.otherPanes, saved.layout to saved.otherPanes)
                assertEquals(at, state.workspaces to state.workspaceId, saved.workspaces to saved.workspaceId)
                val read = SharedPrefsBrowserStateRepository.decode(SharedPrefsBrowserStateRepository.encode(saved))
                assertEquals("Written and read again. $at", saved.tabs, read.tabs)
                assertEquals(at, saved.workspaces to saved.workspaceId, read.workspaces to read.workspaceId)
                assertEquals(at, saved.otherPanes, read.otherPanes)
                assertEquals(at, saved.tabGroups, read.tabGroups)
            }
            val before = state.withoutPrivateTabs()
            restart()
            assertEquals("seed $seed", before.asLine(), state.asLine())
            assertEquals(before.groupedTabs.groups, state.groupedTabs.groups)
        }
    }

    // --- a link's menu, for the opener's workspace ---

    @Test
    fun aLinkFromAPagesMenu_opensBesideIt_inThisWorkspace() {
        launch("a | >b c", settings = nextToCurrent)
        session("b").simulateContextMenu(linkUrl = page("x"))
        viewModel.onPageMenuAction(PageMenuAction.OPEN_LINK_IN_NEW_TAB)
        assertLine("a! | >b! x c")
    }
}
