package com.rembrowser.rembrowse.data

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.ClipData
import android.content.ClipDescription
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.os.Handler
import android.os.Looper
import android.os.PersistableBundle
import android.os.SystemClock

/** Lends a password to the clipboard. */
interface PasswordClipboard {
    /** Puts [password] on the clipboard, and takes it off again after a minute. */
    fun copy(password: String)
}

/**
 * Tells Android that what it copies is sensitive, so that it shows dots for it.
 *
 * A timer takes it off again. In the background Android may have stopped RemBrowse, and its timers,
 * by then: an alarm does it instead. It is of the kind that Battery Saver, too, lets through (seven
 * times an hour, on Android 13 once in nine minutes), and Android may let it come up to 45 seconds
 * late. While the device sleeps it waits: nobody pastes anything then.
 */
class AndroidPasswordClipboard(context: Context) : PasswordClipboard {
    private val clipboard = context.getSystemService(ClipboardManager::class.java)
    private val alarms = context.getSystemService(AlarmManager::class.java)
    private val timer = Handler(Looper.getMainLooper())
    private val clearLater = Runnable(::clear)
    private val alarm = PendingIntent.getBroadcast(
        context, 0, Intent(context, PasswordClipboardReceiver::class.java), PendingIntent.FLAG_IMMUTABLE
    )

    override fun copy(password: String) {
        val clip = ClipData.newPlainText("", password)
        clip.description.extras = PersistableBundle().apply {
            putBoolean(ClipDescription.EXTRA_IS_SENSITIVE, true)
            putBoolean(FROM_HERE, true)
        }
        clipboard.setPrimaryClip(clip)
        timer.removeCallbacks(clearLater)
        timer.postDelayed(clearLater, CLEAR_MILLIS)
        alarms.setAndAllowWhileIdle(AlarmManager.ELAPSED_REALTIME, SystemClock.elapsedRealtime() + CLEAR_MILLIS, alarm)
    }

    /**
     * Empties the clipboard, unless something else has been copied since. Android says what is on
     * it only to the app in front, so from the background it is emptied without looking: the user
     * may lose something copied meanwhile, but no password is left lying about.
     */
    fun clear() {
        timer.removeCallbacks(clearLater)
        alarms.cancel(alarm)
        val description = clipboard.primaryClipDescription
        if (description != null && description.extras?.getBoolean(FROM_HERE) != true) return
        clipboard.clearPrimaryClip()
    }

    private companion object {
        const val CLEAR_MILLIS = 60_000L

        /** Marks what [copy] put there. */
        const val FROM_HERE = "com.rembrowser.rembrowse.PASSWORD"
    }
}

/** The alarm of [AndroidPasswordClipboard]: a password was copied a minute ago. */
class PasswordClipboardReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) = AndroidPasswordClipboard(context.applicationContext).clear()
}
