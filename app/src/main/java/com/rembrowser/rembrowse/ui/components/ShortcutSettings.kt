package com.rembrowser.rembrowse.ui.components

import android.content.res.Configuration
import android.view.ViewTreeObserver
import androidx.compose.foundation.border
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.key.onPreInterceptKeyBeforeSoftKeyboard
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.ui.LocalShortcuts
import com.rembrowser.rembrowse.ui.Shortcuts
import com.rembrowser.rembrowse.util.BrowserShortcut
import com.rembrowser.rembrowse.util.SHORTCUT_GROUPS
import com.rembrowser.rembrowse.util.ShortcutCommand
import com.rembrowser.rembrowse.util.ShortcutKeys
import com.rembrowser.rembrowse.util.ShortcutTable
import com.rembrowser.rembrowse.util.command
import com.rembrowser.rembrowse.util.text
import com.rembrowser.rembrowse.util.words

/**
 * Settings → Shortcuts: every command that keys can press, by group, with its keys. Choosing one
 * asks for others. Without a keyboard the list is there to read.
 */
@Composable
internal fun ShortcutSettingsSection() {
    val shortcuts = LocalShortcuts.current
    val table = shortcuts.table
    val hasKeyboard = LocalConfiguration.current.keyboard == Configuration.KEYBOARD_QWERTY
    var changing by rememberSaveable { mutableStateOf<BrowserShortcut?>(null) }
    var bringingBack by rememberSaveable { mutableStateOf(false) }
    val lastRow = remember { FocusRequester() }

    Text(
        text = (if (hasKeyboard) "Choose a command to change its keys. " else "The keys on a keyboard. Connect one to change them. ") +
            "In a terminal the shell comes first: keys you choose work there only with two of Ctrl, Alt and Shift.",
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    SHORTCUT_GROUPS.forEach { group ->
        GroupTitle(group.title, Modifier.padding(top = 24.dp, bottom = 8.dp))
        SettingsRows {
            group.commands.forEachIndexed { index, command ->
                ShortcutRow(
                    command = command,
                    table = table,
                    place = RowPlace(index, group.commands.size),
                    onClick = { changing = command.shortcut },
                    modifier = if (command == SHORTCUT_GROUPS.last().commands.last()) Modifier.focusRequester(lastRow) else Modifier
                )
            }
        }
    }
    RemOutlinedButton(
        onClick = { bringingBack = true },
        enabled = table.chosen.isNotEmpty(),
        modifier = Modifier
            .padding(top = 24.dp)
            .heightIn(min = 48.dp)
            .testTag("shortcuts_standard")
    ) {
        Text("Bring back all standard keys")
    }

    changing?.let { shortcut ->
        val close = { changing = null }
        if (hasKeyboard) ChooseKeysDialog(shortcut, shortcuts, close) else ConnectKeyboardDialog(shortcut, close)
    }
    if (bringingBack) {
        StandardKeysDialog(
            onConfirm = {
                bringingBack = false
                shortcuts.useStandardKeys()
                // The button is of no use now, and would leave the keyboard at the top of the page
                runCatching { lastRow.requestFocus() }
            },
            onDismiss = { bringingBack = false }
        )
    }
}

/** The palette's command for this section, beside the one that shows Android's own list of the shortcuts. */
internal fun changeShortcutsCommand(open: () -> Unit) = PaletteCommand(
    "change_shortcuts", "Change keyboard shortcuts", Icons.Outlined.Keyboard,
    keywords = listOf("keys"),
    promotedBy = listOf(
        "shortcuts", "change shortcuts", "change keyboard shortcuts", "change keys", "customise shortcuts", "customize shortcuts"
    ),
    listedBy = listOf("customise", "customize"),
    action = open
)

/** A command and its keys, which go below it where the row is too narrow for both. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun ShortcutRow(
    command: ShortcutCommand,
    table: ShortcutTable,
    place: RowPlace,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val keys = table.keysOf(command.shortcut)
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = place.index, count = place.count),
        modifier = modifier
            .semantics { role = Role.Button }
            .testTag("shortcut_${command.shortcut.id}"),
        supportingContent = table.notesOn(command.shortcut)?.let { { Text(it) } },
        colors = settingsRowColors()
    ) {
        FlowRow(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalArrangement = Arrangement.spacedBy(4.dp),
            itemVerticalAlignment = Alignment.CenterVertically
        ) {
            Text(command.label, modifier = Modifier.padding(end = 12.dp))
            if (keys == null) {
                Text("No keys", style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            } else {
                KeyCaps(keys.words, Modifier.readAs(keys))
            }
        }
    }
}

/** For a screen reader one line, "Ctrl+Shift+T", rather than a word for each key. */
private fun Modifier.readAs(keys: ShortcutKeys): Modifier = clearAndSetSemantics { text = AnnotatedString(keys.text) }

/**
 * What a row says besides the first keys of [shortcut]: its standard ones while it has others or
 * none, those that do the same, and what counts in a terminal. Null when there is nothing to add.
 */
internal fun ShortcutTable.notesOn(shortcut: BrowserShortcut): String? {
    val inPage = allKeysOf(shortcut)
    val inTerminal = allKeysOf(shortcut, inTerminal = true)
    val also = worthNaming(inPage).drop(1)
    val onlyThere = (inTerminal - inPage.toSet()).firstOrNull()?.text
    return listOfNotNull(
        "Standard: ${shortcut.command.keys?.text ?: "none"}".takeIf { inPage.firstOrNull() != shortcut.command.keys },
        inWords(also)?.let { "Also $it" },
        when {
            inTerminal.isEmpty() -> "Not in a terminal".takeIf { inPage.isNotEmpty() }
            onlyThere == null -> null
            inTerminal.first() in inPage -> "Also $onlyThere in a terminal"
            else -> "$onlyThere in a terminal"
        }
    ).joinToString(" · ").ifEmpty { null }
}

/** Who has [keys] that are about to be given to [shortcut], and what they have left then. Null when nobody else has them. */
internal fun ShortcutTable.whoHas(keys: ShortcutKeys, shortcut: BrowserShortcut): String? {
    val taken = takenFor(shortcut, keys) ?: return null
    val after = with(shortcut, keys)
    val page = taken.inPage
    val terminal = taken.inTerminal
    return when {
        page != null && terminal != null ->
            "${page.command.label} has these keys, and in a terminal ${terminal.command.label} has them. " +
                "If you move them here, neither has them."
        page != null -> {
            val left = after.keysOf(page)?.text ?: after.keysOf(page, inTerminal = true)?.let { "${it.text} in a terminal" }
            "${page.command.label} has these keys. If you move them here, it ${left?.let { "still has $it" } ?: "has none"}."
        }
        else -> {
            val left = terminal?.let { after.keysOf(it, inTerminal = true) }?.text
            "In a terminal, ${terminal?.command?.label} has these keys. " +
                "If you move them here, it ${left?.let { "still has $it" } ?: "has none"} there."
        }
    }
}

/**
 * Which keys of [shortcut] stop working when it gets [keys], the second ones and those of a terminal
 * with the others. Null when it has only one set of keys, for which the new ones evidently come.
 */
internal fun ShortcutTable.whatStops(keys: ShortcutKeys, shortcut: BrowserShortcut): String? {
    val after = with(shortcut, keys)
    val inPage = allKeysOf(shortcut)
    val inTerminal = allKeysOf(shortcut, inTerminal = true)
    if ((inPage + inTerminal).distinct().size < 2) return null
    val stop = worthNaming(inPage) - after.allKeysOf(shortcut).toSet()
    val stopThere = inTerminal - inPage.toSet() - after.allKeysOf(shortcut, inTerminal = true).toSet()
    val named = listOfNotNull(
        inWords(stop)?.let { "$it will stop working" },
        inWords(stopThere)?.let { if (stop.isEmpty()) "In a terminal $it will stop working" else "and $it in a terminal" }
    )
    return if (named.isEmpty()) null else named.joinToString(", ") + "."
}

/** Without those that only add Shift to another of them: they are there for a Plus that takes Shift. */
private fun worthNaming(keys: List<ShortcutKeys>) = keys.filterNot { it.shift && it.copy(shift = false) in keys }

/** "Ctrl+R", "Ctrl+R and F5", "A, B and C"; null for none. */
private fun inWords(keys: List<ShortcutKeys>): String? = when (keys.size) {
    0 -> null
    1 -> keys.single().text
    else -> keys.dropLast(1).joinToString(", ") { it.text } + " and " + keys.last().text
}

/**
 * What there is to say about terminals once [shortcut] has [keys]: that they don't work there, or
 * that they do and programs, which [wouldMiss] them, had them until now. Null for nothing.
 */
internal fun ShortcutTable.inTerminalWith(keys: ShortcutKeys, shortcut: BrowserShortcut, wouldMiss: Boolean): String? {
    val there = with(shortcut, keys).allKeysOf(shortcut, inTerminal = true)
    return when {
        keys in there -> "Programs in a terminal will no longer get ${keys.text}."
            .takeIf { wouldMiss && commandFor(keys, inTerminal = true) == null }
        there.isEmpty() -> "In a terminal the shell gets ${keys.text}."
        else -> "In a terminal it's ${there.first().text}."
    }
}

/** Asks for the new keys of [shortcut]. Whatever is pressed while it is open is taken by a [KeyRecorder]. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun ChooseKeysDialog(shortcut: BrowserShortcut, shortcuts: Shortcuts, onDismiss: () -> Unit) {
    val command = shortcut.command
    val table = shortcuts.table
    val choose by rememberUpdatedState { keys: ShortcutKeys? ->
        shortcuts.choose(shortcut, keys)
        onDismiss()
    }
    val leave by rememberUpdatedState(onDismiss)
    val recorder = remember(shortcut) { KeyRecorder(shortcut, onUse = { choose(it) }, onLeave = { leave() }) }
    val field = remember { FocusRequester() }
    var fieldHasFocus by remember { mutableStateOf(false) }
    val takeKey = { event: KeyEvent ->
        val taken = recorder.onKey(event.nativeKeyEvent, fieldHasFocus)
        // Pressed on a button, they are shown in the field all the same. Enter confirms them there
        if (taken && !fieldHasFocus) runCatching { field.requestFocus() }
        taken
    }
    val usable = recorder.usable
    val whoHas = usable?.let { table.whoHas(it, shortcut) }

    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .widthIn(max = 440.dp)
            // Before the keyboard app, which has keys of its own. Where that comes too early for the
            // dialog to hear of it, the second gets the same keys, and none twice
            .onPreInterceptKeyBeforeSoftKeyboard(takeKey)
            .onPreviewKeyEvent(takeKey)
            .testTag("shortcut_dialog"),
        title = { Text("Keys for ${command.label}") },
        text = {
            LaunchedEffect(Unit) { runCatching { field.requestFocus() } }
            ForgetsHeldInOtherWindows(recorder)
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                // The keys and what there is to say about them, or only that where it is too low for both
                Column(
                    modifier = Modifier.comesInSight(recorder.pressed),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    PressedKeysField(
                        recorder = recorder,
                        label = "New keys for ${command.label}",
                        hasFocus = fieldHasFocus,
                        modifier = Modifier
                            .focusRequester(field)
                            .onFocusChanged { fieldHasFocus = it.isFocused }
                    )
                    PressedKeysNote(
                        problem = recorder.pressed?.problem,
                        note = if (usable == null) {
                            "Hold Ctrl or Alt with another key, or use F1 to F12. Keys that Android keeps for itself never get here."
                        } else {
                            listOfNotNull(
                                whoHas,
                                table.whatStops(usable, shortcut),
                                table.inTerminalWith(usable, shortcut, recorder.pressed?.wouldMiss == true)
                            ).joinToString(" ")
                        },
                        modifier = Modifier.comesInSight(recorder.pressed)
                    )
                }
                FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    TextButton(
                        onClick = { choose(null) },
                        enabled = if (shortcut in table.chosen) table.chosen[shortcut] != null else command.keys != null,
                        modifier = Modifier.testTag("shortcut_none")
                    ) {
                        Text("No keys")
                    }
                    // A command that comes without keys has its standard with the first button
                    command.keys?.let { standard ->
                        TextButton(
                            onClick = {
                                if (table.takenFor(shortcut, standard) == null) {
                                    choose(standard)
                                } else {
                                    // Another command has them by now: asked as if they had been pressed
                                    recorder.show(standard)
                                    field.requestFocus()
                                }
                            },
                            enabled = table.keysOf(shortcut) != standard,
                            modifier = Modifier.testTag("shortcut_standard")
                        ) {
                            Text("Standard keys (${standard.text})")
                        }
                    }
                }
            }
        },
        confirmButton = {
            PrimaryDialogButton(
                label = if (whoHas == null) "Use these keys" else "Move them here",
                enabled = usable != null,
                modifier = Modifier.testTag("shortcut_use")
            ) { usable?.let { choose(it) } }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("shortcut_cancel")) { Text("Cancel") }
        }
    )
}

/** Alt+Tab is let go in another window, and [recorder] hears nothing of it: it still showed Alt on the way back. */
@Composable
private fun ForgetsHeldInOtherWindows(recorder: KeyRecorder) {
    val view = LocalView.current
    DisposableEffect(view, recorder) {
        val listener = ViewTreeObserver.OnWindowFocusChangeListener { hasFocus -> if (!hasFocus) recorder.forgetHeld() }
        view.viewTreeObserver.addOnWindowFocusChangeListener(listener)
        onDispose { view.viewTreeObserver.removeOnWindowFocusChangeListener(listener) }
    }
}

/** Shows the keys as they are pressed, those held as soon as they go down. It has the focus at first, in touch mode too. */
@Composable
private fun PressedKeysField(recorder: KeyRecorder, label: String, hasFocus: Boolean, modifier: Modifier = Modifier) {
    val colors = MaterialTheme.colorScheme
    val words = recorder.held.ifEmpty { recorder.pressed?.keys?.words.orEmpty() }
    Box(
        contentAlignment = Alignment.Center,
        modifier = modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp)
            // As a text field shows that it is the one typed into, whichever way it got the focus
            .border(if (hasFocus) 2.dp else 1.dp, if (hasFocus) colors.primary else colors.outline, MaterialTheme.shapes.small)
            .focusable()
            .padding(horizontal = 16.dp, vertical = 12.dp)
            .semantics(mergeDescendants = true) {
                contentDescription = label
                liveRegion = LiveRegionMode.Polite
            }
            .testTag("shortcut_field")
    ) {
        if (words.isEmpty()) {
            Text("Press the new keys", style = MaterialTheme.typography.bodyLarge, color = colors.onSurfaceVariant)
        } else {
            KeyCaps(
                words = words,
                modifier = Modifier.clearAndSetSemantics { text = AnnotatedString(words.joinToString("+")) },
                color = colors.onSurface,
                outline = colors.outline,
                style = MaterialTheme.typography.titleMedium
            )
        }
    }
}

/** What there is to say about the pressed keys. It has two lines from the start, so that the dialog seldom changes its height. */
@Composable
private fun PressedKeysNote(problem: String?, note: String, modifier: Modifier = Modifier) {
    val style = MaterialTheme.typography.bodyMedium
    Text(
        text = problem ?: note,
        style = style,
        color = if (problem != null) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = modifier
            .heightIn(min = with(LocalDensity.current) { (style.lineHeight * 2).toDp() })
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag("shortcut_note")
    )
}

@Composable
internal fun ConnectKeyboardDialog(shortcut: BrowserShortcut, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .widthIn(max = 400.dp)
            .testTag("shortcut_connect_keyboard"),
        title = { Text("Connect a keyboard") },
        text = {
            Text(
                text = "New keys for ${shortcut.command.label} are chosen by pressing them. Connect a keyboard first, by USB or Bluetooth.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = { PrimaryDialogButton("OK", onClick = onDismiss) }
    )
}

@Composable
internal fun StandardKeysDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .widthIn(max = 400.dp)
            .testTag("standard_keys_dialog"),
        title = { Text("Bring back all standard keys?") },
        text = {
            Text(
                text = "Every command gets the keys back that RemBrowse came with. The keys you chose are forgotten.",
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            PrimaryDialogButton("Bring back", modifier = Modifier.testTag("standard_keys_confirm"), onClick = onConfirm)
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("standard_keys_cancel")) { Text("Cancel") }
        }
    )
}
