package com.rembrowser.rembrowse.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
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
