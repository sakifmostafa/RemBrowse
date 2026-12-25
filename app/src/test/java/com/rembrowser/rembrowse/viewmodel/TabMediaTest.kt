package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.model.MediaCommand
import com.rembrowser.rembrowse.model.ShrinkableVideo
import com.rembrowser.rembrowse.model.TabMedia
import com.rembrowser.rembrowse.model.TabSound
import com.rembrowser.rembrowse.model.VideoSize
import com.rembrowser.rembrowse.model.forTabRail
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What pages play: which tabs stay active for it, what the rail says of them, and picture-in-picture. */
class TabMediaTest {

    private val engine = FakeBrowserEngine()
    private val viewModel = BrowserViewModel(engine, FakeBrowserStateRepository())
    private val playing = TabMedia(playing = true)

    private fun active(tabId: String) = engine.sessions.getValue(tabId).visibleState
    private fun page(tabId: String) = engine.sessions.getValue(tabId)
    private val sounds get() = viewModel.uiState.value.forTabRail().tabSounds

    @Test
    fun onlyTheTabThatPlaysStaysActiveWhileTheWindowIsAway() {
        val music = viewModel.openNewTab("https://music.example/")
        val other = viewModel.openNewTab("https://other.example/")
        assertFalse(active(music))
        page(music).simulateMedia(playing)
        assertTrue("In a background tab too", active(music))

        viewModel.setWindowShown(false)
        assertTrue(active(music))
        assertFalse(active(other))

        page(music).simulateMedia(playing.copy(playing = false))
        assertFalse("Paused, it is a tab like any other", active(music))
    }

    @Test
    fun withTheSettingOff_whatPlaysPausesLikeTheRest() {
        val music = viewModel.openNewTab("https://music.example/")
        page(music).simulateMedia(playing)
        viewModel.setKeepPlayingInBackground(false)
        viewModel.setWindowShown(false)
        assertFalse(active(music))
        viewModel.setKeepPlayingInBackground(true)
        assertTrue(active(music))
    }

    @Test
    fun aMutedTabIsNotKeptActive_andStaysMarkedMuted() {
        val music = viewModel.openNewTab("https://music.example/")
        page(music).simulateMedia(playing)
        assertEquals(mapOf(music to TabSound.PLAYING), sounds)

        viewModel.setTabMuted(music, true)
        assertEquals(MediaCommand.Mute(true), page(music).mediaCommands.single())
        page(music).simulateMedia(playing.copy(muted = true))
        assertEquals(mapOf(music to TabSound.MUTED), sounds)
        viewModel.setWindowShown(false)
        assertFalse(active(music))
    }

    @Test
    fun closingATab_takesItsMediaAlong_andLateReportsBringNothingBack() {
        val music = viewModel.openNewTab("https://music.example/")
        val page = page(music)
        page.simulateMedia(playing)
        viewModel.closeTab(music)
        assertTrue(viewModel.tabMedia.value.isEmpty())
        assertTrue(sounds.isEmpty())
        page.simulateMedia(playing)
        assertTrue(viewModel.tabMedia.value.isEmpty())
    }

    @Test
    fun theControlsBringTheirTabForward_fromBehindAFullscreenPage() {
        val music = viewModel.openNewTab("https://music.example/")
        val video = viewModel.openNewTab("https://video.example/")
        page(video).simulateFullScreen(true)

        viewModel.showPlayingTab(music)
        assertEquals(music, viewModel.uiState.value.activeTabId)
        assertNull(viewModel.uiState.value.fullscreenTabId)
        assertEquals(1, page(video).exitFullScreenCount)

        // Its own fullscreen stays
        page(music).simulateFullScreen(true)
        viewModel.showPlayingTab(music)
        assertEquals(music, viewModel.uiState.value.fullscreenTabId)
        viewModel.showPlayingTab("gone")
        assertEquals(music, viewModel.uiState.value.activeTabId)
    }

    @Test
    fun inPictureInPicture_onlyTheVideosPageRuns_andThePanesComeBackAsTheyWere() {
        viewModel.splitCurrentTab(currentOnLeft = true)
        val left = viewModel.openNewTab("https://video.example/")
        val right = viewModel.uiState.value.paneTabIds[1]
        val layout = viewModel.uiState.value.layout
        assertTrue(active(left) && active(right))

        viewModel.setPictureInPicture(left)
        assertTrue(active(left))
        assertFalse(active(right))
        viewModel.setPictureInPicture(null)
        assertTrue(active(left) && active(right))
        assertEquals(layout, viewModel.uiState.value.layout)
    }

    @Test
    fun theVideoToShrink_isTheOneInAWindowOfItsOwn_orTheFullscreenOne() {
        val video = playing.copy(fullscreenVideo = VideoSize(1920, 1080))
        val media = mapOf("video" to video, "music" to playing)
        assertNull(ShrinkableVideo.of(null, null, media))
        assertNull("Fullscreen, but no video", ShrinkableVideo.of("music", null, media))
        assertEquals(ShrinkableVideo("video", true, VideoSize(1920, 1080)), ShrinkableVideo.of("video", null, media))
        assertEquals("music", ShrinkableVideo.of("video", "music", media)?.tabId)
    }

    @Test
    fun theSmallWindowsShape_staysWithinWhatAndroidAccepts() {
        fun shape(width: Int, height: Int) = ShrinkableVideo("a", true, VideoSize(width, height)).shape
        assertEquals(1920 to 1080, shape(1920, 1080))
        assertEquals("Not known", 16 to 9, shape(0, 0))
        for ((width, height) in listOf(shape(4000, 500), shape(500, 4000))) {
            assertTrue(width / height.toFloat() in (1 / 2.39f)..2.39f)
        }
    }
}
