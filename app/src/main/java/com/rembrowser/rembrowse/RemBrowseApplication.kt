package com.rembrowser.rembrowse

import android.app.Application
import android.os.Handler
import android.os.Looper
import android.view.KeyEvent
import androidx.compose.ui.ComposeUiFlags
import androidx.compose.ui.ExperimentalComposeUiApi
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import com.rembrowser.rembrowse.data.BrowserStateRepository
import com.rembrowser.rembrowse.data.BrowsingHistoryStore
import com.rembrowser.rembrowse.data.ClosedTabStore
import com.rembrowser.rembrowse.data.DeclaredSiteIconStore
import com.rembrowser.rembrowse.data.PasswordStore
import com.rembrowser.rembrowse.data.ReadingListStore
import com.rembrowser.rembrowse.data.SharedPrefsClosedTabStore
import com.rembrowser.rembrowse.data.SharedPrefsBrowserStateRepository
import com.rembrowser.rembrowse.data.SharedPrefsBrowsingHistoryStore
import com.rembrowser.rembrowse.data.SharedPrefsDeclaredSiteIconStore
import com.rembrowser.rembrowse.data.SharedPrefsReadingListStore
import com.rembrowser.rembrowse.data.SharedPrefsShortcutStore
import com.rembrowser.rembrowse.data.SharedPrefsWebPanelStore
import com.rembrowser.rembrowse.data.WebPanelStore
import com.rembrowser.rembrowse.engine.ExtensionProcessRecovery
import com.rembrowser.rembrowse.engine.ExtensionRestarts
import com.rembrowser.rembrowse.engine.GeckoBrowserEngine
import com.rembrowser.rembrowse.engine.GeckoEngineFetch
import com.rembrowser.rembrowse.engine.GeckoLinksBeside
import com.rembrowser.rembrowse.engine.GeckoNetworkStatusSync
import com.rembrowser.rembrowse.engine.GeckoPageZoom
import com.rembrowser.rembrowse.engine.GeckoSiteNotifications
import com.rembrowser.rembrowse.engine.MediaArtwork
import com.rembrowser.rembrowse.engine.SharedPrefsExtensionRestartStore
import com.rembrowser.rembrowse.engine.iconImageLoader
import com.rembrowser.rembrowse.service.AndroidMediaOutput
import com.rembrowser.rembrowse.service.BackgroundKeepAlive
import com.rembrowser.rembrowse.service.KeepAliveService
import com.rembrowser.rembrowse.service.MediaPlayback
import com.rembrowser.rembrowse.ui.Shortcuts
import com.rembrowser.rembrowse.util.callLater
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import com.rembrowser.rembrowse.viewmodel.SyncViewModel
import com.rembrowser.rembrowse.viewmodel.TranslatedPage
import java.io.IOException
import kotlinx.coroutines.MainScope
import okhttp3.OkHttp
import org.mozilla.geckoview.GeckoRuntime

class RemBrowseApplication : Application(), SingletonImageLoader.Factory {

    // Turns extensions back on after the engine stops restarting their process (see the class)
    private val extensionProcessRecovery: ExtensionProcessRecovery = ExtensionProcessRecovery.forMainThread {
        if (runtimeOnce.isInitialized()) geckoRuntime.webExtensionController else null
    }

    private val runtimeOnce: Lazy<GeckoRuntime> = lazy {
        GeckoBrowserEngine.createRuntime(applicationContext).also { runtime ->
            // Sites' notifications become Android ones, for as long as the runtime runs; a tap
            // comes back to MainActivity
            runtime.webNotificationDelegate = GeckoSiteNotifications(applicationContext, MainActivity::class.java)
            ExtensionProcessRecovery.connect(runtime.webExtensionController, extensionProcessRecovery)
            // Since GeckoView 150 the runtime no longer starts a content process by itself, so
            // the first page would wait for one. Starting it here, while the window is still being
            // built, keeps that wait out of a cold start (emulator, launch to the first page drawn:
            // median 2.41 s with it, 2.86 s without). The runtime is first asked for on the main
            // thread, as warmUp needs.
            runtime.warmUp()
        }
    }

    val geckoRuntime: GeckoRuntime by runtimeOnce

    /**
     * What the browser keeps between launches. One of each for the process: they write in the
     * background, and a browser opened before the last one has closed must still find everything
     * that one saved. Only the newest browser, [openBrowser], writes to them.
     */
    val browserStateRepository: BrowserStateRepository by lazy { SharedPrefsBrowserStateRepository(this) }
    val browsingHistoryStore: BrowsingHistoryStore by lazy { SharedPrefsBrowsingHistoryStore(this) }
    val declaredSiteIconStore: DeclaredSiteIconStore by lazy { SharedPrefsDeclaredSiteIconStore(this) }
    val closedTabStore: ClosedTabStore by lazy { SharedPrefsClosedTabStore(this) }
    val webPanelStore: WebPanelStore by lazy { SharedPrefsWebPanelStore(this) }
    val readingListStore: ReadingListStore by lazy { SharedPrefsReadingListStore(this) }

    /** The saved passwords. One for the process too, but any browser may write to it: it reads what is there first. */
    val passwordStore: PasswordStore by lazy { PasswordStore(this) }

    /** The keys of RemBrowse's commands, with those that were chosen (see the class). One for the process: every window has the same. */
    val shortcuts: Shortcuts by lazy { Shortcuts(SharedPrefsShortcutStore(this)) }

    /** The browser opened last, until it has closed. Told when another one opens ([BrowserViewModel.handOver]). */
    var openBrowser: BrowserViewModel? = null

    /** [openBrowser]'s sync, which stops with it. */
    var openSync: SyncViewModel? = null

    /**
     * Keeps RemBrowse running in the background while SSH sessions are open, or pages are kept
     * running (see the class). One for the process, since the service it runs belongs to it.
     */
    val backgroundKeepAlive: BackgroundKeepAlive by lazy { BackgroundKeepAlive(KeepAliveService.control(this)) }

    private val mediaOutput by lazy {
        val artwork = MediaArtwork(engineFetch())
        AndroidMediaOutput(this, MainScope(), artwork::load) { mediaPlayback }
    }

    /**
     * What pages play, outside the browser's window: the media controls, playing on in the
     * background and audio focus (see the class). One for the process, as its service is.
     */
    val mediaPlayback: MediaPlayback by lazy {
        val main = Handler(Looper.getMainLooper())
        MediaPlayback(mediaOutput, after = main::callLater)
    }

    /** The extensions the engine is restarting (see the class). One for the process, as the engine is. */
    val extensionRestarts: ExtensionRestarts by lazy { ExtensionRestarts(SharedPrefsExtensionRestartStore(this)) }

    /** Sets how large pages are shown (see the class). One for the process, as the engine is. */
    val pageZoom: GeckoPageZoom by lazy { GeckoPageZoom(geckoRuntime) }

    /** Has clicked links handed over that are to open beside (see the class). One for the process, as the engine is. */
    val linksBeside: GeckoLinksBeside by lazy { GeckoLinksBeside(geckoRuntime) }

    /** The pages translated lately (see TranslationViewModel). One for the process, as the engine's cache is. */
    val translatedPages = mutableSetOf<TranslatedPage>()

    /** Gives a media key to the media controls; false when there are none. */
    fun onMediaKey(event: KeyEvent): Boolean = mediaOutput.mediaKey(event)

    override fun onCreate() {
        super.onCreate()
        // OkHttp's list of public suffixes is an Android asset read through this context. AndroidX
        // Startup hands it over too, but not before every test, and once a lookup has failed for
        // want of it the list stays unread; More's "Clear cookies and site data" is left out
        // without it (see ClearableSite)
        OkHttp.initialize(this)
        // Before anything is composed: the flags are read as input and focus events arrive
        keepComposeInputAsTested()
        // Before any window starts, so the recovery knows when one is on screen
        ExtensionProcessRecovery.watchWindows(this, extensionProcessRecovery)
        // Brings the engine back online when it is left offline after the network returned (see
        // the class). In the app's own process only: Gecko's content processes start this class too.
        if (getProcessName() == packageName) {
            GeckoNetworkStatusSync(this) { runtimeOnce.isInitialized() }.start()
        }
    }

    /**
     * The image loader for site and add-on icons, which fetches them through the engine (see
     * iconImageLoader). Coil asks for it when the first icon is shown, which only the browser's
     * window does. An icon never starts the engine: it uses the runtime the window started (before
     * anything is drawn), and fails without one. So Gecko's own processes, which start this class
     * too, can never create a runtime through it.
     */
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        iconImageLoader(context, engineFetch())

    private fun engineFetch() = GeckoEngineFetch {
        if (runtimeOnce.isInitialized()) geckoRuntime else throw IOException("The engine isn't running")
    }
}

/**
 * Holds Compose's touchpad and focus handling, where Compose still lets an app choose, to what
 * RemBrowse was built and tried with.
 *
 * Compose 1.11 (BOM 2026.06.01) switched newer touchpad and focus handling on by default, where
 * Compose 1.7 had none of it. RemBrowse's touchpad handling (TouchpadInputFilter, the two-finger
 * swipe back and forward, touchpad windows) and the focus hand-over between Compose and the page
 * and terminal views were tuned against Compose 1.7, and the new handling has not been tried on
 * a touchpad and keyboard device yet, so the switches for it were turned off here.
 *
 * Compose 1.13 (BOM 2026.11.01) removed four of those five switches and always does what they
 * turned on:
 * - ComposeUiFlags and ComposeFoundationFlags.isTrackpadGestureHandlingEnabled: Android 14+
 *   touchpad gestures (two-finger swipe, pinch) reach Compose as pan and zoom events instead
 *   of the pretend finger they arrive as. Compose 1.13 adds two refinements of that handling,
 *   isTrackpadPanHoverFixEnabled and isTrackpadPinchReinterpretationEnabled, on by default and
 *   left so. RemBrowse's own touchpad code reads Android's events: TouchpadInputFilter in the
 *   activity, before Compose; a page's view through Compose's view interop, so whether a page
 *   still gets a two-finger swipe exactly as before is for the device trial below.
 * - ComposeUiFlags.isIndirectPointerNavigationGestureDetectorEnabled: swipes on a touch
 *   navigation pad (SOURCE_TOUCH_NAVIGATION, not a laptop's touchpad) move focus.
 * - ComposeUiFlags.isOptimizedFocusEventDispatchEnabled: the newer path for sending focus
 *   changes to onFocusChanged and onFocusEvent is the only one.
 *
 * The one still there is turned off below. The focus flags that Compose leaves off
 * (isViewFocusFixEnabled, isInitialFocusOnFocusableAvailable, isFocusRestorationEnabled) are
 * left alone. Turn it back on only after trying touchpad and keyboard use on a real device (a
 * Googlebook): Tab and arrow keys through the toolbar, and focus moving into and out of a page
 * and a terminal. The same trial is what the handling Compose 1.13 always uses still needs:
 * two-finger scrolling and swipes over pages, the tab rail and lists.
 *
 * Called from [RemBrowseApplication.onCreate]; the tests call it directly.
 */
@OptIn(ExperimentalComposeUiApi::class)
internal fun keepComposeInputAsTested() {
    // A Compose view with nothing focusable of its own left out of Android's focus search, and
    // Tab handled differently between Compose and the views inside it (pages, terminals)
    ComposeUiFlags.isBypassUnfocusableComposeViewEnabled = false
}
