package com.rembrowser.rembrowse.engine

import com.rembrowser.rembrowse.model.AddonUpdateResult
import com.rembrowser.rembrowse.model.AddonUpdateTarget
import com.rembrowser.rembrowse.model.DeclaredSiteIcon
import com.rembrowser.rembrowse.model.DownloadRequest
import com.rembrowser.rembrowse.model.ExtensionInstallPrompt
import com.rembrowser.rembrowse.model.ExtensionPopupState
import com.rembrowser.rembrowse.model.InstalledExtension
import com.rembrowser.rembrowse.model.MediaCommand
import com.rembrowser.rembrowse.model.PageContextMenu
import com.rembrowser.rembrowse.model.PagePrompt
import com.rembrowser.rembrowse.model.PermissionAnswer
import com.rembrowser.rembrowse.model.SitePermissionEntry
import com.rembrowser.rembrowse.model.SitePermissionKind
import com.rembrowser.rembrowse.model.SitePermissionState
import com.rembrowser.rembrowse.model.TabMedia
import com.rembrowser.rembrowse.model.ReaderState
import com.rembrowser.rembrowse.model.ReaderStyle
import com.rembrowser.rembrowse.model.ZoomChange
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.flow.StateFlow

data class SessionNavigationUpdate(
    /** The page the tab is on now; with [isPageStart] only the one it started to load. */
    val url: String? = null,
    /** Blank for a page that has just come and not said its title yet. */
    val title: String? = null,
    val isLoading: Boolean? = null,
    val progress: Int? = null,
    val canGoBack: Boolean? = null,
    val canGoForward: Boolean? = null,
    val isSecure: Boolean? = null,
    val crashed: Boolean? = null,
    /**
     * A new document started loading (as opposed to an in-page navigation). It may never come: the
     * page on screen stays until it does. Without a [url] it is the blank page a new engine
     * window starts on, which is not where the tab is going.
     */
    val isPageStart: Boolean = false,
    /**
     * No page has just come: [url] is only what to say of the tab. It is still on that page,
     * though the user sent it elsewhere (a file came instead of a page, no page came at all, or
     * the user chose to stay), or that is where the user's Back or Forward is taking it.
     */
    val isAddressOnly: Boolean = false
)

/**
 * What a find in page turned up for [query]. [current] is the selected match, counted from 1;
 * [total] is how many there are, or -1 when there are more than the engine counts (1,000).
 * Both are 0 when nothing matched.
 */
data class FindResult(val query: String, val found: Boolean, val current: Int, val total: Int)

/**
 * A page's request for site permissions, as the engine hands it to the browser. The engine has
 * already answered what never needs the user (autoplay, persistent storage, screen capture and the
 * like) and looked up in [stored] what is remembered for the site, so the browser can decide
 * whether to ask at all.
 *
 * The page waits until the first call to [answer]; later calls are ignored. What each answer does:
 * - ALLOW grants the request and remembers ALLOW for each of [kinds] not in [stored];
 * - ALLOW_ONCE grants it and remembers nothing;
 * - BLOCK refuses it and remembers BLOCK for each of [kinds] not in [stored];
 * - DISMISS refuses it and leaves every remembered decision as it was.
 */
class SitePermissionAsk(
    val id: String,
    val tabId: String,
    /**
     * The site the decision belongs to, as scheme://host[:port]: always the page in the tab's
     * address bar, also when a frame inside it asked (as in Chrome).
     */
    val origin: String,
    val kinds: Set<SitePermissionKind>,
    /**
     * For STORAGE_ACCESS, the embedded site that wants its cookies, as Gecko grants it: its scheme
     * and registrable domain (see `SiteOrigins.siteOf`). Otherwise null.
     */
    val embeddedOrigin: String? = null,
    /** The decisions already remembered for [origin], for those of [kinds] that have one. */
    val stored: Map<SitePermissionKind, SitePermissionState> = emptyMap(),
    private val onAnswer: (PermissionAnswer) -> Unit
) {
    private val answered = AtomicBoolean(false)

    val isAnswered: Boolean
        get() = answered.get()

    fun answer(answer: PermissionAnswer) {
        if (answered.compareAndSet(false, true)) onAnswer(answer)
    }
}

/**
 * A link the user clicked on a page whose links open beside it ([BrowserEngine.setLinksBeside]).
 * Nothing has come of the click yet, and the page doesn't know of it. The first answer counts, and
 * one has to come: a tab goes to it ([BrowserSessionHandle.follow]), or the page has its click back.
 */
class ClickedLink(
    /** Where it leads: always a web address (http or https). */
    val url: String,
    private val onAnswer: (window: String?) -> Unit
) {
    private val answered = AtomicBoolean(false)

    /** The engine itself loads the page in its window [name], as it would have for a link followed there. */
    internal fun openIn(name: String) = answer(name)

    /** The page is seen to without the engine's help. */
    fun taken() = answer("")

    /** The click does what it would have done. */
    fun leaveToPage() = answer(null)

    private fun answer(window: String?) {
        if (answered.compareAndSet(false, true)) onAnswer(window)
    }
}

interface SessionEventListener {
    fun onSessionUpdated(tabId: String, update: SessionNavigationUpdate)

    /**
     * Content (or an extension) asked for a new tab. The listener must create the tab's session
     * with [BrowserEngine.createSession] before returning, so the engine can hand that session
     * back to the page that opened it and keep `window.opener` working. The tab is private when
     * its opener is, or when [isPrivate] says so (an extension's tab has no opener).
     */
    fun onNewTabRequested(url: String, openerTabId: String?, isPrivate: Boolean = false)

    fun onPromptRequested(prompt: PagePrompt) {}

    /** The page withdrew a prompt (for example by navigating away) before the user answered. */
    fun onPromptDismissed(promptId: String)

    /**
     * A page offered a file to save. The receiver owns [DownloadRequest.body] from here on and
     * must close it, whether or not the file is kept.
     */
    fun onDownloadRequested(request: DownloadRequest) {}

    /** The page in [tabId] asked to fill the screen (a video's fullscreen button), or left it. */
    fun onFullScreenChanged(tabId: String, fullScreen: Boolean) {}

    /** The page in [tabId] started or stopped using the camera or microphone (a call, a recording). */
    fun onRecordingChanged(tabId: String, recording: Boolean) {}

    /** What the page in [tabId] plays that can be controlled has changed, or, as null, is gone. */
    fun onMediaChanged(tabId: String, media: TabMedia?) {}

    /**
     * Which of CAMERA and MICROPHONE the page in [tabId] is capturing now (none when it stopped),
     * and the origin of that page as the tab last committed to it (null if unknown): the site
     * whose decision the capture runs on. Reported together with [onRecordingChanged].
     */
    fun onCaptureDevicesChanged(tabId: String, devices: Set<SitePermissionKind>, pageOrigin: String?) {}

    /**
     * Remembered site permission decisions changed other than as answered: an Allow did not take
     * because Android refused the app the device, say. A list of them should be read again.
     */
    fun onSitePermissionsChanged() {}

    /** A right click on a page, which the page left to the browser, asks for [menu]. */
    fun onContextMenuRequested(menu: PageContextMenu) {}

    /**
     * A Ctrl+click or middle click on a link in [tabId]'s page, which the page left to the
     * browser, asks for [url] in a new tab: in front when [inForeground] (Shift was held too),
     * otherwise in the background. [url] is always a web address (http or https).
     */
    fun onOpenLinkRequested(tabId: String, url: String, inForeground: Boolean) {}

    /**
     * Whether a link to [url], clicked on [tabId]'s page, is to leave it: it then comes as
     * [onOpenLinkRequested], in front, and the page stays where it is. Only a web panel sends links
     * away. Asked before the load begins, also for what the site itself does, which always goes on.
     */
    fun leavesByLink(tabId: String, url: String): Boolean = false

    /** A plain click, a tap or Enter on [link] in [tabId], one of the tabs of [BrowserEngine.setLinksBeside]. */
    fun onLinkClicked(tabId: String, link: ClickedLink) {
        link.leaveToPage()
    }

    /** Ctrl and the mouse wheel over [tabId]'s page, which left it to the browser, ask for [change]. */
    fun onZoomRequested(tabId: String, change: ZoomChange) {}

    /** What the reader view can do with [tabId]'s page changed to [state]. */
    fun onReaderChanged(tabId: String, state: ReaderState) {}

    /** The reader was asked for in [tabId], but its page has no article after all. */
    fun onReaderFailed(tabId: String) {}

    /**
     * The page at [pageUrl], in [tabId], names [icons] for itself (`<link rel="icon">` and
     * `apple-touch-icon`): raster icons at addresses the icon client may fetch, never empty.
     */
    fun onSiteIconsDeclared(tabId: String, pageUrl: String, icons: List<DeclaredSiteIcon>) {}

    /**
     * The page in [tabId] was laid out for printing as the PDF at [pdfPath]: the Print command,
     * or, when [requestedByPage], the page's own `window.print()`. The receiver owns the file
     * from here on and must delete it when done.
     */
    fun onPrintReady(tabId: String, pdfPath: String, documentName: String, requestedByPage: Boolean = false) {
        java.io.File(pdfPath).delete()
    }

    /**
     * The page in [tabId] called `window.close()`, and the engine allows it (it closes only
     * windows opened by script, such as a "Sign in with Google" popup once it is done).
     */
    fun onCloseRequested(tabId: String) {}

    /**
     * A page asked for site permissions. The receiver must answer [ask], at once or once the user
     * has: until then the page waits. Without a receiver, nothing is granted.
     */
    fun onPermissionRequested(ask: SitePermissionAsk) {
        ask.answer(PermissionAnswer.DISMISS)
    }

    /** The engine answered request [askId] itself, as DISMISS, because the page or tab that asked went away. */
    fun onPermissionRequestWithdrawn(askId: String) {}

    /** [tabId]'s developer tools want to be seen: a script has stopped at a breakpoint, say. */
    fun onDevToolsAttention(tabId: String) {}
}

interface BrowserSessionHandle {
    val tabId: String
    fun loadUrl(url: String)

    /**
     * Has the tab go to [link], which was clicked in another one: as [loadUrl], but the site is told
     * where the click came from, so far as that page allows it.
     */
    fun follow(link: ClickedLink) {
        link.taken()
        loadUrl(link.url)
    }

    fun reload()

    /** Whether all there is of the page at the tab's address is that it couldn't be loaded. */
    val isOnErrorPage: Boolean
        get() = false

    /** Whether the title reported last is that of the page at [url]. It isn't while that page is still to come. */
    fun isTitled(url: String): Boolean = true

    /**
     * The address the page on screen was loaded from. It can have moved on within itself since, to
     * another address. Null when none is known.
     */
    val loadedFrom: String?
        get() = null

    fun stop()
    fun goBack()
    fun goForward()
    fun setDesktopMode(enabled: Boolean)
    fun setVisible(visible: Boolean)
    fun setFocusedForExtensions(focused: Boolean)

    /**
     * Offers the system's Back to the page before the browser acts on it, as Firefox and Chrome
     * do: an open `<dialog>`, a popover or anything else the page watches Back with (a
     * CloseWatcher) closes. The page answers later, on the main thread, with exactly one of the
     * two: [onHandled] when it took Back, so nothing else should happen, or [onUnhandled] when it
     * had nothing to close, the session is closed or the engine failed, so Back goes on to do what
     * it otherwise would. Without an engine that asks pages, Back is never theirs.
     */
    fun handleBack(onHandled: () -> Unit = {}, onUnhandled: () -> Unit) {
        onUnhandled()
    }

    /** Takes the page out of fullscreen, as its own exit button or Esc would. */
    fun exitFullScreen() {}

    /**
     * The page plays something that is to go on while nobody sees it: its process is to be spared
     * when memory runs short. The page itself is not made active for it (see [setVisible]).
     */
    fun setKeepsPlaying(keeps: Boolean) {}

    /** Has the page's sound or video do as told; nothing while it has none. */
    fun performMedia(command: MediaCommand) {}

    /** Opens the print dialog for the page (which can also save it as a PDF). */
    fun print() {}

    /**
     * Finds [query] on the page and highlights every match, selecting the next one after the
     * current selection, or the one before it when [backwards]. Searching for the same text
     * again moves on to the next match. [onResult] is called on the main thread, and not at all
     * when a newer search overtakes this one.
     */
    fun findInPage(query: String, backwards: Boolean, matchCase: Boolean, onResult: (FindResult) -> Unit) {}

    /** Removes the highlighting of a find in page. */
    fun clearFindInPage() {}
    fun close()
}

interface BrowserEngine {
    fun createSession(
        tabId: String,
        initialUrl: String,
        desktopMode: Boolean,
        listener: SessionEventListener,
        isPrivate: Boolean = false
    ): BrowserSessionHandle

    fun getSession(tabId: String): BrowserSessionHandle?
    fun closeSession(tabId: String)
    fun closeAll()

    /**
     * Standard tracking protection is always on. Enhanced additionally blocks known
     * fingerprinters, cryptominers and email trackers, and clears cookies left by redirect
     * trackers (bounce-tracking protection).
     */
    fun setEnhancedPrivacy(enabled: Boolean) {}

    /**
     * Only secure connections: a site without https shows a page of RemBrowse's own, from which it
     * can be let through until the browser closes. Off, http pages load as they always have.
     */
    fun setHttpsOnly(enabled: Boolean) {}

    /**
     * The address that led to [url] in [tabId]: the http one when only secure connections are
     * allowed and its https one couldn't be loaded. Opened again, it gives the same page with its
     * way on, which the https address alone would not.
     */
    fun addressAskedFor(tabId: String, url: String): String = url

    /** The tabs and web panels there are at the start: what the engine kept of any other is dropped. */
    fun onTabsRestored(tabIds: Set<String>) {}

    /**
     * Lays web pages out at [standard] percent, and those of the hosts in [sites]
     * ([com.rembrowser.rembrowse.model.PageZoom.siteOf]) at their own, from now on and in every
     * tab open. The pages see a smaller or larger window, as with a desktop browser's zoom.
     * [privateSites] come first in private tabs, and don't count in any other.
     */
    fun setPageZoom(standard: Int, sites: Map<String, Int>, privateSites: Map<String, Int> = emptyMap()) {}

    /**
     * In the tabs [tabIds], and no longer in any other, a clicked link goes to
     * [SessionEventListener.onLinkClicked] instead of being followed. Not one within the page, to a
     * file to save or clicked with a key held, nor anything the page does by itself.
     */
    fun setLinksBeside(tabIds: Set<String>) {}

    /** Shows the article of [tabId]'s page alone, in the page's place, looking like [style]. */
    fun openReader(tabId: String, style: ReaderStyle) {}

    /** Shows [tabId]'s page as it is again. */
    fun closeReader(tabId: String) {}

    /** Changes the look of every article open in the reader. */
    fun setReaderStyle(style: ReaderStyle) {}

    /** The developer tools for the pages of this engine's tabs; null when it has none. */
    val devTools: DevTools?
        get() = null

    /** Every remembered site permission decision. [onResult] is called on the main thread, possibly later. */
    fun loadSitePermissions(onResult: (List<SitePermissionEntry>) -> Unit) {
        onResult(emptyList())
    }

    /**
     * Remembers [state] for [kind] on [origin], or forgets the decision when [state] is null, so
     * the site is asked again. For STORAGE_ACCESS, [embeddedOrigin] names the embedded site; when
     * it is null the change applies to every embedded site [origin] has a decision for.
     */
    fun setSitePermission(
        origin: String,
        kind: SitePermissionKind,
        state: SitePermissionState?,
        embeddedOrigin: String? = null
    ) {}

    /** Forgets every decision remembered for [origin]. */
    fun clearSitePermissions(origin: String) {}

    /**
     * Clears the cookies and site data of [baseDomain], a registrable domain such as `x.com`
     * (see `ClearableSite`): what its pages and subdomains stored, also while embedded in other
     * sites, and what other sites stored while embedded in its pages. Site permission decisions
     * stay. [onDone] is called on the main thread: false when the engine refused to start the
     * clear (it threw, or its call failed on the app's side), true once it says it is done.
     * GeckoView 161 says done whatever happened inside Gecko: its storage controller reports
     * success even when one of Gecko's cleaners failed, and never answers at all if Gecko threw
     * before clearing, so true is not proof that everything went. Without an engine that keeps
     * site data there is nothing to clear, which counts as not done.
     */
    fun clearSiteData(baseDomain: String, onDone: (cleared: Boolean) -> Unit) {
        onDone(false)
    }

    /**
     * Clears the cookies and site data of every site, as [clearSiteData] does for one. History,
     * bookmarks, extensions and site permission decisions stay.
     */
    fun clearAllSiteData(onDone: (cleared: Boolean) -> Unit) {
        onDone(false)
    }
}

/** The user backed out of the permission prompt; not an error worth reporting. */
class ExtensionInstallCancelledException : Exception("Extension installation was cancelled")

interface ExtensionManager {
    val installedExtensions: StateFlow<List<InstalledExtension>>
    val pendingPrompt: StateFlow<ExtensionInstallPrompt?>
    val activePopup: StateFlow<ExtensionPopupState?>

    suspend fun refreshInstalled(): Result<List<InstalledExtension>>
    suspend fun installFromUri(uri: String): Result<InstalledExtension>

    /**
     * Installs one of the browser's own default extensions without showing the permission
     * review. The review is skipped only if the package really has the id [expectedId].
     */
    suspend fun installTrusted(uri: String, expectedId: String): Result<InstalledExtension>
    suspend fun setEnabled(extensionId: String, enabled: Boolean): Result<Unit>

    /** Lets [extensionId] run in private tabs, or keeps it out of them. The extension restarts. */
    suspend fun setWorksInPrivateTabs(extensionId: String, allowed: Boolean): Result<Unit>
    suspend fun uninstall(extensionId: String): Result<Unit>
    fun triggerBrowserAction(extensionId: String)
    fun dismissPopup()

    /**
     * The screen has shown the popup [sessionId] ([ExtensionPopupState.sessionId]): from now
     * on a click on its extension's button closes it. Until then such a click leaves it to
     * appear (see ExtensionPopups).
     */
    fun popupShown(sessionId: String) {}
    /**
     * Answers [prompt], the one whose dialog was answered: [allow] goes ahead;
     * [shareTechnicalData] is its checkbox for the optional technical and interaction data, when
     * it offers one. Does nothing when [prompt] is no longer the one on show, so a late answer
     * never reaches the prompt after it.
     */
    fun dismissPrompt(prompt: ExtensionInstallPrompt, allow: Boolean, shareTechnicalData: Boolean = false)

    /**
     * Every installed add-on, switched on or off, with the browser's own built-in ones marked,
     * for the update check. None by default: a manager without updates has nothing to check.
     */
    suspend fun addonUpdateTargets(): Result<List<AddonUpdateTarget>> = Result.success(emptyList())

    /**
     * Checks [extensionId] for a newer version and installs it. A new version that asks for more
     * permissions goes through the usual review, unless it is [declinedVersion], which is declined
     * again without asking. Never throws: a failure is [AddonUpdateResult.Failed].
     */
    suspend fun updateAddon(extensionId: String, declinedVersion: String? = null): AddonUpdateResult =
        AddonUpdateResult.UpToDate
}
