// In GeckoView's package on purpose: only its own classes hear the messages its delegates are
// called for. Nothing else belongs here. A GeckoView update that changes these names fails the
// build, not the app.
package org.mozilla.geckoview

import androidx.annotation.UiThread
import org.mozilla.gecko.util.BundleEventListener

/** What is at an address the engine reports as the tab's, which the address itself doesn't say. */
enum class ArrivedPage {
    /** A page: loaded, or kept by the engine for Back and Forward. */
    NEW,

    /** The page that was there already. It only moved within itself. */
    SAME,

    /** A page that only says that the address couldn't be loaded. */
    NEW_ERROR,

    /** Such a page again, which the engine had kept for Back and Forward. */
    KEPT_ERROR
}

/**
 * Hears what the engine says of the page at each address, which GeckoView hands on to nobody. The
 * engine says it only as RemBrowse ships it (see PatchGeckoOmniJa in app/build.gradle.kts).
 *
 * GeckoView tells those who listen to a session in the order in which they began to. So one made
 * before the session gets its [GeckoSession.NavigationDelegate] knows what arrived ([last]) by
 * the time that one's onLocationChange is called.
 */
@UiThread
class ArrivedPageListener(session: GeckoSession) {

    /** What is at the address reported last. */
    var last = ArrivedPage.NEW
        private set

    init {
        val listener = BundleEventListener { _, message, _ ->
            // Frames are reported as well
            if (message.getBoolean("isTopLevel")) last = arrivedPageFrom(message.getString("arrivedPage"))
        }
        session.eventDispatcher.registerUiThreadListener(listener, "GeckoView:LocationChange")
    }

    private fun arrivedPageFrom(word: String?) = when (word) {
        "same" -> ArrivedPage.SAME
        "new-error" -> ArrivedPage.NEW_ERROR
        "kept-error" -> ArrivedPage.KEPT_ERROR
        // The blank page a window starts on is reported without a word on it
        else -> ArrivedPage.NEW
    }
}
