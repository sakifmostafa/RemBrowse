package com.rembrowser.rembrowse.util

import android.view.KeyEvent

/**
 * One key and what is held with it. The key is known by its code, which follows the keyboard's
 * layout: on every layout the letter printed on the key counts.
 */
data class ShortcutKeys(
    val keyCode: Int,
    val ctrl: Boolean = false,
    val alt: Boolean = false,
    val shift: Boolean = false
) {
    companion object {
        /**
         * As they were pressed. Plus has a key of its own on some keyboards, and is Shift with = on
         * most: either is the same key here, as it always was for zooming in.
         */
        fun pressed(keyCode: Int, ctrl: Boolean, alt: Boolean, shift: Boolean) =
            ShortcutKeys(if (keyCode == KeyEvent.KEYCODE_PLUS) KeyEvent.KEYCODE_EQUALS else keyCode, ctrl, alt, shift)
    }
}

/** A command that keys can press, in the words the lists have for it, with its standard keys. */
class ShortcutCommand(
    val shortcut: BrowserShortcut,
    val label: String,
    /** The keys the hints name. Null for a command that comes without any. */
    val keys: ShortcutKeys?,
    /** Others that do the same, for hands that know them from another browser or keyboard. */
    val aliases: List<ShortcutKeys> = emptyList(),
    /** Those that reach it in a terminal, the ones to name there first. */
    val inTerminal: List<ShortcutKeys> = emptyList(),
    /** Whether the system's Keyboard Shortcuts sheet lists it, too. */
    val isInSheet: Boolean = true
)

class ShortcutGroup(val title: String, val commands: List<ShortcutCommand>)

private fun ctrl(keyCode: Int) = ShortcutKeys(keyCode, ctrl = true)
private fun ctrlShift(keyCode: Int) = ShortcutKeys(keyCode, ctrl = true, shift = true)
private fun ctrlAlt(keyCode: Int) = ShortcutKeys(keyCode, ctrl = true, alt = true)
private fun alt(keyCode: Int) = ShortcutKeys(keyCode, alt = true)
private fun altShift(keyCode: Int) = ShortcutKeys(keyCode, alt = true, shift = true)

/**
 * Every command with its standard keys, by group, in the More menu's words.
 *
 * A terminal's shell owns Ctrl+R, Ctrl+L, Ctrl+D, Ctrl+C and the rest, Alt combinations and the
 * function keys. The browser keeps Ctrl+Tab there, and Ctrl+T and Ctrl+W as everywhere else, the
 * owner's choice: the shell loses swapping two letters and deleting a word with them
 * (Alt+Backspace still deletes a word). The other letters move to Ctrl+Shift, as terminal apps do.
 * Copy and paste stay with the terminal itself (TerminalScreenView): Ctrl+C copies a selection
 * (with none it is the shell's), Ctrl+V pastes unless Settings give it to the program, and
 * Ctrl+Shift+C and V always do.
 */
val SHORTCUT_GROUPS: List<ShortcutGroup> = listOf(
    ShortcutGroup(
        "Tabs",
        listOf(
            ShortcutCommand(
                BrowserShortcut.NEW_TAB, "New tab", ctrl(KeyEvent.KEYCODE_T),
                inTerminal = listOf(ctrl(KeyEvent.KEYCODE_T), ctrlShift(KeyEvent.KEYCODE_N))
            ),
            ShortcutCommand(BrowserShortcut.NEW_PRIVATE_TAB, "New private tab", ctrlShift(KeyEvent.KEYCODE_N)),
            ShortcutCommand(
                BrowserShortcut.NEW_TERMINAL, "New terminal", ctrlShift(KeyEvent.KEYCODE_T),
                inTerminal = listOf(ctrlShift(KeyEvent.KEYCODE_T))
            ),
            ShortcutCommand(
                BrowserShortcut.CLOSE_TAB, "Close tab", ctrl(KeyEvent.KEYCODE_W),
                inTerminal = listOf(ctrl(KeyEvent.KEYCODE_W), ctrlShift(KeyEvent.KEYCODE_W))
            ),
            ShortcutCommand(BrowserShortcut.REOPEN_CLOSED_TAB, "Reopen closed tab", altShift(KeyEvent.KEYCODE_T)),
            ShortcutCommand(
                BrowserShortcut.NEXT_TAB, "Next tab", ctrl(KeyEvent.KEYCODE_TAB),
                inTerminal = listOf(ctrl(KeyEvent.KEYCODE_TAB))
            ),
            ShortcutCommand(
                BrowserShortcut.PREVIOUS_TAB, "Previous tab", ctrlShift(KeyEvent.KEYCODE_TAB),
                inTerminal = listOf(ctrlShift(KeyEvent.KEYCODE_TAB))
            )
        )
    ),
    ShortcutGroup(
        "Navigation",
        listOf(
            ShortcutCommand(BrowserShortcut.BACK, "Back", alt(KeyEvent.KEYCODE_DPAD_LEFT)),
            ShortcutCommand(BrowserShortcut.FORWARD, "Forward", alt(KeyEvent.KEYCODE_DPAD_RIGHT)),
            ShortcutCommand(BrowserShortcut.HOME, "Home page", alt(KeyEvent.KEYCODE_MOVE_HOME)),
            ShortcutCommand(
                BrowserShortcut.RELOAD, "Reload", ctrl(KeyEvent.KEYCODE_R),
                aliases = listOf(ShortcutKeys(KeyEvent.KEYCODE_F5))
            ),
            ShortcutCommand(
                BrowserShortcut.FOCUS_ADDRESS_BAR, "Address bar", ctrl(KeyEvent.KEYCODE_L),
                aliases = listOf(alt(KeyEvent.KEYCODE_D)),
                inTerminal = listOf(ctrlShift(KeyEvent.KEYCODE_L))
            ),
            // Finding the next and previous match stays on F3, Shift+F3 and Enter in the find bar.
            // Outside a terminal Ctrl+Shift+G is left to the page.
            ShortcutCommand(
                BrowserShortcut.GO_TO_ADDRESS, "Go to address", ctrl(KeyEvent.KEYCODE_G),
                inTerminal = listOf(ctrlShift(KeyEvent.KEYCODE_G))
            )
        )
    ),
    ShortcutGroup(
        "Page",
        listOf(
            ShortcutCommand(BrowserShortcut.FIND_IN_PAGE, "Find in page", ctrl(KeyEvent.KEYCODE_F)),
            ShortcutCommand(BrowserShortcut.FIND_NEXT, "Find next", ShortcutKeys(KeyEvent.KEYCODE_F3), isInSheet = false),
            ShortcutCommand(
                BrowserShortcut.FIND_PREVIOUS, "Find previous", ShortcutKeys(KeyEvent.KEYCODE_F3, shift = true), isInSheet = false
            ),
            ShortcutCommand(BrowserShortcut.PRINT, "Print", ctrl(KeyEvent.KEYCODE_P)),
            // A terminal's text has a size too. Plus is Shift with = on many keyboards, so either
            // will do; minus and 0 only without Shift: a shell undoes with Ctrl+Shift+Minus (Ctrl+_).
            zoom(
                BrowserShortcut.ZOOM_IN, "Zoom in", ctrl(KeyEvent.KEYCODE_EQUALS),
                ctrl(KeyEvent.KEYCODE_NUMPAD_ADD), ctrlShift(KeyEvent.KEYCODE_EQUALS), ctrlShift(KeyEvent.KEYCODE_NUMPAD_ADD)
            ),
            zoom(BrowserShortcut.ZOOM_OUT, "Zoom out", ctrl(KeyEvent.KEYCODE_MINUS), ctrl(KeyEvent.KEYCODE_NUMPAD_SUBTRACT)),
            zoom(BrowserShortcut.ZOOM_RESET, "Reset zoom", ctrl(KeyEvent.KEYCODE_0), ctrl(KeyEvent.KEYCODE_NUMPAD_0)),
            ShortcutCommand(
                BrowserShortcut.READER_VIEW, "Reader view", ctrlAlt(KeyEvent.KEYCODE_R),
                aliases = listOf(ShortcutKeys(KeyEvent.KEYCODE_F9))
            ),
            ShortcutCommand(BrowserShortcut.TOGGLE_BOOKMARK, "Bookmark this page", ctrl(KeyEvent.KEYCODE_D)),
            ShortcutCommand(
                BrowserShortcut.SCREENSHOT, "Take screenshot", ctrlAlt(KeyEvent.KEYCODE_S),
                inTerminal = listOf(ctrlAlt(KeyEvent.KEYCODE_S))
            )
        )
    ),
    ShortcutGroup(
        "Developer tools",
        listOf(
            ShortcutCommand(
                BrowserShortcut.DEV_TOOLS, "Developer tools", ctrlShift(KeyEvent.KEYCODE_I),
                aliases = listOf(ShortcutKeys(KeyEvent.KEYCODE_F12))
            ),
            ShortcutCommand(BrowserShortcut.PICK_ELEMENT, "Pick an element to inspect", ctrlShift(KeyEvent.KEYCODE_C)),
            ShortcutCommand(BrowserShortcut.PAGE_CONSOLE, "Page console", ctrlShift(KeyEvent.KEYCODE_J))
        )
    ),
    ShortcutGroup(
        "Split view",
        listOf(
            ShortcutCommand(
                BrowserShortcut.TOGGLE_SPLIT_VIEW, "Split view on or off", ctrl(KeyEvent.KEYCODE_BACKSLASH),
                inTerminal = listOf(ctrlShift(KeyEvent.KEYCODE_BACKSLASH))
            ),
            ShortcutCommand(BrowserShortcut.LAYOUT_SINGLE, "Single pane", ctrl(KeyEvent.KEYCODE_1)),
            ShortcutCommand(BrowserShortcut.LAYOUT_SIDE_BY_SIDE, "Side by side", ctrl(KeyEvent.KEYCODE_2)),
            ShortcutCommand(BrowserShortcut.LAYOUT_STACKED, "Stacked", ctrl(KeyEvent.KEYCODE_3)),
            ShortcutCommand(BrowserShortcut.LAYOUT_GRID, "Grid", ctrl(KeyEvent.KEYCODE_4)),
            ShortcutCommand(BrowserShortcut.LAYOUT_ONE_AND_TWO, "One left, two right", ctrl(KeyEvent.KEYCODE_5))
        )
    ),
    ShortcutGroup(
        "RemBrowse",
        listOf(
            ShortcutCommand(
                BrowserShortcut.COMMAND_PALETTE, "Command palette", ctrl(KeyEvent.KEYCODE_K),
                inTerminal = listOf(ctrlShift(KeyEvent.KEYCODE_K))
            ),
            ShortcutCommand(BrowserShortcut.OPEN_HISTORY, "History", ctrl(KeyEvent.KEYCODE_H)),
            ShortcutCommand(BrowserShortcut.OPEN_DOWNLOADS, "Downloads", ctrl(KeyEvent.KEYCODE_J)),
            ShortcutCommand(
                BrowserShortcut.OPEN_SETTINGS, "Settings", ctrl(KeyEvent.KEYCODE_COMMA),
                inTerminal = listOf(ctrlShift(KeyEvent.KEYCODE_COMMA))
            ),
            ShortcutCommand(BrowserShortcut.TOGGLE_WEB_PANEL, "Show or hide web panel", keys = null)
        )
    )
)

/** The zoom keys are the same everywhere. */
private fun zoom(shortcut: BrowserShortcut, label: String, keys: ShortcutKeys, vararg aliases: ShortcutKeys) =
    ShortcutCommand(shortcut, label, keys, aliases.toList(), inTerminal = listOf(keys) + aliases)

/** The command's words and standard keys. Every command is in a group, a test sees to it. */
val BrowserShortcut.command: ShortcutCommand
    get() = COMMANDS.getValue(this)

private val COMMANDS: Map<BrowserShortcut, ShortcutCommand> =
    SHORTCUT_GROUPS.flatMap { it.commands }.associateBy { it.shortcut }

/**
 * What the browser keeps for itself while the page's developer tools have the keyboard: tabs, the
 * address bar, the palette, Settings, the web panel, and what is about the page beside them. Every other key is
 * theirs, as Ctrl+F, Ctrl+P, Ctrl+S and the zoom keys are.
 */
private val KEPT_IN_DEV_TOOLS = setOf(
    BrowserShortcut.NEW_TAB, BrowserShortcut.NEW_PRIVATE_TAB, BrowserShortcut.NEW_TERMINAL, BrowserShortcut.CLOSE_TAB,
    BrowserShortcut.REOPEN_CLOSED_TAB, BrowserShortcut.NEXT_TAB, BrowserShortcut.PREVIOUS_TAB,
    BrowserShortcut.FOCUS_ADDRESS_BAR, BrowserShortcut.COMMAND_PALETTE, BrowserShortcut.OPEN_SETTINGS,
    BrowserShortcut.RELOAD, BrowserShortcut.SCREENSHOT, BrowserShortcut.DEV_TOOLS, BrowserShortcut.PICK_ELEMENT,
    BrowserShortcut.PAGE_CONSOLE, BrowserShortcut.TOGGLE_WEB_PANEL
)

/** Who else has keys that are about to be chosen: in a page, and in a terminal when it is another one there. */
data class KeysTaken(val inPage: BrowserShortcut?, val inTerminal: BrowserShortcut?)

/**
 * Which keys press which command, in a page, in a terminal and in the developer tools. Presses are
 * looked up here, and every hint, the list in Settings and the system's sheet read it, so none of
 * them can name keys that do something else.
 *
 * [chosen] holds what somebody chose instead of the standard keys, null for no keys; never what is
 * standard anyway, which for a command that comes without keys is none. A command in it
 * has those keys alone, without its standard ones and their aliases. Chosen keys come before
 * standard ones: the command that had them goes without for as long as they are chosen, so nothing
 * has to be remembered about it, and it has them back as soon as they are given up.
 */
class ShortcutTable(val chosen: Map<BrowserShortcut, ShortcutKeys?> = emptyMap()) {

    private val pageKeys = HashMap<ShortcutKeys, BrowserShortcut>()
    private val terminalKeys = HashMap<ShortcutKeys, BrowserShortcut>()

    init {
        // Were two saved with the same keys, the first in the list has them, whatever was saved first
        for (command in COMMANDS.values) {
            val keys = chosen[command.shortcut] ?: continue
            pageKeys.putIfAbsent(keys, command.shortcut)
            if (reachesBrowserInTerminal(keys)) terminalKeys.putIfAbsent(keys, command.shortcut)
        }
        for (command in COMMANDS.values) {
            if (command.shortcut in chosen) continue
            (listOfNotNull(command.keys) + command.aliases).forEach { pageKeys.putIfAbsent(it, command.shortcut) }
            command.inTerminal.forEach { terminalKeys.putIfAbsent(it, command.shortcut) }
        }
    }

    /**
     * The command that [keys] press, where the keyboard is. [typesCharacter]: the right Alt key
     * writes something with this key (@ with Q on a German keyboard). What was chosen with the left
     * one leaves that to the text; the standard keys never asked.
     */
    fun commandFor(
        keys: ShortcutKeys,
        inTerminal: Boolean = false,
        inDevTools: Boolean = false,
        typesCharacter: Boolean = false
    ): BrowserShortcut? {
        val shortcut = (if (inTerminal) terminalKeys else pageKeys)[keys] ?: return null
        if (inDevTools && shortcut !in KEPT_IN_DEV_TOOLS) return null
        return shortcut.takeUnless { typesCharacter && it in chosen }
    }

    /** All keys that press [shortcut] there, the ones to name first. Empty when it has none. */
    fun allKeysOf(shortcut: BrowserShortcut, inTerminal: Boolean = false, inDevTools: Boolean = false): List<ShortcutKeys> {
        val command = shortcut.command
        val its = when {
            shortcut in chosen -> listOfNotNull(chosen[shortcut])
            inTerminal -> command.inTerminal
            else -> listOfNotNull(command.keys) + command.aliases
        }
        return its.filter { commandFor(it, inTerminal, inDevTools) == shortcut }
    }

    /** The keys to name for [shortcut], or null when it has none there. */
    fun keysOf(shortcut: BrowserShortcut, inTerminal: Boolean = false, inDevTools: Boolean = false): ShortcutKeys? =
        allKeysOf(shortcut, inTerminal, inDevTools).firstOrNull()

    /** Who would lose [keys] if [shortcut] got them ([with]), or null when nobody else has them. */
    fun takenFor(shortcut: BrowserShortcut, keys: ShortcutKeys): KeysTaken? {
        val page = pageKeys[keys].takeIf { it != shortcut }
        // With its standard keys a command has its standard ones in a terminal, not these
        val terminal = terminalKeys[keys].takeIf {
            it != shortcut && it != page && keys != shortcut.command.keys && reachesBrowserInTerminal(keys)
        }
        return if (page == null && terminal == null) null else KeysTaken(page, terminal)
    }

    /**
     * The table with [keys] for [shortcut], null for none. Another command they were chosen for is
     * then without keys. Its standard keys mean no choice, so that their aliases are back as well.
     */
    fun with(shortcut: BrowserShortcut, keys: ShortcutKeys?): ShortcutTable {
        val next = LinkedHashMap(chosen)
        fun choose(command: BrowserShortcut, its: ShortcutKeys?) {
            if (its == command.command.keys) next.remove(command) else next[command] = its
        }
        if (keys != null) {
            for ((other, itsKeys) in chosen) if (other != shortcut && itsKeys == keys) choose(other, null)
        }
        choose(shortcut, keys)
        return ShortcutTable(next)
    }

    /**
     * What the system's Keyboard Shortcuts sheet lists, by group: the commands that have keys where
     * the keyboard is ([inTerminal], [inDevTools]), with those keys. A group left empty is left out.
     */
    fun helpGroups(inTerminal: Boolean = false, inDevTools: Boolean = false): List<Pair<String, List<ShortcutHelp>>> =
        SHORTCUT_GROUPS.map { group ->
            group.title to group.commands.filter { it.isInSheet }.mapNotNull { command ->
                keysOf(command.shortcut, inTerminal, inDevTools)?.let { keys ->
                    ShortcutHelp(command.label, keys.keyCode, keys.ctrl, keys.shift, keys.alt, command.shortcut)
                }
            }
        }.filter { (_, rows) -> rows.isNotEmpty() }

    companion object {
        private val STANDARD_IN_TERMINAL = COMMANDS.values.flatMapTo(HashSet()) { it.inTerminal }

        /** The table of somebody who never chose any keys. */
        val STANDARD = ShortcutTable()

        /**
         * Whether chosen [keys] are RemBrowse's in a terminal, too, where the shell comes first:
         * only with two of Ctrl, Alt and Shift, or if the browser has them there anyway (Ctrl+T,
         * Ctrl+Tab). Some programs have a use for the former as well, as Bash has for
         * Ctrl+Shift+Minus, which undoes: the dialog says so before they are chosen.
         */
        fun reachesBrowserInTerminal(keys: ShortcutKeys): Boolean =
            listOf(keys.ctrl, keys.alt, keys.shift).count { it } >= 2 || keys in STANDARD_IN_TERMINAL
    }
}
