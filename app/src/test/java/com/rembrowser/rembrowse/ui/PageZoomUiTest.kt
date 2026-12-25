package com.rembrowser.rembrowse.ui

import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.BrowserKeys
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
import com.rembrowser.rembrowse.model.SettingsSection
import com.rembrowser.rembrowse.model.ZoomChange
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

/** Page zoom on a phone-sized window: More's zoom row, the default in Settings, and the keys. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h720dp-port-xhdpi")
class PageZoomUiTest {

    @get:Rule
    val composeRule = createComposeRule()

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

    /** The button inside the tagged place that [tag] names. */
    private fun button(tag: String) = composeRule.onNode(hasClickAction() and hasAnyAncestor(hasTestTag(tag)))

    @Test
    fun theMenusRow_zoomsThePageAndStaysOpen() {
        launch()
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_zoom_level").performScrollTo().assertTextEquals("100%")
        button("menu_zoom_in").performClick()
        button("menu_zoom_in").performClick()
        composeRule.onNodeWithTag("menu_zoom_level").assertIsDisplayed().assertTextEquals("125%")
        composeRule.onNodeWithTag("menu_zoom_level").assertContentDescriptionEquals("Zoom 125%")
        assertEquals(100 to mapOf("example.com" to 125), engine.pageZoom)
        button("menu_zoom_out").performClick()
        composeRule.onNodeWithTag("menu_zoom_level").assertTextEquals("110%")
    }

    @Test
    fun withNoPage_theMenusRowIsOff() {
        launch(url = null)
        composeRule.onNodeWithTag("more_button").performClick()
        button("menu_zoom_in").performScrollTo().assertIsNotEnabled()
        button("menu_zoom_out").assertIsNotEnabled()
    }

    @Test
    fun settings_changeTheDefault_andResetTheSites() {
        browserVm.navigatePane(0, "https://example.com/")
        browserVm.zoomPage(ZoomChange.SMALLER)
        browserVm.openSettings(SettingsSection.APPEARANCE)
        launch(url = null)
        button("default_zoom_in").performScrollTo().performClick()
        composeRule.onNodeWithTag("default_zoom_level").assertTextEquals("110%")
        assertEquals(110 to mapOf("example.com" to 90), engine.pageZoom)
        composeRule.onNodeWithTag("forget_site_zoom").performScrollTo().performClick()
        assertEquals(110 to emptyMap<String, Int>(), engine.pageZoom)
        composeRule.onNodeWithTag("forget_site_zoom").assertDoesNotExist()
    }

    @Test
    fun theKeys_zoomThePageWithTheFocusAnywhere() {
        launch()
        val keys = BrowserKeys(browserVm, chrome)
        val somewhere = View(ApplicationProvider.getApplicationContext())
        fun press(code: Int) = composeRule.runOnUiThread {
            val now = SystemClock.uptimeMillis()
            for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                val event = KeyEvent(now, now, action, code, 0, KeyEvent.META_CTRL_ON or KeyEvent.META_CTRL_LEFT_ON)
                assertTrue("The page sees neither half of the press", keys.beforeIme(event, somewhere))
            }
        }
        press(KeyEvent.KEYCODE_NUMPAD_ADD)
        assertEquals(mapOf("example.com" to 110), browserVm.uiState.value.settings.siteZoom)
        press(KeyEvent.KEYCODE_0)
        press(KeyEvent.KEYCODE_MINUS)
        assertEquals(mapOf("example.com" to 90), browserVm.uiState.value.settings.siteZoom)
    }
}
