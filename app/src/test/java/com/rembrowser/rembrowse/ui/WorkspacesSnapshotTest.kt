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
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToIndex
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTouchInput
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
import com.rembrowser.rembrowse.model.PaneNode
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.TabGroup
import com.rembrowser.rembrowse.model.TabMedia
import com.rembrowser.rembrowse.model.ThemeMode
import com.rembrowser.rembrowse.model.Workspace
import com.rembrowser.rembrowse.model.WorkspacePanes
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
 * Renders the workspaces' button, menus and dialogs to PNG files for design review, each in both
 * themes, like [TabRailSnapshotTest] (skipped without `-Prembrowse.screenshots=<dir>`).
 *
 * In the scene: Work is in front, with a group; a radio plays in Home, which has a private tab too;
 * the third one has a long name.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-xhdpi")
class WorkspacesSnapshotTest {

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

    private fun launch(railExpanded: Boolean = false) {
        fun tab(id: String, title: String, workspace: String, group: String? = null) =
            BrowserTab(id = id, url = "https://$id.example.com/", title = title, groupId = group, workspaceId = workspace)
        val engine = FakeBrowserEngine()
        browserVm = BrowserViewModel(
            engine,
            FakeBrowserStateRepository(
                PersistedBrowserState(
                    tabs = listOf(
                        tab("mail", "Inbox", "work"),
                        tab("github", "GitHub", "work", "code"),
                        tab("docs", "Android Developers: the guide to layouts", "work", "code"),
                        tab("calendar", "Calendar", "work"),
                        tab("radio", "Radio Example", "home"),
                        tab("shoes", "Shoes", "home"),
                        tab("recipes", "Recipes for the garden", "home"),
                        tab("novel", "A long novel", "long")
                    ),
                    paneTabIds = listOf("github"),
                    layout = PaneNode.Leaf("github"),
                    bookmarks = listOf("GitHub" to "https://github.example.com/", "Calendar" to "https://calendar.example.com/")
                        .mapIndexed { i, (title, url) -> BookmarkItem(id = "b$i", title = title, url = url, createdAtMillis = 0L) },
                    settings = BrowserSettings(themeMode = ThemeMode.DARK, tabRailExpanded = railExpanded),
                    tabGroups = listOf(TabGroup("code", "Code", "blue")),
                    workspaces = listOf(
                        Workspace("work", "Work", "work"),
                        Workspace("home", "Home", "home"),
                        Workspace("long", "Everything there is to read this winter", "book")
                    ),
                    workspaceId = "work",
                    otherPanes = mapOf("home" to WorkspacePanes(PaneNode.Leaf("radio")), "long" to WorkspacePanes(PaneNode.Leaf("novel")))
                )
            )
        )
        browserVm.goToWorkspace("home")
        engine.sessions.getValue("radio").simulateMedia(TabMedia(playing = true))
        browserVm.openNewTab("https://presents.example.com/", isPrivate = true)
        browserVm.goToWorkspace("work")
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

    private fun click(tag: String) {
        composeRule.onNodeWithTag(tag).performClick()
        composeRule.waitForIdle()
    }

    private fun rightClick(tag: String) {
        composeRule.onNodeWithTag(tag).performMouseInput { click(button = MouseButton.Secondary) }
        composeRule.waitForIdle()
    }

    @Test
    fun rail() {
        launch()
        save("workspaces-01-rail")
        click("workspace_button")
        save("workspaces-02-menu", width = 520.dp, height = 720.dp)
        click("workspace_menu_home")
        save("workspaces-03-another-in-front", width = 520.dp, height = 720.dp)
    }

    @Test
    fun railExpanded() {
        launch(railExpanded = true)
        save("workspaces-04-rail-expanded", width = 520.dp, height = 720.dp)
        click("workspace_button")
        save("workspaces-05-menu-expanded", width = 520.dp, height = 720.dp)
        click("workspace_menu_long")
        save("workspaces-06-long-name", width = 520.dp, height = 720.dp)
    }

    @Test
    fun menusAndDialogs() {
        launch(railExpanded = true)
        rightClick("tab_bar_item_mail")
        save("workspaces-07-tab-menu", width = 560.dp, height = 800.dp)
        click("menu_to_workspace")
        save("workspaces-08-tab-menu-workspaces", width = 560.dp, height = 800.dp)
        click("menu_new_workspace")
        composeRule.onNodeWithTag("workspace_name_field").performTextInput("Travel")
        click("workspace_icon_travel")
        save("workspaces-09-new-dialog")
        composeRule.onNodeWithText("Cancel").performClick()
        rightClick("rail_group_code")
        save("workspaces-10-group-menu", width = 560.dp, height = 800.dp)
        click("group_menu_rename")
        composeRule.onNodeWithText("Cancel").performClick()
        click("workspace_button")
        click("workspace_menu_delete")
        save("workspaces-11-delete-dialog")
    }

    @Test
    fun emptyPart() {
        launch()
        composeRule.onNode(isRoot() and hasAnyDescendant(hasTestTag("browser_pane_0"))).performMouseInput {
            click(Offset(28.dp.toPx(), 640.dp.toPx()), MouseButton.Secondary)
        }
        composeRule.waitForIdle()
        save("workspaces-12-empty-part-menu", width = 520.dp, height = 800.dp)
    }

    @Test
    fun palette() {
        launch()
        composeRule.runOnUiThread { chrome.showCommandPalette = true }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("command_palette_input").performTextInput("example")
        composeRule.waitForIdle()
        save("workspaces-13-palette")
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun phoneSwitcher() {
        launch()
        composeRule.runOnUiThread { chrome.showTabSwitcher = true }
        composeRule.waitForIdle()
        save("workspaces-14-phone-switcher")
        click("switcher_workspace_button")
        save("workspaces-15-phone-menu")
        click("workspace_menu_new")
        save("workspaces-16-phone-new-dialog")
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.onNodeWithTag("switcher_tab_mail").performTouchInput { longClick() }
        click("menu_to_workspace")
        save("workspaces-17-phone-card-workspaces")
        click("menu_workspaces_back")
        click("menu_to_workspace")
        click("menu_workspace_home")
        composeRule.onNodeWithTag("switcher_search").performTextInput("re")
        composeRule.waitForIdle()
        save("workspaces-18-phone-search")
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun phoneSwitcher_withALongName() {
        launch()
        browserVm.goToWorkspace("long")
        composeRule.runOnUiThread { chrome.showTabSwitcher = true }
        composeRule.waitForIdle()
        save("workspaces-19-phone-long-name")
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi", fontScale = 2f)
    fun phoneSwitcher_withLargeText() {
        launch()
        composeRule.runOnUiThread { chrome.showTabSwitcher = true }
        composeRule.waitForIdle()
        save("workspaces-20-phone-large-text")
        click("switcher_workspace_button")
        save("workspaces-21-phone-large-text-menu")
        click("workspace_menu_new")
        save("workspaces-25-phone-large-text-new-dialog")
    }

    /** A phone held sideways, where the buttons scroll with the tabs. */
    @Test
    @Config(qualifiers = "w740dp-h360dp-land-xhdpi")
    fun phoneHeldSideways() {
        launch()
        save("workspaces-22-sideways")
        // It scrolled away for the tab in front
        composeRule.onNodeWithTag("tab_rail_list").performScrollToIndex(0)
        click("workspace_button")
        save("workspaces-23-sideways-menu")
        click("workspace_menu_new")
        save("workspaces-24-sideways-new-dialog")
    }

    /** The least room there is on a phone: a narrow one, or its display size set to large. */
    @Test
    @Config(qualifiers = "w320dp-h640dp-port-xhdpi")
    fun narrowPhone() {
        launch()
        browserVm.goToWorkspace("long")
        composeRule.runOnUiThread { chrome.showTabSwitcher = true }
        composeRule.waitForIdle()
        save("workspaces-26-narrow-phone")
        click("switcher_workspace_button")
        save("workspaces-27-narrow-phone-menu")
        click("workspace_menu_icon")
        save("workspaces-28-narrow-phone-icon-dialog")
        composeRule.onNodeWithText("Cancel").performClick()
        click("switcher_workspace_button")
        click("workspace_menu_delete")
        save("workspaces-29-narrow-phone-delete-dialog")
    }

    /** A laptop's window with everything in it half as large again. */
    @Test
    @Config(qualifiers = "w853dp-h533dp-land-hdpi")
    fun smallLaptop() {
        launch(railExpanded = true)
        save("workspaces-30-small-laptop")
        click("workspace_button")
        save("workspaces-31-small-laptop-menu")
        click("workspace_menu_new")
        save("workspaces-32-small-laptop-new-dialog")
    }

    /** The name and the count share a line; the count is the one to give way. */
    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi", fontScale = 1.5f)
    fun phoneSwitcher_withLargerText() {
        launch()
        browserVm.renameWorkspace("work", "Reading list")
        composeRule.runOnUiThread { chrome.showTabSwitcher = true }
        composeRule.waitForIdle()
        save("workspaces-33-phone-larger-text")
    }

    @Test
    @Config(qualifiers = "w740dp-h360dp-land-xhdpi", fontScale = 1.5f)
    fun phoneHeldSideways_withLargerText() {
        launch()
        composeRule.runOnUiThread { chrome.showTabSwitcher = true }
        composeRule.waitForIdle()
        click("switcher_workspace_button")
        click("workspace_menu_new")
        save("workspaces-34-sideways-larger-text-new-dialog")
    }

    @Test
    fun menuAmongMany() {
        launch(railExpanded = true)
        val ids = (1..27).map { browserVm.createWorkspace("Number $it", "work")!! }
        browserVm.goToWorkspace(ids[17])
        composeRule.waitForIdle()
        click("workspace_button")
        save("workspaces-35-menu-among-many", width = 520.dp, height = 800.dp)
    }
}
