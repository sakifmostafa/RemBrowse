package com.rembrowser.rembrowse.ui

import android.graphics.Bitmap
import android.provider.Settings
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.longClick
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
import com.rembrowser.rembrowse.model.BookmarkItem
import com.rembrowser.rembrowse.model.BrowserSettings
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.TabGroup
import com.rembrowser.rembrowse.model.ThemeMode
import com.rembrowser.rembrowse.ui.components.LocalSiteIconsEnabled
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import com.rembrowser.rembrowse.viewmodel.DownloadsViewModel
import com.rembrowser.rembrowse.viewmodel.ExtensionsViewModel
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders tab groups on the rail and in the tab switcher to PNG files for design review, each in
 * both themes, like [TabRailSnapshotTest] (skipped without `-Prembrowse.screenshots=<dir>`).
 *
 * In the scene: Work is open, with the active tab in it; Travel is folded, but for the tab in the
 * other pane; a rose group has no name; Presents holds private tabs; two tabs are in no group.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-xhdpi")
class TabGroupsSnapshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val outputDir: File? = System.getProperty("rembrowse.screenshots")?.let(::File)
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val chrome = BrowserChromeState()
    private lateinit var browserVm: BrowserViewModel

    @Before
    fun setUp() {
        assumeTrue("Pass -Prembrowse.screenshots=<dir> to render snapshots", outputDir != null)
        outputDir!!.mkdirs()
        setAnimatorScale(0f)
    }

    @After
    fun tearDown() {
        setAnimatorScale(1f)
        uiScope.cancel()
    }

    private fun setAnimatorScale(scale: Float) {
        val resolver = InstrumentationRegistry.getInstrumentation().targetContext.contentResolver
        Settings.Global.putFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, scale)
    }

    private fun launch(railExpanded: Boolean = false, split: Boolean = true) {
        fun tab(id: String, title: String, group: String? = null) =
            BrowserTab(id = id, url = "https://$id.example.com/", title = title, groupId = group)
        browserVm = BrowserViewModel(
            FakeBrowserEngine(),
            FakeBrowserStateRepository(
                PersistedBrowserState(
                    layoutMode = if (split) LayoutMode.SPLIT_1X2 else LayoutMode.SINGLE_1X1,
                    tabs = listOf(
                        tab("mail", "Inbox"),
                        tab("github", "GitHub", "work"),
                        tab("docs", "Android Developers: the guide to layouts", "work"),
                        tab("issues", "Issues", "work"),
                        tab("trains", "Trains to Lisbon", "travel"),
                        tab("hotels", "Hotels", "travel"),
                        tab("maps", "Maps", "travel"),
                        tab("shoes", "Shoes", "unnamed"),
                        tab("coats", "Coats", "unnamed"),
                        tab("news", "The Example Times")
                    ),
                    paneTabIds = if (split) listOf("github", "hotels") else listOf("github"),
                    activePaneIndex = 0,
                    bookmarks = listOf("GitHub" to "https://github.example.com/", "Calendar" to "https://calendar.example.com/")
                        .mapIndexed { i, (title, url) -> BookmarkItem(id = "b$i", title = title, url = url, createdAtMillis = 0L) },
                    settings = BrowserSettings(themeMode = ThemeMode.DARK, tabRailExpanded = railExpanded),
                    tabGroups = listOf(
                        TabGroup("work", "Work", "blue"),
                        TabGroup("travel", "Travel to Portugal", "green", isCollapsed = true),
                        TabGroup("unnamed", colorKey = "rose", isCollapsed = true)
                    )
                )
            )
        )
        val present = browserVm.openNewTab("https://presents.example.com/", isPrivate = true)
        browserVm.createTabGroup(present, "Presents", "purple")
        browserVm.selectTab("github")
        val extVm = ExtensionsViewModel(FakeExtensionManager(), FakeAmoApiClient(), uiScope)
        val downloadsVm = DownloadsViewModel(
            storage = FakeDownloadStorage(),
            history = FakeDownloadHistoryStore(emptyList()),
            scope = uiScope,
            ioDispatcher = Dispatchers.Unconfined
        )
        composeRule.setContent {
            val state by browserVm.uiState.collectAsState()
            CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
                RemBrowseTheme(darkTheme = state.settings.themeMode == ThemeMode.DARK, accent = state.settings.accent) {
                    RemBrowseScreen(
                        browserViewModel = browserVm,
                        extensionsViewModel = extVm,
                        downloadsViewModel = downloadsVm,
                        chrome = chrome,
                        versionName = "0.13.17",
                        onPickLocalXpi = {},
                        // Stand-in for web content
                        paneViewport = { tab, modifier ->
                            Box(modifier.background(Color(0xFFF7F5F2)).padding(32.dp)) {
                                Text(text = tab.displayTitle, color = Color(0xFF1B1B1F), fontSize = 28.sp)
                            }
                        },
                        extensionPopupContent = {}
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    /** Captures the display, or the part of it from the top left corner, in the dark theme and in the light one. */
    private fun save(name: String, width: Dp? = null, height: Dp? = null) {
        for (theme in listOf(ThemeMode.DARK, ThemeMode.LIGHT)) {
            browserVm.setThemeMode(theme)
            composeRule.waitForIdle()
            var bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            if (width != null && height != null) {
                val density = InstrumentationRegistry.getInstrumentation().targetContext.resources.displayMetrics.density
                bitmap = Bitmap.createBitmap(
                    bitmap, 0, 0,
                    (width.value * density).toInt().coerceAtMost(bitmap.width),
                    (height.value * density).toInt().coerceAtMost(bitmap.height)
                )
            }
            File(outputDir, "$name-${theme.name.lowercase()}.png").outputStream().use {
                bitmap.compress(Bitmap.CompressFormat.PNG, 100, it)
            }
        }
    }

    @Test
    fun rail() {
        launch()
        save("groups-01-rail")
        save("groups-02-rail-closeup", width = 260.dp, height = 720.dp)
    }

    @Test
    fun railExpanded() {
        launch(railExpanded = true)
        save("groups-03-rail-expanded-closeup", width = 420.dp, height = 720.dp)
    }

    @Test
    fun menusAndDialog() {
        launch(railExpanded = true)
        composeRule.onNodeWithTag("rail_group_work").performMouseInput { click(button = MouseButton.Secondary) }
        save("groups-04-heading-menu", width = 520.dp, height = 720.dp)
        composeRule.onNodeWithTag("group_menu_colour").performClick()
        save("groups-05-colour-dialog")
        composeRule.onNodeWithTag("group_editor_confirm").performClick()
        composeRule.onNodeWithTag("tab_bar_item_news").performMouseInput { click(button = MouseButton.Secondary) }
        save("groups-06-tab-menu", width = 520.dp, height = 800.dp)
        composeRule.onNodeWithTag("tab_menu_to_group").performClick()
        save("groups-07-tab-menu-groups", width = 520.dp, height = 800.dp)
        composeRule.onNodeWithTag("tab_menu_new_group").performClick()
        composeRule.onNodeWithTag("group_name_field").performTextInput("Reading")
        save("groups-08-new-group-dialog")
    }

    /** A tab held over a place in a group, over a collapsed group, and over one between two groups. */
    @Test
    fun dragging() {
        launch(railExpanded = true)
        fun holdOver(name: String, tag: String, down: Float) {
            composeRule.onNodeWithTag("tab_bar_item_news").performMouseInput {
                moveTo(center)
                press()
                moveBy(Offset(20f, -20f))
            }
            val from = composeRule.onNodeWithTag("tab_bar_item_news").fetchSemanticsNode().boundsInRoot
            val to = composeRule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
            composeRule.onNodeWithTag("tab_bar_item_news").performMouseInput {
                moveTo(Offset(80f, to.top - from.top + to.height * down))
            }
            save(name, width = 420.dp, height = 720.dp)
            composeRule.onNodeWithTag("tab_bar_item_news").performMouseInput {
                moveTo(center)
                release()
            }
        }
        holdOver("groups-09-drag-into-group", "tab_bar_item_docs", 0.9f)
        holdOver("groups-10-drag-to-collapsed-group", "rail_group_unnamed", 0.5f)
        holdOver("groups-11-drag-between", "rail_group_work", 0.1f)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun phoneSwitcher() {
        launch(split = false)
        composeRule.runOnUiThread { chrome.showTabSwitcher = true }
        save("groups-12-phone-switcher")
        composeRule.onNodeWithTag("switcher_group_work").performClick()
        save("groups-13-phone-switcher-folded")
        composeRule.onNodeWithTag("switcher_group_menu_work").performClick()
        save("groups-14-phone-heading-menu")
        composeRule.onNodeWithTag("group_menu_rename").performClick()
        save("groups-17-phone-rename-dialog")
        composeRule.onNodeWithTag("group_editor_confirm").performClick()
        composeRule.onNodeWithTag("switcher_tab_mail").performTouchInput { longClick() }
        composeRule.onNodeWithTag("tab_menu_to_group").performClick()
        save("groups-18-phone-card-groups")
        composeRule.onNodeWithTag("tab_menu_new_group").performClick()
        save("groups-19-phone-new-group-dialog")
    }

    /** A phone held sideways, where the dialog is as tall as the window lets it be. */
    @Test
    @Config(qualifiers = "w740dp-h360dp-land-xhdpi")
    fun phoneHeldSideways() {
        launch(split = false)
        composeRule.onNodeWithTag("tab_bar_item_mail").performTouchInput { longClick() }
        composeRule.onNodeWithTag("tab_menu_to_group").performClick()
        composeRule.onNodeWithTag("tab_menu_new_group").performClick()
        save("groups-20-sideways-new-group-dialog")
    }

    @Test
    fun wideSwitcher() {
        launch()
        composeRule.runOnUiThread { chrome.showTabSwitcher = true }
        save("groups-15-wide-switcher")
        composeRule.onNodeWithTag("switcher_search").performTextInput("s")
        save("groups-16-wide-switcher-search")
    }
}
