package com.rembrowser.rembrowse.ui

import android.view.KeyEvent
import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import com.rembrowser.rembrowse.data.NoShortcutsSaved
import com.rembrowser.rembrowse.data.ShortcutStore
import com.rembrowser.rembrowse.data.chosenKeys
import com.rembrowser.rembrowse.data.savedText
import com.rembrowser.rembrowse.util.BrowserShortcut
import com.rembrowser.rembrowse.util.KeyboardShortcuts
import com.rembrowser.rembrowse.util.ShortcutKeys
import com.rembrowser.rembrowse.util.ShortcutTable

/**
 * The keys of RemBrowse's commands as they are now, for every window: what is pressed, the hints,
 * the system's sheet and the list in Settings all read the one [table]. Used on the main thread.
 */
@Stable
class Shortcuts(private val store: ShortcutStore = NoShortcutsSaved) {

    /** Replaced as a whole when keys are chosen; what is on screen and names keys follows. */
    var table by mutableStateOf(ShortcutTable(chosenKeys(store.load())))
        private set

    /** The command that the press [event] gives ([KeyboardShortcuts.resolve]), by the [table] of now. */
    fun commandFor(event: KeyEvent, inTerminal: Boolean = false, inDevTools: Boolean = false): BrowserShortcut? =
        KeyboardShortcuts.resolve(
            keyCode = event.keyCode,
            ctrl = event.isCtrlPressed,
            shift = event.isShiftPressed,
            alt = event.isAltPressed,
            meta = event.isMetaPressed,
            repeatCount = event.repeatCount,
            inTerminal = inTerminal,
            inDevTools = inDevTools,
            typesCharacter = event.typesWithRightAlt,
            table = table
        )

    /**
     * Whether the press [event] gives [shortcut], with a page's keys or with a terminal's. For a
     * dialog that its own shortcut closes again: a window of its own gets the keys itself.
     */
    fun isPress(event: KeyEvent, shortcut: BrowserShortcut): Boolean =
        commandFor(event) == shortcut || commandFor(event, inTerminal = true) == shortcut

    /** Gives [shortcut] these [keys], null for none, and takes them from the command that had them ([ShortcutTable.with]). */
    fun choose(shortcut: BrowserShortcut, keys: ShortcutKeys?) {
        val before = table.chosen
        table = table.with(shortcut, keys)
        val now = table.chosen
        // The command itself even without a difference: what a newer version saved for it is over
        val changed = BrowserShortcut.entries.filter {
            it == shortcut || it in before != it in now || before[it] != now[it]
        }
        store.save(changed.associate { it.id to if (it in now) savedText(now[it]) else null })
    }

    fun useStandardKeys() {
        table = ShortcutTable.STANDARD
        store.clear()
    }
}

/** The right Alt key, held by itself, writes something with this key, as on keyboards for most languages but English. */
val KeyEvent.typesWithRightAlt: Boolean
    get() = metaState and (KeyEvent.META_ALT_LEFT_ON or KeyEvent.META_ALT_RIGHT_ON) == KeyEvent.META_ALT_RIGHT_ON && unicodeChar != 0

/**
 * The keys that hints name. A hint reads them itself (`ShortcutHint`), so that new keys recompose
 * the hints and not the menus around them. By default the standard keys, for tests and previews.
 */
val LocalShortcuts = staticCompositionLocalOf { Shortcuts() }

/**
 * Whether the pane in front is a terminal that hears the keys, where other keys give the commands, or
 * none. For what acts on that pane, wherever it is itself; RemBrowseScreen provides it.
 */
val LocalTerminalInFront = compositionLocalOf { false }
