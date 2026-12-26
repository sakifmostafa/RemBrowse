package com.rembrowser.rembrowse.ui

import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent
import android.view.View
import android.view.Window
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.platform.ComposeView
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.requestFocus
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.BrowserKeys
import com.rembrowser.rembrowse.data.InMemorySecretStore
import com.rembrowser.rembrowse.data.InMemoryTerminalStore
import com.rembrowser.rembrowse.data.TerminalSettings
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
import com.rembrowser.rembrowse.fakes.FakeSshConnector
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.model.SshHost
import com.rembrowser.rembrowse.model.TerminalTarget
import com.rembrowser.rembrowse.terminal.TerminalScreenView
import com.rembrowser.rembrowse.terminal.TerminalStatus
import com.rembrowser.rembrowse.ui.components.LocalSiteIconsEnabled
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import com.rembrowser.rembrowse.viewmodel.DownloadsViewModel
import com.rembrowser.rembrowse.viewmodel.ExtensionsViewModel
import com.rembrowser.rembrowse.viewmodel.TerminalViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper
import java.util.concurrent.CountDownLatch

/**
 * A connected terminal with the keyboard, its keys going through the window as MainActivity's
 * do: the window's content root ([BrowserKeys.windowContent]) reads them before the keyboard app,
 * then the activity's dispatchKeyEvent ([BrowserKeys.dispatchKeyEvent]) before the focused view,
 * the terminal's own [TerminalScreenView]. The shell keeps Esc, Ctrl+C and Ctrl+L; the browser's
 * Ctrl+Shift keys, Ctrl+Shift+T among them, reach the browser.
 *
 * The test sets both hooks up itself; MainActivityInputTest checks that the activity's
 * dispatchKeyEvent hands keys to BrowserKeys.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
class TerminalKeysUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine = FakeBrowserEngine()
    private val browserVm = BrowserViewModel(engine, FakeBrowserStateRepository())
    private val extVm = ExtensionsViewModel(FakeExtensionManager(), FakeAmoApiClient(), uiScope)
    private val downloadsVm = DownloadsViewModel(
        storage = FakeDownloadStorage(),
        history = FakeDownloadHistoryStore(),
        scope = uiScope,
        ioDispatcher = Dispatchers.Unconfined
    )
    private val chrome = BrowserChromeState()
    private val connector = FakeSshConnector()
    private val mainHandler = Handler(Looper.getMainLooper())
    private val terminalVm = TerminalViewModel(
        store = InMemoryTerminalStore(),
        secrets = InMemorySecretStore(),
        connector = connector,
        scope = uiScope,
        postToMain = { mainHandler.post(it) },
        onTabTitleChanged = browserVm::setTerminalTitle
    )
    private val keys = BrowserKeys(browserVm, chrome, terminalVm::zoomText)

    @After
    fun tearDown() {
        terminalVm.closeAll()
        uiScope.cancel()
    }

    /**
     * The view with the focus, as MainActivity's currentFocus gives it: the window's
     * (Robolectric's activity answers null whatever has the focus).
     */
    private fun focus(): View? = composeRule.activity.window.currentFocus

    /** Waits for [condition], letting the main thread run what was posted to it. */
    private fun waitFor(condition: () -> Boolean) = composeRule.waitUntil(5_000) {
        ShadowLooper.idleMainLooper()
        condition()
    }

    /**
     * The screen in the activity's window as MainActivity puts it there, inside the layout that
     * reads keys before the keyboard app, and with the activity's dispatchKeyEvent handing keys to
     * the browser first (the window's callback is the activity, as MainActivity's override is).
     */
    private fun launch() {
        composeRule.runOnUiThread {
            val activity = composeRule.activity
            val screen = ComposeView(activity).apply {
                setContent {
                    CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
                        RemBrowseTheme {
                            RemBrowseScreen(
                                browserViewModel = browserVm,
                                extensionsViewModel = extVm,
                                downloadsViewModel = downloadsVm,
                                chrome = chrome,
                                versionName = "test",
                                onPickLocalXpi = {},
                                terminalViewModel = terminalVm,
                                paneViewport = { _, modifier -> Box(modifier) },
                                extensionPopupContent = { Box(it) }
                            )
                        }
                    }
                }
            }
            activity.setContentView(keys.windowContent(screen) { focus() })
            val toActivity = activity.window.callback
            activity.window.callback = object : Window.Callback by toActivity {
                override fun dispatchKeyEvent(event: KeyEvent): Boolean =
                    keys.dispatchKeyEvent(event, focus()) { toActivity.dispatchKeyEvent(it) }
            }
        }
        composeRule.waitForIdle()
    }

    /** A terminal tab connected to a saved host, its screen with the keyboard; returns its shell. */
    private fun connectedTerminal(): FakeSshConnector.FakeShell {
        val host = terminalVm.saveHost(SshHost(id = "", label = "Home", hostname = "home.example", username = "maria"), password = "secret")
        composeRule.runOnUiThread {
            val target = TerminalTarget.SavedHost(host.id)
            val tab = browserVm.openTerminal(target)
            terminalVm.connect(tab, target)
        }
        waitFor { terminalVm.session(browserVm.uiState.value.activeTabId!!).status.value is TerminalStatus.Connected }
        waitFor { focus() is TerminalScreenView }
        return connector.shells.single()
    }

    /**
     * Presses and lets go of [keyCode] on a physical keyboard, through the window as Android hands
     * it on: down the focused views' ancestors before the keyboard app (there is none here), then
     * to the window's callback, the activity.
     */
    private fun press(keyCode: Int, metaState: Int = 0) {
        composeRule.runOnUiThread {
            val decor = composeRule.activity.window.decorView
            val time = SystemClock.uptimeMillis()
            for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                val event = KeyEvent(
                    time, time, action, keyCode, 0, metaState,
                    KeyCharacterMap.VIRTUAL_KEYBOARD, 0, 0, InputDevice.SOURCE_KEYBOARD
                )
                if (!decor.dispatchKeyEventPreIme(event)) decor.dispatchKeyEvent(event)
            }
        }
        composeRule.waitForIdle()
    }

    /** As Ctrl+L does; told to the composition, whose clock stands still. */
    private fun askForTheAddressBar() {
        composeRule.runOnUiThread { chrome.focusAddressBar() }
        composeRule.waitForIdle()
    }

    private val ctrl = KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON
    private val ctrlShift = ctrl or KeyEvent.META_SHIFT_ON or KeyEvent.META_SHIFT_LEFT_ON

    @Test
    fun theZoomKeys_resizeTheTerminalsText_andTheShellNeverSeesThem() {
        launch()
        val shell = connectedTerminal()
        val usual = TerminalSettings.DEFAULT_FONT_SIZE_SP
        press(KeyEvent.KEYCODE_EQUALS, ctrl)
        press(KeyEvent.KEYCODE_NUMPAD_ADD, ctrl)
        assertEquals(usual + 2, terminalVm.uiState.value.settings.fontSizeSp)
        press(KeyEvent.KEYCODE_MINUS, ctrl)
        assertEquals(usual + 1, terminalVm.uiState.value.settings.fontSizeSp)
        press(KeyEvent.KEYCODE_0, ctrl)
        assertEquals(usual, terminalVm.uiState.value.settings.fontSizeSp)
        assertEquals("", shell.typed())
        assertEquals("Pages keep their zoom", 100, browserVm.uiState.value.settings.pageZoom)
    }

    @Test
    fun theShellKeepsEscCtrlCAndCtrlL_andCtrlShiftTOpensANewTerminal() {
        launch()
        val shell = connectedTerminal()
        val terminalTab = browserVm.uiState.value.activeTabId!!
        val tabCount = browserVm.uiState.value.tabs.size

        // Esc, Ctrl+C and Ctrl+L: to the shell, as they are typed
        press(KeyEvent.KEYCODE_ESCAPE)
        press(KeyEvent.KEYCODE_C, ctrl)
        press(KeyEvent.KEYCODE_L, ctrl)
        waitFor { shell.typed().length >= 3 }
        assertEquals("\u001b\u0003\u000c", shell.typed())
        assertFalse("Ctrl+L stays the shell's: not the address bar", browserVm.uiState.value.isAddressBarFocused)
        assertEquals(tabCount, browserVm.uiState.value.tabs.size)

        // Ctrl+Shift+T: the browser opens a new terminal, and the shell sees neither its press nor its release
        press(KeyEvent.KEYCODE_T, ctrlShift)
        assertEquals(tabCount + 1, browserVm.uiState.value.tabs.size)
        val opened = browserVm.uiState.value.activeTab!!
        assertTrue("A new terminal, shown", opened.isTerminal && opened.id != terminalTab)
        assertEquals("Nothing more typed", "\u001b\u0003\u000c", shell.typed())
    }

    /** The tab switcher over the terminal, with the keyboard in its search field, closed with Esc. */
    private fun openAndCloseTheTabSwitcher() {
        composeRule.runOnUiThread { chrome.showTabSwitcher = true }
        composeRule.waitForIdle()
        composeRule.runOnUiThread { chrome.focusTabSearch() }
        composeRule.waitForIdle()
        assertFalse("The search field has the keyboard", focus() is TerminalScreenView)
        press(KeyEvent.KEYCODE_ESCAPE)
        assertFalse("Closed", chrome.showTabSwitcher)
    }

    @Test
    fun afterTheTabSwitcher_whatIsTypedIsTheShellsAgain() {
        launch()
        val shell = connectedTerminal()
        openAndCloseTheTabSwitcher()
        press(KeyEvent.KEYCODE_L)
        press(KeyEvent.KEYCODE_S)
        waitFor { shell.typed().length >= 2 }
        assertEquals("ls", shell.typed())
    }

    @Test
    fun afterTheTabSwitcher_enterStillReconnects() {
        launch()
        connectedTerminal().end("Connection lost")
        val terminal = terminalVm.session(browserVm.uiState.value.activeTabId!!)
        waitFor { terminal.status.value is TerminalStatus.Disconnected }
        openAndCloseTheTabSwitcher()
        press(KeyEvent.KEYCODE_ENTER)
        waitFor { terminal.status.value is TerminalStatus.Connected }
        assertEquals("Connected anew", 2, connector.shells.size)
    }

    @Test
    fun afterTheAddressBar_enterStillReconnects() {
        launch()
        connectedTerminal().end("Connection lost")
        val terminal = terminalVm.session(browserVm.uiState.value.activeTabId!!)
        waitFor { terminal.status.value is TerminalStatus.Disconnected }
        composeRule.onNodeWithTag("omnibox_input").requestFocus()
        composeRule.waitForIdle()
        assertTrue(browserVm.uiState.value.isAddressBarFocused)
        press(KeyEvent.KEYCODE_ESCAPE)
        press(KeyEvent.KEYCODE_ENTER)
        waitFor { terminal.status.value is TerminalStatus.Connected }
        assertEquals("Connected anew", 2, connector.shells.size)
    }

    private fun onScreen(change: () -> Unit) {
        composeRule.runOnUiThread { change() }
        composeRule.waitForIdle()
    }

    /** A page in the pane at the right, whose tab it returns; the one at the left is in front. */
    private fun aPageAtTheRight(): String {
        onScreen {
            browserVm.navigatePane(0, "https://page.example/")
            browserVm.splitCurrentTab(currentOnLeft = false)
            browserVm.focusPane(0)
        }
        return browserVm.uiState.value.paneTabIds[1]
    }

    /** It can do so seconds after it was clicked, when a password is being typed into the terminal. */
    @Test
    fun aPageBesideTheTerminal_opensAndClosesATab_withoutTakingTheKeyboard() {
        launch()
        val page = aPageAtTheRight()
        val shell = connectedTerminal()

        press(KeyEvent.KEYCODE_A)
        onScreen { engine.sessions.getValue(page).simulateNewTab("https://popup.example/") }
        val popup = browserVm.uiState.value.paneTabIds[1]
        assertNotEquals(page, popup)
        press(KeyEvent.KEYCODE_B)
        onScreen { engine.sessions.getValue(popup).simulateCloseRequest() }
        assertEquals(page, browserVm.uiState.value.paneTabIds[1])
        press(KeyEvent.KEYCODE_C)

        waitFor { shell.typed().length >= 3 }
        assertEquals("abc", shell.typed())
    }

    /** Nor a page whose tab was left for the terminal's. */
    @Test
    fun aPageInATabBehind_opensAndClosesATab_withoutTakingTheKeyboard() {
        launch()
        onScreen { browserVm.navigatePane(0, "https://page.example/") }
        val page = browserVm.uiState.value.activeTabId!!
        val shell = connectedTerminal()
        val terminal = browserVm.uiState.value.activeTabId!!

        press(KeyEvent.KEYCODE_A)
        onScreen { engine.sessions.getValue(page).simulateNewTab("https://popup.example/") }
        val popup = browserVm.uiState.value.tabs.single { it.openerTabId == page }.id
        assertEquals("The terminal stays", terminal, browserVm.uiState.value.activeTabId)
        press(KeyEvent.KEYCODE_B)
        onScreen { engine.sessions.getValue(popup).simulateCloseRequest() }
        assertEquals(terminal, browserVm.uiState.value.activeTabId)
        press(KeyEvent.KEYCODE_C)

        waitFor { shell.typed().length >= 3 }
        assertEquals("abc", shell.typed())
    }

    /** The page was busy when its link was clicked, and the terminal is typed into by the time the click comes. */
    @Test
    fun aLinkClickedInThePageBesideTheTerminal_opensBetweenThem_withoutTakingTheKeyboard() {
        launch()
        val page = aPageAtTheRight()
        onScreen { browserVm.swapPanes(0, 1) }
        onScreen { browserVm.toggleLinksBeside(paneIndex = 0) }
        onScreen { browserVm.focusPane(1) }
        val shell = connectedTerminal()
        val terminal = browserVm.uiState.value.activeTabId!!
        assertEquals(listOf(page, terminal), browserVm.uiState.value.paneTabIds)

        press(KeyEvent.KEYCODE_A)
        engine.holdLoadsOfNewSessions = true
        onScreen { engine.sessions.getValue(page).simulateLinkClick("https://link.example/") }
        press(KeyEvent.KEYCODE_B)
        val link = browserVm.uiState.value.tabs.last().id
        assertEquals(listOf(page, link, terminal), browserVm.uiState.value.paneTabIds)
        composeRule.onNodeWithTag("browser_pane_2").assertIsDisplayed()
        onScreen { engine.sessions.getValue(link).simulateDownload("https://link.example/", "file.zip") }
        press(KeyEvent.KEYCODE_C)
        assertEquals("It was a file", listOf(page, terminal), browserVm.uiState.value.paneTabIds)

        waitFor { shell.typed().length >= 3 }
        assertEquals("abc", shell.typed())
        assertTrue(focus() is TerminalScreenView)
    }

    /** Back on the link's page shows the terminal again where it was, and is meant for the page beside it. */
    @Test
    fun theTerminalWhosePaneALinkTook_isBack_withoutTakingTheKeyboard() {
        launch()
        val page = aPageAtTheRight()
        onScreen { browserVm.swapPanes(0, 1) }
        onScreen { browserVm.focusPane(1) }
        val shell = connectedTerminal()
        val terminal = browserVm.uiState.value.activeTabId!!
        onScreen { browserVm.focusPane(0) }
        onScreen { browserVm.toggleLinksBeside() }
        onScreen { engine.sessions.getValue(page).simulateLinkClick("https://link.example/") }
        assertFalse(terminal in browserVm.uiState.value.paneTabIds)

        onScreen { browserVm.focusPane(1) }
        onScreen { browserVm.goBack(pageFirst = true) }
        assertEquals(listOf(page, terminal), browserVm.uiState.value.paneTabIds)
        assertEquals(page, browserVm.uiState.value.activeTabId)
        composeRule.onNodeWithTag("browser_pane_1").assertIsDisplayed()
        press(KeyEvent.KEYCODE_A)
        assertFalse(focus() is TerminalScreenView)
        assertEquals("", shell.typed())
        assertFalse("It goes on meanwhile", shell.closed)
    }

    @Test
    fun goingToTheTerminalFromAFullscreenPageBesideIt_showsItAndGivesItTheKeyboard() {
        launch()
        val page = aPageAtTheRight()
        val shell = connectedTerminal()
        val terminal = browserVm.uiState.value.activeTabId!!
        onScreen { browserVm.focusPane(1) }
        onScreen { engine.sessions.getValue(page).simulateFullScreen(true) }
        assertEquals(page, browserVm.uiState.value.fullscreenTabId)

        onScreen { browserVm.selectTab(terminal) }
        composeRule.onNodeWithTag("browser_pane_0").assertIsDisplayed()
        press(KeyEvent.KEYCODE_L)

        waitFor { shell.typed().isNotEmpty() }
        assertEquals("l", shell.typed())
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi-keysexposed-qwerty")
    fun aPasswordAskedForInThePaneBehind_takesTheKeyboard_onceThatPaneIsInFront() {
        launch()
        aPageAtTheRight()
        val host = terminalVm.saveHost(SshHost(id = "", label = "Home", hostname = "home.example", username = "maria"), password = null)
        onScreen {
            val target = TerminalTarget.SavedHost(host.id)
            val tab = browserVm.openTerminal(target)
            browserVm.focusPane(1)
            terminalVm.connect(tab, target)
        }
        waitFor { composeRule.onAllNodesWithTag("terminal_password_field").fetchSemanticsNodes().isNotEmpty() }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("terminal_password_field").assertIsNotFocused()

        onScreen { browserVm.focusPane(0) }
        composeRule.onNodeWithTag("terminal_password_field").assertIsFocused()
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi-keysexposed-qwerty")
    fun aNewTerminalsField_hasTheKeyboard_afterTheTabSwitcherToo_butNotInThePaneBehind() {
        launch()
        press(KeyEvent.KEYCODE_T, ctrlShift)
        val field = composeRule.onNodeWithTag("terminal_quick_connect")
        field.assertIsFocused()
        openAndCloseTheTabSwitcher()
        field.assertIsFocused()
        onScreen { browserVm.closeTab(browserVm.uiState.value.activeTabId!!) }

        aPageAtTheRight()
        onScreen {
            browserVm.openTerminal(TerminalTarget.Picker)
            browserVm.focusPane(1)
        }
        field.assertIsNotFocused()
        onScreen { browserVm.focusPane(0) }
        field.assertIsFocused()
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi-keysexposed-qwerty")
    fun aNewTerminalThatComesToTheFront_behindTheTabSwitcher_leavesItsSearchTheKeyboard() {
        launch()
        press(KeyEvent.KEYCODE_T, ctrlShift)
        val terminal = browserVm.uiState.value.activeTabId!!
        onScreen { browserVm.openNewTab(url = "https://example.com/") }
        assertNotEquals(terminal, browserVm.uiState.value.activeTabId)
        onScreen { chrome.showTabSwitcher = true }
        val search = composeRule.onNodeWithTag("switcher_search")
        search.assertIsFocused()

        onScreen { browserVm.selectTab(terminal) }
        composeRule.onNodeWithTag("terminal_quick_connect").assertIsNotFocused()
        search.assertIsFocused()
        press(KeyEvent.KEYCODE_ESCAPE)
        composeRule.onNodeWithTag("terminal_quick_connect").assertIsFocused()
    }

    /** What is typed into its search went on into the password, or into the shell. */
    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi-keysexposed-qwerty")
    fun theTabSwitchersSearch_keepsTheKeyboard_whileTheTerminalBehindItAsksForAPasswordAndConnects() {
        launch()
        val host = terminalVm.saveHost(SshHost(id = "", label = "Home", hostname = "home.example", username = "maria"), password = null)
        val target = TerminalTarget.SavedHost(host.id)
        var tab = ""
        onScreen { tab = browserVm.openTerminal(target) }
        onScreen { chrome.showTabSwitcher = true }
        val search = composeRule.onNodeWithTag("switcher_search")
        search.assertIsFocused()

        onScreen { terminalVm.connect(tab, target) }
        waitFor { composeRule.onAllNodesWithTag("terminal_password_field").fetchSemanticsNodes().isNotEmpty() }
        composeRule.waitForIdle()
        search.assertIsFocused()

        press(KeyEvent.KEYCODE_ESCAPE)
        composeRule.onNodeWithTag("terminal_password_field").assertIsFocused()

        onScreen { chrome.showTabSwitcher = true }
        search.assertIsFocused()
        onScreen { terminalVm.session(tab).answerPassword("secret") }
        waitFor { terminalVm.session(tab).status.value is TerminalStatus.Connected }
        composeRule.waitForIdle()
        search.assertIsFocused()

        press(KeyEvent.KEYCODE_ESCAPE)
        waitFor { focus() is TerminalScreenView }
    }

    /**
     * The address bar gets the keyboard a frame after it is asked for. A server that answered right
     * then gave it to the shell, or to the password's field, and the whole address went there.
     */
    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi-keysexposed-qwerty")
    fun theAddressBar_hasTheKeyboard_wheneverTheServerAnswers() {
        launch()
        for (password in listOf("secret", null)) {
            val host = terminalVm.saveHost(SshHost(id = "", label = "Home", hostname = "home.example", username = "maria"), password)
            for (frames in 0..3) {
                val answers = CountDownLatch(1)
                connector.answers = answers
                val target = TerminalTarget.SavedHost(host.id)
                var tab = ""
                onScreen {
                    tab = browserVm.openTerminal(target)
                    terminalVm.connect(tab, target)
                }
                val terminal = terminalVm.session(tab)

                composeRule.mainClock.autoAdvance = false
                askForTheAddressBar()
                repeat(frames) { composeRule.mainClock.advanceTimeByFrame() }
                answers.countDown()
                waitFor { terminal.status.value.let { if (password != null) it is TerminalStatus.Connected else it is TerminalStatus.NeedsPassword } }
                repeat(4) { composeRule.mainClock.advanceTimeByFrame() }
                composeRule.mainClock.autoAdvance = true
                composeRule.waitForIdle()

                val case = "${terminal.status.value}, $frames frames after it was asked for"
                assertTrue(case, browserVm.uiState.value.isAddressBarFocused)
                composeRule.onNodeWithTag("omnibox_input").assertIsFocused()
                press(KeyEvent.KEYCODE_ESCAPE)
                assertFalse(case, browserVm.uiState.value.isAddressBarFocused)
            }
        }
    }

    /** From the tab switcher, too, where the terminal has the keyboard again as that closes. */
    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi-keysexposed-qwerty")
    fun theAddressBar_askedForInTheTabSwitcher_doesNotLeaveALetterToTheShellBehindIt() {
        launch()
        val shell = connectedTerminal()
        for (frames in 0..3) {
            onScreen { chrome.showTabSwitcher = true }
            composeRule.mainClock.autoAdvance = false
            askForTheAddressBar()
            repeat(frames) { composeRule.mainClock.advanceTimeByFrame() }
            press(KeyEvent.KEYCODE_A)
            composeRule.mainClock.autoAdvance = true
            composeRule.waitForIdle()
            assertEquals("$frames frames later", "", shell.typed())
            assertTrue(browserVm.uiState.value.isAddressBarFocused)
            press(KeyEvent.KEYCODE_ESCAPE)
            // The letter that reached the bar opened its suggestions: those close first
            if (browserVm.uiState.value.isAddressBarFocused) press(KeyEvent.KEYCODE_ESCAPE)
            waitFor { focus() is TerminalScreenView }
        }
    }

    /** Side by side shows a tab that was out of sight: the page in front keeps the keyboard. */
    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi-keysexposed-qwerty")
    fun aNewTerminalThatComesIntoThePaneBehind_leavesTheKeyboardWhereItIs() {
        launch()
        onScreen { browserVm.navigatePane(0, "https://page.example/") }
        val page = browserVm.uiState.value.activeTabId!!
        press(KeyEvent.KEYCODE_T, ctrlShift)
        onScreen { browserVm.selectTab(page) }
        composeRule.onNodeWithTag("browser_pane_0").assertIsFocused()

        onScreen { browserVm.setLayoutMode(LayoutMode.SPLIT_1X2) }

        composeRule.onNodeWithTag("terminal_quick_connect").assertIsNotFocused()
        composeRule.onNodeWithTag("browser_pane_0").assertIsFocused()
    }

    /** With a finger alone, that would bring up the on-screen keyboard each time. */
    @Test
    fun withoutAPhysicalKeyboard_aNewTerminalsField_isLeftAloneAfterTheTabSwitcher() {
        launch()
        press(KeyEvent.KEYCODE_T, ctrlShift)
        composeRule.onNodeWithTag("terminal_quick_connect").assertIsFocused()

        openAndCloseTheTabSwitcher()

        composeRule.onNodeWithTag("terminal_quick_connect").assertIsNotFocused()
        composeRule.onNodeWithTag("browser_pane_0").assertIsFocused()
    }

    /** From the menu, while an address is typed: the new tab's field is what comes next, on a phone too. */
    @Test
    fun aNewTerminalWhileAnAddressIsTyped_hasTheKeyboardInItsField() {
        launch()
        onScreen { browserVm.navigatePane(0, "https://page.example/") }
        composeRule.onNodeWithTag("omnibox_input").requestFocus()
        composeRule.onNodeWithTag("omnibox_input").performTextReplacement("half typed")

        onScreen { browserVm.openTerminal(TerminalTarget.Picker) }

        composeRule.onNodeWithTag("terminal_quick_connect").assertIsFocused()
        assertFalse(browserVm.uiState.value.isAddressBarFocused)
    }
}
