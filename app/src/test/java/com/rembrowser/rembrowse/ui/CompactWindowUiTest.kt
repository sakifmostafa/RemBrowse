package com.rembrowser.rembrowse.ui

import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.layout.onSizeChanged
import android.view.WindowInsetsAnimation
import android.view.WindowInsets
import android.view.View
import android.graphics.Insets
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import com.rembrowser.rembrowse.model.SettingsSection
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
import com.rembrowser.rembrowse.model.InstalledExtension
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.model.DropZone
import com.rembrowser.rembrowse.model.SharedContent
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
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The same screen on a phone-sized window: no tab rail, a tab counter instead. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h640dp-port-xhdpi")
class CompactWindowUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val browserVm = BrowserViewModel(FakeBrowserEngine(), FakeBrowserStateRepository())
    private val extensionManager = FakeExtensionManager()
    private val extVm = ExtensionsViewModel(extensionManager, FakeAmoApiClient(), uiScope)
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

    private val shared = mutableListOf<SharedContent>()

    /** Every height the page was laid out at. */
    private val pageHeights = mutableListOf<Int>()
    private lateinit var composeView: View

    private fun launch() {
        composeRule.setContent {
            composeView = LocalView.current
            CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
                RemBrowseTheme {
                    RemBrowseScreen(
                        browserViewModel = browserVm,
                        extensionsViewModel = extVm,
                        downloadsViewModel = downloadsVm,
                        onPickLocalXpi = {},
                        onShare = { shared += it },
                        paneViewport = { tab, modifier ->
                            Box(modifier.onSizeChanged { pageHeights += it.height }) { Text(tab.displayTitle) }
                        },
                        extensionPopupContent = { Box(it) }
                    )
                }
            }
        }
    }

    @Test
    fun compactWindow_replacesTheRailWithATabCounterThatOpensTheSwitcher() {
        browserVm.openNewTab("https://one.example/")
        launch()

        composeRule.onNodeWithTag("tab_rail").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("2 open tabs. Show tabs").assertIsDisplayed()

        composeRule.onNodeWithTag("tab_switcher_button").performClick()
        composeRule.onNodeWithTag("tab_switcher").assertIsDisplayed()

        composeRule.onNodeWithTag("switcher_new_tab").performClick()
        composeRule.onNodeWithTag("tab_switcher").assertDoesNotExist()
        assertEquals(3, browserVm.uiState.value.tabs.size)
    }

    @Test
    fun aStart_givesAPageTheKeyboard() {
        browserVm.openNewTab("https://one.example/")
        launch()

        composeRule.onNodeWithTag("browser_pane_0").assertIsFocused()
    }

    @Test
    fun aStartInSettings_givesItTheKeyboard() {
        browserVm.openSettings()
        launch()

        composeRule.onNodeWithTag("browser_pane_0").assertIsFocused()
    }

    /** The first control of a phone's window is the address bar, the right one without a page. */
    @Test
    fun aStartWithoutAPage_leavesTheKeyboardToTheAddressBar() {
        launch()

        composeRule.onNodeWithTag("browser_pane_0").assertIsNotFocused()
    }

    /** The page and its tab are closed with a key: Android's choice is left alone, as at a start. */
    @Test
    fun theStartPageAfterAPage_leavesTheKeyboardToTheAddressBar() {
        browserVm.openNewTab("https://one.example/")
        launch()
        composeRule.onNodeWithTag("browser_pane_0").assertIsFocused()

        composeRule.runOnIdle { browserVm.closeTab(browserVm.uiState.value.activeTabId!!) }

        assertTrue(browserVm.uiState.value.activeTab!!.isNewTabPage)
        composeRule.onNodeWithTag("omnibox_input").assertIsFocused()
    }

    /** They fill the pane as a page does, and Page Down scrolls them. */
    @Test
    fun settingsAfterAPage_haveTheKeyboard() {
        browserVm.openSettings()
        val settings = browserVm.uiState.value.activeTabId!!
        browserVm.openNewTab("https://one.example/")
        launch()

        composeRule.runOnIdle { browserVm.selectTab(settings) }

        composeRule.onNodeWithTag("browser_pane_0").assertIsFocused()
    }

    @Test
    fun compactWindow_keepsExtensionButtonsInTheMoreMenu() {
        extensionManager.installedExtensions.value = listOf(
            InstalledExtension(
                id = "vpn@example",
                name = "Proton VPN",
                version = "1.0",
                description = "",
                enabled = true,
                hasBrowserAction = true
            )
        )
        launch()

        composeRule.onNodeWithTag("rail_extensions").assertDoesNotExist()
        composeRule.onNodeWithTag("more_button").performClick()
        // The menu is taller than a phone window: the extension's row is scrolled to first
        composeRule.onNodeWithTag("menu_extension_vpn@example").performScrollTo().performClick()

        assertEquals(listOf("vpn@example"), extensionManager.triggeredActionIds)
        composeRule.onNodeWithTag("extension_popup_page").assertIsDisplayed()
    }

    // Native graphics for real text widths: with the legacy renderer text measures as almost
    // nothing, every chip would fit on screen and this could not fail.
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun compactWindow_settingsScrollTheOpenSectionIntoView() {
        launch()

        // Extensions is the fourth chip: on a 360dp window it starts off screen. The menu is
        // taller than the window too, so its row is scrolled to first.
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_extensions").performScrollTo().performClick()

        composeRule.onNodeWithTag("settings_section_extensions").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("extensions_panel").assertIsDisplayed()

        // Every other section stays reachable by scrolling the row
        composeRule.onNodeWithTag("settings_section_about").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_section_about").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("settings_section_appearance").performScrollTo().performClick()
        composeRule.onNodeWithTag("setting_dark_theme").assertIsDisplayed()

        // Downloads sits in the middle of the row: its chip is brought into view as well
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_downloads").performScrollTo().performClick()
        composeRule.onNodeWithTag("settings_section_downloads").assertIsDisplayed().assertIsSelected()
        composeRule.onNodeWithTag("downloads_panel").assertIsDisplayed()
    }

    /** As RemBrowse comes back to the tab that was in front: nothing has its place yet. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun compactWindow_aStartWithSettingsInFront_hasTheOpenSectionInView() {
        browserVm.openSettings(SettingsSection.ABOUT)
        launch()

        composeRule.onNodeWithTag("settings_section_about").assertIsDisplayed().assertIsSelected()
    }

    @Test
    fun compactWindow_keepsSplitViewReachableFromTheMenu() {
        launch()
        composeRule.onNodeWithTag("split_button").assertDoesNotExist()

        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("split_button").performClick()
        composeRule.onNodeWithTag("layout_2x1").performClick()

        assertEquals(LayoutMode.SPLIT_2X1, browserVm.uiState.value.layoutMode)
        composeRule.onNodeWithTag("browser_pane_0").assertIsDisplayed()
        composeRule.onNodeWithTag("browser_pane_1").assertIsDisplayed()
    }

    @Test
    fun compactWindow_showsALayoutBuiltOnALargerWindow() {
        // One full-height pane beside two stacked ones, as left behind by a laptop-sized window
        val first = browserVm.uiState.value.activeTabId!!
        val second = browserVm.openNewTab("https://two.example/")
        val third = browserVm.openNewTab("https://three.example/")
        browserVm.selectTab(first)
        browserVm.setLayoutMode(LayoutMode.SPLIT_1X2)
        browserVm.assignTabToPane(1, second)
        browserVm.dropTabOnPane(third, targetPaneIndex = 1, zone = DropZone.BOTTOM)
        launch()

        for (pane in 0..2) composeRule.onNodeWithTag("browser_pane_$pane").assertIsDisplayed()
        composeRule.onNodeWithTag("tab_rail").assertDoesNotExist()

        // The menu still closes a pane, and the split as a whole
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("split_button").performClick()
        composeRule.onNodeWithTag("split_close_pane").performClick()
        assertEquals(listOf(first, second), browserVm.uiState.value.paneTabIds)
        composeRule.onNodeWithTag("browser_pane_2").assertDoesNotExist()
    }

    @Test
    fun compactWindow_hasWhatItsToolbarHasNoRoomForAtTheTopOfTheMenu() {
        browserVm.openNewTab("https://one.example/")
        launch()
        fun open() = composeRule.onNodeWithTag("more_button").performClick()

        open()
        val menu = composeRule.onNodeWithTag("menu_page_actions").getUnclippedBoundsInRoot()
        for (tag in listOf("bookmark_button", "menu_share", "menu_reload")) {
            val button = composeRule.onNodeWithTag(tag).assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$tag is a full touch target: $button", button.width >= 48.dp && button.height >= 48.dp)
            assertTrue("$tag is in the one row", button.top >= menu.top && button.bottom <= menu.bottom)
        }
        composeRule.onNodeWithTag("menu_share").performClick()
        composeRule.onNodeWithTag("menu_page_actions").assertDoesNotExist()
        assertEquals(listOf("https://one.example/"), shared.map { it.text })

        open()
        composeRule.onNodeWithTag("bookmark_button").performClick()
        assertEquals(listOf("https://one.example/"), browserVm.uiState.value.bookmarks.map { it.url })
        open()
        composeRule.onNodeWithContentDescription("Remove bookmark").assertIsDisplayed()
    }

    @Test
    fun compactWindow_sharesATrackedPageClean_andOffersACleanCopy() {
        browserVm.openNewTab("https://one.example/?utm_source=mail&id=2")
        launch()
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_page_tools").performScrollTo().performClick()
        composeRule.onNodeWithTag("menu_copy_clean_link").assertExists()
        composeRule.onNodeWithTag("menu_page_tools_back").performClick()
        composeRule.onNodeWithTag("menu_share").performClick()
        browserVm.setCleanSharedLinks(false)
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_share").performClick()
        assertEquals(
            listOf("https://one.example/?id=2", "https://one.example/?utm_source=mail&id=2"),
            shared.map { it.text }
        )
    }

    @Test
    fun compactWindow_privacyHasTheLinkAndSecureConnectionSwitches() {
        browserVm.openSettings(SettingsSection.PRIVACY)
        launch()
        composeRule.onNodeWithTag("setting_clean_shared_links").performScrollTo().assertIsOn().performClick()
        composeRule.onNodeWithTag("setting_https_only").performScrollTo().assertIsOff().performClick()
        composeRule.waitForIdle()
        val settings = browserVm.uiState.value.settings
        assertEquals(false, settings.cleanSharedLinks)
        assertEquals(true, settings.httpsOnly)
    }

    @Test
    fun compactWindow_offersNoPageActionsOnTheStartPage() {
        launch()
        composeRule.onNodeWithTag("more_button").performClick()
        for (label in listOf("Bookmark this page", "Share page", "Reload")) {
            composeRule.onNodeWithContentDescription(label).assertIsNotEnabled()
        }
    }

    @Test
    fun compactWindow_showsThePagesSiteInTheAddressBar_andTheWholeAddressOnceTapped() {
        browserVm.openNewTab("https://www.archdaily.com/projects/house?page=2")
        launch()
        val bar = composeRule.onNodeWithTag("omnibox_input")
        bar.assert(hasText("www.archdaily.com"))
        bar.performClick()
        composeRule.waitForIdle()
        bar.assert(hasText("https://www.archdaily.com/projects/house?page=2"))
        val field = bar.fetchSemanticsNode().config
        assertEquals("All of it selected, to be replaced", 47, field[SemanticsProperties.TextSelectionRange].length)
    }

    @Test
    fun compactWindow_anAddressThatIsNoSites_showsItsStart() {
        browserVm.openNewTab("data:text/html,sign-in-here-with-your-account-and-password-https://accounts.google.com")
        launch()
        val field = composeRule.onNodeWithTag("omnibox_input").fetchSemanticsNode().config
        assertEquals("The page chooses the end", TextRange.Zero, field[SemanticsProperties.TextSelectionRange])
    }

    @Test
    fun compactWindow_aSiteTooLongForTheBar_showsItsEnd() {
        browserVm.openNewTab("https://accounts.google.com.sign-in.session.check.example/login")
        launch()
        val field = composeRule.onNodeWithTag("omnibox_input").fetchSemanticsNode().config
        val end = "accounts.google.com.sign-in.session.check.example".length
        assertEquals("The bar scrolls to its caret", TextRange(end), field[SemanticsProperties.TextSelectionRange])
    }

    /** A web page hears of each new size, and lays itself out again. */
    @Test
    fun theOnScreenKeyboard_resizesThePageOnce_howeverLongItSlides() {
        browserVm.openNewTab("https://one.example/")
        launch()
        composeRule.waitForIdle()
        val whole = pageHeights.last()

        slideKeyboard(from = 0, to = 300)
        assertEquals("Coming up", listOf(whole, whole - 300), pageHeights)
        slideKeyboard(from = 300, to = 0)
        assertEquals("Going", listOf(whole, whole - 300, whole), pageHeights)
    }

    /** As Android does: the insets of the end come first, then the slide towards them. */
    private fun slideKeyboard(from: Int, to: Int) {
        fun insets(height: Int) = WindowInsets.Builder()
            .setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, height))
            .setVisible(WindowInsets.Type.ime(), height > 0)
            .build()
        val slide = WindowInsetsAnimation(WindowInsets.Type.ime(), null, 300)
        val steps = listOf<() -> Unit>(
            { composeView.dispatchWindowInsetsAnimationPrepare(slide) },
            { composeView.dispatchApplyWindowInsets(insets(to)) },
            {
                val bounds = WindowInsetsAnimation.Bounds(Insets.NONE, Insets.of(0, 0, 0, 300))
                composeView.dispatchWindowInsetsAnimationStart(slide, bounds)
            }
        ) + (1..5).map { step ->
            { composeView.dispatchWindowInsetsAnimationProgress(insets(from + (to - from) * step / 5), listOf(slide)); Unit }
        } + { composeView.dispatchWindowInsetsAnimationEnd(slide) }
        for (step in steps) {
            composeRule.runOnUiThread(step)
            composeRule.waitForIdle()
        }
    }
}
