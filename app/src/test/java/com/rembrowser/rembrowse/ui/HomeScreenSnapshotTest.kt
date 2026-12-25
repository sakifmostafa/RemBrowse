package com.rembrowser.rembrowse.ui

import android.app.Application
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.view.inspector.WindowInspector
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import coil3.SingletonImageLoader
import coil3.annotation.DelicateCoilApi
import com.rembrowser.rembrowse.HomeScreenShortcuts
import com.rembrowser.rembrowse.engine.EngineFetch
import com.rembrowser.rembrowse.engine.iconImageLoader
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
import com.rembrowser.rembrowse.model.DeclaredSiteIcon
import com.rembrowser.rembrowse.model.HomeScreenPage
import com.rembrowser.rembrowse.model.HomeScreenResult
import com.rembrowser.rembrowse.ui.components.LocalSiteIconsEnabled
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import com.rembrowser.rembrowse.viewmodel.DownloadsViewModel
import com.rembrowser.rembrowse.viewmodel.ExtensionsViewModel
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.UUID
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.runBlocking
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.mozilla.geckoview.WebResponse
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders the Add to Home screen dialog on a phone-sized window to PNG files for design review, like
 * [UiSnapshotTest]. Skipped unless a target directory is given:
 * `./gradlew testDebugUnitTest -Prembrowse.screenshots=build/ui-screenshots`
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h720dp-port-xhdpi")
class HomeScreenSnapshotTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val outputDir: File? = System.getProperty("rembrowse.screenshots")?.let(::File)
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine = FakeBrowserEngine()
    private val browserVm = BrowserViewModel(engine, FakeBrowserStateRepository())
    private val chrome = BrowserChromeState()
    private val app: Application = ApplicationProvider.getApplicationContext()
    private val site = "https://site-${UUID.randomUUID()}.test"
    private val page = "$site/tides"
    private var declared = emptyMap<String, List<DeclaredSiteIcon>>()
    private val homeScreen = HomeScreenShortcuts(app) { declared }

    @Before
    fun setUp() {
        assumeTrue("Pass -Prembrowse.screenshots=<dir> to render snapshots", outputDir != null)
        outputDir!!.mkdirs()
        answer { WebResponse.Builder(it).statusCode(404).build() }
    }

    @OptIn(DelicateCoilApi::class)
    private fun answer(response: (url: String) -> WebResponse) =
        SingletonImageLoader.setUnsafe(iconImageLoader(app, EngineFetch { request, _ -> response(request.uri) }))

    @OptIn(DelicateCoilApi::class)
    @After
    fun tearDown() {
        uiScope.cancel()
        SingletonImageLoader.reset()
    }

    /** The site has a touch icon: white on blue to its edges, as they are made, or a dark one on nothing. */
    private fun giveIcon(solid: Boolean) {
        val bitmap = Bitmap.createBitmap(180, 180, Bitmap.Config.ARGB_8888)
        val paint = Paint(Paint.ANTI_ALIAS_FLAG).apply { color = if (solid) Color.WHITE else Color.rgb(20, 60, 160) }
        if (solid) bitmap.eraseColor(Color.rgb(20, 60, 160))
        Canvas(bitmap).apply {
            drawCircle(60f, 90f, 40f, paint)
            drawRect(60f, 50f, 160f, 130f, paint)
        }
        val png = ByteArrayOutputStream().also { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }.toByteArray()
        answer { WebResponse.Builder(it).statusCode(200).header("Content-Type", "image/png").body(ByteArrayInputStream(png)).build() }
        declared = mapOf(site to listOf(DeclaredSiteIcon("$site/apple.png", isTouchIcon = true)))
    }

    private fun launch(dark: Boolean) {
        val extVm = ExtensionsViewModel(FakeExtensionManager(), FakeAmoApiClient(), uiScope)
        val downloadsVm = DownloadsViewModel(FakeDownloadStorage(), FakeDownloadHistoryStore(), uiScope, Dispatchers.Unconfined)
        browserVm.navigatePane(0, page)
        engine.sessions.getValue(browserVm.uiState.value.activeTabId!!).simulatePageLoad(page, "Why the tides come twice a day")
        // In the loader's memory by the time the dialog asks for it
        runBlocking(Dispatchers.IO) { homeScreen.iconFor(HomeScreenPage(page, "Tides")) }
        composeRule.setContent {
            CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
                RemBrowseTheme(darkTheme = dark) {
                    RemBrowseScreen(
                        browserViewModel = browserVm,
                        extensionsViewModel = extVm,
                        downloadsViewModel = downloadsVm,
                        homeScreen = homeScreen,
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

    /** The page is on the Home screen already, with its letter. */
    private fun putThere() {
        val there = HomeScreenPage(page, "Tides")
        check(homeScreen.put(there, "Tides", runBlocking(Dispatchers.IO) { homeScreen.iconFor(there) }) == HomeScreenResult.ASKED)
    }

    private fun openPageTools() {
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_page_tools").performScrollTo().performClick()
        composeRule.onNodeWithTag("menu_home_screen").performScrollTo()
    }

    private fun openDialog() {
        openPageTools()
        composeRule.onNodeWithTag("menu_home_screen").performClick()
        // The picture arrives from threads of its own
        repeat(20) {
            composeRule.waitForIdle()
            Thread.sleep(20)
        }
        // Android gives a window's first field the focus only when no finger was used last. No one
        // tells Robolectric's windows, so on a phone it is taken away here
        if (app.resources.configuration.keyboard == Configuration.KEYBOARD_NOKEYS) {
            composeRule.runOnUiThread { WindowInspector.getGlobalWindowViews().forEach { it.clearFocus() } }
        }
    }

    private fun save(name: String) {
        composeRule.waitForIdle()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(outputDir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun theDialogLight() {
        giveIcon(solid = true)
        launch(dark = false)
        openDialog()
        save("home-screen-light")
    }

    @Test
    fun theMenu() {
        launch(dark = false)
        openPageTools()
        save("home-screen-menu-light")
    }

    @Test
    fun theDialogDark_iconOnNothing() {
        giveIcon(solid = false)
        launch(dark = true)
        openDialog()
        save("home-screen-dark")
    }

    @Test
    fun theDialogLight_iconOnNothing() {
        giveIcon(solid = false)
        launch(dark = false)
        openDialog()
        save("home-screen-white-light")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w360dp-h720dp-port-xhdpi", fontScale = 2f)
    fun aPageThereAlreadyDark_letter_largeText() {
        putThere()
        launch(dark = true)
        openDialog()
        save("home-screen-rename-dark-200")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w640dp-h360dp-land-xhdpi")
    fun aPageThereAlready_letter_onAPhoneHeldSideways() {
        putThere()
        launch(dark = false)
        openDialog()
        save("home-screen-rename-land-light")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi-keysexposed-qwerty")
    fun onALaptop() {
        giveIcon(solid = true)
        launch(dark = false)
        openDialog()
        save("home-screen-wide-light")
    }
}
