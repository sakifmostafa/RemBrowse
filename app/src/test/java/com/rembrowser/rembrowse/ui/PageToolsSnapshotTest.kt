package com.rembrowser.rembrowse.ui

import android.graphics.Bitmap
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
import com.rembrowser.rembrowse.fakes.FakeReadingListStore
import com.rembrowser.rembrowse.model.ReaderState
import com.rembrowser.rembrowse.model.SettingsSection
import com.rembrowser.rembrowse.model.ZoomChange
import com.rembrowser.rembrowse.ui.components.LocalSiteIconsEnabled
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import com.rembrowser.rembrowse.viewmodel.DownloadsViewModel
import com.rembrowser.rembrowse.viewmodel.ExtensionsViewModel
import com.rembrowser.rembrowse.viewmodel.ReadingListViewModel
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
 * Renders what works on the page open (its zoom, the reader view, the reading list) on a phone-sized window to PNG files for design
 * review, like [UiSnapshotTest]. Skipped unless a target directory is given:
 * `./gradlew testDebugUnitTest -Prembrowse.screenshots=build/ui-screenshots`
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h720dp-port-xhdpi")
class PageToolsSnapshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val outputDir: File? = System.getProperty("rembrowse.screenshots")?.let(::File)
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine = FakeBrowserEngine()
    private val browserVm = BrowserViewModel(engine, FakeBrowserStateRepository())
    private val readingList = ReadingListViewModel(FakeReadingListStore())
    private val chrome = BrowserChromeState()

    @Before
    fun setUp() {
        assumeTrue("Pass -Prembrowse.screenshots=<dir> to render snapshots", outputDir != null)
        outputDir!!.mkdirs()
    }

    @After
    fun tearDown() = uiScope.cancel()

    private fun launch(dark: Boolean) {
        val extVm = ExtensionsViewModel(FakeExtensionManager(), FakeAmoApiClient(), uiScope)
        val downloadsVm = DownloadsViewModel(FakeDownloadStorage(), FakeDownloadHistoryStore(), uiScope, Dispatchers.Unconfined)
        composeRule.setContent {
            CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
                RemBrowseTheme(darkTheme = dark) {
                    RemBrowseScreen(
                        browserViewModel = browserVm,
                        extensionsViewModel = extVm,
                        downloadsViewModel = downloadsVm,
                        readingListViewModel = readingList,
                        chrome = chrome,
                        versionName = "test",
                        onPickLocalXpi = {},
                        paneViewport = { _, modifier -> Box(modifier.background(MaterialTheme.colorScheme.surface)) },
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

    @Test
    fun zoomInTheMenu() {
        browserVm.navigatePane(0, "https://example.com/")
        launch(dark = true)
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_zoom").performScrollTo()
        save("zoom-menu-dark")
    }

    @Test
    fun pageToolsInTheMenu() {
        browserVm.navigatePane(0, "https://example.com/?utm_source=mail")
        launch(dark = true)
        composeRule.onNodeWithTag("more_button").performClick()
        save("more-menu-dark")
        composeRule.onNodeWithTag("menu_page_tools").performScrollTo().performClick()
        save("page-tools-dark")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi-keysexposed-qwerty")
    fun pageToolsInTheMenuOnALaptop() {
        browserVm.navigatePane(0, "https://example.com/?utm_source=mail")
        launch(dark = false)
        composeRule.onNodeWithTag("more_button").performClick()
        save("more-menu-wide-light")
        composeRule.onNodeWithTag("menu_page_tools").performScrollTo().performClick()
        save("page-tools-wide-light")
    }

    @Test
    fun zoomInSettings() {
        browserVm.navigatePane(0, "https://example.com/")
        browserVm.zoomPage(ZoomChange.LARGER)
        browserVm.openSettings(SettingsSection.APPEARANCE)
        launch(dark = false)
        composeRule.onNodeWithTag("forget_site_zoom").performScrollTo()
        save("zoom-settings-light")
    }

    private fun openReader() = composeRule.runOnUiThread {
        engine.sessions.values.last().simulateReader(ReaderState.OPEN)
    }

    @Test
    fun readerControls() {
        browserVm.navigatePane(0, "https://example.com/story")
        launch(dark = true)
        openReader()
        composeRule.onNodeWithTag("reader_style").performClick()
        save("reader-controls-dark")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
    fun readerControlsOnALaptop() {
        browserVm.navigatePane(0, "https://example.com/story")
        launch(dark = false)
        openReader()
        composeRule.onNodeWithTag("reader_style").performClick()
        save("reader-controls-wide-light")
    }

    private fun openReadingList(dark: Boolean) {
        readingList.add("https://example.org/tides", "Why the tides come twice a day, and why some places get only one")
        readingList.add("https://news.example.com/bees", "What bees do in winter")
        readingList.add("https://example.net/clocks", "A short history of clocks")
        readingList.setRead(readingList.entries.value.last().id, true)
        launch(dark)
        composeRule.runOnUiThread { chrome.openReadingList() }
        composeRule.waitForIdle()
        composeRule.runOnUiThread { readingList.remove(readingList.entries.value.first().id) }
    }

    @Test
    fun readingListLight() {
        openReadingList(dark = false)
        save("reading-list-light")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h720dp-port-xhdpi", fontScale = 1.5f)
    fun readingListDark_largeText() {
        openReadingList(dark = true)
        save("reading-list-dark-150")
    }
}
