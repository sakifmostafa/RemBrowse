package com.rembrowser.rembrowse.service

import android.annotation.SuppressLint
import android.app.Notification
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.graphics.Bitmap
import android.media.AudioAttributes
import android.media.AudioFocusRequest
import android.media.AudioManager
import android.media.MediaMetadata
import android.media.session.MediaSession
import android.media.session.PlaybackState
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.view.KeyEvent
import com.rembrowser.rembrowse.MainActivity
import com.rembrowser.rembrowse.R
import com.rembrowser.rembrowse.model.MediaAction
import com.rembrowser.rembrowse.model.MediaCommand
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.launch

/**
 * [MediaPlayback]'s controls on Android: the platform's media session, which the lock screen,
 * headsets and keyboards talk to, the notification that shows it (Android draws its buttons from
 * the session's state), and audio focus.
 */
internal class AndroidMediaOutput(
    private val context: Context,
    private val scope: CoroutineScope,
    /** Fetches the picture the page at the first address names at the second. */
    private val loadArtwork: suspend (pageUrl: String, address: String) -> Bitmap?,
    private val playback: () -> MediaPlayback
) : MediaPlaybackOutput {

    private class Artwork(val address: String, val picture: Bitmap?)

    private val audio = context.getSystemService(AudioManager::class.java)
    private var session: MediaSession? = null
    private var shown: NowPlaying? = null
    private var artwork: Artwork? = null
    private var artworkJob: Job? = null

    private val focusRequest by lazy {
        AudioFocusRequest.Builder(AudioManager.AUDIOFOCUS_GAIN)
            .setAudioAttributes(AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_MEDIA).build())
            // Android itself lowers the sound for something short, and this app isn't told
            .setWillPauseWhenDucked(false)
            .setAcceptsDelayedFocusGain(true)
            .setOnAudioFocusChangeListener({ change ->
                when (change) {
                    AudioManager.AUDIOFOCUS_GAIN -> playback().focusBack()
                    AudioManager.AUDIOFOCUS_LOSS -> playback().focusLost(forNow = false)
                    AudioManager.AUDIOFOCUS_LOSS_TRANSIENT -> playback().focusLost(forNow = true)
                }
            }, Handler(Looper.getMainLooper()))
            .build()
    }

    private val headphones = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == AudioManager.ACTION_AUDIO_BECOMING_NOISY) playback().headphonesUnplugged()
        }
    }

    override fun show(now: NowPlaying) {
        shown = now
        val session = session ?: newSession().also { session = it }
        fetchArtwork(now)
        session.setMetadata(metadataOf(now, pictureFor(now)))
        session.setPlaybackState(stateOf(now))
        session.setSessionActivity(openTab(now.tabId))
        session.isActive = true
        MediaPlaybackService.show(context, notification(now, session))
    }

    override fun hide() {
        shown = null
        artworkJob?.cancel()
        artwork = null
        MediaPlaybackService.stop()
        session?.release()
        session = null
    }

    override fun requestFocus(): FocusAnswer = when (audio.requestAudioFocus(focusRequest)) {
        AudioManager.AUDIOFOCUS_REQUEST_GRANTED -> FocusAnswer.GRANTED
        AudioManager.AUDIOFOCUS_REQUEST_DELAYED -> FocusAnswer.LATER
        else -> FocusAnswer.REFUSED
    }

    override fun abandonFocus() {
        audio.abandonAudioFocusRequest(focusRequest)
    }

    override fun watchHeadphones(watch: Boolean) {
        if (watch) {
            context.registerReceiver(
                headphones,
                IntentFilter(AudioManager.ACTION_AUDIO_BECOMING_NOISY),
                Context.RECEIVER_NOT_EXPORTED
            )
        } else {
            context.unregisterReceiver(headphones)
        }
    }

    private val wakeLock by lazy {
        context.getSystemService(PowerManager::class.java)
            .newWakeLock(PowerManager.PARTIAL_WAKE_LOCK, "RemBrowse:media")
            .apply { setReferenceCounted(false) }
    }

    // For as long as something can be heard, which may be all night (see MediaPlayback.updateAwake)
    @SuppressLint("WakelockTimeout", "Wakelock")
    override fun stayAwake(awake: Boolean) = if (awake) wakeLock.acquire() else wakeLock.release()

    // Of any app, but while RemBrowse has the sound the others are quiet
    override fun isSounding(): Boolean = audio.isMusicActive

    /** A media key pressed in the browser's own window, where the page would take it; false without controls. */
    fun mediaKey(event: KeyEvent): Boolean = session?.controller?.dispatchMediaButtonEvent(event) == true

    private fun newSession() = MediaSession(context, "RemBrowse").apply {
        setCallback(object : MediaSession.Callback() {
            override fun onPlay() = playback().command(MediaCommand.Play)
            override fun onPause() = playback().command(MediaCommand.Pause)
            override fun onStop() = playback().command(MediaCommand.Stop)
            override fun onSkipToNext() = playback().command(MediaCommand.Next)
            override fun onSkipToPrevious() = playback().command(MediaCommand.Previous)
            override fun onFastForward() = playback().command(MediaCommand.SeekForward)
            override fun onRewind() = playback().command(MediaCommand.SeekBackward)
            override fun onSeekTo(pos: Long) = playback().command(MediaCommand.SeekTo(pos / 1000.0))
        }, Handler(Looper.getMainLooper()))
    }

    private fun pictureFor(now: NowPlaying): Bitmap? =
        artwork?.takeIf { it.address == now.artworkUrl }?.picture

    private fun fetchArtwork(now: NowPlaying) {
        val address = now.artworkUrl
        if (address == artwork?.address) return
        artworkJob?.cancel()
        artwork = null
        if (address == null || now.pageUrl == null) return
        // Noted before it is there, so it is asked for once, also when it can't be had
        artwork = Artwork(address, null)
        artworkJob = scope.launch {
            val picture = loadArtwork(now.pageUrl, address) ?: return@launch
            artwork = Artwork(address, picture)
            shown?.takeIf { it.artworkUrl == address }?.let(::show)
        }
    }

    private fun openTab(tabId: String): PendingIntent = PendingIntent.getActivity(
        context,
        REQUEST_OPEN_TAB,
        Intent(context, MainActivity::class.java).setAction(ACTION_SHOW_TAB).putExtra(EXTRA_TAB_ID, tabId),
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    )

    private fun notification(now: NowPlaying, session: MediaSession): Notification {
        MediaPlaybackService.ensureChannel(context)
        return Notification.Builder(context, MediaPlaybackService.CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_stat_rembrowse)
            .setContentTitle(now.title)
            .setContentText(now.subtitle)
            .setLargeIcon(pictureFor(now))
            .setContentIntent(openTab(now.tabId))
            .setDeleteIntent(MediaActionReceiver.dismissed(context))
            .setStyle(Notification.MediaStyle().setMediaSession(session.sessionToken))
            // The controls belong on the lock screen; a private tab says nothing of itself in them
            .setVisibility(Notification.VISIBILITY_PUBLIC)
            .setCategory(Notification.CATEGORY_TRANSPORT)
            .setOnlyAlertOnce(true)
            .setShowWhen(false)
            .setForegroundServiceBehavior(Notification.FOREGROUND_SERVICE_IMMEDIATE)
            .build()
    }

    companion object {
        const val ACTION_SHOW_TAB = "com.rembrowser.rembrowse.action.SHOW_TAB"
        const val EXTRA_TAB_ID = "tabId"
        private const val REQUEST_OPEN_TAB = 2

        internal fun metadataOf(now: NowPlaying, picture: Bitmap?): MediaMetadata = MediaMetadata.Builder()
            .putString(MediaMetadata.METADATA_KEY_TITLE, now.title)
            .putString(MediaMetadata.METADATA_KEY_ARTIST, now.subtitle)
            .apply {
                // None for a live stream, which has no end
                now.position?.duration?.takeIf { it.isFinite() && it > 0 }
                    ?.let { putLong(MediaMetadata.METADATA_KEY_DURATION, (it * 1000).toLong()) }
                if (picture != null) putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, picture)
            }
            .build()

        internal fun stateOf(now: NowPlaying): PlaybackState {
            val state = if (now.playing) PlaybackState.STATE_PLAYING else PlaybackState.STATE_PAUSED
            val builder = PlaybackState.Builder().setActions(actionsOf(now))
            val at = now.position?.takeIf { it.position.isFinite() }
            return if (at == null) {
                builder.setState(state, PlaybackState.PLAYBACK_POSITION_UNKNOWN, 1f)
            } else {
                builder.setState(state, (at.position * 1000).toLong(), at.rate.toFloat(), at.atMillis)
            }.build()
        }

        private fun actionsOf(now: NowPlaying): Long {
            if (now.ended) return PlaybackState.ACTION_STOP
            val actions = now.actions
            // Always there: a page that names nothing can still be paused and played
            var bits = PlaybackState.ACTION_PLAY or PlaybackState.ACTION_PAUSE or PlaybackState.ACTION_PLAY_PAUSE or
                PlaybackState.ACTION_STOP
            if (MediaAction.NEXT in actions) bits = bits or PlaybackState.ACTION_SKIP_TO_NEXT
            if (MediaAction.PREVIOUS in actions) bits = bits or PlaybackState.ACTION_SKIP_TO_PREVIOUS
            if (MediaAction.SEEK_FORWARD in actions) bits = bits or PlaybackState.ACTION_FAST_FORWARD
            if (MediaAction.SEEK_BACKWARD in actions) bits = bits or PlaybackState.ACTION_REWIND
            if (MediaAction.SEEK_TO in actions && now.position != null) bits = bits or PlaybackState.ACTION_SEEK_TO
            return bits
        }
    }
}
