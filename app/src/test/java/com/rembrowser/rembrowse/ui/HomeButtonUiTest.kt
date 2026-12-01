package com.rembrowser.rembrowse.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
import com.rembrowser.rembrowse.model.HomePage
import com.rembrowser.rembrowse.model.SettingsSection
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

/** The optional Home button: in the toolbar, in the menu on a phone-width window, and in Settings. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
class HomeButtonUiTest {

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

    private fun launch() {
        composeRule.setContent {
            CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
                RemBrowseTheme {
                    RemBrowseScreen(
                        browserViewModel = browserVm,
                        extensionsViewModel = extVm,
                        downloadsViewModel = downloadsVm,
                        onPickLocalXpi = {},
                        paneViewport = { tab, modifier -> Box(modifier) { Text(tab.displayTitle) } },
                        extensionPopupContent = { Box(it) }
                    )
                }
            }
        }
    }

    /** The first tab on an article; returns its id. */
    private fun onAnArticle(): String {
        val tabId = browserVm.uiState.value.activeTabId!!
        composeRule.runOnUiThread {
            browserVm.navigatePane(0, "https://example.org/article")
            engine.sessions.getValue(tabId).simulatePageLoad("https://example.org/article", "Article", canGoBack = false)
        }
        composeRule.waitForIdle()
        return tabId
    }

    private fun SemanticsNodeInteraction.click(button: MouseButton) {
        performMouseInput {
            moveTo(center)
            press(button)
            release(button)
        }
        composeRule.waitForIdle()
    }

    @Test
    fun toolbar_hasNoHomeButtonUntilSettingsTurnItOn() {
        launch()
        composeRule.onNodeWithTag("home_button").assertDoesNotExist()

        composeRule.runOnUiThread { browserVm.setShowHomeButton(true) }

        composeRule.onNodeWithTag("home_button").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Home").assertIsDisplayed()
        // Right after Reload, before the address
        val reload = composeRule.onNodeWithContentDescription("Reload").getUnclippedBoundsInRoot()
        val home = composeRule.onNodeWithTag("home_button").getUnclippedBoundsInRoot()
        assertTrue(home.left >= reload.right)
        assertTrue("A 48dp touch target", (home.right - home.left).value >= 48f && (home.bottom - home.top).value >= 48f)

        composeRule.runOnUiThread { browserVm.setShowHomeButton(false) }
        composeRule.onNodeWithTag("home_button").assertDoesNotExist()
    }

    @Test
    fun click_goesHomeInTheTab() {
        browserVm.setShowHomeButton(true)
        launch()
        val tabId = onAnArticle()

        composeRule.onNodeWithTag("home_button").performClick()

        val state = browserVm.uiState.value
        assertEquals(1, state.tabs.size)
        assertEquals(tabId, state.activeTabId)
        assertTrue(state.activeTab!!.isNewTabPage)
    }

    @Test
    fun middleClick_opensTheHomePageInANewTab() {
        browserVm.setShowHomeButton(true)
        launch()
        val tabId = onAnArticle()

        composeRule.onNodeWithTag("home_button").click(MouseButton.Tertiary)

        val state = browserVm.uiState.value
        assertEquals(2, state.tabs.size)
        assertTrue(state.tabs.last().isNewTabPage)
        assertEquals("The article stays in front", tabId, state.activeTabId)
        assertFalse(state.activeTab!!.isNewTabPage)
    }

    @Test
    fun ctrlClick_opensTheHomePageInANewTab() {
        browserVm.setShowHomeButton(true)
        launch()
        val tabId = onAnArticle()

        val button = composeRule.onNodeWithTag("home_button")
        button.performKeyInput { keyDown(Key.CtrlLeft) }
        button.click(MouseButton.Primary)
        button.performKeyInput { keyUp(Key.CtrlLeft) }

        val state = browserVm.uiState.value
        assertEquals(2, state.tabs.size)
        assertEquals(tabId, state.activeTabId)
        assertEquals("https://example.org/article", state.activeTab!!.url)
    }

    @Test
    fun settings_chooseACustomAddress_andRefuseOneThatIsNot() {
        launch()
        composeRule.runOnUiThread { browserVm.openSettings(SettingsSection.TABS) }
        composeRule.onNodeWithTag("setting_home_start_page").assertDoesNotExist()

        composeRule.onNodeWithTag("setting_show_home_button").performScrollTo().performClick()
        assertTrue(browserVm.uiState.value.settings.showHomeButton)
        composeRule.onNodeWithTag("home_button").assertIsDisplayed()
        composeRule.onNodeWithTag("setting_home_start_page").performScrollTo().assertIsSelected()
        composeRule.onNodeWithTag("home_page_field").assertDoesNotExist()

        composeRule.onNodeWithTag("setting_home_custom").performScrollTo().performClick()
        assertEquals(HomePage.CUSTOM, browserVm.uiState.value.settings.homePage)
        composeRule.onNodeWithTag("home_page_message", useUnmergedTree = true).performScrollTo()
            .assertTextContains("Until an address is saved, Home opens the start page.")

        // Blank and not an address: refused by the field, nothing saved
        composeRule.onNodeWithTag("home_page_save").performScrollTo().performClick()
        composeRule.onNodeWithTag("home_page_message", useUnmergedTree = true)
            .assertTextContains("Enter a web address, like example.com. The last good one is kept.")
        composeRule.onNodeWithTag("home_page_field").performTextInput("what to cook")
        composeRule.onNodeWithTag("home_page_save").performClick()
        composeRule.onNodeWithTag("home_page_message", useUnmergedTree = true).assertTextContains("The last good one is kept", substring = true)
        composeRule.onNodeWithTag("home_page_field")
            .assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Error))
        assertEquals("", browserVm.uiState.value.settings.customHomePageUrl)

        composeRule.onNodeWithTag("home_page_field").performTextClearance()
        composeRule.onNodeWithTag("home_page_field").performTextInput("example.com")
        composeRule.onNodeWithTag("home_page_save").performClick()
        assertEquals("https://example.com", browserVm.uiState.value.settings.customHomePageUrl)
        composeRule.onNodeWithTag("home_page_message", useUnmergedTree = true).assertTextContains("Saved as https://example.com")
        assertEquals("https://example.com", browserVm.uiState.value.settings.homePageUrl)

        // A bad address later keeps the good one
        composeRule.onNodeWithTag("home_page_field").performTextClearance()
        composeRule.onNodeWithTag("home_page_field").performTextInput("rem://settings")
        composeRule.onNodeWithTag("home_page_save").performClick()
        assertEquals("https://example.com", browserVm.uiState.value.settings.customHomePageUrl)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    fun compactWindow_offersHomeInTheMenu_notTheToolbar() {
        browserVm.setShowHomeButton(true)
        launch()
        val tabId = onAnArticle()

        composeRule.onNodeWithTag("home_button").assertDoesNotExist()
        val toolbar = composeRule.onNodeWithTag("toolbar").getUnclippedBoundsInRoot()
        val root = composeRule.onRoot().getUnclippedBoundsInRoot()
        assertTrue("No sideways overflow", toolbar.right <= root.right)

        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_home").performScrollTo().performClick()

        assertEquals(tabId, browserVm.uiState.value.activeTabId)
        assertTrue(browserVm.uiState.value.activeTab!!.isNewTabPage)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    fun compactWindow_menuHasNoHomeWhileItIsOff() {
        launch()
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_reload").assertIsDisplayed()
        composeRule.onNodeWithTag("menu_home").assertDoesNotExist()
    }
}
