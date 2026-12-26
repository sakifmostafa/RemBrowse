package com.rembrowser.rembrowse.model

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * What always holds between workspaces, tabs, groups and panes ([Workspaces]), checked on
 * [state] after [step].
 */
internal fun assertWorkspacesHold(state: BrowserUiState, step: String = "") {
    val shown = "$step: ${state.asLine()}"
    val ids = state.workspaces.map { it.id }
    assertTrue("At least one workspace. $shown", ids.isNotEmpty())
    assertEquals("Each once. $shown", ids.distinct(), ids)
    assertTrue("None without a name. $shown", state.workspaces.none { it.name.isBlank() })
    assertTrue("One that is there is in front. $shown", state.workspaceId in ids)
    assertEquals("Every other one has its panes. $shown", ids.toSet() - state.workspaceId, state.otherPanes.keys)
    assertEquals("No tab twice. $shown", state.tabs.map { it.id }.distinct().size, state.tabs.size)
    assertEquals(
        "Every tab is in one of them, and each one's tabs stand together, in their order. $shown",
        ids.flatMap { id -> state.tabs.filter { it.workspaceId == id } },
        state.tabs
    )
    ids.forEach { id ->
        val own = state.tabsOf(id).map { it.id }
        val panes = state.panesOf(id)!!
        assertTrue("It has a tab. $shown", own.isNotEmpty())
        assertTrue("Its panes show its own tabs. $shown", own.containsAll(panes.layout.tabIds))
        assertEquals("No tab in two panes. $shown", panes.layout.tabIds.distinct(), panes.layout.tabIds)
        assertTrue("One of its panes has the focus. $shown", panes.activePaneIndex in panes.layout.tabIds.indices)
        assertEquals("Its groups are in order. $shown", state.contentOf(id), TabGroups.tidied(state.contentOf(id)))
    }
    assertEquals("Every group is in one workspace. $shown", state.tabGroups, ids.flatMap { state.contentOf(it).groups })
    assertEquals("No group twice. $shown", state.tabGroups.map { it.id }.distinct().size, state.tabGroups.size)
}

/**
 * The whole state as a line: `>a! w:b | c! *d` is a workspace in front with the tab a in its pane and
 * b in the group w, and another one that was left with c in its pane, where d is private.
 */
internal fun BrowserUiState.asLine(nameOf: (BrowserTab) -> String = { it.id }): String = workspaces.joinToString(" | ") { workspace ->
    val shown = panesOf(workspace.id)?.layout?.tabIds.orEmpty()
    val tabs = tabsOf(workspace.id).joinToString(" ") { tab ->
        (tab.groupId?.let { "$it:" } ?: "") + (if (tab.isPrivate) "*" else "") + nameOf(tab) + (if (tab.id in shown) "!" else "")
    }
    (if (workspace.id == workspaceId) ">" else "") + tabs
}

/** The state that [line] describes, as [asLine] writes it; its workspaces are 1, 2 and so on. A pane not marked shows the first tab. */
internal fun workspacesFrom(line: String, collapsed: String = ""): BrowserUiState {
    val blocks = line.split(" | ")
    val front = blocks.indexOfFirst { it.startsWith(">") }.coerceAtLeast(0)
    val panes = mutableMapOf<String, WorkspacePanes>()
    val tabs = blocks.flatMapIndexed { index, block ->
        val workspaceId = "${index + 1}"
        val words = block.removePrefix(">").split(' ')
        fun idOf(word: String) = word.substringAfter(':').removePrefix("*").removeSuffix("!")
        val shown = words.filter { it.endsWith("!") }.map(::idOf).ifEmpty { listOf(idOf(words.first())) }
        panes[workspaceId] = WorkspacePanes(shown.drop(1).fold(PaneNode.Leaf(shown.first()) as PaneNode) { layout, id ->
            layout.split(layout.tabIds.last(), id, DropZone.RIGHT)
        })
        words.map { word ->
            BrowserTab(
                id = idOf(word),
                isPrivate = '*' in word,
                groupId = word.substringBefore(':', "").ifEmpty { null },
                workspaceId = workspaceId
            )
        }
    }
    val current = "${front + 1}"
    return BrowserUiState(
        layout = panes.getValue(current).layout,
        tabs = tabs,
        tabGroups = tabs.mapNotNull { it.groupId }.distinct()
            .map { TabGroup(it, name = "Group $it", isCollapsed = it in collapsed.split(' ')) },
        workspaces = blocks.indices.map { Workspace("${it + 1}", "Number ${it + 1}") },
        workspaceId = current,
        otherPanes = panes - current
    ).also { assertWorkspacesHold(it, "As written") }
}

/** The rules of workspaces. See [asLine] for how a state is written here. */
class WorkspacesTest {

    private fun state(line: String, collapsed: String = "") = workspacesFrom(line, collapsed)

    private var made = 0
    private val startPage = { workspaceId: String -> BrowserTab("new${++made}", workspaceId = workspaceId) }

    private fun assertLine(expected: String, actual: BrowserUiState) {
        assertEquals(expected, actual.asLine())
        assertWorkspacesHold(actual)
    }

    // --- one after another in front ---

    @Test
    fun goingToAWorkspace_showsItAsItWasLeft_andKeepsTheOneLeft() {
        val split = state(">a! b! c | d e!").copy(activePaneIndex = 1)
        val there = Workspaces.goTo(split, "2")
        assertLine("a! b! c | >d e!", there)
        assertEquals("e", there.activeTabId)
        val back = Workspaces.goTo(there.copy(layout = PaneNode.Leaf("d")), "1")
        assertLine(">a! b! c | d! e", back)
        assertEquals("The split and its focused pane, as they were", split.layout to 1, back.layout to back.activePaneIndex)
    }

    @Test
    fun goingToTheOneInFront_orToNone_changesNothing() {
        val state = state(">a | b")
        assertSame(state, Workspaces.goTo(state, "1"))
        assertSame(state, Workspaces.goTo(state, "gone"))
    }

    @Test
    fun theNextOne_goesRoundAtEitherEnd() {
        assertEquals("2", Workspaces.next(state(">a | b | c"), 1))
        assertEquals("3", Workspaces.next(state(">a | b | c"), -1))
        assertEquals("1", Workspaces.next(state("a | b | >c"), 1))
        assertEquals("The only one", "1", Workspaces.next(state(">a"), 1))
    }

    // --- making, changing, deleting ---

    @Test
    fun aNewOne_comesAfterTheOthers_withAStartPage_notInFront() {
        val created = Workspaces.create(state(">a w:b | c"), Workspace("w", "Work", "work"), BrowserTab("s"))
        assertLine(">a! w:b | c! | s!", created)
        assertEquals(Workspace("w", "Work", "work"), created.workspaces.last())
    }

    @Test
    fun aChange_isOfThatOneOnly_andNeverOfItsId() {
        val changed = Workspaces.change(state(">a | b"), "2") { it.copy(id = "other", name = "Work", iconKey = "work") }
        assertEquals(listOf(Workspace("1", "Number 1"), Workspace("2", "Work", "work")), changed.workspaces)
        assertLine(">a! | b!", changed)
    }

    @Test
    fun deletingTheOneInFront_bringsTheNextOneIn_orTheOneBeforeTheLast() {
        assertLine(">c d!", Workspaces.delete(state(">a b w:x | c d!"), "1"))
        assertLine("a! | >c d!", Workspaces.delete(state("a | >b w:x | c d!"), "2"))
        assertLine("a! | >b c!", Workspaces.delete(state("a | b c! | >d"), "3"))
    }

    @Test
    fun deletingAnother_leavesWhatIsInFront() {
        val state = state("a w:b | c | >x:d e!")
        assertLine("c! | >x:d e!", Workspaces.delete(state, "1"))
        assertEquals(listOf("x"), Workspaces.delete(state, "1").tabGroups.map { it.id })
    }

    @Test
    fun theOnlyOne_cannotBeDeleted_norOneThatIsNotThere() {
        val only = state(">a b")
        assertSame(only, Workspaces.delete(only, "1"))
        val two = state(">a | b")
        assertSame(two, Workspaces.delete(two, "gone"))
    }

    // --- closing ---

    @Test
    fun aClosedTabsPane_isFilledFromItsOwnWorkspace_neverFromTheNext() {
        assertLine(">a! | c! d", Workspaces.close(state(">a b! | c d"), "b", startPage))
        assertLine("a! b | >d! e", Workspaces.close(state("a b | >c! d e"), "c", startPage))
        assertEquals("None made", 0, made)
    }

    @Test
    fun aTabClosedInAWorkspaceBehind_leavesWhatIsInFront() {
        assertLine(">a! b | d! e", Workspaces.close(state(">a b | c d e"), "c", startPage))
        assertLine("In a split only its own pane changes", ">a! | d! e!", Workspaces.close(state(">a | c! d e!"), "c", startPage))
    }

    private fun assertLine(message: String, expected: String, actual: BrowserUiState) {
        assertEquals(message, expected, actual.asLine())
        assertWorkspacesHold(actual, message)
    }

    @Test
    fun theLastTabOfAWorkspace_leavesAStartPageThere() {
        assertLine(">new1! | b!", Workspaces.close(state(">a | b"), "a", startPage))
        assertLine(">a! | new2!", Workspaces.close(state(">a | w:b"), "b", startPage))
    }

    @Test
    fun anOrdinaryTabsPlace_goesToAPrivateOne_beforeAnOrdinaryOneOfAnotherWorkspace() {
        assertLine(">*b! | c!", Workspaces.close(state(">a *b | c"), "a", startPage))
    }

    @Test
    fun closingATabThatIsNotThere_changesNothing() {
        val state = state(">a | b")
        assertSame(state, Workspaces.close(state, "gone", startPage))
    }

    /** [line], with the tab p opened by the page of the tab a. */
    private fun withPopup(line: String, focusOn: String? = null, place: BesidePlace? = null): BrowserUiState = state(line).let { state ->
        val opened = state.copy(
            tabs = state.tabs.map { if (it.id == "p") it.copy(openedByPage = true, openerTabId = "a", besidePlace = place) else it }
        )
        val panes = opened.panesOf("1")!!
        opened.withPanes("1", panes.copy(activePaneIndex = panes.layout.tabIds.indexOf(focusOn).coerceAtLeast(0)))
    }

    private fun returned(state: BrowserUiState): String {
        val after = Workspaces.returnToOpener(state, "p")
        assertWorkspacesHold(after)
        val panes = after.panesOf("1")!!
        return after.asLine() + ", " + panes.layout.tabIds[panes.activePaneIndex]
    }

    @Test
    fun thePageThatOpenedATab_takesItsPaneAgain_inFrontOrBehind() {
        assertEquals(">a! b p | c!, a", returned(withPopup(">a b p! | c")))
        assertEquals("a! b p | >c!, a", returned(withPopup("a b p! | >c")))
        assertEquals("The focus stays where it was", "a! b! p | >c!, b", returned(withPopup("a b! p! | >c", focusOn = "b")))
        assertEquals("a! b! p | >c!, a", returned(withPopup("a b! p! | >c", focusOn = "p")))
    }

    @Test
    fun thePageThatOpenedATab_onScreenBesideIt_hasTheFocusOnlyWhenThatWasThere() {
        for ((front, behind) in listOf(">" to "", "" to ">")) {
            assertEquals("${front}a! b! p! | ${behind}c!, a", returned(withPopup("${front}a! b! p! | ${behind}c", focusOn = "p")))
            assertEquals("${front}a! b! p! | ${behind}c!, b", returned(withPopup("${front}a! b! p! | ${behind}c", focusOn = "b")))
        }
    }

    @Test
    fun aPaneMadeForALink_goesWithItsTab_inFrontOrBehind() {
        fun returned(line: String, focusOn: String) = returned(withPopup(line, focusOn, BesidePlace.NewPane))
        for ((front, behind) in listOf(">" to "", "" to ">")) {
            assertEquals("${front}a! p b | ${behind}c!, a", returned("${front}a! p! b | ${behind}c", focusOn = "p"))
            assertEquals("The focus stays with its tab", "${front}a! p b! | ${behind}c!, b", returned("${front}a! p! b! | ${behind}c", focusOn = "b"))
        }
        assertEquals("The page out of sight takes it", ">a! b! p | c!, a", returned(">a b! p! | c", focusOn = "p"))
        assertEquals("With that page closed", ">b! p | c!, b", returned(">b! p! | c", focusOn = "p"))
        assertEquals("The only pane is taken, whatever was made for", ">a! p | c!, a", returned(">a p! | c", focusOn = "p"))
    }

    @Test
    fun aPaneTakenForALink_hasItsTabBack_ifThatIsStillThereAndOutOfSight() {
        fun returned(line: String, focusOn: String) = returned(withPopup(line, focusOn, BesidePlace.InsteadOf("t")))
        for ((front, behind) in listOf(">" to "", "" to ">")) {
            assertEquals("The focus isn't given to what comes back", "${front}a! t! p | ${behind}c!, a", returned("${front}a! t p! | ${behind}c", focusOn = "p"))
            assertEquals("${front}a! t! b! p | ${behind}c!, b", returned("${front}a! t b! p! | ${behind}c", focusOn = "b"))
        }
        assertEquals("In another pane by now", ">a! t! p | c!, a", returned(">a! t! p! | c", focusOn = "p"))
        assertEquals("In another workspace by now", ">a! p | t!, a", returned(">a! p! | t", focusOn = "p"))
        assertEquals("Closed", ">a! p | c!, a", returned(">a! p! | c", focusOn = "p"))
        assertEquals("The page out of sight comes first", ">a! t b! p | c!, a", returned(">a t b! p! | c", focusOn = "p"))
        assertEquals("With that page closed, also of the only pane", ">t! p | c!, t", returned(">t p! | c", focusOn = "p"))
    }

    @Test
    fun aPlaceBesideAPage_isKeptWhileItsTabIsOnScreen_inWhicheverWorkspace() {
        fun BrowserUiState.place() = groupedTabs.tab("p")!!.besidePlace
        for (line in listOf(">a! p!", "a! p! | >c", ">p!")) {
            val state = withPopup(line, place = BesidePlace.NewPane)
            assertSame(line, state, state.withoutPlacesLeft())
        }
        for (line in listOf(">a! p", "a! p | >c")) {
            val state = withPopup(line, place = BesidePlace.NewPane)
            assertEquals(BesidePlace.NewPane, state.place())
            assertEquals(line, null, state.withoutPlacesLeft().place())
            assertEquals("Nothing else of it", withPopup(line).tabs, state.withoutPlacesLeft().tabs)
        }
    }

    /** As it is there again when the one in its pane closes. */
    @Test
    fun aPlaceBesideAPage_isKeptUnderAWindowThatItsPageOpened_orAnotherLinksTab() {
        fun kept(line: String, change: (BrowserTab) -> BrowserTab): Boolean {
            val state = withPopup(line, place = BesidePlace.NewPane).let { it.copy(tabs = it.tabs.map(change)) }
            return state.withoutPlacesLeft().groupedTabs.tab("p")!!.besidePlace != null
        }
        fun BrowserTab.over(id: String) = copy(openedByPage = true, openerTabId = id)
        assertTrue(kept(">a! p w!") { if (it.id == "w") it.over("p") else it })
        assertTrue("In a workspace behind", kept("a! p w! | >c!") { if (it.id == "w") it.over("p") else it })
        assertTrue("And of a window over that", kept(">a! p w v!") { if (it.id == "w") it.over("p") else if (it.id == "v") it.over("w") else it })
        assertTrue(kept(">a! p w!") { if (it.id == "w") it.copy(besidePlace = BesidePlace.InsteadOf("p")) else it })
        assertFalse("That window is out of sight too", kept(">a! p w") { if (it.id == "w") it.over("p") else it })
        assertFalse("That window is in another workspace by now", kept(">a! p | w!") { if (it.id == "w") it.over("p") else it })
        assertFalse(kept(">a! p w!") { it })
    }

    @Test
    fun aTabNoPageHereOpened_orThatIsNotOnScreen_changesNothing() {
        val withoutItsPane = withPopup(">a! p | c", place = BesidePlace.NewPane)
        for (state in listOf(state(">a p! | c"), withPopup(">a! p | c"), withPopup("a! p | >c"), withPopup(">b | a! p"), withoutItsPane)) {
            assertSame(state, Workspaces.returnToOpener(state, "p"))
            assertSame(state, Workspaces.returnToOpener(state, "gone"))
        }
    }

    // --- moving ---

    @Test
    fun aMovedTab_goesToTheEnd_loose_andNothingOnScreenChanges() {
        assertLine(">a! w:c | d! e b", Workspaces.moveTab(state(">a w:b w:c | d e"), "b", "2", startPage))
        assertLine("From behind to the front too", ">a! d | e!", Workspaces.moveTab(state(">a | d e!"), "d", "1", startPage))
    }

    @Test
    fun aMovedTabsPane_isFilledAsIfItHadClosed() {
        assertLine(">b! c | d! a", Workspaces.moveTab(state(">a b c | d"), "a", "2", startPage))
        assertLine("Of a split", ">a! c! | d! b", Workspaces.moveTab(state(">a! b! c | d"), "b", "2", startPage))
        assertLine("The last one leaves a start page", ">new1! | d! a", Workspaces.moveTab(state(">a | d"), "a", "2", startPage))
    }

    @Test
    fun aMovedGroup_staysWhole_andAsItWas() {
        val state = state(">a w:b w:c x:d | y:e", collapsed = "w")
        val moved = Workspaces.moveGroup(state, "w", "2", startPage)
        assertLine(">a! x:d | y:e! w:b w:c", moved)
        assertEquals(listOf("x", "y", "w"), moved.tabGroups.map { it.id })
        assertEquals(state.groupedTabs.group("w"), moved.groupedTabs.group("w"))
    }

    @Test
    fun aMovedGroupOnScreen_isReplacedByTabsThatStay() {
        assertLine(">a! d! | e! w:b w:c", Workspaces.moveGroup(state(">a w:b! w:c! d | e"), "w", "2", startPage))
        assertLine("With none left", ">new1! new2! | e! w:b w:c", Workspaces.moveGroup(state(">w:b! w:c! | e"), "w", "2", startPage))
    }

    @Test
    fun aMoveThatCanNotBe_changesNothing() {
        val state = state(">a w:b | c")
        assertSame(state, Workspaces.moveTab(state, "a", "1", startPage))
        assertSame(state, Workspaces.moveTab(state, "a", "gone", startPage))
        assertSame(state, Workspaces.moveTab(state, "gone", "2", startPage))
        assertSame(state, Workspaces.moveGroup(state, "w", "1", startPage))
        assertSame(state, Workspaces.moveGroup(state, "gone", "2", startPage))
    }

    @Test
    fun aPrivateGroup_staysPrivate_whereverItGoes() {
        val moved = Workspaces.moveGroup(state(">a w:*b w:*c | d"), "w", "2", startPage)
        assertLine(">a! | d! w:*b w:*c", moved)
        assertTrue(moved.groupedTabs.isPrivate("w"))
    }

    // --- where a closed tab goes ---

    @Test
    fun aClosedTab_goesToItsGroup_elseToItsWorkspace_elseToOneOfThatName() {
        val state = state(">a | w:b | c")
        fun home(workspaceId: String, name: String = "", group: String? = null) = Workspaces.homeOf(
            state,
            ClosedTab("x", "https://x.example/", "", 0, true, group = group?.let { TabGroup(it) }, workspaceId = workspaceId, workspaceName = name)
        )
        assertEquals("3", home("3"))
        assertEquals("Its group has moved", "2", home("3", group = "w"))
        assertEquals("Its group is gone", "3", home("3", group = "gone"))
        assertEquals("Made again since", "2", home("gone", name = "number 2"))
        assertNull(home("gone", name = "Holiday"))
    }

    // --- names and icons ---

    @Test
    fun aName_isTrimmed_andNeverBlank() {
        assertEquals("Work", Workspaces.name("  Work "))
        assertNull(Workspaces.name("   "))
        assertNull("Nobody would see it", Workspaces.name("\u200B"))
        assertEquals(40, Workspaces.name("x".repeat(90))!!.length)
    }

    @Test
    fun aNewOne_takesAnIconNoOtherHas() {
        assertEquals(WorkspaceIcons.keys[1], WorkspaceIcons.next(listOf(Workspace.FIRST)))
        val all = WorkspaceIcons.keys.map { Workspace(it, it, it) }
        assertEquals("All taken: from the start again", WorkspaceIcons.keys[0], WorkspaceIcons.next(all))
        assertEquals("One of a later version counts as the default it is drawn as", WorkspaceIcons.keys[1], WorkspaceIcons.next(listOf(Workspace("1", "A", "rocket"))))
        assertEquals(WorkspaceIcons.keys.distinct(), WorkspaceIcons.keys)
    }

    // --- what the menu, the rail and the save are handed ---

    @Test
    fun theMenusLines_countTheirTabs_andSayWhatIsHeardAndPrivate() {
        val state = state("a b w:c | >d *e").copy(tabSounds = mapOf("b" to TabSound.PLAYING, "d" to TabSound.MUTED))
        assertEquals(
            listOf(
                WorkspaceRow(Workspace("1", "Number 1"), tabCount = 3, isPlaying = true),
                WorkspaceRow(Workspace("2", "Number 2"), tabCount = 2, isCurrent = true, hasPrivateTabs = true)
            ),
            state.workspaceRows
        )
    }

    @Test
    fun theRail_isHandedTheWorkspaceInFront_andNoOther() {
        val rail = state("a w:b | >c x:d").copy(tabSounds = mapOf("a" to TabSound.PLAYING)).forTabRail()
        assertEquals(listOf("c", "d"), rail.tabs.map { it.id })
        assertEquals(listOf("x"), rail.tabGroups.map { it.id })
        assertEquals("c", rail.activeTabId)
    }

    @Test
    fun withoutPrivateTabs_noWorkspaceShowsOne_whetherInFrontOrNot() {
        assertLine(">a! | c! d", state(">a *b | *p! c d").withoutPrivateTabs())
        val emptied = state(">a | w:*p! w:*q").withoutPrivateTabs()
        assertLine("With nothing else in it: a start page", ">a! | p!", emptied)
        assertFalse(emptied.hasPrivateTabs)
        assertTrue(emptied.tabs.last().isNewTabPage)
        assertTrue(emptied.tabGroups.isEmpty())
    }

    // --- a saved state ---

    private fun saved(line: String, workspaces: List<Workspace>, current: String = Workspace.FIRST_ID, groups: String = "w x") =
        Workspaces.tidied(
            PersistedBrowserState(
                // `2/w:a` is the tab a, said to be in the workspace 2 and the group w
                tabs = line.split(' ').map { word ->
                    val rest = word.substringAfter('/')
                    BrowserTab(
                        id = rest.substringAfter(':'),
                        groupId = rest.substringBefore(':', "").ifEmpty { null },
                        workspaceId = word.substringBefore('/', Workspace.FIRST_ID)
                    )
                },
                tabGroups = groups.split(' ').map { TabGroup(it) },
                workspaces = workspaces,
                workspaceId = current,
                otherPanes = mapOf("1" to WorkspacePanes(PaneNode.Leaf("a")), "gone" to WorkspacePanes(PaneNode.Leaf("a")))
            )
        )

    private fun PersistedBrowserState.line() = tabs.joinToString(" ") { "${it.workspaceId}/${it.groupId?.let { id -> "$id:" } ?: ""}${it.id}" }

    private val two = listOf(Workspace("1", "One"), Workspace("2", "Two"))

    @Test
    fun aSavedState_inOrder_staysAsItIs() {
        val state = saved("1/a 1/w:b 2/x:c 2/d", two, current = "2")
        assertEquals("1/a 1/w:b 2/x:c 2/d", state.line())
        assertEquals(two, state.workspaces)
        assertEquals("2", state.workspaceId)
        assertEquals(setOf("1"), state.otherPanes.keys)
        assertEquals(state, Workspaces.tidied(state))
    }

    @Test
    fun savedTabs_ofAWorkspaceThatIsNotThere_goToTheOneInFront() {
        assertEquals("1/a 2/b 2/c 2/d", saved("9/b 1/a c 2/d", two, current = "2").line())
        assertEquals("With none in front, the first", "1/b 1/a 2/d", saved("9/b 1/a 2/d", two, current = "9").line())
    }

    @Test
    fun aSavedState_withoutWorkspaces_hasTheFirstOne() {
        val state = saved("a 7/b", emptyList(), current = "7")
        assertEquals(listOf(Workspace.FIRST), state.workspaces)
        assertEquals("main/a main/b", state.line())
    }

    @Test
    fun aSavedGroup_inTwoWorkspaces_isWhereItsFirstTabIs() {
        val state = saved("1/w:a 2/w:b 1/c 1/w:d", two, current = "1")
        assertEquals("1/w:a 1/w:d 1/c 2/b", state.line())
    }

    @Test
    fun savedWorkspaces_ofTheSameId_areOne_andOneWithoutANameGetsOne() {
        val state = saved("1/a 2/b", two + Workspace("1", "Again") + Workspace("3", "  "), current = "1")
        assertEquals(listOf("One", "Two", "Workspace"), state.workspaces.map { it.name })
    }

    // --- any sequence of them ---

    @Test
    fun anySequenceOfActions_keepsTheRules_andLosesNoTab() {
        repeat(500) { seed ->
            val random = Random(seed)
            var next = 0
            var state = state(">a").let { it.copy(tabs = listOf(it.tabs.single())) }
            repeat(80) { count ->
                val ids = state.tabs.map { it.id }
                val tabId = (ids + "gone").random(random)
                val groupId = (state.tabGroups.map { it.id } + "gone").random(random)
                val workspaceId = (state.workspaces.map { it.id } + "gone").random(random)
                val tab = state.tabs.firstOrNull { it.id == tabId }
                val beside = tab?.workspaceId ?: state.workspaceId
                val before = state
                var expected = ids.toSet()
                val startPage = { id: String -> BrowserTab("s${next++}", workspaceId = id).also { expected = expected + it.id } }
                val action = random.nextInt(16)
                state = when (action) {
                    0, 1, 2 -> {
                        val fresh = BrowserTab("t${next++}", isPrivate = random.nextInt(4) == 0, workspaceId = beside)
                        expected = expected + fresh.id
                        state.changingTabs(beside) { TabGroups.open(it, fresh, tabId, openerTabId = tabId.takeIf { random.nextBoolean() }) }
                    }
                    3 -> Workspaces.close(state, tabId, startPage).also { expected = expected - tabId }
                    4, 5 -> Workspaces.moveTab(state, tabId, workspaceId, startPage)
                    6 -> Workspaces.moveGroup(state, groupId, workspaceId, startPage)
                    7 -> if (state.workspaces.size > 5) state else Workspaces.create(state, Workspace("w${next++}", "New"), startPage(""))
                    8 -> Workspaces.delete(state, workspaceId).also { after ->
                        if (after != before) expected = expected - before.tabsOf(workspaceId).map { it.id }.toSet()
                    }
                    9, 10 -> Workspaces.goTo(state, workspaceId)
                    11 -> state.tabsOf().map { it.id }.shuffled(random).take(random.nextInt(1, 5)).let { shown ->
                        val layout = shown.drop(1).fold(PaneNode.Leaf(shown.first()) as PaneNode) { panes, id ->
                            panes.split(panes.tabIds.random(random), id, listOf(DropZone.RIGHT, DropZone.TOP).random(random))
                        }
                        state.copy(layout = layout, activePaneIndex = random.nextInt(shown.size))
                    }
                    12 -> state.changingTabs(beside) { TabGroups.create(it, TabGroup("g${next++}", isCollapsed = random.nextBoolean()), tabId) }
                    13 -> state.changingTabs(beside) { TabGroups.add(it, tabId, groupId) }
                    14 -> state.changingTabs(beside) { TabGroups.move(it, tabId, TabSlot(groupId.takeIf { random.nextBoolean() }, ids.random(random))) }
                    else -> state.changingTabs(beside) { TabGroups.step(it, tabId, if (random.nextBoolean()) 1 else -1) }
                }
                val step = "seed $seed, step $count, action $action on $tabId/$groupId/$workspaceId, from ${before.asLine()}"
                assertWorkspacesHold(state, step)
                assertEquals("No tab lost or made up. $step", expected, state.tabs.map { it.id }.toSet())
                if (action !in listOf(8, 9, 10)) assertEquals("The view stays. $step", before.workspaceId, state.workspaceId)

                // What is on screen in a workspace changes only where a tab went from it
                before.workspaces.filter { action != 11 && it in state.workspaces }.forEach { workspace ->
                    val shown = before.panesOf(workspace.id)!!.layout.tabIds
                    val now = state.panesOf(workspace.id)!!.layout.tabIds
                    assertEquals(step, shown.size, now.size)
                    shown.zip(now).forEach { (was, isNow) ->
                        if (state.tabs.any { it.id == was && it.workspaceId == workspace.id }) assertEquals(step, was, isNow)
                    }
                }

                // Saved, it is the same without the private tabs, and in order as it is
                val kept = state.withoutPrivateTabs()
                assertWorkspacesHold(kept, "Saved after $step")
                assertFalse(step, kept.hasPrivateTabs)
                assertEquals(step, state.workspaces, kept.workspaces)
                assertTrue(step, kept.tabs.map { it.id }.containsAll(state.tabs.filterNot { it.isPrivate }.map { it.id }))
                val asSaved = PersistedBrowserState(
                    tabs = kept.tabs,
                    tabGroups = kept.tabGroups,
                    workspaces = kept.workspaces,
                    workspaceId = kept.workspaceId,
                    otherPanes = kept.otherPanes
                )
                assertEquals("Loading changes nothing. $step", asSaved, Workspaces.tidied(asSaved))
            }
        }
    }
}
