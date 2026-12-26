package com.rembrowser.rembrowse.util

import android.view.KeyEvent

enum class BrowserShortcut {
    NEW_TAB,

    /** Ctrl+Shift+N, as in Chrome. In a terminal those keys are the shell window's "new tab". */
    NEW_PRIVATE_TAB,

    /** A new terminal tab (Ctrl+Shift+T everywhere, as in terminal apps). */
    NEW_TERMINAL,
    CLOSE_TAB,

    /** Alt+Shift+T: Ctrl+Shift+T, which other browsers use, opens a terminal here. */
    REOPEN_CLOSED_TAB,
    FOCUS_ADDRESS_BAR,
    RELOAD,
    BACK,
    FORWARD,

    /** The home page chosen in Settings (Alt+Home, as in Chrome and Firefox). */
    HOME,
    NEXT_TAB,
    PREVIOUS_TAB,
    TOGGLE_BOOKMARK,
    COMMAND_PALETTE,
    OPEN_SETTINGS,
    OPEN_DOWNLOADS,
    OPEN_HISTORY,
    TOGGLE_SPLIT_VIEW,
    LAYOUT_SINGLE,
    LAYOUT_SIDE_BY_SIDE,
    LAYOUT_STACKED,
    LAYOUT_GRID,

    /** One pane on the left, two stacked on the right. */
    LAYOUT_ONE_AND_TWO,
    FIND_IN_PAGE,
    FIND_NEXT,
    FIND_PREVIOUS,

    /** The Go to address popup (Ctrl+G). */
    GO_TO_ADDRESS,

    /** The print dialog for the page (Ctrl+P), which can also save it as a PDF. */
    PRINT,

    /** Take a screenshot of part of the window (Ctrl+Alt+S, also in a terminal). */
    SCREENSHOT,

    /** The page larger or smaller, or back to the usual size; in a terminal, its text. */
    ZOOM_IN,
    ZOOM_OUT,
    ZOOM_RESET,

    /** The article alone, or its page again (F9, or Ctrl+Alt+R as many laptops have no F keys). */
    READER_VIEW,

    /** The page's developer tools, open or closed (F12 and Ctrl+Shift+I, as in every other browser). */
    DEV_TOOLS,

    /** Choosing an element of the page to see in them, or no more (Ctrl+Shift+C, which copies in a terminal). */
    PICK_ELEMENT,

    /** The page's console, in them (Ctrl+Shift+J). */
    PAGE_CONSOLE
}

/** What a key does while the screenshot overlay is up. */
enum class ScreenCaptureKey {
    /** Esc (or a keyboard's Back key): close the overlay, taking nothing. */
    CANCEL,

    /** Enter: take the focused pane, or the tab switcher when it is open. */
    CAPTURE_FOCUSED,

    /**
     * P, alone: take the whole page, scrolled-out parts included, of the pane under the mouse, or
     * of the focused pane (see [com.rembrowser.rembrowse.model.CaptureGeometry.wholePageTarget]).
     */
    CAPTURE_WHOLE_PAGE,

    /** Any other key is kept from the page and the terminal underneath while the overlay is up. */
    SWALLOW,

    /** System keys (volume, power, media, the system's own Back) carry on as usual. */
    PASS,

    /**
     * The release of a modifier key (Shift, Ctrl, Alt and the rest) pressed before the overlay
     * came up, as Ctrl and Alt of Ctrl+Alt+S are: it goes to the page that saw the press, so the
     * page doesn't keep the key held. A release types nothing.
     */
    RELEASE_TO_PAGE
}

/**
 * One row of the system's Keyboard Shortcuts sheet (Meta+/): its [label], the key and modifiers
 * that press it, and the [shortcut] those keys resolve to, so the sheet can never list keys that
 * do something else.
 */
data class ShortcutHelp(
    val label: String,
    val keyCode: Int,
    val ctrl: Boolean = true,
    val shift: Boolean = false,
    val alt: Boolean = false,
    val shortcut: BrowserShortcut
)

/**
 * One key of the screenshot overlay as the system's Keyboard Shortcuts sheet lists it: [keyCode],
 * pressed alone while the overlay is up, does [key] (checked against
 * [KeyboardShortcuts.screenCaptureKey], so the sheet can't list a key that does something else).
 */
data class ScreenCaptureKeyHelp(val label: String, val keyCode: Int, val key: ScreenCaptureKey)

/** Maps a hardware key press to a browser command. Pure so it can be unit tested on the JVM. */
object KeyboardShortcuts {

    /** The overlay's key for the whole page, as its button's tooltip names it. */
    const val WHOLE_PAGE_KEY = "P"

    /**
     * The screenshot overlay's own keys, a group of their own after [HELP_GROUPS] in the sheet.
     * The overlay has the keyboard while it is up, a terminal's included, so they are the same
     * everywhere.
     */
    val SCREEN_CAPTURE_HELP: Pair<String, List<ScreenCaptureKeyHelp>> = "While taking a screenshot" to listOf(
        ScreenCaptureKeyHelp("Capture the focused pane", KeyEvent.KEYCODE_ENTER, ScreenCaptureKey.CAPTURE_FOCUSED),
        ScreenCaptureKeyHelp("Capture the whole page", KeyEvent.KEYCODE_P, ScreenCaptureKey.CAPTURE_WHOLE_PAGE),
        ScreenCaptureKeyHelp("Cancel the screenshot", KeyEvent.KEYCODE_ESCAPE, ScreenCaptureKey.CANCEL)
    )

    /**
     * What the system's Keyboard Shortcuts sheet lists, by group, in the More menu's words: the
     * shortcuts as they work outside a terminal. [helpGroups] gives them as they work in a
     * terminal; the terminal's own keys are in the user guide.
     */
    val HELP_GROUPS: List<Pair<String, List<ShortcutHelp>>> = listOf(
        "Tabs" to listOf(
            ShortcutHelp("New tab", KeyEvent.KEYCODE_T, shortcut = BrowserShortcut.NEW_TAB),
            ShortcutHelp("New private tab", KeyEvent.KEYCODE_N, shift = true, shortcut = BrowserShortcut.NEW_PRIVATE_TAB),
            ShortcutHelp("New terminal", KeyEvent.KEYCODE_T, shift = true, shortcut = BrowserShortcut.NEW_TERMINAL),
            ShortcutHelp("Close tab", KeyEvent.KEYCODE_W, shortcut = BrowserShortcut.CLOSE_TAB),
            ShortcutHelp(
                "Reopen closed tab",
                KeyEvent.KEYCODE_T,
                ctrl = false,
                shift = true,
                alt = true,
                shortcut = BrowserShortcut.REOPEN_CLOSED_TAB
            ),
            ShortcutHelp("Next tab", KeyEvent.KEYCODE_TAB, shortcut = BrowserShortcut.NEXT_TAB),
            ShortcutHelp("Previous tab", KeyEvent.KEYCODE_TAB, shift = true, shortcut = BrowserShortcut.PREVIOUS_TAB)
        ),
        "Navigation" to listOf(
            ShortcutHelp("Back", KeyEvent.KEYCODE_DPAD_LEFT, ctrl = false, alt = true, shortcut = BrowserShortcut.BACK),
            ShortcutHelp("Forward", KeyEvent.KEYCODE_DPAD_RIGHT, ctrl = false, alt = true, shortcut = BrowserShortcut.FORWARD),
            ShortcutHelp("Home page", KeyEvent.KEYCODE_MOVE_HOME, ctrl = false, alt = true, shortcut = BrowserShortcut.HOME),
            ShortcutHelp("Reload", KeyEvent.KEYCODE_R, shortcut = BrowserShortcut.RELOAD),
            ShortcutHelp("Address bar", KeyEvent.KEYCODE_L, shortcut = BrowserShortcut.FOCUS_ADDRESS_BAR),
            ShortcutHelp("Go to address", KeyEvent.KEYCODE_G, shortcut = BrowserShortcut.GO_TO_ADDRESS)
        ),
        "Page" to listOf(
            ShortcutHelp("Find in page", KeyEvent.KEYCODE_F, shortcut = BrowserShortcut.FIND_IN_PAGE),
            ShortcutHelp("Print", KeyEvent.KEYCODE_P, shortcut = BrowserShortcut.PRINT),
            ShortcutHelp("Zoom in", KeyEvent.KEYCODE_EQUALS, shortcut = BrowserShortcut.ZOOM_IN),
            ShortcutHelp("Zoom out", KeyEvent.KEYCODE_MINUS, shortcut = BrowserShortcut.ZOOM_OUT),
            ShortcutHelp("Reset zoom", KeyEvent.KEYCODE_0, shortcut = BrowserShortcut.ZOOM_RESET),
            ShortcutHelp("Reader view", KeyEvent.KEYCODE_R, alt = true, shortcut = BrowserShortcut.READER_VIEW),
            ShortcutHelp("Bookmark this page", KeyEvent.KEYCODE_D, shortcut = BrowserShortcut.TOGGLE_BOOKMARK),
            ShortcutHelp("Take screenshot", KeyEvent.KEYCODE_S, alt = true, shortcut = BrowserShortcut.SCREENSHOT)
        ),
        "Developer tools" to listOf(
            ShortcutHelp("Developer tools", KeyEvent.KEYCODE_I, shift = true, shortcut = BrowserShortcut.DEV_TOOLS),
            ShortcutHelp("Pick an element to inspect", KeyEvent.KEYCODE_C, shift = true, shortcut = BrowserShortcut.PICK_ELEMENT),
            ShortcutHelp("Page console", KeyEvent.KEYCODE_J, shift = true, shortcut = BrowserShortcut.PAGE_CONSOLE)
        ),
        "Split view" to listOf(
            ShortcutHelp("Split view on or off", KeyEvent.KEYCODE_BACKSLASH, shortcut = BrowserShortcut.TOGGLE_SPLIT_VIEW),
            ShortcutHelp("Single pane", KeyEvent.KEYCODE_1, shortcut = BrowserShortcut.LAYOUT_SINGLE),
            ShortcutHelp("Side by side", KeyEvent.KEYCODE_2, shortcut = BrowserShortcut.LAYOUT_SIDE_BY_SIDE),
            ShortcutHelp("Stacked", KeyEvent.KEYCODE_3, shortcut = BrowserShortcut.LAYOUT_STACKED),
            ShortcutHelp("Grid", KeyEvent.KEYCODE_4, shortcut = BrowserShortcut.LAYOUT_GRID),
            ShortcutHelp("One left, two right", KeyEvent.KEYCODE_5, shortcut = BrowserShortcut.LAYOUT_ONE_AND_TWO)
        ),
        "RemBrowse" to listOf(
            ShortcutHelp("Command palette", KeyEvent.KEYCODE_K, shortcut = BrowserShortcut.COMMAND_PALETTE),
            ShortcutHelp("History", KeyEvent.KEYCODE_H, shortcut = BrowserShortcut.OPEN_HISTORY),
            ShortcutHelp("Downloads", KeyEvent.KEYCODE_J, shortcut = BrowserShortcut.OPEN_DOWNLOADS),
            ShortcutHelp("Settings", KeyEvent.KEYCODE_COMMA, shortcut = BrowserShortcut.OPEN_SETTINGS)
        )
    )

    /**
     * [HELP_GROUPS] as they work where the keyboard is. With a terminal focused ([inTerminal], as
     * [resolve] is asked), each row is checked against [resolve]: it keeps its keys where they
     * still reach the browser (Ctrl+T, Ctrl+W, Ctrl+Tab, Ctrl+Shift+T, Ctrl+Alt+S), takes the
     * Ctrl+Shift version of its Ctrl keys where that is what reaches it (Address bar, Go to
     * address, Command palette, Settings, Split view on or off), and is left out otherwise; a
     * group left empty is left out too. So the sheet can't list keys that do something else. With
     * the developer tools focused ([inDevTools]) it leaves out those that are theirs.
     */
    fun helpGroups(inTerminal: Boolean, inDevTools: Boolean = false): List<Pair<String, List<ShortcutHelp>>> =
        HELP_GROUPS
            .map { (title, rows) -> title to rows.mapNotNull { it.asWorkingIn(inTerminal, inDevTools) } }
            .filter { (_, rows) -> rows.isNotEmpty() }

    /** This row with the keys that press its shortcut ([helpGroups]), or null if none do. */
    private fun ShortcutHelp.asWorkingIn(inTerminal: Boolean, inDevTools: Boolean): ShortcutHelp? {
        val ctrlShift = if (inTerminal && ctrl && !shift && !alt) copy(shift = true) else null
        return listOfNotNull(this, ctrlShift).firstOrNull { help ->
            resolve(help.keyCode, help.ctrl, help.shift, help.alt, inTerminal = inTerminal, inDevTools = inDevTools) == shortcut
        }
    }

    /**
     * Whether a press of [keyCode] closes the find bar: a plain Esc while the bar is open
     * ([findBarOpen]), wherever the focus is (the bar itself, or the page after a search),
     * except in a terminal, whose programs use Esc. Read before the keyboard app, which may keep
     * a hardware Esc for itself or turn it into Back.
     *
     * A Back key, even a laptop keyboard's Esc sent as Back, is never taken here: predictive back
     * is on, and Android takes a Back key before the window sees it. Android 13 to 15 and 17 never
     * pass its press on, so the Back handlers in RemBrowseScreen act on it alone (the on-screen
     * keyboard first, when it is up, then the find bar's). Android 16 passes the press on but
     * still gives the release to the newest Back handler, so taking the press here as well would
     * do two things for one key: close the find bar, then go back in the page or leave the app
     * when no handler is left.
     */
    fun escapeClosesFindBar(
        keyCode: Int,
        findBarOpen: Boolean,
        noModifiers: Boolean,
        repeatCount: Int = 0,
        inTerminal: Boolean = false,
        /**
         * Something in front uses Esc itself: the address bar or the tab search being typed in
         * (Esc abandons the edit), the tab switcher, or a page in fullscreen (Esc leaves it).
         */
        escapeTakenInFront: Boolean = false
    ): Boolean =
        keyCode == KeyEvent.KEYCODE_ESCAPE && findBarOpen && noModifiers && repeatCount == 0 &&
            !inTerminal && !escapeTakenInFront

    /**
     * Whether a press of [keyCode] closes the expanded tab rail open over the page
     * ([railOverlayOpen]): a plain Esc, wherever the focus is (the page, a terminal, the rail),
     * since the rail is in front of all of them. Read before the keyboard app and before the find
     * bar's Esc, the rail being in front of the find bar too. A Back key is left to the rail's
     * Back handler, as for the find bar ([escapeClosesFindBar]).
     */
    fun escapeClosesTabRail(
        keyCode: Int,
        railOverlayOpen: Boolean,
        noModifiers: Boolean,
        repeatCount: Int = 0
    ): Boolean = keyCode == KeyEvent.KEYCODE_ESCAPE && railOverlayOpen && noModifiers && repeatCount == 0

    /**
     * Whether [shortcut] first closes the expanded tab rail open over the page. Every shortcut
     * that moves the keyboard or opens something in the page's place does (a new tab or terminal,
     * the address bar, find, Go to address, the palette, Settings, another tab, a layout), so it
     * lands where it would with the rail closed: left open, the rail would keep the keyboard
     * while a new tab or the find bar opened under the dimmed page. Closing the tab and
     * bookmarking the page change what the rail itself shows, a screenshot takes the window
     * as it is, and zooming moves nothing, so those leave it open, as closing a tab from the rail
     * does.
     */
    fun closesTabRail(shortcut: BrowserShortcut): Boolean = when (shortcut) {
        BrowserShortcut.CLOSE_TAB, BrowserShortcut.TOGGLE_BOOKMARK, BrowserShortcut.SCREENSHOT,
        BrowserShortcut.ZOOM_IN, BrowserShortcut.ZOOM_OUT, BrowserShortcut.ZOOM_RESET -> false
        else -> true
    }

    /**
     * Whether [shortcut] puts the keyboard somewhere itself: a new tab's address bar, the address
     * bar, find, the palette, Go to address, a new terminal, the print screen, the screenshot
     * overlay. The tab rail it closes ([closesTabRail]) then leaves the focus to it, rather than
     * giving it back to where it was before the rail opened, as it does for the rest (another
     * tab, Back, Reload, a layout...). The developer tools' aren't among them: they place it where
     * there is a page for them, and take it from the rail themselves then (DevToolsCommands).
     */
    fun placesFocus(shortcut: BrowserShortcut): Boolean = when (shortcut) {
        BrowserShortcut.NEW_TAB, BrowserShortcut.NEW_PRIVATE_TAB, BrowserShortcut.NEW_TERMINAL, BrowserShortcut.FOCUS_ADDRESS_BAR,
        BrowserShortcut.COMMAND_PALETTE, BrowserShortcut.GO_TO_ADDRESS, BrowserShortcut.FIND_IN_PAGE,
        BrowserShortcut.FIND_NEXT, BrowserShortcut.FIND_PREVIOUS, BrowserShortcut.PRINT,
        BrowserShortcut.SCREENSHOT -> true
        else -> false
    }

    /**
     * What the browser keeps for itself while the page's developer tools have the keyboard: tabs,
     * the address bar, the palette, Settings, and what is about the page beside them. Every other
     * key is theirs, as Ctrl+F, Ctrl+P, Ctrl+S and the zoom keys are.
     */
    private val KEPT_IN_DEV_TOOLS = setOf(
        BrowserShortcut.NEW_TAB, BrowserShortcut.NEW_PRIVATE_TAB, BrowserShortcut.NEW_TERMINAL, BrowserShortcut.CLOSE_TAB,
        BrowserShortcut.REOPEN_CLOSED_TAB, BrowserShortcut.NEXT_TAB, BrowserShortcut.PREVIOUS_TAB,
        BrowserShortcut.FOCUS_ADDRESS_BAR, BrowserShortcut.COMMAND_PALETTE, BrowserShortcut.OPEN_SETTINGS,
        BrowserShortcut.RELOAD, BrowserShortcut.SCREENSHOT, BrowserShortcut.DEV_TOOLS, BrowserShortcut.PICK_ELEMENT,
        BrowserShortcut.PAGE_CONSOLE
    )

    fun resolve(
        keyCode: Int,
        ctrl: Boolean,
        shift: Boolean = false,
        alt: Boolean = false,
        meta: Boolean = false,
        repeatCount: Int = 0,
        inTerminal: Boolean = false,
        /** The page's developer tools have the keyboard: see [KEPT_IN_DEV_TOOLS]. */
        inDevTools: Boolean = false
    ): BrowserShortcut? =
        resolveInPage(keyCode, ctrl, shift, alt, meta, repeatCount, inTerminal)
            // A mouse's Forward button is about the page, wherever the keyboard is
            ?.takeIf { !inDevTools || it in KEPT_IN_DEV_TOOLS || keyCode == KeyEvent.KEYCODE_FORWARD }

    private fun resolveInPage(
        keyCode: Int,
        ctrl: Boolean,
        shift: Boolean = false,
        alt: Boolean = false,
        meta: Boolean = false,
        repeatCount: Int = 0,
        /**
         * A terminal has the keyboard. Its shell owns Ctrl+R, Ctrl+L, Ctrl+D, Ctrl+C and the rest,
         * Alt combinations and the function keys. The browser keeps Ctrl+Tab, and Ctrl+T and
         * Ctrl+W (a new tab, close the tab) as everywhere else, the owner's choice: the shell
         * loses swapping two letters and deleting a word with them (Alt+Backspace still deletes
         * a word). The other letter shortcuts move to Ctrl+Shift (Ctrl+Shift+N and Ctrl+Shift+W
         * too), as terminal apps do. Ctrl+Shift+T opens another terminal, here as everywhere
         * else, and Ctrl+Alt+S takes a screenshot. Copy and paste stay with the terminal itself
         * (TerminalScreenView): Ctrl+C copies a selection (with none it is the shell's), Ctrl+V
         * pastes unless Settings give it to the program, and Ctrl+Shift+C and V always do.
         */
        inTerminal: Boolean = false
    ): BrowserShortcut? {
        // A held key must not open a tab (or close one) per auto-repeat tick.
        if (repeatCount > 0 || meta) return null
        // A mouse's Forward button arrives as this key (its Back button as the system's Back)
        if (keyCode == KeyEvent.KEYCODE_FORWARD && !ctrl && !shift && !alt) return BrowserShortcut.FORWARD
        // The same keys everywhere, a terminal included: a shell has no use for Ctrl+Alt+S
        if (isScreenshot(keyCode, ctrl, shift, alt)) return BrowserShortcut.SCREENSHOT
        if (ctrl && !alt) zoomKey(keyCode, shift)?.let { return it }
        if (inTerminal) return resolveInTerminal(keyCode, ctrl, shift, alt)

        if (!ctrl && !alt && !shift && keyCode == KeyEvent.KEYCODE_F5) {
            return BrowserShortcut.RELOAD
        }

        if (!ctrl && !alt && !shift && keyCode == KeyEvent.KEYCODE_F12) return BrowserShortcut.DEV_TOOLS
        if (!ctrl && !alt && !shift && keyCode == KeyEvent.KEYCODE_F9) return BrowserShortcut.READER_VIEW
        if (ctrl && alt && !shift && keyCode == KeyEvent.KEYCODE_R) return BrowserShortcut.READER_VIEW

        if (!ctrl && !alt && keyCode == KeyEvent.KEYCODE_F3) {
            return if (shift) BrowserShortcut.FIND_PREVIOUS else BrowserShortcut.FIND_NEXT
        }

        if (alt && !ctrl && !shift) {
            return when (keyCode) {
                KeyEvent.KEYCODE_DPAD_LEFT -> BrowserShortcut.BACK
                KeyEvent.KEYCODE_DPAD_RIGHT -> BrowserShortcut.FORWARD
                KeyEvent.KEYCODE_MOVE_HOME -> BrowserShortcut.HOME
                KeyEvent.KEYCODE_D -> BrowserShortcut.FOCUS_ADDRESS_BAR
                else -> null
            }
        }

        if (alt && shift && !ctrl) return if (keyCode == KeyEvent.KEYCODE_T) BrowserShortcut.REOPEN_CLOSED_TAB else null

        if (!ctrl || alt) return null

        if (keyCode == KeyEvent.KEYCODE_TAB) {
            return if (shift) BrowserShortcut.PREVIOUS_TAB else BrowserShortcut.NEXT_TAB
        }
        // Ctrl+G is Go to address; finding the next and previous match stays on F3, Shift+F3 and
        // Enter in the find bar. Ctrl+Shift+G is left to the page.
        if (keyCode == KeyEvent.KEYCODE_G) {
            return if (shift) null else BrowserShortcut.GO_TO_ADDRESS
        }
        // A new terminal, as in terminal apps: the same keys inside a terminal and out
        if (keyCode == KeyEvent.KEYCODE_T && shift) return BrowserShortcut.NEW_TERMINAL
        if (keyCode == KeyEvent.KEYCODE_N && shift) return BrowserShortcut.NEW_PRIVATE_TAB
        if (keyCode == KeyEvent.KEYCODE_I && shift) return BrowserShortcut.DEV_TOOLS
        if (keyCode == KeyEvent.KEYCODE_C && shift) return BrowserShortcut.PICK_ELEMENT
        if (keyCode == KeyEvent.KEYCODE_J && shift) return BrowserShortcut.PAGE_CONSOLE
        // Other Ctrl+Shift+<key> combinations belong to the page or the system, not to us.
        if (shift) return null

        return when (keyCode) {
            KeyEvent.KEYCODE_T -> BrowserShortcut.NEW_TAB
            KeyEvent.KEYCODE_W -> BrowserShortcut.CLOSE_TAB
            KeyEvent.KEYCODE_L -> BrowserShortcut.FOCUS_ADDRESS_BAR
            KeyEvent.KEYCODE_R -> BrowserShortcut.RELOAD
            KeyEvent.KEYCODE_D -> BrowserShortcut.TOGGLE_BOOKMARK
            KeyEvent.KEYCODE_K -> BrowserShortcut.COMMAND_PALETTE
            KeyEvent.KEYCODE_COMMA -> BrowserShortcut.OPEN_SETTINGS
            KeyEvent.KEYCODE_J -> BrowserShortcut.OPEN_DOWNLOADS
            KeyEvent.KEYCODE_H -> BrowserShortcut.OPEN_HISTORY
            KeyEvent.KEYCODE_F -> BrowserShortcut.FIND_IN_PAGE
            KeyEvent.KEYCODE_P -> BrowserShortcut.PRINT
            KeyEvent.KEYCODE_BACKSLASH -> BrowserShortcut.TOGGLE_SPLIT_VIEW
            KeyEvent.KEYCODE_1 -> BrowserShortcut.LAYOUT_SINGLE
            KeyEvent.KEYCODE_2 -> BrowserShortcut.LAYOUT_SIDE_BY_SIDE
            KeyEvent.KEYCODE_3 -> BrowserShortcut.LAYOUT_STACKED
            KeyEvent.KEYCODE_4 -> BrowserShortcut.LAYOUT_GRID
            KeyEvent.KEYCODE_5 -> BrowserShortcut.LAYOUT_ONE_AND_TWO
            else -> null
        }
    }

    /**
     * The zoom keys, the same everywhere: a terminal's text has a size too. Plus is Shift with =
     * on many keyboards, so either will do. Minus and 0 only without Shift: a shell undoes with
     * Ctrl+Shift+Minus (Ctrl+_).
     */
    private fun zoomKey(keyCode: Int, shift: Boolean): BrowserShortcut? = when (keyCode) {
        KeyEvent.KEYCODE_EQUALS, KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_NUMPAD_ADD -> BrowserShortcut.ZOOM_IN
        KeyEvent.KEYCODE_MINUS, KeyEvent.KEYCODE_NUMPAD_SUBTRACT -> BrowserShortcut.ZOOM_OUT.takeUnless { shift }
        KeyEvent.KEYCODE_0, KeyEvent.KEYCODE_NUMPAD_0 -> BrowserShortcut.ZOOM_RESET.takeUnless { shift }
        else -> null
    }

    private fun isScreenshot(keyCode: Int, ctrl: Boolean, shift: Boolean, alt: Boolean): Boolean =
        keyCode == KeyEvent.KEYCODE_S && ctrl && alt && !shift

    /**
     * What a key press does while the screenshot overlay is up (see [ScreenCaptureKey]). Read
     * before the keyboard app, like the shortcuts. [isSystemKey] is `KeyEvent.isSystem`; a Back
     * key, a system key, passes on to the overlay's Back handler, which cancels it, as for the
     * find bar ([escapeClosesFindBar]). P takes the whole page only pressed alone
     * ([noModifiers]): Ctrl+P and the rest are kept from the page like any other key.
     *
     * The release ([isRelease]) of a modifier key (Shift, Ctrl, Alt, Meta, Fn, Sym, Num) is
     * [ScreenCaptureKey.RELEASE_TO_PAGE]. Its press usually went to the page before the overlay
     * came up, as Ctrl and Alt of Ctrl+Alt+S do, and a page that never sees the release keeps the
     * key held: its Ctrl+V then arrives as Ctrl+Alt+V and does nothing. A release types nothing,
     * so the page still gets no typing while the overlay is up.
     */
    fun screenCaptureKey(
        keyCode: Int,
        isSystemKey: Boolean,
        noModifiers: Boolean = true,
        isRelease: Boolean = false
    ): ScreenCaptureKey = when {
        isRelease && keyCode in MODIFIER_KEYS -> ScreenCaptureKey.RELEASE_TO_PAGE
        keyCode == KeyEvent.KEYCODE_ESCAPE -> ScreenCaptureKey.CANCEL
        keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER -> ScreenCaptureKey.CAPTURE_FOCUSED
        keyCode == KeyEvent.KEYCODE_P && noModifiers -> ScreenCaptureKey.CAPTURE_WHOLE_PAGE
        isSystemKey -> ScreenCaptureKey.PASS
        else -> ScreenCaptureKey.SWALLOW
    }

    /**
     * The keys `KeyEvent.isModifierKey` names, listed here so plain unit tests, where Android's
     * own methods return nothing, read them too.
     */
    private val MODIFIER_KEYS = setOf(
        KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.KEYCODE_SHIFT_RIGHT,
        KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.KEYCODE_ALT_RIGHT,
        KeyEvent.KEYCODE_CTRL_LEFT, KeyEvent.KEYCODE_CTRL_RIGHT,
        KeyEvent.KEYCODE_META_LEFT, KeyEvent.KEYCODE_META_RIGHT,
        KeyEvent.KEYCODE_SYM, KeyEvent.KEYCODE_NUM, KeyEvent.KEYCODE_FUNCTION
    )

    private fun resolveInTerminal(keyCode: Int, ctrl: Boolean, shift: Boolean, alt: Boolean): BrowserShortcut? {
        if (!ctrl || alt) return null
        if (keyCode == KeyEvent.KEYCODE_TAB) return if (shift) BrowserShortcut.PREVIOUS_TAB else BrowserShortcut.NEXT_TAB
        // Opening and closing tabs take the same keys as everywhere else
        if (!shift) {
            return when (keyCode) {
                KeyEvent.KEYCODE_T -> BrowserShortcut.NEW_TAB
                KeyEvent.KEYCODE_W -> BrowserShortcut.CLOSE_TAB
                else -> null
            }
        }
        return when (keyCode) {
            KeyEvent.KEYCODE_T -> BrowserShortcut.NEW_TERMINAL
            KeyEvent.KEYCODE_N -> BrowserShortcut.NEW_TAB
            KeyEvent.KEYCODE_W -> BrowserShortcut.CLOSE_TAB
            KeyEvent.KEYCODE_L -> BrowserShortcut.FOCUS_ADDRESS_BAR
            KeyEvent.KEYCODE_K -> BrowserShortcut.COMMAND_PALETTE
            KeyEvent.KEYCODE_G -> BrowserShortcut.GO_TO_ADDRESS
            KeyEvent.KEYCODE_COMMA -> BrowserShortcut.OPEN_SETTINGS
            KeyEvent.KEYCODE_BACKSLASH -> BrowserShortcut.TOGGLE_SPLIT_VIEW
            else -> null
        }
    }
}
