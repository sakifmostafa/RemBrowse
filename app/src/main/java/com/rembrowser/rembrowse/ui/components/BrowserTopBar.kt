package com.rembrowser.rembrowse.ui.components

import android.content.res.Configuration
import androidx.compose.animation.animateColorAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.AddToHomeScreen
import androidx.compose.material.icons.automirrored.outlined.ArrowBack
import androidx.compose.material.icons.automirrored.outlined.ArrowForward
import androidx.compose.material.icons.automirrored.outlined.ChromeReaderMode
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material.icons.automirrored.outlined.ManageSearch
import androidx.compose.material.icons.automirrored.outlined.Undo
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.automirrored.outlined.ViewSidebar
import androidx.compose.material.icons.filled.Star
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Build
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.Cookie
import androidx.compose.material.icons.outlined.DesktopWindows
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.FindInPage
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Lock
import androidx.compose.material.icons.outlined.LockOpen
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Print
import androidx.compose.material.icons.outlined.Refresh
import androidx.compose.material.icons.outlined.Remove
import androidx.compose.material.icons.outlined.ScreenshotMonitor
import androidx.compose.material.icons.outlined.LibraryAdd
import androidx.compose.material.icons.outlined.Link
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Settings
import androidx.compose.material.icons.outlined.Share
import androidx.compose.material.icons.outlined.StarBorder
import androidx.compose.material.icons.outlined.SwapHoriz
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.ZoomIn
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.isCtrlPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInWindow
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.BrowserUiState
import com.rembrowser.rembrowse.model.ClearableSite
import com.rembrowser.rembrowse.model.HistoryEntry
import com.rembrowser.rembrowse.model.InstalledExtension
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.model.ReaderState
import com.rembrowser.rembrowse.model.SplitRatios
import com.rembrowser.rembrowse.model.ZoomChange
import com.rembrowser.rembrowse.model.otherWorkspaceNames
import com.rembrowser.rembrowse.model.tabsOf
import com.rembrowser.rembrowse.model.zoomOf
import com.rembrowser.rembrowse.ui.theme.RemDimens
import com.rembrowser.rembrowse.ui.theme.screenSizeDp
import com.rembrowser.rembrowse.util.BrowserShortcut
import com.rembrowser.rembrowse.util.UrlResolver
import com.rembrowser.rembrowse.viewmodel.TranslateButton
import kotlin.math.abs
import kotlin.math.roundToInt
import kotlinx.coroutines.launch

/**
 * The single toolbar row: back, reload, address pill, bookmark, more, split view.
 * On compact windows the split-view button moves into the menu and a tab counter appears.
 */
@Composable
fun BrowserTopBar(
    uiState: BrowserUiState,
    compact: Boolean,
    installedExtensions: List<InstalledExtension>,
    addressBarFocusRequester: FocusRequester,
    onAddressBarChange: (String) -> Unit,
    onAddressBarFocusChange: (Boolean) -> Unit,
    onSubmitAddressBar: () -> Unit,
    onLeaveAddressBar: () -> Unit,
    onBack: () -> Unit,
    onForward: () -> Unit,
    onReloadOrStop: () -> Unit,
    onToggleBookmark: () -> Unit,
    onToggleDesktopMode: () -> Unit,
    onSelectLayout: (LayoutMode) -> Unit,
    onSplit: (currentOnLeft: Boolean) -> Unit,
    onSwapPanes: () -> Unit,
    onSetSplitPreset: (Float) -> Unit,
    onClosePane: () -> Unit,
    onNewTab: () -> Unit,
    onCloseActiveTab: () -> Unit,
    onOpenTabSwitcher: () -> Unit,
    onOpenCommandPalette: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenHistory: () -> Unit,
    onFindInPage: () -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenSettings: () -> Unit,
    onTriggerExtensionAction: (String) -> Unit,
    modifier: Modifier = Modifier,
    onPrint: () -> Unit = {},
    /** Opens the share sheet for the active page; null when its address is of no use to another app. */
    onShare: (() -> Unit)? = null,
    /** Copies the page's address without its tracking parts; null when it has none. */
    onCopyCleanLink: (() -> Unit)? = null,
    /** Sends the active page to another of the user's devices; null while there is none, or no page to send. */
    onSendToDevice: (() -> Unit)? = null,
    /** Puts the active page on the Home screen; null for one that can't go there, or where the launcher takes none. */
    onAddToHomeScreen: (() -> Unit)? = null,
    /** Shows the pages open on the user's other devices; null while there is none. */
    onShowOtherDevices: (() -> Unit)? = null,
    /** Puts the screenshot overlay up (Ctrl+Alt+S). */
    onTakeScreenshot: () -> Unit = {},
    onNewTerminal: () -> Unit = {},
    onNewPrivateTab: () -> Unit = {},
    /** Opens the tab closed last again; null while there is none. */
    onReopenClosedTab: (() -> Unit)? = null,
    /** Opens the system's Keyboard Shortcuts sheet; offered in More only with a keyboard attached. */
    onShowKeyboardShortcuts: () -> Unit = {},
    /** What the unfocused address bar shows instead of the address (a terminal's `ssh user@host`). */
    addressDisplay: String? = null,
    /** Visited pages, newest first, offered under the address bar as text is typed into it. */
    history: List<HistoryEntry> = emptyList(),
    /** Opens a suggested page, or the typed text, in the focused pane. */
    onNavigateTo: (String) -> Unit = {},
    /** Shows a suggested open tab. */
    onSelectTab: (String) -> Unit = {},
    /**
     * Goes to the home page, or opens it in a new tab ([inNewTab]: a Ctrl+click or a middle
     * click). Offered when Settings turn the Home button on: after Reload, or on a phone-width
     * window in the menu, beside Reload.
     */
    onHome: (inNewTab: Boolean) -> Unit = {},
    /**
     * Clears the cookies and site data of the site named in More (the active page's), for the
     * active tab, then reloads the page. The site comes with the call, so the one cleared is
     * the one the menu showed.
     */
    onClearSiteData: (tabId: String, site: ClearableSite) -> Unit = { _, _ -> },
    /** The active page larger or smaller, from the menu's zoom row. */
    onZoom: (ZoomChange) -> Unit = {},
    /** Shows the active page's article alone, or the page again; offered on articles. */
    onToggleReader: () -> Unit = {},
    /** Whether the active page is in the reading list, for the menu's row. */
    inReadingList: Boolean = false,
    /** Puts the active page in the reading list, or takes it out; null when there is no page to save. */
    onToggleReadingList: (() -> Unit)? = null,
    /** The developer tools of the active page, in the menu; null leaves them out. */
    devTools: DevToolsMenuEntry? = null,
    /**
     * The sizes of the split, for the Split menu's Size choices. Read only while that menu is open,
     * so [uiState] can leave them out and a divider being dragged doesn't redraw the toolbar.
     */
    splitRatios: () -> SplitRatios = { uiState.splitRatios },
    /** The translate button in the address bar, for the active page. */
    translateButton: TranslateButton = TranslateButton.HIDDEN,
    /** Why the active page can't be translated, shown under More's greyed Translate page; null when it can. */
    translateUnavailable: String? = null,
    /** Opens Translate page; null leaves translation out. */
    onTranslate: (() -> Unit)? = null,
    /** Tells of presses elsewhere in the window, which close the address bar's suggestions. */
    addressBarPresses: AddressBarPresses = remember { AddressBarPresses() },
    /** Has links on the active page open in the pane beside it, or in its own again. */
    onToggleLinksBeside: () -> Unit = {},
    /** The web panels in the menu; null leaves them out. */
    webPanels: WebPanelsMenu? = null
) {
    val activeTab = uiState.activeTab
    // True for anything that is not a web page: the start page and RemBrowse's own pages
    val noWebPage = activeTab?.isWebPage != true
    val clearableSite = remember(activeTab?.url, noWebPage) {
        if (noWebPage) null else ClearableSite.of(activeTab.url)
    }
    var showMoreMenu by remember { mutableStateOf(false) }
    var showLayoutMenu by remember { mutableStateOf(false) }
    // The More and Split buttons' menus open below them, however large the text (RemDropdownMenu)
    val moreAnchor = remember { MenuAnchor() }
    val splitAnchor = remember { MenuAnchor() }

    Row(
        modifier = modifier
            .fillMaxWidth()
            .height(if (compact) RemDimens.CompactToolbarHeight else RemDimens.ToolbarHeight)
            .testTag("toolbar")
            .padding(start = if (compact) 4.dp else 0.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        RemIconButton(
            icon = Icons.AutoMirrored.Outlined.ArrowBack,
            label = "Back",
            onClick = onBack,
            // Also for a tab a link opened: Back closes it and shows the page it came from
            enabled = uiState.canNavigateBack(activeTab)
        )
        // Forward only takes up room when there is somewhere to go forward to
        if (activeTab?.canGoForward == true) {
            RemIconButton(
                icon = Icons.AutoMirrored.Outlined.ArrowForward,
                label = "Forward",
                onClick = onForward
            )
        }
        val isLoading = activeTab?.isLoading == true
        // On a phone-width window reload and bookmark are at the top of the menu, so the address
        // keeps enough room to be read.
        if (!compact) {
            RemIconButton(
                icon = if (isLoading) Icons.Outlined.Close else Icons.Outlined.Refresh,
                label = if (isLoading) "Stop loading" else "Reload",
                onClick = onReloadOrStop,
                enabled = !noWebPage || isLoading
            )
            // Where Chrome has it: after Reload, before the address
            if (uiState.settings.showHomeButton) HomeButton(onHome = onHome)
        }

        val reader = activeTab?.takeIf { it.isWebPage && !uiState.isAddressBarFocused }?.reader ?: ReaderState.NONE
        // On a phone there is room for one button beside the site's name. That links don't do here what
        // they do elsewhere is to be seen before all, also in a short bar on a wider window. Then the
        // page has to be understood, but an open reader is to be closed from there. All of them are in
        // the menu too.
        val showLinksBeside = showsLinksBeside(activeTab) && !uiState.isAddressBarFocused
        var isShortBar by remember { mutableStateOf(false) }
        val onlyLinksBeside = showLinksBeside && (compact || isShortBar)
        val offersTranslation = translateButton != TranslateButton.HIDDEN &&
            !onlyLinksBeside && !(compact && reader == ReaderState.OPEN)
        val showReader = reader != ReaderState.NONE && !onlyLinksBeside && !(compact && offersTranslation)
        // These buttons lie over the address bar's end, not in it: the bar's rounded shape is lower
        // than a finger needs
        val density = LocalDensity.current
        Box(
            modifier = Modifier
                .weight(1f)
                .padding(horizontal = 4.dp)
                .onSizeChanged { isShortBar = with(density) { it.width.toDp() } < ShortBarWidth },
            contentAlignment = Alignment.CenterEnd
        ) {
        AddressPill(
            onCopyCleanLink = onCopyCleanLink,
            activeTab = activeTab,
            input = uiState.addressBarInput,
            isFocused = uiState.isAddressBarFocused,
            starts = uiState.addressBarStarts,
            focusRequester = addressBarFocusRequester,
            onChange = onAddressBarChange,
            onFocusChange = onAddressBarFocusChange,
            onSubmit = onSubmitAddressBar,
            onLeave = onLeaveAddressBar,
            displayOverride = addressDisplay,
            height = if (compact) RemDimens.CompactControlSize else RemDimens.ControlSize,
            tabs = uiState.tabs,
            otherWorkspaces = remember(uiState.workspaces, uiState.workspaceId) { uiState.otherWorkspaceNames },
            history = history,
            compact = compact,
            onNavigateTo = onNavigateTo,
            onSelectTab = onSelectTab,
            translateButton = if (offersTranslation) translateButton else TranslateButton.HIDDEN,
            onTranslate = onTranslate ?: {},
            endRoom = EndButtonRoom * listOf(showLinksBeside, showReader).count { it },
            windowPresses = addressBarPresses,
            modifier = Modifier.fillMaxWidth()
        )
            Row {
                if (showLinksBeside) LinksBesideButton(onClick = onToggleLinksBeside)
                if (showReader) ReaderButton(state = reader, onClick = onToggleReader)
            }
        }

        val bookmarked = uiState.isActiveTabBookmarked
        if (compact) {
            TabCountButton(count = uiState.tabsOf().size, onClick = onOpenTabSwitcher)
        } else {
            RemIconButton(
                icon = if (bookmarked) Icons.Filled.Star else Icons.Outlined.StarBorder,
                label = if (bookmarked) "Remove bookmark" else "Bookmark this page",
                onClick = onToggleBookmark,
                enabled = !noWebPage,
                tint = if (bookmarked && !noWebPage) MaterialTheme.colorScheme.primary else Color.Unspecified,
                modifier = Modifier.testTag("bookmark_button")
            )
        }

        Box(modifier = Modifier.menuAnchor(moreAnchor)) {
            RemIconButton(
                icon = Icons.Outlined.MoreHoriz,
                label = "More",
                onClick = { showMoreMenu = true },
                modifier = Modifier.testTag("more_button")
            )
            MoreMenu(
                expanded = showMoreMenu,
                onDismiss = { showMoreMenu = false },
                anchor = moreAnchor,
                compact = compact,
                showHome = uiState.settings.showHomeButton,
                onHome = { onHome(false) },
                pageActionsEnabled = !noWebPage,
                isLoading = isLoading,
                isBookmarked = bookmarked,
                onReloadOrStop = onReloadOrStop,
                onToggleBookmark = onToggleBookmark,
                desktopMode = activeTab?.desktopMode != false,
                extensions = installedExtensions.filter { it.enabled && it.hasBrowserAction },
                onNewTab = onNewTab,
                onNewTerminal = onNewTerminal,
                onNewPrivateTab = onNewPrivateTab,
                onReopenClosedTab = onReopenClosedTab,
                onCloseActiveTab = onCloseActiveTab,
                onOpenCommandPalette = onOpenCommandPalette,
                onOpenBookmarks = onOpenBookmarks,
                onOpenDownloads = onOpenDownloads,
                onOpenHistory = onOpenHistory,
                onFindInPage = onFindInPage,
                onPrint = onPrint,
                zoomPercent = activeTab?.takeIf { it.isWebPage }?.let { uiState.zoomOf(it.url, it.isPrivate) } ?: uiState.settings.pageZoom,
                onZoom = onZoom,
                reader = activeTab?.takeIf { it.isWebPage }?.reader ?: ReaderState.NONE,
                onToggleReader = onToggleReader,
                inReadingList = inReadingList,
                onToggleReadingList = onToggleReadingList,
                devTools = devTools,
                onShare = onShare,
                onCopyCleanLink = onCopyCleanLink,
                onSendToDevice = onSendToDevice,
                onAddToHomeScreen = onAddToHomeScreen,
                onShowOtherDevices = onShowOtherDevices,
                onTakeScreenshot = onTakeScreenshot,
                onOpenExtensions = onOpenExtensions,
                onOpenSettings = onOpenSettings,
                onOpenSplitView = { showLayoutMenu = true },
                onToggleDesktopMode = onToggleDesktopMode,
                onTriggerExtensionAction = onTriggerExtensionAction,
                onShowKeyboardShortcuts = onShowKeyboardShortcuts,
                clearableSite = clearableSite,
                onClearSiteData = { site -> activeTab?.id?.let { onClearSiteData(it, site) } },
                translateUnavailable = translateUnavailable,
                onTranslate = onTranslate,
                webPanels = webPanels
            )
            if (compact) {
                SplitMenu(
                    expanded = showLayoutMenu,
                    onDismiss = { showLayoutMenu = false },
                    anchor = moreAnchor,
                    uiState = uiState,
                    splitRatios = splitRatios,
                    onSelectLayout = onSelectLayout,
                    onSplit = onSplit,
                    onSwapPanes = onSwapPanes,
                    onSetSplitPreset = onSetSplitPreset,
                    onClosePane = onClosePane,
                    onToggleLinksBeside = onToggleLinksBeside
                )
            }
        }

        if (!compact) {
            Box(modifier = Modifier.padding(start = 4.dp, end = 2.dp).menuAnchor(splitAnchor)) {
                SplitButton(
                    isSplit = uiState.isSplit,
                    onClick = { showLayoutMenu = true }
                )
                SplitMenu(
                    expanded = showLayoutMenu,
                    onDismiss = { showLayoutMenu = false },
                    anchor = splitAnchor,
                    uiState = uiState,
                    splitRatios = splitRatios,
                    onSelectLayout = onSelectLayout,
                    onSplit = onSplit,
                    onSwapPanes = onSwapPanes,
                    onSetSplitPreset = onSetSplitPreset,
                    onClosePane = onClosePane,
                    onToggleLinksBeside = onToggleLinksBeside
                )
            }
        }
    }
}

/**
 * The toolbar's Home button. A click goes home in the focused pane; a Ctrl+click or a middle
 * click (a mouse's middle button, a touchpad's three-finger tap) opens the home page in a new
 * tab instead, as in a desktop browser.
 */
@Composable
private fun HomeButton(onHome: (inNewTab: Boolean) -> Unit) {
    // Whether Ctrl was held as the pointer pressed; read, and forgotten, when the click lands, so
    // a later click from the keyboard (Enter, Space) is a plain one
    var ctrlAtPress by remember { mutableStateOf(false) }
    RemIconButton(
        icon = Icons.Outlined.Home,
        label = "Home",
        shortcut = BrowserShortcut.HOME,
        onClick = {
            val inNewTab = ctrlAtPress
            ctrlAtPress = false
            onHome(inNewTab)
        },
        modifier = Modifier
            .testTag("home_button")
            .middleClickTrigger { onHome(true) }
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        if (event.type == PointerEventType.Press) {
                            ctrlAtPress = event.keyboardModifiers.isCtrlPressed
                        }
                    }
                }
            }
    )
}

/** The labelled "Split" button. Filled while a split is on screen. */
@Composable
private fun SplitButton(isSplit: Boolean, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    val content = if (isSplit) colors.onPrimaryContainer else colors.onSurface
    Row(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .height(36.dp)
            // Outside its border, which is the accent while a split is open (see keyboardFocusRing)
            .keyboardFocusRing(shape)
            .clip(shape)
            .background(if (isSplit) colors.primaryContainer else colors.surface)
            .border(1.dp, if (isSplit) colors.primary else colors.outlineVariant, shape)
            .clickable(interactionSource = null, indication = ringOutsideRipple(), role = Role.Button, onClick = onClick)
            .semantics { selected = isSplit }
            .testTag("split_button")
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        LayoutGlyph(mode = LayoutMode.SPLIT_1X2, color = content)
        Spacer(modifier = Modifier.width(8.dp))
        Text(text = "Split", style = MaterialTheme.typography.labelLarge, color = content)
    }
}

@Composable
private fun AddressPill(
    activeTab: BrowserTab?,
    input: String,
    isFocused: Boolean,
    /** Another number each time the bar is to begin anew: see [BrowserUiState.addressBarStarts]. */
    starts: Int,
    focusRequester: FocusRequester,
    onChange: (String) -> Unit,
    onFocusChange: (Boolean) -> Unit,
    onSubmit: () -> Unit,
    onLeave: () -> Unit,
    modifier: Modifier = Modifier,
    displayOverride: String? = null,
    height: Dp = RemDimens.ControlSize,
    tabs: List<BrowserTab> = emptyList(),
    /** As [buildPaletteResults] takes them. */
    otherWorkspaces: Map<String, String> = emptyMap(),
    history: List<HistoryEntry> = emptyList(),
    compact: Boolean = false,
    onNavigateTo: (String) -> Unit = {},
    onSelectTab: (String) -> Unit = {},
    translateButton: TranslateButton = TranslateButton.HIDDEN,
    onTranslate: () -> Unit = {},
    onCopyCleanLink: (() -> Unit)?,
    windowPresses: AddressBarPresses,
    /** Kept free at the end, for a button lying there. */
    endRoom: Dp = 0.dp
) {
    val colors = MaterialTheme.colorScheme
    // Out of the way while an address is typed
    val showTranslate = translateButton != TranslateButton.HIDDEN && !isFocused

    // The replacement, LocalClipboard, is suspend-only; moving to it is a change of its own
    @Suppress("DEPRECATION")
    val clipboard = LocalClipboardManager.current
    val scope = rememberCoroutineScope()
    val viewConfiguration = LocalViewConfiguration.current
    val density = LocalDensity.current

    // Unfocused: the tidy display form. Focused: the full address, selected, ready to replace.
    // In a split this one bar always shows, and acts on, the focused pane.
    // On a phone, the site alone.
    val site = if (isFocused || displayOverride != null || !compact) null else UrlResolver.toSiteDisplay(input)
    val shown = if (isFocused) input else displayOverride ?: site ?: UrlResolver.toDisplayUrl(input)
    // Unfocused, the caret goes where the address must be seen, as a text field scrolls to its
    // caret: to the start, for the site and not the tail of its path; to the end of a site shown
    // by itself, as the end is what says whose it is. (Never to the end of a whole address: the
    // page chooses that.)
    fun unfocused(text: String) = TextFieldValue(text)
    var value by remember { mutableStateOf(unfocused(shown)) }
    // A bar that begins anew lets go of the old text here and not in the effect below, a frame later:
    // the first letter typed in a new tab would be added to it. It stays the same state, which the
    // presses hold on to.
    // So does the bar of another tab, unless it is in use: then a page changed the tab, and what is
    // being typed stays as it is, its caret too.
    var begun by remember { mutableIntStateOf(starts) }
    var ofTab by remember { mutableStateOf(activeTab?.id) }
    if (begun != starts || !isFocused && ofTab != activeTab?.id) {
        begun = starts
        ofTab = activeTab?.id
        value = unfocused(shown)
    }
    // To the end only in the frame after the site has come: a field that gets the focus looks for its
    // caret in the text as last laid out, and where that was shorter Compose ended the app
    SideEffect {
        if (!site.isNullOrEmpty() && value == unfocused(site)) value = value.copy(selection = TextRange(site.length))
    }
    val presses = remember { AddressFieldPresses() }
    // The right-click menu, open at this spot in the field
    var menuAt by remember { mutableStateOf<Offset?>(null) }
    // Suggestions are offered once the text has been changed since focus arrived, until Esc, a press
    // elsewhere or the field losing focus closes them (typing again brings them back). Null: no row
    // highlighted. A bar that begins anew forgets all three.
    var edited by remember(starts) { mutableStateOf(false) }
    var suggestionsClosed by remember(starts) { mutableStateOf(false) }
    var highlighted by remember(starts) { mutableStateOf<Int?>(null) }
    // The bar's width and where its bottom edge is in the window, for the list's size
    var barWidth by remember { mutableStateOf(0.dp) }
    var barBottom by remember { mutableStateOf(0.dp) }
    var fieldWidth by remember { mutableIntStateOf(0) }

    LaunchedEffect(isFocused) {
        if (!isFocused) {
            value = unfocused(shown)
            menuAt = null
            edited = false
            suggestionsClosed = false
            highlighted = null
        }
    }
    LaunchedEffect(shown, starts) {
        // While the text is being edited the field's own is the right one. What comes back is what
        // was typed, a moment late, and taking it would undo the letters typed since.
        if (value.text != shown && !(isFocused && edited)) {
            // Focused (the short form giving way to the full address), the selection stays
            value = if (isFocused) value.withTextKeepingSelection(shown) else unfocused(shown)
        }
    }

    // A text field scrolls to its caret only when the caret moves, not when the field gets narrower
    // (a private tab's sign beside it), which would cut the end of the site: move it and back. A site
    // that only just came has its caret at the start still, and mustn't be moved yet (see above).
    LaunchedEffect(fieldWidth) {
        if (isFocused || site.isNullOrEmpty() || value != unfocused(site).copy(selection = TextRange(site.length))) {
            return@LaunchedEffect
        }
        val moved = value.copy(selection = TextRange(site.length - 1))
        value = moved
        withFrameNanos { }
        if (value == moved) value = value.copy(selection = TextRange(site.length))
    }

    // Focus selects the whole address, as in desktop browsers, but only once the press that gave
    // it focus is over and only if that press did not select something by dragging. A frame later,
    // because the text field places its caret for a click after focus has arrived.
    fun selectAllIfPending() {
        scope.launch {
            withFrameNanos { }
            if (presses.selectAllPending && !presses.pressed) {
                presses.selectAllPending = false
                if (value.selection.collapsed && !edited) value = value.copy(selection = TextRange(0, value.text.length))
            }
        }
    }

    fun edit(next: TextFieldValue) {
        val textChanged = next.text != value.text
        value = next
        if (textChanged) {
            edited = true
            suggestionsClosed = false
            highlighted = null
            onChange(next.text)
        }
    }

    val windowSize = screenSizeDp()
    val keyboardHeight = with(density) { WindowInsets.ime.getBottom(density).toDp() }
    val rowLimit = addressSuggestionRowLimit(compact, windowSize.height - keyboardHeight - barBottom)
    // The rows keep the latest callbacks without being rebuilt each time the callers' lambdas are
    val navigateTo by rememberUpdatedState(onNavigateTo)
    val selectTab by rememberUpdatedState(onSelectTab)
    val suggestions = remember(value.text, isFocused, edited, suggestionsClosed, tabs, otherWorkspaces, activeTab?.id, history, rowLimit) {
        if (!isFocused || !edited || suggestionsClosed) {
            emptyList()
        } else {
            addressBarSuggestions(value.text, tabs, activeTab?.id, history, { navigateTo(it) }, { selectTab(it) }, rowLimit, otherWorkspaces)
        }
    }
    val showSuggestions = suggestions.isNotEmpty() && menuAt == null
    fun closeSuggestions() {
        suggestionsClosed = true
        highlighted = null
    }
    DisposableEffect(windowPresses, starts, suggestions.isNotEmpty()) {
        if (suggestions.isNotEmpty()) windowPresses.onElsewhere = ::closeSuggestions
        onDispose { windowPresses.onElsewhere = null }
    }
    // The highlight stays on the same row when the rows change under it (a page finishing
    // loading adds to the history); it is dropped when that row is gone
    var highlightedRowId by remember { mutableStateOf<String?>(null) }
    LaunchedEffect(highlighted) {
        highlightedRowId = highlighted?.let { suggestions.getOrNull(it)?.id }
    }
    LaunchedEffect(suggestions) {
        highlighted = highlightedRowId?.let { id -> suggestions.indexOfFirst { it.id == id }.takeIf { it >= 0 } }
    }

    // A suggested tab or page; the open-or-search row goes the way Enter always has
    fun runSuggestion(row: PaletteCommand) {
        if (row.id == GO_ROW_ID) {
            onSubmit()
        } else {
            row.action()
        }
        onLeave()
    }

    val borderColor by animateColorAsState(
        targetValue = if (isFocused) colors.primary else colors.outlineVariant,
        label = "addressBorder"
    )

    Row(
        modifier = modifier
            .height(height)
            .onGloballyPositioned { bar ->
                with(density) {
                    barWidth = bar.size.width.toDp()
                    barBottom = (bar.positionInWindow().y + bar.size.height).toDp()
                }
            }
            .testTag("address_pill")
            .ownsPresses(windowPresses)
            .clip(CircleShape)
            .background(colors.surface)
            .border(if (isFocused) 1.5.dp else 1.dp, borderColor, CircleShape)
            .padding(start = AddressPillPadding, end = if (showTranslate) endRoom else maxOf(AddressPillPadding, endRoom)),
        verticalAlignment = Alignment.CenterVertically
    ) {
        // On a phone the sign alone, closer to its neighbours: the room is the site's name's, which
        // says where you are
        val isPrivate = activeTab?.isPrivate == true
        if (isPrivate) {
            PrivateMark(showWord = !compact, color = colors.onSurface)
            Spacer(modifier = Modifier.width(if (compact) 4.dp else 10.dp))
        }
        AddressStatusIcon(activeTab = activeTab, isEditing = isFocused)
        Spacer(modifier = Modifier.width(if (isPrivate && compact) 6.dp else 10.dp))
        Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
            // The TextFieldState BasicTextField replaces this one; moving to it is a change of its own
            @Suppress("DEPRECATION")
            BasicTextField(
                value = value,
                onValueChange = { newValue ->
                    var next = newValue
                    if (newValue.selection.collapsed) {
                        presses.lastCaret = newValue.selection.start
                    } else if (newValue.text == value.text && presses.isDoubleClickWord(newValue.selection)) {
                        // A double click: stop the word at the address's punctuation
                        presses.wordNarrowed = true
                        addressWordAt(newValue.text, presses.lastCaret!!)?.let { next = newValue.copy(selection = it) }
                    }
                    edit(next)
                },
                singleLine = true,
                textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
                cursorBrush = SolidColor(colors.primary),
                keyboardOptions = KeyboardOptions(
                    keyboardType = KeyboardType.Uri,
                    imeAction = ImeAction.Go,
                    autoCorrectEnabled = false
                ),
                keyboardActions = KeyboardActions(
                    onGo = {
                        // A row the arrow keys highlighted; otherwise the typed text
                        val row = highlighted?.takeIf { showSuggestions }?.let(suggestions::getOrNull)
                        if (row != null) {
                            runSuggestion(row)
                        } else {
                            onSubmit()
                            // Focus is handed to the page, never just cleared: clearing it lets Android
                            // refocus the first button in the window, and the Enter key's release
                            // would then press that button.
                            onLeave()
                        }
                    }
                ),
                modifier = Modifier
                    .fillMaxWidth()
                    .onSizeChanged { fieldWidth = it.width }
                    .testTag("omnibox_input")
                    .semantics { contentDescription = "Address and search bar" }
                    .focusRequester(focusRequester)
                    .onFocusChanged { state ->
                        if (state.isFocused && !presses.focused) {
                            presses.selectAllPending = true
                            if (!presses.pressed) {
                                // By a key: at once as well, for letters typed right behind it. After a
                                // click the field still places its caret, so a frame later once more.
                                if (value.selection.collapsed) value = value.copy(selection = TextRange(0, value.text.length))
                                selectAllIfPending()
                            }
                        } else if (!state.isFocused) {
                            presses.selectAllPending = false
                        }
                        presses.focused = state.isFocused
                        onFocusChange(state.isFocused)
                    }
                    // Watches presses before the text field handles them, without taking them,
                    // except a right click, which opens the field's own menu
                    .pointerInput(Unit) {
                        val clickSlop = with(density) { DoubleClickSlop.toPx() }
                        awaitEachGesture {
                            val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                            if (currentEvent.buttons.isSecondaryPressed) {
                                down.consume()
                                if (!presses.focused) focusRequester.requestFocus()
                                menuAt = down.position
                                do {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    event.changes.forEach { it.consume() }
                                } while (event.changes.any { it.pressed })
                                return@awaitEachGesture
                            }
                            presses.press(down.uptimeMillis, down.position, viewConfiguration.doubleTapTimeoutMillis, clickSlop)
                            try {
                                while (true) {
                                    val event = awaitPointerEvent(PointerEventPass.Initial)
                                    val change = event.changes.firstOrNull { it.id == down.id } ?: break
                                    presses.move(change.position, viewConfiguration.touchSlop)
                                    if (!change.pressed) break
                                }
                            } finally {
                                presses.release()
                                if (presses.selectAllPending) selectAllIfPending()
                            }
                        }
                    }
                    .onPreviewKeyEvent { event ->
                        if (menuAt != null && event.type == KeyEventType.KeyDown) {
                            // Typing, or Esc, closes the menu first
                            menuAt = null
                            if (event.key == Key.Escape) return@onPreviewKeyEvent true
                        }
                        if (event.type != KeyEventType.KeyDown) return@onPreviewKeyEvent false
                        when {
                            showSuggestions && (event.key == Key.DirectionDown || event.key == Key.DirectionUp) -> {
                                highlighted = moveSuggestionHighlight(highlighted, suggestions.size, down = event.key == Key.DirectionDown)
                                true
                            }
                            // The first Esc closes the suggestions, keeping what was typed
                            showSuggestions && event.key == Key.Escape -> {
                                closeSuggestions()
                                true
                            }
                            event.key == Key.Escape -> {
                                // Abandon the edit and show the current page's address again
                                onLeave()
                                true
                            }
                            else -> false
                        }
                    },
                decorationBox = { innerTextField ->
                    Box(contentAlignment = Alignment.CenterStart) {
                        if (value.text.isEmpty()) {
                            Text(
                                text = "Search or enter a web address",
                                style = MaterialTheme.typography.bodyMedium,
                                color = colors.onSurfaceVariant,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                        innerTextField()
                    }
                }
            )

            menuAt?.let { at ->
                AddressFieldMenu(
                    at = at,
                    hasSelection = value.selection.length > 0,
                    hasText = value.text.isNotEmpty(),
                    canPaste = clipboard.hasText(),
                    onCopyCleanLink = onCopyCleanLink,
                    onCut = {
                        clipboard.setText(AnnotatedString(value.selectedText()))
                        edit(value.replaceSelection(""))
                    },
                    onCopy = { clipboard.setText(AnnotatedString(value.selectedText())) },
                    onPaste = {
                        val pasted = pastedOnOneLine(clipboard.getText()?.text.orEmpty())
                        if (pasted.isNotEmpty()) edit(value.replaceSelection(pasted))
                    },
                    onPasteAndGo = {
                        val pasted = pastedOnOneLine(clipboard.getText()?.text.orEmpty())
                        if (pasted.isNotEmpty()) {
                            edit(TextFieldValue(pasted, TextRange(pasted.length)))
                            onSubmit()
                            onLeave()
                        }
                    },
                    onSelectAll = { value = value.copy(selection = TextRange(0, value.text.length)) },
                    onDismiss = { menuAt = null }
                )
            }
        }

        if (showTranslate) AddressTranslateButton(translateButton, size = height, onClick = onTranslate)

        if (showSuggestions) {
            AddressBarSuggestionsPopup(
                rows = suggestions,
                highlighted = highlighted,
                width = addressSuggestionsWidth(barWidth, windowSize.width),
                anchorInset = AddressPillPadding,
                onRun = ::runSuggestion,
                onDismiss = ::closeSuggestions
            )
        }
    }
}

/** Space inside the address bar's ends, before its icon and after its text. */
private val AddressPillPadding = 14.dp

/** The room a button takes that lies over the address bar's end, the reader's for one. */
private val EndButtonRoom = 48.dp

/** An address bar narrower than this has no room for the site beside all the buttons there can be. */
private val ShortBarWidth = 300.dp

/** How far apart two clicks may be and still be a double click; Compose's own figure for text. */
private val DoubleClickSlop = 50.dp

/**
 * The address bar's right-click menu, opened at [at] in the field. It does not take focus, so the
 * field keeps its text, selection and caret while it is open.
 */
@Composable
private fun AddressFieldMenu(
    at: Offset,
    hasSelection: Boolean,
    hasText: Boolean,
    canPaste: Boolean,
    onCopyCleanLink: (() -> Unit)?,
    onCut: () -> Unit,
    onCopy: () -> Unit,
    onPaste: () -> Unit,
    onPasteAndGo: () -> Unit,
    onSelectAll: () -> Unit,
    onDismiss: () -> Unit
) {
    fun run(action: () -> Unit): () -> Unit = {
        onDismiss()
        action()
    }
    Box(
        modifier = Modifier
            .offset { IntOffset(at.x.roundToInt(), at.y.roundToInt()) }
            .size(0.dp)
    ) {
        RemDropdownMenu(
            expanded = true,
            onDismissRequest = onDismiss,
            offset = DpOffset.Zero,
            properties = PopupProperties(focusable = false),
            modifier = Modifier.testTag("address_menu")
        ) {
            RemMenuItem(
                text = { Text("Cut") },
                trailingIcon = { ShortcutHint("Ctrl+X") },
                enabled = hasSelection,
                onClick = run(onCut),
                modifier = Modifier.testTag("address_menu_cut")
            )
            RemMenuItem(
                text = { Text("Copy") },
                trailingIcon = { ShortcutHint("Ctrl+C") },
                enabled = hasSelection,
                onClick = run(onCopy),
                modifier = Modifier.testTag("address_menu_copy")
            )
            if (onCopyCleanLink != null) {
                RemMenuItem(
                    text = { Text("Copy clean link") },
                    onClick = run(onCopyCleanLink),
                    modifier = Modifier.testTag("address_menu_copy_clean_link")
                )
            }
            RemMenuItem(
                text = { Text("Paste") },
                trailingIcon = { ShortcutHint("Ctrl+V") },
                enabled = canPaste,
                onClick = run(onPaste),
                modifier = Modifier.testTag("address_menu_paste")
            )
            RemMenuItem(
                text = { Text("Paste and go") },
                enabled = canPaste,
                onClick = run(onPasteAndGo),
                modifier = Modifier.testTag("address_menu_paste_and_go")
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            RemMenuItem(
                text = { Text("Select all") },
                trailingIcon = { ShortcutHint("Ctrl+A") },
                enabled = hasText,
                onClick = run(onSelectAll),
                modifier = Modifier.testTag("address_menu_select_all")
            )
        }
    }
}

/** Search glyph while typing; otherwise the connection state, by shape as well as colour. */
@Composable
private fun AddressStatusIcon(activeTab: BrowserTab?, isEditing: Boolean) {
    val colors = MaterialTheme.colorScheme
    val iconModifier = Modifier.size(18.dp)
    when {
        !isEditing && activeTab?.isTerminal == true -> Icon(
            imageVector = Icons.Outlined.Terminal,
            contentDescription = "Terminal",
            tint = colors.primary,
            modifier = iconModifier
        )
        isEditing || activeTab == null || activeTab.isNewTabPage -> Icon(
            imageVector = Icons.Outlined.Search,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = iconModifier
        )
        activeTab.isSecure -> Icon(
            imageVector = Icons.Outlined.Lock,
            contentDescription = "Connection is secure",
            tint = colors.onSurfaceVariant,
            modifier = iconModifier
        )
        UrlResolver.isHttpUrl(activeTab.url) -> Icon(
            imageVector = Icons.Outlined.LockOpen,
            contentDescription = "Connection is not secure",
            tint = colors.error,
            modifier = iconModifier
        )
        else -> Icon(
            imageVector = Icons.Outlined.Info,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = iconModifier
        )
    }
}

@Composable
private fun TabCountButton(count: Int, onClick: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    val label = if (count == 1) "1 open tab. Show tabs" else "$count open tabs. Show tabs"
    Box(
        modifier = Modifier
            .minimumInteractiveComponentSize()
            .size(RemDimens.ControlSize)
            .clip(MaterialTheme.shapes.medium)
            .clickable(
                interactionSource = null,
                indication = ripple(focusRingShape = MaterialTheme.shapes.medium),
                role = Role.Button,
                onClick = onClick
            )
            .semantics { contentDescription = label }
            .testTag("tab_switcher_button"),
        contentAlignment = Alignment.Center
    ) {
        Box(
            modifier = Modifier
                .size(22.dp)
                .border(1.5.dp, colors.onSurfaceVariant, MaterialTheme.shapes.extraSmall),
            contentAlignment = Alignment.Center
        ) {
            Text(
                text = if (count > 99) "99" else count.toString(),
                style = glyphStyle(MaterialTheme.typography.labelSmall),
                color = colors.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun MoreMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    anchor: MenuAnchor,
    compact: Boolean,
    /** Home is on in Settings; a phone-width window offers it here, its toolbar has no room. */
    showHome: Boolean,
    onHome: () -> Unit,
    pageActionsEnabled: Boolean,
    isLoading: Boolean,
    isBookmarked: Boolean,
    onReloadOrStop: () -> Unit,
    onToggleBookmark: () -> Unit,
    desktopMode: Boolean,
    extensions: List<InstalledExtension>,
    onNewTab: () -> Unit,
    onNewTerminal: () -> Unit,
    onNewPrivateTab: () -> Unit,
    onReopenClosedTab: (() -> Unit)?,
    onCloseActiveTab: () -> Unit,
    onOpenCommandPalette: () -> Unit,
    onOpenBookmarks: () -> Unit,
    onOpenDownloads: () -> Unit,
    onOpenHistory: () -> Unit,
    onFindInPage: () -> Unit,
    onPrint: () -> Unit,
    zoomPercent: Int,
    onZoom: (ZoomChange) -> Unit,
    reader: ReaderState,
    onToggleReader: () -> Unit,
    inReadingList: Boolean,
    onToggleReadingList: (() -> Unit)?,
    onShare: (() -> Unit)?,
    onCopyCleanLink: (() -> Unit)?,
    onSendToDevice: (() -> Unit)?,
    onAddToHomeScreen: (() -> Unit)?,
    onShowOtherDevices: (() -> Unit)?,
    onTakeScreenshot: () -> Unit,
    onOpenExtensions: () -> Unit,
    onOpenSettings: () -> Unit,
    onOpenSplitView: () -> Unit,
    onToggleDesktopMode: () -> Unit,
    onTriggerExtensionAction: (String) -> Unit,
    onShowKeyboardShortcuts: () -> Unit,
    /** The active page's site, or null when there is none to clear on its own (see [ClearableSite.of]). */
    clearableSite: ClearableSite? = null,
    onClearSiteData: (ClearableSite) -> Unit = {},
    translateUnavailable: String? = null,
    onTranslate: (() -> Unit)? = null,
    devTools: DevToolsMenuEntry? = null,
    webPanels: WebPanelsMenu? = null
) {
    // Only worth offering when there is a keyboard to press the shortcuts on
    val hasKeyboard = LocalConfiguration.current.keyboard == Configuration.KEYBOARD_QWERTY
    // With very large text the hints would squeeze the names until a word breaks in two
    // ("Take screensho-t"); the names come first, and Keyboard shortcuts still lists the keys
    val showHints = LocalDensity.current.fontScale < LargeFontScale
    fun hint(shortcut: BrowserShortcut): (@Composable () -> Unit)? = if (showHints) { { ShortcutHint(shortcut) } } else null
    val divider = @Composable { HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant) }
    fun run(action: () -> Unit): () -> Unit = {
        onDismiss()
        action()
    }

    RemDropdownMenu(expanded = expanded, onDismissRequest = onDismiss, anchor = anchor) {
        // What can be done with the page in front, but for finding, zooming and reading, takes the
        // menu's place when asked for, so that the menu stays short enough to look over, and so do a
        // phone's web panels. Kept here, inside the menu, so that it opens at its start again and
        // doesn't change while it closes.
        var submenu by remember { mutableStateOf<MoreSubmenu?>(null) }
        var cameBackFrom by remember { mutableStateOf<MoreSubmenu?>(null) }
        submenu?.let { open ->
            val backFocus = remember { FocusRequester() }
            // The row that was selected is gone, and the keyboard with it
            LaunchedEffect(Unit) { backFocus.requestFocus() }
            RemMenuItem(
                text = { Text(open.title) },
                leadingIcon = { MenuIcon(Icons.AutoMirrored.Outlined.ArrowBack) },
                onClick = {
                    submenu = null
                    cameBackFrom = open
                },
                modifier = Modifier
                    .focusRequester(backFocus)
                    .semantics { contentDescription = "${open.title}, back to the menu" }
                    .testTag("${open.testTag}_back")
            )
            divider()
        }
        if (submenu == MoreSubmenu.WEB_PANELS) {
            if (webPanels != null) WebPanelMenuItems(webPanels, onDismiss)
            return@RemDropdownMenu
        }
        if (submenu == MoreSubmenu.PAGE_TOOLS) {
            RemMenuItem(
                text = { Text(if (inReadingList) "Remove from reading list" else "Add to reading list") },
                leadingIcon = { MenuIcon(Icons.AutoMirrored.Outlined.MenuBook) },
                enabled = onToggleReadingList != null,
                onClick = run { onToggleReadingList?.invoke() },
                modifier = Modifier.testTag("menu_reading_list")
            )
            if (onTranslate != null) {
                RemMenuItem(
                    text = {
                        Column {
                            Text("Translate page…")
                            if (translateUnavailable != null) {
                                // Not dimmed with the row: it is there to be read
                                Text(
                                    text = translateUnavailable,
                                    style = MaterialTheme.typography.bodySmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                        }
                    },
                    leadingIcon = { MenuIcon(Icons.Outlined.Translate) },
                    enabled = translateUnavailable == null,
                    onClick = run(onTranslate),
                    modifier = Modifier.testTag("menu_translate")
                )
            }
            if (!compact) {
                RemMenuItem(
                    text = { Text("Share page…") },
                    leadingIcon = { MenuIcon(Icons.Outlined.Share) },
                    enabled = onShare != null,
                    onClick = run { onShare?.invoke() },
                    modifier = Modifier.testTag("menu_share")
                )
            }
            if (onCopyCleanLink != null) {
                RemMenuItem(
                    text = { Text("Copy clean link") },
                    leadingIcon = { MenuIcon(Icons.Outlined.Link) },
                    onClick = run(onCopyCleanLink),
                    modifier = Modifier.testTag("menu_copy_clean_link")
                )
            }
            if (onSendToDevice != null) {
                RemMenuItem(
                    text = { Text("Send to your device…") },
                    leadingIcon = { MenuIcon(Icons.Outlined.Devices) },
                    onClick = run(onSendToDevice),
                    modifier = Modifier.testTag("menu_send_to_device")
                )
            }
            if (onAddToHomeScreen != null) {
                RemMenuItem(
                    text = { Text("Add to Home screen…") },
                    leadingIcon = { MenuIcon(Icons.AutoMirrored.Outlined.AddToHomeScreen) },
                    onClick = run(onAddToHomeScreen),
                    modifier = Modifier.testTag("menu_home_screen")
                )
            }
            if (webPanels != null) {
                RemMenuItem(
                    text = { Text("Add to web panels") },
                    leadingIcon = { MenuIcon(Icons.Outlined.LibraryAdd) },
                    enabled = webPanels.onAddPage != null,
                    onClick = run { webPanels.onAddPage?.invoke() },
                    modifier = Modifier.testTag("menu_add_web_panel")
                )
            }
            divider()
            RemMenuItem(
                text = { Text("Print…") },
                leadingIcon = { MenuIcon(Icons.Outlined.Print) },
                trailingIcon = hint(BrowserShortcut.PRINT),
                enabled = pageActionsEnabled,
                onClick = run(onPrint),
                modifier = Modifier.testTag("menu_print")
            )
            // Anything in the window can be taken, so it is never greyed out
            RemMenuItem(
                text = { Text("Take screenshot") },
                leadingIcon = { MenuIcon(Icons.Outlined.ScreenshotMonitor) },
                trailingIcon = hint(BrowserShortcut.SCREENSHOT),
                onClick = run(onTakeScreenshot),
                modifier = Modifier.testTag("menu_screenshot")
            )
            divider()
            // On or off for this tab: ticked and filled while on
            RemCheckableMenuItem(
                text = { Text("Desktop site") },
                checked = desktopMode,
                onCheckedChange = { run(onToggleDesktopMode)() },
                leadingIcon = { MenuIcon(Icons.Outlined.DesktopWindows) },
                modifier = Modifier.testTag("menu_desktop_site")
            )
            // Beside Desktop site, the other thing here that is about the site open: one site only,
            // so it needs no confirming, and the page reloads at once to show it worked
            if (clearableSite != null) {
                ClearSiteDataMenuItem(siteName = clearableSite.displayName, onClick = run { onClearSiteData(clearableSite) })
            }
            if (devTools != null) {
                divider()
                val inspectable = remember { devTools.canInspect() }
                RemCheckableMenuItem(
                    text = { Text("Developer tools") },
                    checked = devTools.isOpen,
                    onCheckedChange = { run(devTools.onToggle)() },
                    leadingIcon = { MenuIcon(Icons.Outlined.Code) },
                    // Those that are open can be closed wherever their tab has gone
                    enabled = devTools.isOpen || inspectable,
                    hint = hint(BrowserShortcut.DEV_TOOLS),
                    modifier = Modifier.testTag("menu_dev_tools")
                )
            }
            return@RemDropdownMenu
        }
        // What a phone's toolbar has no room for, one tap away under the thumb that opened the
        // menu, and in one row, so the rest of a long menu starts higher up
        if (compact) {
            Row(
                modifier = Modifier.fillMaxWidth().padding(horizontal = 4.dp).testTag("menu_page_actions"),
                horizontalArrangement = Arrangement.SpaceEvenly
            ) {
                // Beside Reload, as on the wider toolbar
                if (showHome) {
                    RemIconButton(
                        icon = Icons.Outlined.Home,
                        label = "Home",
                        shortcut = BrowserShortcut.HOME,
                        onClick = run(onHome),
                        modifier = Modifier.testTag("menu_home")
                    )
                }
                RemIconButton(
                    icon = if (isBookmarked) Icons.Filled.Star else Icons.Outlined.StarBorder,
                    label = if (isBookmarked) "Remove bookmark" else "Bookmark this page",
                    onClick = run(onToggleBookmark),
                    enabled = pageActionsEnabled,
                    tint = if (isBookmarked && pageActionsEnabled) MaterialTheme.colorScheme.primary else Color.Unspecified,
                    modifier = Modifier.testTag("bookmark_button")
                )
                RemIconButton(
                    icon = Icons.Outlined.Share,
                    label = "Share page",
                    onClick = run { onShare?.invoke() },
                    enabled = onShare != null,
                    modifier = Modifier.testTag("menu_share")
                )
                RemIconButton(
                    icon = if (isLoading) Icons.Outlined.Close else Icons.Outlined.Refresh,
                    label = if (isLoading) "Stop loading" else "Reload",
                    onClick = run(onReloadOrStop),
                    enabled = pageActionsEnabled || isLoading,
                    modifier = Modifier.testTag("menu_reload")
                )
            }
            divider()
        }
        RemMenuItem(
            text = { Text("New tab") },
            leadingIcon = { MenuIcon(Icons.Outlined.Add) },
            trailingIcon = hint(BrowserShortcut.NEW_TAB),
            onClick = run(onNewTab),
            modifier = Modifier.testTag("menu_new_tab")
        )
        RemMenuItem(
            text = { Text("New private tab") },
            leadingIcon = { MenuIcon(PrivateTabIcon) },
            trailingIcon = hint(BrowserShortcut.NEW_PRIVATE_TAB),
            onClick = run(onNewPrivateTab),
            modifier = Modifier.testTag("menu_new_private_tab")
        )
        RemMenuItem(
            text = { Text("New terminal") },
            leadingIcon = { MenuIcon(Icons.Outlined.Terminal) },
            trailingIcon = hint(BrowserShortcut.NEW_TERMINAL),
            onClick = run(onNewTerminal),
            modifier = Modifier.testTag("menu_new_terminal")
        )
        RemMenuItem(
            text = { Text("Close tab") },
            leadingIcon = { MenuIcon(Icons.Outlined.Close) },
            trailingIcon = hint(BrowserShortcut.CLOSE_TAB),
            onClick = run(onCloseActiveTab)
        )
        RemMenuItem(
            text = { Text("Reopen closed tab") },
            leadingIcon = { MenuIcon(Icons.AutoMirrored.Outlined.Undo) },
            trailingIcon = hint(BrowserShortcut.REOPEN_CLOSED_TAB),
            enabled = onReopenClosedTab != null,
            onClick = run { onReopenClosedTab?.invoke() },
            modifier = Modifier.testTag("menu_reopen_closed_tab")
        )
        RemMenuItem(
            text = { Text("Command palette") },
            leadingIcon = { MenuIcon(Icons.AutoMirrored.Outlined.ManageSearch) },
            trailingIcon = hint(BrowserShortcut.COMMAND_PALETTE),
            onClick = run(onOpenCommandPalette),
            modifier = Modifier.testTag("menu_command_palette")
        )
        RemMenuItem(
            text = { Text("Find in page") },
            leadingIcon = { MenuIcon(Icons.Outlined.FindInPage) },
            trailingIcon = hint(BrowserShortcut.FIND_IN_PAGE),
            enabled = pageActionsEnabled,
            onClick = run(onFindInPage),
            modifier = Modifier.testTag("menu_find_in_page")
        )
        ZoomMenuRow(percent = zoomPercent, enabled = pageActionsEnabled, onZoom = onZoom)
        // Only on articles, as its button in the address bar
        if (reader != ReaderState.NONE) {
            RemCheckableMenuItem(
                text = { Text("Reader view") },
                checked = reader == ReaderState.OPEN,
                onCheckedChange = { run(onToggleReader)() },
                leadingIcon = { MenuIcon(Icons.AutoMirrored.Outlined.ChromeReaderMode) },
                modifier = Modifier.testTag("menu_reader")
            )
        }
        val submenuFocus = remember { FocusRequester() }
        // Where the keyboard was before
        if (cameBackFrom != null) LaunchedEffect(Unit) { submenuFocus.requestFocus() }
        @Composable
        fun submenuItem(menu: MoreSubmenu, icon: ImageVector) = RemMenuItem(
            text = { Text(menu.title) },
            leadingIcon = { MenuIcon(icon) },
            trailingIcon = { MenuIcon(Icons.AutoMirrored.Outlined.KeyboardArrowRight) },
            onClick = { submenu = menu },
            modifier = (if (menu == cameBackFrom) Modifier.focusRequester(submenuFocus) else Modifier).testTag(menu.testTag)
        )
        submenuItem(MoreSubmenu.PAGE_TOOLS, Icons.Outlined.Build)
        if (compact) {
            RemMenuItem(
                text = { Text("Split view") },
                leadingIcon = { MenuIcon(Icons.AutoMirrored.Outlined.ViewSidebar) },
                onClick = run(onOpenSplitView),
                modifier = Modifier.testTag("split_button")
            )
            // Wider windows have their icons on the tab rail
            if (webPanels?.panels()?.all.isNullOrEmpty().not()) submenuItem(MoreSubmenu.WEB_PANELS, WebPanelsIcon)
        }
        divider()
        RemMenuItem(
            text = { Text("Bookmarks") },
            leadingIcon = { MenuIcon(Icons.Outlined.StarBorder) },
            onClick = run(onOpenBookmarks),
            modifier = Modifier.testTag("menu_bookmarks")
        )
        RemMenuItem(
            text = { Text("History") },
            leadingIcon = { MenuIcon(Icons.Outlined.History) },
            trailingIcon = hint(BrowserShortcut.OPEN_HISTORY),
            onClick = run(onOpenHistory),
            modifier = Modifier.testTag("menu_history")
        )
        if (onShowOtherDevices != null) {
            RemMenuItem(
                text = { Text("Tabs on other devices") },
                leadingIcon = { MenuIcon(Icons.Outlined.Sync) },
                onClick = run(onShowOtherDevices),
                modifier = Modifier.testTag("menu_other_devices")
            )
        }
        RemMenuItem(
            text = { Text("Downloads") },
            leadingIcon = { MenuIcon(Icons.Outlined.FileDownload) },
            trailingIcon = hint(BrowserShortcut.OPEN_DOWNLOADS),
            onClick = run(onOpenDownloads),
            modifier = Modifier.testTag("menu_downloads")
        )
        RemMenuItem(
            text = { Text("Extensions") },
            leadingIcon = { MenuIcon(Icons.Outlined.Extension) },
            onClick = run(onOpenExtensions),
            modifier = Modifier.testTag("menu_extensions")
        )
        // Toolbar buttons of enabled extensions, e.g. a content blocker's popup. Wider windows
        // show them at the bottom of the tab rail instead.
        if (compact) {
            extensions.forEach { extension ->
                ExtensionMenuItem(
                    extension = extension,
                    onClick = run { onTriggerExtensionAction(extension.id) },
                    modifier = Modifier.padding(start = 12.dp)
                )
            }
        }
        divider()
        if (hasKeyboard) {
            RemMenuItem(
                text = { Text("Keyboard shortcuts") },
                leadingIcon = { MenuIcon(Icons.Outlined.Keyboard) },
                onClick = run(onShowKeyboardShortcuts),
                modifier = Modifier.testTag("menu_keyboard_shortcuts")
            )
        }
        RemMenuItem(
            text = { Text("Settings") },
            leadingIcon = { MenuIcon(Icons.Outlined.Settings) },
            trailingIcon = hint(BrowserShortcut.OPEN_SETTINGS),
            onClick = run(onOpenSettings),
            modifier = Modifier.testTag("menu_settings")
        )
    }
}

/** What takes the place of the More menu's rows when asked for. */
private enum class MoreSubmenu(val title: String, val testTag: String) {
    PAGE_TOOLS("Page tools", "menu_page_tools"),
    WEB_PANELS("Web panels", "menu_web_panels")
}

/** More → "Zoom  −  100%  +". Not a row to click: its buttons are, and the menu stays open for them. */
@Composable
private fun ZoomMenuRow(percent: Int, enabled: Boolean, onZoom: (ZoomChange) -> Unit) {
    val colors = MaterialTheme.colorScheme
    val alpha = if (enabled) 1f else 0.38f
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .padding(start = 16.dp, end = 4.dp)
            .testTag("menu_zoom"),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Outlined.ZoomIn,
            contentDescription = null,
            tint = colors.onSurfaceVariant.copy(alpha = alpha),
            modifier = Modifier.size(RemDimens.IconSize)
        )
        Text(
            text = "Zoom",
            style = MaterialTheme.typography.labelLarge,
            color = colors.onSurface.copy(alpha = alpha),
            modifier = Modifier.weight(1f).padding(start = 8.dp)
        )
        ZoomStepper(percent = percent, onChange = onZoom, tag = "menu_zoom", enabled = enabled, showKeys = true)
    }
}

/**
 * More → "Clear cookies and site data for x.com", the site's name in a heavier weight, so the
 * one site it touches stands out from the words around it.
 */
@Composable
private fun ClearSiteDataMenuItem(siteName: String, onClick: () -> Unit) {
    val label = remember(siteName) { clearSiteDataLabel(siteName) }
    RemMenuItem(
        text = { Text(label) },
        leadingIcon = { MenuIcon(Icons.Outlined.Cookie) },
        onClick = onClick,
        modifier = Modifier.testTag("menu_clear_site_data")
    )
}

/** "Clear cookies and site data for [siteName]", with the name emphasised. */
internal fun clearSiteDataLabel(siteName: String): AnnotatedString = buildAnnotatedString {
    append("Clear cookies and site data for ")
    withStyle(SpanStyle(fontWeight = FontWeight.Bold)) { append(siteName) }
}

/**
 * A More menu row's icon: the one the command palette shows for the same command, at the
 * chrome's icon size, in the menu's own colour for it (onSurfaceVariant, dimmed when the row is
 * off). The row's text names it, so the icon is not read out.
 */
@Composable
private fun MenuIcon(icon: ImageVector) {
    Icon(imageVector = icon, contentDescription = null, modifier = Modifier.size(RemDimens.IconSize))
}

/** Preset sizes for the first pane of a two-pane split. */
private val SPLIT_PRESETS = listOf(0.5f to "50 / 50", 0.7f to "70 / 30")

/** [LayoutMode.SPLIT_1_2] in the Split menu. */
private const val ONE_AND_TWO_LABEL = "One left, two right"

/**
 * Everything about the split in one menu, opened from the Split button beside More.
 *
 * With one page on screen it offers the ways to split. While a split is open it also holds the
 * controls that act on the split as a whole (swap, size, close), so the panes need no row of
 * controls above them and keep the whole height of the window.
 */
@Composable
private fun SplitMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    anchor: MenuAnchor,
    uiState: BrowserUiState,
    splitRatios: () -> SplitRatios,
    onSelectLayout: (LayoutMode) -> Unit,
    onSplit: (currentOnLeft: Boolean) -> Unit,
    onSwapPanes: () -> Unit,
    onSetSplitPreset: (Float) -> Unit,
    onClosePane: () -> Unit,
    onToggleLinksBeside: () -> Unit
) {
    val colors = MaterialTheme.colorScheme

    /**
     * A row; [selected] is null for an action, and true or false for one of a set of choices
     * (the split's layout and size), which Material draws as a selectable menu item: the current
     * one filled and ticked, so it is not told apart by colour alone.
     */
    @Composable
    fun item(
        label: String,
        tag: String,
        selected: Boolean? = null,
        shortcut: BrowserShortcut? = null,
        leading: @Composable (tint: Color) -> Unit,
        onClick: () -> Unit
    ) {
        val run = {
            onDismiss()
            onClick()
        }
        val hint: (@Composable () -> Unit)? = shortcut?.let { command -> { ShortcutHint(command) } }
        if (selected != null) {
            RemSelectableMenuItem(
                text = { Text(label) },
                selected = selected,
                onClick = run,
                leadingIcon = { leading(LocalContentColor.current) },
                trailingIcon = hint,
                modifier = Modifier.testTag(tag)
            )
        } else {
            RemMenuItem(
                text = { Text(label) },
                onClick = run,
                leadingIcon = { leading(LocalContentColor.current) },
                trailingIcon = hint,
                modifier = Modifier.testTag(tag)
            )
        }
    }

    /** A layout: one of the choices while a split is open, a way to start one before. */
    @Composable
    fun layoutItem(label: String, mode: LayoutMode, tag: String, shortcut: BrowserShortcut? = null, onClick: () -> Unit) {
        item(
            label = label,
            tag = tag,
            selected = if (uiState.isSplit) uiState.layoutMode == mode else null,
            shortcut = shortcut,
            leading = { tint -> LayoutGlyph(mode = mode, color = tint) },
            onClick = onClick
        )
    }

    @Composable
    fun sectionLabel(text: String) {
        Text(
            text = text,
            style = MaterialTheme.typography.labelMedium,
            color = colors.onSurfaceVariant,
            // In line with the rows' icons: 4dp inset and 12dp padding (RemMenuItem)
            modifier = Modifier
                .padding(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 4.dp)
                .semantics { heading() }
        )
    }

    @Composable
    fun linksBesideItem() {
        LinksBesideMenuItem(tab = uiState.activeTab) {
            onDismiss()
            onToggleLinksBeside()
        }
    }

    val mode = uiState.layoutMode
    RemDropdownMenu(expanded = expanded, onDismissRequest = onDismiss, anchor = anchor) {
        if (!uiState.isSplit) {
            layoutItem("Split right", LayoutMode.SPLIT_1X2, "layout_1x2", BrowserShortcut.LAYOUT_SIDE_BY_SIDE) { onSplit(true) }
            layoutItem("Split left", LayoutMode.SPLIT_1X2, "split_left") { onSplit(false) }
            HorizontalDivider(color = colors.outlineVariant)
            layoutItem("Stacked", LayoutMode.SPLIT_2X1, "layout_2x1", BrowserShortcut.LAYOUT_STACKED) {
                onSelectLayout(LayoutMode.SPLIT_2X1)
            }
            layoutItem("Grid", LayoutMode.GRID_2X2, "layout_2x2", BrowserShortcut.LAYOUT_GRID) { onSelectLayout(LayoutMode.GRID_2X2) }
            layoutItem(ONE_AND_TWO_LABEL, LayoutMode.SPLIT_1_2, "layout_1_2", BrowserShortcut.LAYOUT_ONE_AND_TWO) {
                onSelectLayout(LayoutMode.SPLIT_1_2)
            }
            HorizontalDivider(color = colors.outlineVariant)
            linksBesideItem()
        } else {
        item(
            label = "Swap panes",
            tag = "split_swap",
            leading = { tint ->
                Icon(Icons.Outlined.SwapHoriz, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            },
            onClick = onSwapPanes
        )
        linksBesideItem()

        // One divider to size against: the presets only mean something with two panes
        if (mode != null && uiState.paneCount == 2) {
            HorizontalDivider(color = colors.outlineVariant)
            sectionLabel("Size")
            val ratios = splitRatios()
            val current = if (mode == LayoutMode.SPLIT_2X1) ratios.vertical else ratios.horizontal
            SPLIT_PRESETS.forEach { (fraction, label) ->
                item(
                    label = label,
                    tag = "split_preset_${(fraction * 100).toInt()}",
                    selected = abs(current - fraction) < 0.01f,
                    leading = { tint -> LayoutGlyph(mode = mode, color = tint, firstPaneFraction = fraction) },
                    onClick = { onSetSplitPreset(fraction) }
                )
            }
        }

        HorizontalDivider(color = colors.outlineVariant)
        sectionLabel("Layout")
        // Changes the arrangement only; which page sits where is left to Swap panes
        layoutItem("Side by side", LayoutMode.SPLIT_1X2, "layout_1x2") { onSelectLayout(LayoutMode.SPLIT_1X2) }
        layoutItem("Stacked", LayoutMode.SPLIT_2X1, "layout_2x1", BrowserShortcut.LAYOUT_STACKED) { onSelectLayout(LayoutMode.SPLIT_2X1) }
        layoutItem("Grid", LayoutMode.GRID_2X2, "layout_2x2", BrowserShortcut.LAYOUT_GRID) { onSelectLayout(LayoutMode.GRID_2X2) }
        layoutItem(ONE_AND_TWO_LABEL, LayoutMode.SPLIT_1_2, "layout_1_2", BrowserShortcut.LAYOUT_ONE_AND_TWO) {
            onSelectLayout(LayoutMode.SPLIT_1_2)
        }

        HorizontalDivider(color = colors.outlineVariant)
        // The focused pane goes and its neighbour takes the room; its tab stays in the rail
        item(
            label = "Close this pane",
            tag = "split_close_pane",
            leading = { tint ->
                Icon(Icons.Outlined.Remove, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            },
            onClick = onClosePane
        )
        // The focused page stays, full size; the other tabs remain open in the rail
        item(
            label = "Close split",
            tag = "layout_1x1",
            shortcut = BrowserShortcut.TOGGLE_SPLIT_VIEW,
            leading = { tint ->
                Icon(Icons.Outlined.Close, contentDescription = null, tint = tint, modifier = Modifier.size(20.dp))
            },
            onClick = { onSelectLayout(LayoutMode.SINGLE_1X1) }
        )
        }
    }
}
