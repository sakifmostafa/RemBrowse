package com.rembrowser.rembrowse.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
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
import okhttp3.OkHttp
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * The More menu with larger text (Settings → Display → Font size): it opens below the toolbar,
 * never over it or over its own button, and every row in it can be reached, scrolling the menu
 * when it is longer than the room below (a phone). Its rows drop Material 3 Expressive's padding
 * above and below the text from 150%, keeping the row's 44dp, so on a laptop's window it still
 * fits whole at 200%.
 */
@RunWith(AndroidJUnit4::class)
// Text measured as on a device, for the rows' heights
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
class LargeFontMenuUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val browserVm = BrowserViewModel(FakeBrowserEngine(), FakeBrowserStateRepository())

    @After
    fun tearDown() {
        uiScope.cancel()
    }

    private fun openMoreMenu() {
        // The list of public suffixes, for the site the menu offers to clear (ClearableSiteTest)
        OkHttp.initialize(ApplicationProvider.getApplicationContext())
        browserVm.openNewTab("https://one.example/")
        val extVm = ExtensionsViewModel(FakeExtensionManager(), FakeAmoApiClient(), uiScope)
        val downloadsVm = DownloadsViewModel(
            storage = FakeDownloadStorage(),
            history = FakeDownloadHistoryStore(),
            scope = uiScope,
            ioDispatcher = Dispatchers.Unconfined
        )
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
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.waitForIdle()
    }

    private fun SemanticsNodeInteraction.top(): Float = fetchSemanticsNode().positionOnScreen.y
    private fun SemanticsNodeInteraction.bottom(): Float = fetchSemanticsNode().let { it.positionOnScreen.y + it.size.height }
    private fun SemanticsNodeInteraction.height(): Float = fetchSemanticsNode().size.height.toFloat()
    private fun px(dp: Float): Float = dp * composeRule.density.density

    /** The More menu's rows, top to bottom, on a window with the rail ([compact] false) or a phone's. */
    private fun rows(compact: Boolean): List<String> =
        (if (compact) listOf("menu_page_actions") else emptyList()) + listOf(
            "menu_new_tab", "menu_new_private_tab", "menu_new_terminal", "menu_reopen_closed_tab", "menu_command_palette",
            "menu_find_in_page", "menu_zoom", "menu_page_tools"
        ) + (if (compact) listOf("split_button") else emptyList()) + listOf(
            "menu_bookmarks", "menu_history", "menu_downloads", "menu_extensions", "menu_settings"
        )

    /**
     * The menu's first row starts below the toolbar and the More button, and each row, the last
     * included, can be scrolled to and is then on screen, below the toolbar.
     */
    private fun assertOpensBelowTheToolbar_everyRowReachable(compact: Boolean) {
        val toolbarBottom = composeRule.onNodeWithTag("toolbar").bottom()
        val moreBottom = composeRule.onNodeWithTag("more_button").bottom()
        val rows = rows(compact)
        val first = composeRule.onNodeWithTag(rows.first())
        assertTrue("The menu (${first.top()}) is below the toolbar ($toolbarBottom)", first.top() >= toolbarBottom)
        assertTrue("The menu (${first.top()}) is below the More button ($moreBottom)", first.top() >= moreBottom)
        rows.forEach { tag ->
            val row = composeRule.onNodeWithTag(tag)
            row.performScrollTo().assertIsDisplayed()
            assertTrue("$tag (${row.top()}) shows below the toolbar ($toolbarBottom)", row.top() >= toolbarBottom)
        }
        // Scrolled back up, the first row is where it was
        first.performScrollTo()
        assertTrue(first.top() >= toolbarBottom)
    }

    @Test
    @Config(fontScale = 2.0f)
    fun fontAt200_onALaptopWindow_theMenuOpensBelowTheToolbar_withRowsAsTallAsAt100() {
        openMoreMenu()
        assertOpensBelowTheToolbar_everyRowReachable(compact = false)
        // Material 3 Expressive's 44dp row, the text taking the room of the padding (with the
        // padding the rows were 62dp at 200%)
        assertEquals(px(44f), composeRule.onNodeWithTag("menu_new_tab").height(), 1f)
    }

    @Test
    @Config(fontScale = 1.5f)
    fun fontAt150_onALaptopWindow_theMenuOpensBelowTheToolbar_andFitsWithoutScrolling() {
        openMoreMenu()
        assertOpensBelowTheToolbar_everyRowReachable(compact = false)
        composeRule.onNodeWithTag("menu_new_tab").performScrollTo()
        assertTrue(composeRule.onNodeWithTag("menu_settings").bottom() <= px(800f))
    }

    @Test
    @Config(qualifiers = "w360dp-h720dp-port-xhdpi", fontScale = 2.0f)
    fun fontAt200_onAPhone_theMenuOpensBelowTheToolbar_andScrolls() {
        openMoreMenu()
        assertOpensBelowTheToolbar_everyRowReachable(compact = true)
    }

    @Test
    @Config(qualifiers = "w360dp-h720dp-port-xhdpi", fontScale = 1.5f)
    fun fontAt150_onAPhone_theMenuOpensBelowTheToolbar() {
        openMoreMenu()
        assertOpensBelowTheToolbar_everyRowReachable(compact = true)
    }

    @Test
    @Config(qualifiers = "w1280dp-h900dp-land-mdpi-keysexposed-qwerty")
    fun withAKeyboard_theMenuIsAsTallAsMenuRoomBelowTestTakesItToBe() {
        openMoreMenu()
        composeRule.onNodeWithTag("menu_keyboard_shortcuts").assertIsDisplayed()
        val rows = composeRule.onNodeWithTag("menu_settings").bottom() - composeRule.onNodeWithTag("menu_new_tab").top()
        assertEquals(px(718f), rows, 1f)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi-keysexposed-qwerty")
    fun aMenuTooLongForTheWindow_endsInTheMiddleOfARow_soThatMoreIsSeenToFollow() = assertEndsInTheMiddleOfARow()

    /** Reopen closed tab has its keys on two lines there, and a taller row for it. */
    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi-keysexposed-qwerty", fontScale = 1.3f)
    fun aMenuTooLongForTheWindow_endsInTheMiddleOfARow_fontAt130() = assertEndsInTheMiddleOfARow()

    private fun assertEndsInTheMiddleOfARow() {
        openMoreMenu()
        // Bounds in the root are what shows of a row; its size is all of it
        val shares = rows(compact = false).plus("menu_keyboard_shortcuts").map { tag ->
            composeRule.onNodeWithTag(tag).fetchSemanticsNode().let { it.boundsInRoot.height / it.size.height }
        }
        val cut = shares.filter { it > 0f && it < 1f }
        assertEquals("$shares", 1, cut.size)
        assertTrue("$shares", cut.single() in 0.3f..0.75f)
    }

    @Test
    fun usualFontSize_theMenuKeepsMaterial3ExpressivesRows() {
        openMoreMenu()
        assertOpensBelowTheToolbar_everyRowReachable(compact = false)
        assertEquals(px(44f), composeRule.onNodeWithTag("menu_new_tab").height(), 1f)
    }

    @Test
    @Config(qualifiers = "w360dp-h720dp-port-xhdpi", fontScale = 2.0f)
    fun fontAt200_onAPhone_pageToolsAreReached_andBackShowsTheMenuAgain() {
        openMoreMenu()
        composeRule.onNodeWithTag("menu_page_tools").performScrollTo().performClick()
        for (tag in listOf("menu_page_tools_back", "menu_reading_list", "menu_print", "menu_screenshot", "menu_desktop_site", "menu_clear_site_data")) {
            composeRule.onNodeWithTag(tag).performScrollTo().assertIsDisplayed()
        }
        composeRule.onNodeWithTag("menu_new_tab").assertDoesNotExist()
        composeRule.onNodeWithTag("menu_page_tools_back").performScrollTo().performClick()
        composeRule.onNodeWithTag("menu_new_tab").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithTag("menu_print").assertDoesNotExist()
    }
}
