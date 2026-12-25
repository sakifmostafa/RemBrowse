package com.rembrowser.rembrowse.ui

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.inspector.WindowInspector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.BrowserKeys
import com.rembrowser.rembrowse.engine.DevTool
import com.rembrowser.rembrowse.engine.DevToolsTask
import com.rembrowser.rembrowse.engine.PaneGeckoView
import com.rembrowser.rembrowse.fakes.InterfaceBrowser
import com.rembrowser.rembrowse.ui.components.CaptureRegions
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Choosing an element of a page for its developer tools, the ways to one tool, and a script that stops unseen. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = LAPTOP)
class DevToolsPickingUiTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private lateinit var app: InterfaceBrowser
    private lateinit var keys: BrowserKeys
    private lateinit var tab: String

    @After
    fun tearDown() = app.close()

    private fun launch(isPhone: Boolean = false) {
        app = InterfaceBrowser(isPhone = isPhone)
        tab = app.browser.uiState.value.activeTabId!!
        load("https://example.com/")
        app.show()
        keys = BrowserKeys(app.browser, app.chrome, devTools = DevToolsCommands(app.browser, app.devTools, app.chrome))
        composeRule.runOnIdle { app.inputModes.requestInputMode(InputMode.Keyboard) }
        composeRule.runOnIdle { app.chrome.focusContent() }
        composeRule.runOnIdle { assertSame(page(), focused()) }
    }

    private fun load(address: String) {
        app.browser.navigatePane(app.browser.uiState.value.activePaneIndex, address)
        app.engine.sessions.getValue(app.browser.uiState.value.activeTabId!!).simulatePageLoad(address, "Example", canGoBack = false)
    }

    private fun page(tabId: String = tab): PaneGeckoView = app.pages.last { it.first == tabId }.second
    private fun tools(): PaneGeckoView = app.tools.last { it.first == tab }.second
    private fun focused(): View? = app.window.activity.window.decorView.findFocus()
    private fun node(tag: String) = composeRule.onNodeWithTag(tag)
    private val isPicking get() = app.devTools.isPicking(tab)
    private val tasks get() = app.engine.devTools.tasks.map { it.second }

    private fun press(keyCode: Int, vararg held: Int) {
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            composeRule.runOnUiThread {
                val now = SystemClock.uptimeMillis()
                val event = KeyEvent(
                    now, now, action, keyCode, 0, held.fold(0, Int::or), KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD
                )
                val inFront: View = WindowInspector.getGlobalWindowViews().last()
                val focus = inFront.findFocus()
                val isBrowser = inFront === app.window.activity.window.decorView
                if (isBrowser && (keys.beforeIme(event, focus) || keys.dispatch(event, focus))) return@runOnUiThread
                // The engine keeps every key that reaches a page or the tools, and there is none behind these
                if (focus is PaneGeckoView && keyCode != KeyEvent.KEYCODE_BACK) return@runOnUiThread
                inFront.dispatchKeyEvent(event)
            }
            composeRule.waitForIdle()
        }
    }

    private fun pickByKey() = press(KeyEvent.KEYCODE_C, KeyEvent.META_CTRL_ON, KeyEvent.META_SHIFT_ON)

    @Test
    fun ctrlShiftC_opensTheToolsToPick_andEndsIt() {
        launch()
        pickByKey()
        assertEquals(listOf<DevToolsTask>(DevToolsTask.PickElement), tasks)
        val bar = node("dev_tools_picking")
        bar.assertIsDisplayed()
        composeRule.onNodeWithText("Tap an element to inspect it").assertIsDisplayed()
        val ofPage = composeRule.runOnIdle { page().width }
        assertTrue("Over the page, not over the tools", bar.getUnclippedBoundsInRoot().right <= node("dev_tools").getUnclippedBoundsInRoot().left)
        assertTrue(ofPage > 0)

        pickByKey()
        assertFalse(isPicking)
        bar.assertDoesNotExist()
        assertTrue("The tools stay", app.devTools.isOpen(tab))
        pickByKey()
        assertTrue("With the tools open already", isPicking)
        assertEquals(1, app.tools.size)
    }

    @Test
    @Config(shadows = [ShadowInputManagerWithTouchpad::class])
    fun withAMouse_theBarSaysToClick() {
        launch()
        pickByKey()
        composeRule.onNodeWithText("Click an element to inspect it").assertIsDisplayed()
        composeRule.runOnIdle { app.engine.devTools.report(tab) { copy(isPickingColour = true) } }
        composeRule.onNodeWithText("Click a colour in the page").assertIsDisplayed()
    }

    @Test
    fun escape_endsPicking_whereverTheKeyboardIs_andDoesNothingElse() {
        launch()
        composeRule.runOnIdle { app.devTools.show(tab) }
        val places = mapOf<String, () -> Unit>(
            "the page" to { composeRule.runOnIdle { page().requestFocus() } },
            "the tools" to { composeRule.runOnIdle { tools().requestFocus() } },
            "the address bar" to { node("omnibox_input").requestFocus() }
        )
        for ((place, go) in places) {
            pickByKey()
            go()
            composeRule.runOnIdle { if (place == "the address bar") app.browser.onAddressBarChange("half typed") }
            press(KeyEvent.KEYCODE_ESCAPE)
            assertFalse("From $place", isPicking)
            assertTrue("From $place", app.devTools.isOpen(tab))
        }
        composeRule.runOnIdle { assertEquals("half typed", app.browser.uiState.value.addressBarInput) }
    }

    /** What was chosen shows there, and one goes on in it with the keys. */
    @Test
    fun onceSomethingIsChosen_theToolsHaveTheKeyboard() {
        launch()
        pickByKey()
        composeRule.runOnIdle { page().requestFocus() }
        composeRule.runOnIdle { app.engine.devTools.report(tab) { copy(isPicking = false) } }
        composeRule.runOnIdle { assertSame("The click on the page gave it the keyboard", tools(), focused()) }

        pickByKey()
        composeRule.runOnIdle { page().requestFocus() }
        node("dev_tools_picking_cancel").performClick()
        assertFalse(isPicking)
        composeRule.runOnIdle { assertSame(tools(), focused()) }
    }

    @Test
    fun thePageOfTheOtherPane_isPickedIn_untilEscape() {
        launch()
        composeRule.runOnIdle { app.browser.splitCurrentTab(currentOnLeft = true) }
        composeRule.runOnIdle { app.browser.focusPane(1) }
        composeRule.runOnIdle { load("https://second.example/") }
        composeRule.runOnIdle { app.browser.focusPane(0) }
        pickByKey()
        composeRule.runOnIdle { app.browser.focusPane(1) }
        node("dev_tools_picking").assertIsDisplayed()
        press(KeyEvent.KEYCODE_ESCAPE)
        assertFalse(isPicking)
        val other = app.browser.uiState.value.activeTabId!!
        composeRule.runOnIdle { assertSame("The pane in use keeps the keyboard", page(other), focused()) }
    }

    @Test
    fun whereThereIsNothingToPick_aNoticeSaysSo_alsoWithTheToolsOpen() {
        launch()
        composeRule.runOnIdle { app.devTools.show(tab) }
        composeRule.runOnIdle {
            app.engine.sessions.getValue(tab).simulateErrorPage("https://gone.example/")
            app.engine.devTools.report(tab) { copy(isPageOutOfReach = true) }
        }
        pickByKey()
        assertFalse(isPicking)
        composeRule.onNodeWithText("The developer tools work on web pages.").assertIsDisplayed()
    }

    @Test
    fun inAPrivateTab_theyWorkAsInAnyOther_andGoWithIt() {
        launch()
        composeRule.runOnIdle { app.browser.openNewTab(isPrivate = true) }
        composeRule.runOnIdle { load("https://private.example/") }
        val private = app.browser.uiState.value.activeTabId!!
        assertTrue(app.browser.uiState.value.activeTab!!.isPrivate)
        pickByKey()
        assertTrue(app.devTools.isPicking(private))
        node("dev_tools").assertIsDisplayed()
        assertFalse("The other tab has none", app.devTools.isOpen(tab))
        composeRule.runOnIdle { app.browser.closeTab(private) }
        assertFalse(app.devTools.isOpen(private))
        node("dev_tools").assertDoesNotExist()
        node("dev_tools_picking").assertDoesNotExist()
    }

    @Test
    fun ctrlShiftJ_showsTheConsole() {
        launch()
        press(KeyEvent.KEYCODE_J, KeyEvent.META_CTRL_ON, KeyEvent.META_SHIFT_ON)
        assertEquals(listOf<DevToolsTask>(DevToolsTask.Show(DevTool.CONSOLE)), tasks)
        composeRule.runOnIdle { assertSame(tools(), focused()) }
        composeRule.runOnIdle { page().requestFocus() }
        press(KeyEvent.KEYCODE_J, KeyEvent.META_CTRL_ON, KeyEvent.META_SHIFT_ON)
        assertTrue("It never closes them", app.devTools.isOpen(tab))
        composeRule.runOnIdle { assertSame(tools(), focused()) }
    }

    @Test
    fun thePalette_hasTheToolsAndTheirMostUsedParts() {
        launch()
        fun run(words: String, id: String) {
            composeRule.runOnUiThread { app.chrome.showCommandPalette = true }
            composeRule.waitForIdle()
            node("command_palette_input").performTextInput(words)
            node("palette_$id").performClick()
            composeRule.waitForIdle()
        }
        run("developer tools", "dev_tools")
        assertTrue(app.devTools.isOpen(tab))
        composeRule.runOnIdle { assertSame("Not the page, as the palette closes", tools(), focused()) }
        run("console", "page_console")
        run("network", "network_requests")
        run("inspect element", "pick_element")
        assertEquals(
            listOf(DevToolsTask.Show(), DevToolsTask.Show(DevTool.CONSOLE), DevToolsTask.Show(DevTool.NETWORK), DevToolsTask.PickElement),
            tasks
        )
        assertTrue(isPicking)
        run("devtools", "dev_tools")
        assertFalse(app.devTools.isOpen(tab))
    }

    @Test
    @Config(qualifiers = PHONE)
    fun onAPhone_thePageGetsMoreRoomWhilePicking_andBackEndsOnlyThat() {
        launch(isPhone = true)
        composeRule.runOnIdle { app.devTools.show(tab) }
        val before = node("dev_tools").getUnclippedBoundsInRoot().height
        composeRule.runOnIdle { app.devTools.show(tab, DevToolsTask.PickElement) }
        val pane = node("browser_pane_0").getUnclippedBoundsInRoot().height
        assertTrue(node("dev_tools").getUnclippedBoundsInRoot().height < pane * 0.32f)
        assertTrue(node("dev_tools_picking_cancel").getUnclippedBoundsInRoot().height >= 40.dp)

        composeRule.runOnIdle { app.window.activity.onBackPressedDispatcher.onBackPressed() }
        assertFalse(isPicking)
        assertTrue(app.devTools.isOpen(tab))
        assertEquals(before, node("dev_tools").getUnclippedBoundsInRoot().height)
    }

    @Test
    fun aScriptThatStopsOutOfSight_isSaid_andTheNoticeLeadsThere() {
        launch()
        composeRule.runOnIdle { app.devTools.show(tab) }
        fun stop() = composeRule.runOnIdle { app.engine.sessions.getValue(tab).simulateDevToolsAttention() }
        stop()
        node("dev_tools_notice").assertDoesNotExist()

        composeRule.runOnIdle { app.browser.openNewTab("https://second.example/") }
        stop()
        composeRule.onNodeWithText("The debugger has stopped a script in “Example”.").assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(30_000)
        node("dev_tools_notice").assertIsDisplayed()
        node("dev_tools_notice_show").performClick()
        assertEquals(tab, app.browser.uiState.value.activeTabId)
        node("dev_tools").assertIsDisplayed()
        node("dev_tools_notice").assertDoesNotExist()
        composeRule.runOnIdle { assertSame(tools(), focused()) }
    }

    @Test
    fun theNoticeOfAStoppedScript_goesWithItsTools_orOnceTheyAreSeen() {
        launch()
        composeRule.runOnIdle { app.devTools.show(tab) }
        fun stop() = composeRule.runOnIdle { app.engine.sessions.getValue(tab).simulateDevToolsAttention() }
        composeRule.runOnIdle { app.browser.openNewTab("https://second.example/") }
        stop()
        node("dev_tools_notice").assertIsDisplayed()
        composeRule.runOnIdle { app.browser.selectTab(tab) }
        node("dev_tools_notice").assertDoesNotExist()
        composeRule.runOnIdle { app.browser.selectAdjacentTab(1) }
        node("dev_tools_notice").assertDoesNotExist()

        stop()
        composeRule.runOnIdle { app.browser.closeTab(tab) }
        node("dev_tools_notice").assertDoesNotExist()
    }

    @Test
    fun aScriptThatStopsInAWorkspaceBehind_isSaid_andTheNoticeBringsThatToTheFront() {
        launch()
        composeRule.runOnIdle { app.devTools.show(tab) }
        composeRule.runOnIdle { app.browser.createWorkspace("Work", "") }
        composeRule.runOnIdle { app.engine.sessions.getValue(tab).simulateDevToolsAttention() }
        node("dev_tools_notice_show").performClick()
        assertEquals(tab, app.browser.uiState.value.activeTabId)
        node("dev_tools").assertIsDisplayed()
        node("dev_tools_notice").assertDoesNotExist()
        composeRule.runOnIdle { assertSame(tools(), focused()) }
    }

    @Test
    fun aScreenshot_takesThePageAndItsToolsEachForItself() {
        launch()
        composeRule.runOnIdle { app.devTools.show(tab) }
        composeRule.waitForIdle()
        val taken = composeRule.runOnIdle { app.chrome.screenCapture.regions().associate { it.key to it.bounds } }
        val ofPage = taken.getValue(CaptureRegions.pane(tab))
        val ofTools = taken.getValue(CaptureRegions.devTools(tab))
        composeRule.runOnIdle {
            assertEquals(page().width, ofPage.width)
            assertEquals(tools().width, ofTools.width)
        }
        assertTrue(ofPage.right < ofTools.left)
        assertEquals("Only a page has more than one sees", null, CaptureRegions.tabIdOf(CaptureRegions.devTools(tab)))

        composeRule.runOnIdle { app.devTools.close(tab) }
        composeRule.waitForIdle()
        assertFalse(CaptureRegions.devTools(tab) in app.chrome.screenCapture.regions().map { it.key })
    }

    /** The page lies over its own tools then. */
    @Test
    fun aScriptThatStopsUnderItsFullscreenPage_isSaidThere() {
        launch()
        composeRule.runOnIdle { app.devTools.show(tab) }
        val session = app.engine.sessions.getValue(tab)
        composeRule.runOnIdle { session.simulateFullScreen(true) }
        composeRule.runOnIdle { session.simulateDevToolsAttention() }
        node("dev_tools_notice_show").performClick()
        assertEquals(null, app.browser.uiState.value.fullscreenTabId)
        node("dev_tools").assertIsDisplayed()
    }
}

private const val LAPTOP = "w1280dp-h800dp-land-mdpi"
private const val PHONE = "w411dp-h891dp-port-420dpi"
