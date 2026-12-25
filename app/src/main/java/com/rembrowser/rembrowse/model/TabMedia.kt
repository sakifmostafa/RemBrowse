package com.rembrowser.rembrowse.model

/** What a page lets the browser do with what it plays. */
enum class MediaAction { PLAY, PAUSE, STOP, SEEK_TO, SEEK_FORWARD, SEEK_BACKWARD, NEXT, PREVIOUS }

/** How far something has played, in seconds, as it was at [atMillis] (`SystemClock.elapsedRealtime`). */
data class MediaPosition(val duration: Double, val position: Double, val rate: Double, val atMillis: Long) {

    /** The position at [now], had it played on since [atMillis]. */
    fun playedOnTo(now: Long): MediaPosition {
        val reached = position + (now - atMillis).coerceAtLeast(0) / 1000.0 * rate
        val end = duration.takeIf { it.isFinite() && it > 0 } ?: Double.MAX_VALUE
        return copy(position = reached.coerceIn(0.0, end), atMillis = now)
    }
}

/** A video's own size in pixels; 0 when not known. */
data class VideoSize(val width: Int, val height: Int)

/** What the engine has of a tab's media. */
enum class MediaPresence {
    /** Playing or paused, and there to be controlled. */
    CONTROLLED,

    /** It ended, or its page went elsewhere. The next track may be on its way. */
    ENDED
}

/** The sound or video in a tab's page that can be controlled, as the page describes it. */
data class TabMedia(
    val playing: Boolean = false,
    /** Muted by the user in the tab's menu, not by the page. */
    val muted: Boolean = false,
    /** Blank when the page gives none. */
    val title: String = "",
    val artist: String = "",
    val artworkUrl: String? = null,
    val actions: Set<MediaAction> = emptySet(),
    val position: MediaPosition? = null,
    /** The video filling the screen; null when none does. */
    val fullscreenVideo: VideoSize? = null,
    /** In a private tab: nothing that says what it is may leave the browser's window. */
    val isPrivate: Boolean = false,
    val presence: MediaPresence = MediaPresence.CONTROLLED
) {
    val audible: Boolean get() = playing && !muted
}

/** What the browser asks of a tab's media. */
sealed interface MediaCommand {
    data object Play : MediaCommand
    data object Pause : MediaCommand
    data object Stop : MediaCommand
    data object Next : MediaCommand
    data object Previous : MediaCommand
    data object SeekForward : MediaCommand
    data object SeekBackward : MediaCommand
    data class SeekTo(val seconds: Double) : MediaCommand
    data class Mute(val muted: Boolean) : MediaCommand

    /** Another app has the sound now: for good, or [forNow] (a phone call), until [FocusBack]. */
    data class FocusLost(val forNow: Boolean) : MediaCommand
    data object FocusBack : MediaCommand
}

/** What the tab rail and the tab switcher show of a tab's sound. */
enum class TabSound(val label: String) {
    PLAYING("Playing sound"),
    MUTED("Muted")
}

/** Why the user's choice of picture-in-picture came to nothing. */
enum class VideoNotice(val message: String) {
    NOTHING_PLAYS("Play the video first, then try again."),
    NOT_ALLOWED("Android didn't open the small window. Check Picture-in-picture for RemBrowse in Android's settings.")
}

/** The video that would go into the picture-in-picture window, or is in it. */
data class ShrinkableVideo(
    val tabId: String,
    val playing: Boolean,
    val size: VideoSize?,
    /** It is over: the engine has nothing left to play again. */
    val ended: Boolean = false,
    /** In a private tab: shown over other apps only when the user asks for that. */
    val isPrivate: Boolean = false
) {
    /** Whether leaving RemBrowse makes it small by itself. A paused video is left behind, as in other apps. */
    val shrinksByItself: Boolean get() = playing && !isPrivate

    /** Width to height as Android accepts it for the window: between 1:2.39 and 2.39:1; 16:9 when not known. */
    val shape: Pair<Int, Int>
        get() {
            val (width, height) = size?.takeIf { it.width > 0 && it.height > 0 } ?: return 16 to 9
            return when {
                width > height * WIDEST -> 235 to 100
                height > width * WIDEST -> 100 to 235
                else -> width to height
            }
        }

    companion object {
        /** A little inside Android's own limit of 2.39. */
        private const val WIDEST = 2.35f

        /**
         * The one in a window of its own ([ownWindowTabId], from the menu), or else the one
         * filling the screen; null when neither is there.
         */
        fun of(fullscreenTabId: String?, ownWindowTabId: String?, media: Map<String, TabMedia>): ShrinkableVideo? {
            if (ownWindowTabId != null) {
                return ShrinkableVideo(ownWindowTabId, playing = media[ownWindowTabId]?.playing == true, size = null)
            }
            val video = media[fullscreenTabId] ?: return null
            val size = video.fullscreenVideo ?: return null
            val ended = video.presence == MediaPresence.ENDED
            return ShrinkableVideo(fullscreenTabId!!, video.playing, size, ended, video.isPrivate)
        }
    }
}
