package com.rembrowser.rembrowse.engine

import android.app.Activity
import android.app.Application
import android.content.Intent
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.util.Log
import java.lang.reflect.Field
import org.mozilla.gecko.GeckoNetworkManager
import org.mozilla.gecko.util.NetworkUtils

/**
 * Brings the engine back online when it has been left believing the device is offline
 * (`navigator.onLine` false, "Internet connection lost" banners, add-ons saying "You're
 * offline") although Android has the app connected.
 *
 * How the engine gets stuck (checked in GeckoView 161): `GeckoNetworkManager` reads
 * `getActiveNetworkInfo().isConnected()` only when Android's connectivity broadcast arrives while
 * the app is on screen, and passes "up" or "down" on when that differs from what it last sent.
 * Android counts an app whose network it is blocking (Doze, standby, background restriction) as
 * not connected, replays the last broadcast when the app comes back to the screen, and sends no
 * broadcast when the block is lifted a moment later. So a reading taken while still blocked
 * leaves every page offline until the network next changes.
 *
 * The only thing done about it is to hand `GeckoNetworkManager` one more update, and only when
 * all of these hold (see [NetworkStatusSyncRules]):
 *  - the last status it sent to the engine was "down";
 *  - Android now has the app connected, by the same check the engine uses;
 *  - the app is on screen, which is when `GeckoNetworkManager` takes updates;
 *  - fewer than [NetworkStatusSyncRules.MAX_NUDGES] updates were handed over in the last
 *    [NetworkStatusSyncRules.WINDOW_MS], none in the last [NetworkStatusSyncRules.MIN_GAP_MS].
 *
 * That update makes it send "up", which puts the first condition out of reach until the engine
 * is told "down" again by its own listener. Nothing here can tell the engine the network went
 * down, or that its type changed when it didn't: the engine is never handed an update while it
 * already has the network up.
 *
 * This matters because every status the engine receives costs page loads something: on any of
 * them it stops reusing its open HTTP/2 and HTTP/3 connections (which with a proxy add-on is the
 * connection everything goes through) and closes the ones that stay quiet for five seconds, and
 * "down" takes every page offline. An earlier version handed over an update on every change
 * Android reported for the network, signal-strength changes included, and page loads became very
 * slow on a device where Android's answer kept changing.
 *
 * The conditions are looked at when the app comes to the screen, when a network becomes the
 * default one, and when Android stops blocking or suspending it. Other network events are counted
 * and otherwise ignored.
 */
internal class GeckoNetworkStatusSync(
    private val application: Application,
    /** Whether the engine runtime exists; nothing is sent to an engine that hasn't started. */
    private val engineStarted: () -> Boolean
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val connectivity: ConnectivityManager? = application.getSystemService(ConnectivityManager::class.java)

    private val rules = NetworkStatusSyncRules(
        engine = object : NetworkStatusSyncRules.Engine {
            override fun lastSentStatus(): NetworkStatusSyncRules.EngineStatus? =
                if (engineStarted()) GeckoLastSentStatus.read() else null

            override fun takeUpdate() {
                @Suppress("DEPRECATION")
                GeckoNetworkManager.getInstance().onReceive(application, Intent(ConnectivityManager.CONNECTIVITY_ACTION))
            }
        },
        // The engine's own check (GeckoAppShell.isNetworkLinkUp, NetworkUtils.isConnected)
        androidConnected = {
            @Suppress("DEPRECATION")
            runCatching { connectivity?.activeNetworkInfo?.isConnected == true }.getOrDefault(false)
        },
        now = { android.os.SystemClock.elapsedRealtime() },
        log = { Log.i(TAG, it) },
        debugLog = { Log.d(TAG, it) }
    )

    /** Activities on screen (main thread). GeckoView listens for updates while there is one. */
    private var resumedActivities = 0

    /** Why the pending look was asked for (main thread). */
    private var pendingReason = ""
    private val look = Runnable { lookNow() }

    fun start() {
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            override fun onActivityResumed(activity: Activity) {
                resumedActivities++
                // After GeckoView's own resume handling: it starts listening, and Android replays
                // the last connectivity broadcast to it
                lookIn(RESUME_DELAY_MS, "app on screen", replacePending = true)
            }

            override fun onActivityPaused(activity: Activity) {
                resumedActivities = (resumedActivities - 1).coerceAtLeast(0)
            }

            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
        // These arrive on Android's connectivity thread. Only the few that pass the rules' filter
        // reach the main thread; the rest (signal strength and the like) stop here.
        runCatching {
            connectivity?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                override fun onAvailable(network: Network) {
                    if (rules.onNetworkAvailable()) lookLater("network available")
                }

                override fun onLost(network: Network) = rules.onNetworkLost()

                override fun onBlockedStatusChanged(network: Network, blocked: Boolean) {
                    if (rules.onBlockedChanged(blocked)) lookLater("network unblocked")
                }

                override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                    val suspended = !capabilities.hasCapability(NetworkCapabilities.NET_CAPABILITY_NOT_SUSPENDED)
                    if (rules.onSuspendedChanged(suspended)) lookLater("network no longer suspended")
                }
            })
        }.onFailure { Log.w(TAG, "Couldn't follow network changes", it) }
    }

    private fun lookLater(reason: String) {
        mainHandler.post { lookIn(CHANGE_DELAY_MS, reason, replacePending = false) }
    }

    /** One look [delayMs] from now (main thread); a look already waiting stays unless replaced. */
    private fun lookIn(delayMs: Long, reason: String, replacePending: Boolean) {
        if (mainHandler.hasCallbacks(look)) {
            if (!replacePending) return
            mainHandler.removeCallbacks(look)
        }
        pendingReason = reason
        mainHandler.postDelayed(look, delayMs)
    }

    private fun lookNow() {
        val reason = pendingReason
        val outcome = runCatching { rules.look(reason, appOnScreen = resumedActivities > 0) }
            .onFailure { Log.w(TAG, "Couldn't check the engine's network state", it) }
            .getOrNull()
        if (outcome is NetworkStatusSyncRules.Outcome.TooSoon) {
            lookIn(outcome.retryInMs, reason, replacePending = false)
        }
    }

    private companion object {
        const val TAG = "NetStatusSync"

        /** GeckoView starts listening on the app's resume and takes Android's replayed broadcast. */
        const val RESUME_DELAY_MS = 1_000L

        /** Lets Android finish switching or unblocking, so the look sees where it settled. */
        const val CHANGE_DELAY_MS = 500L
    }
}

/**
 * When the engine is handed a network update (see [GeckoNetworkStatusSync]), kept apart from
 * Android and GeckoView so it can be tested.
 *
 * The `on...` functions take Android's network events, on any thread, and answer whether the
 * event is one worth a [look]: a change from which the app's network can have come back.
 * [look] (main thread) then decides from the state at that moment, not from the event.
 */
internal class NetworkStatusSyncRules(
    private val engine: Engine,
    /** Whether Android has the app connected right now, by the engine's own check. */
    private val androidConnected: () -> Boolean,
    private val now: () -> Long,
    private val log: (String) -> Unit = {},
    private val debugLog: (String) -> Unit = {}
) {
    /** What GeckoView's network listener last sent to the engine. */
    enum class EngineStatus { UP, DOWN, UNKNOWN }

    interface Engine {
        /** The last status sent to the engine; null when there is no engine yet or it can't be read. */
        fun lastSentStatus(): EngineStatus?

        /** Makes GeckoView's listener read the network again and send on what changed. */
        fun takeUpdate()
    }

    sealed interface Outcome {
        /** Nothing to correct, or not the time to. */
        data object Left : Outcome

        /** The engine was handed an update. */
        data object Nudged : Outcome

        /** An update is due but the last one was under [MIN_GAP_MS] ago: look again then. */
        data class TooSoon(val retryInMs: Long) : Outcome

        /** An update is due but [MAX_NUDGES] were handed over within [WINDOW_MS]. */
        data object Capped : Outcome
    }

    private val eventLock = Any()
    private var blocked: Boolean? = null
    private var suspended: Boolean? = null

    /** Network events that didn't call for a look, for the debug log and tests. */
    @Volatile
    var ignoredEvents = 0L
        private set

    /** Updates handed to the engine since the start (main thread). */
    var nudges = 0
        private set

    private val recentNudges = ArrayDeque<Long>()
    private var capLogged = false

    /** A network became the default one: the usual way back from having none. */
    fun onNetworkAvailable(): Boolean = true

    fun onNetworkLost() = ignored()

    /**
     * True whenever Android reports the network not blocked, not only after a block it reported:
     * a frozen or cached app can miss the report that the block started, and the look this asks
     * for changes nothing unless the engine is wrongly offline. Android reports this rarely (on a
     * change, and once when the callback is registered), unlike the capability changes below.
     */
    fun onBlockedChanged(nowBlocked: Boolean): Boolean = synchronized(eventLock) {
        blocked = nowBlocked
        !nowBlocked
    }.also { if (!it) ignored() }

    /**
     * Called for every change of the network's capabilities, most of which are signal strength.
     * True only when a network reported suspended (not counted as connected) is usable again.
     */
    fun onSuspendedChanged(nowSuspended: Boolean): Boolean = synchronized(eventLock) {
        val resumed = suspended == true && !nowSuspended
        suspended = nowSuspended
        resumed
    }.also { if (!it) ignored() }

    private fun ignored() {
        val count = synchronized(eventLock) { ++ignoredEvents }
        if (count % IGNORED_LOG_EVERY == 0L) debugLog("$count network events ignored so far")
    }

    /**
     * Hands the engine an update if, right now, it was last told the network is down while
     * Android has the app connected. Main thread.
     */
    fun look(reason: String, appOnScreen: Boolean): Outcome {
        // GeckoView drops updates while the app is off screen; coming back is a look of its own
        if (!appOnScreen) return Outcome.Left
        // Up: nothing to correct. Unknown: its listener hasn't sent anything yet, and the engine
        // reads the network itself until it does.
        if (engine.lastSentStatus() != EngineStatus.DOWN) return Outcome.Left
        // Never an update that would only repeat "down"
        if (!androidConnected()) return Outcome.Left

        val time = now()
        while (recentNudges.isNotEmpty() && time - recentNudges.first() >= WINDOW_MS) recentNudges.removeFirst()
        if (recentNudges.size >= MAX_NUDGES) {
            if (!capLogged) {
                capLogged = true
                log(
                    "engine is down again although Android is connected, but it was corrected $MAX_NUDGES " +
                        "times in ${WINDOW_MS / 60_000} min: leaving it until the oldest of those is that old"
                )
            }
            return Outcome.Capped
        }
        recentNudges.lastOrNull()?.let { last ->
            if (time - last < MIN_GAP_MS) return Outcome.TooSoon(MIN_GAP_MS - (time - last))
        }

        recentNudges.addLast(time)
        capLogged = false
        nudges++
        engine.takeUpdate()
        val after = engine.lastSentStatus()?.name?.lowercase() ?: "unreadable"
        log(
            "nudge $nudges ($reason): engine was told down, Android has the app connected; " +
                "engine now told $after ($ignoredEvents events ignored)"
        )
        return Outcome.Nudged
    }

    companion object {
        /** At least this long between two updates. */
        const val MIN_GAP_MS = 10_000L

        /** At most this many updates within [WINDOW_MS], whatever the network does. */
        const val MAX_NUDGES = 5
        const val WINDOW_MS = 10 * 60_000L

        private const val IGNORED_LOG_EVERY = 100L
    }
}

/**
 * Reads the status GeckoView's network listener last sent to the engine: its private
 * `mPreviousNetworkStatus`, which it sets as it sends "up" or "down" (GeckoView 161,
 * `GeckoNetworkManager.sendNetworkStateToListeners`). GeckoView has no public way to ask. Release
 * builds keep GeckoView's names (proguard-rules.pro), and a unit test fails if an update renames
 * the field.
 */
internal object GeckoLastSentStatus {
    const val FIELD = "mPreviousNetworkStatus"

    private var warned = false

    val field: Field? by lazy {
        runCatching { GeckoNetworkManager::class.java.getDeclaredField(FIELD).apply { isAccessible = true } }.getOrNull()
    }

    /** Null when it can't be read; then the engine is left alone, with one warning in the log. */
    fun read(): NetworkStatusSyncRules.EngineStatus? {
        val status = runCatching { field?.get(GeckoNetworkManager.getInstance()) }.getOrNull()
        return when (status) {
            NetworkUtils.NetworkStatus.UP -> NetworkStatusSyncRules.EngineStatus.UP
            NetworkUtils.NetworkStatus.DOWN -> NetworkStatusSyncRules.EngineStatus.DOWN
            NetworkUtils.NetworkStatus.UNKNOWN -> NetworkStatusSyncRules.EngineStatus.UNKNOWN
            else -> {
                if (!warned) {
                    warned = true
                    Log.w("NetStatusSync", "Can't read what GeckoView last told the engine; leaving the engine alone")
                }
                null
            }
        }
    }
}
