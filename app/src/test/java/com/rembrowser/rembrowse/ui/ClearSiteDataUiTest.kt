package com.rembrowser.rembrowse.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.model.PersistedBrowserState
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
import okhttp3.OkHttp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Clear cookies and site data on screen: More → "Clear cookies and site data for x.com" for the
 * page's site, and Settings → Privacy for every site, which asks first. Both by keyboard too.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
class ClearSiteDataUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine = FakeBrowserEngine()
    private lateinit var browserVm: BrowserViewModel
    private lateinit var inputModes: InputModeManager

    @Before
    fun setUp() {
        OkHttp.initialize(ApplicationProvider.getApplicationContext())
    }

    @After
    fun tearDown() {
        uiScope.cancel()
    }

    private fun launch(url: String = "https://www.x.com/home", besideUrl: String? = null) {
        val tabs = listOfNotNull(
            BrowserTab(id = "page", url = url, title = "Page"),
            besideUrl?.let { BrowserTab(id = "beside", url = it, title = "Beside") }
        )
        browserVm = BrowserViewModel(
            engine,
            FakeBrowserStateRepository(
                PersistedBrowserState(
                    layoutMode = if (besideUrl != null) LayoutMode.SPLIT_1X2 else LayoutMode.SINGLE_1X1,
                    tabs = tabs,
                    paneTabIds = tabs.map { it.id }
                )
            )
        )
        val extVm = ExtensionsViewModel(FakeExtensionManager(), FakeAmoApiClient(), uiScope)
        val downloadsVm = DownloadsViewModel(
            storage = FakeDownloadStorage(),
            history = FakeDownloadHistoryStore(),
            scope = uiScope,
            ioDispatcher = Dispatchers.Unconfined
        )
        composeRule.setContent {
            inputModes = LocalInputModeManager.current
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

    private fun openPrivacySettings() {
        composeRule.runOnUiThread { browserVm.openSettings(SettingsSection.PRIVACY) }
        composeRule.waitForIdle()
    }

    // --- More menu, one site ---

    @Test
    fun moreMenuNamesThePageSiteAndClearsItThenReloads() {
        launch()
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_page_tools").performScrollTo().performClick()

        composeRule.onNodeWithTag("menu_clear_site_data")
            .performScrollTo()
            .assertTextEquals("Clear cookies and site data for x.com")
            .performClick()

        assertEquals(listOf("x.com"), engine.clearedSiteDataDomains)
        assertEquals(1, engine.sessions.getValue("page").reloadCount)
        composeRule.onNodeWithTag("site_data_notice").assertIsDisplayed()
        composeRule.onNodeWithText("Cleared cookies and site data for x.com").assertIsDisplayed()
    }

    @Test
    fun moreMenuOffersNoSiteToClearOnAPageOfRemBrowseItself() {
        launch()
        openPrivacySettings()
        composeRule.onNodeWithTag("more_button").performClick()

        composeRule.onNodeWithTag("menu_page_tools").performScrollTo().performClick()
        composeRule.onNodeWithTag("menu_desktop_site").performScrollTo().assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, "menu_clear_site_data"))
                .fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun moreMenuOffersNoSiteToClearOnAPublicSuffixItself() {
        // Clearing vercel.app would clear every site anyone has under it
        launch(url = "https://vercel.app/")
        composeRule.onNodeWithTag("more_button").performClick()

        composeRule.onNodeWithTag("menu_page_tools").performScrollTo().performClick()
        composeRule.onNodeWithTag("menu_desktop_site").performScrollTo().assertIsDisplayed()
        assertTrue(
            composeRule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, "menu_clear_site_data"))
                .fetchSemanticsNodes().isEmpty()
        )
    }

    @Test
    fun inASplitTheMenuNamesAndClearsTheFocusedPaneSite() {
        launch(besideUrl = "https://foo.github.io/blog/")
        composeRule.runOnUiThread { browserVm.focusPane(1) }
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_page_tools").performScrollTo().performClick()

        composeRule.onNodeWithTag("menu_clear_site_data")
            .performScrollTo()
            .assertTextEquals("Clear cookies and site data for foo.github.io")
            .performClick()

        assertEquals(listOf("foo.github.io"), engine.clearedSiteDataDomains)
        assertEquals(1, engine.sessions.getValue("beside").reloadCount)
        assertEquals(0, engine.sessions.getValue("page").reloadCount)
    }

    @Test
    fun pageToolsKeepTheKeyboardsPlace_goingInAndComingBack() {
        launch()
        composeRule.runOnIdle { inputModes.requestInputMode(InputMode.Keyboard) }
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_page_tools").performScrollTo().requestFocus().performKeyInput { pressKey(Key.Enter) }
        composeRule.onNodeWithTag("menu_page_tools_back").assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        composeRule.onNodeWithTag("menu_page_tools").assertIsFocused()
    }

    @Test
    fun moreMenuItemIsReachedAndPressedByKeyboard() {
        launch()
        composeRule.runOnIdle { inputModes.requestInputMode(InputMode.Keyboard) }
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_page_tools").performScrollTo().performClick()

        composeRule.onNodeWithTag("menu_clear_site_data")
            .performScrollTo()
            .requestFocus()
            .assertIsFocused()
            .performKeyInput { pressKey(Key.Enter) }

        assertEquals(listOf("x.com"), engine.clearedSiteDataDomains)
    }

    // --- Settings, every site ---

    @Test
    fun settingsRowSaysWhatItDoesAndIsAButton() {
        launch()
        openPrivacySettings()

        composeRule.onNodeWithTag("setting_clear_site_data")
            .performScrollTo()
            .assertIsDisplayed()
            .assert(hasClickAction())
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.Role, Role.Button))
        composeRule.onNodeWithText("Clear cookies and site data").assertIsDisplayed()
        composeRule.onNodeWithText("Signs you out of sites. Keeps history, bookmarks, SSH hosts and extensions.")
            .assertIsDisplayed()
    }

    @Test
    fun settingsClearsEverySiteOnlyAfterClearIsPressed() {
        launch()
        openPrivacySettings()

        composeRule.onNodeWithTag("setting_clear_site_data").performScrollTo().performClick()
        composeRule.onNodeWithTag("clear_site_data_dialog").assertIsDisplayed()
        composeRule.onNodeWithText("This signs you out", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("history, bookmarks, saved passwords, SSH hosts and extensions stay", substring = true)
            .assertIsDisplayed()
        // Asking is not clearing
        assertEquals(0, engine.allSiteDataClears)

        composeRule.onNodeWithTag("clear_site_data_cancel").performClick()
        composeRule.waitForIdle()
        assertTrue(
            composeRule.onAllNodes(SemanticsMatcher.expectValue(SemanticsProperties.TestTag, "clear_site_data_dialog"))
                .fetchSemanticsNodes().isEmpty()
        )
        assertEquals(0, engine.allSiteDataClears)

        composeRule.onNodeWithTag("setting_clear_site_data").performScrollTo().performClick()
        composeRule.onNodeWithTag("clear_site_data_confirm").performClick()

        assertEquals(1, engine.allSiteDataClears)
        // Every site, so no one site was named, and the open page was not reloaded
        assertTrue(engine.clearedSiteDataDomains.isEmpty())
        assertEquals(0, engine.sessions.getValue("page").reloadCount)
        composeRule.onNodeWithText("Cleared cookies and site data").assertIsDisplayed()
    }

    @Test
    fun settingsRowOpensTheDialogFromTheKeyboard() {
        launch()
        openPrivacySettings()
        composeRule.runOnIdle { inputModes.requestInputMode(InputMode.Keyboard) }

        composeRule.onNodeWithTag("setting_clear_site_data")
            .performScrollTo()
            .requestFocus()
            .assertIsFocused()
            .performKeyInput { pressKey(Key.Enter) }

        composeRule.onNodeWithTag("clear_site_data_dialog").assertIsDisplayed()
        assertEquals(0, engine.allSiteDataClears)
    }
}
