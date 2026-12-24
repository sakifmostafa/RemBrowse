package com.rembrowser.rembrowse.engine

import com.rembrowser.rembrowse.model.BrowserTab

/**
 * What has to be remembered about one tab's engine window to see past two habits of GeckoView:
 *
 * - Every new window first reports a made-up blank page (starting, its address, stopping), as if
 *   the tab had gone there, and only then the page it was opened for ([isOwnBlankPage]).
 * - Telling a window it is inactive is not free, even when it already is: each time, the engine
 *   collects the page's whole session state ([shouldTell]). With many tabs open that is a lot of
 *   work on every change of tab or pane.
 *
 * No engine class is used here, so the rules are tested on their own. Main thread only.
 */
internal class EngineWindow {
    private var onOwnBlankPage = false
    private var toldInactive = false

    /**
     * The app opened a new engine window for the session. It starts out active, on its made-up
     * blank page. Not called for a window the engine opens itself, for a page that asked for
     * one: that window may really stay blank (a script link, say), so its reports are all taken.
     */
    fun opened() {
        onOwnBlankPage = true
        toldInactive = false
    }

    /** A page stopped loading. The made-up blank page is the first to: the ones after it are real. */
    fun pageStopped() {
        onOwnBlankPage = false
    }

    /** The tab went to another page, which the state collected at the last "inactive" lacks. */
    fun pageChanged() {
        toldInactive = false
    }

    /**
     * The session left the view that showed it. A view tells the engine about activity by itself,
     * so what the engine was told before may no longer hold.
     */
    fun leftView() {
        toldInactive = false
    }

    /**
     * Whether the engine must be told that the page is [active] or not. Only a repeated
     * "inactive" is left out, and never after the page changed or for a session a view shows
     * ([inView]): the view may have made it active in the meantime.
     */
    fun shouldTell(active: Boolean, inView: Boolean): Boolean {
        if (!active && toldInactive && !inView) return false
        toldInactive = !active
        return true
    }

    /**
     * Whether [reported] is only the blank page every new window starts on, while the page that
     * was asked for ([requested]) is still to come. Taken for the tab's address it would replace
     * that page's, in the saved tabs too: with the app killed at that moment, the tab came back
     * empty. A blank page that was asked for is the tab's own.
     */
    fun isOwnBlankPage(reported: String, requested: String?): Boolean =
        onOwnBlankPage && reported == BrowserTab.NEW_TAB_URL &&
            !requested.isNullOrBlank() && requested != BrowserTab.NEW_TAB_URL
}
