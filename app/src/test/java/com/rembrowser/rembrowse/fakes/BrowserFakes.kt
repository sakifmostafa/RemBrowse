package com.rembrowser.rembrowse.fakes

import com.rembrowser.rembrowse.data.AmoApiClient
import com.rembrowser.rembrowse.data.BrowserStateRepository
import com.rembrowser.rembrowse.engine.BrowserEngine
import com.rembrowser.rembrowse.engine.BrowserSessionHandle
import com.rembrowser.rembrowse.engine.ClickedLink
import com.rembrowser.rembrowse.engine.FindResult
import com.rembrowser.rembrowse.engine.ExtensionManager
import com.rembrowser.rembrowse.engine.SessionEventListener
import com.rembrowser.rembrowse.engine.SessionNavigationUpdate
import com.rembrowser.rembrowse.engine.SitePermissionAsk
import com.rembrowser.rembrowse.model.AddonUpdateResult
import com.rembrowser.rembrowse.model.AddonUpdateTarget
import com.rembrowser.rembrowse.model.AmoAddon
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.ExtensionInstallPrompt
import com.rembrowser.rembrowse.model.ExtensionPopupState
import com.rembrowser.rembrowse.model.InstalledExtension
import com.rembrowser.rembrowse.model.MediaCommand
import com.rembrowser.rembrowse.model.PermissionAnswer
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.SitePermissionEntry
import com.rembrowser.rembrowse.model.SitePermissionKind
import com.rembrowser.rembrowse.model.SitePermissionState
import com.rembrowser.rembrowse.model.SiteOrigins
import com.rembrowser.rembrowse.model.TabMedia
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow

class FakeSessionHandle(
    override val tabId: String,
    initialUrl: String,
    initialDesktopMode: Boolean,
    val listener: SessionEventListener,
    val isPrivate: Boolean = false
) : BrowserSessionHandle {
    val loadedUrls = mutableListOf(initialUrl)

    /** The address the page last committed to (a load or a move within it), not a page start. */
    var committedUrl: String = initialUrl
        private set(value) {
            field = value
            isOnErrorPage = false
            loadedFrom = value
        }
    var desktopModeEnabled: Boolean = initialDesktopMode

    /** True from the start: every window of the engine starts active, and stays so until it is told. */
    var visibleState: Boolean = true
    var focusedForExtensionsState: Boolean = false
    var reloadCount: Int = 0
    var stopCount: Int = 0
    var goBackCount: Int = 0
    var goForwardCount: Int = 0
    var isClosed: Boolean = false
    var exitFullScreenCount: Int = 0
    var printCount: Int = 0

    /**
     * Loads are recorded but not reported, as when the page asks to stay (`beforeunload`) or
     * the new page has not arrived yet. Nothing about history is reported either way: a test
     * says what the engine's Back would do with [simulateHistoryMove] or [simulatePageLoad].
     */
    var holdLoads: Boolean = false

    override fun loadUrl(url: String) {
        loadedUrls.add(url)
        if (holdLoads) return
        committedUrl = url
        listener.onSessionUpdated(tabId, SessionNavigationUpdate(url = url))
    }

    /** The links clicked in another tab that this one was sent to, as opposed to an address alone. */
    val followedUrls = mutableListOf<String>()

    override fun follow(link: ClickedLink) {
        followedUrls += link.url
        super.follow(link)
    }

    override fun reload() { reloadCount++ }

    override var isOnErrorPage = false
        private set

    override fun isTitled(url: String): Boolean = url == committedUrl

    override var loadedFrom: String? = initialUrl
        private set

    override fun stop() { stopCount++ }
    override fun goBack() { goBackCount++ }
    override fun goForward() { goForwardCount++ }
    override fun setDesktopMode(enabled: Boolean) { desktopModeEnabled = enabled }
    override fun setVisible(visible: Boolean) { visibleState = visible }
    override fun setFocusedForExtensions(focused: Boolean) { focusedForExtensionsState = focused }
    override fun close() { isClosed = true }
    override fun exitFullScreen() { exitFullScreenCount++ }
    override fun print() { printCount++ }

    /** How many times Back was offered to the page. */
    var handleBackCount = 0

    /** True when the page has something of its own open that Back closes (a dialog or popover). */
    var pageTakesBack = false

    /**
     * True to keep Back offered to the page waiting for [answerBack], as the real engine's answer
     * comes later; otherwise the page answers at once, with [pageTakesBack].
     */
    var answersBackLater = false
    private val unansweredBacks = ArrayDeque<Pair<() -> Unit, () -> Unit>>()

    /** Back offered to the page and not answered yet. */
    val unansweredBackCount: Int get() = unansweredBacks.size

    override fun handleBack(onHandled: () -> Unit, onUnhandled: () -> Unit) {
        handleBackCount++
        when {
            answersBackLater -> unansweredBacks.addLast(onHandled to onUnhandled)
            pageTakesBack -> onHandled()
            else -> onUnhandled()
        }
    }

    /**
     * The page answers the oldest Back still waiting: [handled] when it closed something of its
     * own. An engine error answers as not handled.
     */
    fun answerBack(handled: Boolean) {
        val (onHandled, onUnhandled) = unansweredBacks.removeFirst()
        if (handled) onHandled() else onUnhandled()
    }

    /** Every find in page asked of this page: (query, backwards, matchCase). */
    val finds = mutableListOf<Triple<String, Boolean, Boolean>>()
    var findClearCount = 0
    private var pendingFind: ((FindResult) -> Unit)? = null

    override fun findInPage(query: String, backwards: Boolean, matchCase: Boolean, onResult: (FindResult) -> Unit) {
        finds += Triple(query, backwards, matchCase)
        pendingFind = onResult
    }

    override fun clearFindInPage() { findClearCount++ }

    /** The engine answers the latest find. */
    fun answerFind(result: FindResult) {
        pendingFind?.invoke(result)
    }

    private var isFullScreen = false

    /** The page pressed (or left) its fullscreen button. */
    fun simulateFullScreen(fullScreen: Boolean) {
        isFullScreen = fullScreen
        listener.onFullScreenChanged(tabId, fullScreen)
    }

    /** The page's developer tools want to be seen: a script has stopped. */
    fun simulateDevToolsAttention() = listener.onDevToolsAttention(tabId)

    /** What the page was told to do with its media, in order. */
    var keepsPlayingState = false
    override fun setKeepsPlaying(keeps: Boolean) { keepsPlayingState = keeps }

    val mediaCommands = mutableListOf<MediaCommand>()

    override fun performMedia(command: MediaCommand) {
        mediaCommands += command
    }

    /** The page plays [media], or, as null, has nothing left to play. */
    fun simulateMedia(media: TabMedia?) {
        listener.onMediaChanged(tabId, media)
    }

    /** The page started or stopped using the camera or microphone. */
    fun simulateRecording(recording: Boolean) {
        listener.onRecordingChanged(tabId, recording)
    }

    /**
     * The page now captures [devices] (CAMERA and/or MICROPHONE; none when it stopped), reported
     * as the real engine does: whether it records at all, then which devices, with the origin of
     * the page committed in this tab (by default the last load, not a page start).
     */
    fun simulateCaptureDevices(
        devices: Set<SitePermissionKind>,
        pageOrigin: String? = SiteOrigins.originOf(committedUrl)
    ) {
        listener.onRecordingChanged(tabId, devices.isNotEmpty())
        listener.onCaptureDevicesChanged(tabId, devices, pageOrigin)
    }

    /** A right click on this page that the page left to the browser: on a link, a picture, or neither. */
    fun simulateContextMenu(
        linkUrl: String? = null,
        linkText: String? = null,
        mediaUrl: String? = null,
        mediaType: com.rembrowser.rembrowse.model.PageMediaType = com.rembrowser.rembrowse.model.PageMediaType.NONE,
        serial: Long = 1
    ) {
        listener.onContextMenuRequested(
            com.rembrowser.rembrowse.model.PageContextMenu(
                tabId = tabId,
                linkUrl = linkUrl,
                linkText = linkText,
                mediaUrl = mediaUrl,
                mediaType = mediaType,
                x = 120f,
                y = 80f,
                serial = serial
            )
        )
    }

    /** The page at [url] couldn't be loaded, and one that says so came in its place. Its title is not told. */
    fun simulateErrorPage(url: String) {
        val isAnother = url != committedUrl
        committedUrl = url
        isOnErrorPage = true
        listener.onSessionUpdated(
            tabId,
            SessionNavigationUpdate(url = url, title = "".takeIf { isAnother }, isLoading = false, progress = 100)
        )
    }

    fun simulatePageLoad(url: String, title: String, canGoBack: Boolean = true) {
        committedUrl = url
        listener.onSessionUpdated(
            tabId,
            SessionNavigationUpdate(
                url = url,
                title = title,
                isLoading = false,
                progress = 100,
                canGoBack = canGoBack,
                canGoForward = false
            )
        )
    }

    /** The page moved on to [url] within itself: nothing was loaded. */
    fun simulateMoveWithin(url: String) {
        val address = loadedFrom
        committedUrl = url
        loadedFrom = address
        listener.onSessionUpdated(tabId, SessionNavigationUpdate(url = url))
    }

    /** The user moved through this tab's history (back or forward) and landed on [url]. */
    fun simulateHistoryMove(url: String, canGoBack: Boolean, canGoForward: Boolean) {
        committedUrl = url
        listener.onSessionUpdated(
            tabId,
            SessionNavigationUpdate(url = url, isLoading = false, canGoBack = canGoBack, canGoForward = canGoForward)
        )
    }

    /** A page started loading. Whether it ever comes is another matter; see [simulateArrival]. */
    fun simulatePageStart(url: String) {
        listener.onSessionUpdated(
            tabId,
            SessionNavigationUpdate(
                url = url,
                isLoading = true.takeUnless { url == BrowserTab.NEW_TAB_URL },
                progress = 10,
                crashed = false,
                isPageStart = true
            )
        )
    }

    /** The page that was loading is on screen now, and has said nothing of itself yet. */
    fun simulateArrival(url: String) {
        committedUrl = url
        listener.onSessionUpdated(tabId, SessionNavigationUpdate(url = url, title = "", isSecure = false))
    }

    /** The user's Back or Forward is taking the tab to [url], whose page is yet to come. */
    fun simulateGoingTo(url: String) {
        simulatePageStart(url)
        val title = "".takeIf { url == BrowserTab.NEW_TAB_URL }
        listener.onSessionUpdated(
            tabId,
            SessionNavigationUpdate(url = url, title = title, isSecure = false, isAddressOnly = true)
        )
    }

    /** Nothing came of where the user sent the tab: it is still on the page it was on. */
    fun simulateStillThere(url: String, isSecure: Boolean = false) {
        val title = "".takeIf { url == BrowserTab.NEW_TAB_URL }
        listener.onSessionUpdated(
            tabId,
            SessionNavigationUpdate(url = url, title = title, isSecure = isSecure, isAddressOnly = true)
        )
        listener.onSessionUpdated(tabId, SessionNavigationUpdate(isLoading = false, progress = 100))
    }

    /** The engine says whether the page is secure; only then is it known to be another one of the same site ([isOther]). */
    fun simulateSecurityChange(isSecure: Boolean, isOther: Boolean = false) {
        listener.onSessionUpdated(tabId, SessionNavigationUpdate(title = "".takeIf { isOther }, isSecure = isSecure))
    }

    fun simulateCrashLoop() {
        // As the engine reports it: a dead page fills no window
        if (isFullScreen) simulateFullScreen(false)
        listener.onSessionUpdated(tabId, SessionNavigationUpdate(isLoading = false, crashed = true))
    }

    /** A page in this tab opened a new window (`window.open` / `target=_blank`). */
    /** The page called window.close(). */
    fun simulateCloseRequest() {
        listener.onCloseRequested(tabId)
    }

    /** A Ctrl+click or middle click on a link, reported for [fromTabId] (this tab unless told otherwise). */
    fun simulateOpenLink(url: String, inForeground: Boolean = false, fromTabId: String = tabId) {
        listener.onOpenLinkRequested(fromTabId, url, inForeground)
    }

    /** A plain click on a link of this page, handed over as its links open beside it. Returns every answer to it. */
    fun simulateLinkClick(url: String): List<String?> {
        val answers = mutableListOf<String?>()
        listener.onLinkClicked(tabId, ClickedLink(url) { answers += it })
        return answers
    }

    /** Ctrl and the mouse wheel over this page. */
    fun simulateZoomWheel(change: com.rembrowser.rembrowse.model.ZoomChange) {
        listener.onZoomRequested(tabId, change)
    }

    /** The page's own script says whether the reader can show it, or does. */
    fun simulateReader(state: com.rembrowser.rembrowse.model.ReaderState) {
        listener.onReaderChanged(tabId, state)
    }

    fun simulateReaderFailed() {
        listener.onReaderFailed(tabId)
    }

    fun simulateNewTab(url: String) {
        listener.onNewTabRequested(url, tabId)
    }

    /** The page in this tab offered a file the engine cannot display. */
    fun simulateDownload(
        url: String,
        fileName: String,
        bytes: ByteArray = ByteArray(0),
        mimeType: String = "application/octet-stream",
        skipConfirmation: Boolean = false
    ): com.rembrowser.rembrowse.model.DownloadRequest {
        val request = com.rembrowser.rembrowse.model.DownloadRequest(
            tabId = tabId,
            url = url,
            fileName = fileName,
            mimeType = mimeType,
            contentLength = bytes.size.toLong(),
            skipConfirmation = skipConfirmation,
            body = TrackedInputStream(bytes),
            isPrivate = isPrivate
        )
        listener.onDownloadRequested(request)
        return request
    }

    /** The engine finished laying this tab's page out as a PDF for printing. */
    fun simulatePrintReady(
        pdfPath: String,
        documentName: String = "Example",
        forTabId: String = tabId,
        requestedByPage: Boolean = false
    ) {
        listener.onPrintReady(forTabId, pdfPath, documentName, requestedByPage)
    }

    fun simulatePrompt(prompt: com.rembrowser.rembrowse.model.PagePrompt) {
        listener.onPromptRequested(prompt)
    }

    fun simulatePromptWithdrawn(promptId: String) {
        listener.onPromptDismissed(promptId)
    }
}

/** A site permission request made with [FakeBrowserEngine.simulatePermissionRequest], and how it was answered. */
class FakePermissionAsk internal constructor() {
    lateinit var ask: SitePermissionAsk
        internal set

    val id: String
        get() = ask.id

    /** The answer the engine received, or null while the request waits. */
    var answer: PermissionAnswer? = null
        internal set

    val isAnswered: Boolean
        get() = answer != null

    /** Whether the engine itself withdrew the request (its page or tab went away). */
    var withdrawn: Boolean = false
        internal set
}

/** One call to [FakeBrowserEngine.setSitePermission]. */
data class SitePermissionChange(
    val origin: String,
    val kind: SitePermissionKind,
    val state: SitePermissionState?,
    val embeddedOrigin: String?
)

class FakeBrowserEngine : BrowserEngine {
    val sessions = linkedMapOf<String, FakeSessionHandle>()

    /** [FakeSessionHandle.holdLoads] of the sessions made from now on. */
    var holdLoadsOfNewSessions = false
    override val devTools = FakeDevTools { tabId -> sessions[tabId] }
    var enhancedPrivacy: Boolean? = null
    var httpsOnly: Boolean? = null

    override fun setHttpsOnly(enabled: Boolean) {
        httpsOnly = enabled
    }

    /** Tabs whose https address the engine made of an http one. */
    val upgradedTabs = mutableSetOf<String>()

    override fun addressAskedFor(tabId: String, url: String): String =
        if (tabId in upgradedTabs) url.replaceFirst("https://", "http://") else url

    override fun setEnhancedPrivacy(enabled: Boolean) {
        enhancedPrivacy = enabled
    }

    /** Whose pages the engine was told there are at the start. */
    var restoredTabs: Set<String>? = null

    override fun onTabsRestored(tabIds: Set<String>) {
        restoredTabs = tabIds
    }

    /** The tabs whose clicked links are handed over. */
    var tabsWithLinksBeside: Set<String> = emptySet()

    override fun setLinksBeside(tabIds: Set<String>) {
        tabsWithLinksBeside = tabIds
    }

    /** The zoom levels in force: the one for all sites, and each site's own. */
    var pageZoom: Pair<Int, Map<String, Int>>? = null

    var privateZoom: Map<String, Int> = emptyMap()

    override fun setPageZoom(standard: Int, sites: Map<String, Int>, privateSites: Map<String, Int>) {
        pageZoom = standard to sites
        privateZoom = privateSites
    }

    /** The tabs asked to show their article, with its look, and those asked to show the page again. */
    val readersOpened = mutableListOf<Pair<String, com.rembrowser.rembrowse.model.ReaderStyle>>()
    val readersClosed = mutableListOf<String>()
    var readersStyle: com.rembrowser.rembrowse.model.ReaderStyle? = null

    override fun openReader(tabId: String, style: com.rembrowser.rembrowse.model.ReaderStyle) {
        readersOpened += tabId to style
    }

    override fun closeReader(tabId: String) {
        readersClosed += tabId
    }

    override fun setReaderStyle(style: com.rembrowser.rembrowse.model.ReaderStyle) {
        readersStyle = style
    }

    /**
     * The site permission decisions this engine remembers, as the real one keeps them in its
     * stores. Tests may seed it; answers and setSitePermission calls change it as they would there.
     */
    val storedPermissions = mutableListOf<SitePermissionEntry>()

    /** Every setSitePermission call, in order. */
    val sitePermissionChanges = mutableListOf<SitePermissionChange>()

    /** Every origin clearSitePermissions was called for, in order. */
    val clearedPermissionOrigins = mutableListOf<String>()

    /** Every request simulated so far, oldest first. */
    val permissionAsks = mutableListOf<FakePermissionAsk>()

    /** The requests still waiting for an answer. */
    val pendingPermissionAsks: List<FakePermissionAsk>
        get() = permissionAsks.filterNot { it.isAnswered }

    private var permissionAskSerial = 0

    /**
     * The page in [tabId] asks for [kinds] on [origin]. [stored] is what the engine reports as
     * already decided; by default it is read from [storedPermissions], as the real engine reads
     * its stores. Answers are recorded on the returned handle, and ALLOW and BLOCK are remembered
     * in [storedPermissions] for the kinds not already decided, as the real engine does.
     */
    fun simulatePermissionRequest(
        tabId: String,
        origin: String,
        kinds: Set<SitePermissionKind>,
        embeddedOrigin: String? = null,
        stored: Map<SitePermissionKind, SitePermissionState>? = null
    ): FakePermissionAsk {
        val session = sessions[tabId] ?: error("No session for tab $tabId")
        val remembered = stored ?: storedPermissions
            .filter { it.origin == origin && it.kind in kinds && it.embeddedOrigin == embeddedOrigin }
            .associate { it.kind to it.state }
        val fake = FakePermissionAsk()
        fake.ask = SitePermissionAsk(
            id = "perm-${++permissionAskSerial}",
            tabId = tabId,
            origin = origin,
            kinds = kinds,
            embeddedOrigin = embeddedOrigin,
            stored = remembered
        ) { answer ->
            fake.answer = answer
            val state = when (answer) {
                PermissionAnswer.ALLOW -> SitePermissionState.ALLOW
                PermissionAnswer.BLOCK -> SitePermissionState.BLOCK
                else -> null
            }
            if (state != null) (kinds - remembered.keys).forEach { remember(origin, it, state, embeddedOrigin) }
        }
        permissionAsks += fake
        session.listener.onPermissionRequested(fake.ask)
        return fake
    }

    /**
     * The engine's remembered decisions changed other than as answered (an Allow Android refused
     * the app the device for). The fake changes [storedPermissions] as [change] says first.
     */
    fun simulateSitePermissionsChanged(change: MutableList<SitePermissionEntry>.() -> Unit = {}) {
        storedPermissions.change()
        sessions.values.firstOrNull()?.listener?.onSitePermissionsChanged()
    }

    /** The engine withdraws [fake] itself, as the real one does when its page goes: DISMISS, then a notice. */
    fun simulatePermissionWithdrawn(fake: FakePermissionAsk) {
        if (fake.isAnswered) return
        fake.withdrawn = true
        fake.ask.answer(PermissionAnswer.DISMISS)
        sessions[fake.ask.tabId]?.listener?.onPermissionRequestWithdrawn(fake.id)
    }

    override fun loadSitePermissions(onResult: (List<SitePermissionEntry>) -> Unit) {
        onResult(storedPermissions.toList())
    }

    override fun setSitePermission(
        origin: String,
        kind: SitePermissionKind,
        state: SitePermissionState?,
        embeddedOrigin: String?
    ) {
        sitePermissionChanges += SitePermissionChange(origin, kind, state, embeddedOrigin)
        if (state == null || (kind == SitePermissionKind.STORAGE_ACCESS && embeddedOrigin == null)) {
            val matching = storedPermissions.filter {
                it.origin == origin && it.kind == kind && (embeddedOrigin == null || it.embeddedOrigin == embeddedOrigin)
            }
            storedPermissions.removeAll(matching)
            if (state != null) storedPermissions += matching.map { it.copy(state = state) }
        } else {
            remember(origin, kind, state, embeddedOrigin)
        }
    }

    override fun clearSitePermissions(origin: String) {
        clearedPermissionOrigins += origin
        storedPermissions.removeAll { it.origin == origin }
    }

    /** Every base domain clearSiteData was called for, in order. */
    val clearedSiteDataDomains = mutableListOf<String>()

    /** How many times clearAllSiteData was called. */
    var allSiteDataClears = 0

    /** What a clear reports when it finishes; false stands for the engine failing. */
    var siteDataClearSucceeds = true

    /**
     * While true, clears wait in [pendingSiteDataClears] until [finishSiteDataClears], as the
     * real engine answers later; otherwise they finish at once.
     */
    var holdSiteDataClears = false
    private val pendingSiteDataClears = mutableListOf<(Boolean) -> Unit>()

    /** Finishes the clears held so far, with [siteDataClearSucceeds]. */
    fun finishSiteDataClears() {
        val pending = pendingSiteDataClears.toList()
        pendingSiteDataClears.clear()
        pending.forEach { it(siteDataClearSucceeds) }
    }

    /** Each session's stop count when the last clearSiteData call came, to tell a stop before it from one after. */
    var stopsAtLastSiteDataClear: Map<String, Int> = emptyMap()

    override fun clearSiteData(baseDomain: String, onDone: (cleared: Boolean) -> Unit) {
        clearedSiteDataDomains += baseDomain
        stopsAtLastSiteDataClear = sessions.mapValues { it.value.stopCount }
        if (holdSiteDataClears) pendingSiteDataClears += onDone else onDone(siteDataClearSucceeds)
    }

    override fun clearAllSiteData(onDone: (cleared: Boolean) -> Unit) {
        allSiteDataClears++
        if (holdSiteDataClears) pendingSiteDataClears += onDone else onDone(siteDataClearSucceeds)
    }

    private fun remember(origin: String, kind: SitePermissionKind, state: SitePermissionState, embeddedOrigin: String?) {
        storedPermissions.removeAll { it.origin == origin && it.kind == kind && it.embeddedOrigin == embeddedOrigin }
        storedPermissions += SitePermissionEntry(origin, SiteOrigins.displayHost(origin), kind, state, embeddedOrigin)
    }

    /** As the real engine does, a session that goes withdraws the requests its page made. */
    private fun withdrawPermissionAsks(tabId: String) {
        pendingPermissionAsks.filter { it.ask.tabId == tabId }.forEach(::simulatePermissionWithdrawn)
    }

    override fun createSession(
        tabId: String,
        initialUrl: String,
        desktopMode: Boolean,
        listener: SessionEventListener,
        isPrivate: Boolean
    ): BrowserSessionHandle {
        val handle = FakeSessionHandle(tabId, initialUrl, desktopMode, listener, isPrivate)
        handle.holdLoads = holdLoadsOfNewSessions
        sessions[tabId] = handle
        return handle
    }

    override fun getSession(tabId: String): BrowserSessionHandle? = sessions[tabId]

    override fun closeSession(tabId: String) {
        withdrawPermissionAsks(tabId)
        devTools.close(tabId)
        sessions.remove(tabId)?.close()
    }

    override fun closeAll() {
        sessions.keys.toList().forEach(::withdrawPermissionAsks)
        sessions.values.forEach { it.close() }
        sessions.clear()
    }
}

class FakeBrowserStateRepository(
    var storedState: PersistedBrowserState = PersistedBrowserState()
) : BrowserStateRepository {
    var saveCount = 0

    override fun loadState(): PersistedBrowserState = storedState

    override fun saveState(state: PersistedBrowserState) {
        saveCount++
        storedState = state
    }
}

class FakeDefaultExtensionStore(
    override var defaultBlockerProvisioned: Boolean = false,
    override var blockerMovedToUblock: Boolean = false
) : com.rembrowser.rembrowse.data.DefaultExtensionStore

class FakeAmoApiClient : AmoApiClient {
    var featuredResult: Result<List<AmoAddon>> = Result.success(emptyList())
    var searchResult: Result<List<AmoAddon>> = Result.success(emptyList())
    val searchedQueries = mutableListOf<String>()

    /** When set, the featured request suspends until this is completed. */
    var featuredGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    override suspend fun fetchFeaturedExtensions(pageSize: Int): Result<List<AmoAddon>> {
        featuredGate?.await()
        return featuredResult
    }

    override suspend fun searchExtensions(query: String, pageSize: Int): Result<List<AmoAddon>> {
        searchedQueries.add(query)
        return searchResult
    }
}

class FakeExtensionManager : ExtensionManager {
    override val installedExtensions = MutableStateFlow<List<InstalledExtension>>(emptyList())
    override val pendingPrompt = MutableStateFlow<ExtensionInstallPrompt?>(null)
    override val activePopup = MutableStateFlow<ExtensionPopupState?>(null)

    var nextInstallResult: Result<InstalledExtension>? = null

    /** When set, installs suspend until this is completed, to exercise in-flight behaviour. */
    var installGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null
    val installedUris = mutableListOf<String>()
    val triggeredActionIds = mutableListOf<String>()
    var lastPromptDecision: Boolean? = null
    var lastTechnicalDataDecision: Boolean? = null

    /**
     * When set, what refreshInstalled returns, without touching [installedExtensions] first: on a
     * device the state flow's copy arrives a moment after the result.
     */
    var refreshResult: Result<List<InstalledExtension>>? = null

    /** When set, setEnabled fails with this for the extension id, leaving it as it was. */
    var setEnabledFailureFor = mutableSetOf<String>()

    override suspend fun refreshInstalled(): Result<List<InstalledExtension>> {
        refreshCount++
        return refreshResult ?: Result.success(installedExtensions.value)
    }

    override suspend fun installFromUri(uri: String): Result<InstalledExtension> {
        installedUris.add(uri)
        installGate?.await()
        val result = nextInstallResult ?: Result.success(
            InstalledExtension(
                id = "ext-${installedUris.size}@rembrowse",
                name = "Installed Extension ${installedUris.size}",
                version = "1.0.0",
                description = "Installed from $uri",
                enabled = true,
                hasBrowserAction = true
            )
        )
        result.onSuccess { ext ->
            installedExtensions.value = installedExtensions.value.filterNot { it.id == ext.id } + ext
        }
        return result
    }

    /** uri to expectedId, for installs that skipped the permission review. */
    val trustedInstalls = mutableListOf<Pair<String, String>>()
    var nextTrustedInstallResult: Result<InstalledExtension>? = null

    override suspend fun installTrusted(uri: String, expectedId: String): Result<InstalledExtension> {
        trustedInstalls.add(uri to expectedId)
        val result = nextTrustedInstallResult ?: Result.success(
            InstalledExtension(
                id = expectedId,
                name = "uBlock Origin",
                version = "1.61.2",
                description = "Blocks ads and trackers",
                enabled = true,
                hasBrowserAction = true
            )
        )
        result.onSuccess { ext ->
            installedExtensions.value = installedExtensions.value.filterNot { it.id == ext.id } + ext
        }
        return result
    }

    override suspend fun setEnabled(extensionId: String, enabled: Boolean): Result<Unit> {
        if (extensionId in setEnabledFailureFor) return Result.failure(java.io.IOException("cannot switch $extensionId"))
        installedExtensions.value = installedExtensions.value.map {
            if (it.id == extensionId) it.copy(enabled = enabled) else it
        }
        return Result.success(Unit)
    }

    override suspend fun setWorksInPrivateTabs(extensionId: String, allowed: Boolean): Result<Unit> {
        installedExtensions.value = installedExtensions.value.map {
            if (it.id == extensionId) it.copy(worksInPrivateTabs = allowed) else it
        }
        return Result.success(Unit)
    }

    override suspend fun uninstall(extensionId: String): Result<Unit> {
        installedExtensions.value = installedExtensions.value.filterNot { it.id == extensionId }
        return Result.success(Unit)
    }

    override fun triggerBrowserAction(extensionId: String) {
        triggeredActionIds.add(extensionId)
        val ext = installedExtensions.value.firstOrNull { it.id == extensionId }
        if (ext != null) {
            activePopup.value = ExtensionPopupState(ext.id, ext.name, "popup-${ext.id}")
        }
    }

    override fun dismissPopup() {
        activePopup.value = null
    }

    override fun dismissPrompt(prompt: ExtensionInstallPrompt, allow: Boolean, shareTechnicalData: Boolean) {
        if (pendingPrompt.value !== prompt) return
        lastPromptDecision = allow
        lastTechnicalDataDecision = shareTechnicalData
        prompt.onDecision(allow, shareTechnicalData)
        pendingPrompt.value = null
    }

    /** Built-in add-ons, listed for the update check besides [installedExtensions] (which never shows them). */
    var builtInAddonIds = listOf<String>()

    /** When set, what addonUpdateTargets returns. */
    var addonTargetsResult: Result<List<AddonUpdateTarget>>? = null

    /** What updateAddon answers for an add-on; one with none is up to date. */
    val addonUpdateResults = mutableMapOf<String, AddonUpdateResult>()

    /** updateAddon throws this for these add-ons, which a real manager never does. */
    val addonUpdateThrows = mutableMapOf<String, Throwable>()

    /** When set, updates suspend until this is completed. */
    var addonUpdateGate: kotlinx.coroutines.CompletableDeferred<Unit>? = null

    /** Updates of these add-ons suspend until theirs is completed, as one waiting on its review does. */
    val addonUpdateGateFor = mutableMapOf<String, kotlinx.coroutines.CompletableDeferred<Unit>>()

    /** Each updateAddon call: the add-on and the version it was told to decline without asking. */
    val addonUpdateCalls = mutableListOf<Pair<String, String?>>()
    var refreshCount = 0
        private set

    override suspend fun addonUpdateTargets(): Result<List<AddonUpdateTarget>> = addonTargetsResult
        ?: Result.success(
            installedExtensions.value.map { AddonUpdateTarget(it.id, it.name) } +
                builtInAddonIds.map { AddonUpdateTarget(it, it, builtIn = true) }
        )

    override suspend fun updateAddon(extensionId: String, declinedVersion: String?): AddonUpdateResult {
        addonUpdateCalls.add(extensionId to declinedVersion)
        addonUpdateGate?.await()
        addonUpdateGateFor[extensionId]?.await()
        addonUpdateThrows[extensionId]?.let { throw it }
        val result = addonUpdateResults[extensionId] ?: AddonUpdateResult.UpToDate
        if (result is AddonUpdateResult.Updated) {
            installedExtensions.value = installedExtensions.value.map {
                if (it.id == extensionId) it.copy(version = result.version) else it
            }
        }
        return result
    }
}

/** A response body that records whether it was read and closed, and can fail or call back. */
class TrackedInputStream(
    private val data: ByteArray,
    /** Fail once this many bytes have been handed out; negative for never. */
    private val failAfterBytes: Int = -1,
    /** How many bytes one read may return, to force a download into several steps. */
    private val chunkSize: Int = Int.MAX_VALUE,
    /** Called before each read with the number of bytes handed out so far. */
    private val beforeRead: (Int) -> Unit = {}
) : java.io.InputStream() {
    var position = 0
        private set
    var isClosed = false
        private set
    val wasRead: Boolean
        get() = position > 0

    override fun read(): Int {
        val single = ByteArray(1)
        return if (read(single, 0, 1) < 0) -1 else single[0].toInt() and 0xff
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        beforeRead(position)
        if (isClosed) throw java.io.IOException("Stream is closed")
        if (failAfterBytes in 0..position) throw java.io.IOException("Connection lost")
        if (position >= data.size) return -1
        var count = minOf(length, chunkSize, data.size - position)
        if (failAfterBytes >= 0) count = minOf(count, failAfterBytes - position)
        System.arraycopy(data, position, buffer, offset, count)
        position += count
        return count
    }

    override fun close() {
        isClosed = true
    }
}

class FakeDownloadStorage : com.rembrowser.rembrowse.data.DownloadStorage {
    override val locationLabel = "The Downloads folder on this device"
    override val isSharedFolder = true

    /** Finished files by name. */
    val saved = linkedMapOf<String, ByteArray>()
    val discarded = mutableListOf<String>()
    val missingUris = mutableSetOf<String>()
    var failOnCreate = false
    private val inFlight = mutableSetOf<String>()

    fun uriFor(fileName: String) = "content://downloads/$fileName"

    override fun create(fileName: String, mimeType: String): com.rembrowser.rembrowse.data.DownloadTarget {
        if (failOnCreate) throw java.io.IOException("No space left")
        val name = com.rembrowser.rembrowse.util.DownloadFileNames.unique(fileName) { it in saved || it in inFlight }
        inFlight += name
        val buffer = java.io.ByteArrayOutputStream()
        return object : com.rembrowser.rembrowse.data.DownloadTarget {
            override val fileName = name
            override fun openOutput(): java.io.OutputStream = buffer
            override fun commit(): String {
                inFlight -= name
                saved[name] = buffer.toByteArray()
                return uriFor(name)
            }
            override fun discard() {
                inFlight -= name
                discarded += name
            }
        }
    }

    override fun exists(contentUri: String): Boolean = contentUri !in missingUris
}

class FakeDownloadHistoryStore(
    var stored: List<com.rembrowser.rembrowse.model.DownloadItem> = emptyList()
) : com.rembrowser.rembrowse.data.DownloadHistoryStore {
    var saveCount = 0
    override fun load() = stored
    override fun save(items: List<com.rembrowser.rembrowse.model.DownloadItem>) {
        stored = items
        saveCount++
    }
}

class FakeReadingListStore(
    var saved: com.rembrowser.rembrowse.model.ReadingListContent = com.rembrowser.rembrowse.model.ReadingListContent()
) : com.rembrowser.rembrowse.data.ReadingListStore {
    override fun load() = saved
    override fun save(content: com.rembrowser.rembrowse.model.ReadingListContent) {
        saved = content
    }
}
