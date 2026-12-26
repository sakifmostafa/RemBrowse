package com.rembrowser.rembrowse

import android.annotation.SuppressLint
import android.content.Context
import android.view.KeyEvent
import android.view.View
import android.view.ViewGroup
import android.widget.FrameLayout
import com.rembrowser.rembrowse.engine.PaneGeckoView
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.model.SettingsSection
import com.rembrowser.rembrowse.model.WebPanels
import com.rembrowser.rembrowse.model.ZoomChange
import com.rembrowser.rembrowse.model.activePageId
import com.rembrowser.rembrowse.terminal.TerminalScreenView
import com.rembrowser.rembrowse.ui.BrowserChromeState
import com.rembrowser.rembrowse.ui.DevToolsCommands
import com.rembrowser.rembrowse.ui.Shortcuts
import com.rembrowser.rembrowse.ui.WebPanelControls
import com.rembrowser.rembrowse.util.BrowserShortcut
import com.rembrowser.rembrowse.util.KeyboardShortcuts
import com.rembrowser.rembrowse.util.PageKeyTarget
import com.rembrowser.rembrowse.util.PhysicalKeyRouter
import com.rembrowser.rembrowse.util.PhysicalTyping
import com.rembrowser.rembrowse.util.ScreenCaptureKey
import com.rembrowser.rembrowse.util.TakenKeys
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import com.rembrowser.rembrowse.viewmodel.PasswordsViewModel
import java.lang.ref.WeakReference
import java.util.WeakHashMap

/**
 * The window's hardware keys, before the focused view has them: the browser's shortcuts, Esc for
 * the tab rail (a drag from it, or the rail over the page) and for the find bar, the screenshot
 * overlay's keys, those that choose a saved password, and Enter for a focused page. MainActivity
 * hands it every key twice: before the keyboard app (input method) sees it ([beforeIme], from the
 * window's root layout) and from its own dispatchKeyEvent ([dispatch]), with the view that has the
 * focus: [windowContent] and [dispatchKeyEvent] are those two hooks. Kept apart from the activity,
 * which needs the engine, so tests drive the same keys through the screen they compose.
 */
internal class BrowserKeys(
    private val browser: BrowserViewModel,
    private val chrome: BrowserChromeState,
    /** The zoom keys in a terminal tab, whose text they resize. */
    private val onZoomTerminal: (ZoomChange) -> Unit = {},
    /** The saved passwords suggested for the page; null leaves their keys out. */
    private val passwords: PasswordsViewModel? = null,
    /** The page's developer tools; null leaves their keys without effect. */
    private val devTools: DevToolsCommands? = null,
    /** Which keys give which command. */
    private val shortcuts: Shortcuts = Shortcuts()
) {
    private val panels = WebPanelControls(browser, chrome)

    /** Whether the user is in the web panel: what is about "the page" is about its page then. */
    private val isInPanel: Boolean
        get() = browser.uiState.value.panels.isActive

    /** The pane that is about. */
    private val pane: Int
        get() = if (isInPanel) WebPanels.PANE else browser.uiState.value.activePaneIndex

    // An Enter press that submitted a text field must not also deliver its repeats and its release
    // to whatever receives focus next (the page, or a button).
    private var swallowEnterKeyUp = false

    /** The rest of the Enter being pressed is nobody's: a text field, or a popup gone by now, has taken it. */
    private var isEnterTaken: Boolean
        get() = swallowEnterKeyUp || chrome.swallowNextEnterUp
        set(value) {
            swallowEnterKeyUp = value
            chrome.swallowNextEnterUp = value
        }

    /**
     * Presses taken by a shortcut, by the screenshot overlay or by a popup that closed on them: their
     * repeats and their release are taken too, and nothing after them (see [TakenKeys]).
     */
    private val takenKeys = chrome.takenKeys

    /** The key (Esc, or a keyboard's Back) that closed the find bar; its release is ours too. */
    private var escapeTakenForFindBar = KeyEvent.KEYCODE_UNKNOWN

    /** A physical keyboard's Enter, sent to the focused web page before the keyboard app sees it. */
    private val keyRouter = PhysicalKeyRouter()

    /**
     * The web page ([PageKeyTarget.pageIdentity]) that had the keyboard when Ctrl+Alt+S put the
     * screenshot overlay up: it saw Ctrl and Alt go down, so it is owed their release (see
     * [interceptKeyForScreenCapture]). Empty for a terminal, the start page or anything else that
     * isn't a web page, and for an overlay put up another way, from a menu or the command palette
     * ([pageUnderScreenCaptureStart] is then not the overlay's
     * [com.rembrowser.rembrowse.ui.components.ScreenCaptureState.starts]).
     */
    private var pageUnderScreenCapture = WeakReference<Any>(null)
    private var pageUnderScreenCaptureStart = -1

    /**
     * Releases of modifier keys let go while the overlay was up, for each page owed them, until
     * it next has the keyboard (see [sendReleasesOwedToPage]). Kept per page, so a second
     * screenshot over another pane doesn't lose the first page's. A page that has gone is dropped.
     */
    private val releasesOwed = WeakHashMap<Any, MutableList<KeyEvent>>()

    /**
     * The window's content: [content] in a layout that offers every key to [beforeIme], with the
     * view [focus] gives, before the keyboard app sees it (see [ShortcutKeysLayout]).
     */
    fun windowContent(content: View, focus: () -> View?): ViewGroup =
        ShortcutKeysLayout(content.context) { beforeIme(it, focus()) }.apply { addView(content) }

    /**
     * The activity's dispatchKeyEvent: [dispatch] first, with the view that has the [focus], and
     * what it leaves to [toViews], the activity's own dispatch to the focused view.
     */
    fun dispatchKeyEvent(event: KeyEvent, focus: View?, toViews: (KeyEvent) -> Boolean): Boolean =
        dispatch(event, focus) || toViews(event)

    /** A terminal has the keyboard: the shortcuts, Esc and the shortcut sheet all ask this. */
    fun terminalHasKeyboard(focus: View?): Boolean = focus is TerminalScreenView

    /** The page's developer tools have it, which have most keys for themselves ([KeyboardShortcuts.resolve]). */
    fun devToolsHaveKeyboard(focus: View?): Boolean = (focus as? PaneGeckoView)?.takesCode == true

    /**
     * The activity's dispatchKeyEvent, before the views get [event]: true when it was taken here.
     * Shortcuts are read here, before the focused view, so they also work while a web page has
     * focus.
     */
    fun dispatch(event: KeyEvent, focus: View?): Boolean {
        forgetMissedEnterRelease(event)
        sendReleasesOwedToPage(focus)
        if (takenKeys.takesFollowUp(event.action, event.keyCode, event.repeatCount)) return true
        if (interceptKeyForScreenCapture(event)) return true
        if (event.keyCode == KeyEvent.KEYCODE_ENTER || event.keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER) {
            if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) {
                swallowEnterKeyUp = browser.uiState.value.isAddressBarFocused || chrome.isTabSearchFocused
            } else if (isEnterTaken) {
                if (event.action == KeyEvent.ACTION_UP) isEnterTaken = false
                return true
            }
        }
        if (interceptEscapeForTabDrag(event)) return true
        if (interceptEscapeForTabRail(event)) return true
        if (interceptEscapeForPicking(event)) return true
        if (interceptKeyForSuggestions(event, focus)) return true
        if (interceptEscapeForFindBar(event, focus)) return true
        if (event.action == KeyEvent.ACTION_DOWN) {
            val shortcut = resolveShortcut(event, focus)
            if (shortcut != null) {
                takeShortcut(shortcut, event, focus)
                return true
            }
        }
        return false
    }

    /**
     * Shortcuts, read before the keyboard app (input method). With a text box focused, keys reach
     * the keyboard app first, and one that handles physical keys may type them itself, or pass
     * them back through the text box's input connection, which for a web page's text box goes
     * straight to the page (GeckoView's `GeckoInputConnection.sendKeyEvent`): either way the
     * activity never saw Ctrl+T. [dispatch] still reads them for windows without this layout.
     */
    fun beforeIme(event: KeyEvent, focus: View?): Boolean {
        forgetMissedEnterRelease(event)
        sendReleasesOwedToPage(focus)
        // The repeats and release of a shortcut's key, or of a key the screenshot overlay took
        if (takenKeys.takesFollowUp(event.action, event.keyCode, event.repeatCount)) return true
        if (interceptKeyForScreenCapture(event)) return true
        if (interceptEscapeForTabDrag(event)) return true
        if (interceptEscapeForTabRail(event)) return true
        if (interceptEscapeForPicking(event)) return true
        if (interceptKeyForSuggestions(event, focus)) return true
        if (interceptEscapeForFindBar(event, focus)) return true
        if (interceptTypingBeforeIme(event, focus)) return true
        if (event.action != KeyEvent.ACTION_DOWN) return false
        val shortcut = resolveShortcut(event, focus) ?: return false
        takeShortcut(shortcut, event, focus)
        return true
    }

    /**
     * Esc ends the drag of a tab or a group from the rail and leaves everything where it was:
     * letting go does nothing then. With the rail open over the page, the next Esc closes that.
     */
    private fun interceptEscapeForTabDrag(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_ESCAPE || event.action != KeyEvent.ACTION_DOWN) return false
        if (chrome.tabDrag.dragged == null || !event.hasNoModifiers()) return false
        takenKeys.take(event.keyCode)
        chrome.tabDrag.cancel()
        return true
    }

    /**
     * Esc closes the expanded tab rail open over the page (see
     * [KeyboardShortcuts.escapeClosesTabRail]), wherever the focus is: a page or a terminal under
     * it never sees the key. Its release and repeats are taken too ([takenKeys]). The keyboard
     * goes back to where it was before the rail opened ([BrowserChromeState.closeTabRailOverlay]).
     */
    private fun interceptEscapeForTabRail(event: KeyEvent): Boolean {
        if (event.action != KeyEvent.ACTION_DOWN || !chrome.tabRailOverlayOpen) return false
        val closes = KeyboardShortcuts.escapeClosesTabRail(
            keyCode = event.keyCode,
            railOverlayOpen = true,
            noModifiers = event.hasNoModifiers(),
            repeatCount = event.repeatCount
        )
        if (!closes) return false
        takenKeys.take(event.keyCode)
        chrome.closeTabRailOverlay()
        return true
    }

    /** Esc ends choosing something in a page for its developer tools, whatever has the focus. */
    private fun interceptEscapeForPicking(event: KeyEvent): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_ESCAPE || event.action != KeyEvent.ACTION_DOWN) return false
        if (!event.hasNoModifiers() || devTools?.stopPicking() != true) return false
        takenKeys.take(event.keyCode)
        return true
    }

    /**
     * While the page has the keyboard and saved passwords are suggested for its field, the arrows go
     * up and down them, Enter chooses the one marked, and Esc puts them away. The focus stays in the
     * field, so that anything else can be typed over them. A key held down since before is the page's:
     * nobody is to be led into choosing a password by holding Enter, or by pressing it many times.
     */
    private fun interceptKeyForSuggestions(event: KeyEvent, focus: View?): Boolean {
        if (passwords == null || event.action != KeyEvent.ACTION_DOWN || event.keyCode !in SUGGESTION_KEYS) return false
        if (focus !is PageKeyTarget || devToolsHaveKeyboard(focus) || !event.hasNoModifiers()) return false
        val suggestedIn = passwords.uiState.value.suggestions?.field?.tabId
        if (suggestedIn != browser.uiState.value.activePageId) return false
        // A held key has to ask, too: it keeps the wait from ending
        if (!passwords.takesKey() || event.repeatCount > 0) return false
        when (event.keyCode) {
            KeyEvent.KEYCODE_DPAD_DOWN -> passwords.mark(1)
            KeyEvent.KEYCODE_DPAD_UP -> passwords.mark(-1)
            // With none marked it sends the form, as ever
            KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> if (!passwords.chooseMarked()) return false
            KeyEvent.KEYCODE_ESCAPE -> passwords.closeSuggestions()
        }
        takenKeys.take(event.keyCode)
        return true
    }

    /**
     * Esc closes the find bar (see [KeyboardShortcuts.escapeClosesFindBar]) and puts the focus
     * back on the page. Taken before the keyboard app: with a physical keyboard, Gboard and
     * Android may keep Esc or turn it into Back, and the bar's own text box never saw it.
     */
    private fun interceptEscapeForFindBar(event: KeyEvent, focus: View?): Boolean {
        if (event.keyCode != KeyEvent.KEYCODE_ESCAPE) return false
        if (event.keyCode == escapeTakenForFindBar) {
            // Its release, or auto-repeat while it is held. A fresh press (the release was
            // missed) is looked at anew below.
            if (event.action == KeyEvent.ACTION_UP) {
                escapeTakenForFindBar = KeyEvent.KEYCODE_UNKNOWN
                return true
            }
            if (event.repeatCount > 0) return true
            escapeTakenForFindBar = KeyEvent.KEYCODE_UNKNOWN
        }
        if (event.action != KeyEvent.ACTION_DOWN) return false
        val browserState = browser.uiState.value
        val closes = KeyboardShortcuts.escapeClosesFindBar(
            keyCode = event.keyCode,
            findBarOpen = browser.findInPage.value != null,
            noModifiers = event.hasNoModifiers(),
            repeatCount = event.repeatCount,
            inTerminal = terminalHasKeyboard(focus) || devToolsHaveKeyboard(focus),
            escapeTakenInFront = browserState.isAddressBarFocused || chrome.isTabSearchFocused ||
                chrome.showTabSwitcher || browserState.fullscreenTabId != null
        )
        if (!closes) return false
        escapeTakenForFindBar = event.keyCode
        browser.closeFindInPage()
        chrome.focusPage()
        return true
    }

    /**
     * While the screenshot overlay is up, Esc cancels it, Enter takes the focused pane and P its
     * whole page, and no other key press reaches the page or terminal underneath (see
     * [KeyboardShortcuts.screenCaptureKey]).
     * Read before the keyboard app, which may keep Esc for itself or turn it into Back. A press
     * taken here is followed by its release (see [takenKeys]), even after the overlay has gone.
     * Releases of other keys held down from before go on to the overlay, which keeps them from the
     * page. The release of a modifier held from before (Ctrl and Alt of Ctrl+Alt+S) is taken here
     * and kept for the page that had the keyboard when Ctrl+Alt+S was pressed (see
     * [sendReleasesOwedToPage]). The overlay has the focus, so the release would not reach the
     * page, and the page would keep Alt held: Ctrl+V would then arrive as Ctrl+Alt+V and do
     * nothing. Without such a page (a terminal, the start page, or the overlay opened from a
     * menu) the release goes on to the overlay as before.
     */
    private fun interceptKeyForScreenCapture(event: KeyEvent): Boolean {
        val capture = chrome.screenCapture
        if (!capture.isSelecting) return false
        if (event.action == KeyEvent.ACTION_UP) {
            val action = KeyboardShortcuts.screenCaptureKey(
                keyCode = event.keyCode,
                isSystemKey = event.isSystem,
                noModifiers = event.hasNoModifiers(),
                isRelease = true
            )
            if (action != ScreenCaptureKey.RELEASE_TO_PAGE) return false
            if (pageUnderScreenCaptureStart != capture.starts) return false
            val page = pageUnderScreenCapture.get() ?: return false
            // Input events are recycled once handled
            releasesOwed.getOrPut(page) { mutableListOf() } += KeyEvent(event)
            return true
        }
        if (event.action != KeyEvent.ACTION_DOWN) return false
        val action = KeyboardShortcuts.screenCaptureKey(
            keyCode = event.keyCode,
            isSystemKey = event.isSystem,
            noModifiers = event.hasNoModifiers()
        )
        if (action == ScreenCaptureKey.PASS) return false
        // A key held from before the overlay keeps repeating: kept from the page, but not taken,
        // so its release still reaches the page that saw it go down
        if (event.repeatCount > 0) return true
        takenKeys.take(event.keyCode)
        when (action) {
            // The screen gives the keyboard back to whatever had it
            ScreenCaptureKey.CANCEL -> capture.cancel()
            // The overlay knows where the panes are, so it does the taking
            ScreenCaptureKey.CAPTURE_FOCUSED -> capture.requestFocusedCapture()
            ScreenCaptureKey.CAPTURE_WHOLE_PAGE -> capture.requestWholePageCapture()
            else -> Unit
        }
        return true
    }

    /**
     * Sends the releases [releasesOwed] to the focused page, through its own key path
     * ([PageKeyTarget.sendKeyPastKeyboardApp]), when it has the keyboard again: before the first
     * key it gets, so that key arrives with Alt let go. The page is known by its session, so a
     * tab shown in a new view (after switching tabs and back) still gets them. Sent while the
     * overlay is up, they would be lost: a page without the focus has its text input switched
     * off, and the engine then neither notes the release nor hands it to the page.
     */
    private fun sendReleasesOwedToPage(focus: View?) {
        if (releasesOwed.isEmpty()) return
        val page = focus as? PageKeyTarget ?: return
        val owed = page.pageIdentity?.let(releasesOwed::remove) ?: return
        owed.forEach(page::sendKeyPastKeyboardApp)
    }

    /**
     * A popup that ran its row on Enter ([BrowserChromeState.swallowNextEnterUp]) waits for that
     * press's release here, and so does the address bar. When the row opened a dialog, the release
     * went to the dialog instead; a fresh press of Enter in this window shows it is not coming, so
     * it is forgotten and the rest of this press reaches the page.
     */
    private fun forgetMissedEnterRelease(event: KeyEvent) {
        if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0 && PhysicalTyping.isEnter(event.keyCode)) {
            isEnterTaken = false
        }
    }

    /**
     * A physical keyboard's Enter goes to the focused web page as the key itself, before the keyboard
     * app can turn it into a typed line break (see [PhysicalKeyRouter] and [PhysicalTyping]). So does
     * what is typed for a text box that hears nothing from the keyboard app.
     * The rest of an Enter that submitted the address bar or a popup is swallowed, as in
     * [dispatch]: focus has moved to the page by then, and it must not see half a key press.
     */
    private fun interceptTypingBeforeIme(event: KeyEvent, focus: View?): Boolean {
        if (event.repeatCount > 0 && PhysicalTyping.isEnter(event.keyCode) && isEnterTaken) return true
        // No standard shortcut has Enter, but it can be chosen (Ctrl+Enter), and then isn't the page's
        if (event.action == KeyEvent.ACTION_DOWN && PhysicalTyping.isEnter(event.keyCode)) {
            if (resolveShortcut(event, focus) != null) return false
        }
        return keyRouter.route(event, focus as? PaneGeckoView, isShortcut = { resolveShortcut(event, focus) != null }) {
            val swallow = isEnterTaken
            isEnterTaken = false
            swallow
        }
    }

    private fun resolveShortcut(event: KeyEvent, focus: View?): BrowserShortcut? =
        shortcuts.commandFor(event, inTerminal = terminalHasKeyboard(focus), inDevTools = devToolsHaveKeyboard(focus))

    private fun takeShortcut(shortcut: BrowserShortcut, event: KeyEvent, focus: View?) {
        takenKeys.take(event.keyCode)
        letGoOfModifiers(event, focus)
        performShortcut(shortcut, focus)
    }

    /**
     * Tells the page with the [focus] that Shift and Alt are let go, though they are still held. Its
     * text box noted that they went down, and a shortcut like Ctrl+Shift+Tab gives the keyboard to
     * something else, which then gets their release: back in the page, Enter was Shift+Enter and the
     * arrows selected, until the key was pressed once more. (Ctrl a text box doesn't note.) While they
     * are held, each key says so itself.
     */
    private fun letGoOfModifiers(event: KeyEvent, focus: View?) {
        val page = focus as? PageKeyTarget ?: return
        val without = event.metaState and (KeyEvent.META_SHIFT_MASK or KeyEvent.META_ALT_MASK).inv()
        for ((held, key) in NOTED_MODIFIERS) {
            if (event.metaState and held == 0) continue
            page.sendKeyPastKeyboardApp(
                KeyEvent(
                    event.downTime, event.eventTime, KeyEvent.ACTION_UP, key, 0, without,
                    event.deviceId, 0, event.flags, event.source
                )
            )
        }
    }

    private fun performShortcut(shortcut: BrowserShortcut, focus: View?) {
        // The rail over the page steps aside first, so the shortcut lands where it would without it;
        // the keyboard goes back where it was, unless the shortcut puts it somewhere itself
        if (KeyboardShortcuts.closesTabRail(shortcut)) {
            chrome.closeTabRailOverlay(giveFocusBack = !KeyboardShortcuts.placesFocus(shortcut))
        }
        when (shortcut) {
            BrowserShortcut.NEW_TAB -> {
                browser.openNewTab()
                chrome.focusAddressBar()
            }
            BrowserShortcut.NEW_PRIVATE_TAB -> {
                chrome.showTabSwitcher = false
                browser.openNewTab(isPrivate = true)
                chrome.focusAddressBar()
            }
            BrowserShortcut.REOPEN_CLOSED_TAB -> browser.reopenClosedTab()
            BrowserShortcut.NEW_TERMINAL -> {
                // Opens on the host picker, as More -> New terminal does
                chrome.showTabSwitcher = false
                browser.openTerminal()
            }
            BrowserShortcut.CLOSE_TAB ->
                if (isInPanel) panels.hide() else browser.uiState.value.activeTabId?.let { browser.closeTab(it) }
            BrowserShortcut.FOCUS_ADDRESS_BAR -> chrome.focusAddressBar()
            BrowserShortcut.RELOAD -> browser.reloadOrStop(pane)
            BrowserShortcut.BACK -> browser.goBack(pane)
            BrowserShortcut.FORWARD -> browser.goForward(pane)
            BrowserShortcut.HOME -> {
                chrome.showTabSwitcher = false
                val wasElsewhere = browser.uiState.value.isAddressBarFocused || isInPanel
                browser.webPanels.giveWay()
                browser.goHome()
                // The typed text is dropped; the keyboard goes to the page
                if (wasElsewhere) chrome.focusContent()
            }
            BrowserShortcut.NEXT_TAB -> browser.selectAdjacentTab(1)
            BrowserShortcut.PREVIOUS_TAB -> browser.selectAdjacentTab(-1)
            BrowserShortcut.TOGGLE_BOOKMARK -> browser.toggleBookmarkForActiveTab()
            BrowserShortcut.COMMAND_PALETTE -> chrome.showCommandPalette = true
            BrowserShortcut.GO_TO_ADDRESS -> chrome.toggleGoToAddress()
            BrowserShortcut.OPEN_SETTINGS -> openSettings(null)
            BrowserShortcut.OPEN_DOWNLOADS -> openSettings(SettingsSection.DOWNLOADS)
            BrowserShortcut.OPEN_HISTORY -> openSettings(SettingsSection.HISTORY)
            BrowserShortcut.TOGGLE_SPLIT_VIEW -> if (browser.uiState.value.isSplit) {
                browser.setLayoutMode(LayoutMode.SINGLE_1X1)
            } else {
                browser.splitCurrentTab(currentOnLeft = true)
            }
            BrowserShortcut.LAYOUT_SINGLE -> browser.setLayoutMode(LayoutMode.SINGLE_1X1)
            BrowserShortcut.LAYOUT_SIDE_BY_SIDE -> browser.splitCurrentTab(currentOnLeft = true)
            BrowserShortcut.LAYOUT_STACKED -> browser.setLayoutMode(LayoutMode.SPLIT_2X1)
            BrowserShortcut.LAYOUT_GRID -> browser.setLayoutMode(LayoutMode.GRID_2X2)
            BrowserShortcut.LAYOUT_ONE_AND_TWO -> browser.setLayoutMode(LayoutMode.SPLIT_1_2)
            BrowserShortcut.FIND_IN_PAGE -> {
                chrome.showTabSwitcher = false
                openFindInPage()
            }
            BrowserShortcut.PRINT -> {
                chrome.showTabSwitcher = false
                browser.printPage(pane)
            }
            // Over whatever is showing, the tab switcher included
            BrowserShortcut.SCREENSHOT -> {
                if (chrome.screenCapture.start()) {
                    pageUnderScreenCapture = WeakReference((focus as? PageKeyTarget)?.pageIdentity)
                    pageUnderScreenCaptureStart = chrome.screenCapture.starts
                }
            }
            // With the bar closed, F3 opens it, as in a desktop browser
            BrowserShortcut.FIND_NEXT ->
                if (browser.findInPage.value == null) openFindInPage() else browser.findNext()
            BrowserShortcut.FIND_PREVIOUS ->
                if (browser.findInPage.value == null) openFindInPage() else browser.findPrevious()
            BrowserShortcut.ZOOM_IN -> zoom(ZoomChange.LARGER)
            BrowserShortcut.ZOOM_OUT -> zoom(ZoomChange.SMALLER)
            BrowserShortcut.ZOOM_RESET -> zoom(ZoomChange.RESET)
            BrowserShortcut.READER_VIEW -> {
                chrome.showTabSwitcher = false
                browser.toggleReader()
            }
            BrowserShortcut.DEV_TOOLS -> withDevTools { it.toggle() }
            BrowserShortcut.PICK_ELEMENT -> withDevTools { it.pickElement() }
            BrowserShortcut.PAGE_CONSOLE -> withDevTools { it.showConsole() }
            BrowserShortcut.TOGGLE_WEB_PANEL -> panels.toggleLast()
        }
    }

    private fun openFindInPage() = browser.openFindInPage(browser.uiState.value.activePageId)

    private fun withDevTools(use: (DevToolsCommands) -> Unit) {
        val tools = devTools ?: return
        if (isInPanel) browser.webPanels.explainDevTools() else use(tools)
    }

    private fun openSettings(section: SettingsSection?) {
        chrome.showTabSwitcher = false
        // An address half typed was for the tab before
        if (browser.uiState.value.isAddressBarFocused) chrome.focusContent()
        browser.openSettings(section)
    }

    private fun zoom(change: ZoomChange) {
        val state = browser.uiState.value
        if (!isInPanel && state.activeTab?.isTerminal == true) onZoomTerminal(change) else browser.zoomPage(change, state.activePageId)
    }
}

/** The modifiers a page's text box remembers from their press to their release. */
private val NOTED_MODIFIERS = listOf(
    KeyEvent.META_SHIFT_LEFT_ON to KeyEvent.KEYCODE_SHIFT_LEFT, KeyEvent.META_SHIFT_RIGHT_ON to KeyEvent.KEYCODE_SHIFT_RIGHT,
    KeyEvent.META_ALT_LEFT_ON to KeyEvent.KEYCODE_ALT_LEFT, KeyEvent.META_ALT_RIGHT_ON to KeyEvent.KEYCODE_ALT_RIGHT
)

/** The keys that saved passwords suggested on a page can take. */
private val SUGGESTION_KEYS = setOf(
    KeyEvent.KEYCODE_DPAD_DOWN, KeyEvent.KEYCODE_DPAD_UP,
    KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_ESCAPE
)

/**
 * The root of the window's content. Before a key reaches the keyboard app (input method), Android
 * passes it down the focused views' ancestors (`dispatchKeyEventPreIme`); this layout offers it to
 * [interceptBeforeIme] first, so browser shortcuts work in any text box, a web page's included.
 */
@SuppressLint("ViewConstructor")
private class ShortcutKeysLayout(
    context: Context,
    private val interceptBeforeIme: (KeyEvent) -> Boolean
) : FrameLayout(context) {
    override fun dispatchKeyEventPreIme(event: KeyEvent): Boolean =
        interceptBeforeIme(event) || super.dispatchKeyEventPreIme(event)
}
