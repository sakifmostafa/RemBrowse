package com.rembrowser.rembrowse.ui

import com.rembrowser.rembrowse.model.BrowserUiState
import com.rembrowser.rembrowse.model.workspacesFrom
import com.rembrowser.rembrowse.ui.components.PaletteCommand
import com.rembrowser.rembrowse.ui.components.TabGroupActions
import com.rembrowser.rembrowse.ui.components.WorkspaceActions
import com.rembrowser.rembrowse.ui.components.WorkspaceEdit
import com.rembrowser.rembrowse.ui.components.WorkspaceMove
import org.junit.Assert.assertEquals
import org.junit.Test

/** The palette's commands about workspaces. A state is written as in WorkspacesTest. */
class WorkspaceCommandsTest {

    private val done = mutableListOf<String>()

    private val actions = object : WorkspaceActions {
        override fun goTo(workspaceId: String) { done += "to $workspaceId" }
        override fun step(delta: Int) { done += "by $delta" }
        override fun edit(edit: WorkspaceEdit) { done += "$edit" }
        override fun move(what: WorkspaceMove, workspaceId: String) { done += "$what to $workspaceId" }
    }

    /** The workspaces of [line] are called Work, Home and Reading. */
    private fun commands(line: String): List<PaletteCommand> {
        val state: BrowserUiState = workspacesFrom(line)
        val names = listOf("Work", "Home", "Reading")
        return workspaceCommands(state.copy(workspaces = state.workspaces.mapIndexed { index, it -> it.copy(name = names[index]) }), actions)
    }

    @Test
    fun withOnlyOne_thereIsOnlyTheWayToASecond() {
        val found = commands(">a w:b!")
        assertEquals(listOf("workspace_new" to "New workspace…"), found.map { it.id to it.label })
        found.single().action()
        assertEquals(listOf("New(moving=null)"), done)
    }

    @Test
    fun withMore_theyDoAllThatTheMenusDo() {
        val found = commands("a | >b w:c! | d")
        assertEquals(
            mapOf(
                "workspace_new" to "New workspace…",
                "workspace_go_1" to "Go to workspace “Work”",
                "workspace_go_3" to "Go to workspace “Reading”",
                "workspace_next" to "Next workspace",
                "workspace_previous" to "Previous workspace",
                "workspace_move_tab_1" to "Move tab to workspace “Work”",
                "workspace_move_tab_3" to "Move tab to workspace “Reading”",
                "workspace_move_tab_new" to "Move tab to new workspace…",
                "workspace_move_group_1" to "Move group “Group w” to workspace “Work”",
                "workspace_move_group_3" to "Move group “Group w” to workspace “Reading”",
                "workspace_move_group_new" to "Move group “Group w” to new workspace…",
                "workspace_rename" to "Rename workspace “Home”…",
                "workspace_icon" to "Change icon of workspace “Home”…",
                "workspace_delete" to "Delete workspace “Home”…"
            ),
            found.associate { it.id to it.label }
        )
        found.forEach { it.action() }
        assertEquals(
            listOf(
                "New(moving=null)", "to 1", "to 3", "by 1", "by -1",
                "Tab(tabId=c) to 1", "Tab(tabId=c) to 3", "New(moving=Tab(tabId=c))",
                "Group(groupId=w) to 1", "Group(groupId=w) to 3", "New(moving=Group(groupId=w))",
                "Rename(workspaceId=2)", "ChangeIcon(workspaceId=2)", "Delete(workspaceId=2)"
            ),
            done
        )
    }

    @Test
    fun forATabInNoGroup_noneIsAboutOne() {
        assertEquals(emptyList<String>(), commands(">a! w:b | c").map { it.id }.filter { "group" in it })
    }

    /** Those of tabs and groups elsewhere are for when their workspace is in front. */
    @Test
    fun theCommandsAboutGroups_areThoseOfTheWorkspaceInFront() {
        val ids = tabGroupCommands(workspacesFrom(">a! b w:c | x:d x:e"), TabGroupActions).map { it.id }
        assertEquals(listOf("group_new", "group_add_w", "group_fold_w", "tab_move_down"), ids)
    }
}
