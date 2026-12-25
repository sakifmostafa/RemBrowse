package com.rembrowser.rembrowse

import androidx.activity.ComponentActivity
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.model.ShrinkableVideo
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Robolectric
import org.robolectric.annotation.Config

/** The button in the small window. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ActivityPictureInPictureWindowTest {

    private val window = ActivityPictureInPictureWindow(Robolectric.buildActivity(ComponentActivity::class.java).get())
    private val video = ShrinkableVideo("a", playing = true, size = null)

    private fun buttons(video: ShrinkableVideo) = window.paramsFor(video).actions.map { it.title.toString() }

    @Test
    fun itPausesOrPlays_butNothingThatIsOver() {
        assertEquals(listOf("Pause"), buttons(video))
        assertEquals(listOf("Play"), buttons(video.copy(playing = false)))
        assertTrue(buttons(video.copy(playing = false, ended = true)).isEmpty())
    }

    @Test
    fun leavingRemBrowse_opensItForAPlayingVideo_butNotForAPrivateTabs() {
        assertTrue(window.paramsFor(video).isAutoEnterEnabled)
        assertFalse(window.paramsFor(video.copy(playing = false)).isAutoEnterEnabled)
        assertFalse(window.paramsFor(video.copy(isPrivate = true)).isAutoEnterEnabled)
    }
}
