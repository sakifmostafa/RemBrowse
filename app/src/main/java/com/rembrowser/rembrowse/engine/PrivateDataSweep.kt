package com.rembrowser.rembrowse.engine

/**
 * Deletes what the engine leaves of private browsing. When the last private session closes, the
 * engine deletes what private pages stored. Just after that it takes out the service workers of
 * their sites, and to do so it puts the site's folder back, with its name in it: there it would
 * stay until the next start (seen with GeckoView 162, in `storage/private` of its profile).
 *
 * The engine deletes everything again at the next end of private browsing, and then no worker is
 * left. So a blank private session is opened and closed a moment later.
 *
 * Main thread only.
 *
 * @param after calls back later, unless what it returns is called before
 * @param openBlank opens a private session that loads nothing, calls back once the engine has made
 *   its window, and returns what closes it
 */
internal class PrivateDataSweep(
    private val after: (millis: Long, block: () -> Unit) -> (() -> Unit),
    private val isPrivateSessionOpen: () -> Boolean,
    private val openBlank: (onOpen: () -> Unit) -> (() -> Unit)
) {
    private var callOff: (() -> Unit)? = null

    /** A private session closed, the last one or not. */
    fun sessionClosed() {
        callOff?.invoke()
        callOff = after(DELAY_MILLIS) {
            callOff = null
            // One opened since ends private browsing itself when it closes, and is swept after
            if (!isPrivateSessionOpen()) sweep()
        }
    }

    private fun sweep() {
        var close: () -> Unit = {}
        // Left open, it would keep what later private tabs store
        val giveUp = after(LONGEST_MILLIS) { close() }
        close = openBlank {
            // Closed any sooner, the engine never counts it, and nothing is deleted
            giveUp()
            close()
        }
    }

    companion object {
        /** The engine takes a tenth of a second; this leaves room for a busy device. */
        const val DELAY_MILLIS = 2_000L

        const val LONGEST_MILLIS = 15_000L
    }
}
