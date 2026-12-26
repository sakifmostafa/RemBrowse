package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.ui.LocalShortcuts
import com.rembrowser.rembrowse.util.BrowserShortcut
import com.rembrowser.rembrowse.util.text

/**
 * The keys of [shortcut] in a line of text ("Ctrl+K"), or null when it has none. No hint is written
 * out by hand, since people choose the keys themselves (ShortcutHintsTest looks for any that is).
 */
@Composable
fun shortcutText(shortcut: BrowserShortcut): String? = LocalShortcuts.current.table.keysOf(shortcut)?.text

/** The keys of [shortcut] at the trailing edge of a menu's row; nothing when it has none. */
@Composable
fun ShortcutHint(shortcut: BrowserShortcut) {
    shortcutText(shortcut)?.let { ShortcutHint(text = it) }
}

/** Keys as they look on a keyboard, each of the [words] on its own. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun KeyCaps(
    words: List<String>,
    modifier: Modifier = Modifier,
    color: Color = MaterialTheme.colorScheme.onSurfaceVariant,
    outline: Color = MaterialTheme.colorScheme.outlineVariant,
    style: TextStyle = MaterialTheme.typography.labelMedium
) {
    FlowRow(
        modifier = modifier,
        horizontalArrangement = Arrangement.spacedBy(4.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        words.forEach { word ->
            Text(
                text = word,
                style = style,
                color = color,
                maxLines = 1,
                modifier = Modifier
                    .border(1.dp, outline, MaterialTheme.shapes.extraSmall)
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
    }
}
