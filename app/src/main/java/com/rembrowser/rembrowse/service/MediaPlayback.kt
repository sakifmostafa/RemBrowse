package com.rembrowser.rembrowse.service

import com.rembrowser.rembrowse.model.MediaAction
import com.rembrowser.rembrowse.model.MediaCommand
import com.rembrowser.rembrowse.model.MediaPosition
import com.rembrowser.rembrowse.model.MediaPresence
import com.rembrowser.rembrowse.model.TabMedia
import com.rembrowser.rembrowse.util.UrlResolver

/** A tab with media, and the page it is on. */
data class MediaTab(val tabId: String, val media: TabMedia, val pageTitle: String, val pageUrl: String)

/** What the notification, the lock screen and media keys show and control. */
data class NowPlaying(
    val tabId: String,
    val title: String,
    /** The artist and the site; blank for a private tab. */
    val subtitle: String,
    val artworkUrl: String?,
    /** The page that names [artworkUrl]. */
    val pageUrl: String?,
    val playing: Boolean,
    val actions: Set<MediaAction>,
    val position: MediaPosition?,
    /** It is over, and there is nothing left to play or pause. */
    val ended: Boolean = false
) {
    companion object {
        /** All that is said of a private tab, on a lock screen others can see. */
        const val PRIVATE_TITLE = "Private tab"

        fun of(tab: MediaTab): NowPlaying {
            val media = tab.media
            val site = UrlResolver.extractDisplayHost(tab.pageUrl)
            return NowPlaying(
                tabId = tab.tabId,
                title = if (media.isPrivate) PRIVATE_TITLE else media.title.ifBlank { tab.pageTitle }.ifBlank { site },
                subtitle = if (media.isPrivate) "" else listOf(media.artist, site).filter { it.isNotBlank() }.distinct().joinToString(" · "),
                artworkUrl = media.artworkUrl.takeUnless { media.isPrivate },
                pageUrl = tab.pageUrl.takeUnless { media.isPrivate },
                playing = media.playing,
                actions = media.actions,
                // How long it is may give away what it is
                position = media.position.takeUnless { media.isPrivate },
                ended = media.presence == MediaPresence.ENDED
            )
        }
    }
}

/** Android's answer to a request for audio focus. [LATER]: during a call, say; it is given after. */
enum class FocusAnswer { GRANTED, LATER, REFUSED }

/** The Android side of [MediaPlayback], behind an interface for the tests. */
interface MediaPlaybackOutput {
    /** Shows or updates the controls, and starts the service behind them unless it runs. */
    fun show(now: NowPlaying)
    fun hide()
    fun requestFocus(): FocusAnswer
    fun abandonFocus()

    /** Whether to listen for headphones being unplugged. */
    fun watchHeadphones(watch: Boolean)

    /**
     * Whether the processor must stay awake with the screen off. The engine sees to that only for
     * what began to play on screen, not for the next track.
     */
    fun stayAwake(awake: Boolean)

    /** Whether sound is coming out now. */
    fun isSounding(): Boolean
}

/**
 * Where everything about media outside the browser's window comes together: which tab the
 * controls belong to, when the foreground service runs, and who has the sound. One per process
 * ([com.rembrowser.rembrowse.RemBrowseApplication]). GeckoView does none of this itself: it
 * neither asks for audio focus nor notices headphones being unplugged.
 *
 * - The controls belong to the tab that last began to play. While it is paused they stay for
 *   [PAUSED_FOR_MILLIS], and the service with them: without it Android would freeze the app, and
 *   Play would do nothing.
 * - When it ends they stay for [ENDED_FOR_MILLIS]. Many pages put the next track in a moment later,
 *   and Android wouldn't let the service start again from the background.
 * - Something short that wants the sound (a notification) lowers it: Android does that by itself
 *   for an app that doesn't ask to be told.
 *
 * Main thread only.
 */
class MediaPlayback(
    private val output: MediaPlaybackOutput,
    /** Runs a block after some milliseconds; what it returns calls that off. */
    private val after: (millis: Long, block: () -> Unit) -> (() -> Unit)
) {
    /**
     * A browser window's side of this. A window closed and opened again at once is two for a
     * moment, and the old one may stop and clear up after the new one has started. What it still
     * says is not heard once a newer window has taken over, as with
     * [com.rembrowser.rembrowse.viewmodel.BrowserViewModel.handOver].
     */
    inner class Window internal constructor(
        /** Hands a command to a tab's page. */
        internal val send: (tabId: String, command: MediaCommand) -> Unit
    ) {
        private inline fun ifCurrent(block: () -> Unit) {
            if (window === this) block()
        }

        /** Every tab with media, as it is now. */
        fun setTabs(now: List<MediaTab>) = ifCurrent { this@MediaPlayback.setTabs(now) }
        fun setWindowShown(shown: Boolean) = ifCurrent { this@MediaPlayback.setWindowShown(shown) }

        /** Settings → Tabs: whether media plays on while the window is away. */
        fun setMayPlayInBackground(allowed: Boolean) = ifCurrent { this@MediaPlayback.setMayPlayInBackground(allowed) }
        fun pause(tabId: String) = ifCurrent { command(tabId, MediaCommand.Pause) }

        /** The window is gone for good, and what it played with it. */
        fun close() = ifCurrent {
            this@MediaPlayback.setTabs(emptyList())
            window = null
        }
    }

    private var window: Window? = null

    /** A browser window opened, with its pages reached through [send]. What an older one plays stops. */
    fun takeOver(send: (tabId: String, command: MediaCommand) -> Unit): Window {
        stopAll()
        setTabs(emptyList())
        windowShown = true
        mayPlayInBackground = true
        return Window(send).also { window = it }
    }

    private fun send(tabId: String, command: MediaCommand) {
        window?.send?.invoke(tabId, command)
    }

    private var tabs: Map<String, MediaTab> = emptyMap()

    /** When each tab last began to play, as a count that only rises. */
    private val began = mutableMapOf<String, Long>()
    private var beganCount = 0L

    /** Tabs told to be quiet whose page hasn't said yet that it is: they no longer count as playing. */
    private val quieted = mutableSetOf<String>()

    /** Tabs paused for a call or the like, to go on after it. */
    private val interrupted = mutableSetOf<String>()

    private var hasFocus = false
    private var awaitsFocus = false
    private var watchesHeadphones = false
    private var windowShown = true
    private var mayPlayInBackground = true
    private var callOffHiding: (() -> Unit)? = null
    private var staysAwake = false
    private var silentChecks = 0
    private var callOffChecks: (() -> Unit)? = null
    private var hiding: Hiding? = null

    private data class Hiding(val tabId: String, val ended: Boolean)

    /** What the controls show; null while there are none. */
    var current: NowPlaying? = null
        private set

    private fun plays(tab: MediaTab) = tab.media.audible && tab.tabId !in quieted
    private fun playing() = tabs.values.filter(::plays).map { it.tabId }

    private fun setTabs(now: List<MediaTab>) {
        val before = tabs
        tabs = now.associateBy { it.tabId }
        began.keys.retainAll(tabs.keys)
        quieted.retainAll(tabs.keys)
        interrupted.retainAll(tabs.keys)
        for (tab in now) {
            if (!tab.media.playing) quieted -= tab.tabId
            if (tab.media.presence == MediaPresence.ENDED) interrupted -= tab.tabId
            if (plays(tab) && before[tab.tabId]?.media?.audible != true) {
                began[tab.tabId] = ++beganCount
                interrupted -= tab.tabId
            }
        }
        // A page may start something by itself while the window is away
        if (!windowShown && !mayPlayInBackground) stopAll() else update()
    }

    private fun setMayPlayInBackground(allowed: Boolean) {
        mayPlayInBackground = allowed
        if (!allowed && !windowShown) stopAll()
    }

    private fun setWindowShown(shown: Boolean) {
        windowShown = shown
        if (shown) {
            // Android refuses the service while the window is away: this starts it after all
            current?.let(output::show)
        } else if (!mayPlayInBackground) {
            stopAll()
        }
    }

    /** From the notification, the lock screen, a headset or the keyboard, for the tab shown there. */
    fun command(command: MediaCommand) {
        val tabId = current?.tabId ?: return
        command(tabId, command)
        if (command == MediaCommand.Stop) {
            began -= tabId
            update()
        }
    }

    fun command(tabId: String, command: MediaCommand) {
        when (command) {
            MediaCommand.Play -> quieted -= tabId
            MediaCommand.Pause, MediaCommand.Stop -> interrupted -= tabId
            else -> Unit
        }
        send(tabId, command)
        update()
    }

    fun toggle(tabId: String) {
        val playing = tabs[tabId]?.media?.playing ?: return
        command(tabId, if (playing) MediaCommand.Pause else MediaCommand.Play)
    }

    /** The notification was swiped away: what plays stops, as nothing is left to control it with. */
    fun dismissed() = stopAll()

    /** The sound would come out of the speaker instead: everything pauses. */
    fun headphonesUnplugged() {
        quiet(MediaCommand.Pause)
        update()
    }

    fun focusLost(forNow: Boolean) {
        hasFocus = false
        awaitsFocus = forNow
        if (!forNow) interrupted.clear()
        val paused = quiet(MediaCommand.FocusLost(forNow))
        if (forNow) interrupted += paused
        update()
    }

    fun focusBack() {
        hasFocus = true
        awaitsFocus = false
        val resuming = interrupted.toList()
        interrupted.clear()
        quieted -= resuming.toSet()
        resuming.forEach { send(it, MediaCommand.FocusBack) }
        // Kept for the pages to go on with; should none do so, it is given up with the controls
        if (resuming.isEmpty()) update() else hideLater(current?.let { Hiding(it.tabId, ended = false) })
    }

    private fun quiet(command: MediaCommand): List<String> {
        val playing = playing()
        quieted += playing
        playing.forEach { send(it, command) }
        return playing
    }

    private fun stopAll() {
        quiet(MediaCommand.Pause)
        interrupted.clear()
        began.clear()
        update()
    }

    private fun update() {
        updateFocus()
        val playing = playing()
        if (watchesHeadphones != playing.isNotEmpty()) {
            watchesHeadphones = playing.isNotEmpty()
            output.watchHeadphones(watchesHeadphones)
        }

        val shown = began.maxByOrNull { it.value }?.key?.let(tabs::get)
        updateAwake(playing.isNotEmpty() || shown?.media?.presence == MediaPresence.ENDED)
        if (shown == null) {
            hideLater(null)
            if (current != null) {
                current = null
                output.hide()
            }
            return
        }
        val ended = shown.media.presence == MediaPresence.ENDED
        hideLater(Hiding(shown.tabId, ended).takeUnless { it.tabId in playing || it.tabId in interrupted })
        // Its page may be another one already, which isn't what played
        val now = current?.takeIf { ended && it.tabId == shown.tabId }
            ?.copy(playing = false, actions = emptySet(), position = NowPlaying.of(shown).position, ended = true)
            ?: NowPlaying.of(shown)
        if (now == current) return
        current = now
        output.show(now)
    }

    /**
     * "Playing" only means not paused: a radio stream that lost its connection says so all night.
     * So the processor is let go of after [SILENT_CHECKS] checks without any sound, and kept awake
     * again when a check hears some. Positions wouldn't do, as a live stream may report none. The
     * checks go on meanwhile, but wake nothing: they wait while the device sleeps, and while there
     * is sound Android keeps it awake.
     */
    private fun updateAwake(wanted: Boolean) {
        if (!wanted) {
            callOffChecks?.invoke()
            callOffChecks = null
            silentChecks = 0
        } else if (callOffChecks == null) {
            checkSoundLater()
        }
        val awake = wanted && silentChecks < SILENT_CHECKS
        if (staysAwake == awake) return
        staysAwake = awake
        output.stayAwake(awake)
    }

    private fun checkSoundLater() {
        callOffChecks = after(SOUND_CHECK_MILLIS) {
            silentChecks = if (output.isSounding()) 0 else silentChecks + 1
            checkSoundLater()
            updateAwake(wanted = true)
        }
    }

    private fun updateFocus() {
        if (playing().isNotEmpty()) {
            if (hasFocus) return
            when (output.requestFocus()) {
                FocusAnswer.GRANTED -> {
                    hasFocus = true
                    awaitsFocus = false
                }
                FocusAnswer.LATER -> {
                    awaitsFocus = true
                    interrupted += quiet(MediaCommand.FocusLost(forNow = true))
                }
                FocusAnswer.REFUSED -> quiet(MediaCommand.FocusLost(forNow = false))
            }
        } else if ((hasFocus || awaitsFocus) && interrupted.isEmpty()) {
            hasFocus = false
            awaitsFocus = false
            output.abandonFocus()
        }
    }

    /** Takes the controls away a while after what they show was paused or ended; null calls it off. */
    private fun hideLater(next: Hiding?) {
        if (next == hiding) return
        callOffHiding?.invoke()
        hiding = next
        callOffHiding = next?.let {
            after(if (it.ended) ENDED_FOR_MILLIS else PAUSED_FOR_MILLIS) {
                hiding = null
                callOffHiding = null
                began.keys.retainAll((playing() + interrupted).toSet())
                update()
            }
        }
    }

    companion object {
        /** How long the controls of something paused stay. */
        const val PAUSED_FOR_MILLIS = 5 * 60_000L

        /** How long they wait for something to follow what ended. */
        const val ENDED_FOR_MILLIS = 60_000L

        /** How often it is checked that what plays can be heard, and how many silent checks are too many. */
        const val SOUND_CHECK_MILLIS = 50_000L
        const val SILENT_CHECKS = 6
    }
}
