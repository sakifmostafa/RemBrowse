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
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.rightClick
import androidx.compose.ui.test.swipeDown
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.DpRect
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.BrowserKeys
import com.rembrowser.rembrowse.engine.PaneGeckoView
import com.rembrowser.rembrowse.fakes.FakeWebPanelStore
import com.rembrowser.rembrowse.fakes.InterfaceBrowser
import com.rembrowser.rembrowse.model.MediaCommand
import com.rembrowser.rembrowse.model.PagePrompt
import com.rembrowser.rembrowse.model.SshHost
import com.rembrowser.rembrowse.model.TabMedia
import com.rembrowser.rembrowse.model.TerminalTarget
import com.rembrowser.rembrowse.model.WebPanel
import com.rembrowser.rembrowse.model.WebPanels
import com.rembrowser.rembrowse.terminal.TerminalScreenView
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/** The web panel in RemBrowse's window: where it stands, how it comes and goes, and who has the keyboard. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = LAPTOP)
class WebPanelsUiTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val store = FakeWebPanelStore(
        WebPanel("chat", "https://chat.example/", "Chat", width = 400),
        WebPanel("music", "https://music.example/", "Music")
    )
    private lateinit var app: InterfaceBrowser
    private lateinit var keys: BrowserKeys
    private lateinit var controls: WebPanelControls
    private lateinit var tab: String

    private val panels get() = app.browser.uiState.value.panels

    @After
    fun tearDown() = app.close()

    /** A page from the web in the only tab, which has the keyboard, used last or not [afterATouch]. */
    private fun launch(isPhone: Boolean = false, afterATouch: Boolean = false, interfaceSize: Int = 100) {
        app = InterfaceBrowser(interfaceSize = interfaceSize, isPhone = isPhone, webPanels = store)
        tab = app.browser.uiState.value.activeTabId!!
        app.browser.navigatePane(0, "https://example.com/")
        app.engine.sessions.getValue(tab).simulatePageLoad("https://example.com/", "Example", canGoBack = false)
        app.show()
        controls = WebPanelControls(app.browser, app.chrome)
        keys = BrowserKeys(app.browser, app.chrome, devTools = DevToolsCommands(app.browser, app.devTools, app.chrome))
        composeRule.runOnIdle { if (afterATouch) aFingerTouches() else app.inputModes.requestInputMode(InputMode.Keyboard) }
        composeRule.runOnIdle { app.chrome.focusContent() }
        composeRule.runOnIdle { assertSame(view(tab), focused()) }
    }

    /** Shows the panel [id] as its icon does, and lets its page come. */
    private fun open(id: String = "chat") {
        composeRule.runOnIdle { controls.toggle(id) }
        composeRule.runOnIdle { app.engine.sessions.getValue(id).simulatePageLoad(store.saved.first { it.id == id }.address, "A page", false) }
        composeRule.waitForIdle()
    }

    /** Puts the window in touch mode, as Android does before it hands on the first touch. */
    private fun aFingerTouches() {
        ReflectionHelpers.callInstanceMethod<Boolean>(
            app.window.activity.window.decorView.parent, "ensureTouchModeLocally", ClassParameter.from(Boolean::class.java, true)
        )
    }

    private fun view(id: String): PaneGeckoView = app.pages.last { it.first == id }.second
    private fun focused(): View? = app.window.activity.window.decorView.findFocus()
    private fun assertHasTheKeyboard(id: String, why: String = "") = composeRule.runOnIdle { assertSame(why, view(id), focused()) }
    private fun viewsMadeFor(id: String) = app.pages.count { it.first == id }

    /** Not a tooltip's window. */
    private fun View.takesKeys() = (layoutParams as WindowManager.LayoutParams).flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE == 0

    /**
     * A key as Android hands it on: the browser's window lets [BrowserKeys] have it first. It is held down
     * until it has come [repeats] times more, one every 50 ms after the first 400.
     */
    private fun press(keyCode: Int, vararg held: Int, repeats: Int = 0) {
        composeRule.waitForIdle()
        fun send(action: Int, repeat: Int = 0) {
            composeRule.runOnUiThread {
                val now = SystemClock.uptimeMillis()
                val meta = held.fold(0, Int::or)
                val event = KeyEvent(now, now, action, keyCode, repeat, meta, KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD)
                val inFront: View = WindowInspector.getGlobalWindowViews().last { it.takesKeys() }
                val focus = inFront.findFocus()
                val isBrowser = inFront === app.window.activity.window.decorView
                if (isBrowser && (keys.beforeIme(event, focus) || keys.dispatch(event, focus))) return@runOnUiThread
                // The engine keeps every key that reaches a page, and there is none behind this one
                if (focus is PaneGeckoView && keyCode != KeyEvent.KEYCODE_BACK) return@runOnUiThread
                inFront.dispatchKeyEvent(event)
            }
            composeRule.waitForIdle()
        }
        send(KeyEvent.ACTION_DOWN)
        if (repeats > 0) composeRule.mainClock.advanceTimeBy(350)
        for (repeat in 1..repeats) {
            composeRule.mainClock.advanceTimeBy(50)
            send(KeyEvent.ACTION_DOWN, repeat)
        }
        send(KeyEvent.ACTION_UP)
    }

    private fun goBack() {
        composeRule.runOnIdle { app.window.activity.onBackPressedDispatcher.onBackPressed() }
        composeRule.waitForIdle()
    }

    private fun node(tag: String) = composeRule.onNodeWithTag(tag)
    private val SemanticsNodeInteraction.place: DpRect get() = getUnclippedBoundsInRoot()
    private val panel get() = node("web_panel")
    private val edge get() = node("web_panel_edge")

    /** The button itself, where [node] is the box around it. */
    private fun button(tag: String) = composeRule.onNode(hasClickAction() and hasAnyAncestor(hasTestTag(tag)))

    @Test
    fun aPanel_standsBetweenTheRailAndThePages_whichOnlyMakeRoom() {
        launch()
        val before = node("browser_pane_0").place
        val toolbar = node("toolbar").place

        open()

        val place = panel.place
        assertEquals("Beside the rail", before.left, place.left)
        assertEquals("Its width, and the gap", 408f, place.width.value, 1f)
        assertEquals("From the top to the foot", 800f, place.height.value, 1f)
        assertEquals(before.left + 408.dp, node("browser_pane_0").place.left)
        assertEquals("As far as before", before.right, node("browser_pane_0").place.right)
        assertEquals("Its bar is level with the toolbar", toolbar.height, node("web_panel_bar").place.height)
        assertEquals("And its page with the pages", before.top, node("browser_pane_-2").place.top)
        assertEquals(before.bottom, node("browser_pane_-2").place.bottom)
        composeRule.runOnIdle {
            assertEquals(400f, view("chat").width.toFloat(), 1f)
            assertEquals("One view of the page beside it all along", 1, viewsMadeFor(tab))
        }

        composeRule.runOnIdle { controls.toggle("chat") }
        panel.assertDoesNotExist()
        edge.assertDoesNotExist()
        assertEquals(before, node("browser_pane_0").place)
        composeRule.runOnIdle { assertEquals(1, viewsMadeFor(tab)) }
        assertHasTheKeyboard(tab, "The page has it again")
    }

    @Test
    fun whoeverHadTheKeyboard_aPanelGetsItWhenItComes_andLeavesItToThePage() = thePanelGetsTheKeyboard(afterATouch = false)

    @Test
    @Config(qualifiers = "$LAPTOP-keysexposed-qwerty")
    fun afterATouchToo_aPanelGetsItWhenItComes_andLeavesItToThePage() = thePanelGetsTheKeyboard(afterATouch = true)

    private fun thePanelGetsTheKeyboard(afterATouch: Boolean) {
        launch(afterATouch = afterATouch)
        open()
        assertHasTheKeyboard("chat", "Shown")
        assertTrue(panels.isActive)

        composeRule.runOnIdle { view(tab).requestFocus() }
        composeRule.runOnIdle { assertFalse("The user went to the page", panels.isActive) }
        composeRule.runOnIdle { view("chat").requestFocus() }
        composeRule.runOnIdle { assertTrue(panels.isActive) }

        composeRule.runOnIdle { controls.toggle("music") }
        assertHasTheKeyboard("music", "Another in its place")
        composeRule.runOnIdle { controls.hide() }
        assertHasTheKeyboard(tab, "Hidden")

        node("omnibox_input").requestFocus()
        composeRule.runOnIdle { controls.toggleLast() }
        assertHasTheKeyboard("music", "From the address bar")
        press(KeyEvent.KEYCODE_L, KeyEvent.META_CTRL_ON)
        node("omnibox_input").assertIsFocused()
        assertFalse("Its keys are the window's", panels.isActive)
        panel.assertIsDisplayed()
        press(KeyEvent.KEYCODE_ESCAPE)
        assertHasTheKeyboard(tab, "Out of the address bar, back to the page beside")
    }

    /** A click in a page gives it the keyboard; a click on the panel's own bar does what it says and nothing more. */
    @Test
    fun aPressInThePanelsPage_isTheUserGoingThere() {
        launch()
        open()
        composeRule.runOnIdle { view(tab).requestFocus() }
        node("web_panel_reload").performMouseInput { click() }
        composeRule.runOnIdle {
            assertEquals(1, app.engine.sessions.getValue("chat").reloadCount)
            assertFalse(panels.isActive)
        }
        node("browser_pane_-2").performMouseInput { click() }
        composeRule.runOnIdle { assertTrue(panels.isActive) }
        assertHasTheKeyboard("chat")
        node("browser_pane_0").performMouseInput { click() }
        composeRule.runOnIdle { assertFalse(panels.isActive) }
        assertHasTheKeyboard(tab)
    }

    @Test
    fun theKeyboardsTab_goesFromTheRailOverThePanelToTheToolbar() {
        launch()
        open()
        button("web_panel_hide").requestFocus()
        composeRule.runOnIdle { assertTrue("Its bar is the panel too", panels.isActive) }
        press(KeyEvent.KEYCODE_TAB)
        node("browser_pane_-2").assertIsFocused()
        press(KeyEvent.KEYCODE_TAB)
        assertHasTheKeyboard("chat", "After its bar comes its page, as with a pane")
        edge.requestFocus()
        press(KeyEvent.KEYCODE_TAB)
        node("web_panel_edge").assertExists()
        composeRule.runOnIdle { assertFalse("On to the toolbar", panels.isActive) }
    }

    @Test
    fun theBar_doesWhatItSays() {
        launch()
        open()
        node("web_panel_title").assertTextEquals("Chat")
        button("web_panel_back").assertIsNotEnabled()
        val chat = app.engine.sessions.getValue("chat")
        composeRule.runOnIdle { chat.simulatePageLoad("https://chat.example/room", "A room", canGoBack = true) }
        node("web_panel_title").assertTextEquals("Chat")
        button("web_panel_back").assertIsEnabled().performClick()
        composeRule.runOnIdle { assertEquals(1, chat.goBackCount) }

        composeRule.runOnIdle { chat.simulatePageLoad("http://accounts.example.org/sign-in", "Sign in", canGoBack = true) }
        node("web_panel_title").assertTextEquals("accounts.example.org")
        composeRule.onNodeWithTag("web_panel_bar").assertExists()

        node("web_panel_menu").performClick()
        node("web_panel_mute").assertDoesNotExist()
        node("web_panel_desktop").assertIsNotSelected().performClick()
        composeRule.runOnIdle {
            assertTrue(chat.desktopModeEnabled)
            assertTrue(store.saved.first().desktopMode)
            chat.simulateMedia(TabMedia(playing = true))
        }
        node("web_panel_menu").performClick()
        node("web_panel_desktop").assertIsSelected()
        composeRule.onNodeWithText("Mute").assertIsDisplayed()
        node("web_panel_mute").performClick()
        composeRule.runOnIdle {
            assertEquals(listOf(MediaCommand.Mute(true)), chat.mediaCommands)
            chat.simulateMedia(TabMedia(playing = true, muted = true))
        }
        node("web_panel_menu").performClick()
        composeRule.onNodeWithText("Unmute").assertIsDisplayed()
        press(KeyEvent.KEYCODE_ESCAPE)

        node("web_panel_as_tab").performClick()
        composeRule.runOnIdle { assertEquals("http://accounts.example.org/sign-in", app.browser.uiState.value.activeTab?.url) }
        panel.assertIsDisplayed()

        node("web_panel_hide").performClick()
        panel.assertDoesNotExist()

        open("music")
        node("web_panel_menu").performClick()
        node("web_panel_remove").performClick()
        panel.assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(listOf("chat"), store.saved.map { it.id }) }
        assertHasTheKeyboard(app.browser.uiState.value.activeTabId!!)
    }

    @Test
    fun theEdge_followsTheMouse_andTheWidthIsKept() {
        launch()
        open()
        val saves = store.saveCount
        edge.performMouseInput {
            moveTo(center)
            press()
            moveBy(Offset(60f, 0f))
            moveBy(Offset(60f, 0f))
        }
        composeRule.waitForIdle()
        assertEquals(520f, panel.place.width.value - 8, 6f)
        assertEquals("Not saved with every move", saves, store.saveCount)
        edge.performMouseInput { release() }
        composeRule.waitForIdle()
        assertEquals(1, store.saveCount - saves)
        assertEquals(520f, store.saved.first().width.toFloat(), 6f)
        composeRule.runOnIdle {
            assertEquals("Only moved", 1, viewsMadeFor(tab))
            assertEquals(1, viewsMadeFor("chat"))
        }

        edge.performMouseInput {
            moveTo(center)
            press()
            moveBy(Offset(-300f, 0f))
            moveBy(Offset(-300f, 0f))
            release()
        }
        composeRule.waitForIdle()
        assertEquals("Not narrower than a phone", 320, store.saved.first().width)

        edge.performMouseInput {
            click()
            advanceEventTime(60)
            click()
        }
        composeRule.waitForIdle()
        assertEquals("A double click resets it", 380, store.saved.first().width)
        assertEquals("The other's is its own", 380, store.saved.last().width)
    }

    @Test
    fun aFingerTakesTheEdge_fromBesideIt() {
        launch()
        open()
        val middle = edge.place.let { (it.left + it.right) / 2 }
        composeRule.onNodeWithTag("web_panel").performTouchInput {
            val from = Offset((middle - panel.place.left).toPx() - 18.dp.toPx(), centerY)
            down(from)
            moveBy(Offset(40f, 0f))
            moveBy(Offset(40f, 0f))
            up()
        }
        composeRule.waitForIdle()
        assertEquals("A finger's first pixels aren't counted", 400f + 80 - 18, store.saved.first().width.toFloat(), 6f)
        assertFalse(app.engine.sessions.getValue("chat").isClosed)
    }

    @Test
    @Config(qualifiers = "ar-rXB-ldrtl-$LAPTOP")
    fun inAMirroredWindow_theEdgeIsOnTheOtherSide() {
        launch()
        open()
        assertEquals("Beside the rail, which is at the right", 1280 - 56f, panel.place.right.value, 1f)
        edge.performMouseInput {
            moveTo(center)
            press()
            moveBy(Offset(-60f, 0f))
            moveBy(Offset(-60f, 0f))
            release()
        }
        composeRule.waitForIdle()
        assertEquals("To the left is wider", 520f, store.saved.first().width.toFloat(), 6f)
    }

    @Test
    fun withTheKeyboardOnIt_theArrowsMoveTheEdge() {
        launch()
        open()
        edge.requestFocus()
        press(KeyEvent.KEYCODE_DPAD_RIGHT)
        assertEquals(424, store.saved.first().width)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        press(KeyEvent.KEYCODE_DPAD_LEFT)
        assertEquals(376, store.saved.first().width)
        press(KeyEvent.KEYCODE_MOVE_END)
        assertEquals(600, store.saved.first().width)
        press(KeyEvent.KEYCODE_MOVE_HOME)
        assertEquals(320, store.saved.first().width)
        press(KeyEvent.KEYCODE_ENTER)
        assertEquals(380, store.saved.first().width)
        press(KeyEvent.KEYCODE_ESCAPE)
        assertHasTheKeyboard("chat", "The panel is where the user is")
    }

    /** 800 dp less the rail and the panel is less than 480. */
    @Test
    @Config(qualifiers = "w800dp-h800dp-mdpi")
    fun withTooLittleRoomBesideIt_thePanelLiesOverThePages_whichDontMove() {
        launch()
        val before = node("browser_pane_0").place
        open()
        assertEquals(before, node("browser_pane_0").place)
        assertEquals(before.left, panel.place.left)
        assertEquals(400f, panel.place.width.value - 8, 1f)
        assertTrue(app.browser.webPanels.isOverPages)

        composeRule.runOnIdle { app.browser.openNewTab("https://second.example/") }
        panel.assertDoesNotExist()
        val second = app.browser.uiState.value.activeTabId!!
        assertHasTheKeyboard(second, "A page the user goes to is not under it")

        composeRule.runOnIdle { controls.toggleLast() }
        press(KeyEvent.KEYCODE_L, KeyEvent.META_CTRL_ON)
        panel.assertDoesNotExist()
        node("omnibox_input").assertIsFocused()

        composeRule.runOnIdle { controls.toggleLast() }
        composeRule.runOnIdle { app.chrome.showTabSwitcher = true }
        panel.assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = PHONE)
    fun onAPhone_thePanelCoversThePageFromBelow_andBackHidesIt() {
        launch(isPhone = true)
        val before = node("browser_pane_0").place
        open()
        val place = panel.place
        assertEquals("All but the top of the page", 48f, place.top.value, 1f)
        assertEquals(before.width, place.width)
        assertEquals("To the foot of the window", 891f, place.bottom.value, 1.5f)
        edge.assertDoesNotExist()
        node("browser_pane_0").assertDoesNotExist()
        assertHasTheKeyboard("chat")
        composeRule.runOnIdle { assertEquals("The page under it stays as it is", 1, viewsMadeFor(tab)) }

        composeRule.runOnIdle { app.engine.sessions.getValue("chat").simulatePageLoad("https://chat.example/room", "Room", canGoBack = true) }
        goBack()
        composeRule.runOnIdle { assertEquals("Back in its page first", 1, app.engine.sessions.getValue("chat").goBackCount) }
        panel.assertIsDisplayed()
        composeRule.runOnIdle { app.engine.sessions.getValue("chat").simulatePageLoad("https://chat.example/", "Chat", canGoBack = false) }
        goBack()
        panel.assertDoesNotExist()
        assertEquals(before, node("browser_pane_0").place)
        assertHasTheKeyboard(tab)
        composeRule.runOnIdle {
            assertFalse("It goes on out of sight", app.engine.sessions.getValue("chat").isClosed)
            assertEquals(1, viewsMadeFor(tab))
        }
    }

    @Test
    @Config(qualifiers = PHONE)
    fun onAPhone_aSwipeDownOnTheBar_orATapBesideThePanel_hidesIt() {
        launch(isPhone = true, afterATouch = true)
        open()
        node("web_panel_bar").performTouchInput {
            down(center)
            moveBy(Offset(0f, 60f))
            moveBy(Offset(0f, 20f))
            advanceEventTime(400)
            up()
        }
        composeRule.waitForIdle()
        panel.assertIsDisplayed()
        assertEquals("A short pull lets it go back", 48f, panel.place.top.value, 1f)

        node("web_panel_bar").performTouchInput { swipeDown(startY = centerY, endY = centerY + 600f, durationMillis = 150) }
        composeRule.waitForIdle()
        panel.assertDoesNotExist()
        assertHasTheKeyboard(tab)

        composeRule.runOnIdle { controls.show("chat") }
        node("web_panel_scrim").performTouchInput { click(Offset(centerX, 20f)) }
        composeRule.waitForIdle()
        panel.assertDoesNotExist()
        assertHasTheKeyboard(tab)
    }

    @Test
    @Config(qualifiers = "w740dp-h360dp-land-xhdpi")
    fun onAPhoneOnItsSide_itsPageKeepsAllTheHeightThereIs() {
        launch(isPhone = true)
        open()
        assertEquals(0f, panel.place.top.value, 1f)
        assertEquals(360f, panel.place.bottom.value, 1f)
        node("web_panel_hide").assertIsDisplayed()
    }

    @Test
    fun aPageThatFillsTheWindow_isAloneThere_andLeavesTheRestAsItWas() {
        launch()
        open()
        val place = panel.place
        val page = node("browser_pane_0").place
        fun sizes() = composeRule.runOnIdle { listOf(view(tab), view("chat")).map { it.width to it.height } }
        val sizes = sizes()

        composeRule.runOnIdle { app.engine.sessions.getValue("chat").simulateFullScreen(true) }
        node("web_panel_bar").assertDoesNotExist()
        composeRule.runOnIdle {
            assertEquals(1280 to 800, view("chat").width to view("chat").height)
            assertEquals("The page under it keeps its size", sizes[0], view(tab).width to view(tab).height)
        }
        goBack()
        assertEquals(place, panel.place)
        assertEquals(sizes, sizes())

        composeRule.runOnIdle { view(tab).requestFocus() }
        composeRule.runOnIdle { app.engine.sessions.getValue(tab).simulateFullScreen(true) }
        panel.assertDoesNotExist()
        composeRule.runOnIdle {
            assertEquals(1280 to 800, view(tab).width to view(tab).height)
            assertEquals("The panel under it as well", sizes[1], view("chat").width to view("chat").height)
        }
        goBack()
        assertEquals(place, panel.place)
        assertEquals(page, node("browser_pane_0").place)
        composeRule.runOnIdle {
            assertEquals(1, viewsMadeFor(tab))
            assertEquals(1, viewsMadeFor("chat"))
        }
    }

    @Test
    fun whatItsPageAsks_isAskedInThePanel() {
        launch()
        open()
        composeRule.runOnIdle {
            app.engine.sessions.getValue("chat").simulatePrompt(PagePrompt.Alert("1", "chat", title = null, message = "Hello from the chat") {})
        }
        composeRule.onNodeWithText("Hello from the chat").assertExists()
    }

    @Test
    fun aPanelWhosePageHasCrashed_saysSo_andLoadsAgain() {
        launch()
        open()
        composeRule.runOnIdle { app.engine.sessions.getValue("chat").simulateCrashLoop() }
        composeRule.onNodeWithText("This panel stopped working").assertIsDisplayed()
        composeRule.onNodeWithText("Reload").performClick()
        composeRule.runOnIdle {
            assertEquals(1, app.engine.sessions.getValue("chat").reloadCount)
            app.engine.sessions.getValue("chat").simulatePageStart("https://chat.example/")
        }
        composeRule.onNodeWithText("This panel stopped working").assertDoesNotExist()
    }

    @Test
    fun aSplit_keepsItsPanes_andOnlyOnePlaceHasTheRing() {
        launch()
        composeRule.runOnIdle { app.browser.splitCurrentTab(currentOnLeft = true) }
        open()
        val right = app.browser.uiState.value.paneTabIds[1]
        composeRule.runOnIdle {
            assertEquals(1, viewsMadeFor(tab))
            assertTrue(panels.isActive)
        }
        composeRule.runOnIdle { app.browser.focusPane(0) }
        assertHasTheKeyboard(tab, "The keyboard comes along from the panel")
        composeRule.runOnIdle { assertFalse(panels.isActive) }
        assertNotSame(tab, right)
        assertNull(app.browser.uiState.value.fullscreenTabId)
    }

    @Test
    @Config(qualifiers = "$PHONE-keysexposed-qwerty")
    fun whatIsWantedFromUnderAPanel_isNotStuckThere() {
        launch(isPhone = true)
        open()
        press(KeyEvent.KEYCODE_L, KeyEvent.META_CTRL_ON)
        panel.assertDoesNotExist()
        node("omnibox_input").assertIsFocused()
        press(KeyEvent.KEYCODE_ESCAPE)
        assertHasTheKeyboard(tab)

        composeRule.runOnIdle { controls.toggleLast() }
        press(KeyEvent.KEYCODE_T, KeyEvent.META_CTRL_ON)
        panel.assertDoesNotExist()
        node("omnibox_input").assertIsFocused()
    }

    /** A sign-in in a window of its own, say. */
    @Test
    @Config(qualifiers = PHONE)
    fun aTabThatTookThePanelsPlace_leavesItToThePanelAgain() {
        launch(isPhone = true)
        open()
        composeRule.runOnIdle { app.engine.sessions.getValue("chat").simulateOpenLink("https://accounts.example/", inForeground = true) }
        panel.assertDoesNotExist()
        val opened = app.browser.uiState.value.activeTabId!!
        assertHasTheKeyboard(opened)
        composeRule.runOnIdle { app.engine.sessions.getValue(opened).simulateCloseRequest() }
        panel.assertIsDisplayed()
        assertHasTheKeyboard("chat")
    }

    /** A site can open one seconds after it was clicked. What is being typed by then isn't for the new page. */
    @Test
    fun aWindowThatAPageOpens_takesTheKeyboardFromNobody() {
        launch()
        open()
        val sessions = app.engine.sessions
        composeRule.runOnIdle { sessions.getValue(tab).simulateNewTab("https://pay.example/") }
        assertHasTheKeyboard("chat", "Typing in the panel")
        composeRule.runOnIdle { view(tab).requestFocus() }
        composeRule.runOnIdle { sessions.getValue("chat").simulateNewTab("https://login.example/") }
        assertHasTheKeyboard(tab, "Typing in the page")
        composeRule.runOnIdle { assertEquals("Both are there", 3, app.browser.uiState.value.tabs.size) }

        // One that is in front, and closes itself
        composeRule.runOnIdle { sessions.getValue(tab).simulateNewTab("https://pay.example/") }
        val window = app.browser.uiState.value.activeTabId!!
        assertHasTheKeyboard(window, "The user was there")
        composeRule.runOnIdle { view("chat").requestFocus() }
        composeRule.runOnIdle { sessions.getValue(window).simulateCloseRequest() }
        assertHasTheKeyboard("chat", "Typing in the panel again")
        press(KeyEvent.KEYCODE_W, KeyEvent.META_CTRL_ON)
        panel.assertDoesNotExist()
        composeRule.runOnIdle { assertEquals("The keys were still about the panel", tab, app.browser.uiState.value.activeTabId) }
    }

    @Test
    @Config(qualifiers = PHONE)
    fun onAPhone_aWindowThatAPageOpensOrCloses_leavesThePanelThere() {
        launch(isPhone = true)
        composeRule.runOnIdle { app.engine.sessions.getValue(tab).simulateNewTab("https://pay.example/") }
        val window = app.browser.uiState.value.activeTabId!!
        open()
        composeRule.runOnIdle { app.engine.sessions.getValue(window).simulateNewTab("https://bank.example/") }
        panel.assertIsDisplayed()
        assertHasTheKeyboard("chat")
        composeRule.runOnIdle { app.engine.sessions.getValue(window).simulateCloseRequest() }
        panel.assertIsDisplayed()
        assertHasTheKeyboard("chat")
        composeRule.runOnIdle { assertEquals(tab, app.browser.uiState.value.activeTabId) }
    }

    /** The end of the address bar is in sight beside it, but not the beginning. */
    @Test
    @Config(qualifiers = "w700dp-h800dp-mdpi-keysexposed-qwerty")
    fun overThePages_itGivesWayToAnAddressBeingTyped() {
        launch()
        open()
        node("bookmark_button").performMouseInput { click() }
        composeRule.runOnIdle { assertEquals("The rest of the toolbar works beside it", "chat", panels.shownId) }
        node("omnibox_input").performMouseInput { click(Offset(right - 6f, centerY)) }
        node("omnibox_input").performTextInput("weather")
        composeRule.runOnIdle {
            assertNull("Nobody would see what they type", panels.shownId)
            assertEquals("weather", app.browser.uiState.value.addressBarInput)
        }
    }

    /** The window of a sign-in closes itself while the user is typing an address in it. */
    @Test
    @Config(qualifiers = "$PHONE-keysexposed-qwerty")
    fun onAPhone_itDoesntComeBackOverAnAddressBeingTyped() {
        launch(isPhone = true)
        open()
        val sessions = app.engine.sessions
        composeRule.runOnIdle { sessions.getValue("chat").simulateNewTab("https://login.example/") }
        val window = app.browser.uiState.value.activeTabId!!
        press(KeyEvent.KEYCODE_L, KeyEvent.META_CTRL_ON)
        node("omnibox_input").performTextInput("wea")
        composeRule.runOnIdle { sessions.getValue(window).simulateCloseRequest() }
        panel.assertDoesNotExist()
        node("omnibox_input").assertIsFocused().performTextInput("ther")
        composeRule.runOnIdle { assertEquals("weather", app.browser.uiState.value.addressBarInput) }
    }

    @Test
    @Config(qualifiers = "w700dp-h800dp-mdpi-keysexposed-qwerty")
    fun overThePages_itGivesWayToTheirFindBar_butHasItsOwn() {
        launch()
        open()
        press(KeyEvent.KEYCODE_F, KeyEvent.META_CTRL_ON)
        node("find_input").assertIsFocused()
        composeRule.runOnIdle {
            assertEquals("chat", app.browser.findInPage.value?.tabId)
            assertEquals("Its own page is searched", "chat", panels.shownId)
        }
        press(KeyEvent.KEYCODE_ESCAPE)

        node("browser_pane_0").performMouseInput { click(Offset(right - 20f, bottom - 60f)) }
        press(KeyEvent.KEYCODE_F, KeyEvent.META_CTRL_ON)
        node("find_input").assertIsFocused()
        composeRule.runOnIdle {
            assertEquals(tab, app.browser.findInPage.value?.tabId)
            assertNull("Most of the field would be under it", panels.shownId)
        }
    }

    /** The page or the terminal in front has the keyboard after a split, and is under it. */
    @Test
    @Config(qualifiers = "$PHONE-keysexposed-qwerty")
    fun onAPhone_itGivesWay_whenThePanesAreArrangedAnew() {
        launch(isPhone = true)
        val layouts = listOf(
            KeyEvent.KEYCODE_BACKSLASH, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_5, KeyEvent.KEYCODE_1
        )
        for (key in layouts) {
            open()
            press(key, KeyEvent.META_CTRL_ON)
            composeRule.runOnIdle { assertNull(KeyEvent.keyCodeToString(key), panels.shownId) }
            assertHasTheKeyboard(tab, KeyEvent.keyCodeToString(key))
        }
        openATerminal()
        for (key in layouts) {
            open()
            press(key, KeyEvent.META_CTRL_ON)
            composeRule.runOnIdle {
                assertNull(KeyEvent.keyCodeToString(key), panels.shownId)
                assertTrue("${KeyEvent.keyCodeToString(key)}: ${focused()}", focused() is TerminalScreenView)
            }
        }
    }

    @Test
    @Config(qualifiers = "$LAPTOP-keysexposed-qwerty")
    fun besideThePages_itStays_whateverIsDoneThere() {
        launch()
        open()
        node("omnibox_input").performMouseInput { click() }
        composeRule.runOnIdle { assertEquals("An address", "chat", panels.shownId) }
        press(KeyEvent.KEYCODE_ESCAPE)
        assertHasTheKeyboard(tab)
        press(KeyEvent.KEYCODE_F, KeyEvent.META_CTRL_ON)
        node("find_input").assertIsFocused()
        composeRule.runOnIdle { assertEquals("Find in page", "chat", panels.shownId) }
        press(KeyEvent.KEYCODE_ESCAPE)
        press(KeyEvent.KEYCODE_2, KeyEvent.META_CTRL_ON)
        composeRule.runOnIdle {
            assertTrue(app.browser.uiState.value.isSplit)
            assertEquals("A split", "chat", panels.shownId)
        }
    }

    private fun resize(width: Int, height: Int) {
        RuntimeEnvironment.setQualifiers("w${width}dp-h${height}dp")
        composeRule.runOnUiThread {
            app.window.change {
                screenWidthDp = width
                screenHeightDp = height
                smallestScreenWidthDp = minOf(width, height)
            }
        }
        composeRule.waitForIdle()
    }

    /** Half a laptop's screen, or a phone that is turned. */
    @Test
    fun aWindowThatBecomesNarrow_hasThePanelOverThePage_andTheKeyboardInIt() {
        launch()
        open()
        composeRule.runOnIdle { view(tab).requestFocus() }
        composeRule.runOnIdle { assertFalse(panels.isActive) }

        resize(500, 800)
        assertEquals("All of the width", 500f, panel.place.width.value, 1f)
        assertHasTheKeyboard("chat", "The page is out of reach under it")
        resize(1280, 800)
        assertEquals(408f, panel.place.width.value, 1f)
        node("browser_pane_0").assertIsDisplayed()
        composeRule.runOnIdle {
            assertEquals("Neither page's view was made anew", 1, viewsMadeFor(tab))
            assertEquals(1, viewsMadeFor("chat"))
        }
    }

    /** They would lie under it, and the keys would go to the page there. */
    @Test
    @Config(qualifiers = "$LAPTOP-keysexposed-qwerty")
    fun aWindowThatBecomesNarrow_letsAnAddressOrASearchForATabGoOn() {
        launch()
        // Over the pages in part, and over all of them
        for (width in listOf(700, 500)) {
            open()
            press(KeyEvent.KEYCODE_L, KeyEvent.META_CTRL_ON)
            node("omnibox_input").performTextInput("wea")
            resize(width, 800)
            panel.assertDoesNotExist()
            node("omnibox_input").assertIsFocused().performTextInput("ther")
            composeRule.runOnIdle { assertEquals("weather", app.browser.uiState.value.addressBarInput) }
            press(KeyEvent.KEYCODE_ESCAPE)
            resize(1280, 800)
        }

        open()
        composeRule.runOnIdle { app.chrome.showTabSwitcher = true }
        node("switcher_search").performTextInput("exa")
        resize(500, 800)
        panel.assertDoesNotExist()
        node("switcher_search").assertIsFocused().assertTextContains("exa")
    }

    @Test
    @Config(qualifiers = "$LAPTOP-keysexposed-qwerty")
    fun aWindowThatBecomesNarrow_letsASearchInThePageGoOn_andKeepsAPanelThatIsSearchedItself() {
        launch()
        for (width in listOf(700, 500)) {
            open()
            node("browser_pane_0").performMouseInput { click(Offset(20f, bottom - 60f)) }
            press(KeyEvent.KEYCODE_F, KeyEvent.META_CTRL_ON)
            node("find_input").performTextInput("ab")
            composeRule.runOnIdle { assertEquals(tab, app.browser.findInPage.value?.tabId) }
            resize(width, 800)
            panel.assertDoesNotExist()
            node("find_input").assertIsFocused().assertTextContains("ab")
            press(KeyEvent.KEYCODE_ESCAPE)
            resize(1280, 800)
        }

        open()
        press(KeyEvent.KEYCODE_F, KeyEvent.META_CTRL_ON)
        composeRule.runOnIdle { assertEquals("chat", app.browser.findInPage.value?.tabId) }
        for (width in listOf(700, 500)) {
            resize(width, 800)
            panel.assertIsDisplayed()
            node("find_input").assertIsFocused()
        }
    }

    // --- the icons on the tab rail ---

    private fun assertState(tag: String, expected: String) {
        node(tag).assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, expected))
    }

    @Test
    fun withoutAPanel_nothingOfThemIsOnTheRail() {
        store.saved = emptyList()
        launch()
        node("rail_panels").assertDoesNotExist()
        composeRule.runOnIdle { controls.addPageOf(tab) }
        node("rail_panels").assertIsDisplayed()
        panel.assertIsDisplayed()
        node("rail_panel_add").assertIsDisplayed()
        node("web_panel_menu").performClick()
        node("web_panel_remove").performClick()
        node("rail_panels").assertDoesNotExist()
    }

    @Test
    fun anIcon_showsItsPanel_andPutsItAway() {
        launch()
        node("rail_panel_chat").assertContentDescriptionEquals("Chat").assertIsNotSelected().performClick()
        composeRule.waitForIdle()
        node("rail_panel_chat").assertIsSelected()
        assertHasTheKeyboard("chat")
        node("rail_panel_music").performClick()
        node("rail_panel_chat").assertIsNotSelected()
        assertHasTheKeyboard("music")
        node("rail_panel_music").performClick()
        panel.assertDoesNotExist()
        assertHasTheKeyboard(tab)

        node("rail_panel_chat").requestFocus()
        press(KeyEvent.KEYCODE_ENTER)
        assertHasTheKeyboard("chat", "With the keyboard")
        assertTrue("As tall as a finger needs", node("rail_panel_chat").fetchSemanticsNode().touchBoundsInRoot.height >= 48f)
    }

    /** As a tab or a pinned site there has one: by a right-click, a long press, or Enter held down. */
    @Test
    fun anIcon_hasThePanelsMenu() {
        launch()
        node("rail_panel_music").performMouseInput { rightClick() }
        node("web_panel_mute").assertDoesNotExist()
        node("web_panel_go_to_start").assertDoesNotExist()
        node("web_panel_desktop").assertIsNotSelected().performClick()
        composeRule.runOnIdle {
            assertTrue(store.saved.last().desktopMode)
            assertNull("That shows no panel", panels.shownId)
            assertNull("And loads none", app.engine.sessions["music"])
        }
        node("rail_panel_music").performTouchInput { longClick() }
        node("web_panel_open_as_tab").performClick()
        composeRule.runOnIdle {
            assertEquals("https://music.example/", app.browser.uiState.value.activeTab?.url)
            assertNull(panels.shownId)
        }
        assertHasTheKeyboard(app.browser.uiState.value.activeTabId!!, "The user goes on there")

        open()
        val chat = app.engine.sessions.getValue("chat")
        composeRule.runOnIdle { chat.simulateMedia(TabMedia(playing = true)) }
        composeRule.runOnIdle { controls.hide() }
        node("rail_panel_chat").requestFocus()
        press(KeyEvent.KEYCODE_ENTER, repeats = 12)
        composeRule.runOnIdle { assertNull("Held down, it doesn't show the panel", panels.shownId) }
        // Nor does it choose the row that has the focus in the menu by then: that is still open
        node("web_panel_mute").performClick()
        composeRule.runOnIdle { assertEquals(listOf(MediaCommand.Mute(true)), chat.mediaCommands) }

        node("rail_panel_chat").performMouseInput { rightClick() }
        node("web_panel_remove").performClick()
        node("rail_panel_chat").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(listOf("music"), store.saved.map { it.id }) }
    }

    /** As after signing out: its site has ended on another one, with nothing to go back to. */
    @Test
    fun aPanelThatEndedElsewhere_goesToItsOwnPageAgain() {
        launch()
        open()
        val chat = app.engine.sessions.getValue("chat")
        fun signedOut() = composeRule.runOnIdle { chat.simulatePageLoad("https://bye.example.org/", "Goodbye", canGoBack = false) }
        node("web_panel_menu").performClick()
        node("web_panel_go_to_start").assertDoesNotExist()
        node("web_panel_open_as_tab").assertDoesNotExist()
        press(KeyEvent.KEYCODE_ESCAPE)

        signedOut()
        node("web_panel_menu").performClick()
        node("web_panel_go_to_start").assertTextContains("Go to Chat").performClick()
        composeRule.runOnIdle { assertEquals(listOf("https://chat.example/", "https://chat.example/"), chat.loadedUrls) }
        assertHasTheKeyboard("chat")

        signedOut()
        composeRule.runOnIdle { controls.hide() }
        node("rail_panel_chat").performMouseInput { rightClick() }
        node("web_panel_go_to_start").performClick()
        panel.assertIsDisplayed()
        composeRule.runOnIdle { assertEquals(3, chat.loadedUrls.size) }
        assertHasTheKeyboard("chat", "From its icon, it comes")
    }

    @Test
    fun theIcons_sayWhatGoesOnInTheirPanels() {
        launch()
        open()
        val chat = app.engine.sessions.getValue("chat")
        composeRule.runOnIdle { controls.hide() }
        composeRule.runOnIdle {
            chat.simulatePageLoad("https://chat.example/", "(3) Chat", canGoBack = false)
            chat.simulateMedia(TabMedia(playing = true))
        }
        assertState("rail_panel_chat", "3 new, Playing sound")
        composeRule.runOnIdle { controls.show("chat") }
        assertState("rail_panel_chat", "Selected, 3 new, Playing sound")
        composeRule.runOnIdle { controls.hide() }
        composeRule.runOnIdle { chat.simulateMedia(TabMedia(playing = true, muted = true)) }
        assertState("rail_panel_chat", "3 new, Muted")
        composeRule.runOnIdle {
            chat.simulateMedia(null)
            chat.simulatePageLoad("https://chat.example/", "Chat", canGoBack = false)
        }
        node("rail_panel_chat").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
    }

    @Test
    fun addAPanel_asksForItsAddress() {
        launch()
        node("rail_panel_add").performClick()
        node("add_panel_address").assertTextContains("https://example.com/")
        node("add_panel_address").performTextReplacement("no address at all")
        node("add_panel_confirm").performClick()
        composeRule.onNodeWithText("Enter a web address, such as example.com.").assertIsDisplayed()
        node("add_panel_address").performTextReplacement("notes.example")
        composeRule.onNodeWithText("Enter a web address, such as example.com.").assertDoesNotExist()
        node("add_panel_name").performTextInput("My notes")
        press(KeyEvent.KEYCODE_ENTER)
        node("add_panel_dialog").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals("My notes" to "https://notes.example", store.saved.last().run { name to address.trimEnd('/') }) }
        assertHasTheKeyboard(store.saved.last().id, "It is shown at once")
        node("rail_panel_${store.saved.last().id}").assertIsSelected()
    }

    @Test
    @Config(qualifiers = "$LAPTOP-keysexposed-qwerty")
    fun withAKeyboard_theAddressIsThereToBeTypedOver() {
        launch()
        node("rail_panel_add").performClick()
        node("add_panel_address").assertIsFocused().performTextInput("notes.example")
        node("add_panel_address").assertTextContains("notes.example")
        press(KeyEvent.KEYCODE_ENTER)
        composeRule.runOnIdle { assertEquals("https://notes.example", store.saved.last().address.trimEnd('/')) }
    }

    /** It says nothing of a private tab, whose page can't be a panel either. */
    @Test
    fun addAPanel_doesNotOfferAPrivatePage() {
        launch()
        composeRule.runOnIdle { app.browser.openNewTab("https://secret.example/", isPrivate = true) }
        node("rail_panel_add").performClick()
        node("add_panel_address").assert(hasText("secret", substring = true).not())
        node("add_panel_confirm").assertIsNotEnabled()
        press(KeyEvent.KEYCODE_ESCAPE)
        node("add_panel_dialog").assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(2, store.saved.size) }
    }

    private fun drag(from: String, over: String) {
        node(from).performMouseInput {
            moveTo(center)
            press()
            moveBy(Offset(0f, 12f))
        }
        val at = node(from).fetchSemanticsNode().boundsInRoot
        val to = node(over).fetchSemanticsNode().boundsInRoot
        node(from).performMouseInput { moveTo(Offset(to.center.x - at.left, to.center.y - at.top)) }
        composeRule.waitForIdle()
    }

    private fun drop(from: String) {
        node(from).performMouseInput { release() }
        composeRule.waitForIdle()
    }

    @Test
    fun aTabLetGoOnTheIcons_becomesAPanel_andStaysATab() {
        launch()
        composeRule.runOnIdle { app.browser.openNewTab("https://second.example/") }
        composeRule.runOnIdle { app.browser.openNewTab("https://secret.example/", isPrivate = true) }
        val order = app.browser.uiState.value.tabs.map { it.id }
        val secret = order.last()

        drag("tab_bar_item_$secret", over = "rail_panels")
        assertFalse("Nothing of a private tab", app.chrome.tabDrag.becomesPanel)
        drop("tab_bar_item_$secret")
        drag("tab_bar_item_$tab", over = "rail_panels")
        assertTrue(app.chrome.tabDrag.becomesPanel)
        assertNull("It is no place among the tabs", app.chrome.tabDrag.railTarget)
        drop("tab_bar_item_$tab")

        composeRule.runOnIdle {
            assertEquals(listOf("https://chat.example/", "https://music.example/", "https://example.com/"), store.saved.map { it.address })
            assertEquals(order, app.browser.uiState.value.tabs.map { it.id })
            assertEquals(store.saved.last().id, panels.shownId)
        }
    }

    @Test
    @Config(qualifiers = "w740dp-h360dp-land-xhdpi")
    fun inALowWindow_theIconsAreInAMenu() {
        launch()
        node("rail_panel_chat").assertIsDisplayed()
        node("rail_panel_add").assertDoesNotExist()
        node("rail_panels_more").assertContentDescriptionEquals("More web panels").performClick()
        node("web_panel_item_chat").assertDoesNotExist()
        node("web_panel_item_add").assertIsDisplayed()
        node("web_panel_item_music").assertIsNotSelected().performClick()
        composeRule.runOnIdle { assertEquals("music", panels.shownId) }
        val music = app.engine.sessions.getValue("music")
        composeRule.runOnIdle {
            music.simulatePageLoad("https://music.example/", "(3) Music", canGoBack = false)
            music.simulateMedia(TabMedia(playing = true))
        }
        assertState("rail_panels_more", "Selected, 3 new, Playing sound")
        composeRule.onNode(hasText("3") and hasAnyAncestor(hasTestTag("rail_panels_more")), useUnmergedTree = true).assertExists()
        node("rail_panels_more").assertIsSelected().performClick()
        node("web_panel_item_music").assertIsSelected().performClick()
        composeRule.runOnIdle { assertNull(panels.shownId) }
        assertState("rail_panels_more", "3 new, Playing sound")
    }

    @Test
    @Config(qualifiers = "w700dp-h800dp-mdpi")
    fun onTheRailOpenOverThePage_theyHaveTheirNames_andAChoiceClosesIt() {
        launch()
        composeRule.runOnIdle { app.chrome.tabRailOverlayOpen = true }
        composeRule.onNodeWithTag("rail_panel_title_chat", useUnmergedTree = true).assertIsDisplayed()
        node("rail_panel_chat").performClick()
        composeRule.runOnIdle { assertFalse(app.chrome.tabRailOverlayOpen) }
        assertHasTheKeyboard("chat")
        composeRule.runOnIdle { app.chrome.tabRailOverlayOpen = true }
        node("rail_panel_chat").performClick()
        composeRule.runOnIdle { assertFalse(app.chrome.tabRailOverlayOpen) }
        assertHasTheKeyboard(tab)

        composeRule.runOnIdle { app.chrome.tabRailOverlayOpen = true }
        node("rail_panel_chat").performTouchInput { longClick() }
        node("web_panel_desktop").performClick()
        composeRule.runOnIdle { assertTrue("Nothing that is seen elsewhere", app.chrome.tabRailOverlayOpen) }
        node("rail_panel_chat").performTouchInput { longClick() }
        node("web_panel_open_as_tab").performClick()
        composeRule.runOnIdle { assertFalse(app.chrome.tabRailOverlayOpen) }
        assertHasTheKeyboard(app.browser.uiState.value.activeTabId!!)
    }

    /** The open rail holds the keyboard: its last place is one of these now. */
    @Test
    @Config(qualifiers = "w700dp-h800dp-mdpi")
    fun onTheRailOpenOverThePage_theKeyboardsTabGoesRound() {
        launch()
        composeRule.runOnIdle { app.chrome.tabRailOverlayOpen = true }
        node("rail_panel_add").requestFocus()
        press(KeyEvent.KEYCODE_TAB)
        node("tab_rail_toggle").assertIsFocused()
        press(KeyEvent.KEYCODE_TAB, KeyEvent.META_SHIFT_ON)
        node("rail_panel_add").assertIsFocused()
    }

    // --- the menus, the palette and the notices ---

    private fun openPageTools() {
        node("more_button").performClick()
        node("menu_page_tools").performScrollTo().performClick()
    }

    @Test
    fun thePageInFront_becomesAPanel_fromThePageTools() {
        store.saved = emptyList()
        launch()
        node("more_button").performClick()
        node("menu_web_panels").assertDoesNotExist()
        node("menu_page_tools").performScrollTo().performClick()
        node("menu_add_web_panel").performScrollTo().assertIsEnabled().performClick()
        composeRule.runOnIdle {
            assertEquals(listOf("Example" to "https://example.com/"), store.saved.map { it.name to it.address })
            assertEquals("The tab stays", listOf(tab), app.browser.uiState.value.tabs.map { it.id })
        }
        assertHasTheKeyboard(store.saved.single().id)

        // The icons are on the rail
        node("more_button").performClick()
        node("menu_web_panels").assertDoesNotExist()
        press(KeyEvent.KEYCODE_ESCAPE)
        composeRule.runOnIdle { app.browser.openNewTab("https://secret.example/", isPrivate = true) }
        openPageTools()
        node("menu_add_web_panel").performScrollTo().assertIsNotEnabled()
    }

    @Test
    @Config(qualifiers = PHONE)
    fun onAPhone_theyAreInTheMenu_andInTheTabSwitcher() {
        launch(isPhone = true, afterATouch = true)
        node("more_button").performClick()
        node("menu_web_panels").performScrollTo().performClick()
        node("menu_new_tab").assertDoesNotExist()
        node("menu_web_panels_back").performClick()
        node("menu_new_tab").assertExists()
        node("menu_web_panels").performScrollTo().performClick()
        node("web_panel_item_chat").assertIsNotSelected().performClick()
        assertHasTheKeyboard("chat")
        goBack()
        panel.assertDoesNotExist()

        node("tab_switcher_button").performClick()
        node("switcher_web_panels").assertIsDisplayed().performClick()
        node("web_panel_item_music").performClick()
        node("tab_switcher").assertDoesNotExist()
        assertHasTheKeyboard("music")
        goBack()
        assertHasTheKeyboard(tab)

        node("tab_switcher_button").performClick()
        node("switcher_web_panels").performClick()
        node("web_panel_item_add").performClick()
        node("add_panel_dialog").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = PHONE)
    fun onAPhoneWithoutAPanel_nothingOfThemTakesRoom() {
        store.saved = emptyList()
        launch(isPhone = true)
        node("more_button").performClick()
        node("menu_web_panels").assertDoesNotExist()
        press(KeyEvent.KEYCODE_ESCAPE)
        node("tab_switcher_button").performClick()
        node("tab_switcher").assertIsDisplayed()
        node("switcher_web_panels").assertDoesNotExist()
    }

    /** Runs the command that the palette puts first for [typed]. */
    private fun runFromThePalette(typed: String) {
        composeRule.runOnIdle { app.chrome.showCommandPalette = true }
        node("command_palette_input").performTextInput(typed)
        press(KeyEvent.KEYCODE_ENTER)
        composeRule.runOnIdle { assertFalse(typed, app.chrome.showCommandPalette) }
    }

    /** As their keys are, which the palette names beside them. */
    @Test
    fun findAndPrint_inThePalette_areAboutThePageTheUserIsIn() {
        launch()
        open()
        val sessions = app.engine.sessions
        fun prints() = composeRule.runOnIdle { listOf("chat", tab).map { sessions.getValue(it).printCount } }
        runFromThePalette("print")
        assertEquals("The panel's page", listOf(1, 0), prints())
        runFromThePalette("find in page")
        composeRule.runOnIdle { assertEquals("chat", app.browser.findInPage.value?.tabId) }
        press(KeyEvent.KEYCODE_ESCAPE)

        composeRule.runOnIdle { view(tab).requestFocus() }
        runFromThePalette("print")
        assertEquals("The tab's", listOf(1, 1), prints())
        runFromThePalette("find in page")
        composeRule.runOnIdle { assertEquals(tab, app.browser.findInPage.value?.tabId) }
        press(KeyEvent.KEYCODE_ESCAPE)

        // The toolbar is the tab's, wherever the user is
        composeRule.runOnIdle { view("chat").requestFocus() }
        node("more_button").performClick()
        node("menu_find_in_page").performScrollTo().performClick()
        composeRule.runOnIdle { assertEquals(tab, app.browser.findInPage.value?.tabId) }
    }

    @Test
    fun thePalette_showsAPanelByItsName_andHidesIt() {
        launch()
        runFromThePalette("music")
        assertHasTheKeyboard("music", "Its name is enough")
        runFromThePalette("show chat")
        assertHasTheKeyboard("chat")
        composeRule.runOnIdle { app.chrome.showCommandPalette = true }
        node("command_palette_input").performTextInput("show")
        node("palette_web_panel_music").assertIsNotSelected()
        node("palette_web_panel_chat").assertDoesNotExist()
        press(KeyEvent.KEYCODE_ESCAPE)
        runFromThePalette("hide panel")
        panel.assertDoesNotExist()
        assertHasTheKeyboard(tab)

        composeRule.runOnIdle { app.chrome.showCommandPalette = true }
        node("command_palette_input").performTextInput("web panels")
        node("palette_add_web_panel").performClick()
        composeRule.runOnIdle { assertEquals("https://example.com/", store.saved.last().address) }
        composeRule.runOnIdle { app.chrome.showCommandPalette = true }
        node("command_palette_input").performTextInput("web panels")
        node("palette_add_web_panel").assertDoesNotExist()
    }

    @Test
    fun aRemovedPanel_canBeHadBack() {
        launch()
        open()
        node("web_panel_menu").performClick()
        node("web_panel_remove").performClick()
        composeRule.onNodeWithText("Removed Chat from the web panels.").assertIsDisplayed()
        node("web_panel_notice_action").performClick()
        node("web_panel_notice").assertDoesNotExist()
        composeRule.runOnIdle {
            assertEquals("In its place, as wide as it was", listOf("chat" to 400, "music" to 380), store.saved.map { it.id to it.width })
        }
        node("rail_panel_chat").assertIsNotSelected()

        composeRule.runOnIdle { controls.remove("chat") }
        node("web_panel_notice").assertIsDisplayed()
        composeRule.mainClock.advanceTimeBy(11_000)
        node("web_panel_notice").assertDoesNotExist()
    }

    @Test
    fun aNinthPanel_isRefusedInTheOpen() {
        store.saved = List(WebPanels.MAX_PANELS) { WebPanel("$it", "https://$it.example/", "Panel $it") }
        launch()
        node("rail_panel_7").assertIsDisplayed()
        node("rail_panel_add").assertDoesNotExist()
        openPageTools()
        node("menu_add_web_panel").performScrollTo().performClick()
        composeRule.onNodeWithText("There is room for 8 web panels. Remove one to add another.").assertIsDisplayed()
        panel.assertDoesNotExist()
        composeRule.runOnIdle { assertEquals(8, store.saved.size) }
    }

    /** The entry is there and says where the tools are: they stand below a tab's page. */
    @Test
    fun theDeveloperTools_wantAPanelsPageInATab() {
        launch()
        open()
        composeRule.runOnIdle { app.engine.sessions.getValue("chat").simulateContextMenu(linkUrl = null) }
        node("page_menu_inspect_element").performScrollTo().assertIsEnabled().performClick()
        node("web_panel_notice").assertIsDisplayed()
        composeRule.runOnIdle { app.browser.webPanels.dismissNotice() }

        composeRule.runOnIdle { app.chrome.focusContent() }
        press(KeyEvent.KEYCODE_F12)
        node("web_panel_notice_action").performClick()
        node("web_panel_notice").assertDoesNotExist()
        composeRule.runOnIdle {
            val state = app.browser.uiState.value
            assertEquals("https://chat.example/", state.activeTab?.url)
            assertEquals(2, state.tabs.size)
            assertFalse(state.panels.isActive)
        }
    }

    /** In a tab in front, with the keyboard in it. */
    private fun openATerminal() {
        val host = app.terminal.saveHost(SshHost(id = "", label = "Home", hostname = "home.example", username = "maria"), password = "secret")
        composeRule.runOnIdle {
            val target = TerminalTarget.SavedHost(host.id)
            app.terminal.connect(app.browser.openTerminal(target), target)
        }
        composeRule.waitUntil(5_000) {
            ShadowLooper.idleMainLooper()
            focused() is TerminalScreenView
        }
    }

    /** Where most commands have other keys, as the shell has the usual ones. */
    @Test
    fun besideATerminal_thePanelHasThePagesKeys_andTheTerminalHasItsOwnAgainAfterIt() {
        launch()
        fun assertSettingsHas(keys: String) {
            node("more_button").performClick()
            composeRule.onNode(hasText(keys) and hasAnyAncestor(hasTestTag("menu_settings")), useUnmergedTree = true).assertExists()
            composeRule.runOnIdle { app.chrome.focusContent() }
            press(KeyEvent.KEYCODE_ESCAPE)
        }
        openATerminal()
        assertSettingsHas("Ctrl+Shift+,")

        open()
        assertHasTheKeyboard("chat")
        assertSettingsHas("Ctrl+,")
        assertHasTheKeyboard("chat")
        press(KeyEvent.KEYCODE_W, KeyEvent.META_CTRL_ON, KeyEvent.META_CTRL_LEFT_ON)
        panel.assertDoesNotExist()
        composeRule.runOnIdle { assertTrue("${focused()}", focused() is TerminalScreenView) }
    }

    /** As a site's notification does when it is tapped. */
    @Test
    fun aPanelAskedForFromOutside_hasTheKeyboard_whateverWasOpen() {
        launch()
        composeRule.runOnIdle { app.chrome.showCommandPalette = true }
        composeRule.runOnIdle {
            assertEquals("chat", app.browser.showTabForSite("https://chat.example/room"))
            app.chrome.makeWayForPage()
        }
        composeRule.runOnIdle { assertFalse(app.chrome.showCommandPalette) }
        assertHasTheKeyboard("chat")
    }

    private fun DpRect.isWithin(other: DpRect) =
        left >= other.left - 1.dp && right <= other.right + 1.dp && top >= other.top - 1.dp && bottom <= other.bottom + 1.dp

    /** In sight and 48 dp wide, each of [buttons] of the bar, none of the others, and at least [room] between them for the site. */
    private fun assertTheBarHas(buttons: List<String>, room: Dp, why: String) {
        val bar = node("web_panel_bar").place
        var start = bar.left + 4.dp
        var end = bar.right
        for (button in listOf("back", "reload", "as_tab", "menu", "hide")) {
            if (button !in buttons) {
                node("web_panel_$button").assertDoesNotExist()
                continue
            }
            val place = node("web_panel_$button").place
            assertTrue("$why: $button at $place", place.isWithin(panel.place) && place.width >= 47.5.dp)
            if (button == "back" || button == "reload") start = maxOf(start, place.right) else end = minOf(end, place.left)
        }
        // Without the space around it, and the open lock in front
        val left = end - start - 16.dp - 24.dp
        assertTrue("$why: $left for the site", left >= room)
        assertTrue(why, node("web_panel_title").place.isWithin(panel.place))
    }

    private fun showASignIn() = composeRule.runOnIdle {
        app.engine.sessions.getValue("chat").simulatePageLoad("http://sign-in.accounts.of-another-site.example.org/", "Sign in", canGoBack = true)
    }

    /** A page there must not pass for the panel's own, and nobody can tell from a name of three letters. */
    @Test
    @Config(qualifiers = "w411dp-h640dp-port-xhdpi")
    fun howeverNarrowTheWindow_theBarNamesTheSite() {
        launch(isPhone = true)
        open()
        showASignIn()
        assertTheBarHas(listOf("back", "reload", "as_tab", "menu", "hide"), 120.dp, "411 dp")
        for (width in listOf(360, 320)) {
            resize(width, 640)
            assertTheBarHas(listOf("back", "menu", "hide"), 120.dp, "$width dp")
        }
        // Not a phone's any more, but half of one's screen can be
        for ((width, room) in listOf(240 to 90.dp, 213 to 60.dp)) {
            resize(width, 640)
            assertTheBarHas(listOf("menu", "hide"), room, "$width dp")
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    fun onASmallPhoneWithALargeInterface_theBarNamesTheSite() {
        launch(isPhone = true, interfaceSize = 150)
        open()
        showASignIn()
        assertTheBarHas(listOf("back", "menu", "hide"), 120.dp, "The largest interface there is room for")
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    fun whatTheBarHasNoRoomFor_isInItsMenu() {
        launch(isPhone = true)
        open()
        showASignIn()
        val chat = app.engine.sessions.getValue("chat")
        node("web_panel_menu").performClick()
        node("web_panel_menu_back").assertDoesNotExist()
        node("web_panel_menu_reload").assertTextContains("Reload").performClick()
        composeRule.runOnIdle { assertEquals(1, chat.reloadCount) }

        resize(240, 640)
        node("web_panel_menu").performClick()
        node("web_panel_menu_back").assertIsEnabled().performClick()
        composeRule.runOnIdle { assertEquals(1, chat.goBackCount) }
        composeRule.runOnIdle { chat.simulatePageLoad("https://chat.example/", "Chat", canGoBack = false) }
        node("web_panel_menu").performClick()
        node("web_panel_menu_back").assertIsNotEnabled()
        node("web_panel_open_as_tab").performClick()
        composeRule.runOnIdle { assertEquals("https://chat.example/", app.browser.uiState.value.activeTab?.url) }
        panel.assertDoesNotExist()
    }
}

private const val LAPTOP = "w1280dp-h800dp-land-mdpi"
private const val PHONE = "w411dp-h891dp-port-420dpi"
