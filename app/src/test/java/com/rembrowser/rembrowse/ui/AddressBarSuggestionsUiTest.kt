package com.rembrowser.rembrowse.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.TextRange
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.ui.components.LocalSiteIconsEnabled
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import com.rembrowser.rembrowse.viewmodel.DownloadsViewModel
import com.rembrowser.rembrowse.viewmodel.ExtensionsViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/** The suggestions the top address bar offers as text is typed into it. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
class AddressBarSuggestionsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine = FakeBrowserEngine()
    private val browserVm = BrowserViewModel(engine, FakeBrowserStateRepository())
    private val chrome = BrowserChromeState()
    private val extVm = ExtensionsViewModel(FakeExtensionManager(), FakeAmoApiClient(), uiScope)
    private val downloadsVm = DownloadsViewModel(
        storage = FakeDownloadStorage(),
        history = FakeDownloadHistoryStore(),
        scope = uiScope,
        ioDispatcher = Dispatchers.Unconfined
    )

    @After
    fun tearDown() {
        uiScope.cancel()
    }

    /** Two tabs, example.com and then rust-lang.org, which is on screen. Returns their ids. */
    private fun launchWithTwoTabs(): Pair<String, String> {
        composeRule.setContent {
            CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
                RemBrowseTheme {
                    RemBrowseScreen(
                        browserViewModel = browserVm,
                        extensionsViewModel = extVm,
                        downloadsViewModel = downloadsVm,
                        chrome = chrome,
                        versionName = "test",
                        onPickLocalXpi = {},
                        paneViewport = { _, modifier -> Box(modifier) },
                        extensionPopupContent = { Box(it) }
                    )
                }
            }
        }
        val first = browserVm.uiState.value.activeTabId!!
        lateinit var second: String
        composeRule.runOnUiThread {
            browserVm.navigatePane(0, "https://example.com/")
            engine.sessions.getValue(first).simulatePageLoad("https://example.com/", "Example Domain")
            second = browserVm.openNewTab("https://www.rust-lang.org/")
            engine.sessions.getValue(second).simulatePageLoad("https://www.rust-lang.org/", "Rust")
        }
        composeRule.waitForIdle()
        return first to second
    }

    private fun field() = composeRule.onNodeWithTag("omnibox_input")

    private fun type(text: String) {
        field().performClick()
        field().performTextClearance()
        field().performTextInput(text)
        composeRule.waitForIdle()
    }

    @Test
    fun focusAloneOffersNothing() {
        launchWithTwoTabs()
        field().requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("address_suggestions").assertDoesNotExist()
    }

    @Test
    fun typing_offersTheTypedTextAndOtherOpenTabs_andTheFieldKeepsFocus() {
        val (first, second) = launchWithTwoTabs()
        type("example")

        composeRule.onNodeWithTag("address_suggestions").assertExists()
        composeRule.onNodeWithTag("palette_go").assertExists()
        composeRule.onNodeWithTag("palette_tab-$first").assertExists()
        composeRule.onNodeWithTag("palette_tab-$second").assertDoesNotExist()
        field().assertIsFocused()
        field().assertTextEquals("example")
    }

    @Test
    fun arrowsHighlightARow_andEnterRunsIt() {
        val (first, _) = launchWithTwoTabs()
        type("example")

        field().performKeyInput { pressKey(Key.DirectionDown) }
        field().performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.onNodeWithTag("palette_tab-$first").assertIsSelected()
        field().assertIsFocused()

        field().performKeyInput { pressKey(Key.Enter) }
        composeRule.waitForIdle()

        assertEquals(first, browserVm.uiState.value.activeTabId)
        assertFalse(browserVm.uiState.value.isAddressBarFocused)
        composeRule.onNodeWithTag("address_suggestions").assertDoesNotExist()
        assertEquals(2, browserVm.uiState.value.tabs.size)
    }

    @Test
    fun enterWithNothingHighlighted_opensTheTypedTextInThisTab() {
        val (_, second) = launchWithTwoTabs()
        type("example.org")

        field().performKeyInput { pressKey(Key.Enter) }
        composeRule.waitForIdle()

        val active = browserVm.uiState.value.activeTab!!
        assertEquals(second, active.id)
        assertEquals("https://example.org", active.url.trimEnd('/'))
        composeRule.onNodeWithTag("address_suggestions").assertDoesNotExist()
    }

    @Test
    fun clickingARow_runsIt() {
        val (first, _) = launchWithTwoTabs()
        type("example")

        composeRule.onNodeWithTag("palette_tab-$first").performClick()
        composeRule.waitForIdle()

        assertEquals(first, browserVm.uiState.value.activeTabId)
        composeRule.onNodeWithTag("address_suggestions").assertDoesNotExist()
    }

    @Test
    fun escClosesTheSuggestionsFirst_keepingTheText_andTypingBringsThemBack() {
        launchWithTwoTabs()
        type("example")

        field().performKeyInput { pressKey(Key.Escape) }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("address_suggestions").assertDoesNotExist()
        field().assertIsFocused()
        field().assertTextEquals("example")
        assertTrue(browserVm.uiState.value.isAddressBarFocused)

        field().performTextInput(".")
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("address_suggestions").assertExists()
    }

    /** The list is there or not, and the field has the keyboard and [text], which typing goes on from. */
    private fun assertStillTyping(text: String, listed: Boolean) {
        val list = composeRule.onNodeWithTag("address_suggestions")
        if (listed) list.assertExists() else list.assertDoesNotExist()
        field().assertIsFocused()
        assertEquals(text, field().fetchSemanticsNode().config[SemanticsProperties.EditableText].text)
    }

    /**
     * A press on what [tag] names, near its right end (where the toolbar and the rail are bare), with
     * an address half typed. It takes the keyboard from nobody, so the field's focus is no word of it.
     */
    private fun assertListCloses(tag: String, byMouse: Boolean = true) {
        launchWithTwoTabs()
        type("exam")
        assertStillTyping("exam", listed = true)
        composeRule.onNodeWithTag(tag).run {
            if (byMouse) performMouseInput { click(Offset(right - 2f, centerY)) } else performTouchInput { click(Offset(right - 2f, centerY)) }
        }
        composeRule.waitForIdle()
        assertStillTyping("exam", listed = false)

        field().performTextInput("p")
        composeRule.waitForIdle()
        assertStillTyping("examp", listed = true)
    }

    @Test
    fun aClickOnTheToolbar_closesTheSuggestions() = assertListCloses("toolbar")

    @Test
    fun aTapOnTheToolbar_closesTheSuggestions() = assertListCloses("toolbar", byMouse = false)

    @Test
    fun aClickOnAButtonOfTheToolbar_closesTheSuggestions() = assertListCloses("bookmark_button")

    @Test
    fun aClickOnTheRail_closesTheSuggestions() = assertListCloses("tab_rail")

    @Test
    fun aClickInThePane_closesTheSuggestions() = assertListCloses("browser_pane_0")

    @Test
    fun aPressInTheBarItself_leavesTheSuggestions() {
        launchWithTwoTabs()
        type("exam")
        field().performMouseInput { click() }
        composeRule.waitForIdle()
        assertStillTyping("exam", listed = true)
        // Beside the field, at the bar's round end
        composeRule.onNodeWithTag("address_pill").performMouseInput { click(Offset(right - 6f, centerY)) }
        composeRule.waitForIdle()
        assertStillTyping("exam", listed = true)
        // Its own word on a press is about that one only
        composeRule.onNodeWithTag("tab_rail").performMouseInput { click(Offset(right - 2f, centerY)) }
        composeRule.waitForIdle()
        assertStillTyping("exam", listed = false)
    }

    /** What is half typed was for the tab before. The field may keep the keyboard, and then says nothing of it. */
    private fun assertStartsEmpty(open: () -> Unit) {
        launchWithTwoTabs()
        type("exam")
        assertStillTyping("exam", listed = true)
        open()
        composeRule.waitForIdle()
        assertEquals(3, browserVm.uiState.value.tabs.size)
        assertStillTyping("", listed = false)

        field().performTextInput("rust")
        composeRule.waitForIdle()
        assertStillTyping("rust", listed = true)
        assertEquals("rust", browserVm.uiState.value.addressBarInput)
    }

    @Test
    fun aNewTabByMouse_startsWithAnEmptyBar() =
        assertStartsEmpty { composeRule.onNodeWithTag("new_tab_button").performMouseInput { click() } }

    @Test
    fun aNewTabByKey_startsWithAnEmptyBar() =
        assertStartsEmpty { composeRule.runOnUiThread { browserVm.openNewTab() } }

    @Test
    fun aNewPrivateTab_startsWithAnEmptyBar() =
        assertStartsEmpty { composeRule.runOnUiThread { browserVm.openNewTab(isPrivate = true) } }

    @Test
    fun aTabThatAPageOpens_leavesWhatIsBeingTyped() {
        val (_, second) = launchWithTwoTabs()
        type("exam")
        composeRule.runOnUiThread {
            browserVm.openNewTab("https://popup.example/", openedByPage = true, openerTabId = second)
        }
        composeRule.waitForIdle()
        assertStillTyping("exam", listed = true)
    }

    @Test
    fun aTabThatAPageCloses_leavesWhatIsBeingTyped() {
        val (_, second) = launchWithTwoTabs()
        lateinit var popup: String
        composeRule.runOnUiThread {
            popup = browserVm.openNewTab("https://popup.example/", openedByPage = true, openerTabId = second)
        }
        type("exam")
        composeRule.runOnUiThread { engine.sessions.getValue(popup).simulateCloseRequest() }
        composeRule.waitForIdle()
        assertEquals(second, browserVm.uiState.value.activeTabId)
        assertStillTyping("exam", listed = true)
    }

    @Test
    fun aTabAnExtensionBringsToTheFront_leavesWhatIsBeingTyped() {
        val (first, _) = launchWithTwoTabs()
        type("rust")
        composeRule.runOnUiThread { browserVm.leavingTypingAlone { browserVm.selectTab(first) } }
        composeRule.waitForIdle()
        assertStillTyping("rust", listed = true)
    }

    /** Another tab is in front for a moment on the way there, when the panes are changed. */
    @Test
    fun aSplitWithTheSameTabInFront_leavesWhatIsBeingTyped() {
        val (_, second) = launchWithTwoTabs()
        type("exam")
        composeRule.runOnUiThread { browserVm.splitCurrentTab(currentOnLeft = false) }
        composeRule.waitForIdle()
        assertEquals(1, browserVm.uiState.value.paneIndexOf(second))
        assertEquals(second, browserVm.uiState.value.activeTabId)
        assertStillTyping("exam", listed = true)
    }

    /** The first tab, a page, is in front after [goThere], with an address half typed for the second. */
    private fun assertThePageHasTheKeyboard(goThere: (second: String) -> Unit) {
        val (first, second) = launchWithTwoTabs()
        type("rust")
        assertStillTyping("rust", listed = true)
        composeRule.runOnUiThread { goThere(second) }
        composeRule.waitForIdle()
        assertEquals(first, browserVm.uiState.value.activeTabId)
        composeRule.onNodeWithTag("address_suggestions").assertDoesNotExist()
        field().assertIsNotFocused()
        composeRule.onNodeWithTag("browser_pane_0").assertIsFocused()
        assertEquals("https://example.com/", browserVm.uiState.value.addressBarInput)
    }

    @Test
    fun anotherTabByKey_takesTheKeyboardFromTheBar() = assertThePageHasTheKeyboard { browserVm.selectAdjacentTab(-1) }

    @Test
    fun closingTheTab_takesTheKeyboardFromTheBar() = assertThePageHasTheKeyboard { browserVm.closeTab(it) }

    @Test
    fun closingANewTabAtOnce_givesThePageTheKeyboardBack() {
        val (_, second) = launchWithTwoTabs()
        composeRule.runOnUiThread { browserVm.openNewTab() }
        field().performClick()
        composeRule.waitForIdle()
        assertStillTyping("", listed = false)
        composeRule.runOnUiThread { browserVm.closeTab(browserVm.uiState.value.activeTabId!!) }
        composeRule.waitForIdle()
        assertEquals(second, browserVm.uiState.value.activeTabId)
        field().assertIsNotFocused()
        composeRule.onNodeWithTag("browser_pane_0").assertIsFocused()
        assertEquals("https://www.rust-lang.org/", browserVm.uiState.value.addressBarInput)
    }

    /** The next frame and no more: what comes before it and what comes after are a frame apart. */
    private fun frame() {
        composeRule.runOnUiThread { Snapshot.sendApplyNotifications() }
        composeRule.mainClock.advanceTimeByFrame()
        ShadowLooper.idleMainLooper()
    }

    /** Ctrl+Tab held down goes over the start page so fast that the bar still begins anew there. */
    @Test
    fun aPage_takesTheKeyboardFromTheBar_howeverSoonAfterAStartPageItComes() {
        val (first, second) = launchWithTwoTabs()
        lateinit var startPage: String
        composeRule.runOnUiThread { startPage = browserVm.openNewTab() }
        for (framesBetween in 0..3) {
            composeRule.runOnUiThread { browserVm.selectTab(second) }
            type("rust")
            composeRule.mainClock.autoAdvance = false
            composeRule.runOnUiThread { browserVm.selectTab(startPage) }
            repeat(framesBetween) { frame() }
            composeRule.runOnUiThread { browserVm.selectTab(first) }
            composeRule.mainClock.autoAdvance = true
            composeRule.waitForIdle()
            assertFalse("$framesBetween frames after", browserVm.uiState.value.isAddressBarFocused)
            field().assertIsNotFocused()
            composeRule.onNodeWithTag("browser_pane_0").assertIsFocused()
            assertEquals("https://example.com/", browserVm.uiState.value.addressBarInput)
        }
    }

    @Test
    fun theFirstLettersInANewTab_areNotAddedToWhatWasTypedBefore() {
        val (_, second) = launchWithTwoTabs()
        for (framesBetween in 1..3) {
            composeRule.runOnUiThread { browserVm.selectTab(second) }
            type("rust")
            composeRule.mainClock.autoAdvance = false
            composeRule.runOnUiThread { browserVm.openNewTab() }
            repeat(framesBetween) { frame() }
            field().performTextInput("exam")
            composeRule.mainClock.autoAdvance = true
            composeRule.waitForIdle()
            assertEquals("$framesBetween frames after", "exam", browserVm.uiState.value.addressBarInput)
            assertStillTyping("exam", listed = true)
        }
    }

    /** The page there is out of sight, and what was typed went to it all the same. */
    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi-keysexposed-qwerty")
    fun anotherTabUnderTheTabSwitcher_leavesTheKeyboardInTheBar() {
        val (first, second) = launchWithTwoTabs()
        composeRule.runOnUiThread { chrome.showTabSwitcher = true }
        composeRule.waitForIdle()
        field().performMouseInput { click() }
        composeRule.waitForIdle()
        field().assertIsFocused()

        composeRule.runOnUiThread { browserVm.closeTab(second) }
        composeRule.waitForIdle()
        assertEquals(first, browserVm.uiState.value.activeTabId)
        assertTrue(chrome.showTabSwitcher)
        composeRule.onNodeWithTag("browser_pane_0").assertIsNotFocused()
        field().assertIsFocused()
        assertEquals("https://example.com/", browserVm.uiState.value.addressBarInput)
    }

    /**
     * In a narrow window the bar shows the site by itself, with the caret at its end. A field that gets
     * the focus looks for its caret in the text as it was last laid out, and Compose ended the app where
     * that was a shorter one: a page that goes on to another site just as Ctrl+L or a new tab asks for
     * the keyboard, or as the keyboard falls to the bar with the page gone from under it.
     */
    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi-keysexposed-qwerty")
    fun theKeyboardComesToTheBar_justAsItShowsALongerSite() {
        val (first, second) = launchWithTwoTabs()
        lateinit var startPage: String
        composeRule.runOnUiThread { startPage = browserVm.openNewTab() }
        val asked: List<Pair<String, () -> Unit>> = listOf(
            "Ctrl+L" to { chrome.focusAddressBar() },
            "a new tab" to { browserVm.openNewTab() },
            "a start page" to { browserVm.selectTab(startPage) }
        )
        for (framesBetween in 0..3) for ((what, ask) in asked) for (from in listOf("a page", "a start page")) {
            if (framesBetween == 0 && from == what) continue // There and back in one frame is nothing
            composeRule.runOnUiThread {
                engine.sessions.getValue(second).simulatePageLoad("https://a.co/", "Short")
                browserVm.selectTab(if (from == "a page") second else startPage)
                chrome.focusContent()
            }
            composeRule.waitForIdle()
            composeRule.mainClock.autoAdvance = false
            composeRule.runOnUiThread {
                engine.sessions.getValue(second).simulatePageLoad("https://much-longer.example/", "Long")
                browserVm.selectTab(second)
            }
            repeat(framesBetween) { frame() }
            composeRule.runOnUiThread(ask)
            repeat(6) { frame() }
            composeRule.mainClock.autoAdvance = true
            composeRule.waitForIdle()
            assertTrue("From $from, $framesBetween frames before $what", browserVm.uiState.value.isAddressBarFocused)
        }
        composeRule.runOnUiThread { browserVm.selectTab(first) }
        composeRule.waitForIdle()
        field().assertTextEquals("example.com")
    }

    /** And as the field gets wider in the frame before, because a private tab's sign goes: Ctrl+Tab held down. */
    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi-keysexposed-qwerty")
    fun theKeyboardComesToTheBar_justAfterItGotWider() {
        val (_, short) = launchWithTwoTabs()
        lateinit var tabs: List<String>
        composeRule.runOnUiThread {
            fun page(url: String, isPrivate: Boolean = false) = browserVm.openNewTab(url, isPrivate = isPrivate)
                .also { engine.sessions.getValue(it).simulatePageLoad(url, url) }
            engine.sessions.getValue(short).simulatePageLoad("https://b.co/", "Short")
            tabs = listOf(page("https://a.co/", isPrivate = true), short, page("https://much-longer.example/"), browserVm.openNewTab())
        }
        for (first in 1..3) for (second in 0..2) for (third in 0..2) {
            composeRule.runOnUiThread { browserVm.selectTab(tabs[0]); chrome.focusContent() }
            composeRule.waitForIdle()
            composeRule.mainClock.autoAdvance = false
            for ((tab, frames) in tabs.drop(1).zip(listOf(second, third, 6))) {
                if (tab == tabs[1]) repeat(first) { frame() }
                composeRule.runOnUiThread { browserVm.selectTab(tab) }
                repeat(frames) { frame() }
            }
            composeRule.mainClock.autoAdvance = true
            composeRule.waitForIdle()
            assertTrue("$first, $second and $third frames between", browserVm.uiState.value.isAddressBarFocused)
        }
    }

    /** What a press selects it still selects once the bar has begun anew. */
    @Test
    fun aClick_selectsTheWholeAddress_alsoAfterANewTab() {
        val (_, second) = launchWithTwoTabs()
        composeRule.runOnUiThread { browserVm.openNewTab() }
        composeRule.waitForIdle()
        composeRule.runOnUiThread { browserVm.selectTab(second) }
        composeRule.waitForIdle()
        field().performMouseInput { click() }
        composeRule.waitForIdle()
        val address = "https://www.rust-lang.org/"
        field().assertTextEquals(address)
        assertEquals(TextRange(0, address.length), field().fetchSemanticsNode().config[SemanticsProperties.TextSelectionRange])
    }

    /** An address is what comes next there, as in a new tab. */
    @Test
    fun aStartPageGoneTo_leavesTheKeyboardInTheBar_whichStartsEmpty() {
        val (_, second) = launchWithTwoTabs()
        composeRule.runOnUiThread {
            browserVm.openNewTab()
            browserVm.selectTab(second)
        }
        type("exam")
        assertStillTyping("exam", listed = true)
        composeRule.runOnUiThread { browserVm.selectAdjacentTab(1) }
        composeRule.waitForIdle()
        assertTrue(browserVm.uiState.value.activeTab!!.isNewTabPage)
        assertStillTyping("", listed = false)

        field().performTextInput("rust")
        composeRule.waitForIdle()
        assertStillTyping("rust", listed = true)
    }

    /** Otherwise the bar would go on showing over Settings what was typed for the page before. */
    @Test
    fun settingsFromTheMenu_takeTheKeyboardFromTheBar() {
        launchWithTwoTabs()
        type("exam")
        composeRule.onNodeWithTag("more_button").performMouseInput { click() }
        composeRule.onNodeWithText("Settings").performScrollTo().performMouseInput { click() }
        composeRule.waitForIdle()
        assertTrue(browserVm.uiState.value.activeTab!!.isSettingsPage)
        composeRule.onNodeWithTag("address_suggestions").assertDoesNotExist()
        field().assertIsNotFocused()
        assertEquals(browserVm.uiState.value.activeTab!!.url, browserVm.uiState.value.addressBarInput)
    }

    /** What was typed was for the pane before: the bar acts on the one in front. */
    @Test
    fun aClickInTheOtherPaneOfASplit_takesTheKeyboardFromTheBar() {
        launchWithTwoTabs()
        composeRule.runOnUiThread {
            browserVm.openNewTab()
            browserVm.setLayoutMode(LayoutMode.SPLIT_1X2)
            browserVm.focusPane(1)
        }
        composeRule.waitForIdle()
        type("exam")
        assertStillTyping("exam", listed = true)
        // Not at its edge: the divider reaches a little into it
        composeRule.onNodeWithTag("browser_pane_0").performMouseInput { click(Offset(centerX, bottom - 40f)) }
        composeRule.waitForIdle()
        assertEquals(0, browserVm.uiState.value.activePaneIndex)
        composeRule.onNodeWithTag("address_suggestions").assertDoesNotExist()
        field().assertIsNotFocused()
        assertEquals("", browserVm.uiState.value.addressBarInput)
    }

    @Test
    fun emptyingTheField_closesTheSuggestions() {
        launchWithTwoTabs()
        type("example")
        field().performTextClearance()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("address_suggestions").assertDoesNotExist()
        val typed = field().fetchSemanticsNode().config[SemanticsProperties.EditableText].text
        assertEquals("", typed)
    }
}
