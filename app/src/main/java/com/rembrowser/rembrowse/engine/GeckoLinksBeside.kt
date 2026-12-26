package com.rembrowser.rembrowse.engine

import android.annotation.SuppressLint
import android.util.Log
import com.rembrowser.rembrowse.util.UrlResolver
import java.util.WeakHashMap
import org.mozilla.gecko.EventDispatcher
import org.mozilla.gecko.util.BundleEventListener
import org.mozilla.gecko.util.GeckoBundle
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.SessionChannel

/**
 * "Open links beside" on the engine's side, shipped in the APK's assets: a built-in extension that
 * hands a clicked link to the app instead of letting it be followed, in the tabs named to it (see
 * assets/extensions/links_beside/linksBeside.js). Its manifest version must go up whenever a script
 * changes: `ensureBuiltIn` keeps an installed copy of the same version.
 */
internal const val LINKS_BESIDE_EXTENSION_ID = "links-beside@rembrowse"
internal const val LINKS_BESIDE_EXTENSION_URI = "resource://android/assets/extensions/links_beside/"

/** The messages between the app and its scripts, which go by the same names. */
internal const val LINKS_BESIDE_TABS = "RemBrowse:LinksBeside"
internal const val LINKS_BESIDE_READY = "RemBrowse:LinksBesideReady"
internal const val LINK_CLICKED = "RemBrowse:LinkClicked"

/**
 * The app's end of that extension. One for the process, as the extension is: it says only once, as
 * the engine starts, that it is there. Main thread only.
 */
class GeckoLinksBeside internal constructor(
    /** Installs the extension, unless it is there already, and calls back when it is, or when that failed. */
    private val install: (onDone: (isThere: Boolean) -> Unit) -> Unit,
    /** Tells it in which engine windows clicked links are to be handed over. */
    private val tell: (windows: Set<String>) -> Unit
) {
    constructor(runtime: GeckoRuntime) : this(install = { installIn(runtime, it) }, tell = ::tellExtension) {
        EventDispatcher.getInstance().registerUiThreadListener(
            BundleEventListener { _, _, _ -> onReady() },
            LINKS_BESIDE_READY
        )
    }

    /**
     * The windows with this on, by who named them. For a moment there are two: a window of RemBrowse
     * that closes while the next one has opened.
     */
    private val windowsOf = WeakHashMap<Any, Set<String>>()
    private var told = emptySet<String>()
    private var isAskedFor = false
    private var isReady = false

    /**
     * Links clicked in these [windows] of [owner]'s go to whoever [listenTo]s them, from now on and in
     * no others of its own. The extension is installed when the first is named: nothing is added to
     * the engine of somebody who never uses this.
     */
    fun setWindows(windows: Set<String>, owner: Any) {
        windowsOf[owner] = windows
        if (!isAskedFor && windows.isNotEmpty()) {
            isAskedFor = true
            // Tried again with the next change if it failed. Until then links are followed as ever
            install { isThere -> if (isThere) onReady() else isAskedFor = false }
        }
        if (isReady) tellIfChanged()
    }

    /** The extension has started, now or again, and knows of no window. */
    internal fun onReady() {
        isReady = true
        told = emptySet()
        tellIfChanged()
    }

    private fun tellIfChanged() {
        val windows = windowsOf.values.flatMapTo(mutableSetOf()) { it }
        if (windows == told) return
        told = windows
        tell(windows)
    }

    /** Hears of the links clicked on [session]'s pages while its window is one of those named. */
    fun listenTo(session: GeckoSession, onClicked: (ClickedLink) -> Unit) =
        SessionChannel(session).listen(LINK_CLICKED) { _, message, answer ->
            val link = ClickedLink(message.getString("url").orEmpty()) { window -> answer?.sendSuccess(window) }
            if (UrlResolver.isWebUrl(link.url)) onClicked(link) else link.leaveToPage()
        }

    private companion object {
        const val TAG = "LinksBeside"

        // The result arrives on the thread that asked, the main thread; lint can't tell
        @SuppressLint("WrongThread")
        fun installIn(runtime: GeckoRuntime, onDone: (isThere: Boolean) -> Unit) {
            fun failed(error: Throwable?) {
                Log.w(TAG, "Open links beside could not be installed", error)
                onDone(false)
            }
            runCatching {
                runtime.webExtensionController.ensureBuiltIn(LINKS_BESIDE_EXTENSION_URI, LINKS_BESIDE_EXTENSION_ID).accept(
                    { onDone(it != null) },
                    ::failed
                )
            }.onFailure(::failed)
        }

        fun tellExtension(windows: Set<String>) {
            val message = GeckoBundle().apply { putStringArray("windows", windows.toTypedArray()) }
            runCatching { EventDispatcher.getInstance().dispatch(LINKS_BESIDE_TABS, message) }
                .onFailure { Log.w(TAG, "Could not say where links open beside", it) }
        }
    }
}
