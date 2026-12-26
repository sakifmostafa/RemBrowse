package com.rembrowser.rembrowse

import android.annotation.SuppressLint
import android.app.ActivityManager
import android.app.Application
import android.app.DownloadManager
import android.app.HandoffActivityData
import android.app.HandoffActivityDataRequestInfo
import android.app.UiModeManager
import android.content.ActivityNotFoundException
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color as AndroidColor
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.LocaleList
import android.os.Looper
import android.os.SystemClock
import android.util.Log
import android.view.ActionMode
import android.view.KeyEvent
import android.view.KeyboardShortcutGroup
import android.view.Menu
import androidx.compose.ui.platform.ComposeView
import android.view.MotionEvent
import android.view.WindowInsetsController
import android.view.autofill.AutofillManager
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.VisibleForTesting
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.graphics.toArgb
import androidx.compose.ui.viewinterop.AndroidView
import androidx.core.splashscreen.SplashScreen.Companion.installSplashScreen
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import com.rembrowser.rembrowse.data.ImageClipboard
import com.rembrowser.rembrowse.data.GeckoImageClipboard
import com.rembrowser.rembrowse.data.ScreenshotClipboard
import com.rembrowser.rembrowse.data.AndroidDownloadStorage
import com.rembrowser.rembrowse.data.AndroidPasswordClipboard
import com.rembrowser.rembrowse.data.DownloadTarget
import com.rembrowser.rembrowse.data.AndroidUpdateInstaller
import com.rembrowser.rembrowse.data.CoilSiteIconCache
import com.rembrowser.rembrowse.data.KeystoreSecretStore
import com.rembrowser.rembrowse.data.OkHttpAmoApiClient
import com.rembrowser.rembrowse.data.OkHttpUpdateSource
import com.rembrowser.rembrowse.data.PasswordFiles
import com.rembrowser.rembrowse.data.SharedPrefsAddonUpdatePreferences
import com.rembrowser.rembrowse.data.SharedPrefsDefaultExtensionStore
import com.rembrowser.rembrowse.data.SharedPrefsDevToolsSizeStore
import com.rembrowser.rembrowse.data.SharedPrefsDownloadHistoryStore
import com.rembrowser.rembrowse.data.SharedPrefsPasswordSettingsStore
import com.rembrowser.rembrowse.data.SharedPrefsSitePermissionStore
import com.rembrowser.rembrowse.data.SharedPrefsTerminalStore
import com.rembrowser.rembrowse.data.SharedPrefsTranslationStore
import com.rembrowser.rembrowse.data.SharedPrefsUpdatePreferences
import com.rembrowser.rembrowse.data.UpdateChannel
import com.rembrowser.rembrowse.data.versionLabel
import com.rembrowser.rembrowse.engine.DeviceScreen
import com.rembrowser.rembrowse.engine.EngineConfig
import com.rembrowser.rembrowse.engine.GeckoBrowserEngine
import com.rembrowser.rembrowse.engine.GeckoExtensionManager
import com.rembrowser.rembrowse.engine.GeckoExtensionTabs
import com.rembrowser.rembrowse.engine.GeckoMediaFetcher
import com.rembrowser.rembrowse.engine.GeckoSiteNotifications
import com.rembrowser.rembrowse.engine.PaneGeckoView
import com.rembrowser.rembrowse.engine.PullAction
import com.rembrowser.rembrowse.engine.SharedPrefsExtensionPrivateAccessStore
import com.rembrowser.rembrowse.engine.WindowTouchpadInput
import com.rembrowser.rembrowse.engine.WholePageShot
import com.rembrowser.rembrowse.engine.WindowScreenshot
import com.rembrowser.rembrowse.engine.asPageLayer
import com.rembrowser.rembrowse.engine.captureWholePage
import com.rembrowser.rembrowse.engine.usePageRendering
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.CaptureGeometry
import com.rembrowser.rembrowse.model.DownloadItem
import com.rembrowser.rembrowse.model.PagePrompt
import com.rembrowser.rembrowse.model.PageRendering
import com.rembrowser.rembrowse.model.PxRect
import com.rembrowser.rembrowse.model.SharedContent
import com.rembrowser.rembrowse.model.ThemeMode
import com.rembrowser.rembrowse.service.AndroidMediaOutput
import com.rembrowser.rembrowse.service.MediaPlayback
import com.rembrowser.rembrowse.service.MediaTab
import com.rembrowser.rembrowse.terminal.TrileadSshConnector
import com.rembrowser.rembrowse.ui.BrowserChromeState
import com.rembrowser.rembrowse.ui.DevToolsCommands
import com.rembrowser.rembrowse.ui.FullscreenWindowEffect
import com.rembrowser.rembrowse.ui.LocalShortcuts
import com.rembrowser.rembrowse.ui.PictureInPictureLayer
import com.rembrowser.rembrowse.ui.RemBrowseScreen
import com.rembrowser.rembrowse.ui.components.ChromePointerIconClaim
import com.rembrowser.rembrowse.ui.components.DefaultBrowserActions
import com.rembrowser.rembrowse.ui.components.GoneFromPanes
import com.rembrowser.rembrowse.ui.components.LocalChromePointerIconClaim
import com.rembrowser.rembrowse.ui.components.LocalDeclaredSiteIcons
import com.rembrowser.rembrowse.ui.components.LocalKeyboardShare
import com.rembrowser.rembrowse.ui.components.LocalPaneKeyboard
import com.rembrowser.rembrowse.ui.components.PrivateTyping
import com.rembrowser.rembrowse.ui.components.ScreenshotResult
import com.rembrowser.rembrowse.ui.components.WHOLE_PAGE_THUMBNAIL_ASPECT
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import com.rembrowser.rembrowse.util.UrlResolver
import com.rembrowser.rembrowse.util.keyboardShortcutGroups
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import com.rembrowser.rembrowse.viewmodel.DevToolsViewModel
import com.rembrowser.rembrowse.viewmodel.DownloadsViewModel
import com.rembrowser.rembrowse.viewmodel.ExtensionsViewModel
import com.rembrowser.rembrowse.viewmodel.PasswordsViewModel
import com.rembrowser.rembrowse.viewmodel.ReadingListViewModel
import com.rembrowser.rembrowse.viewmodel.SavedPasswordsViewModel
import com.rembrowser.rembrowse.sync.HistorySync
import com.rembrowser.rembrowse.sync.HttpSyncServer
import com.rembrowser.rembrowse.sync.PasswordSync
import com.rembrowser.rembrowse.sync.ReadingListSync
import com.rembrowser.rembrowse.sync.SharedPrefsSyncStore
import com.rembrowser.rembrowse.viewmodel.NetworkKind
import com.rembrowser.rembrowse.viewmodel.SyncViewModel
import com.rembrowser.rembrowse.viewmodel.TerminalViewModel
import com.rembrowser.rembrowse.viewmodel.TranslatedPage
import com.rembrowser.rembrowse.viewmodel.TranslationViewModel
import okhttp3.OkHttpClient
import com.rembrowser.rembrowse.viewmodel.UpdatesViewModel
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoView
import android.graphics.Bitmap
import android.graphics.Matrix
import androidx.compose.ui.graphics.asImageBitmap
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.Locale
import java.util.WeakHashMap
import kotlin.coroutines.resume
import kotlin.math.roundToInt
import androidx.annotation.RequiresApi
import androidx.lifecycle.lifecycleScope
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.job
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import com.rembrowser.rembrowse.engine.SwipeDirection
import com.rembrowser.rembrowse.engine.SwipeNavigation
import com.rembrowser.rembrowse.model.hasPrivateTabs
import com.rembrowser.rembrowse.model.page
import com.rembrowser.rembrowse.model.paneShowing
import com.rembrowser.rembrowse.model.showsPrivateTab
import com.rembrowser.rembrowse.ui.components.PullIndicatorState
import com.rembrowser.rembrowse.ui.components.PullToReloadIndicator
import com.rembrowser.rembrowse.ui.components.SwipeIndicatorState
import com.rembrowser.rembrowse.ui.components.SwipeNavigationIndicator
import com.rembrowser.rembrowse.ui.components.keepsHearingMouse
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration

private const val TAG = "MainActivity"

/** Under the cache directory; shared with the installer through the manifest's FileProvider. */
private const val UPDATES_DIR = "updates"

/** The screenshot notice's picture is drawn 40dp high; it is made twice that, to stay sharp. */
private const val SCREENSHOT_THUMBNAIL_DP = 80

/** A saved whole page is named after when it was saved: "Screenshot 2026-11-25 at 14.03.22.png". */
private val SCREENSHOT_FILE_TIME: DateTimeFormatter = DateTimeFormatter.ofPattern("yyyy-MM-dd 'at' HH.mm.ss", Locale.ROOT)

/**
 * Whether Android has a network that reaches the internet, as far as it knows. When it can't
 * say (some Android 11 builds throw here), the engine is left to find out.
 */
private fun hasNetworkConnection(application: Application): Boolean = runCatching {
    val connectivity = application.getSystemService(ConnectivityManager::class.java) ?: return true
    val capabilities = connectivity.getNetworkCapabilities(connectivity.activeNetwork) ?: return false
    capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_INTERNET)
}.getOrDefault(true)

/** What a large download would go over. Asks first when Android can't say. */
private fun networkKind(application: Application): NetworkKind = when {
    !hasNetworkConnection(application) -> NetworkKind.OFFLINE
    runCatching { application.getSystemService(ConnectivityManager::class.java).isActiveNetworkMetered }.getOrDefault(true) ->
        NetworkKind.METERED
    else -> NetworkKind.UNMETERED
}

/**
 * Owns the engine sessions and view models for as long as the browser window exists.
 *
 * Being an Android ViewModel, it survives activity re-creation, so live tabs are neither
 * duplicated nor leaked when the system rebuilds the activity, and they are closed exactly
 * once, when the window really goes away.
 */
class BrowserSessionHolder(application: Application) : AndroidViewModel(application) {

    val engine: GeckoBrowserEngine
    val extensionManager: GeckoExtensionManager
    val browser: BrowserViewModel
    val extensions: ExtensionsViewModel
    val downloads: DownloadsViewModel
    val updates: UpdatesViewModel
    val terminal: TerminalViewModel
    val sync: SyncViewModel
    val translation: TranslationViewModel
    val passwords: PasswordsViewModel
    val savedPasswords: SavedPasswordsViewModel
    val devTools: DevToolsViewModel
    val readingList = ReadingListViewModel((application as RemBrowseApplication).readingListStore)

    /**
     * The upload request the system file picker is open for. Kept here, not in the activity, so
     * a re-created activity neither opens the picker a second time nor loses the answer.
     */
    var filePickerPromptId: String? = null

    /** Android's share sheet, for the user and for pages with a Share button of their own. */
    val shareSheet = ShareSheet(
        context = application,
        requestOf = { id ->
            browser.uiState.value.pendingPrompts.firstOrNull { it.id == id } as? PagePrompt.Share
        },
        onAnswered = { id -> browser.resolvePrompt(id) }
    )

    /** Pages on the Home screen. */
    val homeScreen = HomeScreenShortcuts(application) { browser.declaredSiteIcons.value }

    /** Fetches pictures and other media from pages to save (the page menu's Save image). */
    private val mediaFetcher: GeckoMediaFetcher

    /** Puts pictures from pages on the clipboard (the page menu's Copy image). */
    val imageClipboard: ImageClipboard

    /** Puts screenshots (Ctrl+Alt+S) on the clipboard, through the same files as Copy image. */
    val screenshotClipboard: ScreenshotClipboard

    /**
     * Asks Android for the camera, microphone, location and notification permissions that sites
     * need, through the activity on screen. Kept here so a request survives activity re-creation.
     */
    val androidPermissions = ActivityPermissionBridge(application)

    /** Asks for the device's screen lock, before Settings shows a saved password or syncs them. */
    val screenLock = AndroidScreenLock(application)

    /** Keeps RemBrowse running in the background while it has reason to (see BackgroundKeepAlive). */
    val keepAlive = (application as RemBrowseApplication).backgroundKeepAlive

    /** The controls of what pages play, and playing on in the background (see MediaPlayback). */
    val mediaPlayback: MediaPlayback.Window

    init {
        val app = application as RemBrowseApplication
        val runtime = app.geckoRuntime
        val clipboard = GeckoImageClipboard(application, runtime)
        imageClipboard = clipboard
        mediaFetcher = GeckoMediaFetcher(runtime)
        screenshotClipboard = clipboard
        engine = GeckoBrowserEngine(
            application,
            providedRuntime = runtime,
            sitePermissionStore = SharedPrefsSitePermissionStore(application),
            androidPermissions = androidPermissions,
            pageImageClipboard = clipboard,
            providedPageZoom = app.pageZoom,
            providedLinksBeside = app.linksBeside
        )
        extensionManager = GeckoExtensionManager(
            runtime = runtime,
            // Gecko doesn't say which page an extension opens a tab for. With a private page in any
            // pane, or behind Settings and still the engine's active one, it may be that one, so the
            // tab is private: at worst an ordinary page isn't in the history, instead of a private
            // one being in it. An extension kept out of private tabs has seen none of them, and its
            // tabs stay ordinary.
            openExtensionTab = { url, isActivePagePrivate, worksInPrivateTabs ->
                val mayBeForPrivatePage = isActivePagePrivate || browser.uiState.value.showsPrivateTab
                engine.adoptNewTab(url, openerTabId = null, isPrivate = mayBeForPrivatePage && worksInPrivateTabs)
            },
            openUrlInNewTab = ::openTabForExtension,
            privateAccess = SharedPrefsExtensionPrivateAccessStore(application),
            restarts = app.extensionRestarts
        )
        engine.onFocusedSessionChanged = extensionManager::setActiveSession
        engine.onSessionClosed = extensionManager::sessionClosed
        app.openSync?.handOver()
        app.openBrowser?.handOver()
        browser = BrowserViewModel(
            engine = engine,
            repository = app.browserStateRepository,
            historyStore = app.browsingHistoryStore,
            isPhone = EngineConfig.isPhone(DeviceScreen.smallestWidthDp(application)),
            siteIcons = CoilSiteIconCache(application),
            declaredIconStore = app.declaredSiteIconStore,
            closedTabStore = app.closedTabStore,
            webPanelStore = app.webPanelStore
        )
        app.openBrowser = browser
        // Extensions' tabs.remove and tabs.update, on every tab (see ExtensionTabControl)
        GeckoExtensionTabs.connect(
            engine = engine,
            installed = extensionManager.installedExtensions,
            scope = viewModelScope,
            isWebPanel = { browser.uiState.value.panels[it] != null },
            closeTab = { browser.leavingTypingAlone { browser.closeTab(it) } },
            selectTab = { browser.leavingTypingAlone { browser.selectTab(it) } }
        )
        extensions = ExtensionsViewModel(
            extensionManager = extensionManager,
            amoApiClient = OkHttpAmoApiClient(
                userAgent = "RemBrowse/${BuildConfig.VERSION_NAME} (Android; GeckoView)"
            ),
            scope = viewModelScope,
            defaults = SharedPrefsDefaultExtensionStore(application),
            addonUpdatePreferences = SharedPrefsAddonUpdatePreferences(application),
            isOnline = { hasNetworkConnection(application) }
        )
        downloads = DownloadsViewModel(
            storage = AndroidDownloadStorage(application),
            history = SharedPrefsDownloadHistoryStore(application),
            scope = viewModelScope,
            askBeforeDownloading = { browser.uiState.value.settings.askBeforeDownloading },
            onRequestSettled = browser::closeTabLeftBehindByDownload,
            privateTabsOpen = { browser.uiState.value.hasPrivateTabs }
        )
        browser.downloadHandler = downloads::onDownloadRequested
        browser.onPrivateTabsClosed = {
            downloads.onPrivateTabsClosed()
            engine.deletePrivateUploads()
        }
        val installedChannel = UpdateChannel.fromId(BuildConfig.CHANNEL)
        updates = UpdatesViewModel(
            source = OkHttpUpdateSource(
                hostedAt = BuildConfig.UPDATE_URL,
                userAgent = "RemBrowse/${BuildConfig.VERSION_NAME} (Android; GeckoView)"
            ),
            nightlySource = OkHttpUpdateSource(
                hostedAt = BuildConfig.NIGHTLY_UPDATE_URL,
                userAgent = "RemBrowse/${BuildConfig.VERSION_NAME} (Android; GeckoView)"
            ),
            nightlyBaseUrl = BuildConfig.NIGHTLY_UPDATE_URL,
            installedChannel = installedChannel,
            installer = AndroidUpdateInstaller(application),
            // Until a channel is chosen, the one this build came from
            preferences = SharedPrefsUpdatePreferences(application, defaultChannel = installedChannel),
            updatesDir = File(application.cacheDir, UPDATES_DIR),
            currentVersionCode = BuildConfig.VERSION_CODE,
            supportedAbis = Build.SUPPORTED_ABIS.toList(),
            deviceSdk = Build.VERSION.SDK_INT,
            // Only if the source cannot say where it read the files
            baseUrl = BuildConfig.UPDATE_URL,
            scope = viewModelScope
        )
        updates.onAppStarted()
        // Add-ons are checked shortly after start (if a day has passed) and daily while the window lasts
        extensions.startAddonUpdates()

        val mainHandler = Handler(Looper.getMainLooper())
        terminal = TerminalViewModel(
            store = SharedPrefsTerminalStore(application),
            secrets = KeystoreSecretStore(application),
            connector = TrileadSshConnector(),
            scope = viewModelScope,
            postToMain = { mainHandler.post(it) },
            onTabTitleChanged = browser::setTerminalTitle
        )
        browser.onTerminalReopened = terminal::connect
        // Sync's own client, made when first used: its calls last as long as the server lets them wait
        val syncClient by lazy { OkHttpClient() }
        sync = SyncViewModel(
            browser = browser,
            store = SharedPrefsSyncStore(application),
            secrets = KeystoreSecretStore(application),
            serverAt = { address, key -> HttpSyncServer(address, key, syncClient) },
            scope = viewModelScope,
            isPhone = EngineConfig.isPhone(DeviceScreen.smallestWidthDp(application)),
            defaultDeviceName = Build.MODEL,
            kinds = listOf(ReadingListSync(readingList), HistorySync(browser), PasswordSync(app.passwordStore)),
            lock = screenLock,
            isMetered = { networkKind(application) == NetworkKind.METERED }
        )
        app.openSync = sync
        translation = TranslationViewModel(
            translator = engine.pageTranslator,
            store = SharedPrefsTranslationStore(application),
            deviceLanguages = LocaleList.getDefault().let { locales -> List(locales.size()) { locales[it].toLanguageTag() } },
            network = { networkKind(application) },
            scope = viewModelScope,
            isOnScreen = browser::isPageOnScreen,
            translatedPages = app.translatedPages,
            pageIn = { tabId, pair ->
                val tab = browser.uiState.value.page(tabId)
                TranslatedPage(
                    address = tab?.url.orEmpty().substringBefore('#'),
                    pair = pair,
                    privateTabId = tabId.takeIf { tab == null || tab.isPrivate }
                )
            }
        )
        passwords = PasswordsViewModel(
            pages = engine.pagePasswords,
            store = app.passwordStore,
            settingsStore = SharedPrefsPasswordSettingsStore(application),
            scope = viewModelScope
        )
        savedPasswords = SavedPasswordsViewModel(
            store = app.passwordStore,
            lock = screenLock,
            clipboard = AndroidPasswordClipboard(application),
            files = PasswordFiles(application.contentResolver),
            scope = viewModelScope
        )
        devTools = DevToolsViewModel(
            tools = engine.devTools,
            sizes = SharedPrefsDevToolsSizeStore(application),
            isPhone = EngineConfig.isPhone(DeviceScreen.smallestWidthDp(application))
        )
        browser.onScriptStoppedUnseen = devTools::onStoppedUnseen
        // A terminal tab that closes takes its connection with it
        viewModelScope.launch {
            browser.uiState
                .map { state -> state.tabs.filter { it.isTerminal }.map { it.id }.toSet() }
                .distinctUntilChanged()
                .collect(terminal::retainSessions)
        }
        // Open SSH sessions, and pages when Settings says so, keep RemBrowse running in the background
        keepAlive.onDisconnectAll = terminal::disconnectAll
        viewModelScope.launch { terminal.openSessions.collect(keepAlive::setOpenSshSessions) }
        viewModelScope.launch {
            browser.uiState
                .map { it.settings.keepPagesRunningInBackground }
                .distinctUntilChanged()
                .collect(keepAlive::setKeepPagesSetting)
        }
        mediaPlayback = app.mediaPlayback.takeOver(browser::performMedia)
        viewModelScope.launch {
            browser.uiState
                .map { it.settings.keepPlayingInBackground || it.settings.keepPagesRunningInBackground }
                .distinctUntilChanged()
                .collect(mediaPlayback::setMayPlayInBackground)
        }
        viewModelScope.launch {
            combine(browser.tabMedia, browser.uiState.map { it.tabs + it.panels.pages.values }.distinctUntilChanged()) { media, tabs ->
                tabs.mapNotNull { tab -> media[tab.id]?.let { MediaTab(tab.id, it, tab.title, tab.url) } }
            }.distinctUntilChanged().collect(mediaPlayback::setTabs)
        }
    }

    /** Saves the picture, video or sound at [url], shown on [tab]'s page, among the downloads. */
    fun saveMedia(url: String, tab: BrowserTab) = mediaFetcher.fetch(
        url = url,
        pageUrl = tab.url,
        tabId = tab.id,
        isPrivate = tab.isPrivate,
        onReady = downloads::onDownloadRequested,
        onFailed = { downloads.reportMessage("Couldn't save that. The site didn't send it.") }
    )

    private fun openTabForExtension(url: String) {
        browser.openNewTab(url)
    }

    /** Copies a picked `.xpi` into the cache off the main thread, installs it, then cleans up. */
    fun installLocalExtension(uri: Uri) {
        val app = getApplication<Application>()
        viewModelScope.launch {
            val copy = withContext(Dispatchers.IO) {
                runCatching {
                    val importDir = File(app.cacheDir, "xpi_imports").apply { mkdirs() }
                    val target = File(importDir, "import-${System.currentTimeMillis()}.xpi")
                    val input = app.contentResolver.openInputStream(uri)
                        ?: error("Unable to open the selected file")
                    input.use { source -> target.outputStream().use { source.copyTo(it) } }
                    target
                }.onFailure { Log.e(TAG, "Failed to import local XPI", it) }.getOrNull()
            }
            if (copy == null) {
                extensions.reportError("Couldn't read the selected file.")
            } else {
                extensions.installFromUri(Uri.fromFile(copy).toString(), onFinished = { copy.delete() })
            }
        }
    }

    override fun onCleared() {
        terminal.closeAll()
        val app = getApplication<RemBrowseApplication>()
        // The window is gone for good: nothing is kept running for it. Unless it has been opened
        // again already: then that is for the newer one to say.
        if (app.openBrowser === browser) {
            app.openBrowser = null
            app.openSync = null
            keepAlive.onDisconnectAll = null
            keepAlive.setOpenSshSessions(0)
            keepAlive.setKeepPagesSetting(false)
        }
        mediaPlayback.close()
        downloads.shutdown()
        browser.shutdown()
        extensionManager.dismissPopup()
        // Their dialogs went with the window; left unanswered, Gecko would wait on them for good
        extensionManager.declineAllPrompts()
    }
}

class MainActivity : ComponentActivity() {

    private val holder: BrowserSessionHolder by viewModels()
    private val chrome = BrowserChromeState()

    // Lets the chrome's mouse cursor (a pane divider's resize arrows) show over a page's edge
    private val chromePointerIcon = ChromePointerIconClaim()

    // Which tab each on-screen web view is showing, so keyboard focus can be given to a page.
    private val paneViewTabs = WeakHashMap<GeckoView, String>()

    /**
     * Two-finger swipes on [view] go back and forward in the tab it shows now (see
     * [com.rembrowser.rembrowse.engine.TouchpadSwipeNavigator]). Back can also close a tab a link
     * opened and return to its opener, as the toolbar's Back does.
     */
    private fun swipeNavigationFor(view: GeckoView, browser: BrowserViewModel): SwipeNavigation =
        object : SwipeNavigation {
            override val enabled: Boolean
                get() = browser.uiState.value.settings.swipeNavigation

            override val reverseDirection: Boolean
                get() = browser.uiState.value.settings.reverseSwipeDirection

            override fun canGo(direction: SwipeDirection): Boolean {
                val state = browser.uiState.value
                val tab = state.page(paneViewTabs[view]) ?: return false
                return when (direction) {
                    SwipeDirection.BACK -> state.canNavigateBack(tab)
                    SwipeDirection.FORWARD -> tab.canGoForward
                }
            }

            override fun go(direction: SwipeDirection) {
                val tabId = paneViewTabs[view] ?: return
                val pane = browser.uiState.value.paneShowing(tabId) ?: return
                when (direction) {
                    SwipeDirection.BACK -> browser.goBack(pane)
                    SwipeDirection.FORWARD -> browser.goForward(pane)
                }
            }
        }

    /** Pulling the page in [view] down loads it again. Not a fullscreen one, such as a video. */
    private fun pullActionFor(view: GeckoView, browser: BrowserViewModel): PullAction =
        object : PullAction {
            override val enabled: Boolean
                get() {
                    val state = browser.uiState.value
                    return state.settings.pullToReload && state.fullscreenTabId != paneViewTabs[view]
                }

            override fun reload() {
                val tabId = paneViewTabs[view] ?: return
                browser.uiState.value.paneShowing(tabId)?.let(browser::reload)
            }
        }

    private val pictureInPicture by lazy { PictureInPicture(
            window = ActivityPictureInPictureWindow(this),
            ownVideo = holder.engine,
            browser = holder.browser,
            pause = holder.mediaPlayback::pause
        ) }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        pictureInPicture.onModeChanged(isInPictureInPictureMode)
        // Only the video is left on screen, and the user is in another app
        if (isInPictureInPictureMode) holder.savedPasswords.onWindowGone() else holder.savedPasswords.onWindowShown()
        holder.sync.setWindowSmall(isInPictureInPictureMode)
    }

    // The window was made fullscreen for a page and should be given back when the page leaves it
    private var desktopFullscreenRequested = false

    // The colour a pane shows before its page paints, in the theme on screen (light or dark as
    // resolved from the device, when the theme follows it). Kept for screenshots.
    private var pageBackgroundArgb = AndroidColor.BLACK

    // Upload buttons on web pages: one file, or several when the page allows it
    private val pickOneFileLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? -> onFilesPicked(listOfNotNull(uri)) }

    private val pickFilesLauncher = registerForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris: List<Uri> -> onFilesPicked(uris) }

    private val pageShareLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { holder.shareSheet.onSheetClosed() }

    private val defaultBrowser by lazy { DefaultBrowser(this) }
    private var askedForDefaultAt = 0L

    private val defaultBrowserLauncher = registerForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) {
        val unasked = SystemClock.elapsedRealtime() - askedForDefaultAt < DefaultBrowser.UNASKED_WITHIN_MS
        if (unasked && defaultBrowser.isRemBrowse() == false) openDefaultBrowserSettings()
    }

    private val pickLocalXpiLauncher = registerForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri != null) {
            holder.installLocalExtension(uri)
        }
    }

    // Android permissions that sites need (camera, microphone, location, notifications). The
    // answer may reach a re-created activity: the request it belongs to waits in the holder.
    private val androidPermissionsLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { holder.androidPermissions.onResult() }

    private val launchAndroidPermissions: (Array<String>) -> Unit = { androidPermissionsLauncher.launch(it) }

    override fun onCreate(savedInstanceState: Bundle?) {
        // The launch screen (the icon on the chrome's colour) gives way to the browser as soon
        // as it draws; nothing holds it on screen
        installSplashScreen()
        super.onCreate(savedInstanceState)
        // The window already starts in the mode set last time (applyNightModeToWindow)
        enableEdgeToEdge()

        val engine = holder.engine
        val extensionManager = holder.extensionManager

        // Only for a fresh launch: a re-created activity still carries the original intent and
        // would otherwise open the same link again. So would one that Back had closed, opened from
        // Recents: Android sends the intent that started it once more.
        if (savedInstanceState == null && !intent.isSentAgain) {
            handleIncomingIntent(intent)
        }
        offerPageElsewhere()
        pictureInPicture.start(lifecycleScope)
        keepPrivateThingsOutOfRecents()

        val initialSettings = holder.browser.uiState.value.settings
        val settingsFlow = holder.browser.uiState.map { it.settings }.distinctUntilChanged()
        val fullscreenFlow = holder.browser.uiState.map { it.fullscreenTabId != null }.distinctUntilChanged()
        val inPrivateFlow = holder.browser.uiState.map { it.activeTab?.isPrivate == true }.distinctUntilChanged()
        val passwordsOnFlow = holder.passwords.uiState.map { it.isOn }.distinctUntilChanged()

        // The interface's size is that of the context its view is made with, which the windows it
        // opens (menus, dialogs, tooltips) then have as well
        val interfaceScale = InterfaceScale(this, initialSettings.interfaceSize)
        lifecycleScope.launch {
            settingsFlow.map { it.interfaceSize }.distinctUntilChanged().collect(interfaceScale::choose)
        }

        val content = ComposeView(interfaceScale.context).apply {
            setContent {
                val settings by settingsFlow.collectAsStateWithLifecycle(initialValue = initialSettings)
                // The activity handles uiMode changes itself, so the device switching between
                // light and dark recomposes here instead of restarting the activity
                val systemIsDark = isSystemInDarkTheme()
                // Remembered, as a new ColorScheme never equals the last one and would redraw
                // everything under the theme. Changed wallpaper colours arrive as a new configuration.
                val theme = remember(
                    settings.themeMode,
                    settings.accent,
                    settings.useSystemColors,
                    systemIsDark,
                    LocalConfiguration.current
                ) { resolveTheme(this@MainActivity, settings, systemIsDark) }
                val darkTheme = theme.dark
                LaunchedEffect(settings.themeMode) { applyNightModeToWindow(settings.themeMode) }
                LaunchedEffect(darkTheme) {
                    applyWindowTheme(darkTheme)
                    holder.devTools.setDark(darkTheme)
                }

                // Keep system bar icons legible against the chrome, and let pages that honour
                // prefers-color-scheme match the browser.
                DisposableEffect(darkTheme) {
                    val style = if (darkTheme) {
                        SystemBarStyle.dark(AndroidColor.TRANSPARENT)
                    } else {
                        SystemBarStyle.light(AndroidColor.TRANSPARENT, AndroidColor.TRANSPARENT)
                    }
                    enableEdgeToEdge(statusBarStyle = style, navigationBarStyle = style)
                    blendCaptionBar(darkTheme)
                    onDispose { }
                }
                // A fullscreen page gets the screen to itself: the status and navigation bars go,
                // and come back for a moment on a swipe from the edge, or for good when it ends.
                val pageFullscreen by fullscreenFlow.collectAsStateWithLifecycle(initialValue = false)
                FullscreenWindowEffect(
                    fullscreen = pageFullscreen,
                    onEnter = {
                        val systemBars = WindowCompat.getInsetsController(window, window.decorView)
                        systemBars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                        systemBars.hide(WindowInsetsCompat.Type.systemBars())
                        requestDesktopFullscreen(enter = true)
                    },
                    onExit = {
                        WindowCompat.getInsetsController(window, window.decorView).show(WindowInsetsCompat.Type.systemBars())
                        requestDesktopFullscreen(enter = false)
                    }
                )
                LaunchedEffect(theme.pageColorScheme) {
                    engine.runtime.settings.setPreferredColorScheme(theme.pageColorScheme)
                }

                val inPrivate by inPrivateFlow.collectAsStateWithLifecycle(initialValue = false)
                RemBrowseTheme(theme.colorScheme) { PrivateTyping(inPrivate) {
                    val pageBackground = theme.pageBackground.toArgb()
                    SideEffect { pageBackgroundArgb = pageBackground }
                    val declaredSiteIcons by holder.browser.declaredSiteIcons.collectAsStateWithLifecycle()
                    CompositionLocalProvider(
                        LocalChromePointerIconClaim provides chromePointerIcon,
                        LocalDeclaredSiteIcons provides declaredSiteIcons,
                        LocalShortcuts provides shortcuts
                    ) {
                        val ownVideo by engine.videoWindow.player.collectAsStateWithLifecycle()
                        PictureInPictureLayer(video = ownVideo?.let { player -> { VideoOnItsOwn(player.session, it) } }) {
                        RemBrowseScreen(
                            browserViewModel = holder.browser,
                            extensionsViewModel = holder.extensions,
                            chrome = chrome,
                            versionName = versionLabel(BuildConfig.VERSION_NAME, UpdateChannel.fromId(BuildConfig.CHANNEL)),
                            downloadsViewModel = holder.downloads,
                            onPickLocalXpi = {
                                pickLocalXpiLauncher.launch(arrayOf("*/*"))
                            },
                            onOpenDownload = ::openDownloadedFile,
                            onOpenDownloadsFolder = ::openDownloadsFolder,
                            onCopyImage = { url, tab -> holder.imageClipboard.copyImage(url, tab.url, tab.isPrivate) },
                            onCaptureScreen = { area -> captureScreen(area) },
                            onCaptureWholePage = { tabId -> copyWholePage(tabId) },
                            onSaveScreenshot = { saveWholePage() },
                            onShowKeyboardShortcuts = ::requestShowKeyboardShortcuts,
                            onPickFiles = ::pickFilesFor,
                            onShare = ::share,
                            onShareForPage = ::shareForPage,
                            onSaveMedia = holder::saveMedia,
                            onShrinkVideo = if (pictureInPicture.isSupported) pictureInPicture::request else null,
                            pictureInPicture = pictureInPicture.isShowing,
                            updatesViewModel = holder.updates,
                            defaultBrowser = remember {
                                DefaultBrowserActions({ defaultBrowser.isRemBrowse() }, ::chooseDefaultBrowser)
                            },
                            terminalViewModel = holder.terminal,
                            syncViewModel = holder.sync,
                            translationViewModel = holder.translation,
                            passwordsViewModel = holder.passwords,
                            savedPasswordsViewModel = holder.savedPasswords,
                            readingListViewModel = holder.readingList,
                            devToolsViewModel = holder.devTools,
                            devToolsViewport = { tabId, modifier ->
                                DevToolsViewport(tabId, settings.pageRendering, pageBackground, modifier)
                            },
                            homeScreen = holder.homeScreen,
                            onFocusWebContent = { tabId ->
                                paneViewTabs.entries.firstOrNull { it.value == tabId }?.key?.requestFocus()
                            },
                            paneViewport = { tab, modifier ->
                                // A page shown another way needs another view: the choice is made
                                // once, when the view is created. A web panel lies over other pages at
                                // times, which only a texture does well
                                val isPanel = holder.browser.uiState.value.panels[tab.id] != null
                                val rendering = settings.pageRendering.takeUnless { isPanel && it == PageRendering.DIRECT }
                                    ?: PageRendering.STANDARD
                                val passwordsOn by passwordsOnFlow.collectAsStateWithLifecycle(initialValue = false)
                                val shareOfPane = LocalKeyboardShare.current
                                key(rendering) {
                                    val geckoViewHolder = remember { arrayOfNulls<GeckoView>(1) }
                                    val swipeArrow = remember { SwipeIndicatorState() }
                                    val pullArrow = remember { PullIndicatorState() }
                                    DisposableEffect(Unit) {
                                        onDispose {
                                            geckoViewHolder[0]?.let {
                                                paneViewTabs.remove(it)
                                                engine.detachView(it)
                                            }
                                        }
                                    }
                                    // The gestures' arrows are drawn over the page, inside its pane
                                    Box(modifier = modifier) {
                                        AndroidView(
                                            modifier = Modifier.fillMaxSize().keepsHearingMouse(),
                                            factory = { ctx ->
                                                PaneGeckoView(ctx, chromePointerIcon::isClaimed, swipeArrow, pullArrow).apply {
                                                    usePageRendering(rendering)
                                                    // Set once: covering again on every update would hide
                                                    // a page that has already painted.
                                                    coverUntilFirstPaint(pageBackground)
                                                    geckoViewHolder[0] = this
                                                    paneViewTabs[this] = tab.id
                                                    keyboardShare = { if (engine.isMovingOn(tab.id)) 0f else shareOfPane() }
                                                    swipeNavigation = swipeNavigationFor(this, holder.browser)
                                                    pullAction = pullActionFor(this, holder.browser)
                                                    // As a press does
                                                    onAccessibilityClick = { paneViewTabs[this]?.let(holder.browser::showTab) }
                                                    engine.attachSessionToView(tab.id, this)
                                                }
                                            },
                                            update = { view ->
                                                geckoViewHolder[0] = view
                                                paneViewTabs[view] = tab.id
                                                engine.attachSessionToView(tab.id, view)
                                                // With both, two lists would come up for one field
                                                view.setAutofillEnabled(!passwordsOn)
                                            }
                                        )
                                        SwipeNavigationIndicator(swipeArrow, Modifier.matchParentSize())
                                        PullToReloadIndicator(pullArrow, Modifier.matchParentSize())
                                    }
                                }
                            },
                            extensionPopupContent = { modifier ->
                                val popupViewHolder = remember { arrayOfNulls<GeckoView>(1) }
                                DisposableEffect(Unit) {
                                    onDispose {
                                        popupViewHolder[0]?.releaseSession()
                                    }
                                }
                                AndroidView(
                                    modifier = modifier,
                                    factory = { ctx ->
                                        PaneGeckoView(ctx).apply {
                                            // Always a texture: the popup's window fades in and
                                            // has rounded corners of its own
                                            usePageRendering(
                                                if (settings.pageRendering == PageRendering.LEGACY) {
                                                    PageRendering.LEGACY
                                                } else {
                                                    PageRendering.STANDARD
                                                }
                                            )
                                            coverUntilFirstPaint(pageBackground)
                                            popupViewHolder[0] = this
                                            extensionManager.getPopupGeckoSession()?.let { setSession(it) }
                                        }
                                    },
                                    update = { view ->
                                        val session = extensionManager.getPopupGeckoSession()
                                        if (session != null && view.session !== session) {
                                            view.releaseSession()
                                            view.setSession(session)
                                        }
                                    }
                                )
                            }
                        )
                        }
                    }
                } }
            }
        }
        // The window's content sits in a layout that reads the browser's shortcuts before the
        // keyboard app (input method) sees them: see BrowserKeys.windowContent
        setContentView(keys.windowContent(interfaceScale.host(content)) { currentFocus })
    }

    /** The developer tools open for [tabId]'s page. They are a page as well, the engine's own. */
    @Composable
    private fun DevToolsViewport(tabId: String, rendering: PageRendering, background: Int, modifier: Modifier) {
        val tools = holder.engine.devTools
        val keyboard = LocalPaneKeyboard.current
        // Always a texture, which screenshots of the window have in them as it is
        val textured = if (rendering == PageRendering.LEGACY) rendering else PageRendering.STANDARD
        key(textured) {
            val shown = remember { arrayOfNulls<PaneGeckoView>(1) }
            DisposableEffect(keyboard) {
                val take: () -> Unit = { shown[0]?.requestFocus() }
                keyboard?.taker = take
                onDispose {
                    if (keyboard?.taker === take) keyboard.taker = null
                    shown[0]?.let(tools::detach)
                }
            }
            AndroidView(
                modifier = modifier.keepsHearingMouse(),
                factory = { ctx ->
                    PaneGeckoView(ctx, chromePointerIcon::isClaimed).apply {
                        takesCode = true
                        usePageRendering(textured)
                        coverUntilFirstPaint(background)
                        // What is typed there is code, nothing for a password app to fill in or keep
                        setAutofillEnabled(false)
                        // As a press does
                        onAccessibilityClick = { holder.browser.selectTab(tabId) }
                        shown[0] = this
                    }
                },
                update = { view -> tools.attach(tabId, view) }
            )
        }
    }

    /**
     * Tells Android which mode the app is in, so it starts RemBrowse, its launch screen and its
     * window in that mode, and the platform's own pieces (text selection toolbar, autofill)
     * match. Android keeps the choice between launches; it is set again at every start to follow
     * the saved setting. When the mode changes, the configuration changes with it.
     */
    private fun applyNightModeToWindow(mode: ThemeMode) {
        runCatching { getSystemService(UiModeManager::class.java)?.setApplicationNightMode(mode.applicationNightMode) }
            .onFailure { Log.w(TAG, "Couldn't set the app's night mode", it) }
    }

    /**
     * In a desktop window (a Googlebook), the window's header (the caption bar with its close,
     * maximise and minimise buttons) is drawn over the window rather than in a colour of its own,
     * so the chrome's colour runs up through it and the window reads as one surface, as Chrome's
     * does; its buttons are tinted for a light or a dark theme. The content already stays below
     * it (safeDrawingPadding includes the caption bar), and the system still drags and resizes
     * the window from the header.
     */
    private fun blendCaptionBar(darkTheme: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        val transparent = WindowInsetsController.APPEARANCE_TRANSPARENT_CAPTION_BAR_BACKGROUND
        val lightCaption = WindowInsetsController.APPEARANCE_LIGHT_CAPTION_BARS
        window.insetsController?.setSystemBarsAppearance(
            transparent or (if (darkTheme) 0 else lightCaption),
            transparent or lightCaption
        )
    }

    /**
     * In a desktop window (a Googlebook), hiding the system bars leaves the window its size, so a
     * fullscreen video would only fill the window. Android 15 lets an app in such a window ask
     * for the whole screen, as Chrome does for fullscreen video, and give it back afterwards.
     */
    private fun requestDesktopFullscreen(enter: Boolean) {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.VANILLA_ICE_CREAM) return
        if (enter) {
            // Only a freeform (desktop) window can be made fullscreen this way
            if (!isInMultiWindowMode) return
            desktopFullscreenRequested = true
            runCatching { requestFullscreenMode(FULLSCREEN_MODE_REQUEST_ENTER, null) }
                .onFailure { Log.w(TAG, "Couldn't make the window fullscreen", it) }
        } else if (desktopFullscreenRequested) {
            // The window is no longer in multi-window mode while fullscreen, so this is tracked
            desktopFullscreenRequested = false
            runCatching { requestFullscreenMode(FULLSCREEN_MODE_REQUEST_EXIT, null) }
                .onFailure { Log.w(TAG, "Couldn't restore the window", it) }
        }
    }

    /** Has Android ask whether RemBrowse may be the default browser. */
    private fun chooseDefaultBrowser() {
        val question = defaultBrowser.question() ?: return openDefaultBrowserSettings()
        askedForDefaultAt = SystemClock.elapsedRealtime()
        try {
            defaultBrowserLauncher.launch(question)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "This device doesn't ask for the default browser", e)
            openDefaultBrowserSettings()
        }
    }

    private fun openDefaultBrowserSettings() {
        try {
            startActivity(defaultBrowser.settings())
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "This device has no settings for default apps", e)
        }
    }

    /** Hands a page or a link to another app of the user's choice. */
    private fun share(content: SharedContent) {
        try {
            startActivity(holder.shareSheet.intentFor(content))
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "This device has no share sheet", e)
        }
    }

    /** A page's own Share button: as [share], and the page hears whether an app was chosen. */
    private fun shareForPage(prompt: PagePrompt.Share) {
        val sheet = holder.shareSheet.intentFor(prompt) ?: return
        try {
            pageShareLauncher.launch(sheet)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "This device has no share sheet", e)
            holder.shareSheet.onSheetFailed()
        }
    }

    /** Opens the system file picker for a page's upload button, unless it is already open. */
    private fun pickFilesFor(prompt: PagePrompt.FilePicker) {
        if (holder.filePickerPromptId == prompt.id) return
        holder.filePickerPromptId = prompt.id
        val types = prompt.mimeTypes.toTypedArray()
        try {
            if (prompt.multiple) pickFilesLauncher.launch(types) else pickOneFileLauncher.launch(types)
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "No app can pick files", e)
            onFilesPicked(emptyList())
        }
    }

    /** Answers the open upload request with what was picked; nothing picked cancels it. */
    private fun onFilesPicked(uris: List<Uri>) {
        val promptId = holder.filePickerPromptId ?: return
        holder.filePickerPromptId = null
        val browser = holder.browser
        // The page may have withdrawn the request (navigated away) while the picker was open
        val prompt = browser.uiState.value.pendingPrompts.firstOrNull { it.id == promptId } as? PagePrompt.FilePicker
            ?: return
        if (uris.isEmpty()) prompt.onDismiss() else prompt.onResult(uris.map(Uri::toString))
        browser.resolvePrompt(promptId)
    }

    /** Stands for this window in what outlives it, without holding on to it. */
    private val windowToken = Any()

    override fun onStart() {
        super.onStart()
        holder.browser.setWindowShown(true)
        holder.mediaPlayback.setWindowShown(true)
        holder.keepAlive.setWindowShown(true, windowToken)
        holder.sync.setWindowShown(true)
        holder.translation.setWindowShown(true)
        holder.passwords.onWindowShown()
        holder.savedPasswords.onWindowShown()
        // Only a window on screen can show the system's permission dialog
        holder.androidPermissions.attach(launchAndroidPermissions)
        holder.screenLock.attach(this)
    }

    // Gecko only pauses a page when its view's surface goes, and a TextureView's survives the
    // window being minimised; without this the pages on screen would keep running unseen.
    // Unless Settings keeps them running: then the service is started while Android still
    // allows it (shortly after the window leaves the screen).
    override fun onStop() {
        super.onStop()
        holder.browser.setWindowShown(false)
        holder.translation.setWindowShown(false)
        // Being re-created is not leaving the screen
        if (!isChangingConfigurations) {
            holder.keepAlive.setWindowShown(false, windowToken)
            holder.mediaPlayback.setWindowShown(false)
            holder.sync.setWindowShown(false)
            holder.savedPasswords.onWindowGone()
        }
        holder.androidPermissions.detach(launchAndroidPermissions)
        holder.screenLock.detach(this)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        // Looked at each time: which app fills in passwords, if any, is chosen in Android's settings
        if (hasFocus) holder.passwords.setAutofillApp(getSystemService(AutofillManager::class.java)?.isEnabled == true)
    }

    override fun onResume() {
        super.onResume()
        // Back from the screen that lets RemBrowse install apps: finish a waiting update
        holder.updates.onResumed()
    }

    /**
     * Android keeps a picture of the window for its Recents screen: not while a private tab is open,
     * on screen or listed, nor while the sites and user names of saved passwords are on show.
     */
    private fun keepPrivateThingsOutOfRecents() {
        lifecycleScope.launch {
            combine(
                holder.browser.uiState.map { it.hasPrivateTabs },
                holder.passwords.uiState.map { it.showsLogins },
                holder.savedPasswords.uiState.map { it.isOnScreen }
            ) { privateTabs, onPage, inSettings -> privateTabs || onPage || inSettings }
                .distinctUntilChanged()
                .collect { hide -> setRecentsScreenshotEnabled(!hide) }
        }
    }

    /** Has Android offer the web page in front on the user's other devices (see [PageHandoff]). */
    private fun offerPageElsewhere() {
        if (!PageHandoff.isSupported) return
        lifecycleScope.launch {
            holder.browser.uiState.map { it.pageToContinue != null }.distinctUntilChanged().collect { hasPage ->
                setHandoffEnabled(hasPage, PageHandoff.params())
            }
        }
    }

    @RequiresApi(37)
    override fun onHandoffActivityDataRequested(requestInfo: HandoffActivityDataRequestInfo): HandoffActivityData =
        PageHandoff.dataFor(componentName, holder.browser.uiState.value.pageToContinue)

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIncomingIntent(intent)
    }

    // Touchpad clicks reach the whole window as mouse clicks, and resting fingers mid-scroll are
    // never a press (see WindowTouchpadInput). Created on first use: it needs the display.
    private val touchpad by lazy { WindowTouchpadInput(this) }

    private val shortcuts get() = (application as RemBrowseApplication).shortcuts

    /** The browser's shortcuts in the system's Keyboard Shortcuts sheet (Meta+/). */
    override fun onProvideKeyboardShortcuts(data: MutableList<KeyboardShortcutGroup>?, menu: Menu?, deviceId: Int) {
        super.onProvideKeyboardShortcuts(data, menu, deviceId)
        // With a terminal focused the shell keeps most keys (Ctrl+R, Ctrl+L, Alt+arrows...): the
        // sheet lists the keys that reach the browser there. Asked the same way as the shortcuts
        // themselves, so the sheet shows the keys that work right now.
        data?.addAll(
            keyboardShortcutGroups(
                inTerminal = keys.terminalHasKeyboard(currentFocus),
                inDevTools = keys.devToolsHaveKeyboard(currentFocus),
                table = shortcuts.table
            )
        )
    }

    override fun dispatchTouchEvent(event: MotionEvent): Boolean =
        touchpad.dispatchTouchEvent(event) { super.dispatchTouchEvent(it) }

    override fun dispatchGenericMotionEvent(event: MotionEvent): Boolean =
        WindowTouchpadInput.dispatchGenericMotionEvent(event) { super.dispatchGenericMotionEvent(it) }

    /**
     * The browser's shortcuts and the keys it takes before a page or the keyboard app (see
     * [BrowserKeys]), made from the session on first use. MainActivityInputTest gives its own
     * ([useKeys]) to run the activity's dispatchKeyEvent without the engine.
     */
    private var browserKeys: BrowserKeys? = null
    private val keys: BrowserKeys
        get() = browserKeys ?: BrowserKeys(
            browser = holder.browser,
            chrome = chrome,
            onZoomTerminal = holder.terminal::zoomText,
            passwords = holder.passwords,
            devTools = DevToolsCommands(holder.browser, holder.devTools, chrome),
            shortcuts = shortcuts
        ).also { browserKeys = it }

    @VisibleForTesting
    internal fun useKeys(keys: BrowserKeys) {
        browserKeys = keys
    }

    // Shortcuts are read here, before the focused view, so they also work while a web page has
    // focus. Lint flags the override as a restricted API although it is a public Activity hook.
    @SuppressLint("RestrictedApi")
    override fun dispatchKeyEvent(event: KeyEvent): Boolean =
        // Media keys go to what plays, whichever page or field has the keyboard
        (KeyEvent.isMediaSessionKey(event.keyCode) && (application as RemBrowseApplication).onMediaKey(event)) ||
            keys.dispatchKeyEvent(event, currentFocus) { super.dispatchKeyEvent(it) }

    /**
     * Copies [area] of the window (the screenshot overlay already gone) to the clipboard as a PNG,
     * and reports it with a small picture for the notice. Pages shown behind the window (Direct
     * page rendering) are filled in from the engine (see [WindowScreenshot]).
     *
     * Runs in the screen's coroutine, which gives up after a while and cancels it: a cancelled
     * screenshot frees its pictures and never reaches the clipboard, however late it finishes.
     * Running out of memory for the pictures is a failed screenshot, not a crash.
     */
    private suspend fun captureScreen(area: PxRect): ScreenshotResult {
        // Its copy takes the whole page's place on the clipboard, and its file
        wholePageFile = null
        val settings = holder.browser.uiState.value.settings
        val pages = if (settings.pageRendering == PageRendering.DIRECT) {
            paneViewTabs.keys.toList().mapNotNull { it.asPageLayer() }
        } else {
            emptyList()
        }
        // What a pane shows before its page paints, for a page that can't be captured
        val holeColor = pageBackgroundArgb
        val thumbnailHeight = (SCREENSHOT_THUMBNAIL_DP * resources.displayMetrics.density).roundToInt()
        // This screenshot's own job: once it is cancelled, nothing of it goes on the clipboard
        val job = currentCoroutineContext().job
        var shot: Bitmap? = null
        var thumbnail: Bitmap? = null
        var copied = false
        return try {
            val taken = WindowScreenshot(window).capture(area, pages, holeColor).also { shot = it }
            val png = withContext(Dispatchers.Default) {
                thumbnail = thumbnailOf(taken, thumbnailHeight)
                val encoded = ByteArrayOutputStream()
                // False when the PNG couldn't be made whole: never copied half-made
                check(taken.compress(Bitmap.CompressFormat.PNG, 100, encoded)) { "The screenshot couldn't be encoded" }
                encoded.toByteArray()
            }
            copied = suspendCancellableCoroutine { continuation ->
                holder.screenshotClipboard.copyScreenshot(png, stillWanted = { job.isActive }) { file ->
                    if (continuation.isActive) continuation.resume(file != null)
                }
            }
            val picture = thumbnail
            if (copied && picture != null) {
                ScreenshotResult.Copied(picture.asImageBitmap(), taken.width, taken.height)
            } else {
                ScreenshotResult.Failed
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "Not enough memory for a screenshot", e)
            ScreenshotResult.Failed
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't take a screenshot", e)
            ScreenshotResult.Failed
        } finally {
            shot?.recycle()
            // The notice keeps the small picture of a screenshot that was copied
            if (!copied) thumbnail?.recycle()
        }
    }

    /** The clipboard file of the whole page last copied, which the notice's Save puts in Downloads. */
    private var wholePageFile: Uri? = null

    /**
     * Copies the whole page shown in [tabId], scrolled-out parts included, to the clipboard as a
     * PNG, as [captureScreen] does for part of the window, and keeps its file's address for the
     * notice's Save. The engine draws the page itself ([captureWholePage]), no larger than
     * the device has memory to spare for right now ([CaptureGeometry.wholePageMaxPixels]): a page
     * over that is taken smaller, and one too long even so is refused before anything is drawn:
     * as too long, or as too much for the memory free right now when that is what rules it out.
     * Running out of memory for it all the same is refused as that too, never a crash.
     * The PNG, written straight into the clipboard's file, and the notice's picture (the top of
     * the page) are made off the main thread.
     *
     * Cancelled (given up on, or the notice's Cancel), it frees its pictures and never reaches the
     * clipboard, however late the engine answers.
     */
    private suspend fun copyWholePage(tabId: String): ScreenshotResult {
        wholePageFile = null
        val view = paneViewTabs.entries.firstOrNull { it.value == tabId }?.key ?: return ScreenshotResult.Failed
        val thumbnailHeight = (SCREENSHOT_THUMBNAIL_DP * resources.displayMetrics.density).roundToInt()
        val job = currentCoroutineContext().job
        var page: Bitmap? = null
        var thumbnail: Bitmap? = null
        var pending: File? = null
        var file: Uri? = null
        return try {
            val memory = ActivityManager.MemoryInfo().also { getSystemService(ActivityManager::class.java).getMemoryInfo(it) }
            val maxPixels = CaptureGeometry.wholePageMaxPixels(memory.availMem, memory.threshold)
            val taken = when (val shot = view.captureWholePage(maxPixels)) {
                is WholePageShot.Taken -> shot.picture.also { page = it }
                WholePageShot.TooLong -> return ScreenshotResult.TooLong
                WholePageShot.LowMemory -> return ScreenshotResult.LowMemory
                WholePageShot.Failed -> return ScreenshotResult.Failed
            }
            val width = taken.width
            val height = taken.height
            // Encoded straight into a file: as a PNG in memory a long page of photos could be
            // over 100 MB, more than the app may hold. A PNG that can't be made whole (no room
            // for it, say) is a failed screenshot, never a broken file on the clipboard.
            val png = withContext(Dispatchers.IO) {
                thumbnail = topOfPageThumbnail(taken, thumbnailHeight)
                // Noted here, not after: a cancel while it is written still has it to delete
                holder.screenshotClipboard.writeScreenshot { taken.compress(Bitmap.CompressFormat.PNG, 100, it) }
                    .also { pending = it }
            }
            // Up to 256 MB: let go of before the file goes on the clipboard
            taken.recycle()
            page = null
            if (png == null) return ScreenshotResult.Failed
            file = suspendCancellableCoroutine { continuation ->
                holder.screenshotClipboard.copyScreenshot(png, stillWanted = { job.isActive }) { copied ->
                    if (continuation.isActive) continuation.resume(copied)
                }
            }
            val picture = thumbnail
            if (file != null && picture != null) {
                wholePageFile = file
                ScreenshotResult.Copied(picture.asImageBitmap(), width, height, wholePage = true)
            } else {
                ScreenshotResult.Failed
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: OutOfMemoryError) {
            Log.w(TAG, "Not enough memory for the whole page", e)
            ScreenshotResult.LowMemory
        } catch (e: Exception) {
            Log.w(TAG, "Couldn't take the whole page", e)
            ScreenshotResult.Failed
        } finally {
            page?.recycle()
            // The notice keeps the small picture of a page that was copied
            if (file == null) thumbnail?.recycle()
            // Not there any more once it has been moved onto the clipboard
            if (file == null) pending?.delete()
        }
    }

    /**
     * The top of a whole [page] for the notice: as wide as the page and [WHOLE_PAGE_THUMBNAIL_ASPECT]
     * times wider than tall (see [CaptureGeometry.topOfPage]), scaled to at most [height] pixels high.
     */
    private fun topOfPageThumbnail(page: Bitmap, height: Int): Bitmap {
        val top = CaptureGeometry.topOfPage(page.width, page.height, WHOLE_PAGE_THUMBNAIL_ASPECT)
        val scale = minOf(1f, height.toFloat() / top.height)
        val matrix = Matrix().apply { setScale(scale, scale) }
        val picture = Bitmap.createBitmap(page, 0, 0, top.width, top.height, matrix, true)
        // A small page may come back as itself, which is recycled once encoded
        return if (picture === page) page.copy(Bitmap.Config.ARGB_8888, false) else picture
    }

    /**
     * Puts the whole page last copied in Downloads (the notice's Save), from its file on the
     * clipboard, named after when it is saved. Once something else has been copied that file is
     * gone, and nothing is saved.
     */
    private suspend fun saveWholePage(): ScreenshotResult {
        val source = wholePageFile ?: return ScreenshotResult.NotSaved
        val name = "Screenshot ${LocalDateTime.now().format(SCREENSHOT_FILE_TIME)}.png"
        return withContext(Dispatchers.IO) {
            var target: DownloadTarget? = null
            try {
                val input = contentResolver.openInputStream(source) ?: throw IOException("The screenshot's file is gone")
                input.use {
                    val created = AndroidDownloadStorage(applicationContext).create(name, "image/png").also { target = it }
                    created.openOutput().use { output -> input.copyTo(output) }
                    created.commit()
                    ScreenshotResult.Saved(created.fileName)
                }
            } catch (e: CancellationException) {
                target?.discard()
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Couldn't save the whole page in Downloads", e)
                target?.discard()
                ScreenshotResult.NotSaved
            }
        }
    }

    /**
     * A small copy of [shot] for the notice, its shape kept: at most [height] pixels high and four
     * times that wide, and never larger than the screenshot itself.
     */
    private fun thumbnailOf(shot: Bitmap, height: Int): Bitmap {
        val scale = minOf(1f, height.toFloat() / shot.height, height * 4f / shot.width)
        val width = (shot.width * scale).roundToInt().coerceAtLeast(1)
        val scaledHeight = (shot.height * scale).roundToInt().coerceAtLeast(1)
        return Bitmap.createScaledBitmap(shot, width, scaledHeight, true)
    }

    /** Hands a finished download to whichever app can show it. False when none can. */
    private fun openDownloadedFile(item: DownloadItem): Boolean {
        val uri = item.contentUri?.let(Uri::parse) ?: return false
        val view = Intent(Intent.ACTION_VIEW)
            // The type comes from the saved file's own extension, not from what the server claimed
            .setDataAndType(uri, AndroidDownloadStorage.mimeTypeFor(item.fileName))
            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
        return try {
            startActivity(view)
            true
        } catch (_: ActivityNotFoundException) {
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "Not allowed to open the downloaded file", e)
            false
        }
    }

    /** The toolbar for selected text has gone, a page's, a field's or a terminal's: Copy in it was tapped, perhaps. */
    override fun onActionModeFinished(mode: ActionMode?) {
        super.onActionModeFinished(mode)
        GoneFromPanes.note()
    }

    private fun openDownloadsFolder() {
        try {
            startActivity(Intent(DownloadManager.ACTION_VIEW_DOWNLOADS))
        } catch (_: ActivityNotFoundException) {
            holder.downloads.reportMessage("This device has no app for browsing downloaded files.")
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == AndroidMediaOutput.ACTION_SHOW_TAB) {
            intent.getStringExtra(AndroidMediaOutput.EXTRA_TAB_ID)?.let { tabId -> showFromOutside { showTab(tabId) } }
            return
        }
        if (intent?.action == GeckoSiteNotifications.ACTION_OPEN) {
            openSiteNotification(intent)
            return
        }
        if (intent?.action == Intent.ACTION_SEND) {
            // Another app's extras: whatever is in there, it must not end RemBrowse
            val text = runCatching { intent.getCharSequenceExtra(Intent.EXTRA_TEXT)?.toString() }.getOrNull()
            if (text != null) showFromOutside { openShared(text) }
            return
        }
        PageHandoff.urlIn(intent)?.let { page ->
            showFromOutside { openNewTab(url = page) }
            return
        }
        HomeScreenShortcuts.urlIn(intent)?.let { page ->
            showFromOutside { showTabForPage(page) }
            return
        }
        if (intent?.action != Intent.ACTION_VIEW) return
        val dataUrl = intent.dataString?.trim().orEmpty()
        // Any app can send this activity a VIEW intent. Only ordinary web links are accepted;
        // file:, javascript:, about: or extension URLs from outside are ignored.
        if (UrlResolver.isWebUrl(dataUrl)) {
            showFromOutside { openNewTab(url = dataUrl) }
        } else if (dataUrl.isNotEmpty()) {
            Log.w(TAG, "Ignored VIEW intent with a non-web URL scheme")
        }
    }

    /** Shows a page from outside with [show], which gives the tab it is in. With none (null) all stays as it is. */
    private fun showFromOutside(show: BrowserViewModel.() -> String?) {
        if (holder.browser.show() != null) chrome.makeWayForPage()
    }

    /**
     * A site notification, or one of its buttons, was tapped, which brought the window forward:
     * the tab with its site comes to the front (see [BrowserViewModel.showTabForSite]), and then
     * the page handles the click as it would on a desktop (Telegram opens the chat), told which
     * button it was (`event.action`). The page must be showing first, since its handler may only
     * switch what it shows. After a restart the notification is no longer live, and its page is
     * just shown. An add-on's has no page: what opens for it comes to the front by itself.
     */
    private fun openSiteNotification(intent: Intent) {
        val tap = GeckoSiteNotifications.takeTapOf(this, intent)
        val page = tap?.notification?.source ?: GeckoSiteNotifications.sourceOf(intent)
        if (page != null) showFromOutside { showTabForSite(page) } else if (tap != null) chrome.makeWayForPage()
        tap?.let {
            runCatching {
                val action = it.action
                if (action != null) it.notification.click(action) else it.notification.click()
            }.onFailure { error -> Log.w(TAG, "Couldn't pass a notification's click to its page", error) }
        }
    }
}

/**
 * Whether Android sends this intent once more, to open a window from Recents that had been closed.
 * What it asks for was done when it first came: the user may have closed that page since.
 */
internal val Intent?.isSentAgain: Boolean
    get() = this != null && flags and Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY != 0

/** The page view of a video shown by itself (see GeckoVideoWindow). A texture, which shrinks with its window. */
@Composable
private fun VideoOnItsOwn(session: GeckoSession, modifier: Modifier) {
    key(session) {
        AndroidView(
            modifier = modifier,
            factory = { context ->
                PaneGeckoView(context).apply {
                    usePageRendering(PageRendering.STANDARD)
                    coverUntilFirstPaint(AndroidColor.BLACK)
                    setSession(session)
                }
            },
            onRelease = { it.releaseSession() }
        )
    }
}
