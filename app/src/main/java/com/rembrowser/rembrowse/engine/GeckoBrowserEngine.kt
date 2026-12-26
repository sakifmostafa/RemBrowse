package com.rembrowser.rembrowse.engine

import android.annotation.SuppressLint
import android.content.Context
import android.net.Uri
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.webkit.MimeTypeMap
import com.rembrowser.rembrowse.BuildConfig
import com.rembrowser.rembrowse.data.ClipboardImages
import com.rembrowser.rembrowse.data.PageImageClipboard
import com.rembrowser.rembrowse.data.SharedPrefsSitePermissionStore
import com.rembrowser.rembrowse.data.SharedPrefsTranslationStore
import com.rembrowser.rembrowse.data.SitePermissionStore
import com.rembrowser.rembrowse.data.UploadCache
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.DateTimeKind
import com.rembrowser.rembrowse.model.DateTimeRequest
import com.rembrowser.rembrowse.model.DeclaredSiteIcon
import com.rembrowser.rembrowse.model.MediaCommand
import com.rembrowser.rembrowse.model.PageContextMenu
import com.rembrowser.rembrowse.model.PageMediaType
import com.rembrowser.rembrowse.model.PagePrompt
import com.rembrowser.rembrowse.model.PromptOption
import com.rembrowser.rembrowse.model.ReaderStyle
import com.rembrowser.rembrowse.model.SitePermissionEntry
import com.rembrowser.rembrowse.model.SitePermissionKind
import com.rembrowser.rembrowse.model.SiteIcons
import com.rembrowser.rembrowse.model.SiteOrigins
import com.rembrowser.rembrowse.model.SitePermissionState
import com.rembrowser.rembrowse.util.ErrorPages
import com.rembrowser.rembrowse.util.callLater
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.map
import com.rembrowser.rembrowse.util.PrivateAddress
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.ArrivedPageListener
import org.mozilla.geckoview.Autocomplete
import org.mozilla.geckoview.ContentBlocking
import org.mozilla.geckoview.ExperimentalGeckoViewApi
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoRuntimeSettings
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PromptDelegate
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.StorageController
import org.mozilla.geckoview.WebExtension
import org.mozilla.geckoview.WebRequestError
import org.mozilla.geckoview.WebResponse
import org.mozilla.geckoview.engineWindowName
import org.mozilla.geckoview.tellNoKeyboard
import java.util.UUID
import java.util.WeakHashMap
import java.net.URL
import java.util.concurrent.ConcurrentHashMap

private const val TAG = "GeckoBrowserEngine"

/** How long Gecko gets to open a session it asked us to create before we open it ourselves. */
private const val ADOPTION_TIMEOUT_MS = 2_000L
private const val ADOPTION_POLL_MS = 50L

/** How long the page that says why a load failed may take to come, after that load has ended. */
private const val ERROR_PAGE_WAIT_MS = 1_000L

/**
 * RemBrowse's page menu helper, shipped in the APK's assets: a content script that reports a
 * right click a page left to the browser on its background or text, where GeckoView itself
 * reports nothing, and a Ctrl+click or middle click on a link, which GeckoView ignores; and that
 * hands over a picture a page copies with `navigator.clipboard.write`, which GeckoView can't put
 * on Android's clipboard; and that reports the icons a page names for itself, which GeckoView
 * doesn't; and that says, as a touch starts, whether anything under it can scroll sideways, which
 * GeckoView doesn't always (see assets/extensions/page_menu/pageMenu.js). Its manifest version must
 * go up whenever the script changes: `ensureBuiltIn` keeps an installed copy of the same version.
 */
internal const val PAGE_MENU_EXTENSION_ID = "page-menu@rembrowse"
internal const val PAGE_MENU_EXTENSION_URI = "resource://android/assets/extensions/page_menu/"

/** The name the page menu helper sends its messages to. */
internal const val PAGE_MENU_NATIVE_APP = "rembrowse_page_menu"

/** A link the page menu helper asks to open in a new tab; see [GeckoBrowserEngine.linkOpenRequest]. */
internal data class LinkOpenRequest(val url: String, val inForeground: Boolean)

/**
 * Offers Back to a page with [processBackPressed] (GeckoSession's, which runs the page's
 * CloseWatchers: an open `<dialog>` or popover closes) and calls, on the main thread, [onHandled]
 * when the page took it, or [onUnhandled] when it had nothing to close or the engine failed.
 *
 * The engine answers "taken" as soon as it has passed Back on, before the page has closed
 * anything, and until the page has, it would answer "taken" again. So a taken Back is reported
 * only once [reachPage], a question answered by the page itself and so after it got Back, comes
 * back (or fails): a second Back then finds the page as it now is, and goes back.
 */
internal fun offerBackToPage(
    processBackPressed: () -> GeckoResult<Boolean>?,
    reachPage: () -> GeckoResult<*>?,
    onHandled: () -> Unit,
    onUnhandled: () -> Unit
) {
    val answer = try {
        processBackPressed()
    } catch (e: RuntimeException) {
        Log.w(TAG, "Back could not be offered to the page", e)
        null
    }
    if (answer == null) {
        onUnhandled()
        return
    }
    answer.accept(
        { handled ->
            if (handled == true) afterPageCaughtUp(reachPage, onHandled) else onUnhandled()
        },
        { error ->
            Log.w(TAG, "The page did not answer Back", error)
            onUnhandled()
        }
    )
}

private fun afterPageCaughtUp(reachPage: () -> GeckoResult<*>?, then: () -> Unit) {
    val reached = try {
        reachPage()
    } catch (e: RuntimeException) {
        null
    }
    if (reached == null) {
        then()
        return
    }
    reached.accept({ then() }, { then() })
}

/**
 * The address that the page with [permissions] was loaded from. Only the tracking exception among
 * them says it, which GeckoView gives an app for each web page, to turn on: a permission that is
 * stored names the site. RemBrowse turns no exception on, so none is stored.
 */
internal fun addressLoaded(permissions: List<GeckoSession.PermissionDelegate.ContentPermission>): String? =
    permissions.firstOrNull { it.permission == GeckoSession.PermissionDelegate.PERMISSION_TRACKING }?.uri

class GeckoSessionHandle(
    override val tabId: String,
    private val runtime: GeckoRuntime,
    val session: GeckoSession,
    private val mainHandler: Handler,
    internal val listener: SessionEventListener,
    private val onFocused: (GeckoSession) -> Unit,
    /** The view that shows the session now, if one does. */
    private val shownIn: () -> GeckoView?,
    /** Told of an https address the app itself asks for (see [HttpsUpgrades.askedFor]). */
    private val onAskedForHttps: (String) -> Unit = {}
) : BrowserSessionHandle {

    /** What this session's engine window was told and has reported (see [EngineWindow]). */
    internal val window = EngineWindow()

    /** The page the tab is on, as opposed to one it was only sent to. */
    internal val page = TabPage()

    /** Made with the handle, so before the session gets the delegate that asks it what arrived. */
    internal val arrivals = ArrivedPageListener(session)

    /** Which loads are links the user clicked. Only asked of a page whose links can leave it. */
    internal val links = PanelLinkClicks(after = mainHandler::callLater, clock = SystemClock::elapsedRealtime)

    /**
     * True for a session created on behalf of `window.open` / `target=_blank` / `tabs.create`.
     * GeckoView insists on opening those itself, so we must not open or load them first.
     */
    internal var awaitingGeckoOpen = false

    /**
     * What the engine calls the window it has for this session, once a page has started in it. It
     * has a name before that, but may not be there yet.
     */
    internal var startedWindow: String? = null
        get() = field?.takeIf { it == session.engineWindowName }
        private set

    /** A page started loading. Returns whether it is the first in its window. */
    internal fun startsWindow(): Boolean {
        if (startedWindow != null) return false
        startedWindow = session.engineWindowName
        return true
    }

    /** The title the engine said last, also that of an error page: see [pageTitle]. */
    internal var lastTitle: String? = null

    /** What the page shown calls itself, if anything; nothing when it only says that the page couldn't be loaded. */
    internal val pageTitle: String?
        get() = lastTitle?.takeIf { it.isNotBlank() && !page.isOnErrorPage }

    /** What the page plays, and the way to control it. */
    internal val media = GeckoTabMedia(isPrivate = session.settings.usePrivateMode) { listener.onMediaChanged(tabId, it) }

    /** Whether the page is meant to be active: what [setVisible] was last told. */
    internal var isVisible = false
        private set
    private var closed = false

    override fun loadUrl(url: String) {
        if (url.startsWith("https://", ignoreCase = true)) onAskedForHttps(url)
        runOnMain {
            if (page.isGone) {
                startAgain { goOnTo(url) }
            } else {
                page.sentTo(url)
                reportLoading(url)
                whenOpen {
                    leavingPage()
                    val flags = if (page.needsFreshLoad(url)) GeckoSession.LOAD_FLAGS_BYPASS_CACHE else GeckoSession.LOAD_FLAGS_NONE
                    session.load(GeckoSession.Loader().uri(url).flags(flags))
                }
            }
        }
    }

    override fun follow(link: ClickedLink) {
        runOnMain {
            when {
                closed -> link.leaveToPage()
                page.isGone -> startAgain(link) { goOnTo(link.url) }
                else -> {
                    page.sentTo(link.url)
                    reportLoading(link.url)
                    whenOpen {
                        leavingPage()
                        openHere(link)
                    }
                }
            }
        }
    }

    /**
     * The engine loads the page, as it does for any link. An address that the app loads itself counts
     * as typed by the user, which sites trust more.
     */
    private fun openHere(link: ClickedLink) {
        session.engineWindowName?.let(link::openIn)
    }

    override fun reload() {
        runOnMain {
            if (page.isGone) {
                startAgain { comeBack() }
            } else {
                reportLoading()
                whenOpen { session.reload() }
            }
        }
    }

    override val isOnErrorPage: Boolean
        get() = page.isOnErrorPage

    override fun isTitled(url: String): Boolean = page.isTitled(url)

    override var loadedFrom: String? = null
        internal set

    override fun stop() {
        runOnMain { if (session.isOpen) session.stop() }
    }

    override fun goBack() = go(-1) { session.goBack() }

    override fun goForward() = go(1) { session.goForward() }

    private fun go(by: Int, toPage: () -> Unit) {
        runOnMain {
            if (page.isGone) {
                startAgain { move(by) }
            } else if (session.isOpen) {
                val canGo = page.goes(by)
                reportDoubt()
                if (canGo) reportLoading()
                leavingPage()
                toPage()
            }
        }
    }

    override fun handleBack(onHandled: () -> Unit, onUnhandled: () -> Unit) {
        runOnMain {
            // The engine closes only what the page with the keyboard's focus has open, yet answers
            // "taken" for any page with something open: a page without focus is not asked, or its
            // dialog would keep Back for ever while staying open
            val pageHasFocus = session.textInput.view?.hasFocus() == true
            if (closed || !session.isOpen || !pageHasFocus) {
                onUnhandled()
            } else {
                offerBackToPage(session::processBackPressed, session::containsFormData, onHandled, onUnhandled)
            }
        }
    }

    override fun print() {
        runOnMain { if (session.isOpen) session.printPageContent() }
    }

    override fun setDesktopMode(enabled: Boolean) {
        runOnMain {
            session.settings.userAgentMode = if (enabled) {
                GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
            } else {
                GeckoSessionSettings.USER_AGENT_MODE_MOBILE
            }
            session.settings.viewportMode = if (enabled) {
                GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
            } else {
                GeckoSessionSettings.VIEWPORT_MODE_MOBILE
            }
            if (session.isOpen) session.reload()
        }
    }

    override fun setVisible(visible: Boolean) {
        runOnMain {
            isVisible = visible
            if (visible && page.isGone && !page.waitsForUser) {
                // The OS reclaimed this tab's process while it was in the background.
                startAgain { comeBack() }
            } else if (session.isOpen) {
                tellActivity()
            } else if (awaitingGeckoOpen) {
                // Seen or not: every window starts active (geckoview.js), also one that a page out of
                // sight has asked for
                whenOpen { tellActivity() }
            }
        }
    }

    /** The tab is still on [url], though the user sent it elsewhere. */
    internal fun reportStayed(url: String) {
        reportAddress(url, title = pageTitle, isSecure = page.isSecure)
    }

    /**
     * The tab is about to load [url], or its page again. The engine tells when that starts, but not
     * always. A blank page is there at once: a new tab would only flash as loading.
     */
    internal fun reportLoading(url: String? = null) {
        if (!page.reportsNextStart && url != BrowserTab.NEW_TAB_URL) {
            listener.onSessionUpdated(tabId, SessionNavigationUpdate(isLoading = true, progress = 10))
        }
    }

    /** The user's Back or Forward is taking the tab to [url]. */
    internal fun reportGoingTo(url: String) {
        reportAddress(url, title = null, isSecure = false)
    }

    /** Takes the lock away while another page may be on screen than the one the address is of. */
    internal fun reportDoubt() {
        if (page.isInDoubt) listener.onSessionUpdated(tabId, SessionNavigationUpdate(isSecure = false))
    }

    private fun reportAddress(url: String, title: String?, isSecure: Boolean) {
        listener.onSessionUpdated(
            tabId,
            SessionNavigationUpdate(
                url = url,
                title = if (url == BrowserTab.NEW_TAB_URL) "" else title,
                isSecure = isSecure,
                isAddressOnly = true
            )
        )
    }

    /** Loading ended with a failure. If no page comes that says so, the tab is still where it was. */
    internal fun awaitErrorPage() {
        val awaited = page.awaitedErrorPage ?: return
        mainHandler.postDelayed({ page.errorPageOverdue(awaited)?.let(::reportStayed) }, ERROR_PAGE_WAIT_MS)
    }

    /**
     * The tab may be about to leave its page. The engine can keep that page for Back, tells it
     * nothing of the on-screen keyboard once it returns, and would lay it out for a window too high
     * by the keyboard it was left with (a search sent with its Enter key). So it is left with none,
     * and hears of none until it stays or another page is there ([TabPage.isMovingOn]).
     *
     * What was typed for it and still waits for a text box isn't for the page that comes.
     */
    internal fun leavingPage() {
        (shownIn() as? PaneGeckoView)?.dropWaitingKeys()
        session.tellNoKeyboard()
    }

    /** A new page is there, and hears of the keyboard as it is before it is laid out. */
    internal fun atNewPage() {
        val view = shownIn() as? PaneGeckoView ?: return
        view.dropWaitingKeys()
        view.tellPageOfKeyboard()
    }

    /** Tells the engine whether the page is active, unless it has been told already. */
    internal fun tellActivity() {
        if (window.shouldTell(active = isVisible, inView = shownIn() != null)) session.setActive(isVisible)
    }

    /**
     * Opens the session's engine window. Everything that opens one goes through here.
     *
     * A session whose page's process died is opened again in the view that shows it. GeckoSession
     * gave that view's surface to its first window and kept nothing of it, so the view has to
     * take the session anew: without that the page loads, but is never drawn.
     */
    internal fun openWindow() {
        session.open(runtime)
        window.opened()
        shownIn()?.takeIf { it.session === session }?.let { view ->
            view.releaseSession()
            view.setSession(session)
        }
    }

    override fun exitFullScreen() {
        runOnMain { if (session.isOpen) session.exitFullScreen() }
    }

    private var keepsPlaying = false

    override fun setKeepsPlaying(keeps: Boolean) {
        runOnMain {
            keepsPlaying = keeps
            showWhetherSpared()
        }
    }

    /** Whether its developer tools are open. They would close with the page's process. */
    internal var isInspected = false
        set(value) {
            field = value
            showWhetherSpared()
        }

    private var isSpared = false

    /** Asks Android to end another process first when memory runs short. */
    private fun showWhetherSpared() {
        val spared = keepsPlaying || isInspected
        if (isSpared == spared) return
        isSpared = spared
        val priority = if (spared) GeckoSession.PRIORITY_HIGH else GeckoSession.PRIORITY_DEFAULT
        if (session.isOpen) session.setPriorityHint(priority)
    }

    override fun performMedia(command: MediaCommand) {
        runOnMain { if (session.isOpen) media.perform(command) }
    }

    // Whether every match is highlighted yet; set once, on the first search
    private var findHighlightsAll = false

    override fun findInPage(query: String, backwards: Boolean, matchCase: Boolean, onResult: (FindResult) -> Unit) {
        runOnMain {
            if (!session.isOpen) return@runOnMain
            val finder = session.finder
            if (!findHighlightsAll) {
                finder.displayFlags = GeckoSession.FINDER_DISPLAY_HIGHLIGHT_ALL
                findHighlightsAll = true
            }
            var flags = if (backwards) GeckoSession.FINDER_FIND_BACKWARDS else GeckoSession.FINDER_FIND_FORWARD
            if (matchCase) flags = flags or GeckoSession.FINDER_FIND_MATCH_CASE
            finder.find(query, flags).accept(
                { result ->
                    if (result != null) {
                        onResult(FindResult(result.searchString, result.found, result.current, result.total))
                    }
                },
                { error ->
                    Log.w(TAG, "Find in page failed", error)
                    onResult(FindResult(query, found = false, current = 0, total = 0))
                }
            )
        }
    }

    override fun clearFindInPage() {
        runOnMain { if (session.isOpen) session.finder.clear() }
    }

    override fun setFocusedForExtensions(focused: Boolean) {
        runOnMain {
            runCatching {
                runtime.webExtensionController.setTabActive(session, focused)
            }
            if (focused) onFocused(session)
        }
    }

    override fun close() {
        runOnMain {
            closed = true
            awaitingGeckoOpen = false
            if (session.isOpen) {
                session.close()
            }
        }
    }

    /**
     * Called when the content process behind this session crashed or was killed by the OS. Which
     * of the two is not known: without Mozilla's crash reporter, which RemBrowse does not use,
     * GeckoView reports a crash as a kill. So a page that dies again soon counts as a crash loop.
     */
    internal fun onContentProcessGone() {
        if (closed) return
        // It had a process, so if Gecko was to open it, it has
        awaitingGeckoOpen = false
        page.processEnded(onScreen = isVisible)
        if (isVisible && !page.waitsForUser) {
            startAgain { comeBack() }
        } else {
            // Background tabs come back when shown again; a crash loop waits for the user.
            listener.onSessionUpdated(
                tabId,
                SessionNavigationUpdate(isLoading = false, progress = 100, crashed = page.waitsForUser)
            )
        }
    }

    /** Opens an adopted session ourselves if Gecko never did, so the tab is not left blank. */
    internal fun openIfGeckoNeverDid() {
        if (closed || !awaitingGeckoOpen) return
        awaitingGeckoOpen = false
        if (!session.isOpen) {
            Log.w(TAG, "Gecko did not open the adopted session for tab $tabId; opening it directly")
            openWindow()
            tellActivity()
            page.target?.takeIf { it.isNotBlank() }?.let { session.loadUri(it) }
        }
    }

    /** Opens a new window for a tab whose page is gone, to go on from where [from] says, by a [link] if one leads there. */
    private fun startAgain(link: ClickedLink? = null, from: TabPage.() -> TabPage.Start?) {
        if (closed) return
        val start = page.from() ?: return
        if (!session.isOpen) openWindow()
        tellActivity()
        start.state?.let { session.restoreState(it) }
        when {
            link == null -> start.address?.let { session.loadUri(it) }
            // It leads to the page that is gone, which comes back
            start.address == null -> link.taken()
            // The engine knows of the new window before it deals with what was just sent there. Given
            // its name now, it would load the page and then put the history back over it. So it is
            // asked something first, which it answers in turn.
            else -> session.isPdfJs().accept({ openHere(link) }, { openHere(link) })
        }
        listener.onSessionUpdated(tabId, SessionNavigationUpdate(crashed = false))
    }

    /** Runs [block] once the session is open, opening it ourselves unless Gecko is about to. */
    private fun whenOpen(block: () -> Unit) {
        if (closed) return
        if (session.isOpen) {
            awaitingGeckoOpen = false
            block()
            return
        }
        if (awaitingGeckoOpen) {
            mainHandler.postDelayed({ whenOpen(block) }, ADOPTION_POLL_MS)
            return
        }
        openWindow()
        block()
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }
}

class GeckoBrowserEngine(
    context: Context,
    providedRuntime: GeckoRuntime? = null,
    /** Where camera and microphone decisions are kept; Gecko keeps the other kinds itself. */
    sitePermissionStore: SitePermissionStore = SharedPrefsSitePermissionStore(context),
    /** Asks Android for the app's camera, microphone and location permissions; null asks for none. */
    androidPermissions: AndroidPermissionRequester? = null,
    /** Puts pictures that pages copy themselves on the clipboard; null refuses them. */
    private val pageImageClipboard: PageImageClipboard? = null,
    /** The process's one (see the class); null makes one, for the tests. */
    providedPageZoom: GeckoPageZoom? = null,
    /** Likewise. */
    providedLinksBeside: GeckoLinksBeside? = null
) : BrowserEngine, OwnVideo {

    private val mainHandler = Handler(Looper.getMainLooper())

    val runtime: GeckoRuntime = providedRuntime ?: createRuntime(context.applicationContext)

    private val appContext: Context = context.applicationContext

    // Copies of files picked for upload buttons; last run's copies are no longer needed
    private val uploads = UploadCache(appContext).also { it.clearPrevious() }

    /** Told which session has browser focus so per-tab extension badges can follow it. */
    var onFocusedSessionChanged: ((GeckoSession) -> Unit)? = null

    /** Told when a tab's session has closed. */
    var onSessionClosed: ((GeckoSession) -> Unit)? = null

    private val sessions = ConcurrentHashMap<String, GeckoSessionHandle>()

    /** The tabs and local servers sent on to http without asking (see onLoadError). */
    private val openedWithoutHttps = ConcurrentHashMap.newKeySet<String>()

    private val upgrades = HttpsUpgrades(appContext.getSharedPreferences("https_upgrades", Context.MODE_PRIVATE))

    @Volatile
    private var httpsOnly = false
    private val sessionOwners = WeakHashMap<GeckoSession, GeckoView>()

    private val privateDataSweep = PrivateDataSweep(
        after = mainHandler::callLater,
        isPrivateSessionOpen = {
            sessions.values.any { it.session.settings.usePrivateMode } || devTools.isPrivateWindowOpen
        },
        openBlank = { onOpen ->
            val settings = GeckoSessionSettings.Builder().usePrivateMode(true).build()
            GeckoSession(settings).run {
                progressDelegate = object : GeckoSession.ProgressDelegate {
                    // Of the blank page the engine reports for every new window
                    override fun onPageStop(session: GeckoSession, success: Boolean) = onOpen()
                }
                open(runtime)
                ::close
            }
        }
    )

    /** Shows a page's video by itself, for picture-in-picture. */
    val videoWindow = GeckoVideoWindow(GeckoVideoSessions(runtime))

    override val ownVideoTab: Flow<String?> = videoWindow.player.map { it?.tabId }

    override fun closeOwnVideo() = videoWindow.close()

    override val devTools: GeckoDevTools = GeckoDevTools(
        windows = GeckoDevToolsWindows(runtime) { tabId, listener ->
            GeckoPagePrompts(tabId, listener, appContext, uploads, TabPage(), loginForms, onStayed = {}, onNotSentAgain = {})
        },
        after = mainHandler::callLater,
        pageOf = { tabId ->
            sessions[tabId]
                // Its process has ended, and it would come back only once the tab is seen
                ?.also { if (it.page.isGone) it.reload() }
                ?.takeIf { it.session.isOpen }
                ?.let { GeckoDevTools.InspectedPage(it.session, it.listener) }
        },
        isFromTheWeb = { tabId -> sessions[tabId]?.page?.isFromTheWeb == true },
        onInspected = { tabId, isInspected -> sessions[tabId]?.isInspected = isInspected },
        onPicksInPage = { showLinksBeside() },
        onPrivateWindowClosed = { privateDataSweep.sessionClosed() }
    )

    private var currentListener: SessionEventListener? = null

    // Main-thread only: set while a page/extension is waiting for us to hand it a brand new session.
    private var adoptionArmed = false
    private var adoptedSession: GeckoSession? = null

    /** The page menu helper once it is installed (main thread only); null until then, or if it failed. */
    private var pageMenuHelper: WebExtension? = null

    private val pageZoom = providedPageZoom ?: GeckoPageZoom(runtime)

    private val linksBeside = providedLinksBeside ?: GeckoLinksBeside(runtime)

    /** The tabs whose links open beside them, of those on screen (main thread only). */
    private var tabsWithLinksBeside = emptySet<String>()

    private val readerView = GeckoReaderView()

    /** Tells context menus apart, so the same menu asked for twice opens twice. */
    private var contextMenuSerial = 0L

    // Without a permission delegate Gecko refuses camera, microphone, location and notifications
    // to every site ("No listener for GeckoView:ContentPermission")
    private val sitePermissions = GeckoSitePermissions(appContext, sitePermissionStore, androidPermissions)

    private val loginForms = GeckoPagePasswords()

    /** Sign-in forms on the pages in these sessions. */
    val pagePasswords: PagePasswords get() = loginForms

    init {
        loginForms.connect(runtime)
        GeckoPagePrinter.clearLeftoverPrintFiles(appContext)
        installPageMenuHelper()
        pageZoom.install(onReady = { sessions.values.forEach(::listenForZoom) })
        readerView.install(runtime, onReady = { sessions.values.forEach(::listenForArticles) })
        sitePermissions.start()
    }

    override fun createSession(
        tabId: String,
        initialUrl: String,
        desktopMode: Boolean,
        listener: SessionEventListener,
        isPrivate: Boolean
    ): BrowserSessionHandle {
        sessions[tabId]?.let { return it }
        currentListener = listener

        val adopt = adoptionArmed && Looper.myLooper() == Looper.getMainLooper()
        if (adopt) adoptionArmed = false

        val settings = GeckoSessionSettings.Builder()
            // Private sessions share what they store, and Gecko drops it when the last one closes
            // (see PrivateDataSweep)
            .usePrivateMode(isPrivate)
            .useTrackingProtection(true)
            .userAgentMode(
                if (desktopMode) {
                    GeckoSessionSettings.USER_AGENT_MODE_DESKTOP
                } else {
                    GeckoSessionSettings.USER_AGENT_MODE_MOBILE
                }
            )
            .viewportMode(
                if (desktopMode) {
                    GeckoSessionSettings.VIEWPORT_MODE_DESKTOP
                } else {
                    GeckoSessionSettings.VIEWPORT_MODE_MOBILE
                }
            )
            .suspendMediaWhenInactive(false)
            .build()

        val geckoSession = GeckoSession(settings)
        val handle = GeckoSessionHandle(
            onAskedForHttps = { upgrades.askedFor(tabId, it) },
            tabId = tabId,
            runtime = runtime,
            session = geckoSession,
            mainHandler = mainHandler,
            listener = listener,
            onFocused = { focused -> onFocusedSessionChanged?.invoke(focused) },
            shownIn = { sessionOwners[geckoSession] }
        )
        handle.page.opensOn(initialUrl, byPage = adopt)
        installDelegates(geckoSession, handle, listener)
        listenForPageMenus(handle)
        listenForZoom(handle)
        listenForArticles(handle)
        listenForLinks(handle)
        sessions[tabId] = handle
        pageTranslator.watch(tabId, geckoSession)
        onGeckoSessionCreated?.invoke(geckoSession)

        if (adopt) {
            // Gecko opens this session and loads the page itself once we return it.
            handle.awaitingGeckoOpen = true
            adoptedSession = geckoSession
            mainHandler.postDelayed({ handle.openIfGeckoNeverDid() }, ADOPTION_TIMEOUT_MS)
        } else {
            runOnMain {
                if (!geckoSession.isOpen) handle.openWindow()
                if (initialUrl.isNotBlank()) {
                    geckoSession.loadUri(initialUrl)
                }
            }
        }

        return handle
    }

    /**
     * Asks the browser to open a tab for [url] and returns that tab's *unopened* session, which
     * is what GeckoView expects back from `onNewSession` and `tabs.create`. Returns null when no
     * tab was created. Must be called on the main thread.
     */
    fun adoptNewTab(url: String, openerTabId: String?, isPrivate: Boolean = false): GeckoSession? {
        val listener = currentListener ?: return null
        adoptionArmed = true
        adoptedSession = null
        try {
            listener.onNewTabRequested(url, openerTabId, isPrivate)
        } finally {
            adoptionArmed = false
        }
        val adopted = adoptedSession
        adoptedSession = null
        return adopted
    }

    @androidx.annotation.OptIn(ExperimentalGeckoViewApi::class)
    private fun installDelegates(
        geckoSession: GeckoSession,
        handle: GeckoSessionHandle,
        listener: SessionEventListener
    ) {
        val tabId = handle.tabId
        val prompts = GeckoPagePrompts(
            tabId = tabId,
            listener = listener,
            context = appContext,
            uploads = uploads,
            page = handle.page,
            loginForms = loginForms,
            onStayed = {
                handle.page.stayed()?.let(handle::reportStayed)
                pageTranslator.onStayed(tabId)
            },
            onNotSentAgain = { pageTranslator.onStayed(tabId) }
        )

        geckoSession.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLocationChange(
                session: GeckoSession,
                url: String?,
                perms: MutableList<GeckoSession.PermissionDelegate.ContentPermission>,
                hasUserGesture: Boolean
            ) {
                if (!url.isNullOrBlank() && !handle.window.isOwnBlankPage(url, handle.page.target)) {
                    val isOther = handle.page.arrived(url, handle.arrivals.last)
                    if (isOther) handle.lastTitle = null
                    handle.window.pageChanged()
                    listener.onSessionUpdated(
                        tabId,
                        SessionNavigationUpdate(
                            url = url,
                            title = "".takeIf { isOther },
                            isLoading = handle.page.isLoadingOnArrival,
                            isSecure = handle.page.isSecure
                        )
                    )
                }
                handle.loadedFrom = addressLoaded(perms)
                sitePermissions.onLocationChange(handle, url, perms)
                pageTranslator.onLocationChange(tabId, url)
                loginForms.onLocationChange(tabId, url)
            }

            override fun onCanGoBack(session: GeckoSession, canGoBack: Boolean) {
                handle.page.canGoBack = canGoBack
                listener.onSessionUpdated(tabId, SessionNavigationUpdate(canGoBack = canGoBack))
            }

            override fun onCanGoForward(session: GeckoSession, canGoForward: Boolean) {
                handle.page.canGoForward = canGoForward
                listener.onSessionUpdated(tabId, SessionNavigationUpdate(canGoForward = canGoForward))
            }

            // Asked before every load but those through the history, the app's own included. What
            // counts is that one is about to begin: after an error page it had kept, the engine
            // reports no start of it. Turned down are only the engine's own files, the developer
            // tools among them: they have the system's rights and are no pages to visit. And a link
            // that leads out of a web panel, which opens in a tab (see PanelLinkClicks).
            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest
            ): GeckoResult<AllowOrDeny>? {
                if (GeckoDevTools.isEngineAddress(request.uri)) {
                    handle.page.stayed()?.let(handle::reportStayed)
                    return GeckoResult.deny()
                }
                if (request.target != GeckoSession.NavigationDelegate.TARGET_WINDOW_CURRENT) return null
                // Neither the app nor a server sending the page on is a click
                val mayBeALink = !request.isDirectNavigation && !request.isRedirect && pageMenuHelper != null
                if (mayBeALink && listener.leavesByLink(tabId, request.uri)) return askWhetherClicked(handle, request)
                begin(handle, request.uri)
                return null
            }

            override fun onNewSession(
                session: GeckoSession,
                uri: String
            ): GeckoResult<GeckoSession> {
                // Returning the new tab's own session (instead of null plus a separate load)
                // keeps window.opener, POST data and popup-based sign-in flows working.
                // Private if this session is, whatever became of its tab
                return GeckoResult.fromValue(adoptNewTab(uri, tabId, session.settings.usePrivateMode))
            }

            override fun onLoadError(
                session: GeckoSession,
                uri: String?,
                error: WebRequestError
            ): GeckoResult<String>? {
                val failed = uri.orEmpty()
                handle.page.failed()
                // An upgraded address asked for again fails like any other: see HttpsUpgrades
                if (error.code == WebRequestError.ERROR_HTTPS_ONLY ||
                    httpsOnly && HttpsUpgrades.couldBeForWantOfHttps(error.code) && upgrades.wasUpgraded(tabId, failed)
                ) {
                    upgrades.upgraded(tabId, failed, isPrivate = session.settings.usePrivateMode)
                    // Once per tab and server, so that a page which fails again is shown, not looped
                    val host = runCatching { URL(failed).host }.getOrDefault("")
                    val openAtOnce = PrivateAddress.isPrivate(host) && openedWithoutHttps.add("$tabId $host")
                    return GeckoResult.fromValue(ErrorPages.buildHttpsOnlyDataUrl(failed, openAtOnce))
                }
                val (title, message) = describeLoadError(error)
                return GeckoResult.fromValue(ErrorPages.buildDataUrl(failedUrl = failed, title = title, message = message))
            }
        }

        // A call must not be paused with the window minimised or the tab in the background
        geckoSession.mediaDelegate = object : GeckoSession.MediaDelegate {
            override fun onRecordingStatusChanged(
                session: GeckoSession,
                devices: Array<GeckoSession.MediaDelegate.RecordingDevice>
            ) {
                val capturing = devices
                    .filter { it.status == GeckoSession.MediaDelegate.RecordingDevice.Status.RECORDING }
                    .mapNotNull {
                        when (it.type) {
                            GeckoSession.MediaDelegate.RecordingDevice.Type.CAMERA -> SitePermissionKind.CAMERA
                            GeckoSession.MediaDelegate.RecordingDevice.Type.MICROPHONE -> SitePermissionKind.MICROPHONE
                            else -> null
                        }
                    }
                    .toSet()
                listener.onRecordingChanged(tabId, capturing.isNotEmpty())
                listener.onCaptureDevicesChanged(tabId, capturing, sitePermissions.pageOriginOf(tabId))
            }
        }

        geckoSession.mediaSessionDelegate = handle.media
        geckoSession.setPictureInPictureDelegate(videoWindow.delegateFor(tabId))

        geckoSession.contentDelegate = object : GeckoSession.ContentDelegate {
            private var isFullScreen = false

            override fun onTitleChange(session: GeckoSession, title: String?) {
                handle.lastTitle = title
                if (handle.pageTitle != null && handle.page.isAtAddress) {
                    listener.onSessionUpdated(tabId, SessionNavigationUpdate(title = title))
                }
            }

            // A response Gecko cannot show: a file to save. The body's network channel stays
            // suspended until the first read, so it can wait for the user's answer.
            override fun onExternalResponse(session: GeckoSession, response: WebResponse) {
                handle.page.gotFile()
                val body = response.body ?: return
                listener.onDownloadRequested(
                    downloadRequestFrom(
                        tabId = tabId,
                        url = response.uri,
                        headers = response.headers,
                        skipConfirmation = response.skipConfirmation,
                        body = body,
                        isPrivate = session.settings.usePrivateMode,
                        extensionForMime = { MimeTypeMap.getSingleton().getExtensionFromMimeType(it) }
                    )
                )
            }

            // Without this the page only fills its own view: the browser has to give it the
            // whole window.
            override fun onFullScreen(session: GeckoSession, fullScreen: Boolean) {
                isFullScreen = fullScreen
                handle.media.onPageFullscreen(fullScreen)
                listener.onFullScreenChanged(tabId, fullScreen)
            }

            // A right click (or a touchscreen long press) on a link, picture or media that the
            // page left to the browser. GeckoView cancels the page's event and shows nothing of
            // its own: without this, right clicking a link did nothing at all.
            override fun onContextMenu(
                session: GeckoSession,
                screenX: Int,
                screenY: Int,
                element: GeckoSession.ContentDelegate.ContextElement
            ) {
                val mediaType = when (element.type) {
                    GeckoSession.ContentDelegate.ContextElement.TYPE_IMAGE -> PageMediaType.IMAGE
                    GeckoSession.ContentDelegate.ContextElement.TYPE_VIDEO -> PageMediaType.VIDEO
                    GeckoSession.ContentDelegate.ContextElement.TYPE_AUDIO -> PageMediaType.AUDIO
                    else -> PageMediaType.NONE
                }
                listener.onContextMenuRequested(
                    contextMenuAtPointer(session, tabId).copy(
                        linkUrl = element.linkUri?.takeIf { it.isNotBlank() },
                        linkText = element.linkText?.trim()?.takeIf { it.isNotEmpty() },
                        mediaUrl = element.srcUri?.takeIf { it.isNotBlank() && mediaType != PageMediaType.NONE },
                        mediaType = mediaType
                    )
                )
            }

            // window.close(): GeckoView leaves closing to the browser. Without this a sign-in
            // popup (Sign in with Google, say) stayed open as a tab after it was done.
            override fun onCloseRequest(session: GeckoSession) {
                listener.onCloseRequested(tabId)
            }

            override fun onCrash(session: GeckoSession) {
                Log.w(TAG, "Content process crashed for tab $tabId")
                onPageGone()
            }

            override fun onKill(session: GeckoSession) {
                Log.w(TAG, "Content process was killed for tab $tabId")
                onPageGone()
            }

            // A dead content process captures nothing and fills no window, and can't report
            // either itself. Without this the tab still counted as capturing on its old site, and
            // blocking that site's camera later reloaded it wherever it had gone since; and the
            // page came back over the whole window, with the panes beside it hidden and paused.
            private fun onPageGone() {
                sitePermissions.onPageGone(handle)
                pageTranslator.onPageGone(tabId)
                loginForms.onPageGone(tabId)
                handle.media.onPageGone()
                videoWindow.onSourceClosed(geckoSession)
                devTools.onPageGone(tabId)
                listener.onRecordingChanged(tabId, false)
                listener.onCaptureDevicesChanged(tabId, emptySet(), null)
                if (isFullScreen) {
                    isFullScreen = false
                    listener.onFullScreenChanged(tabId, false)
                }
                prompts.onPageGone()
                handle.onContentProcessGone()
            }
        }

        geckoSession.progressDelegate = object : GeckoSession.ProgressDelegate {
            override fun onPageStart(session: GeckoSession, url: String) {
                handle.leavingPage()
                if (handle.startsWindow()) showLinksBeside()
                sitePermissions.onPageStart(handle, url)
                pageTranslator.onPageStart(tabId, url)
                // Without an address for the blank page a new window starts on: the tab isn't going there
                val address = url.takeUnless { handle.window.isOwnBlankPage(it, handle.page.target) }
                val isUsersMove = address != null && handle.page.started(address)
                listener.onSessionUpdated(
                    tabId,
                    SessionNavigationUpdate(
                        url = address,
                        // A blank page is there at once: a new tab would only flash as loading
                        isLoading = true.takeUnless { address == null || address == BrowserTab.NEW_TAB_URL },
                        progress = 10,
                        crashed = false,
                        isPageStart = true
                    )
                )
                if (isUsersMove) handle.reportGoingTo(url) else handle.reportDoubt()
            }

            override fun onProgressChange(session: GeckoSession, progress: Int) {
                if (!handle.page.isProgress(progress)) return
                listener.onSessionUpdated(
                    tabId,
                    SessionNavigationUpdate(progress = progress, isLoading = progress < 100)
                )
            }

            override fun onPageStop(session: GeckoSession, success: Boolean) {
                handle.window.pageStopped()
                // Whether it was a success says nothing of a page: that a file came is one, too
                handle.page.stopped()?.let(handle::reportStayed)
                handle.awaitErrorPage()
                listener.onSessionUpdated(
                    tabId,
                    SessionNavigationUpdate(
                        isLoading = false,
                        progress = 100,
                        // Given back when the page that started was not on screen after all
                        isSecure = handle.page.isSecure.takeIf { handle.page.isAtAddress }
                    )
                )
            }

            override fun onSecurityChange(
                session: GeckoSession,
                securityInfo: GeckoSession.ProgressDelegate.SecurityInformation
            ) {
                handle.page.secured(securityInfo.isSecure && !securityInfo.isException)
                // Said of every new page, and of none that only moved within itself
                handle.atNewPage()
                if (securityInfo.isSecure) upgrades.loadedSecurely(tabId, securityInfo.origin.orEmpty())
                if (!handle.page.isAtAddress) return
                listener.onSessionUpdated(tabId, SessionNavigationUpdate(isSecure = handle.page.isSecure))
            }

            override fun onSessionStateChange(
                session: GeckoSession,
                sessionState: GeckoSession.SessionState
            ) {
                // Kept so history and scroll position survive a content process crash or kill.
                handle.page.collected(sessionState)
            }
        }

        geckoSession.promptDelegate = prompts
        geckoSession.permissionDelegate = sitePermissions.delegateFor(handle)

        // Set before a view takes the session, so GeckoView keeps it instead of its own
        geckoSession.printDelegate = GeckoPagePrinter(
            appContext = appContext,
            session = geckoSession,
            // Only a page on screen prints: a page in a background tab cannot open the print screen
            isOnScreen = { sessionOwners[geckoSession]?.session === geckoSession && handle.isVisible },
            pageTitle = { handle.pageTitle ?: handle.page.address?.let { Uri.parse(it).host } },
            onReady = { file, name, byPage -> listener.onPrintReady(tabId, file.path, name, byPage) }
        )
    }

    /** A menu for [tabId], opening where the pointer last was on the view showing [session]. */
    private fun contextMenuAtPointer(session: GeckoSession, tabId: String): PageContextMenu {
        val pointer = (sessionOwners[session] as? PaneGeckoView)?.lastPointerPosition
        return PageContextMenu(tabId = tabId, x = pointer?.x, y = pointer?.y, serial = ++contextMenuSerial)
    }

    /**
     * Installs (or updates, after an app update) the page menu helper, then listens to it in
     * every page. Without it links and pictures still get their menu; the page's own does not.
     *
     * Lint cannot tell that the result arrives on the main thread: a GeckoResult calls back on
     * the thread that created it, and the engine is created on the main thread.
     */
    @SuppressLint("WrongThread")
    private fun installPageMenuHelper() {
        runCatching {
            runtime.webExtensionController.ensureBuiltIn(PAGE_MENU_EXTENSION_URI, PAGE_MENU_EXTENSION_ID).accept(
                { helper ->
                    if (helper != null) {
                        pageMenuHelper = helper
                        sessions.values.forEach(::listenForPageMenus)
                    }
                },
                { error -> Log.w(TAG, "Page menu helper could not be installed", error) }
            )
        }.onFailure { Log.w(TAG, "Page menu helper could not be installed", it) }
    }

    /** The load of [url] is about to begin in [handle]'s page. */
    private fun begin(handle: GeckoSessionHandle, url: String) {
        handle.links.forget()
        handle.page.begins(url)
        handle.reportLoading(url)
    }

    /** Lets a load that would leave [handle]'s page go on, unless it is a link the user clicked: that opens in a tab. */
    private fun askWhetherClicked(
        handle: GeckoSessionHandle,
        request: GeckoSession.NavigationDelegate.LoadRequest
    ): GeckoResult<AllowOrDeny> {
        val answer = GeckoResult<AllowOrDeny>()
        handle.links.ask(request.uri, request.hasUserGesture) { load ->
            if (load == PanelLinkClicks.Load.OWN) {
                begin(handle, request.uri)
                answer.complete(AllowOrDeny.ALLOW)
            } else {
                handle.page.stayed()?.let(handle::reportStayed)
                answer.complete(AllowOrDeny.DENY)
                if (load == PanelLinkClicks.Load.LINK) handle.listener.onOpenLinkRequested(handle.tabId, request.uri, inForeground = true)
            }
        }
        return answer
    }

    /** Hears the page menu helper's content script in [handle]'s page, once the helper is there. */
    private fun listenForPageMenus(handle: GeckoSessionHandle) {
        val helper = pageMenuHelper ?: return
        runOnMain {
            runCatching {
                handle.session.webExtensionController.setMessageDelegate(
                    helper,
                    object : WebExtension.MessageDelegate {
                        override fun onMessage(
                            nativeApp: String,
                            message: Any,
                            sender: WebExtension.MessageSender
                        ): GeckoResult<Any>? {
                            if (isPageMenuMessage(message)) {
                                handle.listener.onContextMenuRequested(contextMenuAtPointer(handle.session, handle.tabId))
                            }
                            linkOpenRequest(message)?.let {
                                handle.listener.onOpenLinkRequested(handle.tabId, it.url, it.inForeground)
                            }
                            clickedLink(message)?.let(handle.links::clicked)
                            // The page's address as the engine knows it, never as the page says
                            declaredSiteIcons(message, sender.url, sender.isTopLevel)?.takeIf { it.isNotEmpty() }?.let {
                                handle.listener.onSiteIconsDeclared(handle.tabId, sender.url, it)
                            }
                            // Only the top page's: a frame's places are its own, not the view's
                            pageSides(message)?.takeIf { sender.isTopLevel }?.let {
                                (sessionOwners[handle.session] as? PaneGeckoView)?.onPageSides(it)
                            }
                            if (isPageImageCopy(message)) {
                                // The page's promise settles with the answer: true once it is copied.
                                // The picture is decoded and checked off this (the main) thread.
                                val data = pageImageCopyData(message)
                                val clipboard = pageImageClipboard
                                if (data == null || clipboard == null) return GeckoResult.fromValue<Any>(false)
                                val reply = GeckoResult<Any>()
                                clipboard.copyPageImage(data) { copied -> reply.complete(copied) }
                                return reply
                            }
                            return null
                        }
                    },
                    PAGE_MENU_NATIVE_APP
                )
            }.onFailure { Log.w(TAG, "Could not listen for page menus in tab ${handle.tabId}", it) }
        }
    }

    private fun listenForZoom(handle: GeckoSessionHandle) = runOnMain {
        pageZoom.listenTo(handle.session) { change -> handle.listener.onZoomRequested(handle.tabId, change) }
    }

    override fun setPageZoom(standard: Int, sites: Map<String, Int>, privateSites: Map<String, Int>) =
        runOnMain { pageZoom.setLevels(standard, sites, privateSites) }

    private fun listenForLinks(handle: GeckoSessionHandle) = runOnMain {
        linksBeside.listenTo(handle.session) { link -> handle.listener.onLinkClicked(handle.tabId, link) }
    }

    override fun setLinksBeside(tabIds: Set<String>) = runOnMain {
        tabsWithLinksBeside = tabIds
        showLinksBeside()
    }

    /**
     * Has the engine hand over the links clicked in those tabs. Not while something is being picked
     * in the page for its developer tools: they would hear of the click only after that, or never.
     */
    private fun showLinksBeside() {
        val tabs = tabsWithLinksBeside.filterNot { devTools.open.value[it]?.picksInPage == true }
        linksBeside.setWindows(tabs.mapNotNullTo(mutableSetOf()) { sessions[it]?.startedWindow }, owner = this)
    }

    private fun listenForArticles(handle: GeckoSessionHandle) = runOnMain {
        readerView.listenTo(handle.session, handle.tabId, handle.listener)
    }

    override fun openReader(tabId: String, style: ReaderStyle) = runOnMain { readerView.open(tabId, style) }

    override fun closeReader(tabId: String) = runOnMain { readerView.close(tabId) }

    override fun setReaderStyle(style: ReaderStyle) = runOnMain { readerView.setStyle(style) }

    override fun getSession(tabId: String): BrowserSessionHandle? = sessions[tabId]

    /** Told about each tab's session as it is created, after its own delegates (see ExtensionTabControl). */
    var onGeckoSessionCreated: ((GeckoSession) -> Unit)? = null

    /** Translates the pages in these sessions. */
    val pageTranslator = GeckoPageTranslator()

    /** Every tab's session. */
    fun geckoSessions(): List<GeckoSession> = sessions.values.map { it.session }

    /** Whether [tabId] may be about to leave the page on screen: see [TabPage.isMovingOn]. */
    fun isMovingOn(tabId: String): Boolean = sessions[tabId]?.page?.isMovingOn == true

    /** The tab whose page [session] shows, or null when it is not one of the browser's tabs (an extension's popup). */
    fun tabIdOf(session: GeckoSession): String? = sessions.entries.firstOrNull { it.value.session === session }?.key

    fun attachSessionToView(tabId: String, geckoView: GeckoView) {
        val handle = sessions[tabId] ?: return
        val targetSession = handle.session
        runOnMain {
            if (geckoView.session === targetSession) return@runOnMain

            // Detach targetSession from any previous GeckoView first to avoid attachment conflicts
            val previousOwner = sessionOwners[targetSession]
            if (previousOwner != null && previousOwner !== geckoView && previousOwner.session === targetSession) {
                previousOwner.releaseSession()
            }

            // Release whatever session this GeckoView was holding
            val currentSessionOnView = geckoView.session
            if (currentSessionOnView != null && currentSessionOnView !== targetSession) {
                geckoView.releaseSession()
                if (sessionOwners[currentSessionOnView] === geckoView) {
                    forgetView(currentSessionOnView)
                }
            }

            // A session Gecko is about to open (new window) must be left closed until it does,
            // and one whose page is gone until the page comes back: it is opened with it.
            val canOpen = !handle.awaitingGeckoOpen && !handle.page.isGone
            if (!targetSession.isOpen && canOpen) {
                handle.openWindow()
            }

            geckoView.setSession(targetSession)
            sessionOwners[targetSession] = geckoView
            // A newly shown tab paints at once; a pane nobody can see (under a fullscreen page,
            // or while the window is away) stays paused
            if (targetSession.isOpen) {
                handle.tellActivity()
            }
        }
    }

    /** No view shows [session] any more. */
    private fun forgetView(session: GeckoSession) {
        sessionOwners.remove(session)
        sessions.values.firstOrNull { it.session === session }?.window?.leftView()
    }

    fun detachView(geckoView: GeckoView) {
        runOnMain {
            val current = geckoView.session
            if (current != null) {
                geckoView.releaseSession()
                if (sessionOwners[current] === geckoView) {
                    forgetView(current)
                }
            }
        }
    }

    /** Shows the video playing in [tabId]'s page in [videoWindow]; [onNothing] when none is. */
    override fun showVideoOnItsOwn(tabId: String, onNothing: () -> Unit) {
        val session = sessions[tabId]?.session?.takeIf { it.isOpen } ?: return onNothing()
        videoWindow.request(tabId, session, onNothing)
    }

    override fun closeSession(tabId: String) {
        upgrades.forgetTab(tabId)
        releaseSession(tabId)
    }

    /** Ends the tab's session but not the tab, which may be restored later. */
    private fun releaseSession(tabId: String) {
        val handle = sessions.remove(tabId) ?: return
        runOnMain {
            videoWindow.onSourceClosed(handle.session)
            devTools.onPageGone(tabId)
            val owner = sessionOwners.remove(handle.session)
            if (owner != null && owner.session === handle.session) {
                owner.releaseSession()
            }
            sitePermissions.onSessionClosed(handle)
            pageTranslator.forget(tabId)
            loginForms.forget(tabId)
            readerView.forget(tabId, handle.listener)
            handle.close()
            onSessionClosed?.invoke(handle.session)
            if (handle.session.settings.usePrivateMode) privateDataSweep.sessionClosed()
        }
    }

    override fun closeAll() {
        val allIds = sessions.keys.toList()
        allIds.forEach { releaseSession(it) }
        setLinksBeside(emptySet())
        runOnMain { loginForms.disconnect(runtime) }
        // The process may live on without a window
        deletePrivateUploads()
    }

    override fun onTabsRestored(tabIds: Set<String>) = upgrades.keepOnly(tabIds)

    override fun addressAskedFor(tabId: String, url: String): String = upgrades.addressAskedFor(tabId, url)

    override fun setHttpsOnly(enabled: Boolean) {
        httpsOnly = enabled
        runOnMain {
            runCatching {
                runtime.settings.allowInsecureConnections =
                    if (enabled) GeckoRuntimeSettings.HTTPS_ONLY else GeckoRuntimeSettings.ALLOW_ALL
            }.onFailure { Log.w(TAG, "Could not change the secure connections setting", it) }
        }
    }

    /** Once the last private tab is closed: deletes the copies of files uploaded from private tabs. */
    fun deletePrivateUploads() = uploads.clearPrivate()

    override fun setEnhancedPrivacy(enabled: Boolean) {
        runOnMain {
            runCatching { applyTrackingProtection(runtime.settings.contentBlocking, enhanced = enabled) }
                .onFailure { Log.w(TAG, "Could not update tracking protection", it) }
        }
    }

    override fun loadSitePermissions(onResult: (List<SitePermissionEntry>) -> Unit) {
        runOnMain { sitePermissions.load(onResult) }
    }

    override fun setSitePermission(
        origin: String,
        kind: SitePermissionKind,
        state: SitePermissionState?,
        embeddedOrigin: String?
    ) {
        runOnMain { sitePermissions.set(origin, kind, state, embeddedOrigin) }
    }

    override fun clearSitePermissions(origin: String) {
        runOnMain { sitePermissions.clear(origin) }
    }

    override fun clearSiteData(baseDomain: String, onDone: (cleared: Boolean) -> Unit) {
        runOnMain {
            whenCleared(onDone) { runtime.storageController.clearDataFromBaseDomain(baseDomain, SITE_DATA_CLEAR_FLAGS) }
        }
    }

    override fun clearAllSiteData(onDone: (cleared: Boolean) -> Unit) {
        runOnMain {
            whenCleared(onDone) { runtime.storageController.clearData(SITE_DATA_CLEAR_FLAGS) }
        }
    }

    /**
     * Starts [clear] and reports to [onDone], on the main thread, where this runs: false when the
     * call throws or its result completes with an error on the Java side (the runtime shutting
     * down, say). GeckoView 161's storage controller completes its result only with success, also
     * when a cleaner inside Gecko failed (see [BrowserEngine.clearSiteData]), so a failure inside
     * Gecko does not reach here.
     */
    private fun whenCleared(onDone: (Boolean) -> Unit, clear: () -> GeckoResult<Void>) {
        val result = runCatching(clear).getOrElse {
            Log.w(TAG, "Could not clear site data", it)
            onDone(false)
            return
        }
        result.accept(
            { onDone(true) },
            { error ->
                Log.w(TAG, "Could not clear site data", error)
                onDone(false)
            }
        )
    }

    private fun runOnMain(block: () -> Unit) {
        if (Looper.myLooper() == Looper.getMainLooper()) {
            block()
        } else {
            mainHandler.post(block)
        }
    }

    companion object {
        /**
         * What "Clear cookies and site data" clears, for one site or for all of them, as
         * GeckoView's StorageController flags:
         * - COOKIES, every cookie (Cloudflare's `cf_clearance` among them);
         * - DOM_STORAGES, local and session storage, IndexedDB, the Cache API, service workers
         *   and push subscriptions;
         * - AUTH_SESSIONS, HTTP logins and auth tokens, so "signs you out" holds for those too;
         * - NETWORK_CACHE and IMAGE_CACHE, so a reload fetches the page again instead of showing
         *   a stored copy (a cached challenge page, say);
         * - SITE_DATA's own part, media licences (EME).
         *
         * SITE_DATA as GeckoView defines it also takes in PERMISSIONS and SITE_SETTINGS, which
         * would forget the site permission decisions the user made under Settings, so those two
         * are taken out: clearing data is not resetting permissions, in Chrome and Firefox either.
         *
         * With clearDataFromBaseDomain these flags reach every subdomain of the site and its
         * partitioned storage both ways: what it stored while embedded in other sites, and what
         * embedded sites stored under it. GeckoView 161's GeckoViewStorageController hands the
         * call to ClearDataService.deleteDataFromSite with an empty origin-attributes pattern,
         * whose cleaners match a host under the site in any partition and also the site as the
         * partition key (its `hasSite`), so nothing else needs clearing.
         */
        internal val SITE_DATA_CLEAR_FLAGS: Long =
            (StorageController.ClearFlags.SITE_DATA and StorageController.ClearFlags.SITE_SETTINGS.inv()) or
                StorageController.ClearFlags.AUTH_SESSIONS

        /**
         * Sets tracking protection on [settings] for the Enhanced privacy switch ([enhanced]).
         *
         * Neither level uses Gecko's "content" list (AntiTracking.CONTENT / STRICT, or
         * EtpLevel.STRICT). That list contains general-purpose hosts such as cloudflare.com,
         * gstatic.com, google.com and cdn.jsdelivr.net, so blocking it breaks Cloudflare's bot
         * check, reCAPTCHA and a large part of the web.
         *
         * Bounce-tracking protection clears the cookies and site data of sites a page was
         * redirected through but that the user never used themselves, which is how a redirect
         * tracker follows people from site to site. It acts only under Enhanced privacy: Firefox
         * itself runs it in dry-run mode outside Nightly, so that is the cautious choice. With the
         * switch off it is on standby, GeckoView's "disabled" state for a feature that can be
         * switched on and off: no site is noted as a redirect tracker and nothing is cleared.
         * The engine only goes on recording which sites the user has used, so that once the
         * switch is on it already knows which sites to leave alone.
         */
        internal fun applyTrackingProtection(settings: ContentBlocking.Settings, enhanced: Boolean) {
            val standard = ContentBlocking.AntiTracking.DEFAULT
            val enhancedCategories = standard or
                ContentBlocking.AntiTracking.CRYPTOMINING or
                ContentBlocking.AntiTracking.FINGERPRINTING or
                ContentBlocking.AntiTracking.EMAIL
            settings
                .setAntiTracking(if (enhanced) enhancedCategories else standard)
                .setEnhancedTrackingProtectionLevel(ContentBlocking.EtpLevel.DEFAULT)
                .setStrictSocialTrackingProtection(enhanced)
                .setBounceTrackingProtectionMode(
                    if (enhanced) {
                        ContentBlocking.BounceTrackingProtectionMode.BOUNCE_TRACKING_PROTECTION_MODE_ENABLED
                    } else {
                        ContentBlocking.BounceTrackingProtectionMode.BOUNCE_TRACKING_PROTECTION_MODE_ENABLED_STANDBY
                    }
                )
        }

        /** Whether [message] from the page menu helper asks for the page's own menu. */
        internal fun isPageMenuMessage(message: Any?): Boolean =
            (message as? org.json.JSONObject)?.optString("type") == "pageMenu"

        /**
         * The link that [message] from the page menu helper asks to open in a new tab (a
         * Ctrl+click or middle click), or null. Only web addresses: a page must not get the
         * browser to open script, `data:`, `file:` or the browser's own pages for it.
         */
        internal fun linkOpenRequest(message: Any?): LinkOpenRequest? {
            val json = message as? org.json.JSONObject ?: return null
            if (json.optString("type") != "openLink") return null
            val url = json.optString("url")
            val isWebAddress = url.startsWith("https://", ignoreCase = true) ||
                url.startsWith("http://", ignoreCase = true)
            if (!isWebAddress) return null
            return LinkOpenRequest(url = url, inForeground = json.optBoolean("foreground", false))
        }

        /** The address of the link that [message] from the page menu helper says was clicked, or null. */
        internal fun clickedLink(message: Any?): String? =
            (message as? org.json.JSONObject)?.takeIf { it.optString("type") == "linkClick" }?.optString("url")?.takeIf { it.isNotEmpty() }

        /** The most icons read from one page's list, and the longest address and `sizes` taken. */
        private const val MAX_DECLARED_ICONS_READ = 16
        private const val MAX_ICON_ADDRESS_LENGTH = 1024
        private const val MAX_ICON_SIZES_LENGTH = 200

        /**
         * The icons that [message] from the page menu helper says the page at [pageUrl] names for
         * itself, or null when it is not such a message, or it came from a frame inside the page
         * (not [isTopLevel]: a frame's icons are another site's), or [pageUrl] is not a web page.
         *
         * The page wrote the list, so each icon is checked as the icon client checks a redirect
         * from the page's own address ([GeckoImageNetworkClient.refuseRedirect]): a page on the
         * internet may not have the browser fetch from this device or the local network, nor from
         * another site except over https, nor from a port pages may not use. Only `rel` values
         * "icon" and "apple-touch-icon" are kept, without user names or passwords in the address,
         * and not SVG (by its `type` or its `.svg` path), which RemBrowse can't decode. At most
         * [SiteIcons.MAX_ICONS_PER_SITE], in the page's order.
         */
        internal fun declaredSiteIcons(message: Any?, pageUrl: String?, isTopLevel: Boolean): List<DeclaredSiteIcon>? {
            val json = message as? org.json.JSONObject ?: return null
            if (json.optString("type") != "siteIcons" || !isTopLevel) return null
            val page = pageUrl?.toHttpUrlOrNull() ?: return null
            val list = json.optJSONArray("icons") ?: return null
            val icons = mutableListOf<DeclaredSiteIcon>()
            for (index in 0 until minOf(list.length(), MAX_DECLARED_ICONS_READ)) {
                val entry = list.optJSONObject(index) ?: continue
                val rel = entry.opt("rel") as? String
                if (rel != "icon" && rel != "apple-touch-icon") continue
                val isTouchIcon = rel == "apple-touch-icon"
                val href = entry.opt("href") as? String ?: continue
                if (href.length > MAX_ICON_ADDRESS_LENGTH) continue
                val url = href.toHttpUrlOrNull() ?: continue
                if (url.username.isNotEmpty() || url.password.isNotEmpty()) continue
                val type = entry.opt("type") as? String ?: ""
                if (type.contains("svg", ignoreCase = true) || url.encodedPath.endsWith(".svg", ignoreCase = true)) continue
                if (GeckoImageNetworkClient.refuseRedirect(page, url) != null) continue
                val sizes = (entry.opt("sizes") as? String)?.take(MAX_ICON_SIZES_LENGTH)?.let(SiteIcons::parseSizes).orEmpty()
                icons += DeclaredSiteIcon(url = url.toString(), isTouchIcon = isTouchIcon, sizes = sizes)
            }
            return icons.distinctBy { it.url }.take(SiteIcons.MAX_ICONS_PER_SITE)
        }

        /**
         * What [message] from the page menu helper says about a touch that just started: whether
         * anything under it can still scroll sideways each way, and where it started in the page
         * view's pixels ([PageSides]); null when it is not such a message.
         */
        internal fun pageSides(message: Any?): PageSides? {
            val json = message as? org.json.JSONObject ?: return null
            if (json.optString("type") != "sideScroll") return null
            val left = json.opt("left") as? Boolean ?: return null
            val right = json.opt("right") as? Boolean ?: return null
            val x = (json.opt("x") as? Number)?.toFloat()?.takeIf { it.isFinite() } ?: return null
            val y = (json.opt("y") as? Number)?.toFloat()?.takeIf { it.isFinite() } ?: return null
            return PageSides(keepsLeft = left, keepsRight = right, x = x, y = y)
        }

        /** Whether [message] from the page menu helper hands over a picture a page copied. */
        internal fun isPageImageCopy(message: Any?): Boolean =
            (message as? org.json.JSONObject)?.optString("type") == "copyImage"

        /**
         * The picture that [message] from the page menu helper asks to put on the clipboard (a
         * page's `navigator.clipboard.write` with a PNG), as its bytes in base64, or null. Only its
         * length is checked here, against [ClipboardImages.PAGE_IMAGE_MAX_BASE64]: it is decoded
         * and checked off the main thread ([PageImageClipboard.copyPageImage]).
         */
        internal fun pageImageCopyData(message: Any?): String? {
            if (!isPageImageCopy(message)) return null
            val data = (message as org.json.JSONObject).opt("data") as? String ?: return null
            if (data.isEmpty() || data.length > ClipboardImages.PAGE_IMAGE_MAX_BASE64) return null
            return data
        }

        fun createRuntime(appContext: Context): GeckoRuntime {
            // Preferences GeckoView has no setter for (see EngineConfig). Null means "none":
            // the builder is then left alone, as before.
            val configFile = EngineConfig.prepare(
                directory = appContext.filesDir,
                smallestScreenWidthDp = DeviceScreen.smallestWidthDp(appContext),
                hasMouseOrTouchpad = PointerDevices.hasMouseOrTouchpad(appContext),
                offerTranslations = SharedPrefsTranslationStore(appContext).load().offer
            )
            EngineConfig.deleteFormHistory(appContext.filesDir)
            // Site isolation is not set here: in GeckoView 161 each site's pages run in their own
            // content process by default (fission.autostart is true; it was off on Android in
            // 138), as on desktop Firefox. fissionEnabled(false) on this builder would turn it off.
            val settings = GeckoRuntimeSettings.Builder()
                .apply { if (configFile != null) configFilePath(configFile) }
                .extensionsProcessEnabled(true)
                .extensionsWebAPIEnabled(true)
                .aboutConfigEnabled(true)
                .webManifest(true)
                .javaScriptEnabled(true)
                .doubleTapZoomingEnabled(true)
                .inputAutoZoomEnabled(false)
                // No page gets a password before the user has chosen it for a field (see GeckoPagePasswords)
                .loginAutofillEnabled(false)
                // What pages write to their console, and the engine's own errors, which name the page
                // they happened in, can be private: a release build keeps them out of Android's log
                // (see also EngineConfig.DUMP_PREF)
                .consoleOutput(BuildConfig.DEBUG)
                .apply { if (!BuildConfig.DEBUG) debugLogging(false) }
                .build()
            return GeckoRuntime.create(appContext, settings)
        }

        internal fun describeLoadError(error: WebRequestError): Pair<String, String> {
            return when (error.code) {
                WebRequestError.ERROR_OFFLINE ->
                    "You're offline" to "Check your network connection and try again."

                WebRequestError.ERROR_UNKNOWN_HOST ->
                    "Site not found" to "The address may be misspelled, or the site may no longer exist."

                WebRequestError.ERROR_CONNECTION_REFUSED,
                WebRequestError.ERROR_NET_RESET,
                WebRequestError.ERROR_NET_INTERRUPT ->
                    "Can't connect" to "The site refused or dropped the connection. It may be down or busy."

                WebRequestError.ERROR_NET_TIMEOUT ->
                    "The connection timed out" to "The site took too long to respond."

                WebRequestError.ERROR_SECURITY_BAD_CERT,
                WebRequestError.ERROR_SECURITY_SSL,
                WebRequestError.ERROR_BAD_HSTS_CERT ->
                    "This connection isn't secure" to
                        "The site's security certificate couldn't be verified, so the page was not loaded."

                WebRequestError.ERROR_HTTPS_ONLY ->
                    "Secure connection unavailable" to "This site doesn't support HTTPS."

                WebRequestError.ERROR_REDIRECT_LOOP ->
                    "Too many redirects" to "The page keeps redirecting and never finishes loading."

                WebRequestError.ERROR_MALFORMED_URI,
                WebRequestError.ERROR_UNKNOWN_PROTOCOL ->
                    "That address isn't valid" to "Check the address for typing mistakes."

                WebRequestError.ERROR_FILE_NOT_FOUND,
                WebRequestError.ERROR_FILE_ACCESS_DENIED ->
                    "File not available" to "The file doesn't exist or can't be opened."

                WebRequestError.ERROR_SAFEBROWSING_MALWARE_URI,
                WebRequestError.ERROR_SAFEBROWSING_UNWANTED_URI,
                WebRequestError.ERROR_SAFEBROWSING_HARMFUL_URI,
                WebRequestError.ERROR_SAFEBROWSING_PHISHING_URI ->
                    "Dangerous site blocked" to
                        "This page was reported as unsafe and has been blocked to protect you."

                // Android itself refused RemBrowse a connection to the local network (GeckoView 155:
                // only NS_ERROR_OS_LOCAL_NETWORK_ACCESS_DENIED, from Android 17's local network
                // permission, becomes this code). The engine's own refusal of a site
                // (NS_ERROR_LOCAL_NETWORK_ACCESS_DENIED) has no code and gets the general page.
                WebRequestError.ERROR_LOCAL_NETWORK_ACCESS_DENIED ->
                    "Local network access blocked" to
                        "Android didn't let RemBrowse connect to devices on your network, so the page couldn't be loaded."

                // The address is on the harmful add-on block list (GeckoView 148)
                WebRequestError.ERROR_HARMFULADDON_URI ->
                    "Dangerous add-on blocked" to
                        "This page was reported as distributing a harmful add-on and has been blocked to protect you."

                WebRequestError.ERROR_PROXY_CONNECTION_REFUSED,
                WebRequestError.ERROR_UNKNOWN_PROXY_HOST ->
                    "Proxy problem" to "The proxy server couldn't be reached. Check your proxy settings."

                else -> "This page couldn't be loaded" to "Something went wrong while loading the page."
            }
        }
    }
}

/**
 * Bridges Gecko's page prompts to the browser UI. Without a prompt delegate, `alert()`,
 * `confirm()`, `prompt()`, HTTP sign-in and every `<select>` dropdown silently do nothing.
 */
private class GeckoPagePrompts(
    private val tabId: String,
    private val listener: SessionEventListener,
    private val context: Context,
    private val uploads: UploadCache,
    private val page: TabPage,
    private val loginForms: GeckoPagePasswords,
    /** The user was asked whether to leave the page, and stays. */
    private val onStayed: () -> Unit,
    /** The page isn't loaded again, as that would send its form once more. */
    private val onNotSentAgain: () -> Unit
) : PromptDelegate {

    /** What backs out of each prompt still open, by its id. */
    private val open = LinkedHashMap<String, () -> Unit>()

    /** Completes a prompt's result at most once, whichever of its callbacks fires first. */
    private inner class Completer(private val id: String) {
        val result = GeckoResult<PromptDelegate.PromptResponse>()

        fun complete(response: () -> PromptDelegate.PromptResponse) {
            if (open.remove(id) == null) return
            runCatching { result.complete(response()) }
                .onFailure { Log.w(TAG, "Prompt was already resolved", it) }
        }
    }

    private fun present(
        prompt: PromptDelegate.BasePrompt,
        build: (id: String, completer: Completer) -> PagePrompt
    ): GeckoResult<PromptDelegate.PromptResponse> {
        val id = UUID.randomUUID().toString()
        val completer = Completer(id)
        prompt.setDelegate(object : PromptDelegate.PromptInstanceDelegate {
            override fun onPromptDismiss(prompt: PromptDelegate.BasePrompt) {
                open -= id
                listener.onPromptDismissed(id)
            }
        })
        val request = build(id, completer)
        open[id] = request.onDismiss
        listener.onPromptRequested(request)
        return completer.result
    }

    /**
     * The page's process ended, and its prompts with it. Gecko takes none of them back: they
     * stayed over the page once it was loaded again, and answering them did nothing.
     */
    fun onPageGone() {
        open.toMap().forEach { (id, backOut) ->
            backOut()
            listener.onPromptDismissed(id)
        }
    }

    override fun onAlertPrompt(
        session: GeckoSession,
        prompt: PromptDelegate.AlertPrompt
    ): GeckoResult<PromptDelegate.PromptResponse> = present(prompt) { id, completer ->
        PagePrompt.Alert(
            id = id,
            tabId = tabId,
            title = prompt.title,
            message = prompt.message,
            onDismiss = { completer.complete { prompt.dismiss() } }
        )
    }

    override fun onButtonPrompt(
        session: GeckoSession,
        prompt: PromptDelegate.ButtonPrompt
    ): GeckoResult<PromptDelegate.PromptResponse> = present(prompt) { id, completer ->
        PagePrompt.Confirm(
            id = id,
            tabId = tabId,
            title = prompt.title,
            message = prompt.message,
            onResult = { confirmed ->
                completer.complete {
                    prompt.confirm(
                        if (confirmed) {
                            PromptDelegate.ButtonPrompt.Type.POSITIVE
                        } else {
                            PromptDelegate.ButtonPrompt.Type.NEGATIVE
                        }
                    )
                }
            },
            onDismiss = { completer.complete { prompt.dismiss() } }
        )
    }

    /**
     * A page with something unsaved on it asks before it is left. Unanswered the engine takes it
     * that the user stays: links, typed addresses, Home and Reload did nothing on such a page.
     */
    override fun onBeforeUnloadPrompt(
        session: GeckoSession,
        prompt: PromptDelegate.BeforeUnloadPrompt
    ): GeckoResult<PromptDelegate.PromptResponse> {
        if (page.isLeftForErrorPage) return GeckoResult.fromValue(prompt.confirm(AllowOrDeny.ALLOW))
        return present(prompt) { id, completer ->
            val answer = { leave: Boolean ->
                completer.complete { prompt.confirm(if (leave) AllowOrDeny.ALLOW else AllowOrDeny.DENY) }
                if (leave) page.agreedToLeave() else onStayed()
            }
            PagePrompt.Confirm(
                id = id,
                tabId = tabId,
                title = "Leave this page?",
                message = "What you entered on it may not be saved.",
                onResult = answer,
                onDismiss = { answer(false) },
                confirmLabel = "Leave",
                cancelLabel = "Stay"
            )
        }
    }

    /** The page came in answer to a form, and is to be loaded again. Unanswered it was not. */
    override fun onRepostConfirmPrompt(
        session: GeckoSession,
        prompt: PromptDelegate.RepostConfirmPrompt
    ): GeckoResult<PromptDelegate.PromptResponse> = present(prompt) { id, completer ->
        val answer = { again: Boolean ->
            completer.complete { prompt.confirm(if (again) AllowOrDeny.ALLOW else AllowOrDeny.DENY) }
            if (!again) onNotSentAgain()
        }
        PagePrompt.Confirm(
            id = id,
            tabId = tabId,
            title = "Send the form again?",
            message = "This page came in answer to a form. Loading it again sends the form once more, " +
                "which repeats what it did, such as placing an order.",
            onResult = answer,
            onDismiss = { answer(false) },
            confirmLabel = "Send again"
        )
    }

    override fun onTextPrompt(
        session: GeckoSession,
        prompt: PromptDelegate.TextPrompt
    ): GeckoResult<PromptDelegate.PromptResponse> = present(prompt) { id, completer ->
        PagePrompt.TextInput(
            id = id,
            tabId = tabId,
            title = prompt.title,
            message = prompt.message,
            defaultValue = prompt.defaultValue.orEmpty(),
            onResult = { text -> completer.complete { prompt.confirm(text) } },
            onDismiss = { completer.complete { prompt.dismiss() } }
        )
    }

    override fun onAuthPrompt(
        session: GeckoSession,
        prompt: PromptDelegate.AuthPrompt
    ): GeckoResult<PromptDelegate.PromptResponse> = present(prompt) { id, completer ->
        val options = prompt.authOptions
        val flags = options.flags
        val passwordOnly = flags and PromptDelegate.AuthPrompt.AuthOptions.Flags.ONLY_PASSWORD != 0
        val byProxy = flags and PromptDelegate.AuthPrompt.AuthOptions.Flags.PROXY != 0
        PagePrompt.Authentication(
            id = id,
            tabId = tabId,
            title = if (byProxy) "Sign in to your proxy server" else prompt.title,
            message = prompt.message,
            passwordOnly = passwordOnly,
            defaultUsername = options.username.orEmpty(),
            previousAttemptFailed =
                flags and PromptDelegate.AuthPrompt.AuthOptions.Flags.PREVIOUS_FAILED != 0,
            site = options.uri?.let { asking ->
                // Written as the engine shows it (its displaySpec)
                SiteOrigins.rememberDisplayForm(asking)
                SiteOrigins.originOf(asking)?.let(SiteOrigins::displayHost)
            },
            onResult = { username, password ->
                completer.complete {
                    if (passwordOnly) prompt.confirm(password) else prompt.confirm(username, password)
                }
            },
            onDismiss = { completer.complete { prompt.dismiss() } }
        )
    }

    override fun onChoicePrompt(
        session: GeckoSession,
        prompt: PromptDelegate.ChoicePrompt
    ): GeckoResult<PromptDelegate.PromptResponse> = present(prompt) { id, completer ->
        val multiple = prompt.type == PromptDelegate.ChoicePrompt.Type.MULTIPLE
        val options = mutableListOf<PromptOption>()
        flattenChoices(prompt.choices, indented = false, out = options)
        PagePrompt.Choice(
            id = id,
            tabId = tabId,
            title = prompt.title,
            message = prompt.message,
            multiple = multiple,
            options = options,
            onResult = { selectedIds ->
                completer.complete {
                    when {
                        multiple -> prompt.confirm(selectedIds.toTypedArray())
                        selectedIds.isNotEmpty() -> prompt.confirm(selectedIds.first())
                        else -> prompt.dismiss()
                    }
                }
            },
            onDismiss = { completer.complete { prompt.dismiss() } }
        )
    }

    /**
     * A page's upload button. Without this, choosing files did nothing on any site. The UI
     * opens the system picker; the chosen files are copied where the engine can read them
     * (see [UploadCache]) and handed over. Folder uploads (`webkitdirectory`) are not offered.
     */
    override fun onFilePrompt(
        session: GeckoSession,
        prompt: PromptDelegate.FilePrompt
    ): GeckoResult<PromptDelegate.PromptResponse> {
        if (prompt.type == PromptDelegate.FilePrompt.Type.FOLDER) {
            return GeckoResult.fromValue(prompt.dismiss())
        }
        val multiple = prompt.type == PromptDelegate.FilePrompt.Type.MULTIPLE
        return present(prompt) { id, completer ->
            PagePrompt.FilePicker(
                id = id,
                tabId = tabId,
                title = prompt.title,
                multiple = multiple,
                mimeTypes = UploadCache.pickerMimeTypes(prompt.mimeTypes?.toList()),
                onResult = { uris ->
                    // Closed while the picker was open: a copy made now would be nobody's to delete
                    val chosen = if (session.isOpen) uris.map(Uri::parse) else emptyList()
                    uploads.copyInBackground(chosen, session.settings.usePrivateMode) { files ->
                        val picked = if (multiple) files else files.take(1)
                        completer.complete {
                            if (picked.isEmpty()) {
                                prompt.dismiss()
                            } else {
                                prompt.confirm(context, picked.map { Uri.fromFile(it) }.toTypedArray())
                            }
                        }
                    }
                },
                onDismiss = { completer.complete { prompt.dismiss() } }
            )
        }
    }

    /** The engine shows no picker of its own: unanswered, a date or time field can't be filled in. */
    override fun onDateTimePrompt(
        session: GeckoSession,
        prompt: PromptDelegate.DateTimePrompt
    ): GeckoResult<PromptDelegate.PromptResponse>? {
        val kind = when (prompt.type) {
            PromptDelegate.DateTimePrompt.Type.DATE -> DateTimeKind.DATE
            PromptDelegate.DateTimePrompt.Type.MONTH -> DateTimeKind.MONTH
            PromptDelegate.DateTimePrompt.Type.WEEK -> DateTimeKind.WEEK
            PromptDelegate.DateTimePrompt.Type.TIME -> DateTimeKind.TIME
            PromptDelegate.DateTimePrompt.Type.DATETIME_LOCAL -> DateTimeKind.DATE_TIME
            else -> return super.onDateTimePrompt(session, prompt)
        }
        return present(prompt) { id, completer ->
            PagePrompt.DateTime(
                id = id,
                tabId = tabId,
                request = DateTimeRequest(
                    kind = kind,
                    value = prompt.defaultValue,
                    min = prompt.minValue,
                    max = prompt.maxValue,
                    step = prompt.stepValue
                ),
                onResult = { value -> completer.complete { prompt.confirm(value) } },
                onDismiss = { completer.complete { prompt.dismiss() } }
            )
        }
    }

    override fun onColorPrompt(
        session: GeckoSession,
        prompt: PromptDelegate.ColorPrompt
    ): GeckoResult<PromptDelegate.PromptResponse> = present(prompt) { id, completer ->
        PagePrompt.Color(
            id = id,
            tabId = tabId,
            value = prompt.defaultValue,
            suggestions = prompt.predefinedValues.orEmpty().filterNotNull(),
            onResult = { value -> completer.complete { prompt.confirm(value) } },
            onDismiss = { completer.complete { prompt.dismiss() } }
        )
    }

    override fun onLoginSelect(
        session: GeckoSession,
        request: PromptDelegate.AutocompleteRequest<Autocomplete.LoginSelectOption>
    ): GeckoResult<PromptDelegate.PromptResponse> = loginForms.onLoginSelect(tabId, page, request)

    override fun onLoginSave(
        session: GeckoSession,
        request: PromptDelegate.AutocompleteRequest<Autocomplete.LoginSaveOption>
    ): GeckoResult<PromptDelegate.PromptResponse> =
        loginForms.onLoginSave(tabId, isPrivate = session.settings.usePrivateMode, request = request)

    /** A page's Share button. The page is told whether an app was chosen, and not which. */
    override fun onSharePrompt(
        session: GeckoSession,
        prompt: PromptDelegate.SharePrompt
    ): GeckoResult<PromptDelegate.PromptResponse> = present(prompt) { id, completer ->
        val answer = { result: Int -> completer.complete { prompt.confirm(result) } }
        PagePrompt.Share(
            id = id,
            tabId = tabId,
            title = prompt.title,
            text = prompt.text,
            url = prompt.uri,
            onResult = { answer(PromptDelegate.SharePrompt.Result.SUCCESS) },
            onFailure = { answer(PromptDelegate.SharePrompt.Result.FAILURE) },
            onDismiss = { completer.complete { prompt.dismiss() } }
        )
    }

    private fun flattenChoices(
        choices: Array<PromptDelegate.ChoicePrompt.Choice>,
        indented: Boolean,
        out: MutableList<PromptOption>
    ) {
        for (choice in choices) {
            val children = choice.items
            when {
                choice.separator -> out += PromptOption(id = choice.id, label = "", isSeparator = true)
                children != null -> {
                    out += PromptOption(
                        id = choice.id,
                        label = choice.label,
                        disabled = choice.disabled,
                        isGroupHeader = true
                    )
                    flattenChoices(children, indented = true, out = out)
                }
                else -> out += PromptOption(
                    id = choice.id,
                    label = choice.label,
                    selected = choice.selected,
                    disabled = choice.disabled,
                    indented = indented
                )
            }
        }
    }
}
