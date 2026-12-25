package com.rembrowser.rembrowse

import com.rembrowser.rembrowse.engine.OwnVideo
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.model.MediaPresence
import com.rembrowser.rembrowse.model.ShrinkableVideo
import com.rembrowser.rembrowse.model.TabMedia
import com.rembrowser.rembrowse.model.VideoNotice
import com.rembrowser.rembrowse.model.VideoSize
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.UnconfinedTestDispatcher
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** When the activity becomes the small window, how long it stays one, and what closing it does. */
@OptIn(ExperimentalCoroutinesApi::class)
class PictureInPictureTest {

    private class FakeWindow : PictureInPictureWindow {
        override val isSupported = true
        override var isSmall = false
        override var isStopped = false
        var allowed = true
        val entered = mutableListOf<ShrinkableVideo>()
        var prepared: ShrinkableVideo? = null
        var dismissed = 0

        override fun enter(video: ShrinkableVideo): Boolean {
            entered += video
            return allowed
        }

        override fun prepare(video: ShrinkableVideo?) { prepared = video }
        override fun dismiss() { dismissed++ }
    }

    private class FakeOwnVideo : OwnVideo {
        override val ownVideoTab = MutableStateFlow<String?>(null)
        var plays = true

        override fun showVideoOnItsOwn(tabId: String, onNothing: () -> Unit) {
            if (plays) ownVideoTab.value = tabId else onNothing()
        }

        override fun closeOwnVideo() { ownVideoTab.value = null }
    }

    private val engine = FakeBrowserEngine()
    private val browser = BrowserViewModel(engine, FakeBrowserStateRepository())
    private val window = FakeWindow()
    private val ownVideo = FakeOwnVideo()
    private val paused = mutableListOf<String>()
    private val pictureInPicture = PictureInPicture(window, ownVideo, browser) { paused += it }
    private val tab = browser.openNewTab("https://video.example/")
    private val page = engine.sessions.getValue(tab)
    private val video = TabMedia(playing = true, fullscreenVideo = VideoSize(1280, 720))

    private fun test(block: suspend TestScope.() -> Unit) = runTest(UnconfinedTestDispatcher()) {
        pictureInPicture.start(backgroundScope)
        block()
    }

    private fun showFullscreenVideo() {
        page.simulateFullScreen(true)
        page.simulateMedia(video)
    }

    @Test
    fun aFullscreenVideo_isReadyToShrink_andOnlyWhileItPlaysGoesByItself() = test {
        assertNull(window.prepared)
        showFullscreenVideo()
        assertEquals(true, window.prepared?.playing)
        page.simulateMedia(video.copy(playing = false))
        assertEquals(false, window.prepared?.playing)
    }

    @Test
    fun aVideoEndingInTheSmallWindow_leavesItOpenForTheNext_untilFullscreenEnds() = test {
        showFullscreenVideo()
        pictureInPicture.onModeChanged(true)
        page.simulateMedia(video.copy(playing = false, presence = MediaPresence.ENDED))
        assertEquals(0, window.dismissed)
        page.simulateMedia(video)
        assertEquals(true, window.prepared?.playing)
        page.simulateFullScreen(false)
        assertEquals(1, window.dismissed)
    }

    @Test
    fun aVideoInAPage_isShownOnItsOwn_andTheWindowGoesWhenItEnds() = test {
        pictureInPicture.request(tab)
        assertEquals(tab, window.entered.single().tabId)
        pictureInPicture.onModeChanged(true)
        ownVideo.closeOwnVideo()
        assertEquals(1, window.dismissed)
    }

    @Test
    fun withNothingPlaying_orTheWindowRefused_theUserIsTold() = test {
        ownVideo.plays = false
        pictureInPicture.request(tab)
        assertEquals(VideoNotice.NOTHING_PLAYS, browser.videoNotice.value)

        ownVideo.plays = true
        window.allowed = false
        pictureInPicture.request(tab)
        assertEquals(VideoNotice.NOT_ALLOWED, browser.videoNotice.value)
        assertNull("Not left playing unseen", ownVideo.ownVideoTab.value)
    }

    @Test
    fun openedUpAgain_itPlaysOn_andClosedItPauses() = test {
        showFullscreenVideo()
        pictureInPicture.onModeChanged(true)
        assertTrue(pictureInPicture.isShowing)
        pictureInPicture.onModeChanged(false)
        assertFalse(pictureInPicture.isShowing)
        assertTrue(paused.isEmpty())

        pictureInPicture.onModeChanged(true)
        window.isStopped = true
        pictureInPicture.onModeChanged(false)
        assertEquals(listOf(tab), paused)
    }
}
