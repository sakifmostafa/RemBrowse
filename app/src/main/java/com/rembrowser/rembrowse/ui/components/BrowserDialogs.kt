package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Check
import androidx.compose.material.icons.outlined.CreateNewFolder
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material3.Button
import androidx.compose.material3.Checkbox
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.model.BookmarkFolder
import com.rembrowser.rembrowse.model.BookmarkItem
import com.rembrowser.rembrowse.model.BookmarkShelf
import com.rembrowser.rembrowse.model.PagePrompt
import com.rembrowser.rembrowse.model.PromptOption
import com.rembrowser.rembrowse.util.UrlResolver

/**
 * The bookmarks: each folder with its bookmarks under it, then the bookmarks in no folder. The
 * header's New folder button makes a folder (a name and an icon); a bookmark's menu moves it into
 * one or out; a folder's menu (a right-click or a long press on it, or its More button) renames
 * it, changes its icon or deletes it, which keeps its bookmarks.
 */
@Composable
fun BookmarksDialog(
    bookmarks: List<BookmarkItem>,
    onOpenBookmark: (String) -> Unit,
    onRemoveBookmark: (String) -> Unit,
    onDismiss: () -> Unit,
    /** "Open in new tab" in a bookmark's menu, and a middle click. */
    onOpenBookmarkInNewTab: (String) -> Unit = {},
    folders: List<BookmarkFolder> = emptyList(),
    /** A new folder's name and icon, and the bookmark to put in it when made from its Move to folder. */
    onCreateFolder: (name: String, iconKey: String, bookmarkId: String?) -> Unit = { _, _, _ -> },
    onMoveBookmark: (bookmarkId: String, folderId: String?) -> Unit = { _, _ -> },
    onRenameFolder: (folderId: String, name: String) -> Unit = { _, _ -> },
    onSetFolderIcon: (folderId: String, iconKey: String) -> Unit = { _, _ -> },
    onDeleteFolder: (folderId: String) -> Unit = {},
    /** Import from and export to a bookmarks file; null where the list offers neither. */
    files: BookmarkFiles? = null,
    /** A folder to open the list at, rather than its start. */
    atFolderId: String? = null,
    /** The reading list, the dialog's other half; null leaves it out. */
    readingList: ReadingListSection? = null,
    showReadingListFirst: Boolean = false
) {
    val colors = MaterialTheme.colorScheme
    var shown by remember(showReadingListFirst) {
        mutableStateOf(if (showReadingListFirst) SavedPages.READING_LIST else SavedPages.BOOKMARKS)
    }
    var showFileMenu by remember { mutableStateOf(false) }
    val showsBookmarks = readingList == null || shown == SavedPages.BOOKMARKS
    // The bookmark a new folder is being made for, from its Move to folder; "" for the header's button
    var creatingFor by remember { mutableStateOf<String?>(null) }
    val row = @Composable { bookmark: BookmarkItem, indented: Boolean ->
        BookmarkRow(
            bookmark = bookmark,
            folders = folders,
            indented = indented,
            onOpen = {
                onOpenBookmark(bookmark.url)
                onDismiss()
            },
            onOpenInNewTab = {
                onOpenBookmarkInNewTab(bookmark.url)
                onDismiss()
            },
            onRemove = { onRemoveBookmark(bookmark.id) },
            onMove = { folderId -> onMoveBookmark(bookmark.id, folderId) },
            onMoveToNewFolder = { creatingFor = bookmark.id }
        )
    }
    RemDialog(
        title = if (readingList == null) "Bookmarks" else shown.label,
        onDismiss = onDismiss,
        testTag = "bookmarks_dialog",
        headerActions = {
            if (showsBookmarks) RemIconButton(
                icon = Icons.Outlined.CreateNewFolder,
                label = "New folder",
                onClick = { creatingFor = "" },
                modifier = Modifier.testTag("bookmarks_new_folder")
            )
            if (files != null && showsBookmarks) {
                Box {
                    RemIconButton(
                        icon = Icons.Outlined.MoreVert,
                        label = "Import or export bookmarks",
                        onClick = { showFileMenu = true },
                        modifier = Modifier.testTag("bookmarks_files")
                    )
                    RemDropdownMenu(expanded = showFileMenu, onDismissRequest = { showFileMenu = false }) {
                        RemMenuItem(
                            text = { Text("Import from a file\u2026") },
                            onClick = {
                                showFileMenu = false
                                files.import()
                            },
                            modifier = Modifier.testTag("bookmarks_import")
                        )
                        RemMenuItem(
                            text = { Text("Export to a file\u2026") },
                            enabled = bookmarks.isNotEmpty(),
                            onClick = {
                                showFileMenu = false
                                files.export()
                            },
                            modifier = Modifier.testTag("bookmarks_export")
                        )
                    }
                }
            }
        }
    ) {
        if (readingList != null) SavedPagesSwitch(selected = shown, onSelect = { shown = it })
        files?.message?.takeIf { showsBookmarks }?.let { message ->
            Text(
                text = message,
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 20.dp, vertical = 8.dp)
                    .semantics { liveRegion = LiveRegionMode.Polite }
                    .testTag("bookmarks_file_message")
            )
            files.undo?.let { undo ->
                TextButton(
                    onClick = undo,
                    modifier = Modifier
                        .padding(horizontal = 8.dp)
                        .testTag("bookmarks_undo_import")
                ) {
                    Text("Undo import")
                }
            }
        }
        if (readingList != null && shown == SavedPages.READING_LIST) {
            ReadingListContent(section = readingList, onDismiss = onDismiss)
        } else if (bookmarks.isEmpty() && folders.isEmpty()) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .verticalScroll(rememberScrollState())
                    .padding(horizontal = 24.dp, vertical = 32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Icon(
                    imageVector = Icons.Outlined.StarBorder,
                    contentDescription = null,
                    tint = colors.onSurfaceVariant,
                    modifier = Modifier.size(32.dp)
                )
                Spacer(modifier = Modifier.height(12.dp))
                Text(text = "No bookmarks yet", style = MaterialTheme.typography.titleMedium)
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = "Use the star next to the address bar to save the page you're on.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.onSurfaceVariant,
                    textAlign = TextAlign.Center
                )
            }
        } else {
            val loose = BookmarkShelf.looseBookmarks(bookmarks, folders)
            // Each folder before it is a heading and its rows, or the line saying it is empty
            val start = rememberLazyListState(
                folders.takeWhile { it.id != atFolderId }
                    .takeIf { it.size < folders.size }
                    ?.sumOf { 1 + BookmarkShelf.bookmarksIn(bookmarks, it.id).size.coerceAtLeast(1) }
                    ?: 0
            )
            LazyColumn(state = start, modifier = Modifier.padding(bottom = 8.dp)) {
                folders.forEach { folder ->
                    val inFolder = BookmarkShelf.bookmarksIn(bookmarks, folder.id)
                    item(key = "folder-${folder.id}") {
                        FolderHeaderRow(
                            folder = folder,
                            siteCount = inFolder.size,
                            onRename = { onRenameFolder(folder.id, it) },
                            onSetIcon = { onSetFolderIcon(folder.id, it) },
                            onDelete = { onDeleteFolder(folder.id) }
                        )
                    }
                    if (inFolder.isEmpty()) {
                        item(key = "folder-empty-${folder.id}") {
                            Text(
                                text = "Empty. Move a bookmark here from its menu.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                                modifier = Modifier.padding(start = FolderIndent + 20.dp, end = 20.dp, top = 4.dp, bottom = 12.dp)
                            )
                        }
                    }
                    items(inFolder, key = { it.id }) { bookmark -> row(bookmark, true) }
                }
                if (folders.isNotEmpty() && loose.isNotEmpty()) {
                    item(key = "loose-header") {
                        Text(
                            text = "Not in a folder",
                            style = MaterialTheme.typography.labelLarge,
                            color = colors.onSurfaceVariant,
                            modifier = Modifier
                                .padding(start = 20.dp, end = 20.dp, top = 16.dp, bottom = 4.dp)
                                .semantics { heading() }
                        )
                    }
                }
                items(loose, key = { it.id }) { bookmark -> row(bookmark, false) }
            }
        }
    }
    creatingFor?.let { bookmarkId ->
        BookmarkFolderEditor(
            mode = FolderEditorMode.Create,
            onConfirm = { name, icon ->
                creatingFor = null
                onCreateFolder(name, icon, bookmarkId.ifEmpty { null })
            },
            onDismiss = { creatingFor = null }
        )
    }
}

/** How far a folder's bookmarks sit in from the folder's row, under its name. */
private val FolderIndent = 20.dp

/**
 * A folder in the bookmarks list, over its bookmarks: its icon, its name as a heading, and how
 * many it holds. Its menu (a right-click or a long press, or the More button) is the rail's.
 */
@Composable
private fun FolderHeaderRow(
    folder: BookmarkFolder,
    siteCount: Int,
    onRename: (String) -> Unit,
    onSetIcon: (String) -> Unit,
    onDelete: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    var showMenu by remember { mutableStateOf(false) }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .contextMenuTrigger { showMenu = true }
                .touchLongPress("More options") { showMenu = true }
                .padding(start = 20.dp, end = 8.dp, top = 8.dp)
                .testTag("bookmark_folder_${folder.id}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = folderIcon(folder.iconKey).vector,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(24.dp)
            )
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = folder.name,
                    style = MaterialTheme.typography.titleSmall,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.semantics { heading() }
                )
                Text(
                    text = if (siteCount == 1) "1 bookmark" else "$siteCount bookmarks",
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant
                )
            }
            RemIconButton(
                icon = Icons.Outlined.MoreVert,
                label = "Folder options for ${folder.name}",
                onClick = { showMenu = true },
                modifier = Modifier.testTag("bookmark_folder_more_${folder.id}")
            )
        }
        FolderMenu(
            folder = folder,
            siteCount = siteCount,
            expanded = showMenu,
            onDismiss = { showMenu = false },
            onRename = onRename,
            onSetIcon = onSetIcon,
            onDelete = onDelete
        )
    }
}

/**
 * A bookmark in the list. A click opens it as the pinned sites do (its open tab if there is one);
 * a middle click opens it in a new tab; a right-click or a long press opens a menu with Open,
 * Open in new tab, Move to folder and Remove bookmark. Move to folder lists the folders, the one
 * it is in ticked, with No folder and New folder.
 */
@Composable
private fun BookmarkRow(
    bookmark: BookmarkItem,
    folders: List<BookmarkFolder>,
    indented: Boolean,
    onOpen: () -> Unit,
    onOpenInNewTab: () -> Unit,
    onRemove: () -> Unit,
    onMove: (String?) -> Unit,
    onMoveToNewFolder: () -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    var showMoveMenu by remember { mutableStateOf(false) }
    val currentFolder = bookmark.folderId?.takeIf { id -> folders.any { it.id == id } }
    Box {
        BookmarkRowContent(
            bookmark = bookmark,
            onOpen = onOpen,
            onOpenInNewTab = onOpenInNewTab,
            onRemove = onRemove,
            onOpenMenu = { showMenu = true },
            startPadding = if (indented) 20.dp + FolderIndent else 20.dp
        )
        RemDropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            RemMenuItem(
                text = { Text("Open") },
                onClick = {
                    showMenu = false
                    onOpen()
                },
                modifier = Modifier.testTag("bookmark_menu_open_${bookmark.id}")
            )
            RemMenuItem(
                text = { Text("Open in new tab") },
                onClick = {
                    showMenu = false
                    onOpenInNewTab()
                },
                modifier = Modifier.testTag("bookmark_menu_new_tab_${bookmark.id}")
            )
            RemMenuItem(
                text = { Text("Move to folder") },
                onClick = {
                    showMenu = false
                    showMoveMenu = true
                },
                modifier = Modifier.testTag("bookmark_menu_move_${bookmark.id}")
            )
            RemMenuItem(
                text = { Text("Remove bookmark") },
                onClick = {
                    showMenu = false
                    onRemove()
                },
                modifier = Modifier.testTag("bookmark_menu_remove_${bookmark.id}")
            )
        }
        RemDropdownMenu(expanded = showMoveMenu, onDismissRequest = { showMoveMenu = false }) {
            RemCheckableMenuItem(
                text = { Text("No folder") },
                checked = currentFolder == null,
                onCheckedChange = {
                    showMoveMenu = false
                    onMove(null)
                },
                modifier = Modifier.testTag("bookmark_move_none_${bookmark.id}")
            )
            folders.forEach { folder ->
                RemCheckableMenuItem(
                    text = { Text(folder.name, maxLines = 1, overflow = TextOverflow.Ellipsis) },
                    checked = currentFolder == folder.id,
                    onCheckedChange = {
                        showMoveMenu = false
                        onMove(folder.id)
                    },
                    leadingIcon = {
                        Icon(
                            imageVector = folderIcon(folder.iconKey).vector,
                            contentDescription = null,
                            modifier = Modifier.size(20.dp)
                        )
                    },
                    modifier = Modifier.testTag("bookmark_move_${bookmark.id}_to_${folder.id}")
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            RemMenuItem(
                text = { Text("New folder\u2026") },
                leadingIcon = {
                    Icon(
                        imageVector = Icons.Outlined.CreateNewFolder,
                        contentDescription = null,
                        modifier = Modifier.size(20.dp)
                    )
                },
                onClick = {
                    showMoveMenu = false
                    onMoveToNewFolder()
                },
                modifier = Modifier.testTag("bookmark_move_new_${bookmark.id}")
            )
        }
    }
}

@Composable
private fun BookmarkRowContent(
    bookmark: BookmarkItem,
    onOpen: () -> Unit,
    onOpenInNewTab: () -> Unit,
    onRemove: () -> Unit,
    onOpenMenu: () -> Unit,
    startPadding: Dp = 20.dp
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .contextMenuTrigger(onOpenMenu)
            .middleClickTrigger(onOpenInNewTab)
            .touchLongPress("More options", onOpenMenu)
            .clickable(
                interactionSource = null,
                indication = ripple(focusRingShape = MaterialTheme.shapes.small),
                role = Role.Button,
                onClick = onOpen
            )
            .padding(start = startPadding, end = 8.dp)
            .testTag("bookmark_item_${bookmark.id}"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        SiteIcon(url = bookmark.url, title = bookmark.title)
        Spacer(modifier = Modifier.width(16.dp))
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = bookmark.title,
                style = MaterialTheme.typography.bodyLarge,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Text(
                text = UrlResolver.toDisplayUrl(bookmark.url),
                style = MaterialTheme.typography.bodySmall,
                color = colors.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
        RemIconButton(
            icon = Icons.Outlined.DeleteOutline,
            label = "Remove ${bookmark.title}",
            onClick = onRemove
        )
    }
}

/**
 * Renders a dialog requested by web content. [onResolved] must be called after the prompt's own
 * callback so the browser drops it from the queue.
 */
@Composable
fun PagePromptDialog(prompt: PagePrompt, originLabel: String, onResolved: () -> Unit) {
    fun dismiss() {
        prompt.onDismiss()
        onResolved()
    }
    val title = prompt.title?.takeIf { it.isNotBlank() }
    when (prompt) {
        is PagePrompt.Alert -> AlertDialog(
            onDismissRequest = ::dismiss,
            title = { PromptTitle(title ?: "$originLabel says") },
            text = { PromptMessage(prompt.message) },
            confirmButton = { PrimaryDialogButton("OK", onClick = ::dismiss) }
        )

        is PagePrompt.Confirm -> AlertDialog(
            onDismissRequest = ::dismiss,
            title = { PromptTitle(title ?: "$originLabel asks") },
            text = { PromptMessage(prompt.message) },
            confirmButton = {
                PrimaryDialogButton(prompt.confirmLabel) {
                    prompt.onResult(true)
                    onResolved()
                }
            },
            dismissButton = {
                TextButton(
                    onClick = {
                        prompt.onResult(false)
                        onResolved()
                    }
                ) { Text(prompt.cancelLabel) }
            }
        )

        is PagePrompt.TextInput -> {
            var text by remember(prompt.id) { mutableStateOf(prompt.defaultValue) }
            val submit = {
                prompt.onResult(text)
                onResolved()
            }
            AlertDialog(
                onDismissRequest = ::dismiss,
                title = { PromptTitle(title ?: "$originLabel asks") },
                text = {
                    TouchpadAsMouseInDialog()
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        PromptMessage(prompt.message)
                        // Not for an autofill app: it would be told of the page behind this question, and
                        // could offer its login to whoever asks, a frame of another site for one
                        OutlinedTextField(
                            value = text,
                            onValueChange = { text = it },
                            label = { Text("Your answer") },
                            singleLine = true,
                            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                            keyboardActions = KeyboardActions(onDone = { submit() }),
                            modifier = Modifier.fillMaxWidth().notForAutofill()
                        )
                    }
                },
                confirmButton = { PrimaryDialogButton("OK", onClick = submit) },
                dismissButton = { TextButton(onClick = ::dismiss) { Text("Cancel") } }
            )
        }

        is PagePrompt.Authentication -> {
            var username by remember(prompt.id) { mutableStateOf(prompt.defaultUsername) }
            var password by remember(prompt.id) { mutableStateOf("") }
            val submit = {
                prompt.onResult(username, password)
                onResolved()
            }
            AlertDialog(
                onDismissRequest = ::dismiss,
                // Whole, however long: the end of a site's name says whose it is
                title = { PromptTitle(title ?: "Sign in to ${prompt.site ?: originLabel}", maxLines = Int.MAX_VALUE) },
                text = {
                    TouchpadAsMouseInDialog()
                    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                        PromptMessage(prompt.message)
                        if (prompt.previousAttemptFailed) {
                            Text(
                                text = "That didn't work. Check your details and try again.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.error
                            )
                        }
                        // Not for an autofill app either: another server than the page's may be asking
                        if (!prompt.passwordOnly) {
                            OutlinedTextField(
                                value = username,
                                onValueChange = { username = it },
                                label = { Text("Username") },
                                singleLine = true,
                                keyboardOptions = KeyboardOptions(imeAction = ImeAction.Next),
                                modifier = Modifier.fillMaxWidth().notForAutofill()
                            )
                        }
                        OutlinedTextField(
                            value = password,
                            onValueChange = { password = it },
                            label = { Text("Password") },
                            singleLine = true,
                            // Deprecated with value-based text fields; SecureTextField needs TextFieldState, a change of its own
                            visualTransformation = @Suppress("DEPRECATION") PasswordVisualTransformation(),
                            keyboardOptions = KeyboardOptions(
                                keyboardType = KeyboardType.Password,
                                imeAction = ImeAction.Done
                            ),
                            keyboardActions = KeyboardActions(onDone = { submit() }),
                            modifier = Modifier.fillMaxWidth().notForAutofill()
                        )
                    }
                },
                confirmButton = { PrimaryDialogButton("Sign in", onClick = submit) },
                dismissButton = { TextButton(onClick = ::dismiss) { Text("Cancel") } }
            )
        }

        is PagePrompt.Choice -> ChoicePromptDialog(prompt = prompt, onDismiss = ::dismiss, onResolved = onResolved)

        is PagePrompt.DateTime -> key(prompt.id) {
            DateTimePromptDialog(
                request = prompt.request,
                onChosen = {
                    prompt.onResult(it)
                    onResolved()
                },
                onDismiss = ::dismiss
            )
        }

        is PagePrompt.Color -> key(prompt.id) {
            ColorPromptDialog(
                value = prompt.value,
                suggestions = prompt.suggestions,
                onChosen = {
                    prompt.onResult(it)
                    onResolved()
                },
                onDismiss = ::dismiss
            )
        }

        // Answered by the system's file picker and share sheet, which the screen opens instead of a dialog
        is PagePrompt.FilePicker, is PagePrompt.Share -> Unit
    }
}

/** The picker behind HTML `<select>` elements, single or multiple choice. */
@Composable
private fun ChoicePromptDialog(prompt: PagePrompt.Choice, onDismiss: () -> Unit, onResolved: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val selectedIds = remember(prompt.id) {
        mutableStateListOf<String>().apply {
            addAll(prompt.options.filter { it.selected && it.isSelectable }.map { it.id })
        }
    }
    RemDialog(
        title = prompt.title?.takeIf { it.isNotBlank() } ?: "Choose an option",
        onDismiss = onDismiss,
        maxWidth = 420.dp,
        maxHeight = 560.dp,
        testTag = "choice_prompt"
    ) {
        LazyColumn(modifier = Modifier.weight(1f, fill = false)) {
            itemsIndexed(prompt.options) { _, option ->
                when {
                    option.isSeparator -> HorizontalDivider(color = colors.outlineVariant)
                    option.isGroupHeader -> Text(
                        text = option.label,
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier.padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp)
                    )
                    else -> ChoiceRow(
                        option = option,
                        multiple = prompt.multiple,
                        selected = option.id in selectedIds,
                        onClick = {
                            if (prompt.multiple) {
                                if (!selectedIds.remove(option.id)) selectedIds.add(option.id)
                            } else {
                                prompt.onResult(listOf(option.id))
                                onResolved()
                            }
                        }
                    )
                }
            }
        }
        if (prompt.multiple) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 16.dp, vertical = 8.dp),
                horizontalArrangement = Arrangement.End
            ) {
                TextButton(onClick = onDismiss) { Text("Cancel") }
                Spacer(modifier = Modifier.width(8.dp))
                PrimaryDialogButton("Done") {
                    prompt.onResult(selectedIds.toList())
                    onResolved()
                }
            }
        } else {
            Spacer(modifier = Modifier.height(8.dp))
        }
    }
}

@Composable
private fun ChoiceRow(option: PromptOption, multiple: Boolean, selected: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val enabled = option.isSelectable
    val ring = ripple(focusRingShape = MaterialTheme.shapes.small)
    val interaction = if (multiple) {
        Modifier.toggleable(
            value = selected,
            interactionSource = null,
            indication = ring,
            enabled = enabled,
            role = Role.Checkbox,
            onValueChange = { onClick() }
        )
    } else {
        Modifier.selectable(
            selected = selected,
            interactionSource = null,
            indication = ring,
            enabled = enabled,
            role = Role.RadioButton,
            onClick = onClick
        )
    }
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .then(interaction)
            .padding(start = if (option.indented) 36.dp else 20.dp, end = 16.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = option.label,
            style = MaterialTheme.typography.bodyLarge,
            color = if (enabled) colors.onSurface else colors.onSurface.copy(alpha = 0.38f),
            modifier = Modifier.weight(1f)
        )
        if (multiple) {
            Checkbox(checked = selected, onCheckedChange = null, enabled = enabled)
        } else if (selected) {
            Icon(
                imageVector = Icons.Outlined.Check,
                contentDescription = null,
                tint = colors.primary,
                modifier = Modifier.size(20.dp)
            )
        } else {
            Box(modifier = Modifier.size(20.dp))
        }
    }
}

@Composable
private fun PromptTitle(text: String, maxLines: Int = 2) {
    Text(text = text, style = MaterialTheme.typography.titleMedium, maxLines = maxLines, overflow = TextOverflow.Ellipsis)
}

@Composable
private fun PromptMessage(message: String?) {
    if (!message.isNullOrBlank()) {
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            // It scrolls; this only keeps a page from asking without end
            maxLines = 100,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/** Filled accent button used as the single primary action of a dialog. */
@Composable
fun PrimaryDialogButton(label: String, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit) {
    Button(onClick = onClick, enabled = enabled, modifier = modifier) {
        Text(label)
    }
}
