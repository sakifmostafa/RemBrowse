package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.data.BrowserStateRepository
import com.rembrowser.rembrowse.data.BrowsingHistoryStore
import com.rembrowser.rembrowse.data.ClosedTabStore
import com.rembrowser.rembrowse.data.DeclaredSiteIconStore
import com.rembrowser.rembrowse.data.NoBrowsingHistory
import com.rembrowser.rembrowse.data.NoClosedTabs
import com.rembrowser.rembrowse.data.NoDeclaredSiteIcons
import com.rembrowser.rembrowse.data.NoSiteIconCache
import com.rembrowser.rembrowse.data.NoWebPanels
import com.rembrowser.rembrowse.data.SiteIconCache
import com.rembrowser.rembrowse.data.WebPanelStore
import com.rembrowser.rembrowse.engine.BrowserEngine
import com.rembrowser.rembrowse.engine.BrowserSessionHandle
import com.rembrowser.rembrowse.engine.ClickedLink
import com.rembrowser.rembrowse.engine.SessionEventListener
import com.rembrowser.rembrowse.engine.SessionNavigationUpdate
import com.rembrowser.rembrowse.engine.SitePermissionAsk
import com.rembrowser.rembrowse.model.AccentColor
import com.rembrowser.rembrowse.model.BesidePlace
import com.rembrowser.rembrowse.model.BookmarkFolder
import com.rembrowser.rembrowse.model.BookmarkFolderIcons
import com.rembrowser.rembrowse.model.BookmarkHtml
import com.rembrowser.rembrowse.model.BookmarkItem
import com.rembrowser.rembrowse.model.BookmarkShelf
import com.rembrowser.rembrowse.model.CustomSearchEngine
import com.rembrowser.rembrowse.model.CustomSearchEngines
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.BrowserUiState
import com.rembrowser.rembrowse.model.ClearableSite
import com.rembrowser.rembrowse.model.ClosedTab
import com.rembrowser.rembrowse.model.DeclaredSiteIcon
import com.rembrowser.rembrowse.model.DownloadRequest
import com.rembrowser.rembrowse.model.DropZone
import com.rembrowser.rembrowse.model.FindInPageState
import com.rembrowser.rembrowse.model.GroupedTabs
import com.rembrowser.rembrowse.model.HistoryEntry
import com.rembrowser.rembrowse.model.HistoryMarks
import com.rembrowser.rembrowse.model.HomePage
import com.rembrowser.rembrowse.model.HomeScreenPage
import com.rembrowser.rembrowse.model.InterfaceSize
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.model.MAX_CLOSED_TABS
import com.rembrowser.rembrowse.model.PageContextMenu
import com.rembrowser.rembrowse.model.PageMenuAction
import com.rembrowser.rembrowse.model.PagePrompt
import com.rembrowser.rembrowse.model.PageRendering
import com.rembrowser.rembrowse.model.PageZoom
import com.rembrowser.rembrowse.model.PageAddress
import com.rembrowser.rembrowse.model.PaneNode
import com.rembrowser.rembrowse.model.PermissionAnswer
import com.rembrowser.rembrowse.model.PermissionRequest
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.PrintPreview
import com.rembrowser.rembrowse.model.ReaderState
import com.rembrowser.rembrowse.model.ReaderStyle
import com.rembrowser.rembrowse.model.SearchEngine
import com.rembrowser.rembrowse.model.SettingsSection
import com.rembrowser.rembrowse.model.SiteDataNotice
import com.rembrowser.rembrowse.model.MediaCommand
import com.rembrowser.rembrowse.model.TabGroup
import com.rembrowser.rembrowse.model.TabGroupColors
import com.rembrowser.rembrowse.model.TabGroups
import com.rembrowser.rembrowse.model.TabMedia
import com.rembrowser.rembrowse.model.TabSlot
import com.rembrowser.rembrowse.model.TabSound
import com.rembrowser.rembrowse.model.VideoNotice
import com.rembrowser.rembrowse.model.SiteIcons
import com.rembrowser.rembrowse.model.SiteOrigins
import com.rembrowser.rembrowse.model.SitePermissionEntry
import com.rembrowser.rembrowse.model.SitePermissionKind
import com.rembrowser.rembrowse.model.SitePermissionState
import com.rembrowser.rembrowse.model.SplitOrientation
import com.rembrowser.rembrowse.model.SplitRatios
import com.rembrowser.rembrowse.model.TerminalTarget
import com.rembrowser.rembrowse.model.TerminalUrls
import com.rembrowser.rembrowse.model.ThemeMode
import com.rembrowser.rembrowse.model.WebPanels
import com.rembrowser.rembrowse.model.Workspace
import com.rembrowser.rembrowse.model.WorkspaceIcons
import com.rembrowser.rembrowse.model.WorkspacePanes
import com.rembrowser.rembrowse.model.Workspaces
import com.rembrowser.rembrowse.model.activePageId
import com.rembrowser.rembrowse.model.besidePlaceOf
import com.rembrowser.rembrowse.model.canBeReopened
import com.rembrowser.rembrowse.model.changingTabs
import com.rembrowser.rembrowse.model.contentOf
import com.rembrowser.rembrowse.model.groupedTabs
import com.rembrowser.rembrowse.model.hasPrivateTabs
import com.rembrowser.rembrowse.model.page
import com.rembrowser.rembrowse.model.paneShowing
import com.rembrowser.rembrowse.model.panesOf
import com.rembrowser.rembrowse.model.reluctanceToShow
import com.rembrowser.rembrowse.model.reopening
import com.rembrowser.rembrowse.model.tabsOf
import com.rembrowser.rembrowse.model.withPage
import com.rembrowser.rembrowse.model.withoutPlacesLeft
import com.rembrowser.rembrowse.model.withoutPrivateTabs
import com.rembrowser.rembrowse.model.ZoomChange
import com.rembrowser.rembrowse.model.zoomed
import com.rembrowser.rembrowse.util.DownloadFileNames
import com.rembrowser.rembrowse.sync.BookmarkShelfContent
import com.rembrowser.rembrowse.sync.HistoryRemovals
import com.rembrowser.rembrowse.sync.SyncedHistory
import com.rembrowser.rembrowse.util.UrlResolver
import java.io.File
import java.io.FileInputStream
import java.io.IOException
import java.util.UUID
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** The most pages the history keeps; the oldest drop off. */
const val MAX_HISTORY_ENTRIES = 1_000

/** Settings lists site permissions by site, then by kind. */
private val sitePermissionOrder = compareBy<SitePermissionEntry>(
    { it.displayHost },
    { it.origin },
    { it.embeddedOrigin.orEmpty() },
    { it.kind }
)

/**
 * How long after the print screen closes a page's own `window.print()` is ignored, so a page
 * that prints in a loop gives the user time to leave it.
 */
private const val PAGE_PRINT_COOLDOWN_MS = 3_000L

/**
 * How long the system's Back waits for a page's answer to it (see [BrowserViewModel.goBack]).
 * After that a page that hasn't answered, a hung one, no longer holds Back up.
 */
internal const val BACK_ANSWER_WAIT_MS = 1_000L

/** The system's Back, offered to the page in [tabId] at [askedAt] (the clock's time) and not answered yet. */
private class BackOffer(val tabId: String, val askedAt: Long)

class BrowserViewModel(
    private val engine: BrowserEngine,
    private val repository: BrowserStateRepository,
    private val idGenerator: () -> String = { UUID.randomUUID().toString() },
    private val historyStore: BrowsingHistoryStore = NoBrowsingHistory,
    private val clock: () -> Long = System::currentTimeMillis,
    /**
     * The device is a phone (EngineConfig.isPhone): new tabs there ask for mobile sites until
     * the user chooses otherwise (see [forDevice]).
     */
    private val isPhone: Boolean = false,
    /**
     * The site icons kept between launches. They name the sites visited, so they go when the
     * history is cleared, and at each start while history is off (see [clearHistory]).
     */
    private val siteIcons: SiteIconCache = NoSiteIconCache,
    /**
     * The icons each site names for itself, kept between launches with the history and cleared
     * with it, like [siteIcons].
     */
    private val declaredIconStore: DeclaredSiteIconStore = NoDeclaredSiteIcons,
    /** The tabs closed last, kept between launches with the history and cleared with it. */
    private val closedTabStore: ClosedTabStore = NoClosedTabs,
    webPanelStore: WebPanelStore = NoWebPanels
) : SyncedBrowser, SyncedHistory {
    private val _uiState = MutableStateFlow(BrowserUiState())
    override val uiState: StateFlow<BrowserUiState> = _uiState.asStateFlow()

    /** The sites at the side of the window. Their pages are looked up by [page], never among the tabs. */
    val webPanels = WebPanelCommands(_uiState, engine, webPanelStore, this, sync = ::syncSessions, letGoOf = ::letGoOf)

    /** Pages visited, most recent first; one entry per address (see [HistoryEntry]). */
    private val _history = MutableStateFlow(historyStore.load())
    override val history: StateFlow<List<HistoryEntry>> = _history.asStateFlow()
    override val historyRemovals = HistoryRemovals(historyStore.loadMarks(), ::saveHistoryMarks)

    /** The tabs closed last, newest first, for "Reopen closed tab" ([reopenClosedTab]). */
    private val _closedTabs = MutableStateFlow(closedTabStore.load().take(MAX_CLOSED_TABS))
    val closedTabs: StateFlow<List<ClosedTab>> = _closedTabs.asStateFlow()

    /**
     * The icons each site's pages name for themselves (`<link rel="icon">` and the like), by
     * origin, the sites heard from last at the end. SiteIcon tries them before `/favicon.ico`.
     */
    private val _declaredSiteIcons = MutableStateFlow(declaredIconStore.load())
    val declaredSiteIcons: StateFlow<Map<String, List<DeclaredSiteIcon>>> = _declaredSiteIcons.asStateFlow()

    /**
     * What [declaredIconStore] holds: the sites heard from while history was on. Sites heard
     * from while it was off are shown, but never saved, also after history is turned back on.
     */
    private var savedSiteIcons = _declaredSiteIcons.value

    // Kept apart from uiState: typing in the find bar should not recompose the whole screen
    private val _findInPage = MutableStateFlow<FindInPageState?>(null)
    val findInPage: StateFlow<FindInPageState?> = _findInPage.asStateFlow()

    /** The context menu open on a page, if any. Also kept apart from uiState. */
    private val _pageMenu = MutableStateFlow<PageContextMenu?>(null)
    val pageMenu: StateFlow<PageContextMenu?> = _pageMenu.asStateFlow()

    /** The page on RemBrowse's print screen, or null when the screen is closed. */
    private val _printPreview = MutableStateFlow<PrintPreview?>(null)
    val printPreview: StateFlow<PrintPreview?> = _printPreview.asStateFlow()
    private var printPreviewSerial = 0L

    /**
     * The note that cookies and site data were cleared (or that the engine refused to), shown for a few
     * seconds; null when there is none. Kept apart from uiState, like [findInPage].
     */
    private val _siteDataNotice = MutableStateFlow<SiteDataNotice?>(null)
    val siteDataNotice: StateFlow<SiteDataNotice?> = _siteDataNotice.asStateFlow()
    private var siteDataNoticeSerial = 0L

    /**
     * What each tab's page plays. Apart from [uiState], as a page may report its position often,
     * which nothing on the screen shows.
     */
    private val _tabMedia = MutableStateFlow<Map<String, TabMedia>>(emptyMap())
    val tabMedia: StateFlow<Map<String, TabMedia>> = _tabMedia.asStateFlow()

    /** Why a video isn't in a small window, over the bottom of the window for a moment. */
    private val _videoNotice = MutableStateFlow<VideoNotice?>(null)
    val videoNotice: StateFlow<VideoNotice?> = _videoNotice.asStateFlow()

    /** The tab whose video is in the picture-in-picture window, which is then all of RemBrowse on screen. */
    private var pictureInPictureTabId: String? = null

    /**
     * Whether a pane made for a link goes below its page instead of to the right of it: the window
     * is a phone's held upright, too narrow for two pages side by side.
     */
    var opensPanesBelow = false

    /** Counts the times the reader found no article after all; null once the note about it is gone. */
    private val _readerFailure = MutableStateFlow<Long?>(null)
    val readerFailure: StateFlow<Long?> = _readerFailure.asStateFlow()
    private var readerFailureSerial = 0L

    /** When the print screen last closed (null: never), so a page cannot reopen it at once. */
    private var printPreviewClosedAt: Long? = null

    /**
     * Sites waiting for the user's answer about a permission, oldest first. Each pane shows the
     * oldest one for its own tab; requests from tabs not on screen wait until they are.
     */
    private val _permissionRequests = MutableStateFlow<List<PermissionRequest>>(emptyList())
    val permissionRequests: StateFlow<List<PermissionRequest>> = _permissionRequests.asStateFlow()

    /** Every remembered site permission decision, for Settings (see [refreshSitePermissions]). */
    private val _sitePermissions = MutableStateFlow<List<SitePermissionEntry>>(emptyList())
    val sitePermissions: StateFlow<List<SitePermissionEntry>> = _sitePermissions.asStateFlow()

    /** The engine's side of each request in [permissionRequests], by request id. */
    private val pendingPermissions = mutableMapOf<String, SitePermissionAsk>()

    /**
     * "Allow this time" grants per tab: [kinds] for the page's site [origin], kept while the tab
     * stays on that site. In memory only, so they also end when the app does.
     */
    private data class AllowedOnce(val origin: String, val kinds: Set<SitePermissionKind>)

    private val allowedOnce = mutableMapOf<String, AllowedOnce>()

    /**
     * What each tab's page is capturing now ([devices]: camera, microphone), and the origin of
     * that page as the engine committed to it: the site whose decision the capture runs on.
     */
    private data class Capture(val pageOrigin: String?, val devices: Set<SitePermissionKind>)

    private val captures = mutableMapOf<String, Capture>()

    private val sessionListener = object : SessionEventListener {
        override fun onSessionUpdated(tabId: String, update: SessionNavigationUpdate) {
            // The engine also reports addresses it failed to load, such as a rem:// link a page
            // navigated to. Accepting one would turn a web tab into the settings page, so an
            // internal address is never taken from the engine.
            val reportsInternalUrl = update.url?.let(::isInternalUrl) == true
            applySessionUpdate(tabId, if (reportsInternalUrl) update.copy(url = null) else update)
        }

        private fun applySessionUpdate(tabId: String, update: SessionNavigationUpdate) {
            // The page the tab is on. One that only started loading isn't on screen yet and may
            // never be: until it comes the tab keeps the address, the title and the lock of the
            // page that is
            val shownUrl = update.url?.takeUnless { update.isPageStart }
            // A tab Home sent to the start page: arriving there, or anywhere else, settles it
            val arrivedAtStartPage = if (tabId in tabsGoingToStartPage && shownUrl != null) {
                tabsGoingToStartPage -= tabId
                if (shownUrl == BrowserTab.NEW_TAB_URL) setOf(tabId) else emptySet()
            } else {
                emptySet()
            }
            // A new page has its own matches; the bar stays open, ready to search it again
            if (update.isPageStart && _findInPage.value?.tabId == tabId) {
                _findInPage.update { it?.copy(result = null) }
            }
            // A menu about the page that was there goes with it
            if (update.isPageStart && _pageMenu.value?.tabId == tabId) _pageMenu.value = null
            if (update.isPageStart) onNewDocument(tabId, update.url)
            // A new session's own about:blank is no content
            if (!shownUrl.isNullOrBlank() && shownUrl != BrowserTab.NEW_TAB_URL) tabsWithContent += tabId
            _uiState.update { state ->
                val newState = state.withPage(tabId) { tab ->
                    // An internal page is drawn by the app. Whatever a session still reports
                    // for that tab (a late about:blank, say) is not what is on screen.
                    if (tab.isInternalPage) {
                        tab
                    } else {
                        // Home took a tab a page opened to the start page: from here it is an
                        // ordinary tab, which shows the start page (one a page opened shows web
                        // content even at about:blank) and is not closed by Back or a download
                        val homeReached = tab.id in arrivedAtStartPage
                        tab.copy(
                            openedByPage = tab.openedByPage && !homeReached,
                            openerTabId = tab.openerTabId.takeUnless { homeReached },
                            besidePlace = tab.besidePlace.takeUnless { homeReached },
                            url = shownUrl ?: tab.url,
                            title = update.title ?: tab.title,
                            isLoading = update.isLoading ?: tab.isLoading,
                            progress = update.progress ?: tab.progress,
                            canGoBack = update.canGoBack ?: tab.canGoBack,
                            canGoForward = update.canGoForward ?: tab.canGoForward,
                            isSecure = update.isSecure ?: tab.isSecure,
                            crashed = update.crashed ?: tab.crashed
                        )
                    }
                }
                val syncedInput = if (!newState.isAddressBarFocused && newState.activeTabId == tabId && shownUrl != null) {
                    addressTextFor(newState.activeTab)
                } else {
                    newState.addressBarInput
                }
                newState.copy(addressBarInput = syncedInput)
            }
            if (shownUrl != null || update.title != null) {
                persistCurrentState()
            }
            recordHistory(tabId, shownUrl.takeUnless { update.isAddressOnly }, update.title)
        }

        override fun onNewTabRequested(url: String, openerTabId: String?, isPrivate: Boolean) {
            // Web content and extensions cannot open the browser's own pages. No tab is
            // created, so the engine reports the window as not opened.
            if (isInternalUrl(url)) return
            val state = _uiState.value
            if (openerTabId != null && state.panels[openerTabId] != null) {
                webPanels.open(url, openerTabId, inForeground = true, isPrivate = isPrivate)
                return
            }
            val opener = state.tabs.firstOrNull { it.id == openerTabId }
            val openerPane = opener?.let { state.paneIndexOf(it.id) }
            if (opener != null && (openerPane == -1 || state.panels.isActive)) {
                // Nobody is looking at that page, which is in a tab behind or in another workspace, or
                // the user has gone to the web panel: it can do this seconds after it was clicked. Its
                // tab opens beside it, and what is on screen stays there, with the keyboard: a
                // terminal's password may be half typed.
                openTabInBackground(url, opener.id, isPrivate, backToOpener = true)
                return
            }
            openNewTab(
                url = url,
                assignToPane = openerPane ?: state.activePaneIndex,
                desktopMode = opener?.desktopMode,
                openedByPage = true,
                openerTabId = opener?.id,
                isPrivate = isPrivate
            )
        }

        override fun onCloseRequested(tabId: String) {
            val tab = _uiState.value.tabs.firstOrNull { it.id == tabId } ?: return
            // A page may close only a tab a page opened, never one the user opened
            if (!tab.openedByPage) return
            // Nothing the user closed, so nothing to offer again: a sign-in popup, mostly
            leavingTypingAlone { closeReturningToOpener(tabId, remember = false) }
        }

        override fun onPromptRequested(prompt: PagePrompt) {
            _uiState.update { it.copy(pendingPrompts = it.pendingPrompts + prompt) }
        }

        override fun onPromptDismissed(promptId: String) {
            resolvePrompt(promptId)
        }

        override fun onFullScreenChanged(tabId: String, fullScreen: Boolean) {
            if (!fullScreen) {
                _uiState.update { if (it.fullscreenTabId == tabId) it.copy(fullscreenTabId = null) else it }
            } else if (_uiState.value.activePageId == tabId) {
                _uiState.update { it.copy(fullscreenTabId = tabId) }
            } else {
                // Only the tab in front takes the window, and the keyboard with it. A page in a pane
                // behind can ask seconds after it was clicked, when a terminal is being typed into
                // beside it, and one nobody can see has no business with either.
                engine.getSession(tabId)?.exitFullScreen()
            }
            // The panes behind a fullscreen page pause, and wake again when it ends
            syncSessions()
        }

        override fun onContextMenuRequested(menu: PageContextMenu) {
            val state = _uiState.value
            val tab = state.page(menu.tabId) ?: return
            // Only a page on screen can have been clicked, and not one under a fullscreen page
            if (!tab.isWebPage || tab.id !in state.visiblePageIds) return
            if (state.fullscreenTabId != null && state.fullscreenTabId != tab.id) return
            _pageMenu.value = menu
        }

        override fun onPrintReady(tabId: String, pdfPath: String, documentName: String, requestedByPage: Boolean) {
            // A page's print() never replaces what is on the print screen, and cannot reopen it
            // the moment it closes: a page printing in a loop must not lock the user out
            val closedAt = printPreviewClosedAt
            // A clock set back makes the time since negative: no reason to hold the page back
            val justClosed = closedAt != null && clock() - closedAt in 0 until PAGE_PRINT_COOLDOWN_MS
            if (requestedByPage && (_printPreview.value != null || justClosed)) {
                File(pdfPath).delete()
                return
            }
            val state = _uiState.value
            val tab = state.page(tabId)
            // Only a page on screen prints, and not one under another page in fullscreen
            val onScreen = tab != null && tab.isWebPage && tab.id in state.visiblePageIds &&
                (state.fullscreenTabId == null || state.fullscreenTabId == tab.id)
            if (!onScreen) {
                File(pdfPath).delete()
                return
            }
            // A new print replaces one still on screen
            _printPreview.value?.let { File(it.pdfPath).delete() }
            closeFindInPage()
            _pageMenu.value = null
            _printPreview.value = PrintPreview(
                tabId = tabId,
                pdfPath = pdfPath,
                documentName = documentName,
                pageUrl = tab.url,
                serial = ++printPreviewSerial,
                isPrivate = tab.isPrivate
            )
        }

        override fun onOpenLinkRequested(tabId: String, url: String, inForeground: Boolean) {
            val state = _uiState.value
            val tab = state.page(tabId) ?: return
            val pane = state.paneIndexOf(tab.id)
            // Only a page on screen can have been clicked, and not one under a fullscreen page
            if (!tab.isWebPage || tab.id !in state.visiblePageIds) return
            if (state.fullscreenTabId != null && state.fullscreenTabId != tab.id) return
            if (state.panels[tab.id] != null) {
                webPanels.open(url, tab.id, inForeground)
                return
            }
            if (inForeground) {
                openNewTab(
                    url = url,
                    assignToPane = pane,
                    desktopMode = tab.desktopMode,
                    openedByPage = true,
                    openerTabId = tab.id
                )
            } else {
                openTabInBackground(url, tab.id)
            }
        }

        override fun onLinkClicked(tabId: String, link: ClickedLink) {
            val state = _uiState.value
            val tab = state.tabs.firstOrNull { it.id == tabId && it.isWebPage && it.opensLinksBeside }
            // As above, and it may have been turned off since the click
            val isCovered = state.fullscreenTabId != null && state.fullscreenTabId != tabId
            val place = if (isCovered) null else state.besidePlaceOf(tabId)
            if (tab == null || place == null) link.leaveToPage() else openAt(place, link.url, tab) { it.follow(link) }
        }

        override fun onZoomRequested(tabId: String, change: ZoomChange) {
            // Only a page on screen can have the pointer over it
            if (tabId in _uiState.value.visiblePageIds) zoomPage(change, tabId)
        }

        override fun leavesByLink(tabId: String, url: String): Boolean = webPanels.leavesByLink(tabId, url)

        override fun onReaderChanged(tabId: String, state: ReaderState) = setReaderState(tabId, state)

        override fun onReaderFailed(tabId: String) {
            if (_uiState.value.paneIndexOf(tabId) >= 0) _readerFailure.value = ++readerFailureSerial
        }

        override fun onSiteIconsDeclared(tabId: String, pageUrl: String, icons: List<DeclaredSiteIcon>) {
            val tab = _uiState.value.page(tabId) ?: return
            // Which sites a private tab was on is nobody's to know once it has closed
            if (tab.isPrivate) return
            val origin = SiteOrigins.originOf(pageUrl) ?: return
            _declaredSiteIcons.value = SiteIcons.withSite(_declaredSiteIcons.value, origin, icons)
            // With history off they are kept for this run only, like the history itself
            if (!_uiState.value.settings.keepHistory) return
            val saved = SiteIcons.withSite(savedSiteIcons, origin, icons)
            if (saved === savedSiteIcons) return
            savedSiteIcons = saved
            saveDeclaredIcons(saved)
        }

        override fun onCaptureDevicesChanged(tabId: String, devices: Set<SitePermissionKind>, pageOrigin: String?) {
            if (devices.isEmpty()) captures.remove(tabId) else captures[tabId] = Capture(pageOrigin, devices)
        }

        override fun onSitePermissionsChanged() {
            refreshSitePermissions()
        }

        override fun onDevToolsAttention(tabId: String) {
            val state = _uiState.value
            val tab = state.tabs.firstOrNull { it.id == tabId } ?: return
            if (tabId in state.paneTabIds && state.fullscreenTabId == null) return
            onScriptStoppedUnseen?.invoke(tabId, tab.displayTitle.takeUnless { tab.isPrivate })
        }

        override fun onRecordingChanged(tabId: String, recording: Boolean) {
            val changed = if (recording) recordingTabIds.add(tabId) else recordingTabIds.remove(tabId)
            if (changed) syncSessions()
        }

        override fun onMediaChanged(tabId: String, media: TabMedia?) {
            if (media != null && _uiState.value.page(tabId) == null) return
            val wasAudible = _tabMedia.value[tabId]?.audible == true
            _tabMedia.update { if (media == null) it - tabId else it + (tabId to media) }
            showTabSounds()
            // The engine is told which pages are to play on: see syncSessions
            if (wasAudible != (media?.audible == true)) syncSessions()
        }

        override fun onDownloadRequested(request: DownloadRequest) {
            noteFileInstead(request)
            val handler = downloadHandler
            if (handler != null) {
                handler(request)
            } else {
                // Nobody to save it: let go of the connection rather than leave it hanging
                runCatching { request.body.close() }
            }
        }

        override fun onPermissionRequested(ask: SitePermissionAsk) {
            handlePermissionAsk(ask)
        }

        override fun onPermissionRequestWithdrawn(askId: String) {
            if (pendingPermissions.remove(askId) != null) {
                _permissionRequests.update { list -> list.filterNot { it.id == askId } }
            }
        }
    }

    /** Receives the files that pages offer to save. Set by whoever owns the downloads. */
    var downloadHandler: ((DownloadRequest) -> Unit)? = null

    /** Told when the last private tab has closed, for whoever else still lists something of it. */
    var onPrivateTabsClosed: (() -> Unit)? = null

    /** Told of a terminal tab opened again ([reopenClosedTab]), which connects to its host once more. */
    var onTerminalReopened: ((tabId: String, target: TerminalTarget) -> Unit)? = null

    /**
     * Told of a script that the developer tools have stopped in a tab where nobody sees them. A private
     * tab's title is left out: which page it shows is not to be read over another one.
     */
    var onScriptStoppedUnseen: ((tabId: String, title: String?) -> Unit)? = null

    /** Whether the browser window is on screen at all (false while it is minimised or covered). */
    private var windowShown = true

    /** True once a newer browser has taken over what is saved; see [handOver]. */
    private var handedOver = false

    /** True while several tabs are being closed, which are saved together; see [savingOnce]. */
    private var savesHeld = false

    /** What this browser saved last. */
    private var lastPersisted: PersistedBrowserState? = null

    /** Tabs using the camera or microphone, such as a call. They are never paused. */
    private val recordingTabIds = mutableSetOf<String>()

    /**
     * Tabs in which the engine has shown a document since this browser started, and those the user
     * sent to another address after a file had come in them.
     */
    private val tabsWithContent = mutableSetOf<String>()

    /** For a tab a page opened in which only files came: those not saved yet. See [closeTabLeftBehindByDownload]. */
    private val filesInstead = mutableMapOf<String, Set<DownloadRequest>>()

    /**
     * Tabs asked to show the start page ([goHome]) whose engine has not yet reported arriving
     * there. Arriving makes such a tab an ordinary one (see the session listener); a page that
     * refuses to be left, or a load that goes elsewhere, leaves the tab as it is.
     */
    private val tabsGoingToStartPage = mutableSetOf<String>()

    /**
     * When each tab was last the focused one, as a count that only rises, so that of several tabs
     * on the same site the one used last can be shown (see [showTabForSite]). In memory only.
     */
    private val tabFocusedAt = mutableMapOf<String, Long>()
    private var focusCount = 0L

    init {
        restoreInitialState()
        // With history off, the icons of the sites visited last time are not kept either
        if (!_uiState.value.settings.keepHistory) {
            siteIcons.clear()
            forgetDeclaredIcons()
            forgetClosedTabs()
        }
    }

    private fun restoreInitialState() {
        val persisted = forDevice(repository.loadState())
        // In place before any tab is created: new tabs take their defaults from the settings, and
        // go into the workspace in front
        _uiState.value = BrowserUiState(
            settings = persisted.settings,
            workspaces = persisted.workspaces,
            workspaceId = persisted.workspaceId
        )
        webPanels.load()
        val panels = _uiState.value.panels

        // "Open a new tab" at launch: the last session's tabs and layout are dropped, while
        // bookmarks and settings are kept, and the workspaces, each with one new tab.
        val restore = persisted.settings.restoreTabsOnStartup
        val restoredTabs = if (restore) persisted.tabs else emptyList()
        val tabsByWorkspace = persisted.workspaces.associate { workspace ->
            val own = restoredTabs.filter { it.workspaceId == workspace.id }
            workspace.id to own.ifEmpty { listOf(newStartPage(workspace.id)) }.toMutableList()
        }
        val initialTabs = tabsByWorkspace.getValue(persisted.workspaceId)

        val validTabIds = initialTabs.map { it.id }.toSet()
        val savedLayout = if (restore) persisted.layout?.sanitized(validTabIds) else null
        val layout = savedLayout ?: run {
            // A state from before free-form layouts (or a fresh start): one of the fixed ones
            val mode = if (restore) persisted.layoutMode else LayoutMode.SINGLE_1X1
            val paneTabIds = persisted.paneTabIds.filter { it in validTabIds }.toMutableList()
            ensurePaneSlotsFilled(mode.paneCount, initialTabs, paneTabIds, persisted.tabGroups)
            PaneNode.preset(mode, paneTabIds, persisted.splitRatios)
        }

        val paneTabIds = layout.tabIds
        val activePane = persisted.activePaneIndex.coerceIn(0, paneTabIds.lastIndex)
        val activeTab = initialTabs.firstOrNull { it.id == paneTabIds[activePane] }
        val otherPanes = (tabsByWorkspace - persisted.workspaceId).mapValues { (workspaceId, tabs) ->
            val saved = persisted.otherPanes[workspaceId]
            val panes = saved?.layout?.sanitized(tabs.map { it.id }.toSet()) ?: PaneNode.Leaf(tabs.first().id)
            WorkspacePanes(panes, (saved?.activePaneIndex ?: 0).coerceIn(0, panes.tabIds.lastIndex))
        }
        val allTabs = tabsByWorkspace.values.flatten()
        val openTabIds = allTabs.map { it.id }.toSet()

        engine.setEnhancedPrivacy(persisted.settings.enhancedPrivacy)
        engine.setHttpsOnly(persisted.settings.httpsOnly)
        engine.onTabsRestored(openTabIds + panels.all.map { it.id })
        // Before the first page: it loads at its zoom
        engine.setPageZoom(persisted.settings.pageZoom, persisted.settings.siteZoom)
        _uiState.value = BrowserUiState(
            layout = layout,
            splitRatios = persisted.splitRatios.clamped().following(layout),
            tabs = allTabs,
            activePaneIndex = activePane,
            bookmarks = persisted.bookmarks,
            bookmarkFolders = persisted.bookmarkFolders,
            addressBarInput = addressTextFor(activeTab),
            settings = persisted.settings,
            tabGroups = if (restore) persisted.tabGroups else emptyList(),
            workspaces = persisted.workspaces,
            workspaceId = persisted.workspaceId,
            otherPanes = otherPanes,
            panels = panels
        )
        // The app may have ended between the two writes of a closing: such a tab is open, not closed
        updateClosedTabs { tabs -> tabs.filterNot { it.id in openTabIds } }
        // Only tabs that are on screen get a live engine session here. Background tabs are
        // restored the first time they are shown, so launching with many tabs stays cheap.
        syncSessions()
        persistCurrentState()
        refreshSitePermissions()
    }

    /**
     * [state] with the desktop site setting for this kind of device, the first time this version
     * starts (new install or update; [PersistedBrowserState.desktopSiteSetForDevice]): off on a
     * phone, as [setDesktopSiteByDefault] turns it off, so tabs with no site yet follow and tabs
     * already showing one keep their own mode. Tablets and laptops keep what they have. Every save
     * from then on says it was done, so a phone user who turns it back on keeps it.
     */
    private fun forDevice(state: PersistedBrowserState): PersistedBrowserState {
        if (state.desktopSiteSetForDevice || !isPhone) return state
        return state.copy(
            settings = state.settings.copy(desktopSiteByDefault = false),
            tabs = state.tabs.map { if (it.isWebPage) it else it.copy(desktopMode = false) },
            desktopSiteSetForDevice = true
        )
    }

    /**
     * Shows [current] with [layout]. Focus goes to the pane of [focusTabId]; when that tab is not
     * on screen (or none is given) it stays on the pane position it was on. [closingTabId] is a tab
     * that gives up its place there, as it is about to close.
     */
    private fun applyLayout(
        current: BrowserUiState,
        layout: PaneNode = current.layout,
        focusTabId: String? = null,
        closingTabId: String? = null
    ) {
        val paneTabIds = layout.tabIds
        val activePane = paneTabIds.indexOf(focusTabId).takeIf { it >= 0 }
            ?: current.activePaneIndex.coerceIn(0, paneTabIds.lastIndex)
        val activeTab = current.tabs.firstOrNull { it.id == paneTabIds[activePane] }
        // A Back pressed for a pane of another workspace isn't meant for the one there now
        if (current.workspaceId != _uiState.value.workspaceId) backWaitingPane = null
        val next = current.copy(
            layout = layout,
            splitRatios = current.splitRatios.following(layout),
            activePaneIndex = activePane,
            addressBarInput = if (current.isAddressBarFocused) current.addressBarInput else addressTextFor(activeTab)
        ).withoutPlacesLeft()
        _uiState.value = next.copy(panels = webPanels.with(next, closingTabId))
        syncSessions()
        persistCurrentState()
    }

    /** Rearranges the panes into one of the fixed layouts, keeping the tabs already on screen. */
    fun setLayoutMode(mode: LayoutMode) {
        webPanels.letSeePanes()
        val current = _uiState.value
        val tabs = current.tabsOf().toMutableList()
        val paneIds = current.paneTabIds.toMutableList()
        val focusedTabId = current.activeTabId

        ensurePaneSlotsFilled(mode.paneCount, tabs, paneIds, current.tabGroups, besidePrivate = current.activeTab?.isPrivate == true)

        val targetPaneIds = paneIds.take(mode.paneCount).toMutableList()
        // When shrinking layouts (e.g. 2x2 -> 1x1), keep the user's focused tab visible
        // while all other tabs stay open in the tab rail.
        if (focusedTabId != null && focusedTabId !in targetPaneIds) {
            targetPaneIds[0] = focusedTabId
        }
        applyLayout(
            current.changingTabs(current.workspaceId) { it.copy(tabs = tabs) },
            PaneNode.preset(mode, targetPaneIds, current.splitRatios),
            focusedTabId
        )
    }

    /** Shows the tab [tabId] in the focused pane, unless it is in one already. Its workspace comes in front. */
    fun selectTab(tabId: String) {
        val before = _uiState.value
        val tab = before.tabs.firstOrNull { it.id == tabId } ?: return
        // In one step with the workspace, so that the page left in front there isn't loaded for nothing
        val current = Workspaces.goTo(before, tab.workspaceId)
        val existingPane = current.paneIndexOf(tabId)
        if (existingPane >= 0 && current.workspaceId == before.workspaceId) {
            focusPane(existingPane)
            webPanels.giveWay()
            return
        }
        // Out of sight in a collapsed group: the group opens, so the list shows where it is
        val groupId = tab.groupId?.takeIf { TabGroups.isHidden(current.groupedTabs, tabId, current.paneTabIds) }
        val shown = if (groupId == null) {
            current
        } else {
            current.changingTabs(tab.workspaceId) { tabs -> TabGroups.change(tabs, groupId) { it.copy(isCollapsed = false) } }
        }
        val layout = if (existingPane >= 0) {
            current.layout
        } else {
            current.layout.replaceTab(current.paneTabIds[current.activePaneIndex], tabId)
        }
        applyLayout(shown, layout, tabId)
    }

    /** Moves focus to the next ([delta] = 1) or previous ([delta] = -1) tab of the workspace, wrapping around. */
    fun selectAdjacentTab(delta: Int) {
        val current = _uiState.value
        val tabs = current.tabsOf()
        if (tabs.size < 2) return
        val index = tabs.indexOfFirst { it.id == current.activeTabId }
        if (index < 0) return
        selectTab(tabs[Math.floorMod(index + delta, tabs.size)].id)
    }

    /** Resizes the split at [path] by [deltaFraction] of its length. */
    fun resizeSplit(path: String, deltaFraction: Float) {
        _uiState.update { state ->
            val layout = state.layout.updateRatio(path) { it + deltaFraction }
            state.copy(layout = layout, splitRatios = state.splitRatios.following(layout))
        }
    }

    /**
     * Live resize while the divider of the split at [path] is dragged to [ratio], which is kept
     * within the allowed range. Call [commitSplitRatios] when the drag ends.
     */
    fun setSplitRatio(path: String, ratio: Float) {
        _uiState.update { state ->
            val layout = state.layout.updateRatio(path) { ratio }
            if (layout == state.layout) {
                state
            } else {
                state.copy(layout = layout, splitRatios = state.splitRatios.following(layout))
            }
        }
    }

    /** Back to an even split for the divider at [path]. */
    fun resetSplit(path: String) {
        _uiState.update { state ->
            val layout = state.layout.updateRatio(path) { 0.5f }
            state.copy(layout = layout, splitRatios = state.splitRatios.following(layout))
        }
        persistCurrentState()
    }

    /** Resizes the outermost side-by-side split, or the size the next one opens with. */
    fun updateHorizontalSplit(deltaFraction: Float) = resizeFirstSplit(SplitOrientation.ROW, deltaFraction)

    /** Resizes the outermost stacked split, or the size the next one opens with. */
    fun updateVerticalSplit(deltaFraction: Float) = resizeFirstSplit(SplitOrientation.COLUMN, deltaFraction)

    private fun resizeFirstSplit(orientation: SplitOrientation, deltaFraction: Float) {
        val split = _uiState.value.layout.firstSplit(orientation)
        if (split != null) {
            resizeSplit(split.path, deltaFraction)
            return
        }
        _uiState.update { state ->
            val ratios = state.splitRatios
            val updated = if (orientation == SplitOrientation.ROW) {
                ratios.copy(horizontal = ratios.horizontal + deltaFraction)
            } else {
                ratios.copy(vertical = ratios.vertical + deltaFraction)
            }
            state.copy(splitRatios = updated.clamped())
        }
    }

    /** Saves the split once per drag instead of on every pointer move. */
    fun commitSplitRatios() {
        persistCurrentState()
    }

    fun resetSplitRatios() {
        _uiState.update { it.copy(layout = it.layout.withAllRatios(0.5f), splitRatios = SplitRatios.DEFAULT) }
        persistCurrentState()
    }

    fun focusPane(paneIndex: Int) {
        if (paneIndex == WebPanels.PANE) return webPanels.setActive(true)
        val current = _uiState.value
        if (paneIndex !in 0 until current.paneCount) return
        if (paneIndex == current.activePaneIndex) {
            webPanels.setActive(false)
            return
        }
        val paneTab = current.tabForPane(paneIndex)
        _uiState.value = current.copy(
            panels = current.panels.copy(isActive = false),
            activePaneIndex = paneIndex,
            addressBarInput = if (current.isAddressBarFocused) {
                current.addressBarInput
            } else {
                addressTextFor(paneTab)
            }
        )
        syncSessions()
        persistCurrentState()
    }

    fun onAddressBarChange(input: String) {
        _uiState.update { it.copy(addressBarInput = input) }
    }

    fun onAddressBarFocusChange(focused: Boolean) {
        // Half of the bar is under a web panel that lies over the pages: nobody would see what they type
        if (focused) webPanels.giveWay()
        _uiState.update { state ->
            val input = if (!focused) addressTextFor(state.activeTab) else state.addressBarInput
            state.copy(
                isAddressBarFocused = focused,
                addressBarInput = input,
                addressBarTabId = state.activeTabId.takeIf { focused }
            )
        }
    }

    /** The address bar begins anew, for the tab now in front ([BrowserUiState.isAddressForTabBefore]). */
    fun restartAddressBar() {
        _uiState.update { it.withAddressBarFor(it.activeTab) }
    }

    /** With an address bar that has forgotten what was being typed in it and is [tab]'s from now on. */
    private fun BrowserUiState.withAddressBarFor(tab: BrowserTab?): BrowserUiState = copy(
        addressBarInput = addressTextFor(tab),
        addressBarStarts = addressBarStarts + 1,
        addressBarTabId = tab?.id
    )

    /**
     * Makes [change], which a page or an extension asked for. An address being typed meanwhile goes on
     * whatever tab is in front after it: only the user's going to another one ends it
     * ([BrowserUiState.isAddressForTabBefore]). Otherwise a page could have the rest of it typed
     * into itself.
     */
    fun leavingTypingAlone(change: () -> Unit) {
        val wasForTabInFront = _uiState.value.run { addressBarTabId == activeTabId }
        change()
        if (wasForTabInFront) _uiState.update { it.copy(addressBarTabId = it.activeTabId) }
    }

    fun submitAddressBar() {
        val state = _uiState.value
        if (state.addressBarInput.isBlank() || state.isAddressForTabBefore) {
            // Nothing typed (for this tab): just leave edit mode and show the current address again.
            _uiState.update { it.copy(isAddressBarFocused = false, addressBarInput = addressTextFor(it.activeTab)) }
            return
        }
        val resolved = resolve(state.addressBarInput)
        _uiState.update { it.copy(isAddressBarFocused = false, addressBarInput = resolved) }
        navigatePane(state.activePaneIndex, resolved)
    }

    fun navigatePane(paneIndex: Int, rawInput: String) {
        webPanels.giveWay()
        val current = _uiState.value
        val tab = current.tabForPane(paneIndex) ?: return
        val resolvedUrl = resolve(rawInput)
        if (isInternalUrl(resolvedUrl)) {
            // RemBrowse's own pages are drawn by the app; the web engine is not involved.
            // A page that is open in this tab stays where it is: settings and terminals get
            // their own tab.
            val terminal = TerminalUrls.parse(resolvedUrl)
            if (terminal != null) openTerminal(terminal) else openSettings(SettingsSection.fromUrl(resolvedUrl))
            return
        }
        sendPane(paneIndex, tab, resolvedUrl) { it.loadUrl(resolvedUrl) }
    }

    /** The tab [tab], in the pane [paneIndex], goes to the web address [resolvedUrl]: [load] has its session do so. */
    private fun sendPane(paneIndex: Int, tab: BrowserTab, resolvedUrl: String, load: (BrowserSessionHandle) -> Unit) {
        val session = ensureSessionCreated(tab)
        // Its page would go with the tab when the file that came before is saved
        if (filesInstead.remove(tab.id) != null) tabsWithContent += tab.id

        _uiState.update { state ->
            val updatedTabs = state.tabs.map {
                if (it.id == tab.id) {
                    // The page's own address loads it again: what is known of the connection still holds
                    it.copy(url = resolvedUrl, isSecure = it.isSecure && it.url == resolvedUrl, crashed = false)
                } else {
                    it
                }
            }
            val updated = state.copy(tabs = updatedTabs)
            val updatedAddress = if (paneIndex == state.activePaneIndex && !state.isAddressBarFocused) {
                addressTextFor(updated.activeTab)
            } else {
                state.addressBarInput
            }
            updated.copy(addressBarInput = updatedAddress)
        }

        load(session)
        // A tab that was showing an internal page had no session until now, so the new one
        // still has to be told it is on screen.
        syncSessions()
        persistCurrentState()
    }

    fun openNewTab(
        url: String? = null,
        assignToPane: Int? = null,
        desktopMode: Boolean? = null,
        openedByPage: Boolean = false,
        /** The tab whose page asked for this one, when a page did. */
        openerTabId: String? = null,
        /** A private tab. One that a private tab's page asked for is private either way. */
        isPrivate: Boolean = false
    ): String {
        val resolved = url?.let { if (isInternalUrl(it)) it.trim() else resolve(it) } ?: BrowserTab.NEW_TAB_URL
        val newTab = createTabModel(resolved, desktopMode, isPrivate || isPrivateTab(openerTabId))
            .copy(openedByPage = openedByPage, openerTabId = openerTabId.takeIf { openedByPage })
        // Created before anything else so the engine can hand this exact session back to a
        // page that asked for a new window. An internal page has no session at all.
        if (!newTab.isInternalPage) ensureSessionCreated(newTab)

        val current = _uiState.value
        val targetPane = (assignToPane ?: current.activePaneIndex).coerceIn(0, current.paneCount - 1)
        // Either at the end of the list, or right after the tab it is opened from: the page
        // that asked for it, or else the tab it replaces on screen.
        val replacedTabId = current.paneTabIds[targetPane]
        val withNewTab = current.withNewTab(newTab, beside = openerTabId ?: replacedTabId, openerTabId = openerTabId)
        val layout = current.layout.replaceTab(replacedTabId, newTab.id)
        when {
            // A pane behind doesn't come to the front by itself: what is typed in the one there,
            // a password for a terminal perhaps, would go on in the page's new tab
            openedByPage -> leavingTypingAlone {
                applyLayout(withNewTab, layout, newTab.id.takeIf { targetPane == current.activePaneIndex })
            }
            // At once, not when the window comes to it: the first letters may follow within a frame
            url == null -> applyLayout(withNewTab.withAddressBarFor(newTab), layout, newTab.id)
            else -> applyLayout(withNewTab, layout, newTab.id)
        }
        return newTab.id
    }

    /**
     * With [newTab] among those of its workspace: right after the tab [beside], or at the end, as
     * Settings say. One a page opened in [openerTabId] goes into that tab's group, if it is in one
     * (see [TabGroups.open]).
     */
    private fun BrowserUiState.withNewTab(newTab: BrowserTab, beside: String?, openerTabId: String? = null): BrowserUiState =
        changingTabs(newTab.workspaceId) {
            TabGroups.open(it, newTab, beside.takeIf { settings.openNewTabsNextToCurrent }, openerTabId)
        }

    fun closeTab(tabId: String) = closeTab(tabId, remember = true)

    /** Closes [tabId]; with [remember] it can be opened again ([reopenClosedTab]). */
    private fun closeTab(tabId: String, remember: Boolean) {
        val current = _uiState.value
        val closedTab = current.tabs.firstOrNull { it.id == tabId } ?: return
        if (remember) rememberClosedTab(closedTab)
        letGoOf(tabId)

        // The closed tab's pane is filled again in place. Every other pane keeps its tab, so the rest
        // of the layout does not reshuffle (and its web views do not have to re-attach).
        val remaining = Workspaces.close(current, tabId, ::newStartPage)
        applyLayout(remaining.copy(pendingPrompts = current.pendingPrompts.filterNot { it.tabId == tabId }))
        if (closedTab.isPrivate) forgetPrivateTabs()
    }

    /** The tab [tabId] is about to go: its page closes, and what is kept of it by its id goes too. */
    private fun letGoOf(tabId: String) {
        engine.closeSession(tabId)
        tabsWithContent -= tabId
        tabsGoingToStartPage -= tabId
        filesInstead -= tabId
        endPermissionsOf(tabId)
    }

    /** After a private tab closed: with the last one, in whichever workspace, goes what is kept of them. */
    private fun forgetPrivateTabs() {
        if (_uiState.value.hasPrivateTabs) return
        forgetPrivateZoom()
        onPrivateTabsClosed?.invoke()
    }

    private fun rememberClosedTab(tab: BrowserTab) {
        if (!tab.canBeReopened) return
        val state = _uiState.value
        val content = state.contentOf(tab.workspaceId)
        val closed = ClosedTab(
            id = tab.id,
            url = engine.addressAskedFor(tab.id, tab.url),
            title = tab.title,
            index = content.tabs.indexOf(tab),
            desktopMode = tab.desktopMode,
            isSaved = state.settings.keepHistory,
            group = content.group(tab.groupId),
            groupIndex = tab.groupId?.let { content.tabsIn(it).indexOf(tab) } ?: 0,
            workspaceId = tab.workspaceId,
            workspaceName = state.workspaces.first { it.id == tab.workspaceId }.name,
            opensLinksBeside = tab.opensLinksBeside
        )
        updateClosedTabs { tabs -> (listOf(closed) + tabs).take(MAX_CLOSED_TABS) }
    }

    /**
     * Opens the tab closed last again, or the closed tab [closedTabId], and takes it off the list:
     * at its old place among the tabs, in the focused pane, loading its address; in the group it
     * was in, which comes back with it when it is gone ([TabGroups.reopen]); in its workspace, which
     * comes in front, or when that is gone at the end of the one in front ([Workspaces.homeOf]). An
     * untouched start page in the pane gives way to it, as it does to a bookmark, unless a group
     * would go with it. Its history of pages is gone. Returns the new tab's id, or null when there
     * was nothing to reopen.
     */
    fun reopenClosedTab(closedTabId: String? = null): String? {
        val chosen = _closedTabs.value.firstOrNull { closedTabId == null || it.id == closedTabId } ?: return null
        val closed = _closedTabs.value.reopening(chosen).tab
        // As it was last: it may have been renamed after this tab closed, and closed since
        val group = closed.group?.let { known -> _closedTabs.value.firstNotNullOf { tab -> tab.group?.takeIf { it.id == known.id } } }
        val home = Workspaces.homeOf(_uiState.value, closed)
        val tab = createTabModel(closed.url, closed.desktopMode, workspaceId = home ?: _uiState.value.workspaceId)
            .copy(title = closed.title, opensLinksBeside = closed.opensLinksBeside)
        if (!tab.isInternalPage) ensureSessionCreated(tab)

        val current = Workspaces.goTo(_uiState.value, tab.workspaceId)
        val replaced = current.activeTab
        val layout = current.layout.replaceTab(current.paneTabIds[current.activePaneIndex], tab.id)
        // Its place among the tabs of a workspace that is gone says nothing about this one
        val index = if (home == null) Int.MAX_VALUE else closed.index
        val withTab = current.changingTabs(tab.workspaceId) { TabGroups.reopen(it, tab, index, group, closed.groupIndex) }
        applyLayout(withTab, layout, tab.id)
        // Saved as open first, as closing puts it on the list first: if the app dies between the
        // two, the tab is in both places and not in neither
        updateClosedTabs { tabs -> tabs.reopening(chosen).others }
        val holdsGroup = replaced?.groupId?.let { withTab.groupedTabs.tabsIn(it).size == 1 } == true
        if (replaced != null && replaced.isUntouchedStartPage && !holdsGroup) closeTab(replaced.id)
        if (tab.isTerminal) TerminalUrls.parse(tab.url)?.let { onTerminalReopened?.invoke(tab.id, it) }
        return tab.id
    }

    /** A start page nothing has been opened in, which can go without anything being lost. */
    private val BrowserTab.isUntouchedStartPage: Boolean
        get() = isNewTabPage && !canGoBack && !canGoForward && !isPrivate

    /**
     * Closes every background tab of the workspace of [tabId] except that one. Tabs shown in a pane
     * are left alone.
     */
    fun closeOtherTabs(tabId: String) {
        val current = _uiState.value
        val workspaceId = current.tabs.firstOrNull { it.id == tabId }?.workspaceId ?: return
        val visible = current.panesOf(workspaceId)?.layout?.tabIds.orEmpty()
        val others = current.tabsOf(workspaceId).map { it.id }.filter { it != tabId && it !in visible }
        savingOnce { others.forEach { closeTab(it) } }
    }

    /** Closes several tabs with [close] and saves what comes of it once, in the same order as for a single one. */
    private fun savingOnce(close: () -> Unit) {
        val closedBefore = _closedTabs.value
        savesHeld = true
        try {
            close()
        } finally {
            savesHeld = false
        }
        if (_closedTabs.value != closedBefore) saveClosedTabs()
        persistCurrentState()
    }

    fun assignTabToPane(paneIndex: Int, tabId: String) {
        val current = _uiState.value
        val shownTabId = current.paneTabIds.getOrNull(paneIndex) ?: return
        if (current.tabsOf().none { it.id == tabId }) return

        val layout = if (current.layout.contains(tabId)) {
            // Swap cleanly so two GeckoView panes do not fight over the same GeckoSession
            current.layout.swapTabs(tabId, shownTabId)
        } else {
            current.layout.replaceTab(shownTabId, tabId)
        }
        applyLayout(current, layout, tabId)
    }

    fun swapPanes(firstPaneIndex: Int, secondPaneIndex: Int) {
        val current = _uiState.value
        val paneTabIds = current.paneTabIds
        val first = paneTabIds.getOrNull(firstPaneIndex) ?: return
        val second = paneTabIds.getOrNull(secondPaneIndex) ?: return
        if (first == second) return
        applyLayout(current, current.layout.swapTabs(first, second))
    }

    /**
     * Drops the tab [tabId] (dragged from the rail) on pane [targetPaneIndex].
     *
     * On an edge the pane is split in that direction and the tab takes the new half. On the
     * centre the tab takes the pane over, and the tab that was there stays open in the rail.
     * A tab that was already on screen moves: the pane it leaves closes. Nothing happens when
     * the layout is full and a new pane would be needed, or when the tab is dropped on itself.
     */
    fun dropTabOnPane(tabId: String, targetPaneIndex: Int, zone: DropZone) {
        val current = _uiState.value
        val targetTabId = current.paneTabIds.getOrNull(targetPaneIndex) ?: return
        if (targetTabId == tabId || current.tabsOf().none { it.id == tabId }) return

        // Moving a visible tab frees its pane first; the target is another pane, so one remains
        val withoutDragged = current.layout.remove(tabId) ?: return
        val layout = if (zone == DropZone.CENTER) {
            withoutDragged.replaceTab(targetTabId, tabId)
        } else {
            withoutDragged.split(targetTabId, tabId, zone)
        }
        if (!layout.contains(tabId)) return
        applyLayout(current, layout, tabId)
    }

    /**
     * Closes pane [paneIndex]: its neighbour takes the room and its tab stays open in the rail.
     * Focus stays with the page it was on, or moves to the neighbour when that page's pane closed.
     */
    fun closePane(paneIndex: Int = _uiState.value.activePaneIndex) {
        val current = _uiState.value
        val closingTabId = current.paneTabIds.getOrNull(paneIndex) ?: return
        val layout = current.layout.remove(closingTabId) ?: return
        applyLayout(current, layout, current.activeTabId)
    }

    /**
     * Opens the focused tab in a two-pane split next to another tab: a background tab if there
     * is one, otherwise a new start page. The focused tab keeps focus and lands on the side asked for.
     */
    fun splitCurrentTab(currentOnLeft: Boolean = true) {
        val currentId = _uiState.value.activeTabId ?: return
        webPanels.letSeePanes()
        if (_uiState.value.layoutMode != LayoutMode.SPLIT_1X2) {
            setLayoutMode(LayoutMode.SPLIT_1X2)
        }
        val wantedPane = if (currentOnLeft) 0 else 1
        if (_uiState.value.paneIndexOf(currentId) != wantedPane) {
            swapPanes(0, 1)
        }
        focusPane(_uiState.value.paneIndexOf(currentId))
    }

    /** Swaps the focused pane with the next one. Focus follows the page the user was on. */
    fun swapFocusedPane() {
        val current = _uiState.value
        val count = current.paneCount
        if (count < 2) return
        val from = current.activePaneIndex
        val to = (from + 1) % count
        swapPanes(from, to)
        focusPane(to)
    }

    /** Sizes the first pane to [firstPaneFraction] of the split: 0.5 is even, 0.7 is 70/30. */
    fun setSplitPreset(firstPaneFraction: Float) {
        _uiState.update {
            it.copy(
                layout = it.layout.updateRatio("") { firstPaneFraction },
                splitRatios = SplitRatios(firstPaneFraction, firstPaneFraction).clamped()
            )
        }
        persistCurrentState()
    }

    fun maximizePane(paneIndex: Int) {
        val current = _uiState.value
        val tab = current.tabForPane(paneIndex) ?: return
        applyLayout(current, PaneNode.Leaf(tab.id), tab.id)
    }

    /**
     * Opens the find bar on the focused tab, or on the web panel's page, or puts the cursor back in it
     * if it is open there. Only web pages can be searched; RemBrowse's own pages and the start page
     * have nothing to find.
     */
    fun openFindInPage(pageId: String? = _uiState.value.activeTabId) {
        val tab = _uiState.value.page(pageId) ?: return
        if (!tab.isWebPage || engine.getSession(tab.id) == null) return
        // Most of a tab's find bar would be under a web panel that lies over the pages
        if (tab.id != _uiState.value.panels.shownId) webPanels.giveWay()
        val current = _findInPage.value
        _findInPage.value = if (current?.tabId == tab.id) {
            current.copy(focusRequests = current.focusRequests + 1)
        } else {
            current?.let { engine.getSession(it.tabId)?.clearFindInPage() }
            FindInPageState(tabId = tab.id, focusRequests = 1)
        }
    }

    /** The text in the find bar changed: the first match from the current place is selected. */
    fun updateFindQuery(query: String) {
        val find = _findInPage.value ?: return
        if (query == find.query) return
        _findInPage.value = find.copy(query = query, result = null)
        if (query.isEmpty()) {
            engine.getSession(find.tabId)?.clearFindInPage()
        } else {
            search(find.tabId, query, backwards = false, matchCase = find.matchCase)
        }
    }

    fun findNext() = findAgain(backwards = false)

    fun findPrevious() = findAgain(backwards = true)

    fun setFindMatchCase(matchCase: Boolean) {
        val find = _findInPage.value ?: return
        if (find.matchCase == matchCase) return
        _findInPage.value = find.copy(matchCase = matchCase, result = null)
        if (find.query.isNotEmpty()) search(find.tabId, find.query, backwards = false, matchCase = matchCase)
    }

    /** Closes the find bar and takes the highlighting off the page. */
    fun closeFindInPage() {
        val find = _findInPage.value ?: return
        engine.getSession(find.tabId)?.clearFindInPage()
        _findInPage.value = null
    }

    private fun findAgain(backwards: Boolean) {
        val find = _findInPage.value ?: return
        if (find.query.isEmpty()) return
        search(find.tabId, find.query, backwards, find.matchCase)
    }

    private fun search(tabId: String, query: String, backwards: Boolean, matchCase: Boolean) {
        engine.getSession(tabId)?.findInPage(query, backwards, matchCase) { result ->
            // A result for text that has since changed, or for a bar since closed, is dropped
            _findInPage.update { find ->
                if (find != null && find.tabId == tabId && find.query == result.query) find.copy(result = result) else find
            }
        }
    }

    /**
     * Opens the print dialog for the web page in [paneIndex] (it can also save the page as a
     * PDF). The browser's own pages and terminals have nothing to print.
     */
    fun printPage(paneIndex: Int = _uiState.value.activePaneIndex) {
        val tab = _uiState.value.tabForPane(paneIndex) ?: return
        if (!tab.isWebPage) return
        // Laying the page out for printing focuses it in Gecko, so the pane takes the focus too
        focusPane(paneIndex)
        engine.getSession(tab.id)?.print()
    }

    /** Closes the print screen without printing, and deletes the laid-out PDF. */
    fun dismissPrintPreview() {
        val preview = _printPreview.value ?: return
        closePrintPreview()
        File(preview.pdfPath).delete()
    }

    private fun closePrintPreview() {
        _printPreview.value = null
        printPreviewClosedAt = clock()
    }

    /**
     * Saves the page on the print screen to Downloads as [fileName] (".pdf" is added when it is
     * missing), as any other download, and closes the screen. False when the PDF is gone or
     * nobody takes downloads; the screen then stays open.
     */
    fun savePrintPreviewAsPdf(fileName: String): Boolean {
        val preview = _printPreview.value ?: return false
        val handler = downloadHandler ?: return false
        val file = File(preview.pdfPath)
        val body = try {
            FileInputStream(file)
        } catch (_: IOException) {
            return false
        }
        closePrintPreview()
        handler(
            DownloadRequest(
                isPrivate = preview.isPrivate,
                // Not tied to the tab: saving it must never close the tab as a download can
                tabId = null,
                url = preview.pageUrl.orEmpty(),
                // Typed by the user: no folders, and only characters a file name can have
                fileName = DownloadFileNames.sanitize(PrintPreview.pdfFileName(fileName)),
                mimeType = "application/pdf",
                contentLength = file.length(),
                skipConfirmation = true,
                body = body
            )
        )
        // The open stream keeps the file's contents readable until the download has copied them
        file.delete()
        return true
    }

    /**
     * Closes the print screen and hands its PDF to the caller, who now owns the file (it goes to
     * Android's print dialog, for a printer, which deletes it when done).
     */
    fun takePrintPreviewForPrinter(): PrintPreview? {
        val preview = _printPreview.value ?: return null
        closePrintPreview()
        return preview
    }

    fun dismissPageMenu() {
        _pageMenu.value = null
    }

    /**
     * Does [action] from the open page menu, and closes the menu. Copying is left to the screen,
     * which has the clipboard (see [com.rembrowser.rembrowse.model.pageMenuCopyText]).
     */
    fun onPageMenuAction(action: PageMenuAction) {
        val menu = _pageMenu.value ?: return
        _pageMenu.value = null
        val pane = _uiState.value.paneShowing(menu.tabId)
        when (action) {
            PageMenuAction.OPEN_LINK_IN_NEW_TAB -> menu.openableLinkUrl?.let { openTabInBackground(it, menu.tabId) }
            PageMenuAction.OPEN_LINK_IN_PRIVATE_TAB -> menu.openableLinkUrl?.let {
                openTabInBackground(it, menu.tabId, isPrivate = true)
            }
            PageMenuAction.OPEN_LINK_BESIDE -> menu.openableLinkUrl?.let { openLinkBeside(it, menu.tabId) }
            PageMenuAction.OPEN_LINK_IN_SPLIT -> menu.openableLinkUrl?.let { openBeside(it, menu.tabId) }
            PageMenuAction.OPEN_MEDIA_IN_NEW_TAB -> menu.openableMediaUrl?.let { openTabInBackground(it, menu.tabId) }
            PageMenuAction.BACK -> pane?.let { goBack(it) }
            PageMenuAction.FORWARD -> pane?.let { goForward(it) }
            PageMenuAction.RELOAD -> engine.getSession(menu.tabId)?.reload()
            PageMenuAction.BOOKMARK -> pane?.let {
                focusPane(it)
                toggleBookmark(_uiState.value.tabForPane(it))
            }
            PageMenuAction.FIND_IN_PAGE -> pane?.let {
                focusPane(it)
                openFindInPage(menu.tabId)
            }
            PageMenuAction.PRINT -> pane?.let { printPage(it) }
            // Copying happens in the UI, which has the clipboard; so do sharing, saving, the
            // screenshot overlay, the developer tools and the reading list
            PageMenuAction.SCREENSHOT,
            PageMenuAction.INSPECT_ELEMENT,
            PageMenuAction.SHARE_LINK,
            PageMenuAction.READ_LINK_LATER,
            PageMenuAction.SAVE_MEDIA,
            PageMenuAction.PICTURE_IN_PICTURE,
            PageMenuAction.COPY_LINK,
            PageMenuAction.COPY_CLEAN_LINK,
            PageMenuAction.COPY_CLEAN_PAGE_ADDRESS,
            PageMenuAction.COPY_LINK_TEXT,
            PageMenuAction.COPY_IMAGE,
            PageMenuAction.COPY_MEDIA_ADDRESS,
            PageMenuAction.COPY_PAGE_ADDRESS -> Unit
        }
    }

    /**
     * Another app shared [text]: the address in it, or a search for it, opens in a new tab. Returns
     * that tab, or null when there is nothing in the text.
     */
    fun openShared(text: String): String? =
        UrlResolver.resolveShared(text, _uiState.value.settings.searchUrl)?.let { openNewTab(it) }

    /**
     * Opens [url] in a new tab that stays in the background, next to the tab it came from (when
     * Settings say so), as a link opened in a new tab does on a desktop. It starts loading at once.
     * Private when the tab it came from is, or with [isPrivate]. From a tab in a group, several
     * opened one after another stand in that order ([TabGroups.open]). It goes into the workspace of
     * the tab it came from. [backToOpener] is for a tab the page itself opened, which Back closes.
     */
    fun openTabInBackground(
        url: String,
        openerTabId: String?,
        isPrivate: Boolean = false,
        backToOpener: Boolean = false
    ): String {
        val current = _uiState.value
        val opener = current.tabs.firstOrNull { it.id == openerTabId }
        val newTab = createTabModel(
            url = resolve(url),
            desktopMode = opener?.desktopMode,
            isPrivate = isPrivate || opener?.isPrivate == true,
            workspaceId = opener?.workspaceId ?: current.workspaceId
        ).copy(openedByPage = opener != null, openedFromTabId = opener?.id, openerTabId = opener?.id.takeIf { backToOpener })
        if (!newTab.isInternalPage) ensureSessionCreated(newTab)
        // From a web panel: beside the tab in front
        val beside = if (current.panels[openerTabId] != null) current.activeTabId else openerTabId
        // The layout is unchanged; this pauses the new page, which nobody can see yet
        applyLayout(current.withNewTab(newTab, beside, openerTabId))
        return newTab.id
    }

    /**
     * Opens [url] in a new pane beside the one showing [besideTabId], which keeps focus, or from a
     * web panel beside the focused one. When no pane can be added, the page opens in a background
     * tab instead.
     */
    fun openBeside(url: String, besideTabId: String) {
        val current = _uiState.value
        val neighbourId = if (current.panels[besideTabId] != null) current.activeTabId else besideTabId
        if (neighbourId == null || current.paneCount >= PaneNode.MAX_PANES || current.paneIndexOf(neighbourId) < 0) {
            openTabInBackground(url, besideTabId)
            return
        }
        webPanels.letSeeBeside(besideTabId)
        val newTabId = openTabInBackground(url, besideTabId)
        val withNewTab = _uiState.value
        applyLayout(withNewTab, withNewTab.layout.split(neighbourId, newTabId, DropZone.RIGHT), neighbourId)
    }

    /** Opens [url] in the pane beside the tab or web panel [tabId], which keeps focus ([besidePlaceOf]). */
    fun openLinkBeside(url: String, tabId: String) {
        val state = _uiState.value
        val tab = state.page(tabId) ?: return
        val place = state.besidePlaceOf(tabId) ?: return
        openAt(place, url, tab) { it.loadUrl(url) }
    }

    /**
     * Opens [url], the address of a link on the page of [from], at [place]: [load] has the session of
     * the tab there go to it. A tab made for it is as one opened in the background from that page
     * ([openTabInBackground]), but on screen, and Back on its first page closes it with its pane
     * ([BrowserTab.besidePlace]). The focus stays where it is. From a web panel it is as from the tab in
     * front, but that one's group and privacy are not the panel's.
     */
    private fun openAt(place: BesidePlace, url: String, from: BrowserTab, load: (BrowserSessionHandle) -> Unit) {
        // Beside a page that fills the window nobody would see it
        exitFullscreen()
        webPanels.letSeeBeside(from.id)
        if (place is BesidePlace.InTab) {
            val pane = _uiState.value.paneIndexOf(place.tabId)
            _uiState.value.tabForPane(pane)?.let { sendPane(pane, it, url, load) }
            return
        }
        val isFromPanel = _uiState.value.panels[from.id] != null
        val neighbour = (if (isFromPanel) _uiState.value.activeTab else from) ?: return
        val newTab = createTabModel(url, from.desktopMode.takeUnless { isFromPanel }, from.isPrivate, neighbour.workspaceId)
            .copy(openedByPage = true, openedFromTabId = from.id.takeUnless { isFromPanel }, openerTabId = neighbour.id, besidePlace = place)
        load(ensureSessionCreated(newTab, initialUrl = ""))
        val current = _uiState.value
        val layout = if (place is BesidePlace.InsteadOf) {
            current.layout.replaceTab(place.tabId, newTab.id)
        } else {
            current.layout.split(neighbour.id, newTab.id, if (opensPanesBelow) DropZone.BOTTOM else DropZone.RIGHT)
        }
        applyLayout(current.withNewTab(newTab, beside = neighbour.id, openerTabId = from.id), layout, current.activeTabId)
    }

    /** Turns on or off that links clicked in the pane's tab open beside it. RemBrowse's own pages have none. */
    fun toggleLinksBeside(paneIndex: Int = _uiState.value.activePaneIndex) {
        val tab = _uiState.value.tabForPane(paneIndex)?.takeUnless { it.isInternalPage } ?: return
        _uiState.update { state ->
            state.copy(tabs = state.tabs.map { if (it.id == tab.id) it.copy(opensLinksBeside = !tab.opensLinksBeside) else it })
        }
        syncSessions()
        persistCurrentState()
    }

    /**
     * Shows a tab on [url]'s site, as for a tapped site notification: one whose page was loaded
     * from there, as that is what a notification says of its sender (the page can have moved on
     * within itself since), or else any. A picture or a file that a page has made and opened in a
     * tab of its own (`blob:`) is not on the site: for the engine it is loaded from the site's
     * first page, and is never the one. Of several, one of the workspace in front before any
     * other, and of those the one focused last (then one already on screen); with none, [url]
     * opens in a new tab. A page fullscreen in another tab leaves fullscreen, so the tab shown is
     * not hidden behind it. A private tab is never the one: private pages show no notifications.
     *
     * A web panel is as good as a tab here, the same in every workspace. One that is there for the
     * site comes before a new tab also when it hasn't been opened since the start, or is on another
     * page: that is where the site was running.
     *
     * Returns the tab or panel shown, or null when [url] is not a web address.
     */
    fun showTabForSite(url: String): String? {
        val origin = SiteOrigins.originOf(url) ?: return null
        val isOnSite = { tab: BrowserTab -> SiteOrigins.originOf(tab.url) == origin }
        val panels = _uiState.value.panels
        return showOneOf(panels.pages.values, { isOnSite(it) && engine.getSession(it.id)?.loadedFrom == url }, isOnSite)
            ?: panels.all.firstOrNull { SiteOrigins.originOf(it.address) == origin }?.id?.also(webPanels::show)
            ?: openNewTab(url)
    }

    /**
     * Shows the tab that is at [url] already, as for that page's shortcut on the Home screen, or
     * opens it in a new one, as [showTabForSite] does for a site. A page that couldn't be loaded
     * the last time, without a connection say, is loaded again; any other stays as it is.
     */
    fun showTabForPage(url: String): String? {
        val address = HomeScreenPage.addressIn(url) ?: return null
        // The very page first: a site can have another one behind https
        val tabId = showOneOf(emptyList(), { HomeScreenPage.isAt(it.url, address) }, { HomeScreenPage.isSecurelyAt(it.url, address) })
            ?: openNewTab(address)
        engine.getSession(tabId)?.takeIf { it.isOnErrorPage }?.let { session ->
            val tab = _uiState.value.activeTab
            // Where https is what failed, that would fail each time
            if (tab != null && HomeScreenPage.isAt(tab.url, address)) session.reload() else navigatePane(_uiState.value.activePaneIndex, address)
        }
        return tabId
    }

    /** The page in [tabId] for the Home screen, named after its site where [titleToKeep] is blank; null when there is none to put there. */
    fun pageForHomeScreen(tabId: String): HomeScreenPage? {
        val state = _uiState.value
        val tab = state.tabs.firstOrNull { it.id == tabId } ?: return null
        return HomeScreenPage.of(tab.copy(title = titleToKeep(tab)), state.settings.cleanSharedLinks)
    }

    /**
     * The title of [tab] for what keeps its page or sends it on: blank where it isn't this page's
     * own. While an address typed is loading it is still the last page's.
     */
    fun titleToKeep(tab: BrowserTab): String =
        if (engine.getSession(tab.id)?.isTitled(tab.url) != false) tab.title else ""

    /** Shows one of the tabs, or of the [panels], the first of [isWanted] finds any with. Null with none. */
    private fun showOneOf(panels: Collection<BrowserTab>, vararg isWanted: (BrowserTab) -> Boolean): String? {
        val state = _uiState.value
        val onScreen = state.visiblePageIds.toSet()
        val tabs = state.tabs.filter { it.isWebPage && !it.isPrivate }
        // One of this workspace before one of another
        val match = isWanted.firstNotNullOfOrNull { isIt ->
            (tabs + panels).filter(isIt).maxWithOrNull(
                compareBy<BrowserTab>(
                    { it.workspaceId == state.workspaceId || it in panels },
                    { tabFocusedAt[it.id] ?: 0L },
                    { it.id in onScreen }
                )
            )
        }
        return match?.id?.also(::showTab)
    }

    /**
     * Brings [tabId] to the front, as its media controls were tapped, or the notice of a page sent
     * from another device. A web panel opens instead. Returns the tab or panel, or null when it has
     * been closed since.
     */
    fun showTab(tabId: String): String? {
        if (_uiState.value.page(tabId) == null) return null
        if (!webPanels.show(tabId)) selectTab(tabId)
        return tabId
    }

    fun setTabMuted(tabId: String, muted: Boolean) = performMedia(tabId, MediaCommand.Mute(muted))

    fun performMedia(tabId: String, command: MediaCommand) {
        engine.getSession(tabId)?.performMedia(command)
    }

    /** RemBrowse became a small window showing only [tabId]'s video, or, with null, is whole again. */
    fun setPictureInPicture(tabId: String?) {
        if (pictureInPictureTabId == tabId) return
        pictureInPictureTabId = tabId
        syncSessions()
    }

    /**
     * Whether the page in [tabId] is on screen: in a pane or the web panel, and not under a
     * fullscreen page. While a video has a small window, only its page is, wherever its tab is by
     * then: an extension can show another tab, or another workspace, behind it.
     */
    fun isPageOnScreen(tabId: String): Boolean {
        pictureInPictureTabId?.let { return tabId == it }
        val state = _uiState.value
        return tabId in state.visiblePageIds && (state.fullscreenTabId == null || state.fullscreenTabId == tabId)
    }

    fun showVideoNotice(notice: VideoNotice) {
        _videoNotice.value = notice
    }

    fun dismissVideoNotice() {
        _videoNotice.value = null
    }

    private fun showTabSounds() {
        val sounds = buildMap {
            _tabMedia.value.forEach { (tabId, media) ->
                if (media.muted) put(tabId, TabSound.MUTED) else if (media.playing) put(tabId, TabSound.PLAYING)
            }
        }
        _uiState.update { if (it.tabSounds == sounds) it else it.copy(tabSounds = sounds) }
    }

    /** Takes the fullscreen page back into its pane. The layout was never changed, so it is as it was. */
    fun exitFullscreen() {
        val tabId = _uiState.value.fullscreenTabId ?: return
        engine.getSession(tabId)?.exitFullScreen()
        _uiState.update { it.copy(fullscreenTabId = null) }
        syncSessions()
    }

    /**
     * The window was minimised or covered ([shown] false), or came back. While it is away no
     * page is active, as for a background tab: it stops painting and its timers fire at most
     * once a second (RemBrowse keeps background pages running: see EngineConfig). Pages using
     * the camera or microphone stay active, and so do the pages in the panes when
     * [BrowserSettings.keepPagesRunningInBackground] is on. What a page plays goes on without
     * that, unless [BrowserSettings.keepPlayingInBackground] is off.
     */
    fun setWindowShown(shown: Boolean) {
        if (windowShown == shown) return
        windowShown = shown
        syncSessions()
        // The process may be killed at any time once the window is hidden
        if (!shown) flushStores()
    }

    /** Writes now what the stores are still holding back. */
    private fun flushStores() {
        repository.flush()
        historyStore.flush()
        declaredIconStore.flush()
        closedTabStore.flush()
        webPanels.flush()
    }

    /**
     * A newer browser is about to load what is saved: the window was closed, and opened again
     * before Android destroyed the old one. This browser saves what it has and nothing from then
     * on, so that what its pages still do can't replace what the newer one saved.
     */
    fun handOver() {
        persistCurrentState()
        flushStores()
        handedOver = true
        webPanels.handOver()
    }

    /** The system's Back offered to a page and not answered yet, if any; see [goBack]. */
    private var backOffer: BackOffer? = null

    /** The pane of a system Back waiting for the page's answer to the one before it, if any. */
    private var backWaitingPane: Int? = null

    /**
     * Back in the pane's tab: its history, or, at the first page of a tab a page opened, closing
     * it and showing the tab that opened it again (see [BrowserUiState.canNavigateBack]).
     *
     * With [pageFirst] (the system's Back: the key and the gesture) the page is offered it first,
     * and the above happens only when the page has nothing of its own to close, such as a
     * `<dialog>` or a popover. The page answers later: a Back pressed meanwhile waits for that
     * answer and is then offered in turn, so it is neither lost nor done twice. One waits at most;
     * further presses meanwhile are dropped. A page that hasn't answered within
     * [BACK_ANSWER_WAIT_MS] holds Back up no longer: the next press goes back without asking it.
     * The toolbar's arrow, `Alt+Left`, the page menu and the touchpad's swipe go back at once, as
     * on a desktop.
     *
     * With the reader open, each of them closes it, and the page it covers is not asked.
     *
     * In the web panel ([WebPanels.PANE]) the system's Back puts the panel away once its page can't go
     * back any further.
     */
    fun goBack(paneIndex: Int = _uiState.value.activePaneIndex, pageFirst: Boolean = false) {
        val shown = _uiState.value.tabForPane(paneIndex)
        if (shown?.showsReader == true) {
            closeReader(shown.id)
            return
        }
        if (pageFirst) {
            offerBackToPage(paneIndex)
            return
        }
        _uiState.value.tabForPane(paneIndex)?.let(::navigateBack)
    }

    private fun navigateBack(tab: BrowserTab) {
        if (!tab.canGoBack && _uiState.value.canNavigateBack(tab)) {
            closeReturningToOpener(tab.id)
            return
        }
        engine.getSession(tab.id)?.goBack()
    }

    /** The system's Back in [page], which has nothing of its own to close. */
    private fun navigateBackOrLeave(page: BrowserTab) {
        if (!page.canGoBack && page.id == _uiState.value.panels.shownId) webPanels.hide() else navigateBack(page)
    }

    private fun offerBackToPage(paneIndex: Int) {
        val state = _uiState.value
        val unanswered = backOffer
        if (unanswered != null) {
            val tabStillOpen = state.page(unanswered.tabId) != null
            if (tabStillOpen && clock() - unanswered.askedAt in 0 until BACK_ANSWER_WAIT_MS) {
                backWaitingPane = paneIndex
                return
            }
            // That page never answered (it hangs) or its tab is gone: an answer that still comes is
            // ignored, and the page isn't asked again for this press
            backOffer = null
            backWaitingPane = null
            val tab = state.tabForPane(paneIndex) ?: return
            if (tab.id == unanswered.tabId) {
                navigateBackOrLeave(tab)
                return
            }
        }
        val tab = state.tabForPane(paneIndex) ?: return
        val session = engine.getSession(tab.id) ?: return navigateBackOrLeave(tab)
        val offer = BackOffer(tab.id, clock())
        backOffer = offer
        session.handleBack(
            onHandled = { backAnswered(offer, handled = true) },
            onUnhandled = { backAnswered(offer, handled = false) }
        )
    }

    private fun backAnswered(offer: BackOffer, handled: Boolean) {
        if (backOffer !== offer) return
        backOffer = null
        if (!handled) _uiState.value.page(offer.tabId)?.let(::navigateBackOrLeave)
        val waiting = backWaitingPane ?: return
        backWaitingPane = null
        offerBackToPage(waiting)
    }

    /**
     * Closes a tab a page opened and shows the page that opened it where it was, as a popup
     * window closing would: a sign-in popup, or a link that opened in a new tab, opens in its
     * opener's pane, and one made for a link beside its page gives its pane back
     * ([Workspaces.returnToOpener]). A pane behind doesn't come to the front by it.
     */
    private fun closeReturningToOpener(tabId: String, remember: Boolean = true) {
        val state = _uiState.value
        val returned = Workspaces.returnToOpener(state, tabId)
        if (returned !== state) applyLayout(returned, closingTabId = tabId)
        val panelId = webPanels.placeTakenBy(tabId)
        closeTab(tabId, remember)
        if (panelId != null && tabId == state.activeTabId) webPanels.comeBack(panelId)
    }

    fun goForward(paneIndex: Int = _uiState.value.activePaneIndex) {
        val tab = _uiState.value.tabForPane(paneIndex) ?: return
        engine.getSession(tab.id)?.goForward()
    }

    /**
     * Home, as the toolbar's button and `Alt+Home` give it: the pane's tab goes to the home page
     * chosen in Settings ([BrowserSettings.homePageUrl]), as a page of its own in the tab's
     * history, so Back returns to where it was. With [inNewTab] (a Ctrl+click or middle click on
     * the button) the home page opens instead in a new background tab beside that one, as a link
     * opened in a new tab does. A terminal or one of RemBrowse's own pages (Settings) is never
     * replaced: an SSH session would end, and Settings has no history to go Back to. Home opens
     * beside it instead and is shown. An address being typed is dropped, as when a link is followed.
     */
    fun goHome(paneIndex: Int = _uiState.value.activePaneIndex, inNewTab: Boolean = false) {
        if (_uiState.value.isAddressBarFocused) {
            _uiState.update { it.copy(isAddressBarFocused = false, addressBarInput = addressTextFor(it.activeTab)) }
        }
        val state = _uiState.value
        val tab = state.tabForPane(paneIndex) ?: return
        val home = state.settings.homePageUrl
        when {
            inNewTab -> openHomeBeside(tab, home)
            tab.isTerminal || tab.isInternalPage -> selectTab(openHomeBeside(tab, home))
            home != BrowserTab.NEW_TAB_URL -> navigatePane(paneIndex, home)
            else -> showStartPage(tab)
        }
    }

    /**
     * Shows the start page in [tab]. A web page's session loads `about:blank`, which is what a
     * start page is under the hood, and the tab becomes the start page when the engine reports
     * getting there, not before: a page can refuse to be left (`beforeunload`) and stays shown.
     *
     * GeckoView keeps that `about:blank` in the tab's history, so Back returns to the page left.
     * Gecko used to leave every top-level `about:blank` out of session history
     * (nsDocShell::ShouldAddToSessionHistory); since Firefox 151 (bug 1706538) only the initial
     * `about:blank` of a new browsing context is left out, so no other marker is needed.
     *
     * A tab showing one of the app's own pages (Settings) has no session or history: it simply
     * becomes a start page again.
     */
    private fun showStartPage(tab: BrowserTab) {
        if (tab.isNewTabPage) return
        if (!tab.isInternalPage) {
            tabsGoingToStartPage += tab.id
            ensureSessionCreated(tab).loadUrl(BrowserTab.NEW_TAB_URL)
            return
        }
        _uiState.update { state ->
            val updated = state.copy(
                tabs = state.tabs.map {
                    if (it.id == tab.id) {
                        it.copy(
                            url = BrowserTab.NEW_TAB_URL,
                            title = "",
                            isLoading = false,
                            progress = 0,
                            isSecure = false,
                            crashed = false,
                            canGoBack = false,
                            canGoForward = false
                        )
                    } else {
                        it
                    }
                }
            )
            val address = if (updated.activeTabId == tab.id && !state.isAddressBarFocused) {
                addressTextFor(updated.activeTab)
            } else {
                state.addressBarInput
            }
            updated.copy(addressBarInput = address)
        }
        // The tab gets its session (on about:blank) here, for what is typed into it next
        syncSessions()
        persistCurrentState()
    }

    /**
     * Opens [home] in a new background tab beside [besideTab] (or at the end of the list, as
     * Settings say for new tabs), asking for desktop or mobile sites as that tab does, and private
     * when that tab is.
     */
    private fun openHomeBeside(besideTab: BrowserTab, home: String): String {
        val current = _uiState.value
        val newTab = createTabModel(home, besideTab.desktopMode, besideTab.isPrivate)
        ensureSessionCreated(newTab)
        // The layout is unchanged; this pauses the new page, which nobody can see yet
        applyLayout(current.withNewTab(newTab, beside = besideTab.id))
        return newTab.id
    }

    /** Loads the page in the pane again, also while it is still loading. */
    fun reload(paneIndex: Int) {
        val tab = _uiState.value.tabForPane(paneIndex) ?: return
        if (tab.isWebPage) engine.getSession(tab.id)?.reload()
    }

    fun reloadOrStop(paneIndex: Int = _uiState.value.activePaneIndex) {
        val tab = _uiState.value.tabForPane(paneIndex) ?: return
        val session = engine.getSession(tab.id) ?: return
        if (tab.isLoading) {
            session.stop()
        } else if (tab.isWebPage) {
            session.reload()
        } else if (paneIndex == WebPanels.PANE) {
            // Nothing came the first time, without a connection say: its site is asked again
            _uiState.value.panels.shown?.let { session.loadUrl(it.address) }
        }
    }

    fun toggleDesktopMode(paneIndex: Int = _uiState.value.activePaneIndex) {
        val current = _uiState.value
        val tab = current.tabForPane(paneIndex) ?: return
        val nextMode = !tab.desktopMode
        // An internal page has no session; the choice is stored and used if the tab later
        // navigates to a website.
        if (!tab.isInternalPage) ensureSessionCreated(tab).setDesktopMode(nextMode)

        _uiState.update { state ->
            state.copy(
                tabs = state.tabs.map {
                    if (it.id == tab.id) it.copy(desktopMode = nextMode) else it
                }
            )
        }
        persistCurrentState()
    }

    fun toggleBookmarkForActiveTab() = toggleBookmark(_uiState.value.activeTab)

    private fun toggleBookmark(page: BrowserTab?) {
        val current = _uiState.value
        val activeTab = page ?: return
        if (!activeTab.isWebPage) return
        val existing = current.bookmarks.firstOrNull { it.url == activeTab.url }
        val updatedBookmarks = if (existing != null) {
            current.bookmarks.filterNot { it.id == existing.id }
        } else {
            listOf(
                BookmarkItem(
                    id = idGenerator(),
                    title = activeTab.copy(title = titleToKeep(activeTab)).displayTitle,
                    url = activeTab.url
                )
            ) + current.bookmarks
        }
        _uiState.value = current.copy(bookmarks = updatedBookmarks)
        persistCurrentState()
    }

    /** The bookmarks and folders as a file other browsers can read ([BookmarkHtml]). */
    fun exportBookmarks(): String = _uiState.value.let { BookmarkHtml.export(it.bookmarks, it.bookmarkFolders) }

    /** Adds the bookmarks of a file, as if each had been bookmarked here, so sync carries them. */
    fun importBookmarks(file: BookmarkHtml.Parsed): BookmarkHtml.Result {
        val current = _uiState.value
        val here = BookmarkShelfContent(current.bookmarks, current.bookmarkFolders)
        val (content, result) = BookmarkHtml.merge(here, file, idGenerator, System.currentTimeMillis())
        _uiState.value = current.copy(bookmarks = content.bookmarks, bookmarkFolders = content.folders)
        persistCurrentState()
        lastImport = BookmarkShelfContent(
            content.bookmarks.drop(here.bookmarks.size),
            content.folders.drop(here.folders.size)
        )
        return result
    }

    /** What the last import added, until it is undone or another is made. */
    private var lastImport: BookmarkShelfContent? = null

    /**
     * Removes what the last import added and nothing else: its bookmarks, and its folders unless
     * the user has since put other bookmarks in them.
     */
    fun undoBookmarkImport() {
        val added = lastImport ?: return
        lastImport = null
        _uiState.update { state ->
            val ids = added.bookmarks.mapTo(HashSet()) { it.id }
            val bookmarks = state.bookmarks.filterNot { it.id in ids }
            val used = bookmarks.mapNotNullTo(HashSet()) { it.folderId }
            val emptied = added.folders.mapTo(HashSet()) { it.id }.apply { removeAll(used) }
            state.copy(bookmarks = bookmarks, bookmarkFolders = state.bookmarkFolders.filterNot { it.id in emptied })
        }
        persistCurrentState()
    }

    /** The bookmarks and folders as the user's other devices have changed them, too (see SyncViewModel). */
    override fun applySyncedBookmarks(content: BookmarkShelfContent) {
        _uiState.update { it.copy(bookmarks = content.bookmarks, bookmarkFolders = content.folders) }
        persistCurrentState()
    }

    /** Opens a page another of the user's devices sent, without leaving the one in front. */
    override fun openSentPage(url: String): String {
        val tabId = openTabInBackground(url, openerTabId = null)
        persistCurrentState()
        return tabId
    }

    override fun flushSaved() = repository.flush()

    fun removeBookmark(bookmarkId: String) {
        _uiState.update { state ->
            state.copy(bookmarks = state.bookmarks.filterNot { it.id == bookmarkId })
        }
        persistCurrentState()
    }

    /**
     * Makes a bookmark folder called [name] (trimmed; nothing happens for a blank one) with the
     * icon [iconKey], after the folders there are. With [bookmarkId], that bookmark goes into it:
     * "New folder" from a bookmark's Move to folder. Returns the new folder's id, or null.
     */
    fun createBookmarkFolder(name: String, iconKey: String, bookmarkId: String? = null): String? {
        val folderName = BookmarkShelf.folderName(name) ?: return null
        val folder = BookmarkFolder(id = idGenerator(), name = folderName, iconKey = BookmarkFolderIcons.resolve(iconKey))
        _uiState.update { state ->
            val folders = state.bookmarkFolders + folder
            state.copy(
                bookmarkFolders = folders,
                bookmarks = if (bookmarkId != null) {
                    BookmarkShelf.moveToFolder(state.bookmarks, folders, bookmarkId, folder.id)
                } else {
                    state.bookmarks
                }
            )
        }
        persistCurrentState()
        return folder.id
    }

    /** Renames the folder [folderId]; a blank name leaves it as it was. */
    fun renameBookmarkFolder(folderId: String, name: String) {
        val folderName = BookmarkShelf.folderName(name) ?: return
        updateFolder(folderId) { it.copy(name = folderName) }
    }

    /** Gives the folder [folderId] the icon [iconKey] (the plain folder's for a key not offered). */
    fun setBookmarkFolderIcon(folderId: String, iconKey: String) {
        updateFolder(folderId) { it.copy(iconKey = BookmarkFolderIcons.resolve(iconKey)) }
    }

    private fun updateFolder(folderId: String, change: (BookmarkFolder) -> BookmarkFolder) {
        _uiState.update { state ->
            state.copy(bookmarkFolders = state.bookmarkFolders.map { if (it.id == folderId) change(it) else it })
        }
        persistCurrentState()
    }

    /**
     * Deletes the folder [folderId]. Its bookmarks are kept, loose again where they were in the
     * list, so the first few of them may be pinned to the rail again.
     */
    fun deleteBookmarkFolder(folderId: String) {
        _uiState.update { state ->
            state.copy(
                bookmarkFolders = state.bookmarkFolders.filterNot { it.id == folderId },
                bookmarks = BookmarkShelf.releaseFolder(state.bookmarks, folderId)
            )
        }
        persistCurrentState()
    }

    /** Moves the bookmark [bookmarkId] into the folder [folderId], or out of its folder for null. */
    fun moveBookmarkToFolder(bookmarkId: String, folderId: String?) {
        _uiState.update { state ->
            state.copy(bookmarks = BookmarkShelf.moveToFolder(state.bookmarks, state.bookmarkFolders, bookmarkId, folderId))
        }
        persistCurrentState()
    }

    /**
     * Changes the groups or the order of tabs by one of the rules of [TabGroups], in the workspace of
     * the tab, or of a tab of the group, that is [concerned]. The panes keep their tabs.
     */
    private fun changeTabGroups(concerned: (BrowserTab) -> Boolean, change: (GroupedTabs) -> GroupedTabs) {
        val state = _uiState.value
        val workspaceId = state.tabs.firstOrNull(concerned)?.workspaceId ?: return
        _uiState.value = state.changingTabs(workspaceId, change)
        persistCurrentState()
    }

    /**
     * Makes a group of the tab [tabId], called [name] (which may be empty), in the colour
     * [colorKey]. Returns the group's id, or null when the tab is gone: a page can close itself
     * while its group is being named.
     */
    fun createTabGroup(tabId: String, name: String, colorKey: String): String? {
        if (_uiState.value.tabs.none { it.id == tabId }) return null
        val group = TabGroup(idGenerator(), TabGroups.groupName(name), TabGroupColors.resolve(colorKey))
        changeTabGroups({ it.id == tabId }) { TabGroups.create(it, group, tabId) }
        return group.id
    }

    fun addTabToGroup(tabId: String, groupId: String) = changeTabGroups({ it.id == tabId }) { TabGroups.add(it, tabId, groupId) }

    fun removeTabFromGroup(tabId: String) = changeTabGroups({ it.id == tabId }) { TabGroups.remove(it, tabId) }

    fun renameTabGroup(groupId: String, name: String) =
        changeTabGroups({ it.groupId == groupId }) { tabs -> TabGroups.change(tabs, groupId) { it.copy(name = TabGroups.groupName(name)) } }

    fun setTabGroupColor(groupId: String, colorKey: String) =
        changeTabGroups({ it.groupId == groupId }) { tabs ->
            TabGroups.change(tabs, groupId) { it.copy(colorKey = TabGroupColors.resolve(colorKey)) }
        }

    /** Hides the tabs of the group [groupId] that aren't on screen under its heading, or shows them all again. */
    fun setTabGroupCollapsed(groupId: String, collapsed: Boolean) =
        changeTabGroups({ it.groupId == groupId }) { tabs -> TabGroups.change(tabs, groupId) { it.copy(isCollapsed = collapsed) } }

    /** Takes the group [groupId] apart; its tabs stay open, where they are. */
    fun ungroupTabs(groupId: String) = changeTabGroups({ it.groupId == groupId }) { TabGroups.ungroup(it, groupId) }

    /** Moves the tab [tabId] to [slot], where it was dropped on the rail. */
    fun moveTab(tabId: String, slot: TabSlot) = changeTabGroups({ it.id == tabId }) { TabGroups.move(it, tabId, slot) }

    /** Moves the whole group [groupId] before the tab [beforeTabId] (and that tab's group), or to the end. */
    fun moveTabGroup(groupId: String, beforeTabId: String?) =
        changeTabGroups({ it.groupId == groupId }) { TabGroups.moveGroup(it, groupId, beforeTabId) }

    /** Moves the tab [tabId] one step down ([delta] 1) or up (-1): dragging, for a keyboard or a phone. */
    fun stepTab(tabId: String, delta: Int) =
        changeTabGroups({ it.id == tabId }) { TabGroups.step(it, tabId, delta, onScreen = onScreenBeside(tabId)) }

    /** Moves the whole group [groupId] past the tab or group next to it, as [stepTab] does a tab. */
    fun stepTabGroup(groupId: String, delta: Int) =
        changeTabGroups({ it.groupId == groupId }) { TabGroups.stepGroup(it, groupId, delta) }

    /** The tabs in the panes of the workspace of [tabId], whether it is in front or not. */
    private fun onScreenBeside(tabId: String): List<String> {
        val state = _uiState.value
        return state.tabs.firstOrNull { it.id == tabId }?.let { state.panesOf(it.workspaceId) }?.layout?.tabIds.orEmpty()
    }

    /**
     * Opens a start page as the last tab of the group [groupId], private when its tabs are, and
     * shows the group's tabs. Returns the new tab's id, or null when the group is gone.
     */
    fun openNewTabInGroup(groupId: String): String? {
        val content = _uiState.value.groupedTabs
        goToWorkspace(content.tabsIn(groupId).firstOrNull()?.workspaceId ?: return null)
        val tabId = openNewTab(isPrivate = content.isPrivate(groupId))
        addTabToGroup(tabId, groupId)
        setTabGroupCollapsed(groupId, false)
        return tabId
    }

    /**
     * Closes every tab of the group [groupId], and the group with them. Those on screen go last:
     * their panes are then never filled with a tab about to close, and [reopenClosedTab] brings
     * them back first.
     */
    fun closeTabGroup(groupId: String) {
        val tabs = _uiState.value.groupedTabs.tabsIn(groupId).sortedBy { it.id in onScreenBeside(it.id) }
        savingOnce { tabs.forEach { closeTab(it.id) } }
    }

    /**
     * Opens a saved page, a pinned site among them, without piling up tabs on it. A tab showing
     * the page or one below it ([PageAddress.isUnder]) is shown instead: one already in a pane
     * first, else the one used last. When that is the active tab and it has moved on to another
     * page below the bookmark, it goes back to the bookmarked page; on the page itself nothing
     * changes. With no such tab the page opens in place when the active tab is still empty, else
     * in a new tab. From a private tab only private tabs count, and the new tab is private; from
     * any other, private tabs are left alone. Of the workspaces only the one in front counts, or with
     * [inAnyWorkspace] also the others after it, and the one that has the tab comes in front.
     */
    fun openBookmark(url: String, inAnyWorkspace: Boolean = false) {
        val bookmark = PageAddress.of(url)
        val match = bookmark?.let { tabForBookmark(it, inAnyWorkspace) }
        if (match == null) {
            openInEmptyOrNewTab(url)
            return
        }
        val state = _uiState.value
        if (match.id != state.activeTabId) {
            selectTab(match.id)
        } else if (PageAddress.of(match.url)?.isSamePageAs(bookmark) != true) {
            navigatePane(state.activePaneIndex, url)
        }
    }

    /**
     * The tab to show for a bookmark: of the web pages at or below it, one in a pane (the
     * focused one first), else the one focused last; null when there is none.
     */
    private fun tabForBookmark(bookmark: PageAddress, inAnyWorkspace: Boolean): BrowserTab? {
        val state = _uiState.value
        val onScreen = state.visibleTabIds.toSet()
        val inPrivate = state.activeTab?.isPrivate == true
        return (if (inAnyWorkspace) state.tabs else state.tabsOf())
            .filter { it.isWebPage && it.isPrivate == inPrivate && PageAddress.of(it.url)?.isUnder(bookmark) == true }
            .maxWithOrNull(
                compareBy<BrowserTab>({ it.workspaceId == state.workspaceId }, { it.id in onScreen }, { tabFocusedAt[it.id] ?: 0L })
            )
    }

    /** Brings the workspace [workspaceId] in front, as it was left. */
    fun goToWorkspace(workspaceId: String) {
        val current = _uiState.value
        val there = Workspaces.goTo(current, workspaceId)
        if (there.workspaceId != current.workspaceId) applyLayout(there)
    }

    /** Brings the next workspace in front ([delta] 1), or the one before ([delta] -1), going round at either end. */
    fun stepWorkspace(delta: Int) = goToWorkspace(Workspaces.next(_uiState.value, delta))

    /**
     * Makes a workspace called [name] with the icon [iconKey], after the others. It comes in front,
     * with a start page; or with the tab [tabId] or the group [groupId] moved into it, the view
     * stays where it is. Returns its id, or null for a blank name and when that tab or group is
     * gone: a page can close itself while the workspace is being named.
     */
    fun createWorkspace(name: String, iconKey: String, tabId: String? = null, groupId: String? = null): String? {
        val current = _uiState.value
        val workspaceName = Workspaces.name(name) ?: return null
        if (tabId != null && current.tabs.none { it.id == tabId }) return null
        if (groupId != null && current.tabGroups.none { it.id == groupId }) return null
        val workspace = Workspace(idGenerator(), workspaceName, WorkspaceIcons.resolve(iconKey))
        applyLayout(Workspaces.create(current, workspace, newStartPage(workspace.id)))
        when {
            tabId != null -> moveTabToWorkspace(tabId, workspace.id)
            groupId != null -> moveTabGroupToWorkspace(groupId, workspace.id)
            else -> goToWorkspace(workspace.id)
        }
        return workspace.id
    }

    /** Renames the workspace [workspaceId]; a blank name leaves it as it was. */
    fun renameWorkspace(workspaceId: String, name: String) {
        val workspaceName = Workspaces.name(name) ?: return
        changeWorkspace(workspaceId) { it.copy(name = workspaceName) }
    }

    fun setWorkspaceIcon(workspaceId: String, iconKey: String) =
        changeWorkspace(workspaceId) { it.copy(iconKey = WorkspaceIcons.resolve(iconKey)) }

    private fun changeWorkspace(workspaceId: String, change: (Workspace) -> Workspace) {
        _uiState.update { Workspaces.change(it, workspaceId, change) }
        persistCurrentState()
    }

    /** Moves the tab [tabId] out of its group into the workspace [workspaceId]; what is in front stays. */
    fun moveTabToWorkspace(tabId: String, workspaceId: String) =
        moveToWorkspace(workspaceId) { Workspaces.moveTab(it, tabId, workspaceId, ::newStartPage) }

    /** Moves the whole group [groupId] into the workspace [workspaceId]; what is in front stays. */
    fun moveTabGroupToWorkspace(groupId: String, workspaceId: String) =
        moveToWorkspace(workspaceId) { Workspaces.moveGroup(it, groupId, workspaceId, ::newStartPage) }

    private fun moveToWorkspace(workspaceId: String, move: (BrowserUiState) -> BrowserUiState) {
        val current = _uiState.value
        val moved = move(current)
        if (moved == current) return
        applyLayout(moved)
        // Where there was nothing but an untouched start page, what came shows in its place, unless a
        // group would go with it
        val startPage = current.tabsOf(workspaceId).singleOrNull()?.takeIf { it.isUntouchedStartPage && it.groupId == null }
        if (startPage != null) closeTab(startPage.id)
    }

    /**
     * Deletes the workspace [workspaceId] and closes its tabs, all at once: none of them comes on
     * screen for a moment, as when they close one by one. [reopenClosedTab] brings them back in
     * their order, the first one first. The only workspace can't be deleted.
     */
    fun deleteWorkspace(workspaceId: String) {
        val current = _uiState.value
        val remaining = Workspaces.delete(current, workspaceId)
        if (remaining == current) return
        val closed = current.tabsOf(workspaceId)
        val closedIds = closed.mapTo(HashSet()) { it.id }
        savingOnce {
            closed.asReversed().forEach(::rememberClosedTab)
            closed.forEach { letGoOf(it.id) }
            applyLayout(remaining.copy(pendingPrompts = current.pendingPrompts.filterNot { it.tabId in closedIds }))
        }
        if (closed.any { it.isPrivate }) forgetPrivateTabs()
    }

    /** Opens a saved page in a new tab, even when a tab on its site is open already. */
    fun openBookmarkInNewTab(url: String) {
        openInNewTabLikeActive(url)
    }

    /**
     * Opens [url], chosen in the browser itself (a bookmark, an address typed), in a new tab:
     * a private one from a private tab, so nobody leaves private browsing without meaning to.
     */
    fun openInNewTabLikeActive(url: String): String =
        openNewTab(url, isPrivate = _uiState.value.activeTab?.isPrivate == true)

    /** Opens [url] in place when the active tab is still empty, otherwise in a new tab. */
    private fun openInEmptyOrNewTab(url: String) {
        val current = _uiState.value
        if (current.activeTab?.isNewTabPage == true) {
            navigatePane(current.activePaneIndex, url)
        } else {
            openInNewTabLikeActive(url)
        }
    }

    fun setThemeMode(mode: ThemeMode) {
        _uiState.update { it.copy(settings = it.settings.copy(themeMode = mode)) }
        persistCurrentState()
    }

    fun setAccentColor(accent: AccentColor) {
        _uiState.update { it.copy(settings = it.settings.copy(accent = accent)) }
        persistCurrentState()
    }

    fun setSystemColors(enabled: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(useSystemColors = enabled)) }
        persistCurrentState()
    }

    fun setRestoreTabsOnStartup(enabled: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(restoreTabsOnStartup = enabled)) }
        persistCurrentState()
    }

    fun setOpenNewTabsNextToCurrent(enabled: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(openNewTabsNextToCurrent = enabled)) }
        persistCurrentState()
    }

    /**
     * Sets what new tabs ask sites for. Tabs with no website in them yet (start pages, the
     * settings tab) follow along, so the choice applies to the next address typed into them;
     * tabs already showing a site keep their own setting.
     */
    fun setDesktopSiteByDefault(enabled: Boolean) {
        _uiState.update { state ->
            state.copy(
                settings = state.settings.copy(desktopSiteByDefault = enabled),
                tabs = state.tabs.map { if (it.isWebPage) it else it.copy(desktopMode = enabled) }
            )
        }
        _uiState.value.tabs.filterNot { it.isWebPage }.forEach { tab ->
            engine.getSession(tab.id)?.setDesktopMode(enabled)
        }
        persistCurrentState()
    }

    fun setAskBeforeDownloading(enabled: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(askBeforeDownloading = enabled)) }
        persistCurrentState()
    }

    /** Whether the pages on screen keep running while the window is away; see [setWindowShown]. */
    fun setKeepPagesRunningInBackground(enabled: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(keepPagesRunningInBackground = enabled)) }
        persistCurrentState()
        syncSessions()
    }

    /** Whether a page that plays goes on while the window is away; see [setWindowShown]. */
    fun setKeepPlayingInBackground(enabled: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(keepPlayingInBackground = enabled)) }
        persistCurrentState()
        syncSessions()
    }

    /** Whether a touchpad's two-finger sideways swipe goes back and forward. */
    fun setSwipeNavigation(enabled: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(swipeNavigation = enabled)) }
        persistCurrentState()
    }

    /** Whether pulling a page down on a touchscreen reloads it. */
    fun setPullToReload(enabled: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(pullToReload = enabled)) }
        persistCurrentState()
    }

    /** Whether the page in front may be offered on the user's other devices. */
    fun setContinueOnOtherDevices(enabled: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(continueOnOtherDevices = enabled)) }
        persistCurrentState()
    }

    /** Whether two-finger swipes go the other way round (left is Back). */
    fun setReverseSwipeDirection(enabled: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(reverseSwipeDirection = enabled)) }
        persistCurrentState()
    }

    /** Whether the tab rail is expanded, with tab titles, on windows wide enough for it. */
    fun setTabRailExpanded(expanded: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(tabRailExpanded = expanded)) }
        persistCurrentState()
    }

    /** Whether the toolbar shows a Home button (Alt+Home works either way). */
    fun setShowHomeButton(enabled: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(showHomeButton = enabled)) }
        persistCurrentState()
    }

    /** Where Home goes. Custom with no address saved yet still goes to the start page. */
    fun setHomePage(homePage: HomePage) {
        _uiState.update { it.copy(settings = it.settings.copy(homePage = homePage)) }
        persistCurrentState()
    }

    /**
     * Saves [input] as the custom home page and chooses it, made whole as the address bar would
     * ([UrlResolver.homePageAddress]). Returns false, saving nothing, when it is not a web
     * address: blank, words to search for, or a `rem://`, `file:` or similar address.
     */
    fun setCustomHomePage(input: String): Boolean {
        val address = UrlResolver.homePageAddress(input) ?: return false
        _uiState.update {
            it.copy(settings = it.settings.copy(homePage = HomePage.CUSTOM, customHomePageUrl = address))
        }
        persistCurrentState()
        return true
    }

    /** Whether visited pages are recorded. Turning it off keeps the history already there. */
    fun setKeepHistory(enabled: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(keepHistory = enabled)) }
        persistCurrentState()
    }

    /**
     * Zooms the page in [tabId], and with it every page of its site, now and later. The site keeps
     * that zoom until it is set back to the one for all sites ([ZoomChange.RESET], or by stepping
     * there); then it follows that one again.
     */
    fun zoomPage(change: ZoomChange, tabId: String? = _uiState.value.activeTabId) {
        val state = _uiState.value
        val tab = state.page(tabId)?.takeIf { it.isWebPage } ?: return
        showZoom(state.zoomed(change, tab.url, tab.isPrivate) ?: return)
    }

    /** The zoom of the private tabs goes with the last of them. */
    fun forgetPrivateZoom() {
        val state = _uiState.value
        if (state.privateZoom.isNotEmpty()) showZoom(state.copy(privateZoom = emptyMap()))
    }

    /** Shows the article in the active tab alone, or its page again; nothing on a page that isn't one. */
    fun toggleReader() {
        val tab = _uiState.value.activeTab ?: return
        when (tab.reader) {
            ReaderState.NONE -> Unit
            ReaderState.AVAILABLE -> engine.openReader(tab.id, _uiState.value.settings.reader)
            ReaderState.OPENING, ReaderState.OPEN -> closeReader(tab.id)
        }
    }

    fun closeReader(tabId: String) {
        engine.closeReader(tabId)
        // At once, so a second Back goes back in the page; the page says the same a moment later
        setReaderState(tabId, ReaderState.AVAILABLE)
    }

    private fun setReaderState(tabId: String, reader: ReaderState) {
        _uiState.update { state ->
            state.withPage(tabId) { it.copy(reader = reader) }
        }
    }

    /** How the reader shows articles from now on, those open included. */
    fun setReaderStyle(style: ReaderStyle) {
        _uiState.update { it.copy(settings = it.settings.copy(reader = style)) }
        engine.setReaderStyle(style)
        persistCurrentState()
    }

    fun dismissReaderFailure() {
        _readerFailure.value = null
    }

    /** How large RemBrowse's own interface is; MainActivity shows it ([InterfaceSize]). Pages keep their size. */
    fun setInterfaceSize(percent: Int) {
        val step = InterfaceSize.stepOrNull(percent) ?: return
        _uiState.update { it.copy(settings = it.settings.copy(interfaceSize = step)) }
        persistCurrentState()
    }

    /** The zoom for every site without one of its own. A site already at it stops having its own. */
    fun setDefaultPageZoom(percent: Int) {
        val level = PageZoom.levelOrNull(percent) ?: return
        val state = _uiState.value
        val sites = state.settings.siteZoom.filterValues { it != level }
        showZoom(state.copy(settings = state.settings.copy(pageZoom = level, siteZoom = sites)))
    }

    /** Every site goes back to the zoom for all sites. */
    fun forgetSiteZoom() {
        val state = _uiState.value
        showZoom(state.copy(settings = state.settings.copy(siteZoom = emptyMap()), privateZoom = emptyMap()))
    }

    /** Shows pages at the levels in [changed], and saves them unless only the private tabs' differ. */
    private fun showZoom(changed: BrowserUiState) {
        val settings = changed.settings
        val saved = _uiState.value.settings
        _uiState.update { it.copy(settings = settings, privateZoom = changed.privateZoom) }
        // The engine has one zoom for the process, and a newer browser's is in it by then
        if (handedOver) return
        engine.setPageZoom(settings.pageZoom, settings.siteZoom, changed.privateZoom)
        if (settings != saved) persistCurrentState()
    }

    /** Changes how pages reach the screen. Pages on screen are shown the new way at once. */
    fun setPageRendering(rendering: PageRendering) {
        _uiState.update { it.copy(settings = it.settings.copy(pageRendering = rendering)) }
        persistCurrentState()
    }

    /**
     * Opens a page from the history: in place when the active tab is still empty, otherwise in a
     * new tab. Unlike a bookmark it never switches to another tab on the site, which may be
     * showing a different page of it.
     */
    fun openHistoryEntry(url: String) = openInEmptyOrNewTab(url)

    fun removeHistoryEntry(url: String) {
        historyRemovals.removing(url, _history.value, clock())
        updateHistory { entries -> entries.filterNot { it.url == url } }
        updateClosedTabs { tabs -> tabs.filterNot { it.url == url } }
        // What the user removes is gone from the device now, not when the store gets to it
        historyStore.flush()
        closedTabStore.flush()
    }

    /**
     * Forgets every page visited, the closed tabs, and the site icons kept with them: an icon is
     * kept under its site's address, so the icons left behind would still say where the user had
     * been.
     */
    fun clearHistory() {
        historyRemovals.clearing(_history.value, clock())
        updateHistory { emptyList() }
        historyStore.flush()
        siteIcons.clear()
        forgetDeclaredIcons()
        forgetClosedTabs()
    }

    /** The history as the user's other devices have changed it, too (see HistorySync). */
    override fun applySyncedHistory(entries: List<HistoryEntry>, isCleared: Boolean, isGone: (url: String) -> Boolean) {
        updateHistory { entries }
        updateClosedTabs { tabs -> tabs.filterNot { isGone(it.url) } }
        if (isCleared) {
            siteIcons.clear()
            forgetDeclaredIcons()
        }
    }

    private fun saveHistoryMarks(marks: HistoryMarks) {
        if (!handedOver) historyStore.saveMarks(marks)
    }

    private fun forgetClosedTabs() {
        _closedTabs.value = emptyList()
        if (handedOver) return
        closedTabStore.save(emptyList())
        closedTabStore.flush()
    }

    /** Tabs closed while history is off can be reopened, but are never written to the device. */
    private fun updateClosedTabs(change: (List<ClosedTab>) -> List<ClosedTab>) {
        val updated = change(_closedTabs.value)
        if (updated == _closedTabs.value) return
        _closedTabs.value = updated
        saveClosedTabs()
    }

    private fun saveClosedTabs() {
        if (handedOver || savesHeld) return
        closedTabStore.save(_closedTabs.value.filter { it.isSaved })
        // The process may be killed at any time while the window is hidden
        if (!windowShown) closedTabStore.flush()
    }

    /** Forgets which icons the sites visited named for themselves, here and on the device. */
    private fun forgetDeclaredIcons() {
        _declaredSiteIcons.value = emptyMap()
        savedSiteIcons = emptyMap()
        saveDeclaredIcons(emptyMap())
        declaredIconStore.flush()
    }

    private fun saveDeclaredIcons(icons: Map<String, List<DeclaredSiteIcon>>) {
        if (handedOver) return
        declaredIconStore.save(icons)
        // The process may be killed at any time while the window is hidden
        if (!windowShown) declaredIconStore.flush()
    }

    /**
     * A tab showed a page ([shownUrl]) or learned its title. Only ordinary web pages are kept:
     * the start page, the settings page, extension pages and other internal addresses are not, and
     * nothing from a private tab or a web panel is. A page that couldn't be loaded wasn't visited:
     * one visited before stays listed as it was.
     */
    private fun recordHistory(tabId: String, shownUrl: String?, title: String?) {
        if (!_uiState.value.settings.keepHistory) return
        val tab = _uiState.value.tabs.firstOrNull { it.id == tabId } ?: return
        if (tab.isPrivate || engine.getSession(tabId)?.isOnErrorPage == true) return
        if (!shownUrl.isNullOrBlank() && UrlResolver.isWebUrl(shownUrl)) {
            val visit = HistoryEntry(shownUrl, tab.title, historyRemovals.timeOfVisit(shownUrl, _history.value, clock()))
            updateHistory { entries -> (listOf(visit) + entries.filterNot { it.url == shownUrl }).take(MAX_HISTORY_ENTRIES) }
        } else if (title != null && UrlResolver.isWebUrl(tab.url)) {
            // The title usually arrives after the address; it belongs to the entry just made. So
            // does a blank one: on the same site, the last page's title goes only then
            val current = _history.value
            val index = current.indexOfFirst { it.url == tab.url }
            if (index >= 0 && current[index].title != title) {
                updateHistory { entries ->
                    entries.map { if (it.url == tab.url) it.copy(title = title, titleChanges = it.titleChanges + 1) else it }
                }
            }
        }
    }

    private fun updateHistory(change: (List<HistoryEntry>) -> List<HistoryEntry>) {
        val updated = change(_history.value)
        if (updated == _history.value) return
        _history.value = updated
        if (handedOver) return
        historyStore.save(updated)
        // The process may be killed at any time while the window is hidden
        if (!windowShown) historyStore.flush()
    }

    /**
     * Closes the tab a page opened only to hand over a file, back to the page with the link. The
     * engine never shows a document in such a tab (the response became a download instead), so it
     * would stay behind as an empty page once the download is over. Of several files the last one
     * closes it, and none does once the user has sent it elsewhere.
     */
    fun closeTabLeftBehindByDownload(request: DownloadRequest) {
        val tab = emptyTabOf(request) ?: return
        val unsaved = filesInstead[tab.id].orEmpty() - request
        filesInstead[tab.id] = unsaved
        if (unsaved.isEmpty()) leavingTypingAlone { closeReturningToOpener(tab.id, remember = false) }
    }

    /**
     * The link of a tab turned out to be the file of [request]. A tab that opened for it beside its
     * page gives its pane back at once, so that the next link gets a tab of its own. This one closes
     * once the file is saved, and not before: whether the rest of it would still come isn't known.
     */
    private fun noteFileInstead(request: DownloadRequest) {
        val tab = emptyTabOf(request) ?: return
        filesInstead[tab.id] = filesInstead[tab.id].orEmpty() + request
        if (tab.besidePlace == null) return
        val state = _uiState.value
        val returned = Workspaces.returnToOpener(state, tab.id)
        if (returned !== state) leavingTypingAlone { applyLayout(returned, closingTabId = tab.id) }
    }

    /** The tab of [request], if a page opened it and nothing has ever shown in it. */
    private fun emptyTabOf(request: DownloadRequest): BrowserTab? =
        _uiState.value.tabs.firstOrNull { it.id == request.tabId && it.openedByPage && it.id !in tabsWithContent }

    fun setSearchEngine(engine: SearchEngine) {
        _uiState.update { it.copy(settings = it.settings.copy(searchEngine = engine, customSearchEngineId = null)) }
        persistCurrentState()
    }

    /** Uses one of the user's own search engines. */
    fun setCustomSearchEngine(engineId: String) {
        _uiState.update { state ->
            if (state.settings.customSearchEngines.none { it.id == engineId }) return@update state
            state.copy(settings = state.settings.copy(customSearchEngineId = engineId))
        }
        persistCurrentState()
    }

    /**
     * Adds a search engine of the user's own, or changes the one with [engineId]. Returns false,
     * saving nothing, when the name or address won't do ([CustomSearchEngines]).
     */
    fun saveSearchEngine(engineId: String?, name: String, address: String): Boolean {
        if (CustomSearchEngines.nameProblem(name) != null) return false
        if (CustomSearchEngines.addressProblem(address) != null) return false
        val engines = _uiState.value.settings.customSearchEngines
        if (engineId == null && engines.size >= CustomSearchEngines.MAX_ENGINES) return false
        val engine = CustomSearchEngine(
            id = engineId ?: idGenerator(),
            name = name.trim().take(CustomSearchEngines.MAX_NAME),
            template = CustomSearchEngines.address(address)
        )
        val changed = if (engineId == null) engines + engine else engines.map { if (it.id == engineId) engine else it }
        _uiState.update { it.copy(settings = it.settings.copy(customSearchEngines = changed)) }
        persistCurrentState()
        return true
    }

    /** Removes one of the user's own engines. If it was in use, searches go to the default again. */
    fun removeSearchEngine(engineId: String) {
        _uiState.update { state ->
            val settings = state.settings
            val wasChosen = settings.customSearchEngineId == engineId
            state.copy(
                settings = settings.copy(
                    customSearchEngines = settings.customSearchEngines.filterNot { it.id == engineId },
                    customSearchEngineId = settings.customSearchEngineId.takeUnless { wasChosen },
                    searchEngine = if (wasChosen) SearchEngine.DEFAULT else settings.searchEngine
                )
            )
        }
        persistCurrentState()
    }

    /**
     * Shows the settings page, in the tab of this workspace that already has it open if there is
     * one. Passing a [section] jumps to it; otherwise an open settings tab stays where it was.
     */
    fun openSettings(section: SettingsSection? = null) {
        val state = _uiState.value
        val existing = state.tabsOf().firstOrNull { it.isSettingsPage }
        val active = state.activeTab
        val url = (section ?: SettingsSection.APPEARANCE).url
        when {
            existing != null -> {
                if (section != null) showInternalPage(existing.id, section.url)
                selectTab(existing.id)
            }
            // An untouched start page becomes the settings page instead of being left behind
            active != null && active.isUntouchedStartPage ->
                showInternalPage(active.id, url)
            else -> openNewTab(url)
        }
    }

    /**
     * Opens a terminal tab on [target] (a new terminal offers the saved hosts) and returns its
     * id. An untouched start page becomes the terminal; otherwise it gets a tab of its own.
     */
    fun openTerminal(target: TerminalTarget = TerminalTarget.Picker): String {
        val url = TerminalUrls.urlFor(target)
        val active = _uiState.value.activeTab
        return if (active != null && active.isUntouchedStartPage) {
            showInternalPage(active.id, url)
            active.id
        } else {
            openNewTab(url)
        }
    }

    /** Terminal tab [tabId] was pointed at [target] (a host picked in a new terminal). */
    fun showTerminalTarget(tabId: String, target: TerminalTarget) {
        val tab = _uiState.value.tabs.firstOrNull { it.id == tabId } ?: return
        if (!tab.isTerminal) return
        showInternalPage(tabId, TerminalUrls.urlFor(target))
    }

    /**
     * What terminal tab [tabId] is called now: the title its shell set, or the server's name.
     * Not saved on its own: shells change it at every prompt.
     */
    fun setTerminalTitle(tabId: String, title: String) {
        _uiState.update { state ->
            state.copy(tabs = state.tabs.map { if (it.id == tabId && it.isTerminal && it.title != title) it.copy(title = title) else it })
        }
    }

    /** Switches the settings tab [tabId] to [section]; its address follows, as on any page. */
    fun showSettingsSection(tabId: String, section: SettingsSection) {
        showInternalPage(tabId, section.url)
    }

    /**
     * Shows one of the app's own pages in [tabId]. Only called for a tab that already shows an
     * internal page or is an untouched start page, so no web page or history is lost.
     */
    private fun showInternalPage(tabId: String, url: String) {
        // The app draws this page, so the tab needs no engine session. A start page has one;
        // left open it would cost a content process and keep reporting about:blank for this tab.
        engine.closeSession(tabId)
        endPermissionsOf(tabId)
        _tabMedia.update { it - tabId }
        showTabSounds()
        _uiState.update { state ->
            val updated = state.copy(
                tabs = state.tabs.map {
                    if (it.id == tabId) {
                        it.copy(
                            url = url,
                            title = "",
                            isLoading = false,
                            progress = 0,
                            canGoBack = false,
                            canGoForward = false,
                            isSecure = false,
                            crashed = false
                        )
                    } else {
                        it
                    }
                }
            )
            val address = if (!state.isAddressBarFocused && updated.activeTabId == tabId) url else state.addressBarInput
            updated.copy(addressBarInput = address)
        }
        persistCurrentState()
    }

    fun setCleanSharedLinks(enabled: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(cleanSharedLinks = enabled)) }
        persistCurrentState()
    }

    fun setHttpsOnly(enabled: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(httpsOnly = enabled)) }
        engine.setHttpsOnly(enabled)
        persistCurrentState()
    }

    fun setEnhancedPrivacy(enabled: Boolean) {
        _uiState.update { it.copy(settings = it.settings.copy(enhancedPrivacy = enabled)) }
        engine.setEnhancedPrivacy(enabled)
        persistCurrentState()
    }

    /** Removes a page dialog once the UI has answered it (or the page withdrew it). */
    fun resolvePrompt(promptId: String) {
        _uiState.update { state ->
            state.copy(pendingPrompts = state.pendingPrompts.filterNot { it.id == promptId })
        }
    }

    fun shutdown() {
        dismissPrintPreview()
        persistCurrentState()
        flushStores()
        pendingPermissions.keys.toList().forEach { resolvePermission(it, PermissionAnswer.DISMISS) }
        allowedOnce.clear()
        captures.clear()
        engine.closeAll()
    }

    /**
     * Answers the site permission request [requestId]. ALLOW and BLOCK are remembered for the
     * site, and also answer the same question waiting from that site in any tab. ALLOW_ONCE lasts
     * while the tab stays on the site, and answers that tab's other requests it covers; it counts
     * as DISMISS for a request that does not offer it. DISMISS refuses this request only.
     */
    fun answerPermission(requestId: String, answer: PermissionAnswer) {
        val request = _permissionRequests.value.firstOrNull { it.id == requestId } ?: return
        val ask = pendingPermissions[requestId] ?: return
        val given = if (answer == PermissionAnswer.ALLOW_ONCE && !request.offersAllowOnce) PermissionAnswer.DISMISS else answer
        resolvePermission(requestId, given)
        val embeddedOrigin = ask.embeddedOrigin
        when (given) {
            PermissionAnswer.ALLOW, PermissionAnswer.BLOCK -> {
                _permissionRequests.value
                    .filter { other ->
                        other.origin == request.origin && request.kinds.containsAll(other.kinds) &&
                            pendingPermissions[other.id]?.embeddedOrigin == embeddedOrigin
                    }
                    .forEach { resolvePermission(it.id, given) }
                val state = if (given == PermissionAnswer.ALLOW) SitePermissionState.ALLOW else SitePermissionState.BLOCK
                request.kinds.forEach { kind -> rememberSitePermission(request.origin, kind, state, embeddedOrigin) }
                if (given == PermissionAnswer.BLOCK) {
                    // As a Block in Settings does: other tabs' "Allow this time" streams on the site end
                    request.kinds.forEach { forgetAllowedOnce(request.origin, it) }
                    stopCapturing(request.origin, request.kinds)
                }
            }
            PermissionAnswer.ALLOW_ONCE -> {
                val earlier = allowedOnce[request.tabId]?.takeIf { it.origin == request.origin }?.kinds.orEmpty()
                allowedOnce[request.tabId] = AllowedOnce(request.origin, earlier + request.kinds)
                _permissionRequests.value
                    .filter { other ->
                        other.tabId == request.tabId && other.origin == request.origin &&
                            request.kinds.containsAll(other.kinds)
                    }
                    .forEach { resolvePermission(it.id, PermissionAnswer.ALLOW_ONCE) }
            }
            PermissionAnswer.DISMISS -> Unit
        }
    }

    /** Reloads [sitePermissions] from the engine, which keeps the decisions. */
    fun refreshSitePermissions() {
        engine.loadSitePermissions { entries -> _sitePermissions.value = entries.sortedWith(sitePermissionOrder) }
    }

    /**
     * Remembers [state] for [kind] on [origin], or forgets the decision when [state] is null, so
     * the site asks again. For STORAGE_ACCESS, [embeddedOrigin] names the embedded site (see
     * [SitePermissionEntry.embeddedOrigin]); null changes every embedded site's decision.
     */
    fun setSitePermission(
        origin: String,
        kind: SitePermissionKind,
        state: SitePermissionState?,
        embeddedOrigin: String? = null
    ) {
        val site = SiteOrigins.originOf(origin) ?: return
        engine.setSitePermission(site, kind, state, embeddedOrigin)
        forgetAllowedOnce(site, kind)
        if (state != SitePermissionState.ALLOW) stopCapturing(site, setOf(kind))
        if (state != null) {
            if (kind == SitePermissionKind.STORAGE_ACCESS && embeddedOrigin == null) {
                // Only the embedded sites already listed can change: there is no new one to name
                _sitePermissions.update { list ->
                    list.map { if (it.origin == site && it.kind == kind) it.copy(state = state) else it }
                }
            } else {
                rememberSitePermission(site, kind, state, embeddedOrigin)
            }
        } else {
            _sitePermissions.update { list ->
                list.filterNot {
                    it.origin == site && it.kind == kind && (embeddedOrigin == null || it.embeddedOrigin == embeddedOrigin)
                }
            }
        }
    }

    /** Forgets every decision remembered for [origin], so it asks again for anything. */
    fun clearSitePermissions(origin: String) {
        val site = SiteOrigins.originOf(origin) ?: return
        engine.clearSitePermissions(site)
        forgetAllowedOnce(site, kind = null)
        stopCapturing(site, setOf(SitePermissionKind.CAMERA, SitePermissionKind.MICROPHONE))
        _sitePermissions.update { list -> list.filterNot { it.origin == site } }
    }

    /**
     * Clears the cookies and site data of [site], the one the More menu named for the page in
     * [tabId] (see [ClearableSite]), then reloads that page, so it starts again with nothing
     * stored: the way out of a site that keeps failing on what it saved, such as a bot check that
     * loops. Site permission decisions stay.
     *
     * The page is stopped first, so a load still under way can't store the cookie again between
     * the clear and the reload; a script already running on the page can still write until the
     * reload replaces it. The page is reloaded only if the tab is still on [site] when the
     * engine is done: a tab that has moved on to another site keeps its page. The note shows
     * either way, and when the engine refused to start the clear, the page is left as it was.
     */
    fun clearSiteData(tabId: String, site: ClearableSite) {
        val tab = _uiState.value.tabs.firstOrNull { it.id == tabId } ?: return
        if (!tab.isWebPage) return
        engine.getSession(tabId)?.stop()
        engine.clearSiteData(site.baseDomain) { cleared ->
            val now = _uiState.value.tabs.firstOrNull { it.id == tabId }
            val stillOnSite = now != null && now.isWebPage && ClearableSite.of(now.url)?.baseDomain == site.baseDomain
            if (cleared && stillOnSite) engine.getSession(tabId)?.reload()
            showSiteDataNotice(site.displayName, cleared)
        }
    }

    /**
     * Clears the cookies and site data of every site, which signs the user out of them. History,
     * bookmarks, saved SSH hosts, extensions and site permission decisions stay. Open pages are
     * not reloaded: each picks up the change when it next loads.
     */
    fun clearAllSiteData() {
        engine.clearAllSiteData { cleared -> showSiteDataNotice(siteName = null, cleared = cleared) }
    }

    fun dismissSiteDataNotice() {
        _siteDataNotice.value = null
    }

    private fun showSiteDataNotice(siteName: String?, cleared: Boolean) {
        _siteDataNotice.value = SiteDataNotice(siteName, cleared, ++siteDataNoticeSerial)
    }

    /**
     * A decision for [site] no longer allows [kinds]. A page already capturing one of them keeps
     * its stream until it reloads, so the tabs on [site] that are using it now are reloaded;
     * nothing else is. Location has no such signal: a page following it stops only when it next asks.
     */
    private fun stopCapturing(site: String, kinds: Set<SitePermissionKind>) {
        // The page that is capturing, as the engine committed to it: the address bar may already
        // show a navigation that never happened (a download, a 204, window.stop())
        captures
            .filter { (_, capture) -> capture.pageOrigin == site && capture.devices.any { it in kinds } }
            .keys.toList()
            .forEach { tabId ->
                captures.remove(tabId)
                engine.getSession(tabId)?.reload()
            }
    }

    private fun handlePermissionAsk(ask: SitePermissionAsk) {
        if (ask.kinds.isEmpty() || ask.id in pendingPermissions) {
            ask.answer(PermissionAnswer.DISMISS)
            return
        }
        // What the user already decided for the site answers it without asking again
        if (ask.kinds.any { ask.stored[it] == SitePermissionState.BLOCK }) {
            ask.answer(PermissionAnswer.DISMISS)
            return
        }
        val undecided = ask.kinds.filterNot { ask.stored[it] == SitePermissionState.ALLOW }.toSet()
        if (undecided.isEmpty()) {
            ask.answer(PermissionAnswer.ALLOW)
            return
        }
        // Nothing to ask the user in: an unknown tab, or one not showing a web page
        val tab = _uiState.value.page(ask.tabId)
        if (tab == null || !tab.isWebPage) {
            ask.answer(PermissionAnswer.DISMISS)
            return
        }
        // The ask's origin is the page in the tab's address bar, whatever frame asked
        val grants = allowedOnce[tab.id]?.takeIf { it.origin == ask.origin }
        if (grants != null && grants.kinds.containsAll(undecided)) {
            ask.answer(PermissionAnswer.ALLOW_ONCE)
            return
        }
        val request = PermissionRequest(
            id = ask.id,
            tabId = tab.id,
            origin = ask.origin,
            displayHost = SiteOrigins.displayHost(ask.origin),
            kinds = undecided,
            embeddedHost = ask.embeddedOrigin?.let(SiteOrigins::displayHost),
            offersAllowOnce = undecided.all { it.offersAllowOnce }
        )
        pendingPermissions[request.id] = ask
        _permissionRequests.update { it + request }
    }

    /** Takes request [id] off the list and gives the engine [answer]. */
    private fun resolvePermission(id: String, answer: PermissionAnswer) {
        val ask = pendingPermissions.remove(id)
        _permissionRequests.update { list -> list.filterNot { it.id == id } }
        ask?.answer(answer)
    }

    /**
     * Tab [tabId] started loading [url] as a new document (not a change within the page). Its
     * requests belong to the document that made them, which is going, so they are withdrawn,
     * also for a reload or a page of the same site. Its one-time grants end with the site, or
     * with the engine window: a new one, after its page's process died, starts without a [url].
     */
    private fun onNewDocument(tabId: String, url: String?) {
        pendingPermissions
            .filter { (_, ask) -> ask.tabId == tabId }
            .keys.toList()
            .forEach { resolvePermission(it, PermissionAnswer.DISMISS) }
        if (allowedOnce[tabId]?.origin != SiteOrigins.originOf(url)) allowedOnce.remove(tabId)
    }

    /** Tab [tabId] closed or stopped showing web pages: its requests and one-time grants end. */
    private fun endPermissionsOf(tabId: String) {
        pendingPermissions
            .filter { (_, ask) -> ask.tabId == tabId }
            .keys.toList()
            .forEach { resolvePermission(it, PermissionAnswer.DISMISS) }
        allowedOnce.remove(tabId)
        captures.remove(tabId)
    }

    /** Drops one-time grants for [kind] (every kind when null) on [site], so its new decision counts. */
    private fun forgetAllowedOnce(site: String, kind: SitePermissionKind?) {
        allowedOnce.entries.toList().forEach { (tabId, grant) ->
            if (grant.origin != site) return@forEach
            val remaining = if (kind == null) emptySet() else grant.kinds - kind
            if (remaining.isEmpty()) allowedOnce.remove(tabId) else allowedOnce[tabId] = grant.copy(kinds = remaining)
        }
    }

    /** Puts a decision the engine has just been told about into [sitePermissions] at once. */
    private fun rememberSitePermission(
        origin: String,
        kind: SitePermissionKind,
        state: SitePermissionState,
        embeddedOrigin: String?
    ) {
        val entry = SitePermissionEntry(origin, SiteOrigins.displayHost(origin), kind, state, embeddedOrigin)
        _sitePermissions.update { list ->
            (list.filterNot { it.origin == origin && it.kind == kind && it.embeddedOrigin == embeddedOrigin } + entry)
                .sortedWith(sitePermissionOrder)
        }
    }

    /** What the address bar shows for [tab]; the start page shows an empty field. */
    private fun addressTextFor(tab: BrowserTab?): String {
        return tab?.takeUnless { it.isNewTabPage }?.url.orEmpty()
    }

    /**
     * A new tab. Unless told otherwise it asks for desktop or mobile sites as Settings say, and is
     * for the workspace in front.
     */
    private fun createTabModel(
        url: String,
        desktopMode: Boolean? = null,
        isPrivate: Boolean = false,
        workspaceId: String = _uiState.value.workspaceId
    ): BrowserTab {
        return BrowserTab(
            id = idGenerator(),
            url = url,
            desktopMode = desktopMode ?: _uiState.value.settings.desktopSiteByDefault,
            // The browser's own pages have nothing private about them, and Settings has one tab
            isPrivate = isPrivate && !isInternalUrl(url),
            workspaceId = workspaceId
        )
    }

    private fun newStartPage(workspaceId: String): BrowserTab =
        createTabModel(BrowserTab.NEW_TAB_URL, workspaceId = workspaceId)

    private fun isPrivateTab(tabId: String?): Boolean =
        tabId != null && _uiState.value.tabs.any { it.id == tabId && it.isPrivate }

    private fun isInternalUrl(url: String): Boolean =
        url.trim().startsWith(BrowserTab.INTERNAL_SCHEME, ignoreCase = true)

    /** Typed text to an address, using the search engine chosen in Settings. */
    private fun resolve(input: String): String =
        UrlResolver.resolveInput(input, _uiState.value.settings.searchUrl)

    private fun ensureSessionCreated(
        tab: BrowserTab,
        // Reached for an internal page only when its tab is about to load a website: the
        // session starts empty and the caller loads the address.
        initialUrl: String = if (tab.isInternalPage) "" else tab.url
    ): BrowserSessionHandle =
        engine.getSession(tab.id) ?: engine.createSession(
            tabId = tab.id,
            initialUrl = initialUrl,
            desktopMode = tab.desktopMode,
            listener = sessionListener,
            isPrivate = tab.isPrivate
        )

    /**
     * Adds tabs to [paneTabIds] until there are enough for [requiredPaneCount] panes: of [tabs],
     * those of the workspace in front, the ones not on screen that suit it best
     * ([GroupedTabs.reluctanceToShow]), in the order of the list, and then new start pages.
     */
    private fun ensurePaneSlotsFilled(
        requiredPaneCount: Int,
        tabs: MutableList<BrowserTab>,
        paneTabIds: MutableList<String>,
        groups: List<TabGroup>,
        besidePrivate: Boolean = false
    ) {
        val distinctIds = LinkedHashSet(paneTabIds)
        paneTabIds.clear()
        paneTabIds.addAll(distinctIds)

        val content = GroupedTabs(tabs, groups)
        while (paneTabIds.size < requiredPaneCount) {
            val unusedExisting = tabs.filter { it.id !in paneTabIds }
                .minByOrNull { content.reluctanceToShow(it, besidePrivate) }
            if (unusedExisting != null) {
                paneTabIds.add(unusedExisting.id)
            } else {
                val newTab = createTabModel(BrowserTab.NEW_TAB_URL)
                tabs.add(newTab)
                paneTabIds.add(newTab.id)
            }
        }
    }

    /**
     * Makes the engine match the UI state: tabs shown in a pane get a live session and stay
     * painted, background tabs are paused, and extensions learn which single tab has focus.
     */
    private fun syncSessions() {
        val state = _uiState.value
        val visibleIds = state.visiblePageIds.toSet()
        // Fullscreen ends with the tab, or when another one comes to the front
        val fullscreenId = state.fullscreenTabId
        if (fullscreenId != null && fullscreenId != state.activePageId) {
            engine.getSession(fullscreenId)?.exitFullScreen()
            _uiState.update { it.copy(fullscreenTabId = null) }
        }
        val activeId = state.activeTabId
        // The web panels' pages are pages like any other to the engine
        val pages = state.tabs + state.panels.pages.values
        val tabIds = pages.map { it.id }.toSet()
        webPanels.forgetTabsOtherThan(tabIds)
        recordingTabIds.retainAll(tabIds)
        if (!tabIds.containsAll(_tabMedia.value.keys)) {
            _tabMedia.update { it.filterKeys(tabIds::contains) }
            showTabSounds()
        }
        // Every change of focus comes through here
        tabFocusedAt.keys.retainAll(tabIds)
        state.activePageId?.let { tabFocusedAt[it] = ++focusCount }
        // The find bar belongs to the focused tab, or the web panel: it closes when focus moves on or the page goes
        _findInPage.value?.let { find ->
            if (find.tabId != activeId && find.tabId != state.panels.shownId) closeFindInPage()
        }
        // So does a page menu, when its page leaves the screen
        _pageMenu.value?.let { menu ->
            if (menu.tabId !in visibleIds) _pageMenu.value = null
        }
        pages.forEach { tab ->
            val inPane = tab.id in visibleIds
            // Internal pages are drawn by the app and never get a session of their own
            val session = if (inPane && !tab.isInternalPage) {
                ensureSessionCreated(tab)
            } else {
                engine.getSession(tab.id) ?: return@forEach
            }
            // A pane is only worth running while someone can see it: not under a fullscreen
            // page, and not while the whole window is away, unless Settings keeps the pages on
            // screen running then. A call keeps running wherever it is.
            val windowCounts = windowShown || state.settings.keepPagesRunningInBackground
            val seen = windowCounts && isPageOnScreen(tab.id)
            session.setVisible(seen || tab.id in recordingTabIds)
            // What plays goes on in an inactive page too. It is no reason to keep one active: a
            // video nobody sees would keep the screen on over other apps, and go on being decoded.
            session.setKeepsPlaying(state.settings.keepPlayingInBackground && _tabMedia.value[tab.id]?.audible == true)
            session.setFocusedForExtensions(tab.id == activeId)
        }
        // Nobody clicks a page out of sight
        engine.setLinksBeside(state.tabs.filter { it.opensLinksBeside && it.id in visibleIds }.mapTo(mutableSetOf()) { it.id })
        // In fullscreen, and in a small window, the page is there without its developer tools
        val pageIsAlone = _uiState.value.fullscreenTabId != null || pictureInPictureTabId != null
        engine.devTools?.setSeen(if (windowShown && !pageIsAlone) visibleIds else emptySet())
    }

    /** Saves the state without its private tabs, unless what is saved of it is the same as last time. */
    private fun persistCurrentState() {
        if (handedOver || savesHeld) return
        val state = _uiState.value.withoutPrivateTabs()
        val persisted = PersistedBrowserState(
            // For a version that only knows the first fixed layouts: the nearest one
            layoutMode = state.layoutMode?.takeUnless { it == LayoutMode.SPLIT_1_2 } ?: LayoutMode.GRID_2X2,
            splitRatios = state.splitRatios,
            tabs = state.tabs.map { it.asSaved() },
            paneTabIds = state.paneTabIds,
            activePaneIndex = state.activePaneIndex,
            bookmarks = state.bookmarks,
            settings = state.settings,
            layout = state.layout,
            bookmarkFolders = state.bookmarkFolders,
            // Set for the device at start (forDevice), before the first save
            desktopSiteSetForDevice = true,
            tabGroups = state.tabGroups,
            workspaces = state.workspaces,
            workspaceId = state.workspaceId,
            otherPanes = state.otherPanes
        )
        if (persisted == lastPersisted) return
        lastPersisted = persisted
        repository.saveState(persisted)
    }
}
