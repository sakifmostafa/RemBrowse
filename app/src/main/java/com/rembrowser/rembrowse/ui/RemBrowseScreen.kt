package com.rembrowser.rembrowse.ui

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.res.Configuration
import android.os.SystemClock
import android.view.View
import android.view.inputmethod.InputMethodManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.PredictiveBackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.isImeVisible
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AddToHomeScreen
import androidx.compose.material.icons.automirrored.outlined.ChromeReaderMode
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.MenuOpen
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.automirrored.outlined.ViewSidebar
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FindInPage
import androidx.compose.material.icons.outlined.Height
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.ScreenshotMonitor
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Language
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Tab
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.State
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.structuralEqualityPolicy
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.input.pointer.PointerIcon
import androidx.compose.ui.input.pointer.pointerHoverIcon
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.zIndex
import androidx.compose.ui.platform.AbstractComposeView
import androidx.compose.ui.platform.AutoClearFocusBehavior
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.rembrowser.rembrowse.HomeScreenShortcuts
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.DevToolsShares
import com.rembrowser.rembrowse.model.DownloadItem
import com.rembrowser.rembrowse.model.HomeScreenPage
import com.rembrowser.rembrowse.model.HomeScreenResult
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.model.PagePrompt
import com.rembrowser.rembrowse.model.PanelPlace
import com.rembrowser.rembrowse.model.SharedContent
import com.rembrowser.rembrowse.model.PaneNode
import com.rembrowser.rembrowse.model.SettingsSection
import com.rembrowser.rembrowse.model.TerminalTarget
import com.rembrowser.rembrowse.model.TerminalUrls
import com.rembrowser.rembrowse.model.PageMenuAction
import com.rembrowser.rembrowse.model.PxRect
import com.rembrowser.rembrowse.model.BrowserUiState
import com.rembrowser.rembrowse.model.ReaderState
import com.rembrowser.rembrowse.model.ReadingListEntry
import com.rembrowser.rembrowse.model.WebPanels
import com.rembrowser.rembrowse.model.activePageId
import com.rembrowser.rembrowse.model.contentOf
import com.rembrowser.rembrowse.model.forPanes
import com.rembrowser.rembrowse.model.forTabRail
import com.rembrowser.rembrowse.model.forToolbar
import com.rembrowser.rembrowse.model.forWebPanel
import com.rembrowser.rembrowse.model.groupedTabs
import com.rembrowser.rembrowse.model.otherWorkspaceNames
import com.rembrowser.rembrowse.model.page
import com.rembrowser.rembrowse.model.pageMenuCopyText
import com.rembrowser.rembrowse.model.workspaceRows
import com.rembrowser.rembrowse.ui.components.AddWebPanelDialog
import com.rembrowser.rembrowse.ui.components.AddressBarPresses
import com.rembrowser.rembrowse.ui.components.BookmarksDialog
import com.rembrowser.rembrowse.ui.components.BoxWithConstraints
import com.rembrowser.rembrowse.ui.components.DividerGrabMargin
import com.rembrowser.rembrowse.ui.components.LocalPanesCovered
import com.rembrowser.rembrowse.ui.components.PanelEdgeDrag
import com.rembrowser.rembrowse.ui.components.RailPanelActions
import com.rembrowser.rembrowse.ui.components.WebPanelActions
import com.rembrowser.rembrowse.ui.components.WebPanelEdge
import com.rembrowser.rembrowse.ui.components.WebPanelNoticeBar
import com.rembrowser.rembrowse.ui.components.WebPanelOptions
import com.rembrowser.rembrowse.ui.components.WebPanelPane
import com.rembrowser.rembrowse.ui.components.WebPanelScrim
import com.rembrowser.rembrowse.ui.components.WebPanelsMenu
import com.rembrowser.rembrowse.ui.components.fingersTakeDivider
import com.rembrowser.rembrowse.ui.components.interfaceSizeCommands
import com.rembrowser.rembrowse.ui.components.tellsOfPresses
import com.rembrowser.rembrowse.ui.components.rememberBookmarkFiles
import com.rembrowser.rembrowse.ui.components.rememberPasswordFilePicker
import com.rembrowser.rembrowse.ui.components.BrowserTopBar
import com.rembrowser.rembrowse.ui.components.changeShortcutsCommand
import com.rembrowser.rembrowse.ui.components.CommandPalette
import com.rembrowser.rembrowse.ui.components.GoToAddressDialog
import com.rembrowser.rembrowse.ui.components.DefaultBrowserActions
import com.rembrowser.rembrowse.ui.components.DevToolsMenuEntry
import com.rembrowser.rembrowse.ui.components.DevToolsNoticeBar
import com.rembrowser.rembrowse.ui.components.PaneDevTools
import com.rembrowser.rembrowse.ui.components.DownloadNoticeBar
import com.rembrowser.rembrowse.ui.components.FindInPageActions
import com.rembrowser.rembrowse.ui.components.FindInPageOverlay
import com.rembrowser.rembrowse.ui.components.TranslateDialog
import com.rembrowser.rembrowse.ui.components.TranslationActions
import com.rembrowser.rembrowse.ui.components.TranslationNoticeBar
import com.rembrowser.rembrowse.ui.components.UpdateActions
import com.rembrowser.rembrowse.ui.components.UpdateNoticeBar
import com.rembrowser.rembrowse.ui.components.DownloadPromptDialog
import com.rembrowser.rembrowse.ui.components.DownloadsPanelActions
import com.rembrowser.rembrowse.ui.components.ExtensionInstallPromptDialog
import com.rembrowser.rembrowse.ui.components.ExtensionButtonTargets
import com.rembrowser.rembrowse.ui.components.ExtensionPopupDialog
import com.rembrowser.rembrowse.ui.components.ExtensionsPanelActions
import com.rembrowser.rembrowse.ui.components.HistoryActions
import com.rembrowser.rembrowse.ui.components.HomeScreenDialog
import com.rembrowser.rembrowse.ui.components.HomeScreenNoticeBar
import com.rembrowser.rembrowse.ui.components.PageContextMenuOverlay
import com.rembrowser.rembrowse.ui.components.PasswordNoticeBar
import com.rembrowser.rembrowse.ui.components.PasswordOfferOverlay
import com.rembrowser.rembrowse.ui.components.PasswordSettingsSection
import com.rembrowser.rembrowse.ui.components.PasswordSuggestionsOverlay
import com.rembrowser.rembrowse.ui.components.PermissionPromptOverlay
import com.rembrowser.rembrowse.ui.components.SavedPasswordDialogs
import com.rembrowser.rembrowse.ui.components.SitePermissionActions
import com.rembrowser.rembrowse.ui.components.PagePasswordActions
import com.rembrowser.rembrowse.ui.components.PagePromptDialog
import com.rembrowser.rembrowse.ui.components.PaletteCommand
import com.rembrowser.rembrowse.ui.components.PaletteHost
import com.rembrowser.rembrowse.ui.components.PrintScreen
import com.rembrowser.rembrowse.ui.components.LINKS_BESIDE_LABEL
import com.rembrowser.rembrowse.ui.components.LinksBesideIcon
import com.rembrowser.rembrowse.ui.components.PrivateTabIcon
import com.rembrowser.rembrowse.ui.components.CaptureRegionLifetime
import com.rembrowser.rembrowse.ui.components.CaptureRegionMarker
import com.rembrowser.rembrowse.ui.components.CaptureRegions
import com.rembrowser.rembrowse.ui.components.ContentFocus
import com.rembrowser.rembrowse.ui.components.FocusBeforeCapture
import com.rembrowser.rembrowse.ui.components.ScreenCaptureOverlay
import com.rembrowser.rembrowse.ui.components.ScreenCaptureState
import com.rembrowser.rembrowse.ui.components.ScreenshotNoticeBar
import com.rembrowser.rembrowse.ui.components.ReaderControlsOverlay
import com.rembrowser.rembrowse.ui.components.ReaderFailureBar
import com.rembrowser.rembrowse.ui.components.ReadingListNoticeBar
import com.rembrowser.rembrowse.ui.components.ReadingListSection
import com.rembrowser.rembrowse.ui.components.SiteDataNoticeBar
import com.rembrowser.rembrowse.ui.components.VideoNoticeBar
import com.rembrowser.rembrowse.ui.components.ScreenshotResult
import com.rembrowser.rembrowse.ui.components.rememberReduceMotion
import com.rembrowser.rembrowse.ui.components.reportCaptureRegion
import com.rembrowser.rembrowse.ui.components.sendPdfToPrinter
import com.rembrowser.rembrowse.ui.components.SettingsActions
import com.rembrowser.rembrowse.ui.components.SendToDeviceDialog
import com.rembrowser.rembrowse.ui.components.SettingsPage
import com.rembrowser.rembrowse.ui.components.SyncActions
import com.rembrowser.rembrowse.ui.components.SyncNoticeBar
import com.rembrowser.rembrowse.sync.SyncDocs
import com.rembrowser.rembrowse.sync.SyncedPage
import com.rembrowser.rembrowse.ui.components.TabDragGhost
import com.rembrowser.rembrowse.ui.components.TabGroupEdit
import com.rembrowser.rembrowse.ui.components.TabGroupEditor
import com.rembrowser.rembrowse.ui.components.TabDragState
import com.rembrowser.rembrowse.ui.components.TabRail
import com.rembrowser.rembrowse.ui.components.TabRailScrim
import com.rembrowser.rembrowse.ui.components.TabSwitcher
import com.rembrowser.rembrowse.ui.components.TerminalPage
import com.rembrowser.rembrowse.ui.components.TerminalSettingsActions
import com.rembrowser.rembrowse.ui.components.TiledBrowserGrid
import com.rembrowser.rembrowse.ui.components.WorkspaceDialog
import com.rembrowser.rembrowse.ui.components.WorkspaceEdit
import com.rembrowser.rembrowse.ui.components.WorkspaceMove
import com.rembrowser.rembrowse.ui.components.keepsHeldKeyInPlace
import com.rembrowser.rembrowse.ui.components.windowNarrowerSideDp
import com.rembrowser.rembrowse.ui.theme.RemDimens
import com.rembrowser.rembrowse.ui.theme.WindowWidthClass
import com.rembrowser.rembrowse.ui.theme.isCompactHeight
import com.rembrowser.rembrowse.ui.theme.screenSizeDp
import com.rembrowser.rembrowse.ui.theme.terminalCursorColor
import com.rembrowser.rembrowse.util.BrowserShortcut
import com.rembrowser.rembrowse.util.LinkCleaner
import com.rembrowser.rembrowse.util.TakenKeys
import com.rembrowser.rembrowse.util.UrlResolver
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import com.rembrowser.rembrowse.viewmodel.DevToolsViewModel
import com.rembrowser.rembrowse.viewmodel.DownloadsViewModel
import com.rembrowser.rembrowse.viewmodel.ExtensionsViewModel
import com.rembrowser.rembrowse.viewmodel.PasswordsViewModel
import com.rembrowser.rembrowse.viewmodel.ReadingListViewModel
import com.rembrowser.rembrowse.viewmodel.SavedPasswordsViewModel
import com.rembrowser.rembrowse.viewmodel.SyncViewModel
import com.rembrowser.rembrowse.viewmodel.TerminalViewModel
import com.rembrowser.rembrowse.viewmodel.TranslateButton
import com.rembrowser.rembrowse.viewmodel.TranslationViewModel
import com.rembrowser.rembrowse.viewmodel.UpdatesViewModel
import androidx.compose.ui.platform.LocalContext
import com.rembrowser.rembrowse.engine.PointerDevices
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalView
import java.lang.ref.WeakReference
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull

/**
 * Which overlays of the browser chrome are open. Lives outside the composition so hardware
 * keyboard shortcuts handled by the activity can open them too.
 */
@Stable
class BrowserChromeState {
    var showTabSwitcher by mutableStateOf(false)

    /**
     * How far a Back gesture over the open tab switcher has gone, 0 to 1 (Android 14+ predictive
     * back): the switcher shrinks with it, and closes when the gesture is let go.
     */
    var tabSwitcherBack by mutableFloatStateOf(0f)
        internal set
    var showCommandPalette by mutableStateOf(false)

    /** The page to choose another device for, while the dialog asking for it is open. */
    var pageToSend by mutableStateOf<SyncedPage?>(null)

    /** The dialog that asks for the address of a new web panel is open. */
    var showAddPanel by mutableStateOf(false)

    /** The page being put on the Home screen, while the dialog for it is open. */
    var pageForHomeScreen by mutableStateOf<HomeScreenPage?>(null)
    var showBookmarks by mutableStateOf(false)
    /** The folder the bookmarks list opens at, when the rail sent the user to one. */
    var bookmarksFolder by mutableStateOf<String?>(null)

    /** The bookmarks dialog opens on its other half, the reading list; see [openReadingList]. */
    var readingListFirst by mutableStateOf(false)
        private set

    fun openReadingList() {
        readingListFirst = true
        showBookmarks = true
    }

    fun closeBookmarks() {
        showBookmarks = false
        bookmarksFolder = null
        readingListFirst = false
    }

    /**
     * The expanded tab rail is open over the page: on a window narrower than 840dp, where it would
     * crowd the page beside it, the rail's menu button (or the palette) opens it there for a
     * moment. A click outside it, Esc or Back closes it, as does choosing a tab or a site in it.
     * Wider windows keep the rail expanded or not by the setting instead (tabRailExpanded).
     */
    var tabRailOverlayOpen by mutableStateOf(false)

    /**
     * What had the keyboard when the rail opened over the page (the address bar, a page...),
     * given back when it closes, however it closes; noted by RemBrowseScreen. Null while the
     * rail had it already (opened with the keyboard from its menu button), which then keeps it,
     * and when a close puts the focus somewhere itself ([closeTabRailOverlay]).
     */
    internal var focusBeforeTabRail: FocusBeforeCapture? = null

    /**
     * Closes the expanded tab rail open over the page. The keyboard goes back to where it was
     * before it opened, unless [giveFocusBack] is false: the caller then puts it somewhere itself
     * (a tab chosen in the rail, the address bar of a new tab, the find bar...).
     */
    fun closeTabRailOverlay(giveFocusBack: Boolean = true) {
        if (!giveFocusBack) focusBeforeTabRail = null
        tabRailOverlayOpen = false
    }

    /** The Go to address popup (Ctrl+G). */
    var showGoToAddress by mutableStateOf(false)
        private set

    /**
     * Set when a popup window took an Enter press and closed: the release of that Enter arrives
     * in the browser's window, where it must not reach the page.
     */
    var swallowNextEnterUp = false

    /**
     * The presses that BrowserKeys took in the browser's window, and one that closed a popup as it
     * went down: the rest of them must not reach the page either.
     */
    internal val takenKeys = TakenKeys()

    /** Opens the Go to address popup, or closes it if it is open. */
    fun toggleGoToAddress() {
        if (showGoToAddress) {
            showGoToAddress = false
            return
        }
        showCommandPalette = false
        pageToSend = null
        pageForHomeScreen = null
        showTabSwitcher = false
        showGoToAddress = true
    }

    fun closeGoToAddress() {
        showGoToAddress = false
    }

    val addressBarFocusRequester = FocusRequester()

    /** Tells the address bar of presses elsewhere in the window. */
    internal val addressBarPresses = AddressBarPresses()

    internal var addressFocusRequests by mutableIntStateOf(0)
        private set

    /** The request answered last: the address bar has the keyboard, or couldn't take it. */
    private var addressFocusAnswered by mutableIntStateOf(0)

    /**
     * True from the asking until the address bar has the keyboard, a frame later. A terminal that
     * connects in between must not take it: the address would go to its shell.
     */
    internal val isAddressBarAwaitingFocus: Boolean
        get() = addressFocusAnswered != addressFocusRequests

    internal fun onAddressFocusAnswered() {
        addressFocusAnswered = addressFocusRequests
    }

    /** The keyboard's way to the page in the focused pane. */
    internal val contentFocus = ContentFocus()

    /** True while the tab switcher's search field has keyboard focus. */
    var isTabSearchFocused by mutableStateOf(false)

    /** The screenshot overlay (Ctrl+Alt+S) and the notice after it. */
    val screenCapture = ScreenCaptureState()

    /** Whether something in the window itself lies over the panes: the tab switcher, the rail opened over the page, the screenshot overlay. */
    internal val isOverPanes: Boolean
        get() = showTabSwitcher || tabRailOverlayOpen || screenCapture.isSelecting

    /** A tab or a group being dragged from the rail. */
    val tabDrag = TabDragState()

    /** What the dialog about tab groups is open for: one being made, named or recoloured. */
    internal var tabGroupEdit by mutableStateOf<TabGroupEdit?>(null)

    /** What the dialog about workspaces is open for: one being made, named, given an icon or deleted. */
    internal var workspaceEdit by mutableStateOf<WorkspaceEdit?>(null)

    /** Moves keyboard focus to the address bar (and selects its text) on the next frame. */
    fun focusAddressBar() {
        showTabSwitcher = false
        contentFocus.settle()
        addressFocusRequests++
    }

    /** Gives the address bar the keyboard back, leaving the tab switcher as it is. */
    fun refocusAddressBar() {
        contentFocus.settle()
        addressFocusRequests++
    }

    internal var tabSearchFocusRequests by mutableIntStateOf(0)
        private set

    /** Gives the open tab switcher's search field the keyboard back. */
    fun focusTabSearch() {
        tabSearchFocusRequests++
    }

    /**
     * Hands keyboard focus to the page in the focused pane, or to its developer tools if they had it
     * last. Used whenever a text field is done (Enter or Esc in the address bar, closing the tab
     * switcher) so focus always lands somewhere deliberate instead of on whichever button happens to
     * be first in the window.
     */
    fun focusContent() {
        contentFocus.request()
    }

    /** As [focusContent], but to the page in any case: an address was sent, or a search in it is over. */
    fun focusPage() {
        contentFocus.request(forDevTools = false)
    }

    /**
     * A page comes to the front from outside: from a link in another app, a page on the Home screen,
     * a notification, another device. What was open here to go somewhere else makes way for it, and so
     * does a dialog about groups or workspaces. It has the keyboard, so an address half typed is
     * dropped, as when a link is followed.
     */
    fun makeWayForPage() {
        focusContent()
        tabGroupEdit = null
        workspaceEdit = null
        showTabSwitcher = false
        showCommandPalette = false
        showGoToAddress = false
        pageToSend = null
        pageForHomeScreen = null
        showAddPanel = false
        closeBookmarks()
        closeTabRailOverlay(giveFocusBack = false)
    }
}

// isImeVisible, for the keyboard's Back
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun RemBrowseScreen(
    browserViewModel: BrowserViewModel,
    extensionsViewModel: ExtensionsViewModel,
    downloadsViewModel: DownloadsViewModel,
    chrome: BrowserChromeState = remember { BrowserChromeState() },
    versionName: String = "",
    onPickLocalXpi: () -> Unit,
    /** Shows a finished download in another app; false when nothing on the device can. */
    onOpenDownload: (DownloadItem) -> Boolean = { false },
    onOpenDownloadsFolder: () -> Unit = {},
    onFocusWebContent: (tabId: String) -> Unit = {},
    /** Copies the picture at an address (the page menu's Copy image), shown on the given tab's page. */
    onCopyImage: (imageUrl: String, tab: BrowserTab) -> Unit = { _, _ -> },
    /**
     * Opens the system file picker for a page's upload button. The caller answers the prompt
     * (its onResult or onDismiss) and then resolves it in [browserViewModel].
     */
    onPickFiles: (PagePrompt.FilePicker) -> Unit = {},
    /** Opens Android's share sheet for a page or a link. */
    onShare: (SharedContent) -> Unit = {},
    /** Opens it for a page's own Share button, and answers and resolves the prompt as [onPickFiles] does. */
    onShareForPage: (PagePrompt.Share) -> Unit = {},
    /** Saves the picture, video or sound at an address, shown on the given tab's page, in Downloads. */
    onSaveMedia: (url: String, tab: BrowserTab) -> Unit = { _, _ -> },
    /** RemBrowse's own updates; null leaves them out (as in tests that don't need them). */
    updatesViewModel: UpdatesViewModel? = null,
    /** The choice of the default browser, for Settings → About; null leaves it out. */
    defaultBrowser: DefaultBrowserActions? = null,
    /** Terminal tabs and Settings → Terminal; null leaves them empty (as in tests that don't need them). */
    terminalViewModel: TerminalViewModel? = null,
    /** Settings → Sync and sending pages to other devices; null leaves them out. */
    syncViewModel: SyncViewModel? = null,
    /** Translating pages; null leaves it out. */
    translationViewModel: TranslationViewModel? = null,
    /** Saved passwords on pages, and Settings → Passwords; either null leaves both out. */
    passwordsViewModel: PasswordsViewModel? = null,
    savedPasswordsViewModel: SavedPasswordsViewModel? = null,
    /** Pages saved to read later; null leaves them out. */
    readingListViewModel: ReadingListViewModel? = null,
    /** The developer tools of the pages; null leaves them out. */
    devToolsViewModel: DevToolsViewModel? = null,
    /** The developer tools open for a tab. */
    devToolsViewport: @Composable (tabId: String, modifier: Modifier) -> Unit = { _, _ -> },
    /** Pages on the Home screen; null leaves them out. */
    homeScreen: HomeScreenShortcuts? = null,
    /**
     * Copies the window pixels in the area (window coordinates, the overlay already gone) to the
     * clipboard as a picture, and says what became of it. Cancelled if it takes too long, after
     * which it must leave the clipboard alone. Without one, a screenshot fails.
     */
    onCaptureScreen: suspend (area: PxRect) -> ScreenshotResult = { ScreenshotResult.Failed },
    /**
     * Copies the whole page shown in the tab, scrolled-out parts included, to the clipboard, and
     * says what became of it (too long, for one). Cancelled when given up on or cancelled from the
     * notice, after which it must leave the clipboard alone. Without one, it fails.
     */
    onCaptureWholePage: suspend (tabId: String) -> ScreenshotResult = { ScreenshotResult.Failed },
    /** Saves the whole page last copied in Downloads (the notice's Save), and says how it went. */
    onSaveScreenshot: suspend () -> ScreenshotResult = { ScreenshotResult.NotSaved },
    /** Opens the system's Keyboard Shortcuts sheet, which lists the browser's shortcuts. */
    onShowKeyboardShortcuts: () -> Unit = {},
    /** Shows the video playing in the tab's page in a small window over other apps; null without such windows. */
    onShrinkVideo: ((tabId: String) -> Unit)? = null,
    /**
     * The window is that small one now: its video is all there is room for, and whatever else is
     * open waits until the window is whole again.
     */
    pictureInPicture: Boolean = false,
    paneViewport: @Composable (tab: BrowserTab, modifier: Modifier) -> Unit,
    extensionPopupContent: @Composable (Modifier) -> Unit
) {
    val wholeState = browserViewModel.uiState.collectAsStateWithLifecycle()
    val browserState by wholeState
    val extensionsState by extensionsViewModel.uiState.collectAsStateWithLifecycle()
    val downloadsState by downloadsViewModel.uiState.collectAsStateWithLifecycle()
    val railState by wholeState.rememberPart(BrowserUiState::forTabRail)
    val panesState by wholeState.rememberPart(BrowserUiState::forPanes)
    val toolbarState by wholeState.rememberPart(BrowserUiState::forToolbar)
    val panelState by wholeState.rememberPart(BrowserUiState::forWebPanel)
    // Only these parts, so that a download's progress doesn't recompose the screen
    val downloadNotice by remember { derivedStateOf { downloadsState.notice } }
    val downloadMessage by remember { derivedStateOf { downloadsState.message } }
    val pendingDownload by remember { derivedStateOf { downloadsState.pendingRequest } }
    val hasKeyboard = LocalConfiguration.current.keyboard == Configuration.KEYBOARD_QWERTY

    // Waiting a frame lets a closing dialog (the command palette) hand window focus back first
    LaunchedEffect(chrome.addressFocusRequests) {
        if (chrome.addressFocusRequests > 0) {
            // Under a web panel nobody would see it
            browserViewModel.webPanels.giveWay()
            withFrameNanos { }
            runCatching { chrome.addressBarFocusRequester.requestFocus() }
            chrome.onAddressFocusAnswered()
        }
    }

    // Nothing left to go back to, on a laptop (a mouse or touchpad): Back does nothing rather than
    // send RemBrowse away. A touchpad's three-finger swipe is the system's Back there, and easy to
    // make by accident. Phones keep Android's own Back. Composed first, so every handler below,
    // which only acts when it has something to do, comes before it.
    //
    // While the on-screen keyboard is up and one of the handlers here is on, Back first puts it
    // away: see KeyboardFirstBackHandler, composed after every other handler here. The handlers
    // below stay on meanwhile, so a keyboard inset that reads "up" with nothing on screen never
    // leaves Back with nothing to do.
    val context = LocalContext.current
    val composeView = LocalView.current
    // A mouse's click on the toolbar, the rail or a split's divider leaves the keyboard with the page
    // (or the terminal, or the find bar), as a finger's tap does. Compose's own way is to take it from
    // whatever isn't under the pointer, and Android then gives it to the window's first button.
    SideEffect {
        (composeView.parent as? AbstractComposeView)?.autoClearFocusBehavior = AutoClearFocusBehavior.None
    }
    val backAtRootStays = remember(context) { PointerDevices.hasMouseOrTouchpad(context) }
    val keyboardUp = WindowInsets.isImeVisible
    BackHandler(enabled = backAtRootStays) { }
    // The page gets Back first, so an open dialog or popover of its own closes before it is left
    val pageBackOn = !chrome.showTabSwitcher && browserState.canNavigateBack(browserState.activeTab)
    BackHandler(enabled = pageBackOn) {
        browserViewModel.goBack(pageFirst = true)
    }
    val devTools = remember(browserViewModel, devToolsViewModel, chrome) {
        devToolsViewModel?.let { DevToolsCommands(browserViewModel, it, chrome) }
    }
    val devToolsOpen = devToolsViewModel?.open?.collectAsStateWithLifecycle()?.value.orEmpty()
    val devToolsShares = devToolsViewModel?.shares?.collectAsStateWithLifecycle()?.value ?: DevToolsShares()
    val devToolsNotice = devToolsViewModel?.notice?.collectAsStateWithLifecycle()?.value
    val paneDevTools = remember(devTools, devToolsOpen, devToolsShares, devToolsViewport) {
        devTools?.let {
            PaneDevTools(devToolsOpen, devToolsShares, it) { tabId, modifier ->
                Box(modifier = modifier) {
                    devToolsViewport(tabId, Modifier.matchParentSize())
                    CaptureRegionMarker(chrome.screenCapture, CaptureRegions.devTools(tabId))
                }
            }
        }
    }
    // Before the page's: a menu open in them closes first. Then, where a finger is all there is to work
    // them, the tools do; with a mouse Back is the page's, as in every browser.
    val devToolsBackOn = !chrome.showTabSwitcher && browserState.activeTabId in devToolsOpen
    BackHandler(enabled = devToolsBackOn) {
        devTools?.goBack(closesThem = !backAtRootStays) { if (pageBackOn) browserViewModel.goBack(pageFirst = true) }
    }
    val webPanelNotice by browserViewModel.webPanels.notice.collectAsStateWithLifecycle()
    val panels = remember(browserViewModel, chrome) { WebPanelControls(browserViewModel, chrome) }
    // The web panel's while the user is in it: back in its page, then it goes
    val panelBackOn = !chrome.showTabSwitcher && browserState.panels.isActive
    BackHandler(enabled = panelBackOn) {
        browserViewModel.goBack(WebPanels.PANE, pageFirst = true)
    }
    val closeTabSwitcher = {
        chrome.showTabSwitcher = false
        chrome.focusContent()
    }
    // The system's Back gesture previews closing the switcher (it shrinks as the finger moves)
    // and closes it when let go; a cancelled gesture leaves it open. A Back key or button closes
    // it at once. Same place in the order as a plain BackHandler.
    PredictiveBackHandler(enabled = chrome.showTabSwitcher) { progress ->
        try {
            progress.collect { chrome.tabSwitcherBack = it.progress }
            closeTabSwitcher()
        } finally {
            chrome.tabSwitcherBack = 0f
        }
    }
    // A fullscreen page (a video) has the whole window: no rail, no toolbar, no other panes.
    // Back leaves it before doing anything else.
    val fullscreen = browserState.fullscreenTabId != null
    BackHandler(enabled = fullscreen, onBack = browserViewModel::exitFullscreen)
    // What was open over the panes goes: under the page nobody sees it, but it would count as in
    // front of what the page asks (LocalPanesCovered), and Back would close it first
    LaunchedEffect(fullscreen) {
        if (!fullscreen) return@LaunchedEffect
        chrome.showTabSwitcher = false
        chrome.closeTabRailOverlay(giveFocusBack = false)
    }
    val tabDrag = chrome.tabDrag

    val openNewTab = {
        browserViewModel.openNewTab()
        chrome.showTabSwitcher = false
        // Typing straight into a new tab is expected with a keyboard; on touch it would only
        // raise the on-screen keyboard over the start page.
        if (hasKeyboard) chrome.focusAddressBar()
    }
    val openNewPrivateTab = {
        browserViewModel.openNewTab(isPrivate = true)
        chrome.showTabSwitcher = false
        if (hasKeyboard) chrome.focusAddressBar()
    }
    val closedTabs by browserViewModel.closedTabs.collectAsStateWithLifecycle()
    // Null with nothing to reopen, which turns the menus' rows off
    val reopenClosedTab: (() -> Unit)? = if (closedTabs.isEmpty()) null else {
        { browserViewModel.reopenClosedTab() }
    }
    val closeActiveTab = {
        browserState.activeTabId?.let { browserViewModel.closeTab(it) }
        Unit
    }
    val tabGroupActions = rememberTabGroupActions(browserViewModel, chrome, hasKeyboard)
    val workspaceActions = rememberWorkspaceActions(browserViewModel, chrome, hasKeyboard)
    val workspaceRows by remember(wholeState) { derivedStateOf(structuralEqualityPolicy()) { wholeState.value.workspaceRows } }
    val openSettings = { section: SettingsSection? ->
        chrome.showTabSwitcher = false
        // An address half typed was for the tab before
        if (browserViewModel.uiState.value.isAddressBarFocused) chrome.focusContent()
        browserViewModel.openSettings(section)
    }
    val openExtensions = {
        extensionsViewModel.refreshInstalled()
        openSettings(SettingsSection.EXTENSIONS)
    }
    // A terminal tab on [target]; a chosen server starts connecting at once
    val openTerminal = { target: TerminalTarget ->
        chrome.showTabSwitcher = false
        val tabId = browserViewModel.openTerminal(target)
        if (target != TerminalTarget.Picker) terminalViewModel?.connect(tabId, target)
        Unit
    }
    val terminalState = terminalViewModel?.uiState?.collectAsStateWithLifecycle()?.value
    // A terminal's address bar names the server, the way `ssh` is typed, not its rem:// address
    val terminalAddress = browserState.activeTab?.takeIf { it.isTerminal }?.let { tab ->
        when (val target = TerminalUrls.parse(tab.url)) {
            TerminalTarget.Picker, null -> "New terminal"
            is TerminalTarget.Address -> "ssh ${target.display}"
            is TerminalTarget.SavedHost -> terminalState?.hosts?.firstOrNull { it.id == target.hostId }?.let { "ssh ${it.address}" } ?: "Terminal"
        }
    }
    // One that asks for a server, a password or an answer leaves the keyboard to its fields and buttons,
    // and with the user in a web panel the keys are the panel's
    val terminalInFront = browserState.activeTab?.takeIf { it.isTerminal && !browserState.panels.isActive }?.let { tab ->
        key(tab.id) { terminalViewModel?.session(tab.id)?.status?.collectAsStateWithLifecycle()?.value?.hearsKeys }
    } == true
    val syncState = syncViewModel?.uiState?.collectAsStateWithLifecycle()?.value
    val syncNotice = syncViewModel?.notice?.collectAsStateWithLifecycle()?.value
    val syncActions = remember(syncViewModel) {
        syncViewModel?.let { sync ->
            SyncActions(
                onSetUp = sync::setUp,
                onJoin = sync::join,
                onTurnOff = sync::askToTurnOff,
                onSyncNow = sync::syncNow,
                onSetSyncBookmarks = sync::setSyncBookmarks,
                onSetShareTabs = sync::setShareTabs,
                onSetSynced = sync::setSynced,
                onShowPairingCode = sync::showPairingCode,
                onShowHiddenCode = sync::showHiddenCode,
                onClosePairing = sync::closePairing,
                onDismissScreenLockNote = sync::dismissScreenLockNote,
                onRemoveDevice = sync::askToRemove,
                onAnswer = sync::answer,
                onOpenPage = { url -> browserViewModel.openNewTab(url) }
            )
        } ?: SyncActions()
    }
    val translation = translationViewModel?.uiState?.collectAsStateWithLifecycle()?.value
    val translationActions = remember(translationViewModel) {
        translationViewModel?.let { translator ->
            TranslationActions(
                onSetFrom = translator::setFrom,
                onSetTo = translator::setTo,
                onTranslate = translator::translate,
                onDeclineMetered = translator::declineMetered,
                onShowOriginal = translator::showOriginal,
                onRetry = translator::retry,
                onCloseDialog = translator::closeDialog,
                onSetOffer = translator::setOffer,
                onSetNeverSite = translator::setNeverSite,
                onSetNeverLanguage = translator::setNeverLanguage,
                onLoadDownloaded = translator::loadDownloaded,
                onRemoveDownloaded = translator::removeDownloaded,
                onRemoveAllDownloaded = translator::removeAllDownloaded
            )
        } ?: TranslationActions()
    }
    val passwords = passwordsViewModel?.uiState?.collectAsStateWithLifecycle()?.value
    val passwordActions = remember(passwordsViewModel) {
        passwordsViewModel?.let {
            PagePasswordActions(
                onChoose = it::choose,
                onCloseSuggestions = it::closeSuggestions,
                onSave = it::save,
                onNeverSave = it::neverSave,
                onNotNow = it::notNow
            )
        } ?: PagePasswordActions()
    }
    val passwordFiles = rememberPasswordFilePicker(savedPasswordsViewModel)
    val syncsPasswords = syncState != null && SyncDocs.PASSWORDS in syncState.kinds
    val passwordSettings: (@Composable () -> Unit)? =
        if (passwordsViewModel != null && savedPasswordsViewModel != null) {
            { PasswordSettingsSection(passwordsViewModel, savedPasswordsViewModel, passwordFiles, syncsPasswords) }
        } else {
            null
        }
    val terminalActions = remember(terminalViewModel) {
        terminalViewModel?.let { terminal ->
            TerminalSettingsActions(
                onSaveHost = { host, password, forget -> terminal.saveHost(host, password, forget) },
                onDeleteHost = terminal::deleteHost,
                onConnectHost = { host -> openTerminal(TerminalTarget.SavedHost(host.id)) },
                onGenerateKey = terminal::generateKey,
                onImportKey = terminal::importKey,
                onDeleteKey = terminal::deleteKey,
                onForgetKnownHost = terminal::forgetKnownHost,
                onSetFontSize = terminal::setFontSize,
                onSetTheme = terminal::setTheme,
                onSetFont = terminal::setFont,
                onSetCursorStyle = terminal::setCursorStyle,
                onSetSuggestions = terminal::setSuggestions,
                onSetRememberCommands = terminal::setRememberCommands,
                onClearCommandHistory = terminal::clearCommandHistory,
                onSetCopyOnSelect = terminal::setCopyOnSelect,
                onSetProgramsCanCopy = terminal::setProgramsCanCopy,
                onSetCtrlVPastes = terminal::setCtrlVPastes
            )
        }
    }
    val openDownloads = { openSettings(SettingsSection.DOWNLOADS) }
    val openHistory = { openSettings(SettingsSection.HISTORY) }
    val openSitePermissions = { openSettings(SettingsSection.SITE_PERMISSIONS) }
    val openPasswords = { openSettings(SettingsSection.PASSWORDS) }
    val history by browserViewModel.history.collectAsStateWithLifecycle()
    val findInPage by browserViewModel.findInPage.collectAsStateWithLifecycle()
    val pageMenu by browserViewModel.pageMenu.collectAsStateWithLifecycle()
    val printPreview by browserViewModel.printPreview.collectAsStateWithLifecycle()
    val videoNotice by browserViewModel.videoNotice.collectAsStateWithLifecycle()
    val siteDataNotice by browserViewModel.siteDataNotice.collectAsStateWithLifecycle()
    val readerFailure by browserViewModel.readerFailure.collectAsStateWithLifecycle()
    val permissionRequests by browserViewModel.permissionRequests.collectAsStateWithLifecycle()
    val sitePermissions by browserViewModel.sitePermissions.collectAsStateWithLifecycle()
    val sitePermissionActions = remember(browserViewModel) {
        SitePermissionActions(
            onRefresh = browserViewModel::refreshSitePermissions,
            onSet = { entry, state ->
                browserViewModel.setSitePermission(entry.origin, entry.kind, state, entry.embeddedOrigin)
            },
            onReset = browserViewModel::clearSitePermissions
        )
    }
    // The replacement, LocalClipboard, is suspend-only; moving to it is a change of its own
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val findActions = remember(browserViewModel) {
        FindInPageActions(
            onQueryChange = browserViewModel::updateFindQuery,
            onNext = browserViewModel::findNext,
            onPrevious = browserViewModel::findPrevious,
            onMatchCaseChange = browserViewModel::setFindMatchCase,
            onClose = {
                browserViewModel.closeFindInPage()
                // Back to the page that was being searched
                chrome.focusPage()
            }
        )
    }
    // Back closes the find bar before it goes back in the page, as in Chrome. Composed after the
    // handlers above, so it comes first; it stands aside while the tab switcher or a fullscreen
    // page is in front, whose own Back comes first. (Esc is read before the keyboard app, in
    // MainActivity.)
    // Whether it is open, not what is typed in it, which only the bar itself shows
    val findOpen by remember { derivedStateOf { findInPage != null } }
    val findBarBackOn = findOpen && !fullscreen && !chrome.showTabSwitcher
    BackHandler(enabled = findBarBackOn, onBack = findActions.onClose)
    // A terminal's touch selection (its handles, and Android's text toolbar), with how to put it
    // away, by tab. Back puts it away, as in Android's text fields, and does nothing else. Composed
    // after the find bar's handler, so it comes before the find bar, fullscreen, the tab switcher
    // and the page: the toolbar is a window of its own, in front of all of them. The rail open over
    // the page and the screenshot overlay, composed after, still come first: they open over it.
    // Normally one terminal at most: the window keeps one text toolbar, so a new one ends the other.
    val terminalTouchSelections = remember { mutableStateMapOf<String, () -> Unit>() }
    val terminalTouchSelectionOn = terminalTouchSelections.isNotEmpty()
    BackHandler(enabled = terminalTouchSelectionOn) {
        terminalTouchSelections.values.toList().forEach { end -> end() }
    }
    // The expanded rail open over the page is in front of the tab switcher and the find bar, so
    // its Back, which closes it, is composed after theirs and comes first. Only the screenshot
    // overlay's and the keyboard's (below) come before it.
    val closeTabRailOverlay = { chrome.closeTabRailOverlay() }
    // For a choice in the rail that puts the keyboard somewhere itself
    val closeTabRailOverlayForChoice = { chrome.closeTabRailOverlay(giveFocusBack = false) }
    BackHandler(enabled = chrome.tabRailOverlayOpen, onBack = closeTabRailOverlay)
    // What has the keyboard, noted before an overlay takes it (the screenshot overlay, the rail over
    // the page) and given back once it has gone (giveFocusBack)
    fun noteFocus(): FocusBeforeCapture {
        val state = browserViewModel.uiState.value
        val focusedView = composeView.rootView.findFocus()
        return when {
            chrome.showTabSwitcher && chrome.isTabSearchFocused -> FocusBeforeCapture.TabSearch
            state.isAddressBarFocused -> FocusBeforeCapture.AddressBar(state.addressBarInput, state.activeTabId)
            focusedView != null && focusedView !== composeView -> FocusBeforeCapture.View(WeakReference(focusedView))
            chrome.showTabSwitcher -> FocusBeforeCapture.Nothing
            else -> FocusBeforeCapture.Page
        }
    }
    fun giveFocusBack(before: FocusBeforeCapture) {
        when (before) {
            is FocusBeforeCapture.AddressBar -> if (before.tabId == browserViewModel.uiState.value.activeTabId) {
                // Losing the focus put the page's address back in place of what was being typed
                browserViewModel.onAddressBarChange(before.typed)
                chrome.refocusAddressBar()
            } else {
                chrome.focusContent()
            }
            FocusBeforeCapture.TabSearch -> chrome.focusTabSearch()
            is FocusBeforeCapture.View -> {
                // A page or terminal no longer shown (another tab came to its pane): the focused pane
                val view = before.view.get()?.takeIf { it.isAttachedToWindow && it.isShown }
                if (view == null || !(view.isFocused || view.requestFocus())) chrome.focusContent()
            }
            FocusBeforeCapture.Page -> chrome.focusContent()
            FocusBeforeCapture.Nothing -> Unit
        }
    }
    // Whether the keyboard's focus is in the tab rail, read when the rail opens over the page
    val railHasFocus = remember { booleanArrayOf(false) }

    // A tab dragged off the rail over the page: the rail steps back to its icons, so every pane
    // shows for the drop. The tile it was picked up by stays, and so does the drag. While the tab is
    // over the rail it may be on its way to another place there, and the rail stays as it is.
    LaunchedEffect(tabDrag) {
        snapshotFlow { tabDrag.draggedTabId != null && !tabDrag.isOverRail }.collect { offTheRail ->
            if (offTheRail) chrome.closeTabRailOverlay()
        }
    }
    val openFindInPage = {
        chrome.showTabSwitcher = false
        browserViewModel.openFindInPage()
    }
    val printPage = {
        chrome.showTabSwitcher = false
        browserViewModel.printPage()
    }
    // Null when there is no address another app could open: RemBrowse's own pages, a file
    // As it is handed to another app: without its tracking parts, unless Settings says otherwise
    val shareable = { url: String -> if (browserState.settings.cleanSharedLinks) LinkCleaner.clean(url) else url }
    val sharePage: (() -> Unit)? = browserState.activeTab?.takeIf { UrlResolver.isWebUrl(it.url) }?.let { tab ->
        { onShare(SharedContent.ofAddress(shareable(tab.url), tab.title)) }
    }
    val copyCleanLink: (() -> Unit)? = browserState.activeTab?.url?.let(LinkCleaner::cleanedOrNull)?.let { address ->
        { clipboard.setText(AnnotatedString(address)) }
    }
    val translateUnavailable = translation?.unavailableReason(browserState.activeTab)
    val translatePage: (() -> Unit)? = translationViewModel?.let { translator ->
        {
            chrome.showTabSwitcher = false
            browserViewModel.uiState.value.activeTab?.let { translator.openDialog(it, isPrivate = it.isPrivate) }
        }
    }
    val readingList = readingListViewModel?.entries?.collectAsStateWithLifecycle()?.value.orEmpty()
    val readingListNotice = readingListViewModel?.notice?.collectAsStateWithLifecycle()?.value
    val readingListEntry = browserState.activeTab?.let { tab -> readingList.firstOrNull { it.url == tab.url } }
    val toggleReadingList: (() -> Unit)? = browserState.activeTab
        ?.takeIf { readingListViewModel != null && UrlResolver.isWebUrl(it.url) }
        ?.let { tab ->
            {
                if (readingListEntry != null) {
                    readingListViewModel?.remove(readingListEntry.id)
                } else {
                    readingListViewModel?.add(tab.url, browserViewModel.titleToKeep(tab))
                }
            }
        }
    val otherDevices = syncState?.devices.orEmpty()
    // The page is remembered from when it was asked for: a pane can change under the dialog
    val sendToDevice: (() -> Unit)? = browserState.activeTab
        ?.takeIf { otherDevices.isNotEmpty() && UrlResolver.isWebUrl(it.url) }
        ?.let { tab -> { chrome.pageToSend = SyncedPage(tab.url, browserViewModel.titleToKeep(tab)) } }
    var homeScreenResult by remember { mutableStateOf<HomeScreenResult?>(null) }
    // Another launcher may be in use by the time the user is back
    var launcherTakesPages by remember { mutableStateOf(false) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { launcherTakesPages = homeScreen?.isSupported == true }
    val addToHomeScreen: (() -> Unit)? = browserState.activeTab
        ?.takeIf { launcherTakesPages && HomeScreenPage.isIn(it) }
        ?.let { tab ->
            {
                homeScreenResult = null
                chrome.pageForHomeScreen = browserViewModel.pageForHomeScreen(tab.id)
            }
        }
    val showOtherDevices: (() -> Unit)? = if (otherDevices.isEmpty()) null else {
        { openSettings(SettingsSection.SYNC) }
    }
    // The tab switcher stays open: it can be taken too
    val takeScreenshot = {
        chrome.screenCapture.start()
        Unit
    }
    // The panes showing a web page, whose whole page can be taken: not the start page, Settings,
    // a terminal or a crashed page, which have no page for the engine to draw
    val wholePageKeys by remember {
        derivedStateOf(structuralEqualityPolicy()) {
            (browserState.tabs + browserState.panels.pages.values).filter { it.isWebPage && !it.crashed }
                .mapTo(HashSet()) { CaptureRegions.pane(it.id) }
        }
    }
    val noticeScope = rememberCoroutineScope()
    // Read where it is drawn; the screen itself only needs to know about the notice
    val updates = updatesViewModel?.uiState?.collectAsStateWithLifecycle()
    val updateNotice by remember(updates) { derivedStateOf { updates?.value?.notice } }
    val updateActions = remember(updatesViewModel) {
        updatesViewModel?.let { updates ->
            UpdateActions(
                onCheck = updates::checkNow,
                onDownload = updates::downloadAndInstall,
                onCancel = updates::cancelDownload,
                onInstall = updates::install,
                onSetCheckAutomatically = updates::setCheckAutomatically,
                onSetChannel = updates::setChannel
            )
        }
    }
    val historyActions = remember(browserViewModel) {
        HistoryActions(
            onOpen = browserViewModel::openHistoryEntry,
            onRemove = browserViewModel::removeHistoryEntry,
            onClear = browserViewModel::clearHistory,
            onReopen = { browserViewModel.reopenClosedTab(it) }
        )
    }
    val settingsActions = remember(browserViewModel, extensionsViewModel) {
        SettingsActions(
            onSetThemeMode = browserViewModel::setThemeMode,
            onSetAccent = browserViewModel::setAccentColor,
            onSetSystemColors = browserViewModel::setSystemColors,
            onSetSearchEngine = browserViewModel::setSearchEngine,
            onSetRestoreTabsOnStartup = browserViewModel::setRestoreTabsOnStartup,
            onSetOpenNewTabsNextToCurrent = browserViewModel::setOpenNewTabsNextToCurrent,
            onSetDesktopSiteByDefault = browserViewModel::setDesktopSiteByDefault,
            onSetEnhancedPrivacy = browserViewModel::setEnhancedPrivacy,
            onSetCleanSharedLinks = browserViewModel::setCleanSharedLinks,
            onSetHttpsOnly = browserViewModel::setHttpsOnly,
            onSetAdBlocker = extensionsViewModel::setAdBlockerEnabled,
            onSetAskBeforeDownloading = browserViewModel::setAskBeforeDownloading,
            onSetKeepPagesRunningInBackground = browserViewModel::setKeepPagesRunningInBackground,
            onSetKeepPlayingInBackground = browserViewModel::setKeepPlayingInBackground,
            onSetKeepHistory = browserViewModel::setKeepHistory,
            onSetPullToReload = browserViewModel::setPullToReload,
            onSetContinueOnOtherDevices = browserViewModel::setContinueOnOtherDevices,
            onSetSwipeNavigation = browserViewModel::setSwipeNavigation,
            onSetReverseSwipeDirection = browserViewModel::setReverseSwipeDirection,
            onSetPageRendering = browserViewModel::setPageRendering,
            onSetInterfaceSize = browserViewModel::setInterfaceSize,
            onSetPageZoom = browserViewModel::setDefaultPageZoom,
            onForgetSiteZoom = browserViewModel::forgetSiteZoom,
            onSetTabRailExpanded = browserViewModel::setTabRailExpanded,
            onSetShowHomeButton = browserViewModel::setShowHomeButton,
            onSetHomePage = browserViewModel::setHomePage,
            onSaveCustomHomePage = browserViewModel::setCustomHomePage,
            onClearAllSiteData = browserViewModel::clearAllSiteData,
            onSetCustomSearchEngine = browserViewModel::setCustomSearchEngine,
            onSaveSearchEngine = { id, name, address -> browserViewModel.saveSearchEngine(id, name, address) },
            onRemoveSearchEngine = browserViewModel::removeSearchEngine
        )
    }
    val openDownload = { id: String -> downloadsViewModel.open(id, onOpenDownload) }
    val downloadActions = remember(downloadsViewModel, onOpenDownload, onOpenDownloadsFolder) {
        DownloadsPanelActions(
            onOpen = openDownload,
            onCancel = downloadsViewModel::cancel,
            onRemove = downloadsViewModel::remove,
            onClearFinished = downloadsViewModel::clearFinished,
            onOpenFolder = onOpenDownloadsFolder
        )
    }
    val extensionActions = remember(extensionsViewModel, onPickLocalXpi) {
        ExtensionsPanelActions(
            onSelectTab = extensionsViewModel::selectTab,
            onSearchQueryChange = extensionsViewModel::onSearchQueryChange,
            onSubmitSearch = extensionsViewModel::submitSearch,
            onInstallAddon = extensionsViewModel::installAddon,
            onInstallUri = { uri -> extensionsViewModel.installFromUri(uri) },
            onPickLocalXpi = onPickLocalXpi,
            onSetEnabled = extensionsViewModel::setExtensionEnabled,
            onSetWorksInPrivateTabs = extensionsViewModel::setExtensionWorksInPrivateTabs,
            onUninstall = extensionsViewModel::uninstallExtension,
            onOpenAction = extensionsViewModel::triggerBrowserAction,
            onClearMessages = extensionsViewModel::clearMessages,
            onSetUpdateAddonsAutomatically = extensionsViewModel::setUpdateAddonsAutomatically,
            onCheckForAddonUpdates = extensionsViewModel::checkForAddonUpdates
        )
    }
    val panelOptions = remember(browserViewModel, panels) {
        WebPanelOptions(
            onGoToStart = panels::goToStart,
            onOpenAsTab = panels::openAsTab,
            onSetMuted = browserViewModel::setTabMuted,
            onSetDesktopMode = browserViewModel.webPanels::setDesktopMode,
            onRemove = panels::remove
        )
    }
    val panelActions = remember(browserViewModel, panelOptions) {
        WebPanelActions(
            onEnter = { browserViewModel.webPanels.setActive(true) },
            onBack = { browserViewModel.goBack(WebPanels.PANE) },
            onReloadOrStop = { browserViewModel.reloadOrStop(WebPanels.PANE) },
            onHide = panels::hide,
            options = panelOptions,
            onResize = browserViewModel.webPanels::setWidth,
            onKeepWidth = browserViewModel.webPanels::saveWidth
        )
    }
    val railPanelActions = remember(panels, chrome, panelOptions) {
        RailPanelActions(
            onToggle = { id ->
                panels.toggle(id)
                chrome.closeTabRailOverlay()
            },
            onAdd = {
                chrome.closeTabRailOverlay()
                chrome.showAddPanel = true
            },
            onDropTab = panels::addPageOf,
            options = panelOptions,
            pageOf = { id -> browserViewModel.uiState.value.panels.pages[id] }
        )
    }
    // What the page's address is changes with every page, whether it can be a panel hardly ever
    val pageForPanel = browserState.activeTab?.takeIf(WebPanels::canHold)?.id
    val webPanelsMenu = remember(panels, chrome, pageForPanel) {
        WebPanelsMenu(
            panels = { railState.panels },
            sounds = { railState.tabSounds },
            onToggle = panels::toggle,
            onAdd = { chrome.showAddPanel = true },
            onAddPage = pageForPanel?.let { tabId -> { panels.addPageOf(tabId) } }
        )
    }
    val toggleSplitView = {
        if (browserState.isSplit) {
            browserViewModel.setLayoutMode(LayoutMode.SINGLE_1X1)
        } else {
            browserViewModel.splitCurrentTab(currentOnLeft = true)
        }
    }
    // Noted by the layout below, for the palette: whether the rail shows (not on a phone-sized
    // window, nor under a fullscreen page), and whether the window is wide enough (840dp,
    // Material's expanded width) for the expanded rail to sit beside the page
    var railShown by remember { mutableStateOf(false) }
    var railBesidePage by remember { mutableStateOf(true) }
    val railExpandedNow = railShown &&
        if (railBesidePage) browserState.settings.tabRailExpanded else chrome.tabRailOverlayOpen
    // The rail's menu button and the palette. Beside the page the choice is kept, as the setting
    // in Settings -> Tabs; over the page the expanded rail is only opened for a moment.
    val toggleTabRail = {
        if (railBesidePage) {
            browserViewModel.setTabRailExpanded(!browserViewModel.uiState.value.settings.tabRailExpanded)
        } else {
            chrome.tabRailOverlayOpen = !chrome.tabRailOverlayOpen
        }
    }

    // An address half typed was for the tab it was begun in. When the user goes to another one, with
    // Ctrl+Tab or by closing that tab, the bar begins anew and the page there gets the keyboard. A
    // start page leaves it in the bar: an address is what comes next, as in a new tab. So does the tab
    // switcher, where the page is out of sight. Asked for each tab: with Ctrl+Tab held down it is so
    // again before anyone here has seen that it no longer was.
    val addressIsForTabBefore = browserState.isAddressForTabBefore
    LaunchedEffect(addressIsForTabBefore, browserState.activeTabId) {
        if (!addressIsForTabBefore) return@LaunchedEffect
        browserViewModel.restartAddressBar()
        if (!chrome.isOverPanes && browserViewModel.uiState.value.activeTab?.isNewTabPage != true) chrome.focusContent()
    }

    // A web panel that goes with the keyboard leaves it to the page, and one that comes back by itself
    // brings it along: Back hid it, a tab it opened took its place or has closed again. Android asks
    // for the next one before the other is ready to have it, and is told to wait (onEnter below).
    val panelsNow = browserState.panels
    val panelsLast = remember { arrayOf(panelsNow) }
    LaunchedEffect(panelsNow.shownId, panelsNow.isActive) {
        val before = panelsLast[0]
        panelsLast[0] = panelsNow
        val isAnother = before.shownId != panelsNow.shownId && (before.isActive || panelsNow.isActive)
        val isWantedElsewhere = chrome.isOverPanes || chrome.isAddressBarAwaitingFocus ||
            browserViewModel.uiState.value.isAddressBarFocused
        if (isAnother && !isWantedElsewhere) chrome.focusContent()
    }

    // The on-screen keyboard was for a page that is out of sight now. It would cover half of the one
    // that came in its place, with nothing to type into; a field there that wants it brings it back.
    // An address being typed keeps it, or what is looked for in the tab switcher, and a terminal has a
    // use for it. From one pane of a split to the other it stays as well: the page would move under
    // the finger that taps its field. Once a pane is out of sight, closed or behind the other one's
    // fullscreen, it goes as well, unless a field in what is left has it.
    val tabsInSight = browserState.fullscreenTabId?.let(::listOf) ?: browserState.visiblePageIds
    val tabsLastInSight = remember { arrayOf(tabsInSight) }
    LaunchedEffect(browserState.activePageId, tabsInSight) {
        val before = tabsLastInSight[0]
        tabsLastInSight[0] = tabsInSight
        val cameIntoSight = browserState.activePageId !in before
        val wasForAnotherPane = !tabsInSight.containsAll(before) && !composeView.isTypedInto
        val isBeingTypedElsewhere = browserState.isAddressBarFocused || chrome.showTabSwitcher && chrome.isTabSearchFocused
        val isInTerminal = !browserState.panels.isActive && browserState.activeTab?.isTerminal == true
        val isForWhatWasThere = !isBeingTypedElsewhere && !isInTerminal
        if ((cameIntoSight || wasForAnotherPane) && keyboardUp && !hasKeyboard && isForWhatWasThere) composeView.hideSoftKeyboard()
    }

    // Whether the page is what the keyboard goes to when nothing has it, a terminal or Settings as
    // well. With a start page in a narrow window that is the address bar, the window's first control.
    fun pageIsNext() =
        !chrome.isOverPanes && (browserState.panels.isActive || railShown || browserState.activeTab?.isNewTabPage == false)

    // After a finger's touch or a mouse's press Android gives it to nobody, and a shortcut doesn't
    // change that: RemBrowse takes those keys before Android has looked at them. So Ctrl+Tab right
    // after a tap left a page that heard no keys. Without a keyboard a page has no use for it before
    // it is tapped.
    val pageIsLeftOut = hasKeyboard && chrome.contentFocus.isNowhere && pageIsNext()
    LaunchedEffect(pageIsLeftOut) {
        if (pageIsLeftOut && chrome.contentFocus.isNowhere) chrome.contentFocus.fallBack()
    }

    CompositionLocalProvider(LocalTerminalInFront provides terminalInFront) {
    BoxWithConstraints(
        modifier = Modifier
            .fillMaxSize()
            .keepsHeldKeyInPlace()
            .focusProperties {
                // What had the keyboard is gone, and Android is about to give it to the first
                // control there is, a button of the rail: see ContentFocus.fallBack. (The Tab key
                // comes in with another direction, and whatever asks for the focus itself with Enter.)
                // In the tab switcher it was a card, and its search is next. Without a keyboard that
                // would bring up the one on the screen.
                onEnter = {
                    if (requestedFocusDirection == FocusDirection.Down) {
                        val isPanelChanging = panelsLast[0].shownId != browserViewModel.uiState.value.panels.shownId
                        if (isPanelChanging) cancelFocusChange()
                        else if (pageIsNext()) chrome.contentFocus.fallBack()
                        else if (hasKeyboard && chrome.showTabSwitcher && !chrome.tabRailOverlayOpen) chrome.focusTabSearch()
                    }
                }
            }
            .onFocusChanged { chrome.contentFocus.isNowhere = !it.hasFocus }
            .focusGroup()
            .tellsOfPresses(chrome.addressBarPresses)
            .background(MaterialTheme.colorScheme.background)
            // Fullscreen reaches under the (hidden) system bars and around any cutout
            .then(if (fullscreen) Modifier else Modifier.windowInsetsPadding(contentInsets()))
    ) {
        // A phone-sized window: no tab rail, a touch-sized toolbar
        val compact = WindowWidthClass.of(maxWidth) == WindowWidthClass.Compact
        val toolbarExtensions = remember(extensionsState.installedExtensions) {
            extensionsState.installedExtensions.filter { it.enabled && it.hasBrowserAction }
        }
        // The rail's extension buttons, which an open popup's window covers
        val extensionButtons = remember { ExtensionButtonTargets() }
        // The window's first focus is put somewhere on purpose too. Android gives it to the first
        // control there is: on a wide window a button of the rail, which Space then presses instead
        // of scrolling the page. On a narrow one that is the address bar, right for a start page.
        LaunchedEffect(Unit) {
            if (!compact || browserState.activeTab?.isNewTabPage == false) chrome.focusContent()
        }
        val showRail = !compact && !fullscreen
        val besidePage = WindowWidthClass.of(maxWidth) >= WindowWidthClass.Expanded
        SideEffect {
            railShown = showRail
            railBesidePage = besidePage
        }
        // By the window's own size: this box gets lower with the on-screen keyboard, wider than high on
        // a phone held upright
        val upright = screenSizeDp().run { height > width }
        SideEffect { browserViewModel.opensPanesBelow = compact && upright }
        // The rail is only ever over the page on a window narrower than 840dp that shows it
        LaunchedEffect(showRail, besidePage) {
            if (!showRail || besidePage) chrome.closeTabRailOverlay()
        }
        val railOverlay = showRail && !besidePage && chrome.tabRailOverlayOpen
        // Opened over the page, the rail takes the keyboard as a dialog would (TabRail), so what had
        // it is noted first: this runs before the rail's own effects move the focus. The rail
        // itself having it (its menu button, pressed from the keyboard) keeps it instead.
        val railOverlayShown = remember { booleanArrayOf(false) }
        SideEffect {
            if (railOverlay && !railOverlayShown[0]) {
                chrome.focusBeforeTabRail = if (railHasFocus[0]) null else noteFocus()
            }
            railOverlayShown[0] = railOverlay
        }
        // Closed, however it closed: the keyboard goes back where it was, once the rail has let go
        // of it, unless the close put it somewhere itself
        LaunchedEffect(railOverlay) {
            if (railOverlay) return@LaunchedEffect
            val before = chrome.focusBeforeTabRail ?: return@LaunchedEffect
            chrome.focusBeforeTabRail = null
            withFrameNanos { }
            giveFocusBack(before)
        }
        val railExpanded = showRail && if (besidePage) browserState.settings.tabRailExpanded else railOverlay
        // The room the page leaves the rail
        val railRoom = if (railExpanded && besidePage) RemDimens.RailExpandedWidth else RemDimens.RailWidth

        // The web panel: its place, and whether its page or another one fills the window
        val panel = panelState.panels.shown
        val panelFillsWindow = panel != null && browserState.fullscreenTabId == panel.id
        val panelHidden = (fullscreen || pictureInPicture) && !panelFillsWindow
        // What it shares with the pages, a gap between them
        val panelRoom = (maxWidth - (if (compact) 0.dp else railRoom) - RemDimens.PaneGap).value
        val panelPlace = panel?.let { PanelPlace.of(it.width.toFloat(), panelRoom, isPhone = compact) }
        val panelWidth = panel?.let { PanelPlace.widthIn(it.width, panelRoom) } ?: 0f
        // A page of it stays in sight above a panel that covers it, unless the window is low
        val panelTop = if (panelPlace == PanelPlace.COVER && !isCompactHeight(screenSizeDp().height)) PanelPlace.MIN_PAGES_UNDER.dp else 0.dp
        // All of the pages and the toolbar are under it then, and out of reach
        val panelCovers = panelFillsWindow || panelPlace == PanelPlace.COVER && !panelHidden
        SideEffect { browserViewModel.webPanels.isOverPages = panelPlace?.isOverPages ?: compact }
        // The tab switcher opens over the pages, and so would lie half under it
        LaunchedEffect(chrome.showTabSwitcher) {
            if (chrome.showTabSwitcher && panelPlace?.isOverPages == true) browserViewModel.webPanels.hide()
        }
        // Also when the window became too narrow for the two beside each other. What is being typed outside
        // the panel goes on, an address, a search for a tab or one in the page: it would be under the panel.
        val panelIsOver = panelPlace?.isOverPages == true && !panelHidden
        LaunchedEffect(panelIsOver, panelCovers) {
            val now = browserViewModel.uiState.value
            if (now.panels.isActive || !panelIsOver && !panelFillsWindow) return@LaunchedEffect
            val searched = browserViewModel.findInPage.value?.tabId
            val isInUse = now.isAddressBarFocused || chrome.showTabSwitcher || searched != null && searched != now.panels.shownId
            if (!panelFillsWindow && isInUse) {
                browserViewModel.webPanels.hide()
            } else if (panelCovers) {
                browserViewModel.webPanels.setActive(true)
                chrome.focusContent()
            }
        }
        val hasPanelEdge = panel != null && !panelCovers && !panelHidden && !railOverlay
        val isMirrored = LocalLayoutDirection.current == LayoutDirection.Rtl
        val latestPanelWidth by rememberUpdatedState(panelWidth)
        val panelEdgeScale by rememberUpdatedState(if (isMirrored) -LocalDensity.current.density else LocalDensity.current.density)
        val panelEdgeDrag = remember(panel?.id) {
            PanelEdgeDrag(
                width = { latestPanelWidth },
                scale = { panelEdgeScale },
                onResize = { width -> panel?.let { panelActions.onResize(it.id, width) } },
                onEnd = panelActions.onKeepWidth
            )
        }
        val panelEdgeStart = railRoom + panelWidth.dp
        val panelEdgeMiddle by rememberUpdatedState(
            (panelEdgeStart + RemDimens.PaneGap / 2).let { if (!hasPanelEdge) Dp.Infinity else if (isMirrored) maxWidth - it else it }
        )
        var isPanelEdgeHeld by remember { mutableStateOf(false) }
        var panelEdgeCursor by remember { mutableStateOf<PointerIcon?>(null) }

        // What lies over a page, in a pane as in the web panel: its find bar, its menu, what it asks
        val pageOverlay: @Composable BoxScope.(BrowserTab) -> Unit = overlay@{ tab ->
            if (pictureInPicture) return@overlay
            val isPanel = tab.id == browserState.panels.shownId
            // A click on the screenshot overlay over this pane takes all of it
            CaptureRegionMarker(chrome.screenCapture, CaptureRegions.pane(tab.id), layer = if (isPanel) 1 else 0)
            // The tab switcher stands beside a web panel; a panel that covers the pages lies over their questions
            val isCovered = if (isPanel) {
                chrome.tabRailOverlayOpen || chrome.screenCapture.isSelecting
            } else {
                chrome.isOverPanes || panelCovers
            }
            CompositionLocalProvider(LocalPanesCovered provides isCovered) {
                // The oldest question of this pane's tab, under the find bar if both are open
                PermissionPromptOverlay(
                    request = permissionRequests.firstOrNull { it.tabId == tab.id },
                    findBarOpen = findInPage?.tabId == tab.id,
                    onAnswer = browserViewModel::answerPermission,
                    onReturnFocus = chrome::focusContent
                )
                // In the same place, so it waits for the page's questions
                PasswordOfferOverlay(
                    offer = passwords?.offers?.get(tab.id)?.takeIf { permissionRequests.none { it.tabId == tab.id } },
                    findBarOpen = findInPage?.tabId == tab.id,
                    actions = passwordActions,
                    onReturnFocus = chrome::focusContent
                )
                PasswordSuggestionsOverlay(
                    suggestions = passwords?.suggestions?.takeIf { it.field.tabId == tab.id },
                    actions = passwordActions
                )
            }
            ReaderControlsOverlay(
                tab = tab,
                style = browserState.settings.reader,
                compact = compact,
                onStyleChange = browserViewModel::setReaderStyle,
                onClose = {
                    browserViewModel.closeReader(tab.id)
                    chrome.focusContent()
                }
            )
            FindInPageOverlay(tabId = tab.id, find = findInPage, actions = findActions)
            PageContextMenuOverlay(
                menu = pageMenu,
                tab = tab,
                canSplit = browserState.paneCount < PaneNode.MAX_PANES,
                isBookmarked = browserState.isBookmarked(tab.url),
                onAction = { action ->
                    pageMenu?.let { menu ->
                        pageMenuCopyText(menu, action, tab.url)?.let { clipboard.setText(AnnotatedString(it)) }
                        if (action == PageMenuAction.COPY_IMAGE) {
                            menu.copyableImageUrl?.let { onCopyImage(it, tab) }
                        }
                        if (action == PageMenuAction.SAVE_MEDIA) {
                            menu.savableMediaUrl?.let { onSaveMedia(it, tab) }
                        }
                        if (action == PageMenuAction.SHARE_LINK) {
                            menu.openableLinkUrl?.let { onShare(SharedContent.ofAddress(shareable(it), menu.linkText)) }
                        }
                        if (action == PageMenuAction.READ_LINK_LATER) {
                            menu.openableLinkUrl?.let { readingListViewModel?.add(it, menu.linkText) }
                        }
                        if (action == PageMenuAction.SCREENSHOT) takeScreenshot()
                        if (action == PageMenuAction.PICTURE_IN_PICTURE) onShrinkVideo?.invoke(menu.tabId)
                        if (action == PageMenuAction.INSPECT_ELEMENT) {
                            if (isPanel) browserViewModel.webPanels.explainDevTools() else devTools?.inspectPressedElement(menu.tabId)
                        }
                    }
                    browserViewModel.onPageMenuAction(action)
                },
                onDismiss = browserViewModel::dismissPageMenu,
                canShrinkVideo = onShrinkVideo != null,
                canInspect = {
                    // In a web panel it is there to say where the tools are
                    devToolsViewModel?.takeIf { it.isInPageMenu(tab.id) }?.let { isPanel || it.canInspect(tab.id) }
                }
            )
        }

        // The rail is placed before the page, so the keyboard's Tab reaches it first as before, and
        // drawn over it (zIndex): when it is wider than the room the page leaves it, it lies over
        // the toolbar and the panes. On a window 840dp and wider the page makes room for the
        // expanded rail at once, so the panes are resized once rather than on every frame, and the
        // rail grows into the room; on a narrower one the expanded rail opens over the page, which
        // is dimmed, and anything chosen in it closes it.
        Box(
            modifier = Modifier
                .fillMaxSize()
                // The resize cursor while the web panel's edge is dragged, wherever the pointer runs
                .then(panelEdgeCursor?.let { Modifier.pointerHoverIcon(it, overrideDescendants = true) } ?: Modifier)
                .fingersTakeDivider(isBeside = true, middle = { panelEdgeMiddle }, drag = panelEdgeDrag, onHeldChange = { isPanelEdgeHeld = it })
        ) {
            if (showRail) {
                TabRail(
                    uiState = railState,
                    expanded = railExpanded,
                    onToggleExpanded = toggleTabRail,
                    floating = !besidePage,
                    onDismiss = closeTabRailOverlay,
                    onOpenTabSwitcher = {
                        // Opening, the switcher takes the keyboard (its search field)
                        chrome.closeTabRailOverlay(giveFocusBack = chrome.showTabSwitcher)
                        chrome.showTabSwitcher = !chrome.showTabSwitcher
                    },
                    onSelectTab = { tabId ->
                        closeTabRailOverlayForChoice()
                        browserViewModel.selectTab(tabId)
                        closeTabSwitcher()
                    },
                    onCloseTab = browserViewModel::closeTab,
                    onCloseOtherTabs = browserViewModel::closeOtherTabs,
                    onReopenClosedTab = reopenClosedTab?.let { reopen ->
                        {
                            closeTabRailOverlayForChoice()
                            reopen()
                            closeTabSwitcher()
                        }
                    },
                    onAssignTabToPane = { pane, tabId ->
                        closeTabRailOverlay()
                        browserViewModel.assignTabToPane(pane, tabId)
                    },
                    onClosePane = { pane ->
                        closeTabRailOverlay()
                        browserViewModel.closePane(pane)
                    },
                    onSetTabMuted = browserViewModel::setTabMuted,
                    dragState = tabDrag,
                    onDropTab = browserViewModel::dropTabOnPane,
                    onNewTab = {
                        closeTabRailOverlayForChoice()
                        openNewTab()
                    },
                    onOpenBookmark = { url ->
                        closeTabRailOverlayForChoice()
                        browserViewModel.openBookmark(url)
                        closeTabSwitcher()
                    },
                    onOpenBookmarkInNewTab = { url ->
                        closeTabRailOverlayForChoice()
                        browserViewModel.openBookmarkInNewTab(url)
                        closeTabSwitcher()
                    },
                    onRemoveBookmark = browserViewModel::removeBookmark,
                    onRenameFolder = browserViewModel::renameBookmarkFolder,
                    onSetFolderIcon = browserViewModel::setBookmarkFolderIcon,
                    onDeleteFolder = browserViewModel::deleteBookmarkFolder,
                    onShowBookmarks = { folderId ->
                        chrome.bookmarksFolder = folderId
                        chrome.showBookmarks = true
                    },
                    extensions = toolbarExtensions,
                    openPopupExtensionId = extensionsState.activePopup?.extensionId,
                    onTriggerExtensionAction = { id ->
                        closeTabRailOverlay()
                        extensionsViewModel.triggerBrowserAction(id)
                    },
                    onManageExtensions = {
                        closeTabRailOverlay()
                        openExtensions()
                    },
                    extensionButtons = extensionButtons,
                    groupActions = tabGroupActions,
                    workspaces = workspaceRows,
                    workspaceActions = workspaceActions,
                    panelActions = railPanelActions,
                    modifier = Modifier
                        .zIndex(1f)
                        .onFocusChanged {
                            railHasFocus[0] = it.hasFocus
                            if (it.hasFocus) browserViewModel.webPanels.setActive(false)
                        }
                )
            }

            // The web panel: between the rail and the pages, which make room for it at once as they do
            // for the rail, or over them. Always here, so that its page's view is never made anew.
            if (panelPlace != null) {
                if (panelPlace == PanelPlace.COVER && panelCovers && !panelFillsWindow) {
                    WebPanelScrim(onHide = panels::hide, modifier = Modifier.matchParentSize().zIndex(0.15f))
                }
                WebPanelPane(
                    uiState = panelState,
                    place = panelPlace,
                    fillsWindow = panelFillsWindow,
                    hidden = panelHidden,
                    outOfReach = railOverlay,
                    compact = compact,
                    contentFocus = chrome.contentFocus,
                    actions = panelActions,
                    onFocusWebContent = onFocusWebContent,
                    paneViewport = paneViewport,
                    paneOverlay = pageOverlay,
                    modifier = Modifier
                        .zIndex(if (panelHidden) -1f else 0.2f)
                        .then(
                            when {
                                panelFillsWindow -> Modifier.fillMaxSize()
                                panelPlace == PanelPlace.COVER -> Modifier.padding(top = panelTop).fillMaxSize()
                                else -> Modifier.padding(start = railRoom).width(panelWidth.dp + RemDimens.PaneGap).fillMaxHeight()
                            }
                        )
                )
                if (hasPanelEdge && panel != null) {
                    WebPanelEdge(
                        panelId = panel.id,
                        width = panelWidth,
                        drag = panelEdgeDrag,
                        actions = panelActions,
                        isHeldByFinger = isPanelEdgeHeld,
                        onHeldChange = { panelEdgeCursor = it },
                        onLeave = chrome::focusContent,
                        modifier = Modifier
                            .zIndex(0.21f)
                            .padding(start = panelEdgeStart - DividerGrabMargin, top = RemDimens.ToolbarHeight, bottom = 6.dp)
                            .width(RemDimens.PaneGap + DividerGrabMargin * 2)
                            .fillMaxHeight()
                    )
                }
            }

            val pagesOutOfReach = railOverlay || panelCovers
            Row(
                modifier = Modifier
                    .fillMaxSize()
                    // Under the rail drawn over it, the dimmed page and toolbar are out of reach,
                    // as behind a dialog: screen readers don't find them (the scrim's "Close the
                    // tab rail" is beside the rail instead), and the keyboard's Tab and arrows
                    // never move into them (the rail keeps the focus too: TabRail). So it is under a
                    // web panel that covers them.
                    .then(if (pagesOutOfReach) Modifier.clearAndSetSemantics {} else Modifier)
                    .onFocusChanged { if (it.hasFocus) browserViewModel.webPanels.setActive(false) }
                    // (Asked now: what is to have the keyboard next may ask for it as the panel goes)
                    .focusProperties {
                        onEnter = { if (railOverlay || panelCovers && browserViewModel.uiState.value.panels.shown != null) cancelFocusChange() }
                    }
                    .focusGroup()
            ) {
                if (showRail) Spacer(modifier = Modifier.width(railRoom))
                if (panelPlace == PanelPlace.BESIDE && !fullscreen) Spacer(modifier = Modifier.width(panelWidth.dp + RemDimens.PaneGap))
                Column(modifier = Modifier.weight(1f)) {
                    if (!fullscreen) BrowserTopBar(
                        uiState = toolbarState,
                        splitRatios = { browserState.splitRatios },
                        compact = compact,
                        installedExtensions = extensionsState.installedExtensions,
                        addressBarFocusRequester = chrome.addressBarFocusRequester,
                        addressBarPresses = chrome.addressBarPresses,
                        onAddressBarChange = browserViewModel::onAddressBarChange,
                        onAddressBarFocusChange = browserViewModel::onAddressBarFocusChange,
                        onSubmitAddressBar = {
                            chrome.showTabSwitcher = false
                            browserViewModel.submitAddressBar()
                            chrome.focusPage()
                        },
                        onLeaveAddressBar = chrome::focusContent,
                        onBack = { browserViewModel.goBack() },
                        onForward = { browserViewModel.goForward() },
                        onReloadOrStop = { browserViewModel.reloadOrStop() },
                        onHome = { inNewTab ->
                            closeTabSwitcher()
                            val wasTyping = browserState.isAddressBarFocused
                            browserViewModel.goHome(inNewTab = inNewTab)
                            // The typed text is dropped; the keyboard goes to the page
                            if (wasTyping) chrome.focusContent()
                        },
                        onToggleBookmark = browserViewModel::toggleBookmarkForActiveTab,
                        onToggleDesktopMode = { browserViewModel.toggleDesktopMode() },
                        onSelectLayout = browserViewModel::setLayoutMode,
                        onSplit = browserViewModel::splitCurrentTab,
                        onSwapPanes = browserViewModel::swapFocusedPane,
                        onSetSplitPreset = browserViewModel::setSplitPreset,
                        onClosePane = { browserViewModel.closePane() },
                        onToggleLinksBeside = { browserViewModel.toggleLinksBeside() },
                        onNewTab = openNewTab,
                        onCloseActiveTab = closeActiveTab,
                        onOpenTabSwitcher = { chrome.showTabSwitcher = !chrome.showTabSwitcher },
                        onOpenCommandPalette = { chrome.showCommandPalette = true },
                        onOpenBookmarks = { chrome.showBookmarks = true },
                        onOpenDownloads = openDownloads,
                        onOpenHistory = openHistory,
                        onFindInPage = openFindInPage,
                        onPrint = printPage,
                        onShare = sharePage,
                        onCopyCleanLink = copyCleanLink,
                        onSendToDevice = sendToDevice,
                        onAddToHomeScreen = addToHomeScreen,
                        onShowOtherDevices = showOtherDevices,
                        translateButton = translation?.buttonFor(browserState.activeTab) ?: TranslateButton.HIDDEN,
                        translateUnavailable = translateUnavailable,
                        onTranslate = translatePage,
                        onTakeScreenshot = takeScreenshot,
                        onOpenExtensions = openExtensions,
                        onOpenSettings = { openSettings(null) },
                        onTriggerExtensionAction = extensionsViewModel::triggerBrowserAction,
                        onNewTerminal = { openTerminal(TerminalTarget.Picker) },
                        onNewPrivateTab = openNewPrivateTab,
                        onReopenClosedTab = reopenClosedTab,
                        onShowKeyboardShortcuts = onShowKeyboardShortcuts,
                        onClearSiteData = browserViewModel::clearSiteData,
                        onZoom = { change -> browserViewModel.zoomPage(change) },
                        onToggleReader = browserViewModel::toggleReader,
                        inReadingList = readingListEntry != null,
                        onToggleReadingList = toggleReadingList,
                        devTools = devTools?.let { tools ->
                            DevToolsMenuEntry(
                                isOpen = browserState.activeTabId in devToolsOpen,
                                canInspect = { browserState.activeTabId?.let { devToolsViewModel?.canInspect(it) } == true },
                                onToggle = tools::toggle
                            )
                        },
                        webPanels = webPanelsMenu,
                        addressDisplay = terminalAddress,
                        history = history,
                        onNavigateTo = { input ->
                            browserViewModel.navigatePane(browserState.activePaneIndex, input)
                            chrome.focusPage()
                            closeTabSwitcher()
                        },
                        onSelectTab = { tabId ->
                            browserViewModel.selectTab(tabId)
                            closeTabSwitcher()
                        }
                    )

                    Box(modifier = Modifier.weight(1f)) {
                        TiledBrowserGrid(
                            uiState = panesState,
                            compact = compact,
                            // Under a web panel's page that fills the window they are as little to be seen
                            pictureInPicture = pictureInPicture || panelFillsWindow,
                            onFocusPane = browserViewModel::focusPane,
                            onResizeSplit = browserViewModel::setSplitRatio,
                            onCommitSplit = browserViewModel::commitSplitRatios,
                            onResetSplit = browserViewModel::resetSplit,
                            dragState = tabDrag,
                            onReloadPane = browserViewModel::reloadOrStop,
                            contentFocus = chrome.contentFocus,
                            devTools = paneDevTools,
                            onFocusWebContent = onFocusWebContent,
                            internalPage = { tab, pageModifier ->
                                if (tab.isTerminal && terminalViewModel != null) {
                                    TerminalPage(
                                        tab = tab,
                                        terminal = terminalViewModel,
                                        isInFront = browserState.activeTabId == tab.id && !chrome.isOverPanes && !panelCovers,
                                        isActive = browserState.activeTabId == tab.id && !browserState.isAddressBarFocused &&
                                            !chrome.isAddressBarAwaitingFocus && !chrome.isOverPanes && !browserState.panels.isActive,
                                        onChooseTarget = { target -> browserViewModel.showTerminalTarget(tab.id, target) },
                                        onOpenSettings = { openSettings(SettingsSection.TERMINAL) },
                                        modifier = pageModifier,
                                        cursorColor = terminalCursorColor(
                                            context,
                                            browserState.settings.accent,
                                            browserState.settings.useSystemColors
                                        ),
                                        onTouchSelection = { end ->
                                            if (end != null) terminalTouchSelections[tab.id] = end else terminalTouchSelections.remove(tab.id)
                                        }
                                    )
                                } else {
                                SettingsPage(
                                    section = SettingsSection.fromUrl(tab.url),
                                    onSelectSection = { section ->
                                        if (section == SettingsSection.EXTENSIONS) extensionsViewModel.refreshInstalled()
                                        browserViewModel.showSettingsSection(tab.id, section)
                                    },
                                    settings = browserState.settings,
                                    versionName = versionName,
                                    extensionsState = extensionsState,
                                    downloadsState = downloadsState,
                                    downloadLocation = downloadsViewModel.locationLabel,
                                    canShowDownloadFolder = downloadsViewModel.canShowFolder,
                                    actions = settingsActions,
                                    extensionActions = extensionActions,
                                    downloadActions = downloadActions,
                                    modifier = pageModifier,
                                    history = history,
                                    historyActions = historyActions,
                                    closedTabs = closedTabs,
                                    updates = updates?.value,
                                    updateActions = updateActions,
                                    defaultBrowser = defaultBrowser,
                                    terminal = terminalState,
                                    terminalActions = terminalActions,
                                    sync = syncState,
                                    syncActions = syncActions,
                                    translation = translation,
                                    translationActions = translationActions,
                                    sitePermissions = sitePermissions,
                                    sitePermissionActions = sitePermissionActions,
                                    passwords = passwordSettings
                                )
                                }
                            },
                            paneViewport = paneViewport,
                            paneOverlay = pageOverlay
                        )

                        if (chrome.showTabSwitcher && !fullscreen) {
                            CaptureRegionLifetime(chrome.screenCapture, CaptureRegions.TAB_SWITCHER)
                            val stillBackPreview = rememberReduceMotion()
                            TabSwitcher(
                                uiState = browserState,
                                framed = !compact,
                                onSelectTab = { tabId ->
                                    browserViewModel.selectTab(tabId)
                                    closeTabSwitcher()
                                },
                                onCloseTab = browserViewModel::closeTab,
                                onNewTab = openNewTab,
                                onCloseOtherTabs = browserViewModel::closeOtherTabs,
                                onSetTabMuted = browserViewModel::setTabMuted,
                                onReopenClosedTab = reopenClosedTab?.let { reopen ->
                                    {
                                        reopen()
                                        closeTabSwitcher()
                                    }
                                },
                                onDismiss = closeTabSwitcher,
                                onSearchFocusChange = { chrome.isTabSearchFocused = it },
                                searchFocusRequests = chrome.tabSearchFocusRequests,
                                groupActions = tabGroupActions,
                                workspaces = workspaceRows,
                                workspaceActions = workspaceActions,
                                webPanels = webPanelsMenu.takeIf { compact },
                                modifier = (if (compact) Modifier else Modifier.padding(end = 6.dp, bottom = 6.dp))
                                    // Over the panes: a click on the screenshot overlay there takes the switcher
                                    .reportCaptureRegion(chrome.screenCapture, CaptureRegions.TAB_SWITCHER, layer = 1)
                                    // A Back gesture shrinks it towards 90% and lets the pages show
                                    // through, as Material's predictive back does for a full-screen
                                    // surface. Read while drawing, so the gesture only redraws it.
                                    .graphicsLayer {
                                        val progress = if (stillBackPreview) 0f else chrome.tabSwitcherBack
                                        scaleX = 1f - TAB_SWITCHER_BACK_SHRINK * progress
                                        scaleY = scaleX
                                        alpha = 1f - TAB_SWITCHER_BACK_FADE * progress
                                    }
                            )
                        }
                    }
                }
            }
            // Over the page and the toolbar, under the rail
            TabRailScrim(
                visible = railOverlay,
                onDismiss = closeTabRailOverlay,
                modifier = Modifier
                    .matchParentSize()
                    .zIndex(0.5f)
            )

            // The notices over the bottom of the window, over the rail too. While the rail is open
            // over the page they are part of the page under it: under the scrim, so dimmed and out
            // of a click's reach, and hidden from screen readers as the page is.
            if (!pictureInPicture) Column(
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .zIndex(if (railOverlay) 0.25f else 2f)
                    .then(if (railOverlay) Modifier.clearAndSetSemantics {} else Modifier),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                // Stays until answered, which is at most once per version; it waits out a fullscreen video
                UpdateNoticeBar(
                    update = updateNotice?.takeUnless { fullscreen },
                    onUpdate = {
                        updatesViewModel?.acceptNotice()
                        openSettings(SettingsSection.ABOUT)
                    },
                    onDismiss = { updatesViewModel?.dismissNotice() }
                )
                // Over the page, never in its way for long: it leaves by itself after a few seconds
                DownloadNoticeBar(
                    notice = downloadNotice,
                    message = downloadMessage,
                    onOpen = openDownload,
                    onShowDownloads = openDownloads,
                    onDismiss = {
                        downloadsViewModel.dismissNotice()
                        downloadsViewModel.clearMessage()
                    }
                )
                VideoNoticeBar(notice = videoNotice, onDismiss = browserViewModel::dismissVideoNotice)
                // That a script has stopped is said until its tools are seen, or gone
                val isSeen = devToolsNotice?.tabId?.let { it !in devToolsOpen || (!fullscreen && it in browserState.paneTabIds) } == true
                LaunchedEffect(devToolsNotice, isSeen) { if (isSeen) devToolsNotice?.let { devToolsViewModel?.dismiss(it) } }
                DevToolsNoticeBar(
                    notice = devToolsNotice?.takeUnless { isSeen },
                    onShow = { tabId -> devTools?.goTo(tabId) },
                    onDismiss = { devToolsNotice?.let { devToolsViewModel?.dismiss(it) } }
                )
                // Leaves by itself after a few seconds, as the download notice does
                SiteDataNoticeBar(notice = siteDataNotice, onDismiss = browserViewModel::dismissSiteDataNotice)
                ReaderFailureBar(failure = readerFailure, onDismiss = browserViewModel::dismissReaderFailure)
                // The open list shows it itself, being in front of the window
                ReadingListNoticeBar(
                    notice = readingListNotice?.takeUnless { chrome.showBookmarks },
                    onShow = {
                        readingListViewModel?.dismissNotice()
                        chrome.openReadingList()
                    },
                    onUndo = { readingListViewModel?.undoRemove() },
                    onDismiss = { readingListViewModel?.dismissNotice() }
                )
                SyncNoticeBar(
                    notice = syncNotice,
                    onShow = { tabId ->
                        syncViewModel?.dismissNotice()
                        if (browserViewModel.showTab(tabId) != null) chrome.makeWayForPage()
                    },
                    onDismiss = { syncViewModel?.dismissNotice() }
                )
                TranslationNoticeBar(message = translation?.notice, onDismiss = { translationViewModel?.dismissNotice() })
                HomeScreenNoticeBar(result = homeScreenResult, onDismiss = { homeScreenResult = null })
                WebPanelNoticeBar(
                    notice = webPanelNotice,
                    onUndo = browserViewModel.webPanels::undoRemoval,
                    onOpenAsTab = {
                        browserViewModel.webPanels.dismissNotice()
                        browserViewModel.uiState.value.panels.shownId?.let(panels::openAsTab)
                    },
                    onDismiss = browserViewModel.webPanels::dismissNotice
                )
                PasswordNoticeBar(notice = passwords?.notice, onDismiss = { passwordsViewModel?.dismissNotice() })
                val capture = chrome.screenCapture
                ScreenshotNoticeBar(
                    notice = capture.notice,
                    onDismiss = capture::dismissNotice,
                    takingWholePage = capture.phase == ScreenCaptureState.Phase.CAPTURING && capture.wholePageTabId != null,
                    onCancelWholePage = capture::cancelWholePage,
                    saving = capture.notice?.let(capture::isSaving) == true,
                    onSave = {
                        if (capture.startSaving()) noticeScope.launch { capture.finishSaving(onSaveScreenshot()) }
                    }
                )
            }
        }

        TabDragGhost(dragState = tabDrag, tabs = browserState.tabs, groups = browserState.tabGroups)

        extensionsState.activePopup?.takeUnless { pictureInPicture }?.let { popup ->
            // A dialog of its own for each popup: one opened in place of another gets its own
            // page view, on its own session
            key(popup.sessionId) {
                ExtensionPopupDialog(
                    popup = popup,
                    icon = extensionsState.installedExtensions.firstOrNull { it.id == popup.extensionId }?.icon,
                    // Beside the extension buttons when the rail shows them, like a toolbar popup
                    anchorToRail = !compact,
                    railWidth = railRoom,
                    onDismiss = extensionsViewModel::dismissPopup,
                    popupContent = extensionPopupContent,
                    buttonTargets = extensionButtons,
                    onShown = { extensionsViewModel.popupShown(popup.sessionId) }
                )
            }
        }
    }
    }

    // Over everything else in the window, the chrome included
    val screenCapture = chrome.screenCapture
    when (screenCapture.phase) {
        ScreenCaptureState.Phase.SELECTING -> ScreenCaptureOverlay(
            state = screenCapture,
            focusedRegionKey = if (chrome.showTabSwitcher && !fullscreen) {
                CaptureRegions.TAB_SWITCHER
            } else {
                browserState.activePageId?.let(CaptureRegions::pane)
            },
            wholePageKeys = wholePageKeys
        )
        // The engine draws the page by itself: nothing of the window is copied, so the notice
        // can say meanwhile that it is being taken
        ScreenCaptureState.Phase.CAPTURING -> screenCapture.wholePageTabId?.let { tabId ->
            val generation = screenCapture.generation
            LaunchedEffect(generation) {
                // A long page takes a while to draw and encode. Given up on after that, or when
                // the notice's Cancel leaves this phase, which cancels the copy too.
                val result = withTimeoutOrNull(WHOLE_PAGE_TIMEOUT_MILLIS) { onCaptureWholePage(tabId) }
                    ?: ScreenshotResult.Failed
                screenCapture.finish(result, generation)
            }
        } ?: screenCapture.area?.let { area ->
            val generation = screenCapture.generation
            LaunchedEffect(generation) {
                // The overlay left with this phase. Two frames make sure the window has drawn
                // without it; the copy itself then waits for the next frame to be handed over.
                withFrameNanos { }
                withFrameNanos { }
                // Given up on after a while, which cancels the copy too: it frees its pictures and
                // can't reach the clipboard later
                val result = withTimeoutOrNull(SCREENSHOT_TIMEOUT_MILLIS) { onCaptureScreen(area) }
                    ?: ScreenshotResult.Failed
                screenCapture.finish(result, generation)
            }
        }
        ScreenCaptureState.Phase.IDLE -> Unit
    }
    // Composed after every other Back handler but the keyboard's, so it comes next while the
    // overlay is up
    BackHandler(enabled = screenCapture.isSelecting, onBack = screenCapture::cancel)
    // The keyboard goes back to whatever had it when the overlay came up: noted before the overlay
    // takes the focus (a frame later), given back once it has gone, however it went
    val focusBeforeCapture = remember { arrayOfNulls<FocusBeforeCapture>(1) }
    LaunchedEffect(screenCapture.isSelecting) {
        if (screenCapture.isSelecting) {
            focusBeforeCapture[0] = noteFocus()
            return@LaunchedEffect
        }
        val before = focusBeforeCapture[0] ?: return@LaunchedEffect
        focusBeforeCapture[0] = null
        // The overlay has left the screen, and its focus with it
        withFrameNanos { }
        giveFocusBack(before)
    }
    // Last of the Back handlers, so it comes before all of them while the keyboard is up. Every
    // other handler's enabled condition is in anotherBackHandlerOn: a new handler belongs there too.
    KeyboardFirstBackHandler(
        keyboardUp = keyboardUp,
        anotherBackHandlerOn = backAtRootStays || pageBackOn || devToolsBackOn || panelBackOn || chrome.showTabSwitcher || fullscreen ||
            findBarBackOn || terminalTouchSelectionOn || chrome.tabRailOverlayOpen || screenCapture.isSelecting
    )

    // The dialogs below have windows of their own, which would cover the small one
    if (!pictureInPicture) OwnScope {
    val narrowerSide = windowNarrowerSideDp()
    // The commands of the palette (Ctrl+K) and Go to address (Ctrl+G), and the saved SSH hosts
    // both connect to: built here only, when one of them is open
    fun paletteCommands(): List<PaletteCommand> {
        val isSplit = browserState.isSplit
        return listOfNotNull(
            // Neither is offered by Go to address: one would drop what was typed there, the other
            // would only open it again
            PaletteCommand("search", "Search the web", Icons.Outlined.Search, BrowserShortcut.FOCUS_ADDRESS_BAR, inGoToAddress = false) {
                chrome.focusAddressBar()
            },
            PaletteCommand(
                "go_to_address", "Go to address…", Icons.Outlined.Language, BrowserShortcut.GO_TO_ADDRESS,
                keywords = listOf("url"), inGoToAddress = false
            ) {
                chrome.toggleGoToAddress()
            },
            PaletteCommand("switch_tab", "Switch to tab…", Icons.Outlined.Tab, keywords = listOf("tabs")) {
                browserViewModel.exitFullscreen()
                chrome.showTabSwitcher = true
            },
            PaletteCommand(
                id = "split_view",
                label = if (isSplit) "Exit split view" else "Split view",
                icon = Icons.AutoMirrored.Outlined.ViewSidebar,
                shortcut = BrowserShortcut.TOGGLE_SPLIT_VIEW,
                promotable = false,
                action = toggleSplitView
            ),
            browserState.activeTab?.takeUnless { it.isInternalPage }?.let { tab ->
                PaletteCommand(
                    "links_beside", LINKS_BESIDE_LABEL, LinksBesideIcon,
                    promotedBy = listOf("links beside"), isOn = tab.opensLinksBeside
                ) {
                    browserViewModel.toggleLinksBeside()
                }
            },
            // Only with the rail on screen: a phone-sized window has none
            if (railShown) {
                PaletteCommand(
                    id = "tab_rail",
                    label = if (railExpandedNow) "Collapse tab rail" else "Expand tab rail",
                    icon = if (railExpandedNow) Icons.AutoMirrored.Outlined.MenuOpen else Icons.Outlined.Menu,
                    keywords = listOf("titles", "sidebar", "vertical", "tabs"),
                    promotable = false,
                    action = toggleTabRail
                )
            } else {
                null
            },
            PaletteCommand("new_tab", "New tab", Icons.Outlined.Add, BrowserShortcut.NEW_TAB, action = openNewTab),
            PaletteCommand(
                "new_private_tab", "New private tab", PrivateTabIcon, BrowserShortcut.NEW_PRIVATE_TAB,
                keywords = listOf("incognito"), action = openNewPrivateTab
            ),
            reopenClosedTab?.let {
                PaletteCommand(
                    "reopen_closed_tab", "Reopen closed tab", Icons.AutoMirrored.Outlined.Undo, BrowserShortcut.REOPEN_CLOSED_TAB,
                    keywords = listOf("undo", "restore"), promotable = false, action = it
                )
            },
            PaletteCommand(
                "new_terminal", "New terminal", Icons.Outlined.Terminal, BrowserShortcut.NEW_TERMINAL,
                keywords = listOf("terminal", "ssh", "shell", "console")
            ) {
                openTerminal(TerminalTarget.Picker)
            },
            PaletteCommand("close_tab", "Close tab", Icons.Outlined.Close, BrowserShortcut.CLOSE_TAB, promotable = false, action = closeActiveTab),
            PaletteCommand("bookmarks", "Bookmarks", Icons.Outlined.StarBorder, keywords = listOf("favourites", "favorites")) {
                chrome.showBookmarks = true
            },
            readingListViewModel?.let {
                PaletteCommand(
                    "reading_list", "Reading list", Icons.AutoMirrored.Outlined.MenuBook,
                    keywords = listOf("read later", "saved"), action = chrome::openReadingList
                )
            },
            toggleReadingList?.let { toggle ->
                PaletteCommand(
                    "read_later",
                    if (readingListEntry != null) "Remove from reading list" else "Add to reading list",
                    Icons.AutoMirrored.Outlined.MenuBook,
                    keywords = listOf("read later", "save"),
                    promotable = false,
                    action = toggle
                )
            },
            PaletteCommand("find_in_page", "Find in page", Icons.Outlined.FindInPage, BrowserShortcut.FIND_IN_PAGE, action = panels::findInPage),
            PaletteCommand("print", "Print…", Icons.Outlined.Print, BrowserShortcut.PRINT, keywords = listOf("pdf"), action = panels::printPage),
            translatePage?.takeIf { translateUnavailable == null }?.let { translate ->
                PaletteCommand("translate", "Translate page…", Icons.Outlined.Translate, keywords = listOf("language"), promotable = false, action = translate)
            },
            PaletteCommand(
                "reader",
                if (browserState.activeTab?.showsReader == true) "Close reader view" else "Reader view",
                Icons.AutoMirrored.Outlined.ChromeReaderMode,
                BrowserShortcut.READER_VIEW,
                keywords = listOf("article"),
                action = browserViewModel::toggleReader
            ).takeIf { browserState.activeTab?.let { it.isWebPage && it.reader != ReaderState.NONE } == true },
            sharePage?.let { share ->
                PaletteCommand("share", "Share page…", Icons.Outlined.Share, keywords = listOf("send", "link"), promotable = false, action = share)
            },
            sendToDevice?.let { send ->
                PaletteCommand("send_to_device", "Send to your device…", Icons.Outlined.Devices, keywords = listOf("sync", "phone", "laptop"), promotable = false, action = send)
            },
            addToHomeScreen?.let { add ->
                PaletteCommand(
                    "home_screen", "Add to Home screen…", Icons.AutoMirrored.Outlined.AddToHomeScreen,
                    keywords = listOf("shortcut", "launcher", "install"), promotable = false, action = add
                )
            },
            showOtherDevices?.let { show ->
                PaletteCommand("other_devices", "Tabs on other devices", Icons.Outlined.Sync, keywords = listOf("sync", "phone", "laptop"), promotable = false, action = show)
            },
            PaletteCommand(
                "screenshot", "Take screenshot", Icons.Outlined.ScreenshotMonitor, BrowserShortcut.SCREENSHOT,
                keywords = listOf("screenshot", "capture", "snip"), action = takeScreenshot
            ),
            // Only for a web page in the focused pane, straight to the clipboard without the overlay
            browserState.activeTab?.takeIf { CaptureRegions.pane(it.id) in wholePageKeys }?.let { tab ->
                PaletteCommand(
                    "whole_page_screenshot", "Screenshot whole page", Icons.Outlined.Height,
                    keywords = listOf("capture", "full", "long", "scrolling")
                ) {
                    chrome.screenCapture.captureWholePage(tab.id)
                }
            },
            PaletteCommand(
                "history", "History", Icons.Outlined.History, BrowserShortcut.OPEN_HISTORY,
                keywords = listOf("recent"), action = openHistory
            ),
            PaletteCommand(
                "downloads", "Downloads", Icons.Outlined.FileDownload, BrowserShortcut.OPEN_DOWNLOADS,
                keywords = listOf("files"), action = openDownloads
            ),
            PaletteCommand("extensions", "Extensions", Icons.Outlined.Extension, keywords = listOf("addons"), action = openExtensions),
            PaletteCommand("site_permissions", "Site permissions", Icons.Outlined.Tune, action = openSitePermissions),
            if (passwordSettings != null) {
                PaletteCommand(
                    "passwords", "Passwords", Icons.Outlined.Key,
                    keywords = listOf("logins", "sign in", "username"), action = openPasswords
                )
            } else {
                null
            },
            // As in the More menu: only worth offering when there is a keyboard to press them on
            if (hasKeyboard) {
                PaletteCommand(
                    "keyboard_shortcuts", "Keyboard shortcuts", Icons.Outlined.Keyboard,
                    keywords = listOf("keys", "help"), action = onShowKeyboardShortcuts
                )
            } else {
                null
            },
            changeShortcutsCommand { openSettings(SettingsSection.SHORTCUTS) }.takeIf { hasKeyboard },
            PaletteCommand(
                "settings", "Open settings", Icons.Outlined.Settings, BrowserShortcut.OPEN_SETTINGS,
                keywords = listOf("preferences", "options")
            ) {
                openSettings(null)
            }
        ) + devTools?.let(::devToolsCommands).orEmpty() + tabGroupCommands(browserState, tabGroupActions) + workspaceCommands(browserState, workspaceActions) +
            webPanelCommands(browserState, panels) + interfaceSizeCommands(browserState.settings.interfaceSize, narrowerSide, browserViewModel::setInterfaceSize)
    }
    fun paletteHosts(): List<PaletteHost> = terminalState?.hosts.orEmpty().map { host ->
        PaletteHost(id = host.id, name = host.label, address = host.address) {
            openTerminal(TerminalTarget.SavedHost(host.id))
        }
    }

    if (chrome.showCommandPalette) CompositionLocalProvider(LocalTerminalInFront provides terminalInFront) {
        CommandPalette(
            commands = paletteCommands(),
            tabs = browserState.tabs,
            history = history,
            hosts = paletteHosts(),
            otherWorkspaces = browserState.otherWorkspaceNames,
            onNavigate = { input ->
                browserViewModel.navigatePane(browserState.activePaneIndex, input)
                chrome.focusPage()
                closeTabSwitcher()
            },
            onSelectTab = { tabId ->
                browserViewModel.selectTab(tabId)
                closeTabSwitcher()
            },
            onDismiss = { chrome.showCommandPalette = false },
            onEnterTaken = { chrome.swallowNextEnterUp = true }
        )
    }

    if (chrome.showGoToAddress) CompositionLocalProvider(LocalTerminalInFront provides terminalInFront) {
        val tab = browserState.activeTab
        // The window's own width (a freeform window included), without the system bars up to
        // Android 14 (see screenSizeDp)
        val windowIsCompact = WindowWidthClass.of(screenSizeDp().width) == WindowWidthClass.Compact
        GoToAddressDialog(
            currentAddress = tab?.takeUnless { it.isNewTabPage || it.isInternalPage }?.url.orEmpty(),
            tabs = browserState.tabs,
            history = history,
            compact = windowIsCompact,
            commands = paletteCommands(),
            hosts = paletteHosts(),
            otherWorkspaces = browserState.otherWorkspaceNames,
            onNavigate = { input ->
                browserViewModel.navigatePane(browserState.activePaneIndex, input)
                chrome.focusPage()
                closeTabSwitcher()
            },
            onNavigateInNewTab = { input ->
                val inPrivate = browserViewModel.uiState.value.activeTab?.isPrivate == true
                browserViewModel.openNewTab(isPrivate = inPrivate)
                browserViewModel.navigatePane(browserViewModel.uiState.value.activePaneIndex, input)
                closeTabSwitcher()
            },
            onSelectTab = { tabId ->
                browserViewModel.selectTab(tabId)
                closeTabSwitcher()
            },
            onKeyTaken = chrome.takenKeys::take,
            onDismiss = chrome::closeGoToAddress
        )
    }

    chrome.tabGroupEdit?.let { edit ->
        // A new group's colour is chosen beside those of its tab's workspace
        val home = (edit as? TabGroupEdit.New)?.let { new -> browserState.groupedTabs.tab(new.tabId)?.workspaceId }
        TabGroupEditor(
            edit = edit,
            content = if (home != null) browserState.contentOf(home) else browserState.groupedTabs,
            onCreate = browserViewModel::createTabGroup,
            onRename = browserViewModel::renameTabGroup,
            onRecolour = browserViewModel::setTabGroupColor,
            onDismiss = { chrome.tabGroupEdit = null },
            onEnterTaken = { chrome.swallowNextEnterUp = true }
        )
    }

    chrome.workspaceEdit?.let { edit ->
        WorkspaceDialog(
            edit = edit,
            state = browserState,
            onCreate = { name, iconKey, moving ->
                browserViewModel.createWorkspace(
                    name = name,
                    iconKey = iconKey,
                    tabId = (moving as? WorkspaceMove.Tab)?.tabId,
                    groupId = (moving as? WorkspaceMove.Group)?.groupId
                )
                // It is in front now, with a start page: shown as a new tab is
                if (moving == null) {
                    closeTabRailOverlayForChoice()
                    chrome.showTabSwitcher = false
                    if (hasKeyboard) chrome.focusAddressBar()
                }
            },
            onRename = browserViewModel::renameWorkspace,
            onSetIcon = browserViewModel::setWorkspaceIcon,
            onDelete = workspaceActions::delete,
            onDismiss = { chrome.workspaceEdit = null },
            onEnterTaken = { chrome.swallowNextEnterUp = true }
        )
    }

    // It is about one tab's page, and goes when another tab comes to the front, from another app say
    LaunchedEffect(browserState.activeTabId) {
        if (translation?.dialog?.let { it.tabId != browserState.activeTabId } == true) translationActions.onCloseDialog()
    }
    translation?.takeIf { it.dialog != null }?.let { TranslateDialog(state = it, actions = translationActions) }

    // Here, not in the section: two panes can both show it
    savedPasswordsViewModel?.takeUnless { pictureInPicture }?.let { SavedPasswordDialogs(it, syncsPasswords) }

    chrome.pageToSend?.let { page ->
        SendToDeviceDialog(
            devices = otherDevices,
            onSend = { device ->
                chrome.pageToSend = null
                syncViewModel?.sendPage(device.id, page.url, page.title)
            },
            onDismiss = { chrome.pageToSend = null }
        )
    }

    if (chrome.showAddPanel) {
        val pageHere = browserState.activeTab?.takeIf(WebPanels::canHold)?.url?.takeIf { browserState.panels.at(it) == null }
        AddWebPanelDialog(
            address = pageHere.orEmpty(),
            onAdd = panels::addTyped,
            onEnterTaken = { chrome.swallowNextEnterUp = true },
            onDismiss = { chrome.showAddPanel = false }
        )
    }

    if (homeScreen != null) chrome.pageForHomeScreen?.let { page ->
        HomeScreenDialog(
            page = page,
            homeScreen = homeScreen,
            onDone = { result ->
                chrome.pageForHomeScreen = null
                homeScreenResult = result
            },
            onEnterTaken = { chrome.swallowNextEnterUp = true },
            onDismiss = { chrome.pageForHomeScreen = null }
        )
    }

    val bookmarkFiles = rememberBookmarkFiles(
        export = browserViewModel::exportBookmarks,
        import = browserViewModel::importBookmarks,
        undoImport = browserViewModel::undoBookmarkImport
    )
    if (chrome.showBookmarks) {
        // What it said last goes with it, also when a page from outside closes it
        DisposableEffect(Unit) { onDispose { bookmarkFiles.clearMessage() } }
        BookmarksDialog(
            bookmarks = browserState.bookmarks,
            onOpenBookmark = { url ->
                browserViewModel.openBookmark(url)
                closeTabSwitcher()
            },
            onRemoveBookmark = browserViewModel::removeBookmark,
            onDismiss = chrome::closeBookmarks,
            files = bookmarkFiles,
            atFolderId = chrome.bookmarksFolder,
            onOpenBookmarkInNewTab = { url ->
                browserViewModel.openBookmarkInNewTab(url)
                closeTabSwitcher()
            },
            folders = browserState.bookmarkFolders,
            onCreateFolder = { name, icon, bookmarkId ->
                browserViewModel.createBookmarkFolder(name, icon, bookmarkId)
            },
            onMoveBookmark = browserViewModel::moveBookmarkToFolder,
            onRenameFolder = browserViewModel::renameBookmarkFolder,
            onSetFolderIcon = browserViewModel::setBookmarkFolderIcon,
            onDeleteFolder = browserViewModel::deleteBookmarkFolder,
            readingList = readingListViewModel?.let { list ->
                // Kept, so not for a page that opens in a private tab
                val markRead = { entry: ReadingListEntry ->
                    if (browserState.activeTab?.isPrivate != true) list.setRead(entry.id, true)
                }
                ReadingListSection(
                    entries = readingList,
                    onOpen = { entry ->
                        markRead(entry)
                        browserViewModel.openBookmark(entry.url, inAnyWorkspace = true)
                        closeTabSwitcher()
                    },
                    onOpenInNewTab = { entry ->
                        markRead(entry)
                        browserViewModel.openBookmarkInNewTab(entry.url)
                        closeTabSwitcher()
                    },
                    onSetRead = list::setRead,
                    onRemove = list::remove,
                    notice = {
                        ReadingListNoticeBar(
                            notice = readingListNotice,
                            onShow = null,
                            onUndo = list::undoRemove,
                            onDismiss = list::dismissNotice
                        )
                    }
                )
            },
            showReadingListFirst = chrome.readingListFirst
        )
    }

    // A page laid out for printing: saved as a PDF or sent to a printer from RemBrowse's own screen.
    // Under a page's own dialogs, which a page may open once its print is under way.
    printPreview?.let { preview ->
        key(preview.serial) {
            PrintScreen(
                preview = preview,
                onSaveAsPdf = browserViewModel::savePrintPreviewAsPdf,
                onPrint = { jobName ->
                    sendPdfToPrinter(context, browserViewModel.takePrintPreviewForPrinter(), jobName)
                },
                onCancel = browserViewModel::dismissPrintPreview,
                onEnterTaken = { chrome.swallowNextEnterUp = true }
            )
        }
    }

    browserState.visiblePrompt?.let { prompt ->
        if (prompt is PagePrompt.FilePicker) {
            // An upload button: the system file picker answers it, once per request
            LaunchedEffect(prompt.id) { onPickFiles(prompt) }
            return@let
        }
        if (prompt is PagePrompt.Share) {
            // Likewise the share sheet
            LaunchedEffect(prompt.id) { onShareForPage(prompt) }
            return@let
        }
        val origin = browserState.page(prompt.tabId)
            ?.let { UrlResolver.extractDisplayHost(it.url) }
            ?.takeIf { it.isNotBlank() }
            ?: "This page"
        PagePromptDialog(
            prompt = prompt,
            originLabel = origin,
            onResolved = { browserViewModel.resolvePrompt(prompt.id) }
        )
    }

    pendingDownload?.let { request ->
        DownloadPromptDialog(request = request, onDecision = downloadsViewModel::answerPendingRequest)
    }

    extensionsState.pendingPrompt?.let { prompt ->
        ExtensionInstallPromptDialog(
            prompt = prompt,
            // The dialog answers the prompt it shows, not whichever is on show by then
            onDecision = { allow, shareTechnicalData ->
                extensionsViewModel.respondToInstallPrompt(prompt, allow, shareTechnicalData)
            }
        )
    }
    }
}

/**
 * Draws [content] in a scope of its own: when something only it reads changes, it alone is drawn
 * again, and to the compiler it is a method of its own. The screen's is one of the largest there are,
 * and the release build can't go on growing it (buildSrc's DexRegisters).
 */
@Composable
private fun OwnScope(content: @Composable () -> Unit) {
    content()
}

/** A screenshot that hasn't come back by then (the engine never answered) is given up. */
private const val SCREENSHOT_TIMEOUT_MILLIS = 10_000L

/** A whole page takes longer: the engine draws all of it, and up to 64 megapixels are encoded. */
private const val WHOLE_PAGE_TIMEOUT_MILLIS = 60_000L


/** How much the tab switcher shrinks and fades at the end of a Back gesture (to 90%, 70% opaque). */
internal const val TAB_SWITCHER_BACK_SHRINK = 0.1f
internal const val TAB_SWITCHER_BACK_FADE = 0.3f

/**
 * A keyboard that comes back up this soon after Back put it away is taken for one that hiding
 * didn't put away (an editor that asks for it again at once), so Back doesn't keep hiding it.
 */
internal const val KEYBOARD_BACK_AGAIN_MILLIS = 1_000L

/**
 * Back while the on-screen keyboard is up ([keyboardUp]: its inset reads as up) and another
 * Back handler of the window is on ([anotherBackHandlerOn]) puts the keyboard away and does nothing
 * else, as the keyboard's own Back would; the next Back goes on to the other handlers, in their
 * usual order.
 *
 * With predictive back on, Android gives Back to the newest callback, and the window's (Compose's
 * handlers, as one) can be newer than the keyboard's: a page that gains history as you type, or a
 * handler that is turned on meanwhile, took Back before the keyboard went. This one comes before
 * every other handler of the window instead: it is composed after them, and it only enters the
 * composition when the keyboard comes up, so it is always the newest one then (the dispatcher hands
 * Back to the newest enabled handler, and a handler's place is set once, when it enters the
 * composition: turning handlers off and on, as the window going to the background and coming back
 * does to all of them, never moves one).
 *
 * It stays off while no other handler is on: the window then has no callback with Android at all,
 * as there is nothing for it to do, and the keyboard app gets Back as it always did, which closes
 * its own panels (emoji, GIFs, the clipboard) before the keyboard, with Android's own animation. The
 * window's one callback is registered when its first handler turns on, and if that is while the
 * keyboard is up it comes before the keyboard app's: then this one is on, and takes that Back.
 *
 * Its one press is used up whether or not the keyboard went: a keyboard inset that reads "up" with
 * no keyboard on screen, which hiding can't clear (Gboard's toolbar for a physical keyboard is a
 * suspect), must not leave Back hiding nothing for ever. It is ready again once the keyboard has
 * gone and comes back, unless that is straight away ([KEYBOARD_BACK_AGAIN_MILLIS]).
 */
@Composable
private fun KeyboardFirstBackHandler(keyboardUp: Boolean, anotherBackHandlerOn: Boolean) {
    val view = LocalView.current
    // This keyboard has had its Back
    var used by remember { mutableStateOf(false) }
    // When it last put the keyboard away, or -1
    val hiddenAt = remember { longArrayOf(-1L) }
    LaunchedEffect(keyboardUp) {
        val backAgainAtOnce = hiddenAt[0] >= 0 && SystemClock.uptimeMillis() - hiddenAt[0] < KEYBOARD_BACK_AGAIN_MILLIS
        used = keyboardUp && (used || backAgainAtOnce)
    }
    // Composed when the keyboard comes up, so it is the newest handler, and on only while it has
    // to come before another one
    if (keyboardUp && !used) {
        BackHandler(enabled = anotherBackHandlerOn) {
            used = true
            hiddenAt[0] = SystemClock.uptimeMillis()
            view.hideSoftKeyboard()
        }
    }
}

/**
 * The [part] of the state that one area of the screen draws from. An equal part stays the instance
 * it was, so Compose skips the area; that takes naming the policy, as without one every new
 * instance would count as a change.
 */
@Composable
internal fun State<BrowserUiState>.rememberPart(part: (BrowserUiState) -> BrowserUiState): State<BrowserUiState> =
    remember(this) { derivedStateOf(structuralEqualityPolicy()) { part(value) } }

/**
 * What the window's content keeps clear of: as [WindowInsets.safeDrawing], but with the room for the
 * on-screen keyboard made in one step, as soon as it comes or goes. Following its slide laid out
 * everything again on every frame, the web page included, which hears of each new size.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun contentInsets(): WindowInsets =
    WindowInsets.systemBars.union(WindowInsets.displayCutout).union(WindowInsets.imeAnimationTarget)

/** Whether what has the keyboard in this window takes text: a field of RemBrowse's or of a page, or a terminal. */
private val View.isTypedInto: Boolean
    get() = context.getSystemService(InputMethodManager::class.java)?.isAcceptingText == true

/** Asks Android to put the on-screen keyboard (or a keyboard app's toolbar) away from [this]'s window. */
internal fun View.hideSoftKeyboard() {
    val window = context.findActivity()?.window ?: return
    WindowCompat.getInsetsController(window, this).hide(WindowInsetsCompat.Type.ime())
}

private fun Context.findActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return null
}
