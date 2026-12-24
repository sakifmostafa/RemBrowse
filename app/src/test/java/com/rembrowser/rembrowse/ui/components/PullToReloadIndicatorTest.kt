package com.rembrowser.rembrowse.ui.components

import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PullToReloadIndicatorTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val state = PullIndicatorState()

    private fun arrow() = composeRule.onNodeWithTag("pull_arrow", useUnmergedTree = true)

    @Test
    fun theArrow_isThereWhileThePageIsPulled_andGoneAfterwards() {
        composeRule.setContent { PullToReloadIndicator(state) }
        arrow().assertDoesNotExist()
        for (reloads in listOf(false, true)) {
            composeRule.runOnIdle { state.update(0f, armed = false) }
            composeRule.waitForIdle()
            arrow().assertExists()
            composeRule.runOnIdle { state.update(1.2f, armed = true) }
            composeRule.runOnIdle { state.end(reloads) }
            assertTrue("It stays filled only if it did something", state.armed == reloads)
            composeRule.mainClock.advanceTimeBy(1_000)
            composeRule.waitForIdle()
            arrow().assertDoesNotExist()
        }
        composeRule.runOnIdle { state.update(0.3f, armed = false) }
        assertFalse("A new pull starts anew", state.reloads)
    }
}
