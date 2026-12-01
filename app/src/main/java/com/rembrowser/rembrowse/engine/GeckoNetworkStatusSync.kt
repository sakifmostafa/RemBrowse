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
import org.mozilla.gecko.GeckoNetworkManager

/**
 * Keeps the engine's idea of whether the device is online in step with Android's, so pages
 * don't stay offline (`navigator.onLine` false, "Internet connection lost" banners, add-ons
 * saying "You're offline") after the network has come back.
 *
 * GeckoView tells pages the network is back only when Android's connectivity broadcast arrives
 * while it is listening (`GeckoNetworkManager.onReceive`). It stops listening whenever the app
 * is paused, and when it starts again it re-reads the network without passing the new state on
 * (checked in GeckoView 161: `performActionsForStateEvent` sends only on a received update). So
 * a network that dropped while the app was on screen (a laptop going to sleep) and came back
 * while it was paused leaves every page offline until the network changes once more. Android
 * also sends no broadcast when it stops blocking an app's network after Doze or standby, which
 * the engine's check (`NetworkInfo.isConnected`) counts as offline.
 *
 * This hands GeckoView an update of its own when the app comes back to the screen and whenever
 * Android's default network changes, is unblocked, or gains or loses internet. GeckoView passes
 * the state on only when it differs from what it last sent, so an update with nothing new is
 * dropped there; while GeckoView isn't listening (app paused) it ignores the update, and the
 * next resume sends one again.
 */
internal class GeckoNetworkStatusSync(
    private val application: Application,
    /** Whether the engine runtime exists; nothing is sent to an engine that hasn't started. */
    private val engineStarted: () -> Boolean
) {
    private val mainHandler = Handler(Looper.getMainLooper())
    private val refresh = Runnable { sendUpdate() }

    fun start() {
        application.registerActivityLifecycleCallbacks(object : Application.ActivityLifecycleCallbacks {
            // After GeckoView's own resume handling, which starts its listener
            override fun onActivityResumed(activity: Activity) = schedule(RESUME_DELAY_MS)
            override fun onActivityCreated(activity: Activity, savedInstanceState: Bundle?) = Unit
            override fun onActivityStarted(activity: Activity) = Unit
            override fun onActivityPaused(activity: Activity) = Unit
            override fun onActivityStopped(activity: Activity) = Unit
            override fun onActivitySaveInstanceState(activity: Activity, outState: Bundle) = Unit
            override fun onActivityDestroyed(activity: Activity) = Unit
        })
        runCatching {
            application.getSystemService(ConnectivityManager::class.java)
                ?.registerDefaultNetworkCallback(object : ConnectivityManager.NetworkCallback() {
                    override fun onAvailable(network: Network) = schedule(CHANGE_DELAY_MS)
                    override fun onLost(network: Network) = schedule(CHANGE_DELAY_MS)
                    override fun onBlockedStatusChanged(network: Network, blocked: Boolean) = schedule(CHANGE_DELAY_MS)
                    override fun onCapabilitiesChanged(network: Network, capabilities: NetworkCapabilities) {
                        // Called often (signal strength); only internet coming or going matters, and
                        // GeckoView drops an update that changes nothing
                        schedule(CHANGE_DELAY_MS)
                    }
                })
        }.onFailure { Log.w(TAG, "Couldn't follow network changes", it) }
    }

    /**
     * One update [delayMs] after the first of a run of changes, however many more arrive before
     * then (on the main thread). Not pushed back by later ones, so a network reporting changes
     * every few hundred milliseconds still gets its update.
     */
    private fun schedule(delayMs: Long) {
        if (!mainHandler.hasCallbacks(refresh)) mainHandler.postDelayed(refresh, delayMs)
    }

    private fun sendUpdate() {
        if (!engineStarted()) return
        runCatching {
            @Suppress("DEPRECATION")
            GeckoNetworkManager.getInstance().onReceive(application, Intent(ConnectivityManager.CONNECTIVITY_ACTION))
        }.onFailure { Log.w(TAG, "Couldn't update the engine's network state", it) }
    }

    private companion object {
        const val TAG = "GeckoNetworkStatusSync"

        /** GeckoView starts listening on the app's resume, after the activity's own. */
        const val RESUME_DELAY_MS = 1_000L

        /** Lets Android finish switching networks, so the update sees where it settled. */
        const val CHANGE_DELAY_MS = 500L
    }
}
