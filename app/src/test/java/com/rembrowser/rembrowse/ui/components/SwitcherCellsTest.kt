package com.rembrowser.rembrowse.ui.components

import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.GroupedTabs
import com.rembrowser.rembrowse.model.TabGroup
import com.rembrowser.rembrowse.model.TabGroups
import com.rembrowser.rembrowse.model.TabRow
import org.junit.Assert.assertEquals
import org.junit.Test

/** What the tab switcher's grid is made of. Tabs are written as in TabGroupsTest: `a w:b` is a loose tab and one in w. */
class SwitcherCellsTest {

    private fun cells(line: String, collapsed: String = "", onScreen: List<String> = emptyList()): List<SwitcherCell> {
        val tabs = line.split(' ').map { BrowserTab(id = it.substringAfter(':'), groupId = it.substringBefore(':', "").ifEmpty { null }) }
        val groups = tabs.mapNotNull { it.groupId }.distinct().map { TabGroup(it, isCollapsed = it in collapsed.split(' ')) }
        return switcherCells(TabGroups.rows(GroupedTabs(tabs, groups), onScreen))
    }

    private fun List<SwitcherCell>.line() = joinToString(" ") { cell ->
        when (cell) {
            is SwitcherCell.GroupEnd -> "|"
            is SwitcherCell.Row -> when (val row = cell.row) {
                is TabRow.Heading -> "[${row.group.id}]"
                is TabRow.Tab -> row.tab.id
            }
        }
    }

    @Test
    fun aGroupsEnd_isMarked_onlyBeforeATabInNoGroup() {
        assertEquals("a [w] b c | d", cells("a w:b w:c d").line())
        // The next heading says it as well
        assertEquals("[w] a [x] b | c", cells("w:a x:b c").line())
        assertEquals("a [w] b", cells("a w:b").line())
        assertEquals("a b", cells("a b").line())
    }

    @Test
    fun aCollapsedGroup_isItsHeading_andTheTabsOnScreen() {
        assertEquals("[w] | d", cells("w:a w:b w:c d", collapsed = "w").line())
        assertEquals("[w] b | d", cells("w:a w:b w:c d", collapsed = "w", onScreen = listOf("b")).line())
    }

    @Test
    fun everyCell_hasAKeyOfItsOwn_evenWithATabCalledAsItsGroup() {
        val cells = cells("w:w w:b c x:x d")
        assertEquals(cells.size, cells.map { it.key }.distinct().size)
    }
}
