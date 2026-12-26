package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.ui.LocalShortcuts
import com.rembrowser.rembrowse.ui.LocalTerminalInFront
import com.rembrowser.rembrowse.util.BrowserShortcut
import com.rembrowser.rembrowse.util.ShortcutKeys
import com.rembrowser.rembrowse.util.text

/**
 * The keys of [shortcut] in a line of text ("Ctrl+K"), or null when it has none: a page's keys, as
 * the start page and Settings name them. No hint is written out by hand, since people choose the
 * keys themselves (ShortcutHintsTest looks for any that is).
 */
@Composable
fun shortcutText(shortcut: BrowserShortcut): String? = LocalShortcuts.current.table.keysOf(shortcut)?.text

/**
 * The keys of [shortcut] that work in the pane in front, or null when it has none there. For what
 * acts on that pane: the toolbar, the menus, the palette and the notices.
 */
@Composable
internal fun keysInFront(shortcut: BrowserShortcut): ShortcutKeys? =
    LocalShortcuts.current.table.keysOf(shortcut, inTerminal = LocalTerminalInFront.current)

/** The keys of [shortcut] that work in the pane in front, for a menu's row or a tooltip; nothing when it has none there. */
@Composable
fun ShortcutHint(shortcut: BrowserShortcut, color: Color = MaterialTheme.colorScheme.onSurfaceVariant) {
    keysInFront(shortcut)?.let { ShortcutHint(text = it.text, color = color) }
}

/**
 * A line of [text] that names keys ("Ctrl+Page Up") in the parts it may be broken between: each key
 * with the plus after it. Without a sign for it (a zero width space) no line ends after a plus, and
 * with an ordinary space one could end inside a key's name.
 */
internal fun unbrokenKeys(text: String): List<String> {
    val keys = text.replace(' ', '\u00A0').split('+')
    return keys.mapIndexed { index, key -> if (index < keys.lastIndex) "$key+\u200B" else key }
}

/**
 * Keys as they look on a keyboard, each of the [words] on its own, on another line where one is too
 * short for them. [align] says where a shorter line stands.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeyCaps(
    words: List<String>,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    outline: Color = MaterialTheme.colorScheme.outlineVariant,
    style: TextStyle = MaterialTheme.typography.labelMedium,
    align: Alignment.Horizontal = Alignment.Start
) {
    FlowRow(
        modifier = modifier.then(rememberKeyLines(words, style, padding = KeyCapPadding, gap = KeyCapGap)),
        horizontalArrangement = Arrangement.spacedBy(KeyCapGap, align),
        verticalArrangement = Arrangement.spacedBy(KeyCapGap)
    ) {
        words.forEach { word ->
            Text(
                text = word,
                style = style,
                color = color,
                modifier = Modifier
                    .border(1.dp, outline, MaterialTheme.shapes.extraSmall)
                    .padding(horizontal = KeyCapPadding, vertical = 2.dp)
            )
        }
    }
}

private val KeyCapPadding = 6.dp
private val KeyCapGap = 4.dp
