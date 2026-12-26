package com.rembrowser.rembrowse.ui

import android.graphics.Bitmap
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.model.MediaCommand
import com.rembrowser.rembrowse.model.PageMediaType
import com.rembrowser.rembrowse.model.SettingsSection
import com.rembrowser.rembrowse.model.TabMedia
import com.rembrowser.rembrowse.model.VideoNotice
import com.rembrowser.rembrowse.ui.components.ContentFocus
import com.rembrowser.rembrowse.ui.components.LocalKeyboardShare
import com.rembrowser.rembrowse.ui.components.LocalSiteIconsEnabled
import com.rembrowser.rembrowse.ui.components.TiledBrowserGrid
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
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

private const val PHONE = "w360dp-h640dp-port-xhdpi"
private const val LAPTOP = "w1280dp-h800dp-land-mdpi"

/** Tabs with sound on the rail and in the tab switcher, a video's menu, and the picture-in-picture window. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = PHONE)
class TabMediaUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val outputDir: File? = System.getProperty("rembrowse.screenshots")?.let(::File)
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine = FakeBrowserEngine()
    private val browserVm = BrowserViewModel(engine, FakeBrowserStateRepository())
    private val extVm = ExtensionsViewModel(FakeExtensionManager(), FakeAmoApiClient(), uiScope)
    private val downloadsVm = DownloadsViewModel(
        storage = FakeDownloadStorage(),
        history = FakeDownloadHistoryStore(),
        scope = uiScope,
        ioDispatcher = Dispatchers.Unconfined
    )
    private val shrunk = mutableListOf<String>()
    private var inPictureInPicture by mutableStateOf(false)

    @After
    fun tearDown() {
        uiScope.cancel()
    }

    private fun launch(dark: Boolean = false, canShrink: Boolean = true) {
        composeRule.setContent {
            CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
                RemBrowseTheme(darkTheme = dark) {
                    RemBrowseScreen(
                        browserViewModel = browserVm,
                        extensionsViewModel = extVm,
                        downloadsViewModel = downloadsVm,
                        onPickLocalXpi = {},
                        onShrinkVideo = if (canShrink) { tabId -> shrunk += tabId } else null,
                        pictureInPicture = inPictureInPicture,
                        paneViewport = { tab, modifier -> Box(modifier.testTag("page_${tab.id}")) { Text(tab.displayTitle) } },
                        extensionPopupContent = { Box(it) }
                    )
                }
            }
        }
    }

    private fun tabPlaying(title: String, muted: Boolean = false): String {
        val url = "https://${title.substringBefore(' ').lowercase()}.example/"
        val tab = browserVm.openNewTab(url)
        engine.sessions.getValue(tab).simulatePageLoad(url, title)
        engine.sessions.getValue(tab).simulateMedia(TabMedia(playing = true, muted = muted))
        return tab
    }

    @Test
    fun onAPhone_theTabSwitcherShowsWhatPlays_andItsMenuMutesIt() {
        val tab = tabPlaying("Radio")
        launch()
        composeRule.onNodeWithTag("tab_switcher_button").performClick()
        composeRule.onNodeWithTag("switcher_sound_$tab", useUnmergedTree = true).assertIsDisplayed()

        composeRule.onNodeWithTag("switcher_tab_$tab").performTouchInput { longClick() }
        composeRule.onNodeWithTag("switcher_menu_mute_$tab").assertTextContains("Mute tab").performClick()
        assertEquals(listOf<MediaCommand>(MediaCommand.Mute(true)), engine.sessions.getValue(tab).mediaCommands)

        engine.sessions.getValue(tab).simulateMedia(TabMedia(playing = true, muted = true))
        composeRule.onNodeWithTag("switcher_tab_$tab").performTouchInput { longClick() }
        composeRule.onNodeWithTag("switcher_menu_mute_$tab").assertTextContains("Unmute tab")
    }

    @Test
    fun aTabWithoutSound_hasNoSpeakerAndNoMute() {
        val tab = browserVm.openNewTab("https://quiet.example/")
        launch()
        composeRule.onNodeWithTag("tab_switcher_button").performClick()
        composeRule.onNodeWithTag("switcher_sound_$tab", useUnmergedTree = true).assertDoesNotExist()
        composeRule.onNodeWithTag("switcher_tab_$tab").performTouchInput { longClick() }
        composeRule.onNodeWithTag("switcher_menu_close_$tab").assertIsDisplayed()
        composeRule.onNodeWithTag("switcher_menu_mute_$tab").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = LAPTOP)
    fun onTheRail_aScreenReaderHearsThatATabPlays_andTheMenuMutesIt() {
        val tab = tabPlaying("Radio")
        launch()
        composeRule.onNodeWithTag("rail_tab_sound_$tab", useUnmergedTree = true).assertIsDisplayed()
        composeRule.onNodeWithTag("tab_bar_item_$tab")
            .assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, "Playing sound"))
            .performTouchInput { longClick() }
        composeRule.onNodeWithTag("tab_bar_mute_$tab").performClick()
        assertEquals(listOf<MediaCommand>(MediaCommand.Mute(true)), engine.sessions.getValue(tab).mediaCommands)
    }

    @Test
    fun aVideosMenu_offersPictureInPicture_whereTheDeviceHasIt() {
        val tab = tabPlaying("Video")
        launch()
        engine.sessions.getValue(tab).simulateContextMenu(mediaUrl = "https://video.example/a.mp4", mediaType = PageMediaType.VIDEO)
        composeRule.onNodeWithTag("page_menu_picture_in_picture").performClick()
        assertEquals(listOf(tab), shrunk)

        engine.sessions.getValue(tab)
            .simulateContextMenu(mediaUrl = "https://video.example/a.png", mediaType = PageMediaType.IMAGE, serial = 2)
        composeRule.onNodeWithTag("page_menu_save_media").assertIsDisplayed()
        composeRule.onNodeWithTag("page_menu_picture_in_picture").assertDoesNotExist()
    }

    @Test
    fun withoutPictureInPictureOnTheDevice_itIsNotOffered() {
        val tab = tabPlaying("Video")
        launch(canShrink = false)
        engine.sessions.getValue(tab).simulateContextMenu(mediaUrl = "https://video.example/a.mp4", mediaType = PageMediaType.VIDEO)
        composeRule.onNodeWithTag("page_menu_save_media").assertIsDisplayed()
        composeRule.onNodeWithTag("page_menu_picture_in_picture").assertDoesNotExist()
    }

    @Test
    fun theSmallWindowShowsOnlyTheVideo_andWhatWasOpenIsBackAfter() {
        val tab = tabPlaying("Video")
        engine.sessions.getValue(tab).simulateFullScreen(true)
        browserVm.showVideoNotice(VideoNotice.NOTHING_PLAYS)
        launch()
        composeRule.onNodeWithTag("video_notice").assertIsDisplayed()

        inPictureInPicture = true
        composeRule.onNodeWithTag("page_$tab").assertIsDisplayed()
        composeRule.onNodeWithTag("video_notice").assertDoesNotExist()

        inPictureInPicture = false
        composeRule.onNodeWithText(VideoNotice.NOTHING_PLAYS.message).assertIsDisplayed()
    }

    @Test
    fun underAFullscreenVideoThatShrinks_theOtherPaneKeepsItsSize() {
        browserVm.splitCurrentTab(currentOnLeft = true)
        browserVm.navigatePane(0, "https://video.example/")
        browserVm.navigatePane(1, "https://other.example/")
        val (left, right) = browserVm.uiState.value.paneTabIds
        val sizes = mutableMapOf<String, IntSize>()
        var small by mutableStateOf(false)
        composeRule.setContent {
            val state by browserVm.uiState.collectAsState()
            Box(if (small) Modifier.size(100.dp) else Modifier) {
                TiledBrowserGrid(
                    uiState = state,
                    compact = false,
                    onFocusPane = {},
                    onResizeSplit = { _, _ -> },
                    onCommitSplit = {},
                    onResetSplit = {},
                    onReloadPane = {},
                    contentFocus = remember { ContentFocus() },
                    onFocusWebContent = {},
                    internalPage = { tab, modifier -> Box(modifier.fillMaxSize().onSizeChanged { sizes[tab.id] = it }) },
                    paneViewport = { tab, modifier -> Box(modifier.fillMaxSize().onSizeChanged { sizes[tab.id] = it }) },
                    pictureInPicture = small
                )
            }
        }
        composeRule.waitForIdle()
        val before = sizes.getValue(right)
        engine.sessions.getValue(left).simulateFullScreen(true)
        composeRule.waitForIdle()
        composeRule.runOnIdle { small = true }
        composeRule.waitForIdle()
        assertEquals(before, sizes[right])
        assertTrue("The video fits the small window", sizes.getValue(left).width < before.width)

        composeRule.runOnIdle { small = false }
        engine.sessions.getValue(left).simulateFullScreen(false)
        composeRule.waitForIdle()
        assertEquals(before, sizes[right])
    }

    /** A page is laid out for what its view has and what the on-screen keyboard has taken from it. */
    @Test
    fun aPane_saysHowMuchOfTheKeyboardsHeightItLoses() {
        browserVm.openNewTab("https://one.example/")
        val shares = mutableMapOf<String, () -> Float>()
        composeRule.setContent {
            val state by browserVm.uiState.collectAsState()
            TiledBrowserGrid(
                uiState = state,
                compact = false,
                onFocusPane = {},
                onResizeSplit = { _, _ -> },
                onCommitSplit = {},
                onResetSplit = {},
                onReloadPane = {},
                contentFocus = remember { ContentFocus() },
                onFocusWebContent = {},
                internalPage = { _, _ -> },
                paneViewport = { tab, modifier ->
                    shares[tab.id] = LocalKeyboardShare.current
                    Box(modifier.fillMaxSize())
                }
            )
        }
        fun shareOf(tab: String): Float {
            composeRule.waitForIdle()
            return shares.getValue(tab)()
        }
        val one = browserVm.uiState.value.paneTabIds.single()
        assertEquals("The only pane", 1f, shareOf(one), 0f)

        browserVm.splitCurrentTab(currentOnLeft = true)
        browserVm.navigatePane(1, "https://two.example/")
        val two = browserVm.uiState.value.paneTabIds[1]
        assertEquals("Side by side", listOf(1f, 1f), listOf(shareOf(one), shareOf(two)))

        browserVm.setLayoutMode(LayoutMode.SPLIT_2X1)
        browserVm.setSplitRatio("", 0.7f)
        assertEquals("Stacked, above", 0.7f, shareOf(one), 0.001f)
        assertEquals("Stacked, below", 0.3f, shareOf(two), 0.001f)

        browserVm.focusPane(1)
        engine.sessions.getValue(two).simulateFullScreen(true)
        assertEquals("A page that has the whole window", 0f, shareOf(two), 0f)
        engine.sessions.getValue(two).simulateFullScreen(false)
        assertEquals("And no longer", 0.3f, shareOf(two), 0.001f)
    }

    @Test
    fun underAVideoShownAlone_theBrowserKeepsItsSize() {
        val widths = mutableListOf<Int>()
        var video by mutableStateOf(false)
        var small by mutableStateOf(false)
        composeRule.setContent {
            Box(if (small) Modifier.size(100.dp) else Modifier) {
                PictureInPictureLayer(video = if (video) { modifier -> Box(modifier.testTag("video")) } else null) {
                    Box(Modifier.fillMaxSize().onSizeChanged { widths += it.width })
                }
            }
        }
        composeRule.runOnIdle { video = true }
        composeRule.runOnIdle { small = true }
        composeRule.onNodeWithTag("video").assertIsDisplayed()
        assertEquals("Laid out once", 1, widths.size)
        composeRule.runOnIdle { video = false }
        composeRule.waitForIdle()
        assertEquals("Follows the window again", 2, widths.size)
    }

    @Test
    fun settings_switchPlayingInTheBackgroundOff() {
        launch()
        composeRule.runOnUiThread { browserVm.openSettings(SettingsSection.TABS) }
        composeRule.onNodeWithTag("setting_keep_playing").performScrollTo().performClick()
        assertFalse(browserVm.uiState.value.settings.keepPlayingInBackground)
    }

    private fun save(name: String) {
        composeRule.waitForIdle()
        InstrumentationRegistry.getInstrumentation().waitForIdleSync()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(outputDir, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun snapshotScene(dark: Boolean) {
        assumeTrue("Pass -Prembrowse.screenshots=<dir> to render snapshots", outputDir != null)
        outputDir!!.mkdirs()
        tabPlaying("Radio")
        tabPlaying("A video with a rather long title", muted = true)
        browserVm.openNewTab("https://quiet.example/")
        launch(dark)
    }

    @Test
    fun snapshot_phoneSwitcher_light() {
        snapshotScene(dark = false)
        composeRule.onNodeWithTag("tab_switcher_button").performClick()
        composeRule.onNodeWithTag("tab_switcher").performTouchInput { swipeUp() }
        save("media_switcher_phone_light")
    }

    @Test
    fun snapshot_phoneSettings_dark() {
        snapshotScene(dark = true)
        composeRule.runOnUiThread { browserVm.openSettings(SettingsSection.TABS) }
        composeRule.onNodeWithTag("setting_keep_pages_running").performScrollTo()
        save("media_settings_phone_dark")
    }

    @Test
    fun snapshot_phoneNotice_dark() {
        snapshotScene(dark = true)
        browserVm.showVideoNotice(VideoNotice.NOT_ALLOWED)
        save("media_notice_phone_dark")
    }

    @Test
    @Config(qualifiers = LAPTOP)
    fun snapshot_rail_dark() {
        snapshotScene(dark = true)
        save("media_rail_dark")
    }
}
