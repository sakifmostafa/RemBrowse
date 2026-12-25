package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.CheckCircle
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.RadioButtonUnchecked
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.model.ReadingListEntry
import com.rembrowser.rembrowse.model.ReadingListNotice
import com.rembrowser.rembrowse.util.UrlResolver
import kotlinx.coroutines.delay

/** The reading list as the bookmarks dialog shows it: its pages, and what can be done with them. */
class ReadingListSection(
    /** Unread first, as they are shown. */
    val entries: List<ReadingListEntry>,
    val onOpen: (ReadingListEntry) -> Unit,
    val onOpenInNewTab: (ReadingListEntry) -> Unit,
    val onSetRead: (id: String, read: Boolean) -> Unit,
    val onRemove: (id: String) -> Unit,
    /** The note after a removal, with its undo, shown in the dialog as the dialog covers the window's. */
    val notice: @Composable () -> Unit = {}
)

/** The two lists of the bookmarks dialog. */
internal enum class SavedPages(val label: String) { BOOKMARKS("Bookmarks"), READING_LIST("Reading list") }

/** Under the dialog's title: which of the two lists it shows. */
@Composable
internal fun SavedPagesSwitch(selected: SavedPages, onSelect: (SavedPages) -> Unit) {
    ConnectedChoiceGroup(
        options = SavedPages.entries,
        selected = selected,
        onSelect = onSelect,
        label = { it.label },
        testTag = { "saved_${it.name.lowercase()}" },
        modifier = Modifier.padding(start = 20.dp, end = 20.dp, bottom = 8.dp)
    )
}

/** The pages to read, then the ones already read, each under its heading. */
@Composable
internal fun ColumnScope.ReadingListContent(section: ReadingListSection, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    if (section.entries.isEmpty()) {
        Column(
            // Gives way to the note under it, as the list does
            modifier = Modifier
                .weight(1f, fill = false)
                .fillMaxWidth()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp, vertical = 32.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Outlined.MenuBook,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier.size(32.dp)
            )
            Spacer(modifier = Modifier.height(12.dp))
            Text(text = "Nothing to read yet", style = MaterialTheme.typography.titleMedium)
            Spacer(modifier = Modifier.height(4.dp))
            Text(
                text = "Save a page with More → Page tools → Add to reading list, or a link from its own menu.",
                style = MaterialTheme.typography.bodyMedium,
                color = colors.onSurfaceVariant,
                textAlign = TextAlign.Center
            )
        }
    } else {
        // Gives way to the note under it when the list is long
        LazyColumn(modifier = Modifier.weight(1f, fill = false).padding(bottom = 8.dp)) {
            for ((heading, entries) in listOf(
                "Unread" to section.entries.filterNot { it.read },
                "Read" to section.entries.filter { it.read }
            )) {
                if (entries.isEmpty()) continue
                item(key = heading) {
                    Text(
                        text = heading,
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurfaceVariant,
                        modifier = Modifier
                            .padding(start = 20.dp, end = 20.dp, top = 12.dp, bottom = 4.dp)
                            .semantics { heading() }
                    )
                }
                items(entries, key = { it.id }) { entry -> ReadingListRow(entry, section, onDismiss) }
            }
        }
    }
    Box(modifier = Modifier.align(Alignment.CenterHorizontally)) { section.notice() }
}

/**
 * A page in the list. A click opens it, as a bookmark; a middle click opens it in a new tab; a
 * right-click or a long press opens a menu with the same and the row's buttons.
 */
@Composable
private fun ReadingListRow(entry: ReadingListEntry, section: ReadingListSection, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    var showMenu by remember { mutableStateOf(false) }
    val name = entry.title.ifBlank { UrlResolver.toDisplayUrl(entry.url) }
    val open = {
        section.onOpen(entry)
        onDismiss()
    }
    val openInNewTab = {
        section.onOpenInNewTab(entry)
        onDismiss()
    }
    Box {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .contextMenuTrigger { showMenu = true }
                .middleClickTrigger(openInNewTab)
                .touchLongPress("More options") { showMenu = true }
                .clickable(
                    interactionSource = null,
                    indication = ripple(focusRingShape = MaterialTheme.shapes.small),
                    role = Role.Button,
                    onClick = open
                )
                .padding(start = 20.dp, end = 8.dp)
                .testTag("reading_item_${entry.id}"),
            verticalAlignment = Alignment.CenterVertically
        ) {
            SiteIcon(url = entry.url, title = name)
            Spacer(modifier = Modifier.width(16.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = name,
                    style = MaterialTheme.typography.bodyLarge,
                    color = if (entry.read) colors.onSurfaceVariant else colors.onSurface,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = UrlResolver.extractDisplayHost(entry.url),
                    style = MaterialTheme.typography.bodySmall,
                    color = colors.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            RemIconButton(
                icon = if (entry.read) Icons.Outlined.CheckCircle else Icons.Outlined.RadioButtonUnchecked,
                label = if (entry.read) "Mark $name as unread" else "Mark $name as read",
                onClick = { section.onSetRead(entry.id, !entry.read) },
                modifier = Modifier.testTag("reading_mark_${entry.id}")
            )
            RemIconButton(
                icon = Icons.Outlined.DeleteOutline,
                label = "Remove $name",
                onClick = { section.onRemove(entry.id) },
                modifier = Modifier.testTag("reading_remove_${entry.id}")
            )
        }
        RemDropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            @Composable
            fun row(label: String, action: () -> Unit) = RemMenuItem(
                text = { Text(label) },
                onClick = {
                    showMenu = false
                    action()
                }
            )
            row("Open", open)
            row("Open in new tab", openInNewTab)
            row(if (entry.read) "Mark as unread" else "Mark as read") { section.onSetRead(entry.id, !entry.read) }
            row("Remove from reading list") { section.onRemove(entry.id) }
        }
    }
}

/**
 * The note after a change: Show opens the list, Undo brings a removed page back. It leaves by
 * itself, a removal's later, so there is time to reach Undo.
 */
@Composable
fun ReadingListNoticeBar(notice: ReadingListNotice?, onShow: (() -> Unit)?, onUndo: () -> Unit, onDismiss: () -> Unit) {
    if (notice == null) return
    val isRemoval = notice.kind == ReadingListNotice.Kind.REMOVED
    LaunchedEffect(notice) {
        delay(if (isRemoval) UNDO_MILLIS else NOTICE_MILLIS)
        onDismiss()
    }
    NoticeSnackbar(
        testTag = "reading_list_notice",
        dismissLabel = "Dismiss",
        onDismiss = onDismiss,
        actionLabel = if (isRemoval) "Undo" else "Show".takeIf { onShow != null },
        actionTestTag = "reading_list_notice_action",
        onAction = { if (isRemoval) onUndo() else onShow?.invoke() }
    ) {
        Text(notice.message)
    }
}

private const val NOTICE_MILLIS = 5_000L
private const val UNDO_MILLIS = 10_000L
