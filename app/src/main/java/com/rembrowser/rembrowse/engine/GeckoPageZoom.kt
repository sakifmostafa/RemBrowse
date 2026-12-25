package com.rembrowser.rembrowse.engine

import android.annotation.SuppressLint
import android.util.Log
import com.rembrowser.rembrowse.model.ZoomChange
import org.json.JSONObject
import org.mozilla.geckoview.GeckoResult
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.WebExtension

/**
 * RemBrowse's page zoom, shipped in the APK's assets: GeckoView has no zoom for a page, so a
 * built-in extension sets the engine's own, the one desktop Firefox uses (see
 * assets/extensions/page_zoom/pageZoom.js). It also reports Ctrl and the mouse wheel over a page.
 * Its manifest version must go up whenever a script changes: `ensureBuiltIn` keeps an installed
 * copy of the same version.
 */
internal const val PAGE_ZOOM_EXTENSION_ID = "page-zoom@rembrowse"
internal const val PAGE_ZOOM_EXTENSION_URI = "resource://android/assets/extensions/page_zoom/"

/** The name the page zoom's scripts reach the app under. */
internal const val PAGE_ZOOM_NATIVE_APP = "rembrowse_page_zoom"

/**
 * The app's end of the page zoom extension. One for the process, as the extension is: its background
 * page connects once, so a window opened after another has closed must find that connection.
 * Main thread only.
 */
class GeckoPageZoom(private val runtime: GeckoRuntime) {

    private var extension: WebExtension? = null
    private var port: WebExtension.Port? = null
    private var levels: JSONObject? = null

    /** Installs the extension; [onReady] is called once pages can be listened to ([listenTo]). */
    // The result arrives on the thread that asked, the main thread; lint can't tell
    @SuppressLint("WrongThread")
    fun install(onReady: () -> Unit) {
        runCatching {
            runtime.webExtensionController.ensureBuiltIn(PAGE_ZOOM_EXTENSION_URI, PAGE_ZOOM_EXTENSION_ID).accept(
                { installed ->
                    if (installed != null) {
                        extension = installed
                        installed.setMessageDelegate(levelsChannel, PAGE_ZOOM_NATIVE_APP)
                        onReady()
                    }
                },
                { error -> Log.w(TAG, "Page zoom could not be installed", error) }
            )
        }.onFailure { Log.w(TAG, "Page zoom could not be installed", it) }
    }

    /**
     * Shows pages at [standard] percent, and those of a host in [sites] at its own. In private
     * tabs a host's level in [privateSites] comes first.
     */
    fun setLevels(standard: Int, sites: Map<String, Int>, privateSites: Map<String, Int>) {
        val message = levelsMessage(standard, sites, privateSites)
        levels = message
        port?.postMessage(message)
    }

    /** Hears Ctrl and the wheel over the pages of [session]. */
    fun listenTo(session: GeckoSession, onZoom: (ZoomChange) -> Unit) {
        val extension = extension ?: return
        runCatching {
            session.webExtensionController.setMessageDelegate(
                extension,
                object : WebExtension.MessageDelegate {
                    override fun onMessage(
                        nativeApp: String,
                        message: Any,
                        sender: WebExtension.MessageSender
                    ): GeckoResult<Any>? {
                        wheelZoom(message)?.let(onZoom)
                        return null
                    }
                },
                PAGE_ZOOM_NATIVE_APP
            )
        }.onFailure { Log.w(TAG, "Could not listen for the wheel", it) }
    }

    /** The extension's background page connects when it starts, and again if it was restarted. */
    private val levelsChannel = object : WebExtension.MessageDelegate {
        override fun onConnect(port: WebExtension.Port) {
            this@GeckoPageZoom.port = port
            port.setDelegate(object : WebExtension.PortDelegate {
                override fun onDisconnect(port: WebExtension.Port) {
                    if (this@GeckoPageZoom.port === port) this@GeckoPageZoom.port = null
                }
            })
            levels?.let(port::postMessage)
        }
    }

    companion object {
        private const val TAG = "PageZoom"

        internal fun levelsMessage(standard: Int, sites: Map<String, Int>, privateSites: Map<String, Int>): JSONObject =
            JSONObject().put("standard", standard).put("sites", JSONObject(sites))
                .put("privateSites", JSONObject(privateSites))

        /** What a message from a page's wheel asks for, or null when it is not one. */
        internal fun wheelZoom(message: Any): ZoomChange? {
            if (message !is JSONObject || message.optString("type") != "zoomWheel") return null
            return if (message.optBoolean("larger")) ZoomChange.LARGER else ZoomChange.SMALLER
        }
    }
}
