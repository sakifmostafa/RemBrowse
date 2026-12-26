package com.rembrowser.rembrowse.engine

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Tells a link the user clicked from a site going somewhere by itself, for the pages whose links to
 * other sites open in a tab ([SessionEventListener.leavesByLink]).
 *
 * The engine asks before each load (GeckoView's NavigationDelegate.onLoadRequest), but nothing it says
 * tells the two apart: a script that goes to a sign-in page, as its button was clicked, has the user's
 * gesture just as a link has. So the page menu helper says which link was clicked, as that happens.
 * Its word and the engine's question take different ways and either can come first, so a load that may
 * be a link's waits for it a moment. If it never comes, the load is the site's own and goes on.
 *
 * Main thread only, and one for each session.
 */
internal class PanelLinkClicks(
    private val after: (millis: Long, block: () -> Unit) -> (() -> Unit),
    private val clock: () -> Long
) {
    /** What a load turned out to be. */
    enum class Load {
        /** The site's own. */
        OWN,

        /** The link the user clicked. */
        LINK,

        /**
         * Nothing that anybody waits for: another load came after it, or it belongs to the link just
         * opened, by a double click or by a script of the page's that follows it too.
         */
        OVER
    }

    private class Place(val address: String?, val at: Long)

    private class Question(val address: String?, val stopWaiting: () -> Unit, val onAnswer: (Load) -> Unit)

    /** The link clicked last, until its tab has opened. A page that goes there again and again has only the one. */
    private var clicked: Place? = null
    private var opened: Place? = null
    private var question: Question? = null

    /** The user has clicked a link to [url]. */
    fun clicked(url: String) {
        clicked = Place(addressOf(url), clock())
        question?.let { answer(it, Load.LINK) }
    }

    /** What the load of [url] is, which is about to begin: at once if that is known, or soon after. */
    fun ask(url: String, hasUserGesture: Boolean, onAnswer: (Load) -> Unit) {
        question?.let { answer(it, Load.OVER) }
        val address = addressOf(url)
        when {
            opened.isAt(address, AGAIN_MS) -> {
                clicked = null
                onAnswer(Load.OVER)
            }
            // The page may have asked first whether to follow it; or it has made another address of it
            clicked.isAt(address, REMEMBERED_MS) || hasUserGesture && clicked.isWithin(ANY_ADDRESS_MS) -> {
                opens(address)
                onAnswer(Load.LINK)
            }
            hasUserGesture -> {
                // Without a click of its own, it comes from the last one if that was just now
                val unclicked = if (opened.isWithin(AGAIN_MS)) Load.OVER else Load.OWN
                var asked: Question? = null
                asked = Question(address, after(MAX_WAIT_MS) { asked?.let { answer(it, unclicked) } }, onAnswer)
                question = asked
            }
            else -> onAnswer(Load.OWN)
        }
    }

    /** A page is about to come: a click on the one before it says nothing about that one. */
    fun forget() {
        clicked = null
    }

    private fun answer(asked: Question, load: Load) {
        if (question !== asked) return
        question = null
        asked.stopWaiting()
        if (load == Load.LINK) opens(asked.address)
        asked.onAnswer(load)
    }

    private fun opens(address: String?) {
        clicked = null
        opened = Place(address, clock())
    }

    private fun Place?.isWithin(millis: Long): Boolean = this != null && clock() - at in 0 until millis

    private fun Place?.isAt(address: String?, millis: Long): Boolean =
        this != null && address != null && this.address == address && isWithin(millis)

    /** Without the scheme, the query and what is after it: https is put before it, and tracking taken off, on the way. */
    private fun addressOf(url: String): String? = url.toHttpUrlOrNull()?.let { it.host + it.encodedPath }

    companion object {
        /** How long a load waits for the page helper's word. Both leave the page at the same moment. */
        const val MAX_WAIT_MS = 300L

        /** How long a load to anywhere is still the link's that was clicked: a page's own way out of it, say. */
        const val ANY_ADDRESS_MS = 1_000L

        /** How long a load to the link's own address is, after a question of the page's such as "Leave this site?" */
        const val REMEMBERED_MS = 30_000L

        /** How long the same link doesn't open again, and nothing else that its click began goes on in the panel. */
        const val AGAIN_MS = 1_000L
    }
}
