package com.rembrowser.rembrowse.engine

import android.net.Uri
import android.util.Log
import android.webkit.MimeTypeMap
import com.rembrowser.rembrowse.model.DownloadRequest
import com.rembrowser.rembrowse.util.DownloadFileNames
import com.rembrowser.rembrowse.util.UrlResolver
import java.text.Normalizer
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.mozilla.gecko.util.GeckoBundle
import org.mozilla.geckoview.AllowOrDeny
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSession.PromptDelegate
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.GeckoView
import org.mozilla.geckoview.SessionChannel
import org.mozilla.geckoview.engineWindowName
import org.mozilla.geckoview.openNamed

private const val TAG = "GeckoDevTools"

/**
 * Shows Firefox's developer tools, which the build adds to the engine (see app/devtools). They are
 * a page of the engine's own, with the system's full rights, that inspects the page of a tab. Each
 * tab's have a session for themselves, private when the tab is, which isn't one of the browser's
 * tabs: it goes nowhere else, and nothing but [show] opens it.
 *
 * What the page may do is decided here and not by its address. It asks for its order
 * ([DevToolsWindow.Listener.onOrderAsked]) over its session's own channel, and in a session that
 * wasn't opened here nobody answers, so that it stays empty.
 */
class GeckoDevTools internal constructor(
    private val windows: DevToolsWindows,
    /** Calls back later, unless what it returns is called before. */
    private val after: (millis: Long, block: () -> Unit) -> (() -> Unit),
    /** The page of a tab and who hears of it, loaded for this if it was put to sleep, or null when it has none. */
    private val pageOf: (tabId: String) -> InspectedPage?,
    /** Whether a tab shows a page from the web, or is about to. */
    private val isFromTheWeb: (tabId: String) -> Boolean = { true },
    /** The tools of a tab have opened or closed. */
    private val onInspected: (tabId: String, isInspected: Boolean) -> Unit = { _, _ -> },
    /** In the page of a tab something is being picked, or no longer ([DevToolsState.picksInPage]). */
    private val onPicksInPage: (tabId: String) -> Unit = {},
    /** What the engine calls the window of a page, or null when it has none any more. */
    private val nameOf: (page: GeckoSession) -> String? = { it.engineWindowName },
    /** The tools of a private tab are gone, and with them their private session. */
    private val onPrivateWindowClosed: () -> Unit = {}
) : DevTools {

    internal class InspectedPage(val session: GeckoSession, val listener: SessionEventListener)

    private val _open = MutableStateFlow<Map<String, DevToolsState>>(emptyMap())
    override val open: StateFlow<Map<String, DevToolsState>> = _open.asStateFlow()

    private val tools = mutableMapOf<String, Tools>()

    /** Those closed for the user, whose page is still letting go. */
    private val leaving = mutableSetOf<Tools>()

    /** The view made for the tools of each tab that shows some. */
    private val views = mutableMapOf<String, GeckoView>()

    private var seen = emptySet<String>()
    private var isDark = false

    /** Whether a private session of the tools is still there: private browsing hasn't ended before it is gone. */
    internal val isPrivateWindowOpen: Boolean
        get() = (tools.values + leaving).any { it.isPrivate }

    /** The session to show for [tabId]'s tools, while they are open. */
    fun sessionOf(tabId: String): GeckoSession? = tools[tabId]?.window?.session

    /** Shows [tabId]'s tools in [view], those open now and any opened later, until it is [detach]ed. */
    fun attach(tabId: String, view: GeckoView) {
        views.put(tabId, view)?.takeIf { it !== view }?.releaseSession()
        showIn(view, sessionOf(tabId))
    }

    /** Takes the tools out of [view], which goes. They stay open. */
    fun detach(view: GeckoView) {
        views.values.remove(view)
        showIn(view, null)
    }

    private fun showIn(view: GeckoView, session: GeckoSession?) {
        if (view.session === session) return
        view.releaseSession()
        session?.let(view::setSession)
    }

    override fun canInspect(tabId: String): Boolean = isFromTheWeb(tabId)

    override fun show(tabId: String, task: DevToolsTask): Boolean {
        val open = tools[tabId]
        if (open != null) {
            open.take(task)
        } else {
            val page = (if (canInspect(tabId)) pageOf(tabId) else null) ?: return false
            Tools(tabId, page, task).also { tools[tabId] = it }.start()
        }
        return true
    }

    override fun stopPicking(tabId: String) {
        tools[tabId]?.stopPicking()
    }

    override fun closePopup(tabId: String, onAnswer: (hadOne: Boolean) -> Unit) {
        val open = tools[tabId]
        if (open != null) open.closePopup(onAnswer) else onAnswer(false)
    }

    override fun setSeen(tabIds: Set<String>) {
        if (seen == tabIds) return
        seen = tabIds
        tools.values.forEach { it.showWhetherSeen() }
    }

    override fun setDark(dark: Boolean) {
        if (isDark == dark) return
        isDark = dark
        tools.values.forEach { it.showTheme() }
    }

    override fun close(tabId: String) {
        tools[tabId]?.leave()
        // Of those that failed only this is left
        _open.value -= tabId
    }

    /** [tabId]'s page is gone, with its tab or its process: the tools have nothing left to inspect. */
    internal fun onPageGone(tabId: String) = close(tabId)

    /** One tab's tools, from the order to open them until their session has closed. */
    private inner class Tools(
        val tabId: String,
        private val page: InspectedPage,
        private var task: DevToolsTask
    ) : DevToolsWindow.Listener {

        val isPrivate = page.session.settings.usePrivateMode
        lateinit var window: DevToolsWindow
            private set
        private var state = DevToolsState()
        private var isDarkShown = false

        /** A window of the engine's starts out active. */
        private var isAwake = true

        /** A task that came while the tools were still loading, after they had asked for theirs. */
        private var next: DevToolsTask? = null
        private var hasOrder = false
        private var callOff: () -> Unit = {}
        private var isClosed = false
        private val files = mutableMapOf<String, ToolsFile>()

        fun start() {
            giveUpLater()
            window = windows.open(tabId, page, this)
            views[tabId]?.let { showIn(it, window.session) }
            onInspected(tabId, true)
            // Not before: whoever hears of it may ask for the session at once
            report(state)
        }

        /** Broken tools say nothing at all, and an empty pane would stay. */
        private fun giveUpLater() {
            callOff = after(OPENING_MILLIS) { onEnded(failed = true) }
        }

        fun take(task: DevToolsTask) {
            when {
                state.isReady -> window.perform(task)
                hasOrder -> next = task
                else -> this.task = task
            }
        }

        fun showTheme() {
            if (state.isReady && isDarkShown != isDark) {
                isDarkShown = isDark
                window.setDark(isDark)
            }
        }

        /** Those still opening stay awake: they wait for what they have drawn, and at rest they draw nothing. */
        fun showWhetherSeen() {
            val awake = !state.isReady || tabId in seen
            if (isAwake == awake) return
            isAwake = awake
            window.setAwake(awake)
        }

        /** Over at once, for who presses Esc: the tools may be busy, and say so later. */
        fun stopPicking() {
            if (!state.isPicking) return
            window.stopPicking()
            onPicking(false)
        }

        fun closePopup(onAnswer: (hadOne: Boolean) -> Unit) {
            if (state.isReady) window.closePopup(onAnswer) else onAnswer(false)
        }

        /** Off the screen at once; the session closes when the tools have let go of the page. */
        fun leave() {
            if (tools[tabId] !== this) return
            forget()
            // Without its order the page is empty
            if (!hasOrder) return close()
            leaving += this
            // Those still opening do so unseen first: cut off, they would stay in memory for good
            callOff = after(if (state.isReady) LEAVING_MILLIS else OPENING_MILLIS, ::close)
            window.leave(onDone = ::close)
        }

        private fun forget() {
            callOff()
            tools -= tabId
            onInspected(tabId, false)
            // Their window may still be there for a moment, but nobody is to press anything in it
            views[tabId]?.let { showIn(it, null) }
            _open.value -= tabId
            if (state.picksInPage) onPicksInPage(tabId)
            files.values.forEach { it.breakOff() }
            files.clear()
        }

        private fun close() {
            if (isClosed) return
            isClosed = true
            callOff()
            leaving -= this
            window.close()
            if (isPrivate) onPrivateWindowClosed()
        }

        private fun report(state: DevToolsState) {
            val picked = this.state.picksInPage
            this.state = state
            if (tools[tabId] !== this) return
            _open.value += tabId to state
            if (state.picksInPage != picked) onPicksInPage(tabId)
        }

        override fun onOrderAsked(): DevToolsWindow.Order? {
            if (hasOrder) return null
            val name = nameOf(page.session) ?: return null
            hasOrder = true
            isDarkShown = isDark
            return DevToolsWindow.Order(name, task, isDark)
        }

        override fun onReady() {
            if (tools[tabId] !== this) return
            callOff()
            report(state.copy(isReady = true))
            showTheme()
            showWhetherSeen()
            next?.let(window::perform)
            next = null
        }

        override fun onEnded(failed: Boolean) {
            val wasOpen = tools[tabId] === this
            if (wasOpen) forget()
            close()
            if (wasOpen && failed) _open.value += tabId to DevToolsState(hasFailed = true)
        }

        override fun onPageChanged(isFromTheWeb: Boolean) {
            if (tools[tabId] !== this) return
            report(state.copy(isPageOutOfReach = !isFromTheWeb))
            if (state.isReady) return
            // They open on the first page they can show, and it is up to the user when that is
            callOff()
            if (isFromTheWeb) giveUpLater()
        }

        override fun onPicking(on: Boolean, isColour: Boolean) =
            report(state.copy(isPicking = on, isPickingColour = on && isColour))

        override fun onAttention() {
            if (tools[tabId] === this) page.listener.onDevToolsAttention(tabId)
        }

        override fun onLink(address: String) {
            if (opensFromTools(address)) page.listener.onOpenLinkRequested(tabId, address, inForeground = true)
        }

        override fun onFilePiece(piece: DevToolsWindow.FilePiece, onRead: (wantsMore: Boolean) -> Unit) {
            if (tools[tabId] !== this) return onRead(false)
            val file = files[piece.id] ?: ToolsFile().also {
                files[piece.id] = it
                page.listener.onDownloadRequested(downloadOf(piece, it))
            }
            if (piece.isLast) files -= piece.id
            file.offer(piece.bytes, piece.isLast, onRead)
        }

        private fun downloadOf(piece: DevToolsWindow.FilePiece, body: ToolsFile): DownloadRequest {
            val name = DownloadFileNames.sanitize(piece.name)
            return DownloadRequest(
                tabId = tabId,
                // Made here, and so from no address
                url = "data:",
                fileName = name,
                mimeType = MimeTypeMap.getSingleton().getMimeTypeFromExtension(name.substringAfterLast('.', ""))
                    ?: "application/octet-stream",
                contentLength = piece.fileSize,
                // The user has just pressed Save
                skipConfirmation = true,
                body = body,
                isPrivate = isPrivate
            )
        }
    }

    internal companion object {
        const val ADDRESS = "chrome://devtools/content/framework/toolbox.xhtml"

        /** The first time takes seconds on a slow phone. */
        const val OPENING_MILLIS = 30_000L
        const val LEAVING_MILLIS = 3_000L

        private const val VIEW_SOURCE = "view-source:"

        /**
         * Whether [address] is one of the engine's own files. The tools' window is, and like others
         * among them it has the system's full rights, so no tab opens any: not typed, not from a
         * link, not from another app. RemBrowse and the engine never need one in a tab: the pages
         * meant to be seen, such as `about:config`, have addresses of their own. The engine takes
         * an address in many spellings, with a line break in the middle, say, so only letters are
         * compared.
         */
        tailrec fun isEngineAddress(address: String): Boolean = when (lettersOf(address.substringBefore(':'))) {
            "viewsource" -> isEngineAddress(address.substringAfter(':', ""))
            "chrome", "resource", "mozsrc" -> true
            "about" -> lettersOf(address.substringAfter(':', "")).startsWith("devtools")
            else -> false
        }

        private fun lettersOf(text: String): String =
            Normalizer.normalize(Uri.decode(text), Normalizer.Form.NFKC).lowercase().filter { it in 'a'..'z' }

        /** Links of the page's or to Mozilla's explanations; the source of a page shows as text. */
        fun opensFromTools(address: String): Boolean = UrlResolver.isWebUrl(address.removePrefix(VIEW_SOURCE))
    }
}

/** The tools' window as [GeckoDevTools] uses it: what it is told and what it says, behind an interface for the tests. */
internal interface DevToolsWindow {
    val session: GeckoSession
    fun perform(task: DevToolsTask)
    fun stopPicking()
    fun setDark(dark: Boolean)

    /** Whether they draw, and their timers run as usual. */
    fun setAwake(awake: Boolean)
    fun closePopup(onAnswer: (hadOne: Boolean) -> Unit)

    /** Has the tools let go of the page, which takes a moment. */
    fun leave(onDone: () -> Unit)
    fun close()

    /** Which page to inspect, by the engine's name for its window, and what to begin with. */
    class Order(val page: String, val task: DevToolsTask, val isDark: Boolean)

    class FilePiece(val id: String, val name: String, val fileSize: Long, val bytes: ByteArray, val isLast: Boolean)

    interface Listener {
        /** The page has loaded and asks what for. Null leaves it empty. */
        fun onOrderAsked(): Order?
        fun onReady()

        /** The tools closed by themselves or, when they [failed], didn't open. */
        fun onEnded(failed: Boolean)
        fun onPageChanged(isFromTheWeb: Boolean)
        fun onPicking(on: Boolean, isColour: Boolean = false)

        /** They want to be seen, as when a script stops at a breakpoint. */
        fun onAttention()
        fun onLink(address: String)
        fun onFilePiece(piece: FilePiece, onRead: (wantsMore: Boolean) -> Unit)
    }
}

internal fun interface DevToolsWindows {
    fun open(tabId: String, page: GeckoDevTools.InspectedPage, listener: DevToolsWindow.Listener): DevToolsWindow
}

/**
 * Opens the tools' windows in the engine. The other end of the messages is
 * app/devtools/own/chrome/devtools/modules/devtools/client/rembrowse/tools-window.js.
 */
internal class GeckoDevToolsWindows(
    private val runtime: GeckoRuntime,
    /** Shows the choices and questions of the tools as those of the tab's page. */
    private val promptsFor: (tabId: String, listener: SessionEventListener) -> PromptDelegate
) : DevToolsWindows {

    override fun open(
        tabId: String,
        page: GeckoDevTools.InspectedPage,
        listener: DevToolsWindow.Listener
    ): DevToolsWindow {
        val settings = GeckoSessionSettings.Builder()
            // Nothing the tools note about a private page may outlive it, or reach another tab's
            .usePrivateMode(page.session.settings.usePrivateMode)
            .contextId(page.session.settings.contextId)
            .build()
        val session = GeckoSession(settings)
        session.navigationDelegate = object : GeckoSession.NavigationDelegate {
            override fun onLoadRequest(
                session: GeckoSession,
                request: GeckoSession.NavigationDelegate.LoadRequest
            ): GeckoResult<AllowOrDeny>? =
                if (request.isDirectNavigation && request.uri == GeckoDevTools.ADDRESS) GeckoResult.allow() else GeckoResult.deny()

            override fun onNewSession(session: GeckoSession, uri: String): GeckoResult<GeckoSession>? {
                listener.onLink(uri)
                return null
            }
        }
        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onCloseRequest(session: GeckoSession) = listener.onEnded(failed = false)
        }
        session.promptDelegate = promptsFor(tabId, page.listener)
        // Not listened to. Without one the engine logs an error each time the page is drawn
        // (no module takes what actors/ProgressDelegateChild.sys.mjs reports)
        session.progressDelegate = object : GeckoSession.ProgressDelegate {}
        val channel = SessionChannel(session)
        channel.listen(ORDER, EVENT, SAVE) { type, message, answer ->
            when (type) {
                ORDER -> listener.onOrderAsked().let { order ->
                    if (order == null) answer?.sendError("Nothing to inspect") else answer?.sendSuccess(bundleOf(order))
                }
                EVENT -> when (message.getString("what")) {
                    // As GeckoView does for a field that gets the focus
                    "typing" -> session.textInput.delegate.showSoftInput(session)
                    else -> onEvent(message, listener)
                }
                SAVE -> {
                    val piece = filePieceFrom(message)
                    if (piece == null) {
                        answer?.sendError("Not a file")
                    } else {
                        listener.onFilePiece(piece) { wantsMore ->
                            if (wantsMore) answer?.sendSuccess(true) else answer?.sendError("Not saved")
                        }
                    }
                }
            }
        }
        session.openNamed(runtime, WINDOW_NAME)
        session.setActive(true)
        session.loadUri(GeckoDevTools.ADDRESS)
        return Window(session, channel)
    }

    private class Window(override val session: GeckoSession, private val channel: SessionChannel) : DevToolsWindow {

        override fun perform(task: DevToolsTask) {
            when (task) {
                is DevToolsTask.Show -> task.tool?.let { tell("tool", "tool" to it.id) }
                DevToolsTask.InspectPressedElement -> tell("inspect")
                DevToolsTask.PickElement -> tell("pick")
            }
        }

        override fun stopPicking() = tell("stop-picking")

        override fun setDark(dark: Boolean) = tell("theme", "dark" to dark)

        override fun setAwake(awake: Boolean) {
            if (session.isOpen) session.setActive(awake)
        }

        override fun closePopup(onAnswer: (hadOne: Boolean) -> Unit) = tell("close-popup", onDone = onAnswer)

        override fun leave(onDone: () -> Unit) = tell("close") { onDone() }

        override fun close() {
            if (session.isOpen) session.close()
        }

        private fun tell(what: String, vararg details: Pair<String, Any>, onDone: (answer: Boolean) -> Unit = {}) {
            val message = GeckoBundle()
            message.putString("what", what)
            for ((name, value) in details) {
                if (value is Boolean) message.putBoolean(name, value) else message.putString(name, value.toString())
            }
            channel.ask(DO, message).accept(
                { answer -> onDone(answer == true) },
                { error ->
                    // The engine's reason may name the page
                    Log.w(TAG, "The developer tools didn't do \"$what\"", error.takeUnless { session.settings.usePrivateMode })
                    onDone(false)
                }
            )
        }
    }

    internal companion object {
        /** By this the engine keeps the window out of the tabs that extensions see (ext-android.js in app/devtools/changes). */
        const val WINDOW_NAME = "rembrowse-tools"

        const val ORDER = "RemBrowse:Tools:Order"
        const val DO = "RemBrowse:Tools:Do"
        const val EVENT = "RemBrowse:Tools:Event"
        const val SAVE = "RemBrowse:Tools:Save"

        fun bundleOf(order: DevToolsWindow.Order) = GeckoBundle().apply {
            putString("page", order.page)
            putBoolean("dark", order.isDark)
            putString("tool", (order.task as? DevToolsTask.Show)?.tool?.id)
            putBoolean("inspect", order.task == DevToolsTask.InspectPressedElement)
            putBoolean("pick", order.task == DevToolsTask.PickElement)
        }

        fun onEvent(message: GeckoBundle, listener: DevToolsWindow.Listener) {
            when (val what = message.getString("what")) {
                "ready" -> listener.onReady()
                "closed" -> listener.onEnded(failed = false)
                "failed" -> listener.onEnded(failed = true)
                "page" -> listener.onPageChanged(isFromTheWeb = message.getBoolean("web"))
                "picking" -> listener.onPicking(message.getBoolean("on"), message.getBoolean("colour"))
                "raise" -> listener.onAttention()
                "link" -> listener.onLink(message.getString("address").orEmpty())
                else -> Log.w(TAG, "The developer tools said \"$what\"")
            }
        }

        fun filePieceFrom(message: GeckoBundle): DevToolsWindow.FilePiece? {
            val id = message.getString("id") ?: return null
            return DevToolsWindow.FilePiece(
                id = id,
                name = message.getString("name").orEmpty(),
                fileSize = message.getDouble("size").toLong(),
                // An empty file has none
                bytes = message.getByteArray("bytes") ?: ByteArray(0),
                isLast = message.getBoolean("last")
            )
        }
    }
}
