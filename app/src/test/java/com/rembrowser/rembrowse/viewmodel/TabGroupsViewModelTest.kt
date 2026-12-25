package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.data.ClosedTabStore
import com.rembrowser.rembrowse.data.SharedPrefsBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.model.BookmarkItem
import com.rembrowser.rembrowse.model.BrowserSettings
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.ClosedTab
import com.rembrowser.rembrowse.model.DropZone
import com.rembrowser.rembrowse.model.GroupedTabs
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.model.PageMenuAction
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.TabGroup
import com.rembrowser.rembrowse.model.TabGroups
import com.rembrowser.rembrowse.model.TabRow
import com.rembrowser.rembrowse.model.TabSlot
import com.rembrowser.rembrowse.model.groupedTabs
import com.rembrowser.rembrowse.model.withoutPrivateTabs
import com.rembrowser.rembrowse.sync.asSyncedPages
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tab groups in the browser: what joins one, what opens one, what comes back into one, and what is saved. */
class TabGroupsViewModelTest {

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

    /** Tabs named by a letter, `w:b` being b in the group w; the first in front. */
    private fun launch(line: String, collapsed: String = "", settings: BrowserSettings = BrowserSettings()) {
        val tabs = line.split(' ').map { word ->
            val id = word.substringAfter(':')
            BrowserTab(id, page(id), id, groupId = word.substringBefore(':', "").ifEmpty { null })
        }
        val groups = tabs.mapNotNull { it.groupId }.distinct().map { TabGroup(it, "Group $it", isCollapsed = it in collapsed.split(' ')) }
        repository = FakeBrowserStateRepository(
            PersistedBrowserState(tabs = tabs, paneTabIds = listOf(tabs.first().id), tabGroups = groups, settings = settings)
        )
        restart()
    }

    private fun restart() {
        engine = FakeBrowserEngine()
        viewModel = BrowserViewModel(engine, repository, idGenerator = { "n${++ids}" }, closedTabStore = closed)
    }

    private val nextToCurrent = BrowserSettings(openNewTabsNextToCurrent = true)

    private fun page(name: String) = "https://$name.example/"
    private fun line() = state.tabs.joinToString(" ") { tab -> (tab.groupId?.let { "$it:" } ?: "") + nameOf(tab) }
    private fun nameOf(tab: BrowserTab) = if (tab.isNewTabPage) "new" else tab.url.removePrefix("https://").substringBefore('.')
    private fun session(id: String) = engine.sessions.getValue(id)
    private fun group(id: String) = state.tabGroups.first { it.id == id }

    // --- which tabs join ---

    private fun openFromMenu(tabId: String, link: String, action: PageMenuAction = PageMenuAction.OPEN_LINK_IN_NEW_TAB) {
        session(tabId).simulateContextMenu(linkUrl = page(link))
        viewModel.onPageMenuAction(action)
    }

    @Test
    fun aTabAPageShowsAtOnce_joinsItsGroup_besideIt_whateverTheSettingForNewTabsSays() {
        for (nextTo in listOf(true, false)) {
            val settings = BrowserSettings(openNewTabsNextToCurrent = nextTo)
            launch("w:a w:b c", settings = settings)
            session("a").simulateOpenLink(page("link"), inForeground = true)
            assertEquals("Ctrl+Shift+click", "w:a w:link w:b c", line())

            launch("w:a w:b c", settings = settings)
            session("a").simulateNewTab(page("link"))
            assertEquals("window.open", "w:a w:link w:b c", line())
        }
    }

    @Test
    fun linksOpenedInTheBackground_joinTheGroup_inTheOrderTheyWereOpened() {
        val ways = mapOf<String, (String) -> Unit>(
            "Ctrl+click or a middle click" to { session("a").simulateOpenLink(page(it)) },
            "Open link in new tab" to { openFromMenu("a", it) },
            "Open link in split view" to { openFromMenu("a", it, PageMenuAction.OPEN_LINK_IN_SPLIT) }
        )
        ways.forEach { (way, open) ->
            launch("w:a w:b c")
            (1..3).forEach { open("$it") }
            assertEquals("$way: at the group's end", "w:a w:b w:1 w:2 w:3 c", line())

            launch("w:a w:b c", settings = nextToCurrent)
            (1..3).forEach { open("$it") }
            assertEquals("$way: next to the current tab", "w:a w:1 w:2 w:3 w:b c", line())
            assertEquals("a", state.activeTabId)
        }
    }

    @Test
    fun linksOpenedInTheBackground_outsideAGroup_goWhereTheyWent() {
        launch("a b")
        (1..3).forEach { session("a").simulateOpenLink(page("$it")) }
        assertEquals("a b 1 2 3", line())
        launch("a b", settings = nextToCurrent)
        (1..3).forEach { session("a").simulateOpenLink(page("$it")) }
        assertEquals("a 3 2 1 b", line())
        assertFalse("Back in one still doesn't close it", state.canNavigateBack(state.tabs[1]))
    }

    @Test
    fun aTabTheUserOrAnotherAppOpens_doesNotJoin_andStandsAfterTheGroup() {
        fun opened(open: () -> Unit): String {
            launch("w:a w:b c", settings = nextToCurrent)
            open()
            return line()
        }
        assertEquals("Ctrl+T", "w:a w:b new c", opened { viewModel.openNewTab() })
        assertEquals("Shared by an app", "w:a w:b link c", opened { viewModel.openShared(page("link")) })
        assertEquals("A bookmark", "w:a w:b link c", opened { viewModel.openBookmark(page("link")) })
        assertEquals("A bookmark's middle click", "w:a w:b link c", opened { viewModel.openBookmarkInNewTab(page("link")) })
        assertEquals("Sent from another device", "w:a w:b c link", opened { viewModel.openSentPage(page("link")) })
        assertEquals("Home, middle-clicked", "w:a w:b new c", opened { viewModel.goHome(inNewTab = true) })
        assertEquals("A terminal", "w:a w:b", opened { viewModel.openTerminal() }.substringBefore(" rem"))
        assertEquals("An extension's page", "w:a w:b link c", opened {
            session("a").listener.onNewTabRequested(page("link"), openerTabId = null)
        })

        launch("w:a w:b c")
        viewModel.openNewTab()
        assertEquals("Or at the end, as Settings say", "w:a w:b c new", line())
    }

    @Test
    fun aPrivateTab_neverJoinsOrdinaryOnes_andAPrivateGroupKeepsWhatItsPagesOpen() {
        launch("w:a w:b c", settings = nextToCurrent)
        session("a").simulateContextMenu(linkUrl = page("secret"))
        viewModel.onPageMenuAction(PageMenuAction.OPEN_LINK_IN_PRIVATE_TAB)
        assertEquals("w:a w:b secret c", line())
        val secret = state.tabs.first { it.isPrivate }
        viewModel.addTabToGroup(secret.id, "w")
        assertEquals("w:a w:b secret c", line())

        viewModel.createTabGroup(secret.id, "Presents", "rose")
        viewModel.selectTab(secret.id)
        session(secret.id).simulateNewTab(page("shop"))
        val shop = state.tabs.first { it.url == page("shop") }
        assertTrue(shop.isPrivate)
        assertEquals(state.tabs.first { it.id == secret.id }.groupId, shop.groupId)
        viewModel.addTabToGroup("c", shop.groupId!!)
        assertNull("An ordinary tab doesn't join a private group", state.tabs.first { it.id == "c" }.groupId)
    }

    @Test
    fun splittingIntoPanes_leavesTheGroupsAsTheyAre() {
        launch("w:a w:b c", collapsed = "w")
        viewModel.splitCurrentTab()
        viewModel.setLayoutMode(LayoutMode.GRID_2X2)
        assertEquals("w:a w:b c new", line())
        viewModel.dropTabOnPane("b", state.paneIndexOf("a"), DropZone.CENTER)
        assertEquals("w:a w:b c new", line())
        assertTrue(group("w").isCollapsed)
        val panes = state.paneTabIds
        viewModel.moveTabGroup("w", null)
        viewModel.moveTab("c", TabSlot("w"))
        viewModel.ungroupTabs("w")
        assertEquals("The panes keep their tabs", panes, state.paneTabIds)
    }

    // --- selecting a tab out of sight ---

    @Test
    fun aHiddenTab_selectedAnyOtherWay_opensItsGroup() {
        val ways = mapOf<String, () -> Unit>(
            "Ctrl+Tab" to { viewModel.selectAdjacentTab(1) },
            "the palette" to { viewModel.selectTab("b") },
            "a notification" to { viewModel.showTabForSite(page("b")) },
            "the media controls" to { viewModel.showPlayingTab("b") },
            "its bookmark" to { viewModel.openBookmark(page("b")) }
        )
        ways.forEach { (way, select) ->
            launch("a w:b w:c", collapsed = "w")
            select()
            assertEquals(way, "b", state.activeTabId)
            assertFalse(way, group("w").isCollapsed)
        }
    }

    @Test
    fun aTabOnScreen_isSelected_withoutOpeningItsGroup() {
        launch("w:a w:b c", collapsed = "w")
        viewModel.splitCurrentTab()
        viewModel.assignTabToPane(1, "b")
        assertEquals(listOf("a", "b"), state.paneTabIds)
        viewModel.selectTab("b")
        viewModel.selectTab("a")
        assertTrue(group("w").isCollapsed)
        viewModel.selectTab("c")
        assertTrue("Nor does leaving it", group("w").isCollapsed)
    }

    @Test
    fun ctrlTab_goesThroughTheTabs_asTheyAreShown() {
        launch("w:a b x:c w:d x:e f")
        // Loaded out of order, as nothing here would save it: put right on the way in by the repository
        repository.storedState = SharedPrefsBrowserStateRepository.decode(SharedPrefsBrowserStateRepository.encode(repository.storedState))
        restart()
        assertEquals("w:a w:d b x:c x:e f", line())
        viewModel.moveTabGroup("x", "a")
        val shown = TabGroups.rows(state.groupedTabs, state.paneTabIds).filterIsInstance<TabRow.Tab>().map { it.tab.id }
        viewModel.selectTab(shown.first())
        val visited = shown.map { state.activeTabId.also { viewModel.selectAdjacentTab(1) } }
        assertEquals(shown, visited)
        assertEquals("Round to the first", shown.first(), state.activeTabId)
    }

    // --- what comes on screen by itself ---

    @Test
    fun aClosedTabsPlace_isNotTakenByOneHiddenInACollapsedGroup_whileThereAreOthers() {
        launch("w:a w:b w:c d", collapsed = "w")
        viewModel.closeTab("a")
        assertEquals("d", state.activeTabId)
        viewModel.closeTab("d")
        assertEquals("With no other left, the nearest of them shows", "c", state.activeTabId)
        assertTrue("under its heading, which stays collapsed", group("w").isCollapsed)
    }

    @Test
    fun aClosedTabsPlace_isTakenByAHiddenTab_beforeAPrivateOne() {
        launch("a w:b w:c", collapsed = "w")
        val secret = viewModel.openTabInBackground(page("secret"), openerTabId = null, isPrivate = true)
        viewModel.closeTab("a")
        assertEquals("b", state.activeTabId)
        assertTrue(group("w").isCollapsed)
        viewModel.closeTab("b")
        assertEquals("c", state.activeTabId)
        viewModel.closeTab("c")
        assertEquals("With nothing else left", secret, state.activeTabId)
    }

    @Test
    fun aPrivateTabsPlace_isTakenByTheNearestInSight_ofEitherKind() {
        launch("a w:b w:c d", collapsed = "w")
        val one = viewModel.openTabInBackground(page("one"), openerTabId = null, isPrivate = true)
        val two = viewModel.openTabInBackground(page("two"), openerTabId = null, isPrivate = true)
        viewModel.selectTab(one)
        viewModel.closeTab(one)
        assertEquals(two, state.activeTabId)
        viewModel.closeTab(two)
        assertEquals("d", state.activeTabId)
    }

    @Test
    fun splitView_bringsOutTabsHiddenInACollapsedGroup_afterTheOthers_andPrivateOnesLast() {
        launch("a w:b w:c d", collapsed = "w")
        val secret = viewModel.openTabInBackground(page("secret"), openerTabId = null, isPrivate = true)
        viewModel.moveTab(secret, TabSlot(beforeTabId = "a"))
        viewModel.splitCurrentTab()
        assertEquals(listOf("a", "d"), state.paneTabIds)
        viewModel.setLayoutMode(LayoutMode.GRID_2X2)
        assertEquals(listOf("a", "d", "b", "c"), state.paneTabIds)

        viewModel.closeTab("b")
        assertEquals("The only one left", listOf("a", "d", secret, "c"), state.paneTabIds)

        launch("a w:b d", collapsed = "w")
        viewModel.openNewTab(page("secret"), isPrivate = true)
        viewModel.splitCurrentTab()
        assertEquals("Beside a private tab, the first in sight as before", "a", state.paneTabIds[1])
    }

    @Test
    fun aSplitFromBeforeFreeFormLayouts_isFilledTheSameWay() {
        launch("a w:b w:c d", collapsed = "w")
        repository.storedState = repository.storedState.copy(layout = null, layoutMode = LayoutMode.SPLIT_1X2, paneTabIds = listOf("a"))
        restart()
        assertEquals(listOf("a", "d"), state.paneTabIds)
    }

    // --- closing, and what comes back ---

    @Test
    fun reopened_aTabGoesBackToItsPlaceInItsGroup_whereverThatHasGone() {
        launch("a w:b w:c w:d e")
        viewModel.closeTab("c")
        assertEquals("a w:b w:d e", line())
        viewModel.reopenClosedTab()
        assertEquals("a w:b w:c w:d e", line())

        viewModel.closeTab(state.tabs.first { it.url == page("c") }.id)
        viewModel.moveTabGroup("w", null)
        viewModel.renameTabGroup("w", "Travel")
        viewModel.setTabGroupColor("w", "teal")
        viewModel.setTabGroupCollapsed("w", true)
        assertEquals("a e w:b w:d", line())
        val back = viewModel.reopenClosedTab()
        assertEquals("a e w:b w:c w:d", line())
        assertEquals(back, state.activeTabId)
        assertEquals(
            "The group is as it is now; with the tab on screen it can stay collapsed",
            TabGroup("w", "Travel", "teal", isCollapsed = true), group("w")
        )
    }

    @Test
    fun reopened_aTabWhoseGroupIsGone_bringsTheGroupBack_andTheNextOneJoinsIt() {
        launch("a w:b w:c d", collapsed = "w")
        viewModel.renameTabGroup("w", "Work")
        viewModel.setTabGroupColor("w", "teal")
        viewModel.closeTab("b")
        viewModel.closeTab("c")
        assertEquals("a d", line())
        assertTrue(state.tabGroups.isEmpty())

        viewModel.reopenClosedTab()
        assertEquals("a w:c d", line())
        assertEquals("Expanded, so the tab isn't out of sight again at once", TabGroup("w", "Work", "teal"), group("w"))
        viewModel.reopenClosedTab()
        assertEquals("a w:b w:c d", line())
        assertEquals(listOf("w"), repository.storedState.tabGroups.map { it.id })
    }

    @Test
    fun aGroupRenamedBetweenTwoClosings_comesBackWithItsLastName_whicheverIsReopened() {
        launch("a w:b w:c")
        viewModel.closeTab("b")
        viewModel.renameTabGroup("w", "Travel")
        viewModel.setTabGroupColor("w", "teal")
        viewModel.closeTab("c")
        viewModel.reopenClosedTab("b")
        assertEquals(TabGroup("w", "Travel", "teal"), group("w"))
        viewModel.reopenClosedTab()
        assertEquals("a w:b w:c", line())
    }

    @Test
    fun theGroupOfAClosedTab_isStillKnownAfterARestart() {
        launch("a w:b w:c d")
        viewModel.closeTabGroup("w")
        assertEquals(listOf("w", "w"), closed.saved.map { it.group?.id })
        restart()
        repeat(2) { viewModel.reopenClosedTab() }
        assertEquals("a w:b w:c d", line())
        assertEquals(TabGroup("w", "Group w"), group("w"))
    }

    @Test
    fun aStartPageThatIsAGroupsOnlyTab_doesNotGiveWayToAReopenedTab() {
        launch("a b")
        viewModel.closeTab("b")
        val start = viewModel.openNewTab()
        viewModel.createTabGroup(start, "Trip", "teal")
        viewModel.reopenClosedTab()
        assertEquals("Trip", state.tabGroups.single().name)
        assertTrue(state.tabs.any { it.id == start })

        viewModel.selectTab(start)
        viewModel.closeTab(state.tabs.first { it.url == page("b") }.id)
        viewModel.addTabToGroup("a", state.tabGroups.single().id)
        viewModel.selectTab(start)
        viewModel.reopenClosedTab()
        assertFalse("In a group with others it does, as ever", state.tabs.any { it.id == start })
    }

    @Test
    fun aGroupOfFortyTabs_closedByMistake_comesBackAsItWas() {
        launch("a " + (1..40).joinToString(" ") { "w:t$it" } + " z")
        val before = line()
        viewModel.selectTab("t20")
        viewModel.closeTabGroup("w")
        assertEquals("a z", line())
        repeat(40) { viewModel.reopenClosedTab() }
        assertEquals(before, line())
        assertEquals(listOf(TabGroup("w", "Group w")), state.tabGroups)
    }

    @Test
    fun aClosedGroup_whoseTabsAreChosenFromTheHistoryInAnyOrder_isAsItWas_whicheverTabWasOnScreen() {
        // One of its own on screen is closed last, whatever its place in the group
        for (onScreen in listOf("a", "b", "c", "d", "e", "f", "g")) for (order in listOf("b", "c", "d", "e").inEveryOrder()) {
            launch("a w:b w:c w:d w:e f x:g")
            viewModel.selectTab(onScreen)
            viewModel.closeTabGroup("w")
            assertEquals("a f x:g", line())
            order.forEach { viewModel.reopenClosedTab(it) }
            assertEquals("$onScreen on screen, $order", "a w:b w:c w:d w:e f x:g", line())
        }
    }

    private fun <T> List<T>.inEveryOrder(): List<List<T>> =
        if (size < 2) listOf(this) else flatMap { first -> (this - first).inEveryOrder().map { listOf(first) + it } }

    @Test
    fun whateverWasClosed_reopenedOneByOne_isAsItWas_alsoInAnotherOrder() {
        repeat(400) { seed ->
            val random = Random(seed)
            val words = (0 until random.nextInt(4, 14)).map { i -> listOf("", "", "w:", "x:", "y:").random(random) + "t$i" }
            launch(words.joinToString(" "), settings = BrowserSettings(openNewTabsNextToCurrent = random.nextBoolean()))
            // Put right on the way in, as saved tabs are
            repository.storedState = SharedPrefsBrowserStateRepository.decode(SharedPrefsBrowserStateRepository.encode(repository.storedState))
            restart()
            if (random.nextBoolean()) viewModel.splitCurrentTab()
            val before = line()
            val groups = state.tabGroups

            // Two stay, so that no pane needs a start page
            while (state.tabs.size > 2 && random.nextInt(6) > 0) {
                val group = state.tabGroups.randomOrNull(random)?.id
                if (group != null && random.nextInt(3) == 0 && state.tabs.count { it.groupId != group } >= 2) {
                    viewModel.closeTabGroup(group)
                } else {
                    viewModel.closeTab(state.tabs.random(random).id)
                }
            }
            val left = line()
            val fromTheLast = random.nextBoolean()
            while (viewModel.closedTabs.value.isNotEmpty()) {
                viewModel.reopenClosedTab(if (fromTheLast) null else viewModel.closedTabs.value.random(random).id)
            }
            assertEquals("seed $seed, from $left", before, line())
            assertEquals("seed $seed", groups, state.tabGroups)
        }
    }

    @Test
    fun closingAGroup_closesItsTabsOnly_showsNoneOfThemOnTheWay_andReopenBringsThemBackInOrder() {
        launch("a w:b w:c w:d e")
        viewModel.selectTab("c")
        engine.sessions.keys.toList().forEach { if (it != "c") engine.closeSession(it) }
        viewModel.closeTabGroup("w")
        assertEquals("a e", line())
        assertTrue(state.tabGroups.isEmpty())
        assertTrue("None was loaded only to be closed", "b" !in engine.sessions && "d" !in engine.sessions)

        repeat(3) { viewModel.reopenClosedTab() }
        assertEquals("a w:b w:c w:d e", line())
    }

    @Test
    fun closingAGroupThatIsAllThereIs_leavesAStartPage() {
        launch("w:a w:b")
        viewModel.setLayoutMode(LayoutMode.SPLIT_1X2)
        viewModel.closeTabGroup("w")
        assertTrue(state.tabs.all { it.isNewTabPage })
        assertTrue(state.tabGroups.isEmpty())
        assertEquals(2, state.paneCount)
    }

    // --- making and changing them ---

    @Test
    fun aGroupIsMade_named_coloured_collapsed_andTakenApart() {
        launch("a b c")
        val id = viewModel.createTabGroup("b", "  Work ", "teal")!!
        assertEquals(TabGroup(id, "Work", "teal"), state.tabGroups.single())
        viewModel.addTabToGroup("a", id)
        assertEquals("$id:b $id:a c", line())
        viewModel.renameTabGroup(id, "")
        viewModel.setTabGroupColor(id, "no such colour")
        viewModel.setTabGroupCollapsed(id, true)
        assertEquals(TabGroup(id, "", "grey", isCollapsed = true), state.tabGroups.single())
        viewModel.removeTabFromGroup("a")
        assertEquals("$id:b a c", line())
        viewModel.ungroupTabs(id)
        assertEquals("b a c", line())
        assertNull("The page closed itself while its group was named", viewModel.createTabGroup("gone", "X", "blue"))
        assertTrue(state.tabGroups.isEmpty())
        assertEquals("a", state.activeTabId)
    }

    @Test
    fun aNewTabInAGroup_isItsLast_inFront_andShowsTheGroup() {
        launch("a w:b w:c d", collapsed = "w")
        val id = viewModel.openNewTabInGroup("w")
        assertEquals("a w:b w:c w:new d", line())
        assertEquals(id, state.activeTabId)
        assertFalse(group("w").isCollapsed)
        assertNull(viewModel.openNewTabInGroup("gone"))

        val secret = viewModel.openNewTab(page("secret"), isPrivate = true)
        val private = viewModel.createTabGroup(secret, "", "rose")!!
        val inIt = viewModel.openNewTabInGroup(private)
        assertTrue(state.tabs.first { it.id == inIt }.isPrivate)
        assertEquals(private, state.tabs.first { it.id == inIt }.groupId)
    }

    // --- what is saved ---

    @Test
    fun groupsComeBackAfterARestart_unlessTabsDoNot() {
        launch("a w:b w:c", collapsed = "w")
        restart()
        assertEquals("a w:b w:c", line())
        assertTrue(group("w").isCollapsed)

        viewModel.setRestoreTabsOnStartup(false)
        restart()
        assertEquals("new", line())
        assertTrue(state.tabGroups.isEmpty())
    }

    @Test
    fun aGroupOfPrivateTabs_isNeverSavedOrSent_notEvenItsName() {
        launch("a w:b")
        val secret = viewModel.openNewTab(page("secret"), isPrivate = true)
        val saved = mutableListOf<String>()
        fun note() { saved += repository.storedState.toString() + SharedPrefsBrowserStateRepository.encode(repository.storedState) }
        val id = viewModel.createTabGroup(secret, "Hidden plan", "rose")!!.also { note() }
        viewModel.openNewTabInGroup(id).also { note() }
        viewModel.renameTabGroup(id, "Hidden plan two").also { note() }
        viewModel.setTabGroupCollapsed(id, true).also { note() }
        viewModel.moveTabGroup(id, "a").also { note() }
        saved.forEach { assertFalse(it, "Hidden" in it || "secret" in it || "\"$id\"" in it || "id=$id" in it) }
        assertEquals(listOf("w"), repository.storedState.tabGroups.map { it.id })
        assertEquals(listOf(page("a"), page("b")), state.tabs.asSyncedPages().map { it.url })

        viewModel.closeTabGroup(id).also { note() }
        assertTrue(viewModel.closedTabs.value.isEmpty())
        assertFalse("Hidden" in saved.last())
    }

    @Test
    fun privateTabsOnScreen_leaveTheSavedGroupsInOrder() {
        launch("w:a w:b")
        val secret = viewModel.openNewTab(page("secret"), isPrivate = true)
        val id = viewModel.createTabGroup(secret, "Hidden", "rose")!!
        viewModel.closeTabGroup("w")
        assertEquals(listOf(secret), state.tabs.map { it.id })
        val saved = repository.storedState
        assertTrue(saved.tabGroups.isEmpty())
        assertEquals("A start page stands in for it", listOf(null), saved.tabs.map { it.groupId })
        assertEquals(id, state.tabs.single().groupId)
    }

    // --- any sequence of them ---

    @Test
    fun anySequenceOfActions_keepsTheRules_inWhatShowsAndInWhatIsSaved() {
        repeat(60) { seed ->
            val random = Random(seed)
            launch("a w:b w:c x:d e", collapsed = if (random.nextBoolean()) "w" else "")
            viewModel.toggleBookmarkForActiveTab()
            repeat(60) { count ->
                val tab = state.tabs.random(random)
                val other = state.tabs.random(random)
                val group = state.tabGroups.randomOrNull(random)?.id ?: "none"
                val step = if (random.nextBoolean()) 1 else -1
                val before = line()
                val panes = state.paneTabIds
                val inFront = state.activeTab!!
                val lastClosed = viewModel.closedTabs.value.firstOrNull()
                val action = random.nextInt(24)
                when (action) {
                    0 -> viewModel.openNewTab(page("p$count"), isPrivate = random.nextInt(3) == 0)
                    1 -> viewModel.openTabInBackground(page("p$count"), tab.id, isPrivate = random.nextInt(3) == 0)
                    2 -> viewModel.openNewTab(page("p$count"), openedByPage = true, openerTabId = tab.id)
                    3, 4 -> viewModel.closeTab(tab.id)
                    5, 6 -> viewModel.reopenClosedTab()
                    7 -> viewModel.selectTab(tab.id)
                    8 -> viewModel.selectAdjacentTab(step)
                    9, 10 -> viewModel.createTabGroup(tab.id, "G$count", "blue")
                    11, 12 -> viewModel.addTabToGroup(tab.id, group)
                    13 -> viewModel.removeTabFromGroup(tab.id)
                    14 -> viewModel.setTabGroupCollapsed(group, random.nextBoolean())
                    15 -> viewModel.moveTab(tab.id, TabSlot(group.takeIf { random.nextBoolean() }, other.id))
                    16 -> viewModel.moveTabGroup(group, other.id)
                    17 -> viewModel.stepTab(tab.id, step)
                    18 -> viewModel.stepTabGroup(group, step)
                    19 -> if (random.nextInt(4) == 0) viewModel.closeTabGroup(group) else viewModel.openNewTabInGroup(group)
                    20 -> viewModel.setLayoutMode(LayoutMode.entries.random(random))
                    21 -> viewModel.dropTabOnPane(tab.id, random.nextInt(state.paneCount), DropZone.entries.random(random))
                    22 -> if (random.nextInt(3) == 0) viewModel.ungroupTabs(group) else viewModel.openHomeOrSettings(random)
                    else -> viewModel.closePane(random.nextInt(state.paneCount))
                }
                val at = "seed $seed, step $count, action $action on ${tab.id}/$group, from $before to ${line()}"
                assertEquals(at, state.groupedTabs, TabGroups.tidied(state.groupedTabs))
                assertTrue("Every pane shows a tab that is there. $at", state.tabs.map { it.id }.containsAll(state.paneTabIds))
                assertTrue("The tab in front is never hidden. $at", state.activeTabId in state.paneTabIds)

                // Where nobody chose the tab that came on screen: a tab closed, or the panes are laid out anew
                if (action == 3 || action == 4 || action == 20) {
                    val came = state.tabs.filter { it.id in state.paneTabIds && it.id !in panes }
                    val outOfSight = state.tabs.filter { it.id !in state.paneTabIds }
                    if (!(if (action == 20) inFront else tab).isPrivate && came.any { it.isPrivate }) {
                        assertTrue("A private page only when there is no other. $at", outOfSight.all { it.isPrivate })
                    }
                }
                if ((action == 5 || action == 6) && lastClosed != null) {
                    assertEquals("In front, in its group, there or not. $at", lastClosed.group?.id to lastClosed.url, state.activeTab!!.let { it.groupId to it.url })
                }

                val saved = repository.storedState
                assertEquals(at, GroupedTabs(saved.tabs, saved.tabGroups), TabGroups.tidied(GroupedTabs(saved.tabs, saved.tabGroups)))
                assertEquals(at, state.withoutPrivateTabs().tabs.map { it.id }, saved.tabs.map { it.id })
                val privateGroups = state.tabGroups.filter { state.groupedTabs.isPrivate(it.id) }
                assertTrue(at, saved.tabGroups.none { it in privateGroups })
                assertEquals(at, state.tabGroups - privateGroups.toSet(), saved.tabGroups)
            }
        }
    }

    private fun BrowserViewModel.openHomeOrSettings(random: Random) {
        if (random.nextBoolean()) goHome(inNewTab = true) else openSettings()
    }

    @Test
    fun aBookmarkOfAPageInAGroup_showsItThere() {
        launch("a w:b w:c", collapsed = "w")
        repository.storedState = repository.storedState.copy(bookmarks = listOf(BookmarkItem("bm", "B", page("b"), 0L)))
        restart()
        viewModel.openBookmark(page("b"))
        assertEquals("a w:b w:c", line())
        assertNotEquals("a", state.activeTabId)
    }
}
