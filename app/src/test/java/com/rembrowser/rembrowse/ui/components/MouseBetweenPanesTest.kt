package com.rembrowser.rembrowse.ui.components

import android.annotation.SuppressLint
import android.content.Context
import android.view.MotionEvent
import android.view.View
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseInjectionScope
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.engine.PaneGeckoView
import com.rembrowser.rembrowse.terminal.TerminalScreenView
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * A quick movement of the mouse goes from one pane straight to the other: the gap between them is
 * narrow, and the movement has no step in it. Both views must go on hearing the mouse (see
 * [keepsHearingMouse]).
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w400dp-h200dp-mdpi")
class MouseBetweenPanesTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val overLeft = Offset(100f, 100f)
    private val overRight = Offset(300f, 100f)

    /** What each view was handed, left and right, as the names of the actions. */
    private val heard = listOf(mutableListOf<String>(), mutableListOf())

    @SuppressLint("ClickableViewAccessibility") // Only listens
    private fun showSplit(first: (Context) -> View, second: (Context) -> View) {
        composeRule.setContent {
            Row(Modifier.fillMaxSize()) {
                listOf(first, second).forEachIndexed { index, create ->
                    AndroidView(
                        modifier = Modifier.offset(x = (index * 8).dp).size(196.dp, 200.dp).keepsHearingMouse(),
                        factory = { context ->
                            create(context).apply {
                                setOnGenericMotionListener { _, event -> heard[index] += MotionEvent.actionToString(event.action); false }
                                setOnTouchListener { _, event -> heard[index] += MotionEvent.actionToString(event.action); false }
                            }
                        }
                    )
                }
            }
        }
    }

    private fun mouse(block: MouseInjectionScope.() -> Unit) {
        composeRule.onRoot().performMouseInput(block)
        composeRule.waitForIdle()
    }

    private fun wheelAt(position: Offset) = mouse {
        moveTo(position)
        scroll(1f)
    }

    private fun timesHeard(action: String): List<Int> = heard.map { events -> events.count { it == action } }

    private fun theWheelIsHeardWhereverTheMouseIs(first: (Context) -> View, second: (Context) -> View) {
        showSplit(first, second)

        repeat(3) { round ->
            wheelAt(overLeft)
            assertEquals("Left, round $round", listOf(round + 1, round), timesHeard("ACTION_SCROLL"))
            wheelAt(overRight)
            assertEquals("Right, round $round", listOf(round + 1, round + 1), timesHeard("ACTION_SCROLL"))
        }
    }

    @Test
    fun theWheelWorks_inTwoPages() = theWheelIsHeardWhereverTheMouseIs(::PaneGeckoView, ::PaneGeckoView)

    @Test
    fun theWheelWorks_inAPageAndATerminal() = theWheelIsHeardWhereverTheMouseIs(::PaneGeckoView, ::TerminalScreenView)

    @Test
    fun theWheelWorks_inATerminalAndAPage() = theWheelIsHeardWhereverTheMouseIs(::TerminalScreenView, ::PaneGeckoView)

    @Test
    fun theFirstClick_afterComingStraightOver_isHeard() {
        showSplit(::PaneGeckoView, ::PaneGeckoView)

        repeat(2) { round ->
            listOf(overLeft, overRight).forEach { position ->
                // As a real mouse does: first it is there, then it is pressed
                mouse { moveTo(position) }
                mouse { press(); release() }
            }
            assertEquals("Round $round", listOf(round + 1, round + 1), timesHeard("ACTION_DOWN"))
        }
    }

    /** What the mouse may do must not change whose a finger's drag is. */
    @Test
    fun aDragOnTheView_canStillBeTakenOver_afterTheMouseWasThere() {
        val events = mutableListOf<String>()
        var dragged = 0f
        composeRule.setContent {
            AndroidView(
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(Unit) { detectDragGestures { change, amount -> change.consume(); dragged += amount.x } }
                    .keepsHearingMouse(),
                factory = { context ->
                    object : View(context) {
                        override fun dispatchTouchEvent(event: MotionEvent): Boolean {
                            events += MotionEvent.actionToString(event.action)
                            return true
                        }
                    }
                }
            )
        }

        wheelAt(overLeft)
        composeRule.onRoot().performTouchInput {
            down(overLeft)
            repeat(6) { moveBy(Offset(20f, 0f)) }
            up()
        }
        composeRule.waitForIdle()

        assertTrue("The view is told that its gesture is over: $events", "ACTION_CANCEL" in events)
        assertTrue("The one around it has it: $dragged", dragged > 0f)
    }
}
