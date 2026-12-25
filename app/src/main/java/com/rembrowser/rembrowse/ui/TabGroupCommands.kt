package com.rembrowser.rembrowse.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ArrowDownward
import androidx.compose.material.icons.outlined.ArrowUpward
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.LayersClear
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.UnfoldLess
import androidx.compose.material.icons.outlined.UnfoldMore
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.vector.ImageVector
import com.rembrowser.rembrowse.model.BrowserUiState
import com.rembrowser.rembrowse.model.TabGroups
import com.rembrowser.rembrowse.model.TabSlot
import com.rembrowser.rembrowse.model.contentOf
import com.rembrowser.rembrowse.ui.components.PaletteCommand
import com.rembrowser.rembrowse.ui.components.PrivateTabIcon
import com.rembrowser.rembrowse.ui.components.TabGroupActions
import com.rembrowser.rembrowse.ui.components.TabGroupEdit
import com.rembrowser.rembrowse.ui.components.TabGroupIcon
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel

/**
 * What the rail, the tab switcher and the palette do with groups, done by [viewModel], once the
 * dialog that asks for a name or a colour ([BrowserChromeState.tabGroupEdit]) has its answer.
 */
@Composable
internal fun rememberTabGroupActions(
    viewModel: BrowserViewModel,
    chrome: BrowserChromeState,
    hasKeyboard: Boolean
): TabGroupActions {
    val typesAtOnce by rememberUpdatedState(hasKeyboard)
    return remember(viewModel, chrome) {
        object : TabGroupActions {
            override fun setCollapsed(groupId: String, collapsed: Boolean) = viewModel.setTabGroupCollapsed(groupId, collapsed)

            // Shown as a new tab from anywhere else is
            override fun openNewTab(groupId: String) {
                viewModel.openNewTabInGroup(groupId)
                chrome.closeTabRailOverlay(giveFocusBack = false)
                chrome.showTabSwitcher = false
                if (typesAtOnce) chrome.focusAddressBar()
            }

            override fun edit(edit: TabGroupEdit) { chrome.tabGroupEdit = edit }
            override fun add(tabId: String, groupId: String) = viewModel.addTabToGroup(tabId, groupId)
            override fun remove(tabId: String) = viewModel.removeTabFromGroup(tabId)
            override fun ungroup(groupId: String) = viewModel.ungroupTabs(groupId)
            override fun closeTabs(groupId: String) = viewModel.closeTabGroup(groupId)
            override fun moveTab(tabId: String, slot: TabSlot) = viewModel.moveTab(tabId, slot)
            override fun moveGroup(groupId: String, beforeTabId: String?) = viewModel.moveTabGroup(groupId, beforeTabId)
            override fun stepTab(tabId: String, delta: Int) = viewModel.stepTab(tabId, delta)
            override fun stepGroup(groupId: String, delta: Int) = viewModel.stepTabGroup(groupId, delta)
        }
    }
}

/**
 * The palette's commands about groups: for the active tab and the group it is in, and one to fold
 * or unfold each group of the workspace in front. With them, everything a drag on the rail does can
 * be done from the keyboard, and on a phone.
 *
 * Those that name a group are never put first (see [PaletteCommand.promotable]): with a group
 * called News, "news" and Enter still searches for the news. The one that makes a group is, but
 * only for "group" and "new group": "add", "move" or "tab" and Enter mean something else. It is also
 * the only one in Go to address, where the others, all found by "group" and by the group's name,
 * would leave no room for a page.
 */
internal fun tabGroupCommands(state: BrowserUiState, actions: TabGroupActions): List<PaletteCommand> {
    val tab = state.activeTab ?: return emptyList()
    val content = state.contentOf()
    val commands = mutableListOf<PaletteCommand>()
    fun add(id: String, label: String, icon: ImageVector, promotedBy: List<String>? = null, action: () -> Unit) {
        commands += PaletteCommand(
            id, label, icon, promotable = promotedBy != null, promotedBy = promotedBy, inGoToAddress = promotedBy != null, action = action
        )
    }

    val verb = if (tab.groupId == null) "Add" else "Move"
    add("group_new", "$verb tab to new group…", TabGroupIcon, promotedBy = listOf("group", "new group")) { actions.edit(TabGroupEdit.New(tab.id)) }
    TabGroups.choicesFor(content, tab).forEach { group ->
        add("group_add_${group.id}", "$verb tab to ${group.phrase}", TabGroupIcon) { actions.add(tab.id, group.id) }
    }
    content.group(tab.groupId)?.let { group ->
        val id = group.id
        add("group_remove", "Remove tab from ${group.phrase}", TabGroupIcon) { actions.remove(tab.id) }
        if (tab.isPrivate) {
            add("group_new_tab", "New private tab in ${group.phrase}", PrivateTabIcon) { actions.openNewTab(id) }
        } else {
            add("group_new_tab", "New tab in ${group.phrase}", Icons.Outlined.Add) { actions.openNewTab(id) }
        }
        add("group_rename", "Rename ${group.phrase}…", Icons.Outlined.Edit) { actions.edit(TabGroupEdit.Rename(id)) }
        add("group_colour", "Change colour of ${group.phrase}…", Icons.Outlined.Palette) { actions.edit(TabGroupEdit.Recolour(id)) }
        add("group_ungroup", "Ungroup the tabs of ${group.phrase}", Icons.Outlined.LayersClear) { actions.ungroup(id) }
        add("group_close", "Close tabs in ${group.phrase}", Icons.Outlined.Close) { actions.closeTabs(id) }
    }
    content.groups.forEach { group ->
        val fold = !group.isCollapsed
        add(
            id = "group_fold_${group.id}",
            label = "${if (fold) "Collapse" else "Expand"} ${group.phrase}",
            icon = if (fold) Icons.Outlined.UnfoldLess else Icons.Outlined.UnfoldMore
        ) { actions.setCollapsed(group.id, fold) }
    }
    // Only the ways there are to go
    for ((delta, way, icon) in listOf(Triple(-1, "up", Icons.Outlined.ArrowUpward), Triple(1, "down", Icons.Outlined.ArrowDownward))) {
        if (TabGroups.step(content, tab.id, delta, state.paneTabIds).tabs != content.tabs) {
            add("tab_move_$way", "Move tab $way", icon) { actions.stepTab(tab.id, delta) }
        }
        val group = content.group(tab.groupId) ?: continue
        if (TabGroups.stepGroup(content, group.id, delta).tabs != content.tabs) {
            add("group_move_$way", "Move ${group.phrase} $way", icon) { actions.stepGroup(group.id, delta) }
        }
    }
    return commands
}
