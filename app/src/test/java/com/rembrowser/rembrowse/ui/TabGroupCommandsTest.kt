package com.rembrowser.rembrowse.ui

import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.BrowserUiState
import com.rembrowser.rembrowse.model.PaneNode
import com.rembrowser.rembrowse.model.TabGroup
import com.rembrowser.rembrowse.ui.components.PaletteCommand
import com.rembrowser.rembrowse.ui.components.TabGroupActions
import com.rembrowser.rembrowse.ui.components.TabGroupEdit
import com.rembrowser.rembrowse.ui.components.buildPaletteResults
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The palette's commands about tab groups. Tabs are written as in TabGroupsTest: `a w:b w:*c` has the private tab c in w. */
class TabGroupCommandsTest {

    private val done = mutableListOf<String>()

    private val actions = object : TabGroupActions {
        override fun setCollapsed(groupId: String, collapsed: Boolean) { done += "$groupId collapsed $collapsed" }
        override fun openNewTab(groupId: String) { done += "new tab in $groupId" }
        override fun edit(edit: TabGroupEdit) { done += "$edit" }
        override fun add(tabId: String, groupId: String) { done += "$tabId to $groupId" }
        override fun remove(tabId: String) { done += "$tabId out" }
        override fun ungroup(groupId: String) { done += "ungroup $groupId" }
        override fun closeTabs(groupId: String) { done += "close $groupId" }
        override fun stepTab(tabId: String, delta: Int) { done += "$tabId by $delta" }
        override fun stepGroup(groupId: String, delta: Int) { done += "$groupId by $delta" }
    }

    private fun state(line: String, active: String, names: Map<String, String>, collapsed: String = ""): BrowserUiState {
        val tabs = line.split(' ').map { word ->
            BrowserTab(
                id = word.substringAfter(':').removePrefix("*"),
                isPrivate = '*' in word,
                groupId = word.substringBefore(':', "").ifEmpty { null }
            )
        }
        return BrowserUiState(
            layout = PaneNode.Leaf(active),
            tabs = tabs,
            tabGroups = names.map { (id, name) -> TabGroup(id, name, "blue", isCollapsed = id == collapsed) }
        )
    }

    private fun commands(line: String, active: String, names: Map<String, String> = mapOf("w" to "Work"), collapsed: String = "") =
        tabGroupCommands(state(line, active, names, collapsed), actions)

    private fun List<PaletteCommand>.labels() = associate { it.id to it.label }

    @Test
    fun forATabInNoGroup_theyPutItInOne() {
        assertEquals(
            mapOf(
                "group_new" to "Add tab to new group…",
                "group_add_w" to "Add tab to group “Work”",
                "group_add_x" to "Add tab to blue group",
                "group_fold_w" to "Expand group “Work”",
                "group_fold_x" to "Collapse blue group",
                "tab_move_down" to "Move tab down"
            ),
            commands("a w:b x:c", active = "a", names = mapOf("w" to "Work", "x" to ""), collapsed = "w").labels()
        )
    }

    @Test
    fun forATabInAGroup_theyDoAllThatItsMenusDo() {
        val found = commands("a w:b w:c x:d", active = "c", names = mapOf("w" to "Work", "x" to "Travel"))
        assertEquals(
            mapOf(
                "group_new" to "Move tab to new group…",
                "group_add_x" to "Move tab to group “Travel”",
                "group_remove" to "Remove tab from group “Work”",
                "group_new_tab" to "New tab in group “Work”",
                "group_rename" to "Rename group “Work”…",
                "group_colour" to "Change colour of group “Work”…",
                "group_ungroup" to "Ungroup the tabs of group “Work”",
                "group_close" to "Close tabs in group “Work”",
                "group_fold_w" to "Collapse group “Work”",
                "group_fold_x" to "Collapse group “Travel”",
                "tab_move_up" to "Move tab up",
                "group_move_up" to "Move group “Work” up",
                "tab_move_down" to "Move tab down",
                "group_move_down" to "Move group “Work” down"
            ),
            found.labels()
        )
        found.forEach { it.action() }
        assertEquals(
            listOf(
                "New(tabId=c)", "c to x", "c out", "new tab in w", "Rename(groupId=w)", "Recolour(groupId=w)", "ungroup w", "close w",
                "w collapsed true", "x collapsed true", "c by -1", "w by -1", "c by 1", "w by 1"
            ),
            done
        )
    }

    @Test
    fun aPrivateTab_isOfferedPrivateGroupsOnly_andAnOrdinaryOneNeverThose() {
        val names = mapOf("w" to "Work", "p" to "Presents")
        val private = commands("a w:b p:*c *d", active = "d", names).labels()
        assertTrue("group_add_p" in private && "group_add_w" !in private)
        val ordinary = commands("a w:b p:*c *d", active = "a", names).labels()
        assertTrue("group_add_w" in ordinary && "group_add_p" !in ordinary)
        assertEquals("New private tab in group “Presents”", commands("a w:b p:*c *d", active = "c", names).labels()["group_new_tab"])
    }

    private fun enterRuns(typed: String, commands: List<PaletteCommand>): String =
        buildPaletteResults(typed, commands, emptyList(), onNavigate = {}, onSelectTab = {}).first().id

    @Test
    fun aGroupsName_neverTakesEnterFromASearch() {
        val found = commands("a w:b", active = "b", names = mapOf("w" to "News"))
        assertEquals("go", enterRuns("news", found))
        assertEquals("go", enterRuns("collapse", found))
        assertEquals("go", enterRuns("close", found))
        // But the commands are there to choose
        val listed = buildPaletteResults("news", found, emptyList(), onNavigate = {}, onSelectTab = {}).map { it.id }
        assertTrue("group_close" in listed && "group_fold_w" in listed)
    }

    @Test
    fun groupOrNewGroupTyped_andEnter_asksForANewOne() {
        for (typed in listOf("group", "new group")) for (active in listOf("a", "b")) {
            assertEquals("group_new", enterRuns(typed, commands("a w:b", active)))
        }
        assertEquals("go", enterRuns("new", commands("a w:b", active = "a")))
    }
}
