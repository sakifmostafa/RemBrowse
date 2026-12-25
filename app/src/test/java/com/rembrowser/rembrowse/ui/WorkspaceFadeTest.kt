package com.rembrowser.rembrowse.ui

import android.app.Application
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asAndroidBitmap
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.captureToImage
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.ui.components.rememberWorkspaceFade
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The tabs of another workspace fade in when it comes in front, in place of the others: nothing moves. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w400dp-h400dp-mdpi")
class WorkspaceFadeTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val workspace = mutableStateOf("a")
    private val resolver get() = ApplicationProvider.getApplicationContext<Application>().contentResolver

    @After
    fun tearDown() {
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f)
    }

    private fun launch(animatorScale: Float) {
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, animatorScale)
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            RemBrowseTheme {
                Box(Modifier.testTag("white").size(40.dp).background(Color.White)) {
                    Box(rememberWorkspaceFade(workspace.value).size(40.dp).background(Color.Black))
                }
            }
        }
        composeRule.mainClock.advanceTimeByFrame()
    }

    /** How much of the black tab shows on the white, 0 to 1. */
    private fun shown(): Float {
        val pixel = composeRule.onNodeWithTag("white").captureToImage().asAndroidBitmap().getPixel(20, 20)
        return 1f - android.graphics.Color.red(pixel) / 255f
    }

    /** The same for each frame of the second after the workspace [id] came in front. */
    private fun framesAfterGoingTo(id: String): List<Float> {
        composeRule.runOnUiThread {
            workspace.value = id
            Snapshot.sendApplyNotifications()
        }
        return List(60) {
            composeRule.mainClock.advanceTimeByFrame()
            shown()
        }
    }

    @Test
    fun theFirstTabs_areThereAtOnce_andThoseOfAnotherWorkspaceFadeIn() {
        launch(animatorScale = 1f)
        assertEquals("No fade when the browser opens", 1f, shown(), 0.01f)
        // The first frame may still be the old one's
        val frames = framesAfterGoingTo("b").dropWhile { it > 0.99f }
        assertTrue("$frames", frames.isNotEmpty() && frames.first() < 0.05f)
        assertEquals("Brighter with every frame", frames.sorted(), frames)
        assertEquals("$frames", 1f, frames.last(), 0.01f)
    }

    @Test
    fun withAnimationsOff_theyAreThereAtOnce() {
        launch(animatorScale = 0f)
        val frames = framesAfterGoingTo("b")
        assertTrue("$frames", frames.all { it > 0.99f })
    }
}
