package com.rembrowser.rembrowse.engine

import android.util.Log
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.mozilla.geckoview.ExperimentalGeckoViewApi
import org.mozilla.geckoview.GeckoRuntime
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.GeckoSessionSettings
import org.mozilla.geckoview.PictureInPictureController.SessionPictureInPicture

/**
 * A page's video on its own, for the picture-in-picture window, when the page isn't fullscreen.
 * The engine draws the video a second time into a session made for it ([Player.session]), while
 * the page stays as it is and goes on playing: its sound, and so its controls, remain the tab's.
 *
 * Main thread only.
 */
@androidx.annotation.OptIn(ExperimentalGeckoViewApi::class)
class GeckoVideoWindow internal constructor(private val sessions: VideoSessions) {

    class Player(val tabId: String, val session: GeckoSession, internal val source: GeckoSession)

    private val _player = MutableStateFlow<Player?>(null)

    /** The video being shown on its own, or null. */
    val player: StateFlow<Player?> = _player.asStateFlow()

    /** The tab whose video was asked for, until the engine has answered. */
    private var askedFor: String? = null

    internal fun delegateFor(tabId: String) = object : SessionPictureInPicture.Delegate {
        override fun onEnterPictureInPicture(session: GeckoSession, token: String) {
            // Only when the user asked: a page doesn't get to open a window over other apps
            if (askedFor == tabId) show(tabId, session, token) else sessions.exit(session)
        }

        // The video ended, or its page went elsewhere
        override fun onExitPictureInPicture(session: GeckoSession) {
            if (_player.value?.source !== session) return
            // Said before the answer when the window couldn't be set up: that is still to be told
            val unanswered = askedFor
            close()
            askedFor = unanswered
        }
    }

    /**
     * Shows the video playing in [source], the page of [tabId], on its own in [player]. The
     * engine picks it: the one playing in the frame used last, or else the first that plays.
     * [onNothing] is called when none does.
     */
    internal fun request(tabId: String, source: GeckoSession, onNothing: () -> Unit) {
        close()
        askedFor = tabId
        val answered = {
            if (askedFor == tabId) {
                askedFor = null
                if (_player.value?.tabId != tabId) onNothing()
            }
        }
        sessions.request(
            source,
            onDone = answered,
            onError = { error ->
                Log.w(TAG, "The engine couldn't show a video on its own", error)
                if (askedFor == tabId) {
                    close()
                    askedFor = null
                    onNothing()
                }
            }
        )
    }

    private fun show(tabId: String, source: GeckoSession, token: String) {
        _player.value = Player(tabId, sessions.open(source, token, onGone = ::closeIfShown), source)
    }

    private fun closeIfShown(session: GeckoSession) {
        if (_player.value?.session === session) close()
    }

    /** Ends it; the video goes on in its page. */
    fun close() {
        val player = _player.value ?: return
        _player.value = null
        // Closed by the user before the engine answered: nothing to tell them then
        askedFor = null
        sessions.exit(player.source)
        sessions.close(player.session)
    }

    /** [source]'s tab closed. */
    internal fun onSourceClosed(source: GeckoSession) {
        if (_player.value?.source === source) close()
    }

    private companion object {
        const val TAG = "GeckoVideoWindow"
    }
}

/** What [GeckoVideoWindow] asks of the engine, behind an interface for the tests. */
internal interface VideoSessions {
    /** Has the engine pick the video in [source]. Without one it is [onDone] without showing any. */
    fun request(source: GeckoSession, onDone: () -> Unit, onError: (Throwable?) -> Unit)
    fun exit(source: GeckoSession)

    /** Opens the session that shows [source]'s video; [onGone] is called when its process ends. */
    fun open(source: GeckoSession, token: String, onGone: (GeckoSession) -> Unit): GeckoSession
    fun close(session: GeckoSession)
}

@androidx.annotation.OptIn(ExperimentalGeckoViewApi::class)
internal class GeckoVideoSessions(private val runtime: GeckoRuntime) : VideoSessions {

    override fun request(source: GeckoSession, onDone: () -> Unit, onError: (Throwable?) -> Unit) {
        source.sessionPictureInPicture.request().accept({ onDone() }, { onError(it) })
    }

    override fun exit(source: GeckoSession) {
        if (source.isOpen) source.sessionPictureInPicture.exit().accept({}, {})
    }

    override fun open(source: GeckoSession, token: String, onGone: (GeckoSession) -> Unit): GeckoSession {
        // The engine places it in the page's own process and group, so it must be as private
        val settings = GeckoSessionSettings.Builder()
            .usePrivateMode(source.settings.usePrivateMode)
            .contextId(source.settings.contextId)
            .suspendMediaWhenInactive(false)
            .pictureInPictureToken(token)
            .build()
        val session = GeckoSession(settings)
        session.contentDelegate = object : GeckoSession.ContentDelegate {
            override fun onCrash(session: GeckoSession) = onGone(session)
            override fun onKill(session: GeckoSession) = onGone(session)
        }
        session.open(runtime)
        // The engine puts the video into the session's first, empty page, and draws that page only
        // once it has been loaded. Loading it keeps the page, and with it the video.
        session.loadUri("about:blank")
        session.setActive(true)
        return session
    }

    override fun close(session: GeckoSession) {
        if (session.isOpen) session.close()
    }
}
