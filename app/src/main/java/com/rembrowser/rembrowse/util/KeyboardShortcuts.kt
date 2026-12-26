package com.rembrowser.rembrowse.util

import android.view.KeyEvent

/** A command that keys can press; which keys, [ShortcutTable] says. The keys named here are the standard ones. */
enum class BrowserShortcut(
    /** What the keys chosen for it are saved under: never to be changed, nor used again for another command. */
    val id: String
) {
    NEW_TAB("new_tab"),

    /** Ctrl+Shift+N, as in Chrome. In a terminal those keys are the shell window's "new tab". */
    NEW_PRIVATE_TAB("new_private_tab"),

    /** A new terminal tab (Ctrl+Shift+T everywhere, as in terminal apps). */
    NEW_TERMINAL("new_terminal"),
    CLOSE_TAB("close_tab"),

    /** Alt+Shift+T: Ctrl+Shift+T, which other browsers use, opens a terminal here. */
    REOPEN_CLOSED_TAB("reopen_closed_tab"),
    FOCUS_ADDRESS_BAR("focus_address_bar"),
    RELOAD("reload"),
    BACK("back"),
    FORWARD("forward"),

    /** The home page chosen in Settings (Alt+Home, as in Chrome and Firefox). */
    HOME("home"),
    NEXT_TAB("next_tab"),
    PREVIOUS_TAB("previous_tab"),
    TOGGLE_BOOKMARK("toggle_bookmark"),
    COMMAND_PALETTE("command_palette"),
    OPEN_SETTINGS("open_settings"),
    OPEN_DOWNLOADS("open_downloads"),
    OPEN_HISTORY("open_history"),
    TOGGLE_SPLIT_VIEW("toggle_split_view"),
    LAYOUT_SINGLE("layout_single"),
    LAYOUT_SIDE_BY_SIDE("layout_side_by_side"),
    LAYOUT_STACKED("layout_stacked"),
    LAYOUT_GRID("layout_grid"),

    /** One pane on the left, two stacked on the right. */
    LAYOUT_ONE_AND_TWO("layout_one_and_two"),
    FIND_IN_PAGE("find_in_page"),
    FIND_NEXT("find_next"),
    FIND_PREVIOUS("find_previous"),

    /** The Go to address popup (Ctrl+G). */
    GO_TO_ADDRESS("go_to_address"),

    /** The print dialog for the page (Ctrl+P), which can also save it as a PDF. */
    PRINT("print"),

    /** Take a screenshot of part of the window (Ctrl+Alt+S, also in a terminal). */
    SCREENSHOT("screenshot"),

    /** The page larger or smaller, or back to the usual size; in a terminal, its text. */
    ZOOM_IN("zoom_in"),
    ZOOM_OUT("zoom_out"),
    ZOOM_RESET("zoom_reset"),

    /** The article alone, or its page again (F9, or Ctrl+Alt+R as many laptops have no F keys). */
    READER_VIEW("reader_view"),

    /** The page's developer tools, open or closed (F12 and Ctrl+Shift+I, as in every other browser). */
    DEV_TOOLS("dev_tools"),

    /** Choosing an element of the page to see in them, or no more (Ctrl+Shift+C, which copies in a terminal). */
    PICK_ELEMENT("pick_element"),

    /** The page's console, in them (Ctrl+Shift+J). */
    PAGE_CONSOLE("page_console"),

    /** The web panel shown last, there or gone. It comes without keys, for the user to give it some. */
    TOGGLE_WEB_PANEL("toggle_web_panel")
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
     * What the system's Keyboard Shortcuts sheet lists of the standard keys, by group, in the More
     * menu's words: the shortcuts as they work outside a terminal.
     */
    val HELP_GROUPS: List<Pair<String, List<ShortcutHelp>>> = helpGroups(inTerminal = false)

    /**
     * What the sheet lists where the keyboard is ([ShortcutTable.helpGroups]). With a terminal
     * focused ([inTerminal]) a command has the keys that still reach the browser there (Ctrl+T,
     * Ctrl+Tab, Ctrl+Shift+T, or Ctrl+Shift+L where a page has Ctrl+L) or is left out, and with the
     * developer tools focused ([inDevTools]) those are left out whose keys are theirs. The
     * terminal's own keys are in the user guide.
     */
    fun helpGroups(
        inTerminal: Boolean,
        inDevTools: Boolean = false,
        table: ShortcutTable = ShortcutTable.STANDARD
    ): List<Pair<String, List<ShortcutHelp>>> = table.helpGroups(inTerminal, inDevTools)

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
     * overlay, a web panel that comes or goes. The tab rail it closes ([closesTabRail]) then leaves the focus to it, rather than
     * giving it back to where it was before the rail opened, as it does for the rest (another
     * tab, Back, Reload, a layout...). The developer tools' aren't among them: they place it where
     * there is a page for them, and take it from the rail themselves then (DevToolsCommands).
     */
    fun placesFocus(shortcut: BrowserShortcut): Boolean = when (shortcut) {
        BrowserShortcut.NEW_TAB, BrowserShortcut.NEW_PRIVATE_TAB, BrowserShortcut.NEW_TERMINAL, BrowserShortcut.FOCUS_ADDRESS_BAR,
        BrowserShortcut.COMMAND_PALETTE, BrowserShortcut.GO_TO_ADDRESS, BrowserShortcut.FIND_IN_PAGE,
        BrowserShortcut.FIND_NEXT, BrowserShortcut.FIND_PREVIOUS, BrowserShortcut.PRINT,
        BrowserShortcut.SCREENSHOT, BrowserShortcut.TOGGLE_WEB_PANEL -> true
        else -> false
    }

    /** The command that a key press gives, by the [table] of keys: null leaves it to whatever has the keyboard. */
    fun resolve(
        keyCode: Int,
        ctrl: Boolean,
        shift: Boolean = false,
        alt: Boolean = false,
        meta: Boolean = false,
        repeatCount: Int = 0,
        /** A terminal has the keyboard, and its shell most keys: see [SHORTCUT_GROUPS]. */
        inTerminal: Boolean = false,
        /** The page's developer tools have the keyboard, and most keys for themselves. */
        inDevTools: Boolean = false,
        /** The right Alt key writes something with this key: see [ShortcutTable.commandFor]. */
        typesCharacter: Boolean = false,
        table: ShortcutTable = ShortcutTable.STANDARD
    ): BrowserShortcut? {
        // A held key must not open a tab (or close one) per auto-repeat tick.
        if (repeatCount > 0 || meta) return null
        // A mouse's Forward button arrives as this key (its Back button as the system's Back). It is
        // about the page wherever the keyboard is, and stays what it is whatever keys were chosen.
        if (keyCode == KeyEvent.KEYCODE_FORWARD && !ctrl && !shift && !alt) return BrowserShortcut.FORWARD
        return table.commandFor(ShortcutKeys.pressed(keyCode, ctrl, alt, shift), inTerminal, inDevTools, typesCharacter)
    }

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
}
