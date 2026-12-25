package com.rembrowser.rembrowse.engine

import android.os.SystemClock
import android.util.Log
import com.rembrowser.rembrowse.model.MediaAction
import com.rembrowser.rembrowse.model.MediaCommand
import com.rembrowser.rembrowse.model.MediaPosition
import com.rembrowser.rembrowse.model.MediaPresence
import com.rembrowser.rembrowse.model.TabMedia
import com.rembrowser.rembrowse.model.VideoSize
import org.mozilla.gecko.util.ImageResource
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.Image
import org.mozilla.geckoview.MediaSession

/**
 * What one tab's page plays, gathered from the engine's reports into a [TabMedia], and the way
 * back to it for [MediaCommand]s.
 *
 * The engine only reports media worth controlling: not a sound of under three seconds, a muted
 * video that isn't fullscreen, a call, or sound a page makes with Web Audio alone.
 */
internal class GeckoTabMedia(
    private val isPrivate: Boolean,
    private val now: () -> Long = SystemClock::elapsedRealtime,
    private val onChanged: (TabMedia?) -> Unit
) : MediaSession.Delegate {

    /** The engine hands its controls over with its reports and nowhere else. */
    private var controls: MediaSession? = null
    private var current: TabMedia? = null
    private var muted = false

    /** The page fills the screen, and whether the engine has said with which video. */
    private var pageFullscreen = false
    private var fullscreenReported = false

    /** Kept when a video ends: the next one of a playlist plays in the same fullscreen. */
    private var fullscreenVideo: VideoSize? = null

    private fun controlled(): TabMedia = current?.takeIf { it.presence == MediaPresence.CONTROLLED }
        ?: TabMedia(muted = muted, isPrivate = isPrivate, fullscreenVideo = fullscreenVideo)

    override fun onActivated(session: GeckoSession, mediaSession: MediaSession) {
        controls = mediaSession
        // A new engine window for the tab knows nothing of the mute
        if (muted) mediaSession.muteAudio(true)
        set(controlled())
    }

    // Also between two tracks, so what is known stays: a mute, which the engine keeps too, and
    // the video's place on the screen
    override fun onDeactivated(session: GeckoSession, mediaSession: MediaSession) {
        stopped()
        change { it.copy(presence = MediaPresence.ENDED) }
    }

    override fun onMetadata(session: GeckoSession, mediaSession: MediaSession, meta: MediaSession.Metadata) = change {
        it.copy(
            title = meta.title.orEmpty().trim(),
            artist = meta.artist.orEmpty().trim(),
            artworkUrl = meta.artwork?.let(::artworkAddress)
        )
    }

    override fun onFeatures(session: GeckoSession, mediaSession: MediaSession, features: Long) = change {
        it.copy(actions = actionsOf(features))
    }

    override fun onPlay(session: GeckoSession, mediaSession: MediaSession) {
        controls = mediaSession
        val media = controlled()
        // The engine says which video fills the screen only while something is playable: of one
        // started in fullscreen it has said nothing
        if (fullscreenVideo == null && pageFullscreen && !fullscreenReported) fullscreenVideo = VideoSize(0, 0)
        // It stood still until now
        val position = if (media.playing) media.position else media.position?.copy(atMillis = now())
        set(media.copy(playing = true, position = position, fullscreenVideo = fullscreenVideo))
    }

    override fun onPause(session: GeckoSession, mediaSession: MediaSession) = stopped()

    override fun onStop(session: GeckoSession, mediaSession: MediaSession) = stopped()

    private fun stopped() = change {
        if (it.playing) it.copy(playing = false, position = it.position?.playedOnTo(now())) else it
    }

    override fun onPositionState(session: GeckoSession, mediaSession: MediaSession, state: MediaSession.PositionState) =
        change { it.copy(position = MediaPosition(state.duration, state.position, state.playbackRate, now())) }

    override fun onFullscreen(
        session: GeckoSession,
        mediaSession: MediaSession,
        enabled: Boolean,
        meta: MediaSession.ElementMetadata?
    ) {
        fullscreenReported = enabled
        fullscreenVideo =
            meta?.takeIf { enabled && it.videoTrackCount > 0 }?.let { VideoSize(it.width.toInt(), it.height.toInt()) }
        current?.let { set(it.copy(fullscreenVideo = fullscreenVideo)) }
    }

    /** The page went into or out of fullscreen, whatever it shows there. */
    fun onPageFullscreen(fullscreen: Boolean) {
        pageFullscreen = fullscreen
        if (!fullscreen) {
            fullscreenReported = false
            fullscreenVideo = null
            current?.let { set(it.copy(fullscreenVideo = null)) }
        }
    }

    /** The page's process ended, and what it played with it; a dead page reports nothing. */
    fun onPageGone() {
        controls = null
        pageFullscreen = false
        fullscreenReported = false
        fullscreenVideo = null
        set(if (muted) muteOnly() else null)
    }

    fun perform(command: MediaCommand) {
        if (command is MediaCommand.Mute) {
            muted = command.muted
            val media = current
            set(if (media?.presence == MediaPresence.MUTE_ONLY && !muted) null else media?.copy(muted = muted))
        }
        val controls = controls ?: return
        when (command) {
            MediaCommand.Play -> controls.play()
            MediaCommand.Pause -> controls.pause()
            MediaCommand.Stop -> controls.stop()
            MediaCommand.Next -> controls.nextTrack()
            MediaCommand.Previous -> controls.previousTrack()
            MediaCommand.SeekForward -> controls.seekForward()
            MediaCommand.SeekBackward -> controls.seekBackward()
            is MediaCommand.SeekTo -> controls.seekTo(command.seconds, false)
            is MediaCommand.Mute -> controls.muteAudio(command.muted)
            is MediaCommand.FocusLost -> controls.notifySystemAudioFocusChange(
                if (command.forNow) {
                    MediaSession.SYSTEM_AUDIO_FOCUS_TRANSIENT_LOSS
                } else {
                    MediaSession.SYSTEM_AUDIO_FOCUS_PERMANENT_LOSS
                }
            )
            MediaCommand.FocusBack -> controls.notifySystemAudioFocusChange(MediaSession.SYSTEM_AUDIO_FOCUS_GAIN)
        }
    }

    private fun muteOnly() = TabMedia(muted = true, isPrivate = isPrivate, presence = MediaPresence.MUTE_ONLY)

    /** Only for media the engine still controls: a late report must not bring back what has ended. */
    private inline fun change(to: (TabMedia) -> TabMedia) {
        current?.takeIf { it.presence == MediaPresence.CONTROLLED }?.let { set(to(it)) }
    }

    private fun set(media: TabMedia?) {
        if (media == current) return
        current = media
        onChanged(media)
    }

    companion object {
        private const val TAG = "GeckoTabMedia"

        /** The size artwork is picked and shown at, in pixels. */
        const val ARTWORK_SIZE = 512

        private val ACTIONS = mapOf(
            MediaSession.Feature.PLAY to MediaAction.PLAY,
            MediaSession.Feature.PAUSE to MediaAction.PAUSE,
            MediaSession.Feature.STOP to MediaAction.STOP,
            MediaSession.Feature.SEEK_TO to MediaAction.SEEK_TO,
            MediaSession.Feature.SEEK_FORWARD to MediaAction.SEEK_FORWARD,
            MediaSession.Feature.SEEK_BACKWARD to MediaAction.SEEK_BACKWARD,
            MediaSession.Feature.NEXT_TRACK to MediaAction.NEXT,
            MediaSession.Feature.PREVIOUS_TRACK to MediaAction.PREVIOUS
        )

        internal fun actionsOf(features: Long): Set<MediaAction> =
            ACTIONS.filterKeys { features and it != 0L }.values.toSet()

        /**
         * Where [image] is. GeckoView offers only `getBitmap`, which has the engine fetch the
         * picture as the browser itself, from any address the page wrote; the address is taken
         * instead, for [MediaArtwork] to fetch as site icons are. Null if a later GeckoView
         * keeps it elsewhere: the notification is then without a picture (GeckoTabMediaTest).
         */
        internal fun artworkAddress(image: Image): String? = runCatching {
            val images = Image::class.java.getDeclaredField("mCollection").apply { isAccessible = true }.get(image)
            (images as ImageResource.Collection).getBest(ARTWORK_SIZE)?.src
        }.onFailure { Log.w(TAG, "Couldn't tell where a page's artwork is", it) }.getOrNull()
    }
}
