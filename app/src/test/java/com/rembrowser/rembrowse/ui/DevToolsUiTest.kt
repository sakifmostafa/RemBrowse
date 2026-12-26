package com.rembrowser.rembrowse.ui

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.core.graphics.Insets
import androidx.core.view.ViewCompat
import androidx.core.view.WindowInsetsCompat
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.BrowserKeys
import com.rembrowser.rembrowse.data.DevToolsSizeStore
import com.rembrowser.rembrowse.engine.DevToolsState
import com.rembrowser.rembrowse.engine.DevToolsTask
import com.rembrowser.rembrowse.engine.PaneGeckoView
import com.rembrowser.rembrowse.fakes.InterfaceBrowser
import com.rembrowser.rembrowse.model.DevToolsShares
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** The developer tools in RemBrowse's window: where they are, what opens and closes them, and who has the keyboard. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = LAPTOP)
class DevToolsUiTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private class Sizes : DevToolsSizeStore {
        var saved = mutableListOf<DevToolsShares>()
        override fun load() = saved.lastOrNull() ?: DevToolsShares()
        override fun save(shares: DevToolsShares) { saved += shares }
    }

    private val sizes = Sizes()
    private lateinit var app: InterfaceBrowser
    private lateinit var keys: BrowserKeys
    private lateinit var tab: String

    @After
    fun tearDown() = app.close()

    /** A page from the web in the only tab, which has the keyboard, used last or not [afterATouch]. */
    private fun launch(isPhone: Boolean = false, afterATouch: Boolean = false) {
        app = InterfaceBrowser(devToolsSizes = sizes, isPhone = isPhone)
        tab = app.browser.uiState.value.activeTabId!!
        load("https://example.com/")
        app.show()
        keys = BrowserKeys(app.browser, app.chrome, devTools = DevToolsCommands(app.browser, app.devTools, app.chrome))
        composeRule.runOnIdle { if (afterATouch) aFingerTouches() else app.inputModes.requestInputMode(InputMode.Keyboard) }
        composeRule.runOnIdle { app.chrome.focusContent() }
        composeRule.runOnIdle { assertSame(page(), focused()) }
    }

    private fun load(address: String) {
        app.browser.navigatePane(app.browser.uiState.value.activePaneIndex, address)
        val shown = app.browser.uiState.value.activeTabId!!
        app.engine.sessions.getValue(shown).simulatePageLoad(address, "Example", canGoBack = false)
    }

    /** Puts the window in touch mode, as Android does before it hands on the first touch. */
    private fun aFingerTouches() {
        ReflectionHelpers.callInstanceMethod<Boolean>(
            app.window.activity.window.decorView.parent, "ensureTouchModeLocally", ClassParameter.from(Boolean::class.java, true)
        )
    }

    private fun page(tabId: String = tab): PaneGeckoView = app.pages.last { it.first == tabId }.second
    private fun tools(tabId: String = tab): PaneGeckoView = app.tools.last { it.first == tabId }.second
    private fun focused(): View? = app.window.activity.window.decorView.findFocus()
    private fun assertPageHasTheKeyboard(why: String = "") = composeRule.runOnIdle { assertSame(why, page(), focused()) }
    private fun assertToolsHaveTheKeyboard(why: String = "") = composeRule.runOnIdle { assertSame(why, tools(), focused()) }

    /** A key as Android hands it on: the browser's window lets [BrowserKeys] have it first. */
    /** Not a tooltip's window. */
    private fun View.takesKeys() = (layoutParams as WindowManager.LayoutParams).flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE == 0

    private fun press(keyCode: Int, vararg held: Int) {
        composeRule.waitForIdle()
        for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
            composeRule.runOnUiThread {
                val now = SystemClock.uptimeMillis()
                val meta = held.fold(0, Int::or)
                val event = KeyEvent(now, now, action, keyCode, 0, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD)
                val inFront: View = WindowInspector.getGlobalWindowViews().last { it.takesKeys() }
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

    private fun openByKey() = press(KeyEvent.KEYCODE_F12)

    private fun node(tag: String) = composeRule.onNodeWithTag(tag)
    private val SemanticsNodeInteraction.place: DpRect get() = getUnclippedBoundsInRoot()
    private val divider get() = node("dev_tools_divider")
    private val isOpen get() = app.devTools.isOpen(tab)

    @Test
    fun f12_opensTheToolsBesideThePage_whoseViewIsOnlyMadeNarrower() {
        launch()
        val pane = node("browser_pane_0").place
        composeRule.runOnIdle { assertEquals(pane.width.value, page().width.toFloat(), 1f) }

        openByKey()

        assertEquals(listOf(tab to DevToolsTask.Show()), app.engine.devTools.tasks)
        val place = node("dev_tools").place
        assertEquals(pane.right, place.right)
        assertEquals(pane.top, place.top)
        assertEquals(pane.height, place.height)
        composeRule.runOnIdle {
            assertEquals("One view of the page all along", 1, app.pages.size)
            assertEquals("The page ends where the divider begins", pane.width.value - place.width.value - 8, page().width.toFloat(), 1f)
            assertEquals(place.width.value, tools().width.toFloat(), 1f)
            assertEquals(5f / 11, tools().width / (tools().width + page().width).toFloat(), 0.01f)
        }
        assertEquals(setOf(tab), app.engine.devTools.seen)

        press(KeyEvent.KEYCODE_F12)

        node("dev_tools").assertDoesNotExist()
        divider.assertDoesNotExist()
        composeRule.runOnIdle {
            assertEquals(1, app.pages.size)
            assertEquals(pane.width.value, page().width.toFloat(), 1f)
        }
    }

    @Test
    fun ctrlShiftI_opensAndClosesThem() {
        launch()
        press(KeyEvent.KEYCODE_I, KeyEvent.META_CTRL_ON, KeyEvent.META_SHIFT_ON)
        assertTrue(isOpen)
        press(KeyEvent.KEYCODE_I, KeyEvent.META_CTRL_ON, KeyEvent.META_SHIFT_ON)
        assertFalse(isOpen)
    }

    /** To close them there would change nothing that one sees. */
    @Test
    fun openToolsThatAreOutOfSight_areShownByTheirKey() {
        launch()
        openByKey()
        composeRule.runOnIdle { app.engine.sessions.getValue(tab).simulateFullScreen(true) }
        openByKey()
        assertTrue(isOpen)
        assertNull(app.browser.uiState.value.fullscreenTabId)
        node("dev_tools").assertIsDisplayed()
        assertToolsHaveTheKeyboard("Under a fullscreen page")

        composeRule.runOnIdle { app.chrome.showTabSwitcher = true }
        openByKey()
        assertTrue(isOpen)
        assertFalse(app.chrome.showTabSwitcher)
        assertToolsHaveTheKeyboard("Under the tab switcher")

        openByKey()
        assertFalse(isOpen)
    }

    @Test
    @Config(qualifiers = "w700dp-h800dp-mdpi")
    fun withTheTabRailOverThePage_theKeyboardIsForTheTools_orGoesBackWhereItWas() {
        launch()
        fun openByKeyFromTheRail() {
            composeRule.runOnIdle { app.chrome.tabRailOverlayOpen = true }
            composeRule.runOnIdle { assertNotSame("The rail has it", page(), focused()) }
            openByKey()
            assertFalse(app.chrome.tabRailOverlayOpen)
        }
        openByKeyFromTheRail()
        assertToolsHaveTheKeyboard("Opened")
        openByKeyFromTheRail()
        assertPageHasTheKeyboard("Closed")

        composeRule.runOnIdle { app.browser.goHome() }
        node("omnibox_input").requestFocus()
        openByKeyFromTheRail()
        node("dev_tools_notice").assertIsDisplayed()
        node("omnibox_input").assertIsFocused()
    }

    @Test
    fun thePageToolsMenu_opensAndClosesThem_andSaysWhetherTheyAreOpen() {
        launch()
        fun row(): SemanticsNodeInteraction {
            node("more_button").performClick()
            node("menu_page_tools").performClick()
            return node("menu_dev_tools")
        }
        row().assertIsEnabled().assertIsNotSelected().performClick()
        assertTrue(isOpen)
        assertToolsHaveTheKeyboard("Opened from a menu")
        row().assertIsSelected().performClick()
        assertFalse(isOpen)
        assertPageHasTheKeyboard("Closed from a menu")
    }

    @Test
    fun whereThereIsNothingToInspect_theMenuIsGreyedOut_andTheKeysSayWhy() {
        launch()
        composeRule.runOnIdle { app.browser.goHome() }
        node("more_button").performClick()
        node("menu_page_tools").performClick()
        node("menu_dev_tools").assertIsNotEnabled()
        press(KeyEvent.KEYCODE_ESCAPE)

        openByKey()
        assertFalse(isOpen)
        node("dev_tools_notice").assertIsDisplayed()
        composeRule.onNodeWithText("The developer tools work on web pages.").assertIsDisplayed()
        node("dev_tools").assertDoesNotExist()

        composeRule.runOnIdle { load("https://example.com/") }
        openByKey()
        assertTrue(isOpen)
        node("dev_tools_notice").assertDoesNotExist()
    }

    @Test
    fun theNotice_goesByItself_orWhenItIsPutAway() {
        launch()
        composeRule.runOnIdle { app.browser.goHome() }
        openByKey()
        composeRule.mainClock.advanceTimeBy(5_000)
        node("dev_tools_notice").assertDoesNotExist()
        openByKey()
        node("dev_tools_notice").assertIsDisplayed()
        node("dev_tools_notice_dismiss").performClick()
        node("dev_tools_notice").assertDoesNotExist()
    }

    @Test
    fun inspectElement_isTheLastRowOfThePagesMenu_andOpensThemAtTheElement() {
        launch()
        fun rightClick() = composeRule.runOnIdle { app.engine.sessions.getValue(tab).simulateContextMenu(linkUrl = "https://example.com/a") }
        rightClick()
        val row = node("page_menu_inspect_element")
        row.assertIsDisplayed().assertIsEnabled()
        assertTrue("Below the others", row.place.top > node("page_menu_copy_link").place.bottom)
        row.performClick()
        assertEquals(listOf(tab to DevToolsTask.InspectPressedElement), app.engine.devTools.tasks)
        assertToolsHaveTheKeyboard("They show the element")

        rightClick()
        node("page_menu_inspect_element").performClick()
        assertEquals("Again while they are open", 2, app.engine.devTools.tasks.size)
        assertEquals(1, app.tools.size)

        composeRule.runOnIdle { app.engine.sessions.getValue(tab).simulateErrorPage("https://gone.example/") }
        rightClick()
        node("page_menu_inspect_element").assertIsNotEnabled()
    }

    @Test
    fun whoeverHadTheKeyboard_theToolsGetItWhenTheyOpen_andThePageWhenTheyClose() = theToolsGetTheKeyboard(afterATouch = false)

    @Test
    @Config(qualifiers = "$LAPTOP-keysexposed-qwerty")
    fun afterATouchToo_theToolsGetItWhenTheyOpen_andThePageWhenTheyClose() = theToolsGetTheKeyboard(afterATouch = true)

    private fun theToolsGetTheKeyboard(afterATouch: Boolean) {
        launch(afterATouch = afterATouch)
        openByKey()
        assertToolsHaveTheKeyboard("Opened")
        openByKey()
        assertPageHasTheKeyboard("Closed")

        openByKey()
        node("omnibox_input").requestFocus()
        press(KeyEvent.KEYCODE_ESCAPE)
        assertToolsHaveTheKeyboard("The address bar was left")

        composeRule.runOnIdle { page().requestFocus() }
        node("omnibox_input").requestFocus()
        press(KeyEvent.KEYCODE_ESCAPE)
        assertPageHasTheKeyboard("The page had it before the address bar")

        composeRule.runOnIdle { tools().requestFocus() }
        composeRule.runOnIdle { app.browser.openNewTab("https://second.example/") }
        composeRule.runOnIdle { assertSame("Another tab", page(app.browser.uiState.value.activeTabId!!), focused()) }
        composeRule.runOnIdle { app.browser.selectTab(tab) }
        assertToolsHaveTheKeyboard("Back in their tab")

        composeRule.runOnIdle { page().requestFocus() }
        composeRule.runOnIdle { app.browser.selectAdjacentTab(1) }
        composeRule.runOnIdle { app.browser.selectTab(tab) }
        assertPageHasTheKeyboard("The page had it last in that tab")
    }

    /** As with the close button of their own bar, or when their page is gone. */
    @Test
    fun toolsThatCloseByThemselves_leaveTheKeyboardToThePage() = toolsCloseByThemselves(afterATouch = false)

    @Test
    @Config(qualifiers = "$LAPTOP-keysexposed-qwerty")
    fun afterATouchToo_toolsThatCloseByThemselves_leaveTheKeyboardToThePage() = toolsCloseByThemselves(afterATouch = true)

    private fun toolsCloseByThemselves(afterATouch: Boolean) {
        launch(afterATouch = afterATouch)
        openByKey()
        assertToolsHaveTheKeyboard()
        composeRule.runOnIdle { app.engine.devTools.close(tab) }
        assertPageHasTheKeyboard()
        openByKey()
        assertToolsHaveTheKeyboard("Opened again")
    }

    @Test
    fun anAddress_isForThePage_whichGetsTheKeyboardFromTheTools() {
        launch()
        openByKey()
        composeRule.runOnIdle { app.browser.onAddressBarFocusChange(true) }
        node("omnibox_input").requestFocus()
        composeRule.runOnIdle { app.browser.onAddressBarChange("https://second.example/") }
        press(KeyEvent.KEYCODE_ENTER)
        assertEquals("https://second.example/", app.engine.sessions.getValue(tab).loadedUrls.last())
        assertPageHasTheKeyboard()
        assertTrue("They stay open", isOpen)
    }

    @Test
    fun aSearchInThePage_leavesTheKeyboardWithThePage() {
        launch()
        openByKey()
        composeRule.runOnIdle { page().requestFocus() }
        press(KeyEvent.KEYCODE_F, KeyEvent.META_CTRL_ON)
        composeRule.runOnIdle { assertNotNull(app.browser.findInPage.value) }
        press(KeyEvent.KEYCODE_ESCAPE)
        composeRule.runOnIdle { assertNull(app.browser.findInPage.value) }
        assertPageHasTheKeyboard()
    }

    @Test
    fun keysPressedInTheTools_areTheirs_exceptTheBrowsersMostNeeded() {
        launch()
        openByKey()
        press(KeyEvent.KEYCODE_F, KeyEvent.META_CTRL_ON)
        composeRule.runOnIdle { assertNull("They have a search of their own", app.browser.findInPage.value) }
        press(KeyEvent.KEYCODE_P, KeyEvent.META_CTRL_ON)
        press(KeyEvent.KEYCODE_S, KeyEvent.META_CTRL_ON)
        press(KeyEvent.KEYCODE_EQUALS, KeyEvent.META_CTRL_ON)
        assertEquals(0, app.engine.sessions.getValue(tab).printCount)
        assertEquals(emptyMap<String, Int>(), app.engine.pageZoom?.second.orEmpty())
        press(KeyEvent.KEYCODE_ESCAPE)
        assertTrue("Esc is theirs", isOpen)

        press(KeyEvent.KEYCODE_R, KeyEvent.META_CTRL_ON)
        press(KeyEvent.KEYCODE_F5)
        assertEquals("The page is loaded again, not the tools", 2, app.engine.sessions.getValue(tab).reloadCount)
        assertToolsHaveTheKeyboard()

        press(KeyEvent.KEYCODE_L, KeyEvent.META_CTRL_ON)
        node("omnibox_input").assertIsFocused()
        press(KeyEvent.KEYCODE_ESCAPE)
        press(KeyEvent.KEYCODE_T, KeyEvent.META_CTRL_ON)
        assertEquals(2, app.browser.uiState.value.tabs.size)
    }

    @Test
    fun whileTheyLoad_theirPlaceSaysSo_andHasAWayOut() {
        launch()
        app.engine.devTools.areReadyAtOnce = false
        openByKey()
        node("dev_tools_opening").assertIsDisplayed()
        composeRule.onNodeWithText("Opening the developer tools…").assertIsDisplayed()
        val place = node("dev_tools").place
        var pressed = 0
        composeRule.runOnIdle { tools().setOnTouchListener { _, _ -> true.also { pressed++ } } }
        node("dev_tools").performTouchInput { click(center) }
        assertEquals("Nobody presses what they can't see", 0, pressed)
        composeRule.runOnIdle { app.engine.devTools.report(tab) { copy(isReady = true) } }
        node("dev_tools").performTouchInput { click(center) }
        assertTrue("Now they do", pressed > 0)
        node("dev_tools_opening").assertDoesNotExist()
        assertEquals("Nothing jumps", place, node("dev_tools").place)
        assertEquals(1, app.tools.size)

        openByKey()
        openByKey()
        val close = node("dev_tools_close")
        assertTrue("Large enough to press", close.place.width >= 40.dp && close.place.height >= 40.dp)
        assertEquals("At the end of the bar", node("dev_tools").place.right.value, close.place.right.value, 8f)
        close.performClick()
        assertFalse(isOpen)
        assertPageHasTheKeyboard()
    }

    @Test
    fun whenTheyFail_oneSentenceSaysSo_andTheyCanBeTriedAgain() = theyFail(afterATouch = false)

    @Test
    @Config(qualifiers = "$LAPTOP-keysexposed-qwerty")
    fun whenTheyFailAfterATouch_theyCanBeTriedAgain() = theyFail(afterATouch = true)

    private fun theyFail(afterATouch: Boolean) {
        launch(afterATouch = afterATouch)
        app.engine.devTools.areReadyAtOnce = false
        openByKey()
        fun fail() = composeRule.runOnIdle { app.engine.devTools.report(tab) { DevToolsState(hasFailed = true) } }
        fail()
        node("dev_tools_failed").assertIsDisplayed()
        composeRule.onNodeWithText("The developer tools didn’t open. Trying again may help.").assertIsDisplayed()
        if (!afterATouch) node("dev_tools_try_again").assertIsFocused()

        node("dev_tools_try_again").performClick()
        node("dev_tools_failed").assertDoesNotExist()
        node("dev_tools_opening").assertIsDisplayed()
        assertToolsHaveTheKeyboard("Those that are tried")

        fail()
        node("dev_tools_close").performClick()
        node("dev_tools").assertDoesNotExist()
        assertPageHasTheKeyboard()
    }

    @Test
    fun onAPageTheyCantReach_theirPlaceSaysSo_untilTheTabIsOnAnother() {
        launch()
        openByKey()
        composeRule.runOnIdle { app.engine.devTools.report(tab) { copy(isPageOutOfReach = true) } }
        node("dev_tools_out_of_reach").assertIsDisplayed()
        composeRule.onNodeWithText("The developer tools work on web pages. They’ll be back when this tab shows one.").assertIsDisplayed()
        composeRule.runOnIdle { app.engine.devTools.report(tab) { copy(isPageOutOfReach = false) } }
        node("dev_tools_out_of_reach").assertDoesNotExist()

        composeRule.runOnIdle { app.engine.devTools.report(tab) { copy(isPageOutOfReach = true) } }
        node("more_button").performClick()
        node("menu_page_tools").performClick()
        node("menu_dev_tools").assertIsSelected().assertIsEnabled()
        press(KeyEvent.KEYCODE_ESCAPE)
        node("dev_tools_close").performClick()
        assertFalse(isOpen)
    }

    @Test
    fun theDivider_followsTheMouse_andItsPlaceIsKept() {
        launch()
        openByKey()
        val before = node("dev_tools").place
        val edge = divider.place
        // 200dp to the left; a mouse's first pixels aren't counted
        divider.performMouseInput {
            moveTo(center)
            press()
            moveBy(Offset(-100f, 0f))
            moveBy(Offset(-100f, 0f))
        }
        composeRule.waitForIdle()
        assertEquals("Not saved with every move", 0, sizes.saved.size)
        divider.performMouseInput { release() }
        composeRule.waitForIdle()
        assertEquals(before.width.value + 200, node("dev_tools").place.width.value, 4f)
        assertEquals(edge.left.value - 200, divider.place.left.value, 4f)
        assertEquals(1, sizes.saved.size)
        composeRule.runOnIdle { assertEquals("Only moved", 1, app.pages.size) }

        divider.performMouseInput {
            click()
            advanceEventTime(60)
            click()
        }
        composeRule.waitForIdle()
        assertEquals("A double click resets it", before.width.value, node("dev_tools").place.width.value, 1f)
        assertEquals(DevToolsShares(), sizes.saved.last())
    }

    /** It reaches over the edges of both, which would otherwise hear of the press. */
    @Test
    fun aMouseOnTheDividersEdges_movesIt_andPressesNothingInThePageOrTheTools() {
        launch()
        openByKey()
        val heard = mutableListOf<String>()
        composeRule.runOnIdle {
            page().setOnTouchListener { _, _ -> heard += "page"; false }
            tools().setOnTouchListener { _, _ -> heard += "tools"; false }
        }
        for (edge in listOf(1f, divider.place.width.value - 1)) {
            val before = node("dev_tools").place.width.value
            divider.performMouseInput {
                moveTo(Offset(edge, centerY))
                press()
                moveBy(Offset(-40f, 0f))
                release()
            }
            composeRule.waitForIdle()
            assertEquals("Taken $edge from its left", before + 40, node("dev_tools").place.width.value, 4f)
        }
        assertEquals(emptyList<String>(), heard)
    }

    @Test
    fun theDivider_canBeMovedByKeys() {
        launch()
        openByKey()
        val before = node("dev_tools").place.width.value
        divider.requestFocus()
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(before + 24, node("dev_tools").place.width.value, 1f)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(before - 24, node("dev_tools").place.width.value, 1f)
        press(KeyEvent.KEYCODE_MOVE_HOME)
        assertEquals("The page keeps enough", 240f, composeRule.runOnIdle { page().width }.toFloat(), 1f)
        press(KeyEvent.KEYCODE_MOVE_END)
        assertEquals("And so do the tools", 320f, node("dev_tools").place.width.value, 1f)
        press(KeyEvent.KEYCODE_ENTER)
        assertEquals(before, node("dev_tools").place.width.value, 1f)
        press(KeyEvent.KEYCODE_ESCAPE)
        assertToolsHaveTheKeyboard("Where it was before")
        assertTrue(isOpen)
    }

    /** Dragging isn't possible with a screen reader: it steps the value, or resets it. */
    @Test
    fun theDivider_tellsAScreenReaderItsPlace_andTakesAnotherFromIt() {
        launch()
        openByKey()
        val range = divider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo]
        assertEquals(5f / 11, range.current, 0.01f)
        divider.performSemanticsAction(SemanticsActions.SetProgress) { it(0.6f) }
        composeRule.waitForIdle()
        assertEquals(0.6f, divider.fetchSemanticsNode().config[SemanticsProperties.ProgressBarRangeInfo].current, 0.01f)
        assertEquals(0.6f, sizes.saved.last().beside, 0.01f)
    }

    @Test
    fun inASplit_onlyTheirOwnPaneChanges_andTheyAreBelowWhereItIsNarrow() {
        launch()
        composeRule.runOnIdle { app.browser.splitCurrentTab(currentOnLeft = true) }
        composeRule.runOnIdle { app.browser.focusPane(1) }
        composeRule.runOnIdle { load("https://second.example/") }
        val other = app.browser.uiState.value.activeTabId!!
        composeRule.runOnIdle { app.browser.focusPane(0) }
        val beside = node("browser_pane_1").place
        val views = app.pages.size

        openByKey()

        val pane = node("browser_pane_0").place
        val place = node("dev_tools").place
        assertEquals("Below the page", pane.left, place.left)
        assertEquals(pane.width, place.width)
        assertEquals(pane.bottom, place.bottom)
        assertEquals(beside, node("browser_pane_1").place)
        composeRule.runOnIdle {
            assertEquals(views, app.pages.size)
            assertEquals(beside.height.value, page(other).height.toFloat(), 1f)
            assertEquals((pane.height.value - 8) / 2, page().height.toFloat(), 1f)
        }
        assertEquals(setOf(tab), app.engine.devTools.open.value.keys)

        composeRule.runOnIdle { app.browser.focusPane(1) }
        composeRule.runOnIdle { assertSame(page(other), focused()) }
        composeRule.runOnIdle { app.browser.focusPane(0) }
        assertToolsHaveTheKeyboard("They had it when their pane was left")
    }

    @Test
    fun anotherTab_isShownWithoutThem_andTheyAreThereAgainAfterwards() {
        launch()
        openByKey()
        composeRule.runOnIdle { app.browser.openNewTab("https://second.example/") }
        node("dev_tools").assertDoesNotExist()
        assertFalse("Nobody sees them", tab in app.engine.devTools.seen)
        assertTrue("They stay open", isOpen)
        composeRule.runOnIdle { app.browser.selectTab(tab) }
        node("dev_tools").assertIsDisplayed()
        assertEquals(setOf(tab), app.engine.devTools.seen)

        composeRule.runOnIdle { app.browser.closeTab(tab) }
        assertEquals(emptyMap<String, DevToolsState>(), app.engine.devTools.open.value)
        composeRule.runOnIdle { app.browser.reopenClosedTab() }
        assertEquals("They don't come back with it", emptyMap<String, DevToolsState>(), app.engine.devTools.open.value)
        node("dev_tools").assertDoesNotExist()
    }

    @Test
    fun aWorkspaceBehind_keepsTheToolsOfItsTab() {
        launch()
        openByKey()
        composeRule.runOnIdle { app.browser.createWorkspace("Work", "") }
        node("dev_tools").assertDoesNotExist()
        assertFalse(tab in app.engine.devTools.seen)
        assertTrue(isOpen)
        composeRule.runOnIdle { app.browser.stepWorkspace(1) }
        node("dev_tools").assertIsDisplayed()
        assertToolsHaveTheKeyboard("They had it last in this workspace")
    }

    @Test
    fun aFullscreenVideo_isThereAlone_andTheToolsAfterwards() {
        launch()
        openByKey()
        val narrow = composeRule.runOnIdle { page().width }
        composeRule.runOnIdle { app.engine.sessions.getValue(tab).simulateFullScreen(true) }
        node("dev_tools").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(app.window.view.width, page().width) }
        assertEquals(emptySet<String>(), app.engine.devTools.seen)
        composeRule.runOnIdle { app.engine.sessions.getValue(tab).simulateFullScreen(false) }
        node("dev_tools").assertIsDisplayed()
        composeRule.runOnIdle {
            assertEquals(narrow, page().width)
            assertEquals("One view of the page all along", 1, app.pages.size)
        }
    }

    @Test
    fun theToolsLook_isTheirOwnWhateverTheInterfacesSize() {
        launch()
        openByKey()
        val pages = composeRule.runOnIdle { page().width to tools().width }
        composeRule.runOnIdle { app.browser.setInterfaceSize(150) }
        composeRule.waitForIdle()
        composeRule.runOnIdle {
            assertEquals("Only moved", 1, app.tools.size)
            assertEquals(app.window.realDensity, tools().resources.displayMetrics.density, 0f)
            assertTrue("Still beside the page", tools().height > pages.first / 2)
        }
        assertTrue(isOpen)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun onAPhone_theyAreBelowThePage_andBackClosesWhatIsOpenInThem_thenThem_thenLeavesThePage() {
        launch(isPhone = true, afterATouch = true)
        composeRule.runOnIdle { app.engine.sessions.getValue(tab).simulateHistoryMove("https://example.com/", canGoBack = true, canGoForward = false) }
        composeRule.runOnIdle { app.devTools.show(tab) }
        val pane = node("browser_pane_0").place
        val place = node("dev_tools").place
        assertEquals(pane.bottom, place.bottom)
        assertEquals(pane.width, place.width)
        assertEquals((pane.height.value - 8) / 2, place.height.value, 1f)

        fun back() = composeRule.runOnIdle { app.window.activity.onBackPressedDispatcher.onBackPressed() }
        app.engine.devTools.popups += tab
        back()
        assertTrue("Only their menu closed", isOpen)
        assertEquals(emptySet<String>(), app.engine.devTools.popups)
        back()
        assertFalse(isOpen)
        assertEquals("The page didn't move", 0, app.engine.sessions.getValue(tab).goBackCount)
        back()
        assertEquals(1, app.engine.sessions.getValue(tab).goBackCount)
    }

    /** Back is the page's there, as in every browser. Only a menu open in the tools comes first. */
    @Test
    @Config(shadows = [ShadowInputManagerWithTouchpad::class])
    fun withATouchpad_backClosesNoTools() {
        launch()
        val session = app.engine.sessions.getValue(tab)
        composeRule.runOnIdle { session.simulateHistoryMove("https://example.com/", canGoBack = true, canGoForward = false) }
        openByKey()
        fun back() = composeRule.runOnIdle { app.window.activity.onBackPressedDispatcher.onBackPressed() }
        app.engine.devTools.popups += tab
        back()
        assertEquals("Their menu closed", emptySet<String>(), app.engine.devTools.popups)
        assertEquals(0, session.goBackCount)
        back()
        assertEquals(1, session.goBackCount)

        composeRule.runOnIdle { page().requestFocus() }
        app.engine.devTools.answersLater = true
        back()
        assertEquals("With the page in use it isn't kept waiting", 2, session.goBackCount)
        assertTrue(isOpen)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun onAPhone_aSecondBack_closesToolsThatDontAnswerTheFirst() {
        launch(isPhone = true, afterATouch = true)
        composeRule.runOnIdle { app.devTools.show(tab) }
        app.engine.devTools.answersLater = true
        fun back() = composeRule.runOnIdle { app.window.activity.onBackPressedDispatcher.onBackPressed() }
        back()
        assertTrue(isOpen)
        back()
        assertFalse(isOpen)
        composeRule.runOnIdle { app.devTools.show(tab) }
        composeRule.runOnIdle { app.engine.devTools.unanswered.first()() }
        assertTrue("A late answer closes nothing", isOpen)

        back()
        composeRule.runOnIdle { app.devTools.close(tab) }
        composeRule.runOnIdle { app.devTools.show(tab) }
        back()
        assertTrue("The first for these tools, whatever the ones before still owed", isOpen)
        composeRule.runOnIdle { app.engine.devTools.unanswered[1]() }
        assertTrue("An answer from the ones before", isOpen)
        composeRule.runOnIdle { app.engine.devTools.unanswered[2]() }
        assertFalse(isOpen)
    }

    @Test
    @Config(qualifiers = PHONE)
    fun onAPhone_thePagesMenuHasInspectElement_onlyWhileTheyAreOpen() {
        launch(isPhone = true, afterATouch = true)
        fun longPress() = composeRule.runOnIdle { app.engine.sessions.getValue(tab).simulateContextMenu(linkUrl = "https://example.com/a") }
        longPress()
        node("page_menu_copy_link").assertIsDisplayed()
        node("page_menu_inspect_element").assertDoesNotExist()
        composeRule.runOnIdle { app.browser.dismissPageMenu() }
        composeRule.runOnIdle { app.devTools.show(tab) }
        longPress()
        node("page_menu_inspect_element").performClick()
        assertEquals(DevToolsTask.InspectPressedElement, app.engine.devTools.tasks.last().second)
    }

    /** The line being typed stays where it was, above the keyboard, and the other one makes room. */
    @Test
    @Config(qualifiers = PHONE)
    fun onAPhone_theOnScreenKeyboard_takesItsRoomFromWhatIsNotTypedInto() {
        launch(isPhone = true, afterATouch = true)
        composeRule.runOnIdle { app.devTools.show(tab) }
        composeRule.runOnIdle { tools().requestFocus() }
        val before = node("dev_tools").place
        val above = composeRule.runOnIdle { page().height }
        val taken = 200 * app.window.realDensity

        showKeyboard(200)
        val typedInto = node("dev_tools").place
        assertEquals("The tools are as high as before", before.height.value, typedInto.height.value, 1f)
        assertEquals("Right above the keyboard", before.bottom.value - 200, typedInto.bottom.value, 1f)
        composeRule.runOnIdle { assertEquals("The page made room", above - taken, page().height.toFloat(), 2f) }

        composeRule.runOnIdle { page().requestFocus() }
        composeRule.runOnIdle { assertEquals("Now the page is typed into", above.toFloat(), page().height.toFloat(), 2f) }
        assertEquals(before.height.value - 200, node("dev_tools").place.height.value, 1f)

        showKeyboard(0)
        assertEquals("As it was", before, node("dev_tools").place)
        composeRule.runOnIdle { assertEquals(above, page().height) }
    }

    /** Android's on-screen keyboard, [height] dp high; 0 puts it away. */
    private fun showKeyboard(height: Int) {
        val insets = WindowInsetsCompat.Builder()
            .setInsets(WindowInsetsCompat.Type.ime(), Insets.of(0, 0, 0, (height * app.window.realDensity).toInt()))
            .setVisible(WindowInsetsCompat.Type.ime(), height > 0)
            .build()
        composeRule.runOnUiThread { ViewCompat.dispatchApplyWindowInsets(app.window.view, insets) }
        composeRule.waitForIdle()
    }

    /** A finger is too wide for the divider's own strip. */
    @Test
    @Config(qualifiers = PHONE)
    fun onAPhone_aFingerTakesTheDividerFromBesideIt() {
        launch(isPhone = true, afterATouch = true)
        composeRule.runOnIdle { app.devTools.show(tab) }
        val middle = divider.place.let { (it.top + it.bottom).value / 2 }
        val before = node("dev_tools").place.height.value
        val scale = app.window.realDensity
        fun drag(from: Float, by: Float) {
            composeRule.onNode(isRoot()).performTouchInput {
                down(Offset(200 * scale, from * scale))
                repeat(10) { moveBy(Offset(0f, by * scale / 10)) }
                up()
            }
            composeRule.waitForIdle()
        }
        drag(from = middle - 20, by = -80f)
        val after = node("dev_tools").place.height.value
        assertTrue("$before to $after", after > before + 50)
        drag(from = middle - 120, by = 80f)
        assertEquals("Further away it is the page's", after, node("dev_tools").place.height.value, 1f)
    }
}

private const val LAPTOP = "w1280dp-h800dp-land-mdpi"
private const val PHONE = "w411dp-h891dp-port-420dpi"
