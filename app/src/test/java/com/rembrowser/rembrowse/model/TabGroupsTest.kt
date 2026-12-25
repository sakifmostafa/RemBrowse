package com.rembrowser.rembrowse.model

import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The rules of tab groups. A list of tabs is written as a line: `a w:b w:c *d` is the loose tab a,
 * b and c in the group w, and the private tab d.
 */
class TabGroupsTest {

    private fun tab(word: String): BrowserTab {
        val id = word.substringAfter(':').removePrefix("*")
        return BrowserTab(id = id, isPrivate = '*' in word, groupId = word.substringBefore(':', "").ifEmpty { null })
    }

    private fun content(line: String, collapsed: String = ""): GroupedTabs {
        val tabs = line.split(' ').map(::tab)
        val groups = tabs.mapNotNull { it.groupId }.distinct()
        return GroupedTabs(tabs, groups.map { TabGroup(it, name = "Group $it", isCollapsed = it in collapsed.split(' ')) })
    }

    private fun GroupedTabs.line() = tabs.joinToString(" ") { tab ->
        (tab.groupId?.let { "$it:" } ?: "") + (if (tab.isPrivate) "*" else "") + tab.id
    }

    private fun List<TabRow>.line() = joinToString(" ") { row ->
        when (row) {
            is TabRow.Heading -> "[${row.group.id} ${row.tabCount}${if (row.isPrivate) " private" else ""}]"
            is TabRow.Tab -> row.tab.id
        }
    }

    private fun assertHolds(content: GroupedTabs, step: String = "") {
        val shown = "$step: ${content.line()} with ${content.groups.map { it.id }}"
        val order = content.tabs.map { it.groupId }
        val runs = order.filterIndexed { i, id -> id != null && (i == 0 || order[i - 1] != id) }
        assertEquals("A group's tabs are neighbours, and groups are listed as shown. $shown", content.groups.map { it.id }, runs)
        assertEquals("One group per id. $shown", runs.distinct(), runs)
        content.groups.forEach { group ->
            val kinds = content.tabsIn(group.id).map { it.isPrivate }.distinct()
            assertEquals("Private or ordinary, never both, never empty. $shown", 1, kinds.size)
        }
        assertEquals("No tab twice. $shown", content.tabs.map { it.id }.distinct().size, content.tabs.size)
    }

    // --- putting right what is broken ---

    @Test
    fun tidied_whatIsInOrder_staysAsItIs() {
        val content = content("a w:b w:c d x:e")
        assertEquals(content, TabGroups.tidied(content))
    }

    @Test
    fun tidied_gathersAGroupsTabs_whereTheFirstOfThemIs() {
        val tidy = TabGroups.tidied(content("a w:b c x:d w:e x:f g"))
        assertEquals("a w:b w:e c x:d x:f g", tidy.line())
        assertHolds(tidy)
    }

    @Test
    fun tidied_aTabOfAGroupThatIsNotThere_isLoose_andAGroupWithoutTabsIsGone() {
        val broken = GroupedTabs(listOf(tab("a"), tab("gone:b")), listOf(TabGroup("empty")))
        val tidy = TabGroups.tidied(broken)
        assertEquals("a b", tidy.line())
        assertTrue(tidy.groups.isEmpty())
    }

    @Test
    fun tidied_neverMixesPrivateAndOrdinaryTabs() {
        assertEquals("w:a w:c *b", TabGroups.tidied(content("w:a w:*b w:c")).line())
        assertEquals("w:*a w:*c b", TabGroups.tidied(content("w:*a w:b w:*c")).line())
    }

    @Test
    fun tidied_groupsOfTheSameId_areOne_theFirst() {
        val broken = GroupedTabs(listOf(tab("w:a")), listOf(TabGroup("w", "First"), TabGroup("w", "Second")))
        assertEquals(listOf("First"), TabGroups.tidied(broken).groups.map { it.name })
    }

    // --- opening ---

    @Test
    fun open_aTabAPageOpened_joinsItsOpenersGroup_besideIt() {
        val content = content("a w:b w:c d")
        assertEquals("a w:b w:new w:c d", TabGroups.open(content, tab("new"), "b", openerTabId = "b").line())
        // Also with new tabs opening at the end of the list
        assertEquals("a w:b w:new w:c d", TabGroups.open(content, tab("new"), afterTabId = null, openerTabId = "b").line())
        assertEquals("a w:b w:c w:new d", TabGroups.open(content, tab("new"), "c", openerTabId = "c").line())
    }

    /** With the tab [id] opened in the background from a page in [opener]. */
    private fun GroupedTabs.link(id: String, opener: String, nextToCurrent: Boolean): GroupedTabs {
        val link = this@TabGroupsTest.tab(id).copy(openedFromTabId = opener)
        return TabGroups.open(this, link, opener.takeIf { nextToCurrent }, openerTabId = opener)
    }

    @Test
    fun open_linksInTheBackground_standInTheOrderTheyWereOpened() {
        var atTheEnd = content("a w:b w:c d")
        var nextToCurrent = atTheEnd
        for (id in listOf("1", "2", "3", "4")) {
            atTheEnd = atTheEnd.link(id, "b", nextToCurrent = false)
            nextToCurrent = nextToCurrent.link(id, "b", nextToCurrent = true)
        }
        assertEquals("a w:b w:c w:1 w:2 w:3 w:4 d", atTheEnd.line())
        assertEquals("a w:b w:1 w:2 w:3 w:4 w:c d", nextToCurrent.line())
    }

    @Test
    fun open_linksNextToTheirOpener_goAfterThoseThatStillFollowIt() {
        val content = content("w:a w:b").link("1", "a", true).link("2", "a", true)
        val further = content.link("x", "1", true)
        assertEquals("w:a w:1 w:x w:2 w:b", further.line())
        assertEquals("Those opened from them count", "w:a w:1 w:x w:2 w:3 w:b", further.link("3", "a", true).line())

        val moved = TabGroups.move(content, "2", TabSlot("w"))
        assertEquals("One moved away doesn't", "w:a w:1 w:3 w:b w:2", moved.link("3", "a", true).line())

        val inFront = TabGroups.open(content, tab("p").copy(openerTabId = "a"), "a", openerTabId = "a")
        assertEquals("One shown at once is beside its opener, and counts", "w:a w:p w:1 w:2 w:3 w:b", inFront.link("3", "a", true).line())

        val restarted = content.copy(tabs = content.tabs.map { it.asSaved() })
        assertEquals("Not known any more after a restart: beside it", "w:a w:3 w:1 w:2 w:b", restarted.link("3", "a", true).line())
    }

    @Test
    fun open_linksFromATabInNoGroup_goWhereTheyWentBeforeGroups() {
        val content = content("a w:b w:c")
        assertEquals("a 2 1 w:b w:c", content.link("1", "a", true).link("2", "a", true).line())
        assertEquals("a w:b w:c 1 2", content.link("1", "a", false).link("2", "a", false).line())
        assertEquals("Nor do private ones join", "a w:b w:c *2 *1", content.link("*1", "b", true).link("*2", "b", true).line())
    }

    @Test
    fun open_anyOtherTab_staysOut_andNeverLandsInsideAGroup() {
        val content = content("a w:b w:c d")
        assertEquals("a w:b w:c new d", TabGroups.open(content, tab("new"), afterTabId = "b").line())
        assertEquals("a new w:b w:c d", TabGroups.open(content, tab("new"), afterTabId = "a").line())
        assertEquals("a w:b w:c d new", TabGroups.open(content, tab("new")).line())
        // An opener in no group: beside it, or at the end, as before groups
        assertEquals("a new w:b w:c d", TabGroups.open(content, tab("new"), "a", openerTabId = "a").line())
        assertEquals("a w:b w:c d new", TabGroups.open(content, tab("new"), null, openerTabId = "a").line())
    }

    @Test
    fun open_aPrivateTabFromAnOrdinaryGroup_staysOut() {
        assertEquals("w:a w:b *new", TabGroups.open(content("w:a w:b"), tab("*new"), "a", openerTabId = "a").line())
        assertEquals("w:*a w:*new w:*b", TabGroups.open(content("w:*a w:*b"), tab("*new"), "a", openerTabId = "a").line())
    }

    // --- closing and reopening ---

    @Test
    fun close_theLastTabOfAGroup_endsTheGroup() {
        val content = content("a w:b w:c")
        val one = TabGroups.close(content, "b")
        assertEquals("a w:c", one.line())
        assertEquals(listOf("w"), one.groups.map { it.id })
        val none = TabGroups.close(one, "c")
        assertEquals("a", none.line())
        assertTrue(none.groups.isEmpty())
    }

    @Test
    fun reopen_goesBackToItsPlaceInItsGroup_whereverThatStands() {
        val work = TabGroup("w", "Its old name", "rose")
        for (line in listOf("a w:b w:d", "w:b w:d a")) {
            fun reopened(place: Int) = TabGroups.reopen(content(line), tab("c"), 2, work, place)
            assertEquals(line.replace("w:d", "w:c w:d"), reopened(1).line())
            assertEquals(line.replace("w:b", "w:c w:b"), reopened(0).line())
            assertEquals("Fewer are left", line.replace("w:d", "w:d w:c"), reopened(9).line())
            assertEquals("Damaged", line.replace("w:d", "w:d w:c"), reopened(Int.MAX_VALUE).line())
            assertEquals("The group is as it is now", listOf(TabGroup("w", "Group w")), reopened(1).groups)
        }
        assertTrue(TabGroups.reopen(content("w:b", collapsed = "w"), tab("c"), 0, work, 1).groups.single().isCollapsed)
    }

    @Test
    fun reopen_withItsGroupGone_bringsItBack_andSplitsNoOther() {
        val work = TabGroup("w", "Work", "teal", isCollapsed = true)
        val back = TabGroups.reopen(content("a x:b x:c d"), tab("back"), 2, work, 3)
        assertEquals("a x:b x:c w:back d", back.line())
        assertEquals("Expanded, to show what came back", listOf(TabGroup("x", "Group x"), TabGroup("w", "Work", "teal")), back.groups)
        assertEquals("The next one finds it", "a x:b x:c w:next w:back d", TabGroups.reopen(back, tab("next"), 0, work, 0).line())
        assertHolds(back)
    }

    @Test
    fun reopen_aTabThatWasInNone_goesBackThere_andSplitsNoGroup() {
        val content = content("a w:b w:c d")
        assertEquals("a w:b w:c back d", TabGroups.reopen(content, tab("back"), 2).line())
        assertEquals("back a w:b w:c d", TabGroups.reopen(content, tab("back"), 0).line())
        assertEquals("a back w:b w:c d", TabGroups.reopen(content, tab("back"), 1).line())
    }

    // --- moving a tab ---

    @Test
    fun move_into_outOf_andWithinAGroup() {
        val content = content("a w:b w:c d")
        assertEquals("w:b w:a w:c d", TabGroups.move(content, "a", TabSlot("w", beforeTabId = "c")).line())
        assertEquals("w:b w:c w:a d", TabGroups.move(content, "a", TabSlot("w")).line())
        assertEquals("a w:c d b", TabGroups.move(content, "b", TabSlot()).line())
        assertEquals("b a w:c d", TabGroups.move(content, "b", TabSlot(beforeTabId = "a")).line())
        assertEquals("a w:c w:b d", TabGroups.move(content, "b", TabSlot("w")).line())
        assertEquals("a w:c w:b d", TabGroups.move(content, "c", TabSlot("w", beforeTabId = "b")).line())
    }

    @Test
    fun move_toWhereItIs_changesNothingButItsGroup() {
        val content = content("a w:b w:c d")
        assertEquals(content, TabGroups.move(content, "b", TabSlot("w", beforeTabId = "b")))
        assertEquals(content, TabGroups.move(content, "b", TabSlot("w", beforeTabId = "c")))
        assertEquals(content, TabGroups.move(content, "a", TabSlot(beforeTabId = "b")))
        assertEquals("a w:b c d", TabGroups.move(content, "c", TabSlot(beforeTabId = "c")).line())
    }

    @Test
    fun move_aLooseTabBetweenTwoOfAGroup_putsItAfterTheGroup() {
        assertEquals("w:b w:c a d", TabGroups.move(content("a w:b w:c d"), "a", TabSlot(beforeTabId = "c")).line())
    }

    @Test
    fun move_whereItCanNotGo_changesNothing() {
        val content = content("*a w:b w:c x:*d")
        assertEquals(content, TabGroups.move(content, "a", TabSlot("w")))
        assertEquals(content, TabGroups.move(content, "b", TabSlot("x")))
        assertEquals(content, TabGroups.move(content, "b", TabSlot("gone")))
        assertEquals(content, TabGroups.move(content, "gone", TabSlot()))
        assertEquals("w:b w:c x:*a x:*d", TabGroups.move(content, "a", TabSlot("x", beforeTabId = "d")).line())
    }

    @Test
    fun move_theOnlyTabOfAGroup_outOfIt_endsTheGroup_butWithinItKeepsIt() {
        val content = content("a w:b c")
        assertTrue(TabGroups.move(content, "b", TabSlot()).groups.isEmpty())
        assertEquals(content, TabGroups.move(content, "b", TabSlot("w")))
    }

    // --- moving a group ---

    @Test
    fun moveGroup_takesAllItsTabs_andSplitsNoOtherGroup() {
        val content = content("a w:b w:c d x:e x:f")
        assertEquals("w:b w:c a d x:e x:f", TabGroups.moveGroup(content, "w", "a").line())
        assertEquals("a d w:b w:c x:e x:f", TabGroups.moveGroup(content, "w", "f").line())
        assertEquals("a d x:e x:f w:b w:c", TabGroups.moveGroup(content, "w", null).line())
        assertEquals(content, TabGroups.moveGroup(content, "w", "c"))
        assertEquals(content, TabGroups.moveGroup(content, "gone", "a"))
        assertEquals(listOf("x", "w"), TabGroups.moveGroup(content, "x", "a").groups.map { it.id })
    }

    // --- one step at a time ---

    @Test
    fun step_goesPastTabs_intoAnOpenGroup_throughIt_andOutAgain() {
        var content = content("a b w:c w:d e")
        val seen = generateSequence { TabGroups.step(content, "a", 1).also { content = it }.line() }.take(6).toList()
        assertEquals(
            listOf("b a w:c w:d e", "b w:a w:c w:d e", "b w:c w:a w:d e", "b w:c w:d w:a e", "b w:c w:d a e", "b w:c w:d e a"),
            seen
        )
        assertEquals("At the end it stays", content, TabGroups.step(content, "a", 1))

        val back = generateSequence { TabGroups.step(content, "a", -1).also { content = it }.line() }.take(7).toList()
        assertEquals(
            listOf(
                "b w:c w:d a e", "b w:c w:d w:a e", "b w:c w:a w:d e", "b w:a w:c w:d e", "b a w:c w:d e", "a b w:c w:d e", "a b w:c w:d e"
            ),
            back
        )
    }

    @Test
    fun step_passesACollapsedGroup_andOneItCanNotBeIn_asAWhole() {
        assertEquals("w:b w:c a d", TabGroups.step(content("a w:b w:c d", collapsed = "w"), "a", 1).line())
        assertEquals("a d w:b w:c", TabGroups.step(content("a w:b w:c d", collapsed = "w"), "d", -1).line())
        assertEquals("w:*b w:*c a d", TabGroups.step(content("a w:*b w:*c d"), "a", 1).line())
        assertEquals("a d w:*b w:*c", TabGroups.step(content("a w:*b w:*c d"), "d", -1).line())
    }

    @Test
    fun step_inACollapsedGroup_goesPastTheTabsItHides() {
        val content = content("a w:b w:c w:d w:e f", collapsed = "w")
        fun step(id: String, delta: Int, vararg onScreen: String) = TabGroups.step(content, id, delta, onScreen.toList()).line()
        assertEquals("a c w:b w:d w:e f", step("c", -1, "c"))
        assertEquals("a w:b w:d w:e c f", step("c", 1, "c"))
        assertEquals("a w:c w:d w:e w:b f", step("b", 1, "b", "e"))
        assertEquals("a w:e w:b w:c w:d f", step("e", -1, "b", "e"))
        assertEquals("a b w:c w:d w:e f", step("b", -1, "b", "e"))
    }

    @Test
    fun step_betweenTwoGroups_leavesTheOne_beforeItEntersTheOther() {
        val out = TabGroups.step(content("w:a w:b x:c"), "b", 1)
        assertEquals("w:a b x:c", out.line())
        assertEquals("w:a x:b x:c", TabGroups.step(out, "b", 1).line())
    }

    @Test
    fun stepGroup_goesPastOneTabOrOneGroup() {
        val content = content("a w:b w:c x:d x:e f")
        assertEquals("a x:d x:e w:b w:c f", TabGroups.stepGroup(content, "w", 1).line())
        assertEquals("w:b w:c a x:d x:e f", TabGroups.stepGroup(content, "w", -1).line())
        assertEquals("a x:d x:e w:b w:c f", TabGroups.stepGroup(content, "x", -1).line())
        assertEquals("a w:b w:c f x:d x:e", TabGroups.stepGroup(content, "x", 1).line())
        val first = TabGroups.stepGroup(content, "w", -1)
        assertEquals(first, TabGroups.stepGroup(first, "w", -1))
        val last = TabGroups.stepGroup(content, "x", 1)
        assertEquals(last, TabGroups.stepGroup(last, "x", 1))
    }

    // --- making and changing groups ---

    @Test
    fun create_takesTheTabWhereItIs_orOutOfTheMiddleOfItsGroup() {
        val new = TabGroup("new")
        assertEquals("a new:b c", TabGroups.create(content("a b c"), new, "b").line())
        assertEquals("w:a w:c new:b d", TabGroups.create(content("w:a w:b w:c d"), new, "b").line())
        assertEquals("new:a w:b", TabGroups.create(content("w:a w:b"), new, "a").line())
        assertTrue("No tab, no group", TabGroups.create(content("a"), new, "gone").groups.isEmpty())
    }

    @Test
    fun add_putsATabLast_andRemove_takesItOutBesideTheGroup() {
        val content = content("a w:b w:c w:d e")
        assertEquals("w:b w:c w:d w:a e", TabGroups.add(content, "a", "w").line())
        assertEquals(content, TabGroups.add(content, "b", "w"))
        assertEquals("a b w:c w:d e", TabGroups.remove(content, "b").line())
        assertEquals("a w:b w:d c e", TabGroups.remove(content, "c").line())
        assertEquals("a w:b w:c d e", TabGroups.remove(content, "d").line())
        assertEquals(content, TabGroups.remove(content, "a"))
    }

    @Test
    fun regrouped_isTheOneTabPutIntoAGroup_orTakenOut() {
        val before = content("a w:b w:c x:d e")
        fun regrouped(after: GroupedTabs) = TabGroups.regrouped(before.tabs, after.tabs)
        assertEquals("a", regrouped(TabGroups.add(before, "a", "w")))
        assertEquals("d", regrouped(TabGroups.add(before, "d", "w")))
        assertEquals("b", regrouped(TabGroups.remove(before, "b")))
        assertEquals("c", regrouped(TabGroups.create(before, TabGroup("n"), "c")))
        assertEquals("Its group's only tab, so it is one that left", "d", regrouped(TabGroups.ungroup(before, "x")))
        // Other places, other tabs, or several at once
        assertNull(regrouped(before))
        assertNull(regrouped(TabGroups.moveGroup(before, "w", null)))
        assertNull(regrouped(TabGroups.close(before, "b")))
        assertNull(regrouped(TabGroups.open(before, tab("n"), openerTabId = "b")))
        assertNull(regrouped(TabGroups.ungroup(before, "w")))
    }

    @Test
    fun ungroup_leavesTheTabsWhereTheyAre() {
        val loose = TabGroups.ungroup(content("a w:b w:c x:d"), "w")
        assertEquals("a b c x:d", loose.line())
        assertEquals(listOf("x"), loose.groups.map { it.id })
    }

    @Test
    fun change_isOfThatGroupOnly() {
        val changed = TabGroups.change(content("w:a x:b"), "w") { it.copy(id = "other", name = "Work", isCollapsed = true) }
        assertEquals(listOf(TabGroup("w", "Work", isCollapsed = true), TabGroup("x", "Group x")), changed.groups)
    }

    // --- what shows ---

    @Test
    fun rows_haveAHeadingPerGroup_andACollapsedOneShowsOnlyItsTabsOnScreen() {
        assertEquals("a [w 2] b c [x 1 private] d", TabGroups.rows(content("a w:b w:c x:*d"), emptyList()).line())
        val collapsed = content("a w:b w:c w:d x:e", collapsed = "w x")
        assertEquals("a [w 3] [x 1]", TabGroups.rows(collapsed, listOf("a")).line())
        assertEquals("a [w 3] c [x 1] e", TabGroups.rows(collapsed, listOf("e", "c")).line())
        assertTrue(TabGroups.isHidden(collapsed, "b", listOf("c")))
        assertFalse(TabGroups.isHidden(collapsed, "c", listOf("c")))
        assertFalse(TabGroups.isHidden(collapsed, "a", emptyList()))
    }

    @Test
    fun rows_ofTwoGroupsSideBySide_eachHaveTheirHeading() {
        assertEquals("[w 1] a [x 1] b", TabGroups.rows(content("w:a x:b"), emptyList()).line())
    }

    // --- names and colours ---

    @Test
    fun aName_isTrimmed_mayBeEmpty_andIsNotCutInsideACharacter() {
        assertEquals("Work", TabGroups.groupName("  Work \n"))
        assertEquals("", TabGroups.groupName("   "))
        assertEquals(TabGroups.MAX_NAME, TabGroups.groupName("x".repeat(100)).length)
        val emoji = "x".repeat(TabGroups.MAX_NAME - 1) + "\uD83D\uDE80"
        assertEquals("x".repeat(TabGroups.MAX_NAME - 1), TabGroups.groupName(emoji))
    }

    @Test
    fun aName_ofNothingToSee_isEmpty() {
        val unseen = listOf("\u200B", "\u200B \u200D", "\u00A0", "\u2060\uFEFF", "\u00AD", "\u202E", "\u3164", "\u2800", "\uFE0F", "\u0007")
        for (name in unseen) assertEquals(name.map { "%04X".format(it.code) }.toString(), "", TabGroups.groupName(name))
        // What steers the characters around it stays with them: a family is one picture, and Persian needs its joiners
        for (name in listOf("\uD83D\uDC68\u200D\uD83D\uDC67", "\u0645\u06CC\u200C\u062E\u0648\u0627\u0647\u0645", "\u0995\u09BF", "!", "\u2764\uFE0F")) {
            assertEquals(name, TabGroups.groupName(name))
        }
    }

    @Test
    fun theInitial_isOneCharacterAsTheEyeCountsThem() {
        assertEquals("W", TabGroup("g", "work").initial)
        assertEquals("\uD83D\uDE80", TabGroup("g", "\uD83D\uDE80 launch").initial)
        assertNull(TabGroup("g", " ").initial)
    }

    @Test
    fun aGroupWithoutAName_isCalledByItsColour() {
        assertEquals("Blue group", TabGroup("g", colorKey = "blue").displayName)
        assertEquals("blue group", TabGroup("g", colorKey = "blue").phrase)
        assertEquals("Grey group", TabGroup("g", name = " ", colorKey = "a later version's").displayName)
        assertEquals("Work", TabGroup("g", "Work", "blue").displayName)
        assertEquals("group \u201cWork\u201d", TabGroup("g", "Work", "blue").phrase)
    }

    @Test
    fun theGroupsOffered_areTheOthersOfItsKind() {
        val content = content("a w:b x:c y:*d *e")
        fun offered(id: String) = TabGroups.choicesFor(content, content.tab(id)!!).map { it.id }
        assertEquals(listOf("w", "x"), offered("a"))
        assertEquals(listOf("x"), offered("b"))
        assertEquals(listOf("y"), offered("e"))
        assertEquals(emptyList<String>(), offered("d"))
    }

    @Test
    fun aNewGroup_takesTheColourUsedLeast() {
        assertEquals(TabGroupColors.keys.first(), TabGroupColors.next(emptyList()))
        val all = TabGroupColors.keys.map { TabGroup(it, colorKey = it) }
        TabGroupColors.keys.indices.forEach { i ->
            assertEquals(TabGroupColors.keys[i], TabGroupColors.next(all.take(i)))
        }
        assertEquals(TabGroupColors.keys.first(), TabGroupColors.next(all))
        assertEquals("A colour of a later version counts as grey", "grey", TabGroupColors.resolve("gold"))
    }

    // --- any sequence of them ---

    @Test
    fun anySequenceOfActions_keepsTheRules_andLosesNoTab() {
        repeat(400) { seed ->
            val random = Random(seed)
            var next = 0
            var content = GroupedTabs(listOf(BrowserTab("t${next++}")))
            repeat(80) { count ->
                val ids = content.tabs.map { it.id }
                val tabId = (ids + "gone").random(random)
                val otherId = (ids + "gone").random(random)
                val groupId = (content.groups.map { it.id } + "gone").random(random)
                val delta = if (random.nextBoolean()) 1 else -1
                val fresh = BrowserTab(
                    id = "t$next",
                    openedFromTabId = tabId.takeIf { random.nextBoolean() },
                    isPrivate = random.nextInt(4) == 0
                )
                val before = content
                var expected = ids.toSet()
                val action = random.nextInt(14)
                content = when (action) {
                    0, 1 -> TabGroups.open(content, fresh, tabId).also { next++; expected = expected + fresh.id }
                    2, 3 -> TabGroups.open(content, fresh, tabId.takeIf { random.nextBoolean() }, openerTabId = tabId)
                        .also { next++; expected = expected + fresh.id }
                    4 -> TabGroups.close(content, tabId).also { expected = expected - tabId }
                    5 -> TabGroups.reopen(content, fresh, random.nextInt(-2, 20), TabGroup(groupId).takeIf { random.nextInt(4) > 0 }, random.nextInt(-2, 9))
                        .also { next++; expected = expected + fresh.id }
                    6 -> TabGroups.move(content, tabId, TabSlot(groupId.takeIf { random.nextBoolean() }, otherId.takeIf { random.nextInt(4) > 0 }))
                    7 -> TabGroups.moveGroup(content, groupId, otherId.takeIf { random.nextInt(4) > 0 })
                    8 -> TabGroups.step(content, tabId, delta, onScreen = ids.shuffled(random).take(2))
                    9 -> TabGroups.stepGroup(content, groupId, delta)
                    10 -> TabGroups.create(content, TabGroup("g${next++}", isCollapsed = random.nextBoolean()), tabId)
                    11 -> TabGroups.add(content, tabId, groupId)
                    12 -> TabGroups.remove(content, tabId)
                    else -> if (random.nextInt(4) == 0) {
                        TabGroups.ungroup(content, groupId)
                    } else {
                        TabGroups.change(content, groupId) { it.copy(isCollapsed = !it.isCollapsed) }
                    }
                }
                val step = "seed $seed, step $count, action $action on $tabId/$groupId, from ${before.line()}"
                assertHolds(content, step)
                assertEquals("No tab lost or made up. $step", expected, content.tabs.map { it.id }.toSet())
                assertEquals("Tidying changes nothing more. $step", content, TabGroups.tidied(content))
                val privacy = before.tabs.associate { it.id to it.isPrivate }
                content.tabs.forEach { assertEquals(step, privacy[it.id] ?: fresh.isPrivate, it.isPrivate) }

                // What shows: each heading once, above its tabs, and nothing but hidden tabs missing
                val onScreen = content.tabs.map { it.id }.shuffled(random).take(2)
                val rows = TabGroups.rows(content, onScreen)
                assertEquals(step, content.groups.map { it.id }, rows.filterIsInstance<TabRow.Heading>().map { it.group.id })
                assertEquals(
                    step,
                    content.tabs.map { it.id }.filterNot { TabGroups.isHidden(content, it, onScreen) },
                    rows.filterIsInstance<TabRow.Tab>().map { it.tab.id }
                )
                rows.forEachIndexed { i, row ->
                    if (row is TabRow.Tab && row.group != null) {
                        val above = rows[i - 1]
                        val aboveGroup = (above as? TabRow.Heading)?.group ?: (above as TabRow.Tab).group
                        assertEquals("Under its heading. $step", row.group, aboveGroup)
                    }
                }
            }
        }
    }

    @Test
    fun aStepOfATabOnScreen_alwaysShows_unlessItIsAtTheEnd() {
        repeat(300) { seed ->
            val random = Random(seed)
            val words = (0 until random.nextInt(2, 9)).map { i -> listOf("", "w:", "x:", "y:").random(random) + "t$i" }
            val content = TabGroups.tidied(content(words.joinToString(" "), collapsed = "w x"))
            val onScreen = content.tabs.map { it.id }.shuffled(random).take(2)
            onScreen.forEach { id ->
                for (delta in listOf(1, -1)) {
                    val stepped = TabGroups.step(content, id, delta, onScreen)
                    val last = if (delta > 0) content.tabs.last() else content.tabs.first()
                    val step = "seed $seed, $id by $delta in ${content.line()} with $onScreen"
                    if (last.id == id && last.groupId == null) {
                        assertEquals(step, content, stepped)
                    } else {
                        assertNotEquals(step, TabGroups.rows(content, onScreen).line(), TabGroups.rows(stepped, onScreen).line())
                    }
                }
            }
        }
    }

    @Test
    fun aStepAndAStepBack_leaveATabWhereItWas() {
        repeat(300) { seed ->
            val random = Random(seed)
            val words = (0 until random.nextInt(2, 9)).map { i -> listOf("", "w:", "x:", "y:").random(random) + "t$i" }
            val content = TabGroups.tidied(content(words.joinToString(" "), collapsed = "x"))
            content.tabs.forEach { tab ->
                // Out of a collapsed group there is no step back into it
                val group = content.groupOf(tab.id)
                val leavesForGood = group != null && (group.isCollapsed || content.tabsIn(group.id).size == 1)
                val stepped = TabGroups.step(content, tab.id, 1)
                if (stepped != content && !leavesForGood) {
                    assertEquals("${tab.id} in ${content.line()} via ${stepped.line()}", content, TabGroups.step(stepped, tab.id, -1))
                }
            }
        }
    }
}
