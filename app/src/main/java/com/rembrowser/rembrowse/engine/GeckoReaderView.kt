package com.rembrowser.rembrowse.engine

import android.annotation.SuppressLint
import android.util.Log
import com.rembrowser.rembrowse.model.ReaderState
import com.rembrowser.rembrowse.model.ReaderStyle
import org.json.JSONObject
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebExtension

/**
 * RemBrowse's reader view, shipped in the APK's assets: a built-in extension whose script in each
 * page says whether it is an article, and shows the article alone when asked (see
 * assets/extensions/reader_view/reader.js). Its manifest version must go up whenever a script
 * changes: `ensureBuiltIn` keeps an installed copy of the same version.
 */
internal const val READER_VIEW_EXTENSION_ID = "reader-view@rembrowse"
internal const val READER_VIEW_EXTENSION_URI = "resource://android/assets/extensions/reader_view/"

/** The name the reader's script reaches the app under. */
internal const val READER_VIEW_NATIVE_APP = "rembrowse_reader"

/** The app's end of the reader view extension. Main thread only. */
internal class GeckoReaderView {

    private var extension: WebExtension? = null

    /** The channel to the page in each tab, by tab id. Only pages that are articles open one. */
    private val ports = mutableMapOf<String, WebExtension.Port>()

    /** Installs the extension; [onReady] is called once pages can be listened to ([listenTo]). */
    // The result arrives on the thread that asked, the main thread; lint can't tell
    @SuppressLint("WrongThread")
    fun install(runtime: GeckoRuntime, onReady: () -> Unit) {
        runCatching {
            runtime.webExtensionController.ensureBuiltIn(READER_VIEW_EXTENSION_URI, READER_VIEW_EXTENSION_ID).accept(
                { installed ->
                    if (installed != null) {
                        extension = installed
                        onReady()
                    }
                },
                { error -> Log.w(TAG, "The reader view could not be installed", error) }
            )
        }.onFailure { Log.w(TAG, "The reader view could not be installed", it) }
    }

    /** Hears from the pages of [session], which is tab [tabId]'s. */
    fun listenTo(session: GeckoSession, tabId: String, listener: SessionEventListener) {
        val extension = extension ?: return
        runCatching {
            session.webExtensionController.setMessageDelegate(extension, channel(tabId, listener), READER_VIEW_NATIVE_APP)
        }.onFailure { Log.w(TAG, "Could not listen for articles in tab $tabId", it) }
    }

    internal fun channel(tabId: String, listener: SessionEventListener) = object : WebExtension.MessageDelegate {
        override fun onConnect(port: WebExtension.Port) {
            ports[tabId] = port
            port.setDelegate(object : WebExtension.PortDelegate {
                override fun onPortMessage(message: Any, port: WebExtension.Port) {
                    // The page before may still have something to say as the next one arrives
                    if (ports[tabId] !== port || message !is JSONObject) return
                    when (message.optString("type")) {
                        "state" -> listener.onReaderChanged(tabId, stateNamed(message.optString("state")))
                        "failed" -> listener.onReaderFailed(tabId)
                    }
                }

                override fun onDisconnect(port: WebExtension.Port) {
                    if (ports[tabId] !== port) return
                    ports -= tabId
                    listener.onReaderChanged(tabId, ReaderState.NONE)
                }
            })
        }
    }

    fun open(tabId: String, style: ReaderStyle) {
        ports[tabId]?.postMessage(JSONObject().put("type", "open").put("style", styleMessage(style)))
    }

    fun close(tabId: String) {
        ports[tabId]?.postMessage(JSONObject().put("type", "close"))
    }

    fun setStyle(style: ReaderStyle) {
        ports.values.forEach { it.postMessage(JSONObject().put("type", "style").put("style", styleMessage(style))) }
    }

    /** The session of [tabId] is being closed; its page answers no more. */
    fun forget(tabId: String, listener: SessionEventListener) {
        if (ports.remove(tabId) != null) listener.onReaderChanged(tabId, ReaderState.NONE)
    }

    companion object {
        private const val TAG = "ReaderView"

        /** The names style.js knows. */
        internal fun styleMessage(style: ReaderStyle): JSONObject = JSONObject()
            .put("size", style.size)
            .put("font", style.font.name.lowercase())
            .put("width", style.width.name.lowercase())
            .put("theme", style.theme.name.lowercase())

        internal fun stateNamed(name: String): ReaderState =
            ReaderState.entries.firstOrNull { it.name.lowercase() == name } ?: ReaderState.NONE
    }
}
