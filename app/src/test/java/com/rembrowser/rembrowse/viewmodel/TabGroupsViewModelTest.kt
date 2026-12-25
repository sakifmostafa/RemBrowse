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

    @Test
    fun aTabAPageOpens_joinsItsGroup_besideIt_whateverTheSettingForNewTabsSays() {
        for (nextTo in listOf(true, false)) {
            val settings = BrowserSettings(openNewTabsNextToCurrent = nextTo)
            launch("w:a w:b c", settings = settings)
            session("a").simulateOpenLink(page("link"))
            assertEquals("Ctrl+click or a middle click", "w:a w:link w:b c", line())

            launch("w:a w:b c", settings = settings)
            session("a").simulateOpenLink(page("link"), inForeground = true)
            assertEquals("Ctrl+Shift+click", "w:a w:link w:b c", line())

            launch("w:a w:b c", settings = settings)
            session("a").simulateNewTab(page("link"))
            assertEquals("window.open", "w:a w:link w:b c", line())

            launch("w:a w:b c", settings = settings)
            session("a").simulateContextMenu(linkUrl = page("link"))
            viewModel.onPageMenuAction(PageMenuAction.OPEN_LINK_IN_NEW_TAB)
            assertEquals("Open link in new tab", "w:a w:link w:b c", line())

            launch("w:a w:b c", settings = settings)
            session("a").simulateContextMenu(linkUrl = page("link"))
            viewModel.onPageMenuAction(PageMenuAction.OPEN_LINK_IN_SPLIT)
            assertEquals("Open link in split view", "w:a w:link w:b c", line())
        }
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

    // --- closing, and what comes back ---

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
    fun reopened_aTabGoesBackIntoItsGroup_whileThatIsThere() {
        launch("a w:b w:c w:d e")
        viewModel.closeTab("c")
        assertEquals("a w:b w:d e", line())
        viewModel.reopenClosedTab()
        assertEquals("a w:b w:c w:d e", line())

        val c = state.tabs.first { it.url == page("c") }.id
        viewModel.closeTab(c)
        viewModel.moveTabGroup("w", null)
        viewModel.setTabGroupCollapsed("w", true)
        assertEquals("a e w:b w:d", line())
        val back = viewModel.reopenClosedTab()
        assertEquals("Wherever the group has gone meanwhile", "w", state.tabs.first { it.id == back }.groupId)
        assertEquals(back, state.activeTabId)
        assertTrue("It is on screen, so its group can stay collapsed", group("w").isCollapsed)
    }

    @Test
    fun reopened_aTabWhoseGroupIsGone_comesBackAlone() {
        launch("a w:b c")
        viewModel.closeTab("b")
        assertTrue(state.tabGroups.isEmpty())
        viewModel.reopenClosedTab()
        assertEquals("a b c", line())

        launch("a w:b w:c d")
        viewModel.closeTab("b")
        viewModel.ungroupTabs("w")
        viewModel.reopenClosedTab()
        assertEquals("a b c d", line())
    }

    @Test
    fun theGroupOfAClosedTab_isStillKnownAfterARestart() {
        launch("a w:b w:c")
        viewModel.closeTab("b")
        assertEquals("w", closed.saved.single().groupId)
        restart()
        viewModel.reopenClosedTab()
        assertEquals("a w:b w:c", line())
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
    fun closingAGroup_closesItsTabsOnly_showsNoneOfThemOnTheWay_andReopenBringsThemBackInOrder() {
        launch("a w:b w:c w:d e")
        viewModel.selectTab("c")
        engine.sessions.keys.toList().forEach { if (it != "c") engine.closeSession(it) }
        viewModel.closeTabGroup("w")
        assertEquals("a e", line())
        assertTrue(state.tabGroups.isEmpty())
        assertTrue("None was loaded only to be closed", "b" !in engine.sessions && "d" !in engine.sessions)

        repeat(3) { viewModel.reopenClosedTab() }
        assertEquals("a b c d e", line())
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
