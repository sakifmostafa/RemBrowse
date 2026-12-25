package com.rembrowser.rembrowse.ui

import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.BrowserKeys
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
import com.rembrowser.rembrowse.model.ReaderFont
import com.rembrowser.rembrowse.model.ReaderState
import com.rembrowser.rembrowse.model.ReaderStyle
import com.rembrowser.rembrowse.model.ReaderTheme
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

/** The reader view on a phone-sized window: its buttons, the look, the keys and Back. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h720dp-port-xhdpi")
class ReaderViewUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine = FakeBrowserEngine()
    private val browserVm = BrowserViewModel(engine, FakeBrowserStateRepository())
    private val chrome = BrowserChromeState()

    @After
    fun tearDown() = uiScope.cancel()

    private fun launch(url: String? = "https://example.com/") {
        val extVm = ExtensionsViewModel(FakeExtensionManager(), FakeAmoApiClient(), uiScope)
        val downloadsVm = DownloadsViewModel(FakeDownloadStorage(), FakeDownloadHistoryStore(), uiScope, Dispatchers.Unconfined)
        if (url != null) browserVm.navigatePane(0, url)
        composeRule.setContent {
            CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
                RemBrowseTheme {
                    RemBrowseScreen(
                        browserViewModel = browserVm,
                        extensionsViewModel = extVm,
                        downloadsViewModel = downloadsVm,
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

    private val tab get() = browserVm.uiState.value.activeTab!!

    private fun pageSays(state: ReaderState) {
        composeRule.runOnUiThread { engine.sessions.getValue(tab.id).simulateReader(state) }
        composeRule.waitForIdle()
    }

    @Test
    fun theButton_isThereOnlyOnArticles_andOpensThem() {
        launch()
        composeRule.onNodeWithTag("reader_button").assertDoesNotExist()
        pageSays(ReaderState.AVAILABLE)
        composeRule.onNodeWithTag("reader_button").assertIsDisplayed()
            .assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithContentDescription("Reader view").performClick()
        assertEquals(tab.id, engine.readersOpened.single().first)
        composeRule.onNodeWithTag("reader_controls").assertDoesNotExist()
        pageSays(ReaderState.OPEN)
        composeRule.onNodeWithTag("reader_controls").assertIsDisplayed()
    }

    @Test
    fun theMenu_offersItOnArticles() {
        launch()
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_reader").assertDoesNotExist()
        pageSays(ReaderState.AVAILABLE)
        composeRule.onNodeWithTag("menu_reader").performScrollTo().performClick()
        assertEquals(1, engine.readersOpened.size)
    }

    @Test
    fun theControls_changeTheLookAndClose() {
        launch()
        pageSays(ReaderState.OPEN)
        composeRule.onNodeWithContentDescription("Text and colours").performClick()
        composeRule.onNodeWithContentDescription("Larger text").performClick()
        composeRule.onNodeWithTag("reader_sans").performClick()
        composeRule.onNodeWithTag("reader_sepia").performScrollTo().performClick()
        assertEquals(ReaderStyle(size = 21, font = ReaderFont.SANS, theme = ReaderTheme.SEPIA), engine.readersStyle)
        composeRule.onNodeWithTag("reader_narrow").assertDoesNotExist()
        composeRule.runOnUiThread { composeRule.activity.onBackPressedDispatcher.onBackPressed() }
        assertEquals(listOf(tab.id), engine.readersClosed)
        composeRule.onNodeWithTag("reader_controls").assertDoesNotExist()
    }

    @Test
    fun theKeys_openAndClose() {
        launch()
        pageSays(ReaderState.AVAILABLE)
        val keys = BrowserKeys(browserVm, chrome)
        val somewhere = View(ApplicationProvider.getApplicationContext())
        fun press() = composeRule.runOnUiThread {
            val now = SystemClock.uptimeMillis()
            assertTrue(keys.beforeIme(KeyEvent(now, now, KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_F9, 0), somewhere))
            keys.beforeIme(KeyEvent(now, now, KeyEvent.ACTION_UP, KeyEvent.KEYCODE_F9, 0), somewhere)
        }
        press()
        assertEquals(1, engine.readersOpened.size)
        pageSays(ReaderState.OPEN)
        press()
        assertEquals(1, engine.readersClosed.size)
    }
}
