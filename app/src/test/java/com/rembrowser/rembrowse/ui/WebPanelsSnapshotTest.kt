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
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
import com.rembrowser.rembrowse.fakes.FakeWebPanelStore
import com.rembrowser.rembrowse.model.TabMedia
import com.rembrowser.rembrowse.model.WebPanel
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
 * Renders the web panels, with plain boxes for the pages, to PNG files for design review, like
 * [UiSnapshotTest]. Skipped unless a target directory is given:
 * `./gradlew testDebugUnitTest -Prembrowse.screenshots=build/ui-screenshots`
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = LAPTOP)
class WebPanelsSnapshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val outputDir: File? = System.getProperty("rembrowse.screenshots")?.let(::File)
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine = FakeBrowserEngine()
    private val browserVm = BrowserViewModel(
        engine,
        FakeBrowserStateRepository(),
        webPanelStore = FakeWebPanelStore(
            WebPanel("chat", "https://chat.example/", "Chat"),
            WebPanel("music", "https://music.example/", "Music"),
            WebPanel("notes", "https://notes.example/", "Notes and lists of the whole family")
        )
    )
    private val chrome = BrowserChromeState()
    private val controls = WebPanelControls(browserVm, chrome)

    @Before
    fun setUp() {
        assumeTrue("Pass -Prembrowse.screenshots=<dir> to render snapshots", outputDir != null)
        outputDir!!.mkdirs()
    }

    @After
    fun tearDown() = uiScope.cancel()

    private fun launch(dark: Boolean) {
        val tab = browserVm.uiState.value.activeTabId!!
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
                        chrome = chrome,
                        versionName = "test",
                        onPickLocalXpi = {},
                        paneViewport = { page, modifier ->
                            Box(modifier.background(colors.surface)) { Text("The page of ${page.url}", Modifier.padding(16.dp), color = colors.onSurface) }
                        },
                        extensionPopupContent = { Box(it) }
                    )
                }
            }
        }
        composeRule.waitForIdle()
    }

    private fun show(id: String = "chat") {
        composeRule.runOnIdle { controls.show(id) }
        composeRule.runOnIdle { engine.sessions.getValue(id).simulatePageLoad("https://$id.example/", "Title", canGoBack = false) }
        composeRule.waitForIdle()
    }

    private fun save(name: String) {
        composeRule.waitForIdle()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(outputDir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun everyState(size: String, dark: Boolean) {
        launch(dark)
        val look = "$size-${if (dark) "dark" else "light"}"
        show()
        save("panel-$look")
        composeRule.runOnIdle { engine.sessions.getValue("chat").simulateMedia(TabMedia(playing = true)) }
        composeRule.onNodeWithTag("web_panel_menu").performClick()
        save("panel-menu-$look")
    }

    @Test
    fun besideThePage() = everyState("laptop", dark = true)

    @Test
    fun besideThePageInTheLightTheme() = everyState("laptop", dark = false)

    @Test
    @Config(qualifiers = PHONE)
    fun overThePageOnAPhone() = everyState("phone", dark = true)

    @Test
    @Config(qualifiers = PHONE)
    fun overThePageOnAPhoneInTheLightTheme() = everyState("phone", dark = false)

    /** As a laptop's window is with the interface at 150 %. */
    @Test
    @Config(qualifiers = "w853dp-h533dp-land-hdpi-keysexposed-qwerty")
    fun withALargeInterface() = everyState("large", dark = false)

    @Test
    @Config(qualifiers = "w760dp-h700dp-land-mdpi-keysexposed-qwerty")
    fun overThePagesInANarrowWindow() = everyState("narrow", dark = true)

    @Test
    @Config(qualifiers = "w760dp-h700dp-land-mdpi-keysexposed-qwerty")
    fun overThePagesInANarrowWindowInTheLightTheme() = everyState("narrow", dark = false)

    @Test
    fun onAnotherSite() {
        launch(dark = false)
        show("notes")
        save("panel-long-name-laptop-light")
        composeRule.runOnIdle {
            engine.sessions.getValue("notes").simulatePageLoad("http://sign-in.accounts.of-another-site.example.org/", "Sign in", canGoBack = true)
        }
        composeRule.onNodeWithTag("web_panel_edge").requestFocus()
        save("panel-elsewhere-laptop-light")
    }

    @Test
    fun aSplit() {
        launch(dark = true)
        composeRule.runOnIdle { browserVm.splitCurrentTab(currentOnLeft = true) }
        show()
        save("panel-split-laptop-dark")
        composeRule.runOnIdle { engine.sessions.getValue("chat").simulateCrashLoop() }
        composeRule.runOnIdle { browserVm.focusPane(0) }
        save("panel-crashed-laptop-dark")
    }
}

private const val LAPTOP = "w1280dp-h800dp-land-mdpi-keysexposed-qwerty"
private const val PHONE = "w360dp-h640dp-port-xhdpi"
