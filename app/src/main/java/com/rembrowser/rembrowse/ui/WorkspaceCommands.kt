package com.rembrowser.rembrowse.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.graphics.vector.ImageVector
import com.rembrowser.rembrowse.model.BrowserUiState
import com.rembrowser.rembrowse.model.Workspace
import com.rembrowser.rembrowse.model.contentOf
import com.rembrowser.rembrowse.model.holdsPage
import com.rembrowser.rembrowse.model.tabsOf
import com.rembrowser.rembrowse.model.workspace
import com.rembrowser.rembrowse.ui.components.PaletteCommand
import com.rembrowser.rembrowse.ui.components.WorkspaceActions
import com.rembrowser.rembrowse.ui.components.WorkspaceEdit
import com.rembrowser.rembrowse.ui.components.WorkspaceIcon
import com.rembrowser.rembrowse.ui.components.WorkspaceMove
import com.rembrowser.rembrowse.ui.components.workspacePicture
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel

/**
 * What the rail, the tab switcher and the palette do with workspaces, done by [viewModel]; [onEdit]
 * shows the dialog that asks for a name or an icon, or before pages close.
 */
@Composable
internal fun rememberWorkspaceActions(
    viewModel: BrowserViewModel,
    chrome: BrowserChromeState,
    onEdit: (WorkspaceEdit) -> Unit
): WorkspaceActions {
    val showDialog by rememberUpdatedState(onEdit)
    return remember(viewModel, chrome) {
        object : WorkspaceActions {
            override fun goTo(workspaceId: String) = arriving { viewModel.goToWorkspace(workspaceId) }
            override fun step(delta: Int) = arriving { viewModel.stepWorkspace(delta) }
            override fun delete(workspaceId: String) = arriving { viewModel.deleteWorkspace(workspaceId) }

            override fun edit(edit: WorkspaceEdit) {
                val nothingToAsk = edit is WorkspaceEdit.Delete && viewModel.uiState.value.tabsOf(edit.workspaceId).none { it.holdsPage }
                if (nothingToAsk) delete((edit as WorkspaceEdit.Delete).workspaceId) else showDialog(edit)
            }

            override fun move(what: WorkspaceMove, workspaceId: String) = when (what) {
                is WorkspaceMove.Tab -> viewModel.moveTabToWorkspace(what.tabId, workspaceId)
                is WorkspaceMove.Group -> viewModel.moveTabGroupToWorkspace(what.groupId, workspaceId)
            }

            // To the page that is in front now. The rail over the page and the tab switcher stay, to
            // choose a tab there, and keep the keyboard.
            private fun arriving(change: () -> Unit) {
                change()
                if (!chrome.tabRailOverlayOpen && !chrome.showTabSwitcher) chrome.focusContent()
            }
        }
    }
}

/**
 * The palette's commands about workspaces. With one there is only the one that makes a second.
 *
 * As with groups ([tabGroupCommands]), only that one is ever put first, and only for "workspace"
 * and "new workspace": with a workspace called News, "news" and Enter still searches for the news.
 */
internal fun workspaceCommands(state: BrowserUiState, actions: WorkspaceActions): List<PaletteCommand> {
    val commands = mutableListOf<PaletteCommand>()
    fun add(id: String, label: String, icon: ImageVector, promotedBy: List<String>? = null, action: () -> Unit) {
        commands += PaletteCommand(id, label, icon, promotable = promotedBy != null, promotedBy = promotedBy, action = action)
    }

    add("workspace_new", "New workspace…", WorkspaceIcon, promotedBy = listOf("workspace", "new workspace")) { actions.edit(WorkspaceEdit.New()) }
    if (state.workspaces.size < 2) return commands
    val current = state.workspace
    val others = state.workspaces.filterNot { it.id == current.id }
    others.forEach { other ->
        add("workspace_go_${other.id}", "Go to ${other.phrase}", workspacePicture(other.iconKey).vector) { actions.goTo(other.id) }
    }
    add("workspace_next", "Next workspace", Icons.AutoMirrored.Outlined.ArrowForward) { actions.step(1) }
    add("workspace_previous", "Previous workspace", Icons.AutoMirrored.Outlined.ArrowBack) { actions.step(-1) }

    fun addMoves(id: String, subject: String, what: WorkspaceMove) {
        others.forEach { other ->
            add("${id}_${other.id}", "Move $subject to ${other.phrase}", workspacePicture(other.iconKey).vector) { actions.move(what, other.id) }
        }
        add("${id}_new", "Move $subject to new workspace…", WorkspaceIcon) { actions.edit(WorkspaceEdit.New(what)) }
    }
    val tab = state.activeTab
    if (tab != null) {
        addMoves("workspace_move_tab", "tab", WorkspaceMove.Tab(tab.id))
        state.contentOf().group(tab.groupId)?.let { group -> addMoves("workspace_move_group", group.phrase, WorkspaceMove.Group(group.id)) }
    }
    add("workspace_rename", "Rename ${current.phrase}…", Icons.Outlined.Edit) { actions.edit(WorkspaceEdit.Rename(current.id)) }
    add("workspace_icon", "Change icon of ${current.phrase}…", Icons.Outlined.Category) { actions.edit(WorkspaceEdit.ChangeIcon(current.id)) }
    add("workspace_delete", "Delete ${current.phrase}…", Icons.Outlined.DeleteOutline) { actions.edit(WorkspaceEdit.Delete(current.id)) }
    return commands
}

private val Workspace.phrase: String
    get() = "workspace “$name”"
