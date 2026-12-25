// In GeckoView's package on purpose: the engine keeps a session's name and its message channel to
// its own classes. Nothing else belongs here. A GeckoView update that changes these names fails the
// build, not the app.
package org.mozilla.geckoview

import androidx.annotation.UiThread
import java.util.UUID
import org.mozilla.gecko.util.BundleEventListener
import org.mozilla.gecko.util.EventCallback
import org.mozilla.gecko.util.GeckoBundle

/** What the engine calls the window it has open for this session, or null while it has none. */
val GeckoSession.engineWindowName: String?
    get() = if (isOpen) id else null

/**
 * Opens this session's window under a name that starts with [kind], where the engine makes up any
 * name. Its own code can tell by it what the window is for, from the first moment on.
 */
@UiThread
fun GeckoSession.openNamed(runtime: GeckoRuntime, kind: String) = open(runtime, "$kind-${UUID.randomUUID()}")

/**
 * The messages between the app and the engine's own code in the window of one session (in there
 * it is `EventDispatcher.for(window)`). Pages from the web have no part in it. It is the
 * session's own channel, which GeckoView's delegates are called over too, so the names of messages
 * start with `RemBrowse:`.
 */
@UiThread
class SessionChannel(private val session: GeckoSession) {

    /** Calls [onMessage], on the main thread, for messages of these [types]; it answers those that ask for one. */
    fun listen(vararg types: String, onMessage: (type: String, message: GeckoBundle, answer: EventCallback?) -> Unit) {
        val listener = BundleEventListener { type, message, answer ->
            onMessage(type, message ?: GeckoBundle(), answer)
        }
        session.eventDispatcher.registerUiThreadListener(listener, *types)
    }

    /** Sends a message, and completes with the answer. Fails when nobody there listens. */
    fun ask(type: String, message: GeckoBundle): GeckoResult<Boolean> = session.eventDispatcher.queryBoolean(type, message)
}
