package com.rembrowser.rembrowse

import android.content.res.Configuration
import android.content.res.Configuration.SCREENLAYOUT_LONG_YES
import android.content.res.Configuration.UI_MODE_NIGHT_MASK
import android.content.res.Configuration.UI_MODE_NIGHT_YES
import android.view.inspector.WindowInspector
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Home
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.engine.PaneGeckoView
import com.rembrowser.rembrowse.fakes.InterfaceWindow
import com.rembrowser.rembrowse.model.InterfaceSize
import com.rembrowser.rembrowse.terminal.TerminalScreenView
import com.rembrowser.rembrowse.ui.components.RemDialog
import com.rembrowser.rembrowse.ui.components.RemDropdownMenu
import com.rembrowser.rembrowse.ui.components.RemIconButton
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import com.rembrowser.rembrowse.ui.theme.screenDensity
import com.rembrowser.rembrowse.ui.theme.screenSizeDp
import com.rembrowser.rembrowse.util.unscaled
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.ResourcesMode

/**
 * The interface's size in every window it has: Android gives each menu, dialog and tooltip one of
 * its own. The window is set up as MainActivity's and changed as Android changes it.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@ResourcesMode(ResourcesMode.Mode.NATIVE)
@Config(sdk = [33, 34, 35, 36], qualifiers = "w1280dp-h800dp-land-mdpi")
class InterfaceScaleTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private var open by mutableStateOf(true)
    private lateinit var configuration: Configuration
    private lateinit var screenDensity: Density
    private var windowSize = DpSize.Zero

    @Composable
    private fun Square(tag: String) = Box(Modifier.size(100.dp).testTag(tag))

    private fun open(chosen: Int): InterfaceWindow {
        val window = InterfaceWindow(chosen) {
            RemBrowseTheme {
                configuration = LocalConfiguration.current
                screenDensity = screenDensity()
                windowSize = screenSizeDp()
                Box(Modifier.fillMaxSize()) {
                    Square("window")
                    RemIconButton(Icons.Outlined.Home, label = "Home", onClick = {}, modifier = Modifier.testTag("home"))
                    RemDropdownMenu(expanded = open, onDismissRequest = {}) { Square("menu") }
                    if (open) RemDialog(title = "Title", onDismiss = {}) { Square("dialog") }
                }
            }
        }
        composeRule.waitForIdle()
        return window
    }

    /** That the window, a menu, a dialog and a tooltip are drawn at [percent] of the screen's own density. */
    private fun assertSize(window: InterfaceWindow, percent: Int, step: String) {
        val expected = window.realDensity * percent / 100
        composeRule.onNodeWithTag("home").performMouseInput { moveTo(topLeft) }
        composeRule.onNodeWithTag("home").performMouseInput { moveTo(center) }
        // Inside the 1.5s a plain tooltip stays up
        composeRule.mainClock.advanceTimeBy(500)
        val shown = mapOf(
            "window" to composeRule.onNodeWithTag("window"),
            "menu" to composeRule.onNodeWithTag("menu"),
            "dialog" to composeRule.onNodeWithTag("dialog"),
            "tooltip" to composeRule.onNodeWithText("Home")
        ).mapValues { (_, node) -> node.fetchSemanticsNode() }
        for ((name, node) in shown) {
            assertEquals("$step: the $name", expected, node.layoutInfo.density.density, 0.01f)
            if (name != "tooltip") assertEquals("$step: the $name's square", 100 * expected, node.size.width.toFloat(), 1f)
        }
        // The size given in dp is the window's in pixels, whatever the density
        val width = window.activity.resources.configuration.screenWidthDp * window.realDensity
        assertEquals("$step: the width in dp", width, configuration.screenWidthDp * expected, expected)
        assertEquals("$step: the screen's own density", window.realDensity, screenDensity.density, 0.001f)
    }

    private fun assertEveryStep(narrowerSideDp: Int) {
        for (step in InterfaceSize.STEPS) {
            val window = open(step)
            val percent = InterfaceSize.inForce(step, narrowerSideDp)
            assertSize(window, percent, "opened at $step")
            val pixels = window.view.rootView.width
            assertEquals("The window's own at $step", pixels * 100 / (window.realDensity * percent), windowSize.width.value, 1f)
            window.close()
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    fun everyStep_onAPhone_isTheSameInEveryWindow() = assertEveryStep(360)

    @Test
    fun everyStep_onALaptop_isTheSameInEveryWindow() = assertEveryStep(800)

    @Test
    fun changedWhileTheyAreOpen_everyWindowFollows_andTheMainViewStays() {
        val window = open(100)
        val view = window.view.getChildAt(0)
        for (step in listOf(125, 80, 150, 100, 110)) {
            composeRule.runOnUiThread { window.scale.choose(step) }
            assertSize(window, step, "changed to $step")
        }
        assertSame("No view was made again", view, window.view.getChildAt(0))
    }

    @Test
    fun theActivityAndWhatIsMadeForPages_keepTheScreensDensity() {
        val window = open(100)
        val before = Configuration(window.activity.resources.configuration)
        for (step in InterfaceSize.STEPS) {
            composeRule.runOnUiThread { window.scale.choose(step) }
            assertEquals("$step", before, window.activity.resources.configuration)
            assertEquals("$step", 1f, window.activity.resources.displayMetrics.density, 0f)
            assertSame(window.activity, window.scale.context.unscaled)
            assertEquals("A page view at $step", 1f, PaneGeckoView(window.scale.context).resources.displayMetrics.density, 0f)
            assertEquals("A terminal at $step", 1f, TerminalScreenView(window.scale.context).resources.displayMetrics.density, 0f)
        }
    }

    @Test
    fun anotherScreen_andAResizedWindow_keepTheSizeInEveryWindow() {
        val window = open(125)
        composeRule.runOnUiThread {
            window.change {
                densityDpi = 240
                screenWidthDp = 900
                screenHeightDp = 600
                smallestScreenWidthDp = 600
            }
        }
        assertEquals(1.5f, window.realDensity, 0f)
        assertSize(window, 125, "on a denser screen")
        // Android's own font size goes on top as before
        composeRule.runOnUiThread { window.change { fontScale = 1.3f } }
        assertSize(window, 125, "with larger text")
        assertEquals(1.3f, composeRule.onNodeWithTag("dialog").fetchSemanticsNode().layoutInfo.density.fontScale, 0f)
        composeRule.runOnUiThread { window.change { screenWidthDp = 700 } }
        assertSize(window, 125, "narrower")
        composeRule.runOnUiThread { window.scale.choose(100) }
        assertSize(window, 100, "back at the usual size")
    }

    @Test
    fun aWindowTooSmallForTheSize_getsTheLargestThatFits_untilThereIsRoomAgain() {
        val window = open(150)
        fun resize(width: Int, height: Int) = composeRule.runOnUiThread {
            window.change {
                screenWidthDp = width
                screenHeightDp = height
                smallestScreenWidthDp = minOf(width, height)
            }
        }
        for ((width, percent) in listOf(480 to 150, 479 to 125, 360 to 110, 320 to 100, 200 to 100, 1280 to 150)) {
            resize(width, 800)
            assertSize(window, percent, "$width dp wide")
        }
        // A phone turned sideways is as narrow as before, and keeps the size it had
        resize(360, 640)
        assertSize(window, 110, "upright")
        resize(640, 360)
        assertSize(window, 110, "sideways")
    }

    @Test
    fun resourcesAndroidSetsBack_areSetAgain_beforeAnythingIsDrawnWithThem() {
        open = false
        val window = open(125)
        fun density() = window.scale.context.resources.displayMetrics.density

        // As for a window that was only moved: neither the activity nor a view hears of it
        fun reset() {
            composeRule.runOnUiThread { window.resetResources { screenLayout = screenLayout xor SCREENLAYOUT_LONG_YES } }
            assertEquals("Android has set them back", 1f, density(), 0f)
        }
        // What a view tree does first in every frame. The tests draw none by themselves
        fun draw() {
            composeRule.runOnUiThread { window.view.viewTreeObserver.dispatchOnPreDraw() }
            assertEquals("Set again", 1.25f, density(), 0f)
        }
        reset()
        draw()
        open = true
        assertSize(window, 125, "opened after it")
        reset()
        draw()
        assertSize(window, 125, "open during it")
        composeRule.runOnUiThread { window.change { } }
        assertSize(window, 125, "told of a change that is none")
    }

    /** Dark mode, for one, chosen in Android's quick settings while a menu is open. */
    @Test
    @Config(sdk = [36])
    fun aChangeOfTheWholeDevice_leavesNoWindowBehind_whicheverHearsOfItFirst() {
        val window = open(150)
        val main = window.view.rootView
        val others = WindowInspector.getGlobalWindowViews().filter { it !== main }
        composeRule.runOnUiThread {
            window.changeDevice { uiMode = (uiMode and UI_MODE_NIGHT_MASK.inv()) or UI_MODE_NIGHT_YES }
            others.forEach(window::tell)
        }
        assertSize(window, 150, "the menu and the dialog have heard of it, the main window has not")
        composeRule.runOnUiThread { window.tell(main) }
        assertSize(window, 150, "all have")
        window.close()
        composeRule.runOnUiThread { window.changeDevice { } }
        assertEquals("Let go of with its window", 1f, window.scale.context.resources.displayMetrics.density, 0f)
    }

    @Test
    fun inPictureInPicture_theInterfaceBehindTheVideoStaysAsItWas() {
        val window = open(150)
        composeRule.runOnUiThread {
            window.activity.enterPictureInPictureMode()
            window.change {
                screenWidthDp = 240
                screenHeightDp = 135
                smallestScreenWidthDp = 135
            }
        }
        assertTrue(window.activity.isInPictureInPictureMode)
        assertSize(window, 150, "in the small window")
    }
}
