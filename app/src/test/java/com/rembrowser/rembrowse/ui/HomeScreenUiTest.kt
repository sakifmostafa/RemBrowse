package com.rembrowser.rembrowse.ui

import android.app.Application
import android.content.pm.ShortcutManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.text.TextRange
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import com.rembrowser.rembrowse.HomeScreenShortcuts
import com.rembrowser.rembrowse.HomeScreenShortcutsTest.Launcher
import com.rembrowser.rembrowse.engine.EngineFetch
import com.rembrowser.rembrowse.engine.iconImageLoader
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
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.WebResponse
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config

/** Putting the page in front on the Home screen, on a phone-sized window. Its site has no icon here, so it gets its letter. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h720dp-port-xhdpi", shadows = [Launcher::class])
class HomeScreenUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine = FakeBrowserEngine()
    private val browserVm = BrowserViewModel(engine, FakeBrowserStateRepository())
    private val chrome = BrowserChromeState()
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val manager = app.getSystemService(ShortcutManager::class.java)

    @OptIn(DelicateCoilApi::class)
    @Before
    fun setUp() {
        val noIcons = EngineFetch { request, _ -> WebResponse.Builder(request.uri).statusCode(404).build() }
        SingletonImageLoader.setUnsafe(iconImageLoader(app, noIcons))
    }

    @OptIn(DelicateCoilApi::class)
    @After
    fun tearDown() {
        uiScope.cancel()
        Launcher.reset()
        SingletonImageLoader.reset()
    }

    private fun launch() {
        val extVm = ExtensionsViewModel(FakeExtensionManager(), FakeAmoApiClient(), uiScope)
        val downloadsVm = DownloadsViewModel(FakeDownloadStorage(), FakeDownloadHistoryStore(), uiScope, Dispatchers.Unconfined)
        composeRule.setContent {
            CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
                RemBrowseTheme {
                    RemBrowseScreen(
                        browserViewModel = browserVm,
                        extensionsViewModel = extVm,
                        downloadsViewModel = downloadsVm,
                        homeScreen = HomeScreenShortcuts(app) { emptyMap() },
                        chrome = chrome,
                        versionName = "test",
                        onPickLocalXpi = {},
                        paneViewport = { _, modifier -> Box(modifier) },
                        extensionPopupContent = { Box(it) }
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun showPage(url: String = "https://example.com/tides?utm_source=mail", title: String = "Why the tides come twice a day") {
        browserVm.navigatePane(0, url)
        engine.sessions.getValue(browserVm.uiState.value.activeTabId!!).simulatePageLoad(url, title)
    }

    private fun openPageTools() {
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_page_tools").performScrollTo().performClick()
    }

    private fun openDialog() {
        openPageTools()
        composeRule.onNodeWithTag("menu_home_screen").performScrollTo().performClick()
    }

    /** The dialog closes once the page's picture is there, which is loaded on threads of its own. */
    private fun waitUntilDone() = composeRule.waitUntil(5_000) {
        // Runs the main thread's queue too, where the picture arrives; waitUntil alone doesn't
        composeRule.waitForIdle()
        chrome.pageForHomeScreen == null
    }

    @Test
    fun thePage_isAddedUnderTheNameGiven() {
        showPage()
        launch()
        openDialog()
        composeRule.onNodeWithTag("home_screen_name").assertTextContains("Why the tides come twice a day")
            .assertTextContains("example.com")
            // The name is mostly right: the on-screen keyboard stays away until it is wanted
            .assertIsNotFocused()
            // A long one shows its start
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.TextSelectionRange, TextRange.Zero))
        composeRule.onNodeWithTag("home_screen_name").performTextReplacement("  Tides ")
        composeRule.onNodeWithTag("home_screen_confirm").assertIsDisplayed().performClick()
        waitUntilDone()

        val shortcut = manager.pinnedShortcuts.single()
        assertEquals("Tides", shortcut.shortLabel)
        assertEquals("https://example.com/tides", shortcut.intent?.dataString)
        composeRule.onNodeWithTag("home_screen_dialog").assertDoesNotExist()
        // Android says the rest itself
        composeRule.onNodeWithTag("home_screen_notice").assertDoesNotExist()
    }

    @Test
    fun aPageThatIsThereAlready_isRenamed() {
        showPage()
        launch()
        openDialog()
        composeRule.onNodeWithTag("home_screen_name").performTextReplacement("Tides")
        composeRule.onNodeWithTag("home_screen_confirm").performClick()
        waitUntilDone()

        openDialog()
        composeRule.onNodeWithTag("home_screen_name").assertTextContains("Tides")
        composeRule.onNodeWithText("This page is on your Home screen already. You can give it another name.").assertIsDisplayed()
        composeRule.onNodeWithTag("home_screen_name").performTextReplacement("High water")
        composeRule.onNodeWithText("Rename").performClick()
        waitUntilDone()
        assertEquals("High water", manager.pinnedShortcuts.single().shortLabel)
        assertEquals(1, Launcher.asked.size)
        composeRule.onNodeWithText("Renamed on your Home screen").assertIsDisplayed()
    }

    @Test
    fun withoutAName_itCannotBeAdded() {
        showPage()
        launch()
        openDialog()
        composeRule.onNodeWithTag("home_screen_name").performTextClearance()
        composeRule.onNodeWithTag("home_screen_confirm").assertIsNotEnabled()
        composeRule.onNodeWithTag("home_screen_name").performTextInput("   ")
        composeRule.onNodeWithTag("home_screen_confirm").assertIsNotEnabled()
        composeRule.onNodeWithContentDescription("Close").performClick()
        composeRule.onNodeWithTag("home_screen_dialog").assertDoesNotExist()
        assertTrue(Launcher.asked.isEmpty())
    }

    @Test
    fun aPageFromOutside_takesThePlaceOfTheDialog() {
        showPage()
        launch()
        openDialog()
        composeRule.onNodeWithTag("home_screen_dialog").assertIsDisplayed()
        composeRule.runOnIdle {
            browserVm.openNewTab("https://tides.example/")
            chrome.makeWayForPage()
        }
        composeRule.onNodeWithTag("home_screen_dialog").assertDoesNotExist()
        assertTrue(Launcher.asked.isEmpty())
    }

    @Test
    fun whenAndroidRefuses_itSaysSo() {
        Launcher.answer = { false }
        showPage()
        launch()
        openDialog()
        composeRule.onNodeWithTag("home_screen_confirm").performClick()
        waitUntilDone()
        composeRule.onNodeWithText("Couldn't add this page to your Home screen").assertIsDisplayed()
    }

    private fun assertNotOffered() {
        openPageTools()
        composeRule.onNodeWithTag("menu_print").assertExists()
        composeRule.onNodeWithTag("menu_home_screen").assertDoesNotExist()
    }

    @Test
    fun aPrivatePage_isNotOffered() {
        browserVm.openNewTab("https://example.com/", isPrivate = true)
        launch()
        assertNotOffered()
    }

    @Test
    fun theStartPage_isNotOffered() {
        launch()
        assertNotOffered()
    }

    @Test
    fun withALauncherThatTakesNone_nothingIsOffered() {
        shadowOf(manager).setIsRequestPinShortcutSupported(false)
        showPage()
        launch()
        assertNotOffered()
    }

    @OptIn(ExperimentalTestApi::class)
    @Test
    @Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi-keysexposed-qwerty", shadows = [Launcher::class])
    fun onALaptop_thePaletteHasIt_andTheNameIsTypedOver() {
        showPage()
        launch()
        composeRule.runOnUiThread { chrome.showCommandPalette = true }
        composeRule.onNodeWithTag("command_palette_input").performTextInput("home screen")
        composeRule.onNodeWithTag("palette_home_screen").performClick()
        composeRule.onNodeWithTag("home_screen_name").assertIsFocused().performTextInput("Tides")
        composeRule.onNodeWithTag("home_screen_name").performKeyInput { pressKey(Key.Enter) }
        assertTrue("The page doesn't get the release of this Enter", chrome.swallowNextEnterUp)
        waitUntilDone()
        assertEquals("Tides", manager.pinnedShortcuts.single().shortLabel)
    }
}
