package com.rembrowser.rembrowse.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rembrowser.rembrowse.engine.DevToolsState
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
import com.rembrowser.rembrowse.ui.components.LocalSiteIconsEnabled
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import com.rembrowser.rembrowse.viewmodel.DevToolsViewModel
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
 * Renders the developer tools' place in the window, with a plain box for the tools themselves, to PNG
 * files for design review, like [UiSnapshotTest]. Skipped unless a target directory is given:
 * `./gradlew testDebugUnitTest -Prembrowse.screenshots=build/ui-screenshots`
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = LAPTOP)
class DevToolsSnapshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val outputDir: File? = System.getProperty("rembrowse.screenshots")?.let(::File)
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine = FakeBrowserEngine()
    private val browserVm = BrowserViewModel(engine, FakeBrowserStateRepository())
    private val devTools = DevToolsViewModel(engine.devTools)
    private val tab get() = browserVm.uiState.value.activeTabId!!

    @Before
    fun setUp() {
        assumeTrue("Pass -Prembrowse.screenshots=<dir> to render snapshots", outputDir != null)
        outputDir!!.mkdirs()
    }

    @After
    fun tearDown() = uiScope.cancel()

    private fun launch(dark: Boolean) {
        browserVm.navigatePane(0, "https://example.com/")
        engine.sessions.getValue(tab).simulatePageLoad("https://example.com/", "Example Domain", canGoBack = true)
        val extVm = ExtensionsViewModel(FakeExtensionManager(), FakeAmoApiClient(), uiScope)
        val downloadsVm = DownloadsViewModel(FakeDownloadStorage(), FakeDownloadHistoryStore(), uiScope, Dispatchers.Unconfined)
        composeRule.setContent {
            CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
                RemBrowseTheme(darkTheme = dark) {
                    val colors = MaterialTheme.colorScheme
                    RemBrowseScreen(
                        browserViewModel = browserVm,
                        extensionsViewModel = extVm,
                        downloadsViewModel = downloadsVm,
                        devToolsViewModel = devTools,
                        devToolsViewport = { _, modifier ->
                            Box(modifier.background(colors.surfaceContainer)) { Text("The tools", Modifier.padding(16.dp)) }
                        },
                        versionName = "test",
                        onPickLocalXpi = {},
                        paneViewport = { _, modifier ->
                            Box(modifier.background(colors.surface)) { Text("The page", Modifier.padding(16.dp)) }
                        },
                        extensionPopupContent = { Box(it) }
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun save(name: String) {
        composeRule.waitForIdle()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(outputDir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun openThem(state: DevToolsState = DevToolsState(isReady = true)) = composeRule.runOnIdle {
        devTools.show(tab)
        engine.devTools.report(tab) { state }
    }

    private fun everyState(size: String, dark: Boolean) {
        launch(dark)
        val look = "$size-${if (dark) "dark" else "light"}"
        openThem()
        save("dev-tools-$look")
        composeRule.onNodeWithTag("dev_tools_divider").requestFocus()
        save("dev-tools-divider-$look")
        openThem(DevToolsState(isPageOutOfReach = true))
        save("dev-tools-out-of-reach-$look")
        openThem(DevToolsState(hasFailed = true))
        save("dev-tools-failed-$look")
        composeRule.mainClock.autoAdvance = false
        openThem(DevToolsState())
        composeRule.mainClock.advanceTimeBy(700)
        save("dev-tools-opening-$look")
    }

    @Test
    fun besideThePage() = everyState("laptop", dark = true)

    @Test
    fun besideThePageInTheLightTheme() = everyState("laptop", dark = false)

    @Test
    @Config(qualifiers = PHONE)
    fun belowThePageOnAPhone() = everyState("phone", dark = true)

    @Test
    @Config(qualifiers = PHONE)
    fun belowThePageOnAPhoneInTheLightTheme() = everyState("phone", dark = false)

    @Test
    fun inTheMenu() {
        launch(dark = true)
        openThem()
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_page_tools").performScrollTo().performClick()
        save("dev-tools-menu-dark")
    }

    @Test
    fun inThePagesMenu() {
        launch(dark = false)
        composeRule.runOnIdle { engine.sessions.getValue(tab).simulateContextMenu(linkUrl = "https://example.com/a") }
        save("dev-tools-page-menu-light")
    }

    @Test
    fun aSplit() {
        launch(dark = true)
        composeRule.runOnIdle { browserVm.splitCurrentTab(currentOnLeft = true) }
        composeRule.runOnIdle { browserVm.focusPane(0) }
        openThem()
        save("dev-tools-split-dark")
    }

    private fun whilePicking(size: String, dark: Boolean) {
        launch(dark)
        openThem(DevToolsState(isReady = true, isPicking = true))
        save("dev-tools-picking-$size-${if (dark) "dark" else "light"}")
    }

    @Test
    fun picking() = whilePicking("laptop", dark = true)

    @Test
    @Config(qualifiers = PHONE)
    fun pickingOnAPhone() = whilePicking("phone", dark = false)

    @Test
    @Config(qualifiers = PHONE)
    fun theNoticeOfAStoppedScript() {
        launch(dark = false)
        openThem()
        val stopped = tab
        composeRule.runOnIdle { browserVm.openNewTab("https://second.example/") }
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread { devTools.onStoppedUnseen(stopped, "A page whose title is as long as those of many shops") }
        composeRule.mainClock.advanceTimeBy(700)
        save("dev-tools-stopped-phone-light")
    }

    @Test
    fun theNotice() {
        launch(dark = true)
        composeRule.runOnIdle { browserVm.goHome() }
        composeRule.mainClock.autoAdvance = false
        composeRule.runOnUiThread { devTools.show(tab) }
        composeRule.mainClock.advanceTimeBy(700)
        save("dev-tools-notice-dark")
    }
}

private const val LAPTOP = "w1280dp-h800dp-land-mdpi-keysexposed-qwerty"
private const val PHONE = "w411dp-h891dp-port-420dpi"
