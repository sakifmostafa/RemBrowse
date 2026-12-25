package com.rembrowser.rembrowse.service

import android.app.Notification
import android.app.PendingIntent
import android.app.Service
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.ServiceInfo
import android.os.IBinder
import android.util.Log
import androidx.core.app.NotificationChannelCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.app.ServiceCompat
import androidx.core.content.ContextCompat
import com.rembrowser.rembrowse.R
import com.rembrowser.rembrowse.RemBrowseApplication

/**
 * The foreground service that keeps a page's music or video playing while RemBrowse is in the
 * background, and holds its notification. It does nothing else: [MediaPlayback] decides when it
 * runs. Started and stopped with the same care as [KeepAliveService], which explains it.
 */
class MediaPlaybackService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        startPending = false
        val wanted = latest
        // Required after startForegroundService, also when playback has ended meanwhile
        if (show(wanted ?: placeholder(this)) && wanted == null) end()
        return START_NOT_STICKY
    }

    override fun onDestroy() {
        if (running === this) running = null
        super.onDestroy()
    }

    private fun show(notification: Notification): Boolean = try {
        ServiceCompat.startForeground(
            this,
            NOTIFICATION_ID,
            notification,
            ServiceInfo.FOREGROUND_SERVICE_TYPE_MEDIA_PLAYBACK
        )
        running = this
        true
    } catch (e: RuntimeException) {
        Log.w(TAG, "Couldn't keep media playing in the background", e)
        end()
        false
    }

    private fun end() {
        if (running === this) running = null
        ServiceCompat.stopForeground(this, ServiceCompat.STOP_FOREGROUND_REMOVE)
        stopSelf()
    }

    companion object {
        private const val TAG = "MediaPlaybackService"
        const val CHANNEL_ID = "media_playback"
        private const val NOTIFICATION_ID = 0x5e56

        private var running: MediaPlaybackService? = null
        private var startPending = false

        /** What the service is to show; null once nothing plays. */
        private var latest: Notification? = null

        /** Starts the service showing [notification], or updates it. Android may refuse: then nothing shows. */
        fun show(context: Context, notification: Notification) {
            latest = notification
            running?.let {
                it.show(notification)
                return
            }
            if (startPending) return
            try {
                ContextCompat.startForegroundService(context, Intent(context, MediaPlaybackService::class.java))
                startPending = true
            } catch (e: RuntimeException) {
                Log.w(TAG, "Couldn't start keeping media playing in the background", e)
            }
        }

        fun stop() {
            latest = null
            running?.end()
        }

        fun ensureChannel(context: Context) {
            NotificationManagerCompat.from(context).createNotificationChannel(
                NotificationChannelCompat.Builder(CHANNEL_ID, NotificationManagerCompat.IMPORTANCE_LOW)
                    .setName("Media controls")
                    .setDescription("Shown while a page plays music or a video")
                    .setShowBadge(false)
                    .build()
            )
        }

        private fun placeholder(context: Context): Notification {
            ensureChannel(context)
            return Notification.Builder(context, CHANNEL_ID).setSmallIcon(R.drawable.ic_stat_rembrowse).build()
        }
    }
}

/**
 * The play and pause button of the picture-in-picture window, and the media notification being
 * swiped away. Not exported: only RemBrowse's own intents reach it.
 */
class MediaActionReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val playback = (context.applicationContext as RemBrowseApplication).mediaPlayback
        when (intent.action) {
            ACTION_TOGGLE -> intent.getStringExtra(EXTRA_TAB_ID)?.let(playback::toggle)
            ACTION_DISMISSED -> playback.dismissed()
        }
    }

    companion object {
        private const val ACTION_TOGGLE = "com.rembrowser.rembrowse.action.TOGGLE_MEDIA"
        private const val ACTION_DISMISSED = "com.rembrowser.rembrowse.action.MEDIA_DISMISSED"
        private const val EXTRA_TAB_ID = "tabId"

        fun toggle(context: Context, tabId: String): PendingIntent =
            pending(context, Intent(ACTION_TOGGLE).putExtra(EXTRA_TAB_ID, tabId))

        fun dismissed(context: Context): PendingIntent = pending(context, Intent(ACTION_DISMISSED))

        private fun pending(context: Context, intent: Intent): PendingIntent = PendingIntent.getBroadcast(
            context,
            0,
            intent.setClass(context, MediaActionReceiver::class.java),
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }
}
