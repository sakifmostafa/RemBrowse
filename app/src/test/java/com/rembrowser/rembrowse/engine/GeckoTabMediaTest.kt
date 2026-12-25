package com.rembrowser.rembrowse.engine

import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.model.MediaAction
import com.rembrowser.rembrowse.model.MediaCommand
import com.rembrowser.rembrowse.model.MediaPresence
import com.rembrowser.rembrowse.model.TabMedia
import com.rembrowser.rembrowse.model.VideoSize
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.gecko.util.GeckoBundle
import org.mozilla.geckoview.GeckoSession
import org.mozilla.geckoview.Image
import org.mozilla.geckoview.MediaSession
import org.robolectric.annotation.Config

/** What the engine reports of a page's media, put together, and commands going back to it. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class GeckoTabMediaTest {

    private class Controls(session: GeckoSession) : MediaSession(session) {
        val calls = mutableListOf<String>()
        override fun play() { calls += "play" }
        override fun pause() { calls += "pause" }
        override fun muteAudio(mute: Boolean) { calls += "mute $mute" }
        override fun seekTo(time: Double, fast: Boolean) { calls += "seek $time" }
        override fun notifySystemAudioFocusChange(change: Int) { calls += "focus $change" }
    }

    private class Meta(title: String, artist: String?, artwork: Image?) : MediaSession.Metadata(title, artist, null, artwork)
    private class Position(position: Double) : MediaSession.PositionState(100.0, position, 1.0)

    private val session = GeckoSession()
    private val controls = Controls(session)
    private var now = 0L
    private var reported: TabMedia? = null
    private val media = GeckoTabMedia(isPrivate = false, now = { now }) { reported = it }

    private fun fullscreenVideo() = MediaSession.ElementMetadata("https://video.example/a.mp4", 10.0, 1280, 720, 1, 1)

    @Test
    fun aPagePlaying_isPutTogetherFromItsReports() {
        media.onActivated(session, controls)
        media.onMetadata(session, controls, Meta(" Song ", null, null))
        media.onFeatures(session, controls, MediaSession.Feature.NEXT_TRACK or MediaSession.Feature.PAUSE)
        media.onPlay(session, controls)
        assertEquals(TabMedia(playing = true, title = "Song", actions = setOf(MediaAction.NEXT, MediaAction.PAUSE)), reported)

        media.onDeactivated(session, controls)
        assertEquals(MediaPresence.ENDED, reported!!.presence)
        assertFalse(reported!!.playing)
        // What comes after the end brings nothing back
        media.onMetadata(session, controls, Meta("Late", null, null))
        assertEquals("Song", reported!!.title)

        // The next track starts afresh
        media.onActivated(session, controls)
        media.onPlay(session, controls)
        assertEquals(TabMedia(playing = true), reported)
    }

    @Test
    fun thePositionStandsStillWhilePaused() {
        media.onActivated(session, controls)
        media.onPlay(session, controls)
        media.onPositionState(session, controls, Position(5.0))
        now = 10_000
        media.onPause(session, controls)
        assertEquals(15.0, reported!!.position!!.position, 0.01)
        now = 60_000
        media.onPlay(session, controls)
        assertEquals(15.0, reported!!.position!!.position, 0.01)
        assertEquals(60_000L, reported!!.position!!.atMillis)
    }

    @Test
    fun aMuteOutlivesTheMediaItWasMadeOn() {
        media.onActivated(session, controls)
        media.perform(MediaCommand.Mute(true))
        assertTrue(reported!!.muted)
        media.onDeactivated(session, controls)
        assertTrue("The engine keeps it too, so the tab must say so", reported!!.muted)

        media.onActivated(session, controls)
        assertTrue(reported!!.muted)
        assertEquals(listOf("mute true", "mute true"), controls.calls)
    }

    @Test
    fun aMutedTabWhoseMediaEnded_canBeUnmuted() {
        media.onActivated(session, controls)
        media.perform(MediaCommand.Mute(true))
        media.onDeactivated(session, controls)
        media.perform(MediaCommand.Mute(false))
        assertFalse(reported!!.muted)
        assertEquals("mute false", controls.calls.last())
    }

    @Test
    fun afterACrash_aTabIsCalledMutedOnlyOnceItIsAgain() {
        media.onActivated(session, controls)
        media.perform(MediaCommand.Mute(true))
        media.onPageGone()
        assertNull("The page that follows may be heard", reported)

        val reopened = Controls(session)
        media.onActivated(session, reopened)
        assertEquals(listOf("mute true"), reopened.calls)
        assertTrue(reported!!.muted)
    }

    @Test
    fun commandsReachTheEngine_untilThePageIsGone() {
        media.perform(MediaCommand.Play)
        assertTrue("Nothing to control yet", controls.calls.isEmpty())
        media.onActivated(session, controls)
        media.perform(MediaCommand.SeekTo(12.0))
        media.perform(MediaCommand.FocusLost(forNow = true))
        media.perform(MediaCommand.FocusLost(forNow = false))
        media.perform(MediaCommand.FocusBack)
        assertEquals(
            listOf(
                "seek 12.0",
                "focus ${MediaSession.SYSTEM_AUDIO_FOCUS_TRANSIENT_LOSS}",
                "focus ${MediaSession.SYSTEM_AUDIO_FOCUS_PERMANENT_LOSS}",
                "focus ${MediaSession.SYSTEM_AUDIO_FOCUS_GAIN}"
            ),
            controls.calls
        )
        media.onPageGone()
        assertNull(reported)
        media.perform(MediaCommand.Play)
        assertEquals(4, controls.calls.size)
    }

    @Test
    fun aFullscreenVideo_isKnownUntilThePageLeavesFullscreen() {
        media.onActivated(session, controls)
        media.onPlay(session, controls)
        media.onPageFullscreen(true)
        media.onFullscreen(session, controls, true, fullscreenVideo())
        assertEquals(VideoSize(1280, 720), reported!!.fullscreenVideo)
        media.onPageFullscreen(false)
        assertNull(reported!!.fullscreenVideo)
    }

    @Test
    fun aPlaylistsNextVideo_countsAsFullscreenToo_thoughTheEngineDoesntSaySoAgain() {
        media.onActivated(session, controls)
        media.onPlay(session, controls)
        media.onPageFullscreen(true)
        media.onFullscreen(session, controls, true, fullscreenVideo())
        media.onDeactivated(session, controls)
        assertEquals("The small window has something to stay for", VideoSize(1280, 720), reported!!.fullscreenVideo)
        media.onActivated(session, controls)
        media.onPlay(session, controls)
        assertEquals(VideoSize(1280, 720), reported!!.fullscreenVideo)

        media.onDeactivated(session, controls)
        media.onPageFullscreen(false)
        assertNull(reported!!.fullscreenVideo)
    }

    @Test
    fun somethingFullscreenThatIsNoVideo_isNotTakenForOne() {
        media.onActivated(session, controls)
        media.onPageFullscreen(true)
        media.onFullscreen(session, controls, true, null)
        media.onPlay(session, controls)
        assertNull(reported!!.fullscreenVideo)
    }

    @Test
    fun aVideoStartedOnceFullscreen_countsAsOne_thoughTheEngineSaidNothing() {
        media.onPageFullscreen(true)
        media.onActivated(session, controls)
        media.onPlay(session, controls)
        assertEquals(VideoSize(0, 0), reported!!.fullscreenVideo)
    }

    /** GeckoView keeps the address to itself: this fails when a new version keeps it elsewhere. */
    @Test
    fun theArtworksAddress_canStillBeReadFromGeckoView() {
        val picture = GeckoBundle().apply {
            putString("src", "https://cdn.example/cover.png")
            putString("sizes", "512x512")
            putString("type", "image/png")
        }
        val bundle = GeckoBundle().apply {
            putString("title", "Song")
            putBundleArray("artwork", arrayOf(picture))
        }
        val fromBundle = MediaSession.Metadata::class.java.getDeclaredMethod("fromBundle", GeckoBundle::class.java)
        val metadata = fromBundle.apply { isAccessible = true }.invoke(null, bundle) as MediaSession.Metadata
        media.onActivated(session, controls)
        media.onMetadata(session, controls, metadata)
        assertEquals("https://cdn.example/cover.png", reported!!.artworkUrl)
    }
}
