package com.rembrowser.rembrowse.ui.components

import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.GroupedTabs
import com.rembrowser.rembrowse.model.TabGroup
import com.rembrowser.rembrowse.model.TabGroups
import com.rembrowser.rembrowse.model.TabRow
import com.rembrowser.rembrowse.model.TabSlot
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Where letting go on the rail puts a tab or a group. The list is written as in TabGroupsTest
 * (`a w:b w:c *d`: b and c in the group w, d private); each of its lines is 48 tall with 2 between
 * two of them, so the line n is from 50n to 50n + 48.
 */
class RailDropTest {

    private fun content(line: String, collapsed: String = ""): GroupedTabs {
        val tabs = line.split(' ').map { word ->
            val id = word.substringAfter(':').removePrefix("*")
            BrowserTab(id = id, isPrivate = '*' in word, groupId = word.substringBefore(':', "").ifEmpty { null })
        }
        val groups = tabs.mapNotNull { it.groupId }.distinct()
        return GroupedTabs(tabs, groups.map { TabGroup(it, isCollapsed = it in collapsed.split(' ')) })
    }

    private fun GroupedTabs.line() = tabs.joinToString(" ") { tab ->
        (tab.groupId?.let { "$it:" } ?: "") + (if (tab.isPrivate) "*" else "") + tab.id
    }

    private fun lines(content: GroupedTabs, onScreen: String = "", inSight: IntRange? = null): List<RailLine> =
        TabGroups.rows(content, onScreen.split(' '))
            .mapIndexed { i, row -> RailLine(row, top = i * 50f, bottom = i * 50f + 48f) }
            .let { if (inSight == null) it else it.slice(inSight) }

    private val String.dragged: DraggedItem
        get() = if (startsWith("[")) DraggedItem.Group(removeSurrounding("[", "]")) else DraggedItem.Tab(this)

    /** The list after letting go of [what] (a tab, or a group in brackets) at [y]; null for no change. */
    private fun GroupedTabs.after(what: String, y: Float, onScreen: String = "", inSight: IntRange? = null): String? {
        val drop = railDropAt(y, lines(this, onScreen, inSight), this, what.dragged) ?: return null
        return when (val item = what.dragged) {
            is DraggedItem.Tab -> TabGroups.move(this, item.tabId, drop.slot)
            is DraggedItem.Group -> TabGroups.moveGroup(this, item.groupId, drop.slot.beforeTabId)
        }.line()
    }

    private fun GroupedTabs.lineAt(what: String, y: Float, onScreen: String = ""): Float? =
        railDropAt(y, lines(this, onScreen), this, what.dragged)?.lineY

    // --- loose tabs ---

    @Test
    fun aTab_goesBeforeOrAfterTheOneUnderIt_byTheHalfThePointerIsOn() {
        val content = content("a b c d")
        assertEquals("d a b c", content.after("d", 10f))
        assertEquals("a d b c", content.after("d", 40f))
        assertEquals("a d b c", content.after("d", 60f))
        assertEquals("a b d c", content.after("d", 90f))
    }

    @Test
    fun theLine_isBetweenTheTwoTabs_whicheverOfThemIsUnderThePointer() {
        val content = content("a b c d")
        assertEquals(49f, content.lineAt("d", 40f))
        assertEquals(49f, content.lineAt("d", 60f))
        assertEquals("At the top of the list", 0f, content.lineAt("d", 10f))
        assertEquals("At its end", 198f, content.lineAt("a", 190f))
    }

    @Test
    fun whereItIsAlready_nothingWouldHappen_andNoLineShows() {
        val content = content("a b c")
        for (y in listOf(30f, 60f, 90f, 110f)) assertNull("At $y", content.after("b", y))
        assertNull("The last tab, dropped below the list", content.after("c", 500f))
    }

    @Test
    fun belowTheList_itGoesToTheEnd_andAboveItNothingHappens() {
        val content = content("a b c")
        assertEquals("a c b", content.after("b", 900f))
        assertEquals("With a line under the last tab", 148f, content.lineAt("b", 900f))
        assertNull("On the menu button, or a pinned site", content.after("b", -200f))
        assertNull(content.after("b", -13f))
        assertEquals("A slip off its edge is still at the first tab", "b a c", content.after("b", -10f))
        assertNull("Nothing in sight to drop on", railDropAt(10f, emptyList(), content, DraggedItem.Tab("a")))
    }

    // --- into, within and out of a group ---

    // Lines: 0 a, 1 [w], 2 b, 3 c, 4 d
    private val open = content("a w:b w:c d")

    @Test
    fun onATabOfAnOpenGroup_itGoesIntoTheGroup_besideThatTab() {
        assertEquals("w:a w:b w:c d", open.after("a", 110f))
        assertEquals("w:b w:a w:c d", open.after("a", 140f))
        assertEquals("a w:b w:c w:d", open.after("d", 190f))
        assertEquals("At the end of the group, which the line shows", 199f, open.lineAt("d", 190f))
    }

    @Test
    fun onAnOpenGroupsHeading_itIsTheFirstInTheGroup_andAtItsUpperEdgeInFrontOfIt() {
        assertEquals("a w:d w:b w:c", open.after("d", 75f))
        assertEquals("a w:d w:b w:c", open.after("d", 95f))
        assertEquals("Under the heading", 99f, open.lineAt("d", 75f))
        assertEquals("a d w:b w:c", open.after("d", 55f))
        assertEquals("Over the heading", 49f, open.lineAt("d", 55f))
    }

    @Test
    fun withinItsGroup_aTabChangesPlaces() {
        assertEquals("a w:c w:b d", open.after("b", 190f))
        assertEquals("a w:c w:b d", open.after("c", 110f))
        assertNull("Where it is", open.after("c", 140f))
    }

    @Test
    fun outOfItsGroup_aboveTheHeadingOrBelowTheLastTab() {
        assertEquals("a b w:c d", open.after("b", 40f))
        assertEquals("a b w:c d", open.after("b", 55f))
        assertEquals("a w:b c d", open.after("c", 210f))
        assertEquals("a w:c d b", open.after("b", 240f))
    }

    @Test
    fun outOfAGroupThatIsLast_belowTheList() {
        val content = content("a w:b w:c")
        assertNull("The last tab's lower half is still the group's end", content.after("c", 190f))
        assertEquals("a w:b c", content.after("c", 210f))
        assertEquals("w:b w:c a", content.after("a", 210f))
        assertEquals("w:b w:c w:a", content.after("a", 190f))
    }

    @Test
    fun aGroupsOnlyTab_takenOut_leavesNoGroupBehind() {
        val content = content("a w:b c")
        assertEquals("a b c", content.after("b", 40f))
        assertNull("On its own heading it stays", content.after("b", 75f))
    }

    @Test
    fun betweenTwoGroups_atTheSecondOnesUpperEdge() {
        // 0 [w], 1 a, 2 [x], 3 b, 4 c
        val content = content("w:a x:b c")
        assertEquals("w:a c x:b", content.after("c", 105f))
        assertEquals("w:a w:c x:b", content.after("c", 90f))
        assertEquals("w:a x:c x:b", content.after("c", 125f))
    }

    // --- a collapsed group ---

    // Lines: 0 a, 1 [w], 2 d
    private val collapsed = content("a w:b w:c d", collapsed = "w")

    @Test
    fun onACollapsedGroupsHeading_itGoesToTheGroupsEnd_andTheHeadingAloneShowsIt() {
        val drop = railDropAt(75f, lines(collapsed), collapsed, DraggedItem.Tab("d"))
        assertNotNull(drop)
        assertEquals(TabSlot(groupId = "w"), drop?.slot)
        assertNull("Its place is out of sight, so no line", drop?.lineY)
        assertEquals("a w:b w:c w:d", collapsed.after("d", 75f))
        assertEquals("w:b w:c w:a d", collapsed.after("a", 75f))
    }

    @Test
    fun atACollapsedGroupsEdges_itGoesInFrontOfItOrBehindIt() {
        assertEquals("a d w:b w:c", collapsed.after("d", 55f))
        assertEquals("w:b w:c a d", collapsed.after("a", 95f))
        assertEquals(99f, collapsed.lineAt("a", 95f))
    }

    @Test
    fun withATabOfItOnScreen_theHeadingsLowerEdgeIsInsideTheGroup() {
        // 0 a, 1 [w], 2 b (on screen in a pane), 3 d; c is out of sight
        assertEquals("a w:b w:c w:d", collapsed.after("d", 95f, onScreen = "b"))
        assertEquals("a w:d w:b w:c", collapsed.after("d", 105f, onScreen = "b"))
        assertEquals("Right after the tab in sight", "a w:b w:d w:c", collapsed.after("d", 140f, onScreen = "b"))
    }

    // --- private and ordinary tabs ---

    @Test
    fun overAGroupItCantBeIn_aTabGoesBeforeOrAfterAllOfIt() {
        // 0 [w], 1 b, 2 c, 3 *p
        val content = content("w:b w:c *p")
        assertEquals("*p w:b w:c", content.after("p", 20f))
        assertEquals("*p w:b w:c", content.after("p", 70f))
        assertNull("The lower half of the group: after it, where it is", content.after("p", 80f))
        assertEquals("Over the whole group", 0f, content.lineAt("p", 70f))
        // 0 a, 1 [v], 2 *p
        val private = content("a v:*p")
        assertEquals("v:*p a", private.after("a", 140f))
        assertNull(private.after("a", 60f))
    }

    // --- a group ---

    @Test
    fun aGroup_goesBeforeOrAfterATab_orAnotherGroupAsAWhole() {
        // 0 a, 1 [w], 2 b, 3 c, 4 [x], 5 d, 6 e, 7 f
        val content = content("a w:b w:c x:d x:e f")
        assertEquals("w:b w:c a x:d x:e f", content.after("[w]", 10f))
        assertEquals("a x:d x:e w:b w:c f", content.after("[w]", 310f))
        assertNull("The upper half of the next group: where it is", content.after("[w]", 215f))
        assertEquals("a x:d x:e w:b w:c f", content.after("[x]", 105f))
        assertEquals("a w:b w:c f x:d x:e", content.after("[x]", 390f))
        assertEquals("Below the list", "a w:b w:c f x:d x:e", content.after("[x]", 700f))
        assertEquals("The line is over the other group's heading", 49f, content.lineAt("[x]", 105f))
    }

    @Test
    fun aGroup_overItsOwnLines_staysWhereItIs() {
        val content = content("a w:b w:c d")
        for (y in 40..220 step 10) assertNull("At $y", content.after("[w]", y.toFloat()))
    }

    @Test
    fun aGroup_isNeverPutIntoAnother() {
        val content = content("w:a w:b x:c", collapsed = "w")
        // 0 [w], 1 [x], 2 c
        assertEquals("x:c w:a w:b", content.after("[x]", 10f))
        assertNull(content.after("[x]", 40f))
    }

    // --- a list scrolled so that its ends are out of sight ---

    @Test
    fun outsideTheLinesInSight_withMoreBeyondThem_nothingHappens() {
        val content = content("a b c d e")
        assertEquals("a b d c e", content.after("d", 100f, inSight = 2..3))
        assertNull("Above the first in sight", content.after("d", 0f, inSight = 2..3))
        assertEquals("b c d a e", content.after("a", 200f, inSight = 1..3))
        assertNull("Neither after the last in sight nor at the end of the list", content.after("a", 900f, inSight = 1..3))
        assertEquals("Once the end is in sight, there", "b c d e a", content.after("a", 900f, inSight = 1..4))
    }

    @Test
    fun aGroupPartlyScrolledAway_isPassedByWhatIsInSightOfIt() {
        // 0 [w], 1 a, 2 b, 3 c, 4 [x], 5 d; in sight from b on
        val content = content("w:a w:b w:c x:d")
        assertEquals("x:d w:a w:b w:c", content.after("[x]", 110f, inSight = 2..5))
        assertNull(content.after("[x]", 190f, inSight = 2..5))
        assertEquals("Its first tab in sight is a place like any other", "w:a w:c w:b x:d", content.after("c", 105f, inSight = 2..5))
    }

    // --- everywhere ---

    @Test
    fun wherever_aDropNamesAPlace_somethingChanges_andTheRulesHold() {
        val random = Random(20261225)
        repeat(300) { round ->
            val words = (0 until random.nextInt(1, 9)).flatMap { block ->
                val private = if (random.nextInt(4) == 0) "*" else ""
                val name = 'a' + block
                if (random.nextBoolean()) listOf("$private$name") else List(random.nextInt(1, 4)) { "g$name:$private$name$it" }
            }
            val shut = words.mapNotNull { it.substringBefore(':', "").ifEmpty { null } }.distinct().filter { random.nextBoolean() }
            val content = content(words.joinToString(" "), shut.joinToString(" "))
            val onScreen = content.tabs.random(random).id
            val all = lines(content, onScreen)
            val from = random.nextInt(all.size)
            val inSight = all.slice(from..random.nextInt(from, all.size))
            val items = content.tabs.map { DraggedItem.Tab(it.id) } + content.groups.map { DraggedItem.Group(it.id) }
            for (item in items) for (y in -60..(all.size * 50 + 60) step 7) {
                val drop = railDropAt(y.toFloat(), inSight, content, item) ?: continue
                val after = when (item) {
                    is DraggedItem.Tab -> TabGroups.move(content, item.tabId, drop.slot)
                    is DraggedItem.Group -> TabGroups.moveGroup(content, item.groupId, drop.slot.beforeTabId)
                }
                val where = "Round $round, $item at $y of ${content.line()}"
                assertTrue(where, after.tabs != content.tabs)
                assertEquals("No tab lost. $where", content.tabs.map { it.id }.toSet(), after.tabs.map { it.id }.toSet())
                assertEquals("In order already. $where", TabGroups.tidied(after), after)
                if (item is DraggedItem.Tab) assertEquals("In the group the slot names. $where", drop.slot.groupId, after.tab(item.tabId)?.groupId)
                val line = drop.lineY
                if (line != null) assertTrue("The line is in sight. $where", line in inSight.first().top..inSight.last().bottom)
                else assertTrue("Only a heading needs no line. $where", drop.slot.groupId != null && inSight.any { it.row is TabRow.Heading })
            }
        }
    }
}
