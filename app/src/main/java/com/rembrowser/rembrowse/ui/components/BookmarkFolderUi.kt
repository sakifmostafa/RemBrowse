package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Folder
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.SmartToy
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.model.BookmarkFolder
import com.rembrowser.rembrowse.model.BookmarkFolderIcons
import com.rembrowser.rembrowse.model.BookmarkShelf

/**
 * A folder icon's picture and its name, said by a screen reader in the picker. Outlined Material
 * symbols, as the rest of the rail's icons, so a folder reads as one of the app's own buttons.
 */
internal class FolderIcon(val key: String, val label: String, val vector: ImageVector)

/** The pictures of [BookmarkFolderIcons.keys], in the same order. */
internal val FolderIcons: List<FolderIcon> = listOf(
    FolderIcon(BookmarkFolderIcons.DEFAULT, "Folder", Icons.Outlined.Folder),
    FolderIcon(BookmarkFolderIcons.ROBOT, "Robot", Icons.Outlined.SmartToy),
    FolderIcon("code", "Code", Icons.Outlined.Code),
    FolderIcon("chat", "Chat", Icons.AutoMirrored.Outlined.Chat),
    FolderIcon("work", "Work", Icons.Outlined.WorkOutline),
    FolderIcon("shopping", "Shopping", Icons.Outlined.ShoppingCart),
    FolderIcon("finance", "Finance", Icons.Outlined.AccountBalance),
    FolderIcon("news", "News", Icons.Outlined.Newspaper),
    FolderIcon("video", "Video", Icons.Outlined.OndemandVideo),
    FolderIcon("music", "Music", Icons.Outlined.MusicNote),
    FolderIcon("games", "Games", Icons.Outlined.SportsEsports),
    FolderIcon("star", "Star", Icons.Outlined.StarOutline),
    FolderIcon("school", "School", Icons.Outlined.School),
    FolderIcon("travel", "Travel", Icons.Outlined.Flight),
    FolderIcon("home", "Home", Icons.Outlined.Home),
    FolderIcon("palette", "Design", Icons.Outlined.Palette)
)

/** The picture for [key]; the plain folder for a key this version doesn't know. */
internal fun folderIcon(key: String): FolderIcon {
    val resolved = BookmarkFolderIcons.resolve(key)
    return FolderIcons.firstOrNull { it.key == resolved } ?: FolderIcons.first()
}

/**
 * What a folder on the shelf is called to a screen reader: its name, how many sites it holds, and
 * how many of them have a tab open ([openSites]), said in words as the dot can't count.
 */
internal fun pinnedFolderLabel(name: String, siteCount: Int, openSites: Int): String {
    val sites = if (siteCount == 1) "1 site" else "$siteCount sites"
    return if (openSites > 0) "$name, folder, $sites, $openSites open" else "$name, folder, $sites"
}

/** What the folder editor is for: each shows the parts it changes. */
internal enum class FolderEditorMode(val title: String, val confirm: String, val showsName: Boolean, val showsIcons: Boolean) {
    Create("New folder", "Create", showsName = true, showsIcons = true),
    Rename("Rename folder", "Rename", showsName = true, showsIcons = false),
    ChangeIcon("Change icon", "Save", showsName = false, showsIcons = true)
}

/**
 * The dialog that makes a bookmark folder ([FolderEditorMode.Create]: a name and an icon), renames
 * one, or changes its icon. The name field has the focus when it is shown, and Done on the
 * keyboard confirms; the confirm button waits for a name.
 */
@Composable
internal fun BookmarkFolderEditor(
    mode: FolderEditorMode,
    onConfirm: (name: String, iconKey: String) -> Unit,
    onDismiss: () -> Unit,
    initialName: String = "",
    initialIconKey: String = BookmarkFolderIcons.DEFAULT
) {
    var name by rememberSaveable { mutableStateOf(initialName) }
    var iconKey by rememberSaveable { mutableStateOf(BookmarkFolderIcons.resolve(initialIconKey)) }
    val valid = !mode.showsName || BookmarkShelf.folderName(name) != null
    val confirm = {
        if (valid) onConfirm(name, iconKey)
    }
    val nameFocus = remember { FocusRequester() }
    if (mode.showsName) {
        LaunchedEffect(Unit) { runCatching { nameFocus.requestFocus() } }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(mode.title, style = MaterialTheme.typography.titleMedium) },
        text = {
            TouchpadAsMouseInDialog()
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (mode.showsName) {
                    OutlinedTextField(
                        value = name,
                        onValueChange = { name = it.take(BookmarkShelf.MAX_FOLDER_NAME) },
                        label = { Text("Name") },
                        singleLine = true,
                        keyboardOptions = KeyboardOptions(
                            capitalization = KeyboardCapitalization.Sentences,
                            imeAction = ImeAction.Done
                        ),
                        keyboardActions = KeyboardActions(onDone = { confirm() }),
                        modifier = Modifier
                            .fillMaxWidth()
                            .focusRequester(nameFocus)
                            .testTag("folder_name_field")
                    )
                }
                if (mode.showsIcons) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Icon",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FolderIconPicker(selected = iconKey, onSelect = { iconKey = it })
                    }
                }
            }
        },
        confirmButton = {
            PrimaryDialogButton(
                label = mode.confirm,
                enabled = valid,
                onClick = confirm,
                modifier = Modifier.testTag("folder_editor_confirm")
            )
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        modifier = Modifier.testTag("folder_editor")
    )
}

/**
 * The icons a folder (or, given its [icons], a workspace) can have, as a grid of 48dp cells that
 * wraps to the dialog's width. One is chosen, as a radio button is (screen readers hear each by name
 * and whether it is chosen); the chosen one is filled and outlined in the accent, so it shows by
 * shape as well as colour.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun FolderIconPicker(
    selected: String,
    onSelect: (String) -> Unit,
    modifier: Modifier = Modifier,
    icons: List<FolderIcon> = FolderIcons,
    testTag: String = "folder_icon"
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    FlowRow(
        modifier = modifier
            .fillMaxWidth()
            .selectableGroup()
            .testTag("${testTag}_picker"),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        icons.forEach { icon ->
            val chosen = icon.key == selected
            Box(
                modifier = Modifier
                    .size(48.dp)
                    .clip(shape)
                    .background(if (chosen) colors.secondaryContainer else Color.Transparent)
                    .then(if (chosen) Modifier.border(2.dp, colors.primary, shape) else Modifier)
                    .selectable(
                        selected = chosen,
                        interactionSource = null,
                        indication = ripple(focusRingShape = shape),
                        role = Role.RadioButton,
                        onClick = { onSelect(icon.key) }
                    )
                    .semantics { contentDescription = icon.label }
                    .testTag("${testTag}_${icon.key}"),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    imageVector = icon.vector,
                    contentDescription = null,
                    tint = if (chosen) colors.onSecondaryContainer else colors.onSurfaceVariant,
                    modifier = Modifier.size(24.dp)
                )
            }
        }
    }
}

/**
 * Asks before a folder goes. Nothing in it is lost, and the dialog says so: its bookmarks are
 * loose again, back among the others.
 */
@Composable
internal fun DeleteFolderDialog(folder: BookmarkFolder, siteCount: Int, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Delete \u201c${folder.name}\u201d?",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            TouchpadAsMouseInDialog()
            Text(
                text = when (siteCount) {
                    0 -> "The folder is empty."
                    1 -> "Its bookmark stays, out of the folder."
                    else -> "Its $siteCount bookmarks stay, out of the folder."
                },
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag("delete_folder_confirm")
            ) { Text("Delete folder") }
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        modifier = Modifier.testTag("delete_folder_dialog")
    )
}

/**
 * A folder's menu, the same on the rail and in the bookmarks list, and the dialogs its entries
 * open. Shown while [expanded]; [onDismiss] closes the menu (a dialog it opened stays until it is
 * answered).
 */
@Composable
internal fun FolderMenu(
    folder: BookmarkFolder,
    siteCount: Int,
    expanded: Boolean,
    onDismiss: () -> Unit,
    onRename: (String) -> Unit,
    onSetIcon: (String) -> Unit,
    onDelete: () -> Unit
) {
    var editor by remember { mutableStateOf<FolderEditorMode?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    RemDropdownMenu(expanded = expanded, onDismissRequest = onDismiss) {
        RemMenuItem(
            text = { Text("Rename") },
            onClick = {
                onDismiss()
                editor = FolderEditorMode.Rename
            },
            modifier = Modifier.testTag("folder_menu_rename_${folder.id}")
        )
        RemMenuItem(
            text = { Text("Change icon") },
            onClick = {
                onDismiss()
                editor = FolderEditorMode.ChangeIcon
            },
            modifier = Modifier.testTag("folder_menu_icon_${folder.id}")
        )
        RemMenuItem(
            text = { Text("Delete folder") },
            onClick = {
                onDismiss()
                confirmDelete = true
            },
            modifier = Modifier.testTag("folder_menu_delete_${folder.id}")
        )
    }
    editor?.let { mode ->
        BookmarkFolderEditor(
            mode = mode,
            initialName = folder.name,
            initialIconKey = folder.iconKey,
            onConfirm = { name, icon ->
                editor = null
                if (mode.showsName) onRename(name)
                if (mode.showsIcons) onSetIcon(icon)
            },
            onDismiss = { editor = null }
        )
    }
    if (confirmDelete) {
        DeleteFolderDialog(
            folder = folder,
            siteCount = siteCount,
            onConfirm = {
                confirmDelete = false
                onDelete()
            },
            onDismiss = { confirmDelete = false }
        )
    }
}
