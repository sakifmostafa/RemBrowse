package com.rembrowser.rembrowse.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.Build
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.rembrowser.rembrowse.MainActivity
import com.rembrowser.rembrowse.R
import com.rembrowser.rembrowse.RemBrowseApplication

/**
 * The foreground service that keeps RemBrowse running while it is in the background, so Android
 * doesn't freeze it: for open SSH sessions, and for pages when Settings → Tabs → Keep pages
 * running in the background is on. It does no work of its own; [BackgroundKeepAlive] decides
 * when it runs and what its notification says.
 *
 * Its type is `specialUse`: none of Android's other types fits an SSH client or a browser
 * keeping its pages running, and `dataSync`, the nearest, is limited to 6 hours a day from
 * Android 15. RemBrowse is not on Google Play, whose review is what the type is declared for.
 * Without the notification permission the service still runs; only its notification is hidden.
 */
class KeepAliveService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val keepAlive = (application as RemBrowseApplication).backgroundKeepAlive
        if (intent?.action == ACTION_DISCONNECT_ALL) {
            // Started by the notification's button, as an ordinary start: the sessions end, and
            // the keep-alive updates or stops this service as they do
            keepAlive.disconnectAll()
            // Nothing left to keep alive, and no start is on its way (which must reach
            // startForeground first): this start was an ordinary one, and may simply stop
            if (running !== this && !startPending) stopSelf()
            return START_NOT_STICKY
        }
        startPending = false
        // Android requires startForeground after startForegroundService, even when the reasons
        // went away meanwhile (a stop asked for before now did nothing): the service then
        // stops at once
        val reasons = keepAlive.current
        val shownNow = show(reasons ?: shown ?: KeepAliveReasons(sshSessions = 0, keepingPages = true))
        if (!shownNow) {
            keepAlive.serviceLost()
        } else if (reasons == null) {
            end()
        }
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (running === this) running = null
        shown = null
        super.onDestroy()
    }

    /**
     * Puts the service in the foreground with [reasons] in its notification, or updates it; false
     * when Android refused, and the service is then stopping.
     */
    internal fun show(reasons: KeepAliveReasons): Boolean {
        shown = reasons
        ensureChannel(this)
        val type = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.UPSIDE_DOWN_CAKE) {
            ServiceInfo.FOREGROUND_SERVICE_TYPE_SPECIAL_USE
        } else {
            0
        }
        return try {
            ServiceCompat.startForeground(this, NOTIFICATION_ID, notification(this, reasons), type)
            // Live only now: until it is, stopping would break startForegroundService's promise
            running = this
            true
        } catch (e: RuntimeException) {
            // Android refused (it was asked from the background): nothing is kept alive. Android
            // drops what startForegroundService required as soon as startForeground is called,
            // before it refuses, so stopping now doesn't count as never having called it.
            Log.w(TAG, "Couldn't keep RemBrowse running in the background", e)
            end()
            false
        }
    }

    internal fun end() {
        // Forgotten at once, so a start asked for while this one stops starts a new one
        if (running === this) running = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    private var shown: KeepAliveReasons? = null

    companion object {
        private const val TAG = "KeepAliveService"
        const val CHANNEL_ID = "background_connections"
        private const val NOTIFICATION_ID = 0x5e55
        const val ACTION_DISCONNECT_ALL = "com.rembrowser.rembrowse.action.DISCONNECT_ALL"

        /**
         * The service while it runs in the foreground: set once startForeground worked, cleared
         * as it stops. Main thread only, as every service callback is.
         */
        private var running: KeepAliveService? = null

        /** A start was asked for and the service hasn't been told yet. */
        private var startPending = false

        /** Starts or updates the service: [KeepAliveServiceControl] for the app. */
        fun control(context: Context): KeepAliveServiceControl = object : KeepAliveServiceControl {
            private val appContext = context.applicationContext

            override fun show(reasons: KeepAliveReasons): Boolean {
                running?.let { return it.show(reasons) }
                // The start on its way shows the reasons as they are when it arrives
                if (startPending) return true
                return try {
                    ContextCompat.startForegroundService(appContext, Intent(appContext, KeepAliveService::class.java))
                    startPending = true
                    true
                } catch (e: RuntimeException) {
                    // ForegroundServiceStartNotAllowedException: RemBrowse is already in the background
                    Log.w(TAG, "Couldn't start keeping RemBrowse running in the background", e)
                    false
                }
            }

            override fun stop() {
                // A start still on its way stops itself when it arrives (see onStartCommand):
                // stopping a service before it called startForeground crashes the app
                running?.end()
            }
        }

        private fun ensureChannel(context: Context) {
            NotificationManagerCompat.from(context).createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                    .setName("Running in the background")
                    .setDescription("Shown while SSH sessions or pages are kept running with RemBrowse in the background")
                    .setShowBadge(false)
                    .build()
            )
        }

        internal fun notification(context: Context, reasons: KeepAliveReasons): Notification {
            val text = KeepAliveText.of(reasons)
            val open = PendingIntent.getActivity(
                context,
                0,
                Intent(context, MainActivity::class.java)
                    .setAction(Intent.ACTION_MAIN)
                    .addCategory(Intent.CATEGORY_LAUNCHER),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val builder = NotificationCompat.Builder(context, CHANNEL_ID)
                .setSmallIcon(R.drawable.ic_stat_rembrowse)
                .setContentTitle(text.title)
                .setContentText(text.body)
                .setContentIntent(open)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setSilent(true)
                .setShowWhen(false)
                .setCategory(NotificationCompat.CATEGORY_SERVICE)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            if (reasons.sshSessions > 0) {
                val disconnect = PendingIntent.getService(
                    context,
                    1,
                    Intent(context, KeepAliveService::class.java).setAction(ACTION_DISCONNECT_ALL),
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
                )
                builder.addAction(0, text.disconnectAll, disconnect)
            }
            return builder.build()
        }
    }
}

/** What the notification says, for [KeepAliveReasons]. */
data class KeepAliveText(val title: String, val body: String, val disconnectAll: String = "Disconnect all") {
    companion object {
        fun of(reasons: KeepAliveReasons): KeepAliveText {
            val sessions = reasons.sshSessions
            return when {
                sessions > 0 -> KeepAliveText(
                    title = "RemBrowse: $sessions SSH ${if (sessions == 1) "session" else "sessions"} open",
                    body = if (reasons.keepingPages) {
                        "Connected while you use other apps. Pages are kept running too."
                    } else {
                        "Connected while you use other apps."
                    }
                )
                else -> KeepAliveText(
                    title = "RemBrowse: pages kept running",
                    body = "Pages keep running while you use other apps. Turn this off in Settings → Tabs."
                )
            }
        }
    }
}
