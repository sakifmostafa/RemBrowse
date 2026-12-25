package com.rembrowser.rembrowse.service

import com.rembrowser.rembrowse.model.MediaCommand
import com.rembrowser.rembrowse.model.MediaPosition
import com.rembrowser.rembrowse.model.MediaPresence
import com.rembrowser.rembrowse.model.TabMedia
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which tab the media controls belong to, how long they stay, and who has the sound. */
class MediaPlaybackTest {

    private class FakeOutput : MediaPlaybackOutput {
        var shown: NowPlaying? = null
        var showCount = 0
        var answer = FocusAnswer.GRANTED
        var requests = 0
        var hasRequest = false
        var watching = false

        override fun show(now: NowPlaying) {
            shown = now
            showCount++
        }

        override fun hide() {
            shown = null
        }

        override fun requestFocus(): FocusAnswer {
            requests++
            hasRequest = answer != FocusAnswer.REFUSED
            return answer
        }

        override fun abandonFocus() {
            hasRequest = false
        }

        override fun watchHeadphones(watch: Boolean) {
            check(watching != watch) { "Registered or let go of twice" }
            watching = watch
        }

        var awake = false
        var sounding = true
        override fun isSounding() = sounding

        override fun stayAwake(awake: Boolean) {
            check(this.awake != awake) { "Taken or let go of twice" }
            this.awake = awake
        }
    }

    private val output = FakeOutput()
    private val timers = mutableListOf<() -> Unit>()
    private var waited = 0L
    private var soundCheck: (() -> Unit)? = null
    private val playback = MediaPlayback(output, after = { millis, block ->
        if (millis == MediaPlayback.SOUND_CHECK_MILLIS) {
            soundCheck = block;
            { soundCheck = null }
        } else {
            waited = millis
            timers += block;
            { timers -= block }
        }
    })
    private val tabs = linkedMapOf<String, MediaTab>()
    private val sent = mutableListOf<Pair<String, MediaCommand>>()
    private val window = playback.takeOver { tabId, command -> sent += tabId to command }

    private fun report() = window.setTabs(tabs.values.toList())

    private fun media(tabId: String, media: TabMedia) {
        tabs[tabId] = MediaTab(tabId, media, pageTitle = "Page $tabId", pageUrl = "https://$tabId.example/watch")
        report()
    }

    private fun play(tabId: String) = media(tabId, TabMedia(playing = true, title = "Song $tabId"))
    private fun pause(tabId: String) = media(tabId, TabMedia(playing = false, title = "Song $tabId"))

    /** The engine has let go of it: the track is over, or the page goes elsewhere. */
    private fun end(tabId: String) = media(tabId, TabMedia(presence = MediaPresence.ENDED))

    private fun close(tabId: String) {
        tabs -= tabId
        report()
    }

    @Test
    fun nothingShows_andNoSoundIsAskedFor_untilSomethingPlays() {
        pause("a")
        assertNull(output.shown)
        assertEquals(0, output.requests)
        assertFalse(output.watching)

        play("a")
        assertEquals("Song a", output.shown?.title)
        assertEquals("a.example", output.shown?.subtitle)
        assertTrue(output.hasRequest && output.watching)
    }

    @Test
    fun theControlsBelongToTheTabThatLastBeganToPlay_andFallBackWhenItCloses() {
        play("a")
        play("b")
        assertEquals("b", output.shown?.tabId)
        // More news of the first one, which plays on, doesn't take them back
        media("a", TabMedia(playing = true, title = "Next song"))
        assertEquals("b", output.shown?.tabId)

        playback.command(MediaCommand.Next)
        assertEquals("b" to MediaCommand.Next, sent.single())

        close("b")
        assertEquals("a", output.shown?.tabId)
        close("a")
        assertNull(output.shown)
        assertFalse(output.hasRequest || output.watching)
    }

    @Test
    fun pausedControlsStayAWhile_thenGo_andPlayingAgainCallsThatOff() {
        play("a")
        pause("a")
        assertEquals(false, output.shown?.playing)
        assertFalse("Another app may have the sound", output.hasRequest)

        play("a")
        assertTrue("The wait was called off", timers.isEmpty())
        pause("a")
        assertEquals(MediaPlayback.PAUSED_FOR_MILLIS, waited)
        timers.single().invoke()
        assertNull(output.shown)
        // And it can come back
        play("a")
        assertEquals("a", output.shown?.tabId)
    }

    @Test
    fun betweenTwoTracks_theControlsAndTheServiceStay_forTheNextOne() {
        play("a")
        window.setWindowShown(false)
        end("a")
        assertEquals("What just played", "Song a", output.shown?.title)
        assertEquals(false, output.shown?.playing)
        assertEquals("So no Play is offered", true, output.shown?.ended)
        assertTrue("The next one has to load, screen off or not", output.awake)
        assertEquals(MediaPlayback.ENDED_FOR_MILLIS, waited)

        play("a")
        assertTrue(timers.isEmpty())
        assertEquals(true, output.shown?.playing)
        assertEquals(false, output.shown?.ended)

        end("a")
        timers.single().invoke()
        assertNull("Nothing followed", output.shown)
        assertFalse(output.awake || output.hasRequest)
    }

    private fun checkSound(times: Int) = repeat(times) { soundCheck!!.invoke() }

    /** Without a position, as a live stream may be: only the sound counts. */
    @Test
    fun aStreamThatWentSilent_letsTheDeviceSleep_untilItIsHeardAgain() {
        play("radio")
        checkSound(MediaPlayback.SILENT_CHECKS * 10)
        assertTrue("Heard all night, it is kept going", output.awake)

        output.sounding = false
        checkSound(MediaPlayback.SILENT_CHECKS - 1)
        assertTrue("It may only be loading", output.awake)
        // A page trying again is no sound yet
        end("radio")
        play("radio")
        checkSound(1)
        assertFalse(output.awake)
        assertEquals("The controls stay", true, output.shown?.playing)

        output.sounding = true
        checkSound(1)
        assertTrue(output.awake)

        pause("radio")
        assertFalse(output.awake)
        assertNull("Nothing left to check", soundCheck)
    }

    @Test
    fun playedAgainByTheUserAfterASilence_itGetsItsTimeAgain() {
        output.sounding = false
        play("radio")
        checkSound(MediaPlayback.SILENT_CHECKS)
        assertFalse(output.awake)
        pause("radio")
        play("radio")
        assertTrue(output.awake)
    }

    @Test
    fun closedOrStopped_nothingIsWaitedFor() {
        play("a")
        close("a")
        assertNull("Closed", output.shown)
        play("a")
        playback.command(MediaCommand.Stop)
        end("a")
        assertNull("Stopped", output.shown)
        assertTrue(timers.isEmpty())
    }

    @Test
    fun anOldWindowClosingLate_leavesTheNewOnesMediaAlone() {
        play("a")
        val sentToNew = mutableListOf<Pair<String, MediaCommand>>()
        val newer = playback.takeOver { tabId, command -> sentToNew += tabId to command }
        assertNull("The old window's tab is gone", output.shown)
        assertEquals("a" to MediaCommand.Pause, sent.last())
        assertFalse(output.hasRequest || output.awake)

        newer.setWindowShown(true)
        newer.setTabs(listOf(MediaTab("n", TabMedia(playing = true, title = "New"), "", "https://n.example/")))
        val before = output.showCount
        window.setMayPlayInBackground(false)
        window.setWindowShown(false)
        report()
        window.pause("n")
        window.close()
        assertEquals("New", output.shown?.title)
        assertEquals(before, output.showCount)
        assertTrue(sentToNew.isEmpty())

        playback.command(MediaCommand.Next)
        assertEquals("n" to MediaCommand.Next, sentToNew.single())
        newer.close()
        assertNull(output.shown)
    }

    @Test
    fun whenThePausedOneGoes_theTabStillPlayingGetsTheControls() {
        play("a")
        play("b")
        pause("b")
        assertEquals("b", output.shown?.tabId)
        timers.single().invoke()
        assertEquals("a", output.shown?.tabId)
    }

    @Test
    fun aCallPausesWhatPlays_andItGoesOnAfter() {
        play("a")
        playback.focusLost(forNow = true)
        assertEquals("a" to MediaCommand.FocusLost(forNow = true), sent.last())
        pause("a")
        assertTrue("The request stands, to hear when the call ends", output.hasRequest)
        assertTrue("However long the call, the controls stay", timers.isEmpty())

        playback.focusBack()
        assertEquals("a" to MediaCommand.FocusBack, sent.last())
        play("a")
        assertEquals("Not asked for twice", 1, output.requests)
    }

    @Test
    fun pausedByTheUserDuringACall_itStaysPaused() {
        play("a")
        playback.focusLost(forNow = true)
        pause("a")
        playback.command(MediaCommand.Pause)
        assertFalse(output.hasRequest)
        sent.clear()
        playback.focusBack()
        assertTrue(sent.isEmpty())
    }

    @Test
    fun aPageThatDoesntGoOnAfterACall_givesTheSoundUpWithItsControls() {
        play("a")
        playback.focusLost(forNow = true)
        pause("a")
        playback.focusBack()
        timers.single().invoke()
        assertNull(output.shown)
        assertFalse(output.hasRequest)
    }

    @Test
    fun anotherAppStartingToPlay_pausesForGood() {
        play("a")
        playback.focusLost(forNow = false)
        assertEquals("a" to MediaCommand.FocusLost(forNow = false), sent.last())
        pause("a")
        playback.focusBack()
        assertEquals("Nothing goes on by itself", 1, sent.size)

        // Playing again takes the sound back
        play("a")
        assertEquals(2, output.requests)
    }

    @Test
    fun startedDuringACall_itWaitsForTheCallToEnd() {
        output.answer = FocusAnswer.LATER
        play("a")
        assertEquals("a" to MediaCommand.FocusLost(forNow = true), sent.single())
        pause("a")
        playback.focusBack()
        assertEquals("a" to MediaCommand.FocusBack, sent.last())
    }

    @Test
    fun refusedTheSound_itPauses_andDoesntAskAgainUntilPlayed() {
        output.answer = FocusAnswer.REFUSED
        play("a")
        assertEquals("a" to MediaCommand.FocusLost(forNow = false), sent.single())
        pause("a")
        assertEquals(1, output.requests)
    }

    @Test
    fun headphonesUnplugged_pausesEveryTabThatPlays_andOnlyThose() {
        play("a")
        play("b")
        pause("c")
        playback.headphonesUnplugged()
        assertEquals(setOf("a" to MediaCommand.Pause, "b" to MediaCommand.Pause), sent.toSet())
        assertFalse(output.watching)
    }

    @Test
    fun withPlayingInTheBackgroundOff_leavingPausesIt_andTheControlsGo() {
        window.setMayPlayInBackground(false)
        play("a")
        assertEquals("On screen it has its controls", "a", output.shown?.tabId)

        window.setWindowShown(false)
        assertEquals("a" to MediaCommand.Pause, sent.single())
        assertNull(output.shown)
        pause("a")

        // Nor can the page start again by itself
        play("a")
        assertEquals(2, sent.size)
        assertNull(output.shown)
    }

    @Test
    fun comingBackShowsTheControlsAgain_asAndroidMayHaveRefusedThemMeanwhile() {
        play("a")
        window.setWindowShown(false)
        val before = output.showCount
        window.setWindowShown(true)
        assertEquals(before + 1, output.showCount)
    }

    @Test
    fun aMutedTabHasNoClaimToTheSound() {
        media("a", TabMedia(playing = true, muted = true))
        assertNull(output.shown)
        assertEquals(0, output.requests)
        // Muted while it plays, it gives the sound up
        play("b")
        media("b", TabMedia(playing = true, muted = true))
        assertFalse(output.hasRequest)
    }

    @Test
    fun swipedAway_everythingStops() {
        play("a")
        play("b")
        playback.dismissed()
        assertEquals(2, sent.count { it.second == MediaCommand.Pause })
        assertNull(output.shown)
    }

    @Test
    fun aPrivateTabSaysNothingOfItself() {
        tabs["p"] = MediaTab(
            "p",
            TabMedia(
                playing = true, title = "Secret", artist = "Someone", artworkUrl = "https://secret.example/a.png",
                position = MediaPosition(duration = 5400.0, position = 61.0, rate = 1.0, atMillis = 0), isPrivate = true
            ),
            pageTitle = "Secret page",
            pageUrl = "https://secret.example/"
        )
        report()
        val shown = output.shown!!
        assertEquals(NowPlaying.PRIVATE_TITLE, shown.title)
        assertEquals("", shown.subtitle)
        assertNull(shown.artworkUrl)
        assertNull(shown.pageUrl)
        assertNull("Its length may say what it is", shown.position)
        assertFalse(shown.toString().contains("secret", ignoreCase = true))

        tabs["p"] = tabs.getValue("p").let { it.copy(media = it.media.copy(playing = false, presence = MediaPresence.ENDED)) }
        report()
        assertEquals(true, output.shown?.ended)
        assertNull("Nor when it is over", output.shown?.position)
    }

    @Test
    fun withoutATitleOfItsOwn_thePagesTitleIsShown() {
        media("a", TabMedia(playing = true, artist = "Band"))
        assertEquals("Page a", output.shown?.title)
        assertEquals("Band · a.example", output.shown?.subtitle)
    }
}
