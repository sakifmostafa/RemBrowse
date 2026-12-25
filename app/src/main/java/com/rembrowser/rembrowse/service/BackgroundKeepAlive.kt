package com.rembrowser.rembrowse.service

/**
 * Why RemBrowse is running in the background right now, which its notification says: the
 * number of open SSH sessions, and whether the pages on screen are kept running.
 */
data class KeepAliveReasons(val sshSessions: Int, val keepingPages: Boolean) {
    init {
        require(sshSessions >= 0)
        require(sshSessions > 0 || keepingPages) { "Nothing to keep alive" }
    }

    companion object {
        /**
         * Why the app must be kept alive, or null when nothing needs it.
         *
         * - An SSH session that is open (or being opened) always does, on screen or not: Android
         *   freezes an app in the background within seconds, and the server then drops the
         *   silent connection. Starting the service while the window is on screen is also what
         *   Android allows; it may refuse once the app is in the background.
         * - Pages only while the window is away and Settings → Tabs → Keep pages running in the
         *   background is on. On screen, the window itself keeps them running.
         */
        fun of(openSshSessions: Int, keepPagesSetting: Boolean, windowShown: Boolean): KeepAliveReasons? {
            val pages = keepPagesSetting && !windowShown
            val sessions = openSshSessions.coerceAtLeast(0)
            return if (sessions == 0 && !pages) null else KeepAliveReasons(sessions, pages)
        }
    }
}

/** Starts, updates and stops the foreground service. Behind an interface for the tests. */
interface KeepAliveServiceControl {
    /**
     * Starts the service showing [reasons], or updates the one running. False when Android
     * refused to start it (RemBrowse was already in the background).
     */
    fun show(reasons: KeepAliveReasons): Boolean

    fun stop()
}

/**
 * Where everything that keeps RemBrowse alive in the background comes together: the open SSH
 * sessions, the "keep pages running" setting and whether the window is on screen. It starts the
 * foreground service when one of them needs it, changes its notification as they change, and
 * stops it when none does. One per process ([com.rembrowser.rembrowse.RemBrowseApplication]).
 *
 * Main thread only.
 */
class BackgroundKeepAlive(private val service: KeepAliveServiceControl) {

    private var openSshSessions = 0
    private var keepPagesSetting = false

    // Assumed on screen until told otherwise, so the setting alone starts nothing while the
    // window is still being made
    private var windowShown = true

    /** Stands for the window that was last on screen. */
    private var lastWindow: Any? = null

    /** What the service shows now; null while it isn't running (or couldn't be started). */
    var current: KeepAliveReasons? = null
        private set

    /** Ends every SSH session: the notification's Disconnect all. Set by whoever owns the terminals. */
    var onDisconnectAll: (() -> Unit)? = null

    fun setOpenSshSessions(count: Int) {
        openSshSessions = count
        update()
    }

    fun setKeepPagesSetting(enabled: Boolean) {
        keepPagesSetting = enabled
        update()
    }

    /**
     * [window] stands for the window that says so. One closed and opened again at once can come
     * onto the screen before the old one says that it left; that no longer counts then.
     */
    fun setWindowShown(shown: Boolean, window: Any) {
        if (shown) lastWindow = window else if (lastWindow != null && lastWindow !== window) return
        windowShown = shown
        update()
    }

    /** The notification's Disconnect all was pressed. */
    fun disconnectAll() {
        onDisconnectAll?.invoke()
    }

    /**
     * The service stopped without being asked: Android refused to put it in the foreground. The
     * next change (the window coming back, a session opening or closing) starts it again.
     */
    fun serviceLost() {
        current = null
    }

    private fun update() {
        val next = KeepAliveReasons.of(openSshSessions, keepPagesSetting, windowShown)
        if (next == current) return
        if (next == null) {
            current = null
            service.stop()
        } else {
            // Refused: nothing is running, and the next change tries again
            current = if (service.show(next)) next else null
        }
    }
}
