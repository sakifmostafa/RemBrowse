package com.rembrowser.rembrowse.ui

import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
import com.rembrowser.rembrowse.fakes.FakeReadingListStore
import com.rembrowser.rembrowse.model.PageContextMenu
import com.rembrowser.rembrowse.ui.components.LocalSiteIconsEnabled
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import com.rembrowser.rembrowse.viewmodel.DownloadsViewModel
import com.rembrowser.rembrowse.viewmodel.ExtensionsViewModel
import com.rembrowser.rembrowse.viewmodel.ReadingListViewModel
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

/** The reading list on a phone-sized window: saving a page or a link, the list, and undo. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h720dp-port-xhdpi")
class ReadingListUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine = FakeBrowserEngine()
    private val browserVm = BrowserViewModel(engine, FakeBrowserStateRepository())
    private val chrome = BrowserChromeState()
    private val list = ReadingListViewModel(FakeReadingListStore())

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
                        readingListViewModel = list,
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

    private fun openList() {
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_bookmarks").performScrollTo().performClick()
        composeRule.onNodeWithTag("saved_reading_list").performClick()
    }

    @Test
    fun thePage_isSavedAndTakenOutFromTheMenu() {
        launch()
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_page_tools").performScrollTo().performClick()
        composeRule.onNodeWithTag("menu_reading_list").performScrollTo().performClick()
        assertEquals("https://example.com/", list.entries.value.single().url)
        composeRule.onNodeWithText("Added to reading list").assertIsDisplayed()
        composeRule.onNodeWithTag("reading_list_notice_action").performClick()
        composeRule.onNodeWithText("Unread").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Close").performClick()

        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_page_tools").performScrollTo().performClick()
        composeRule.onNodeWithText("Remove from reading list").performScrollTo().performClick()
        assertTrue(list.entries.value.isEmpty())
        composeRule.onNodeWithText("Undo").performClick()
        assertEquals(1, list.entries.value.size)
    }

    @Test
    fun withNoPage_thereIsNothingToSave() {
        launch(url = null)
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_page_tools").performScrollTo().performClick()
        composeRule.onNodeWithTag("menu_reading_list").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun aLink_isSavedFromItsMenu() {
        launch()
        composeRule.runOnUiThread {
            val tabId = browserVm.uiState.value.activeTabId!!
            engine.sessions.getValue(tabId).listener.onContextMenuRequested(
                PageContextMenu(tabId = tabId, linkUrl = "https://other.org/story", linkText = "A story", x = 40f, y = 40f)
            )
        }
        composeRule.onNodeWithText("Add link to reading list").performClick()
        assertEquals("A story", list.entries.value.single().title)
    }

    @Test
    fun theList_marksRemovesUndoesAndOpens() {
        list.add("https://one.example/", "One")
        list.add("https://two.example/", "Two")
        // By title: both can be added within a millisecond, and then either may be first
        val (two, one) = listOf("Two", "One").map { title -> list.entries.value.first { it.title == title }.id }
        launch()
        openList()
        composeRule.onNodeWithContentDescription("Mark Two as read").performClick()
        composeRule.onNodeWithText("Read").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Mark Two as unread").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Remove Two").performClick()
        composeRule.onNodeWithTag("reading_item_$two").assertDoesNotExist()
        composeRule.onNodeWithText("Undo").assertIsDisplayed().performClick()
        composeRule.onNodeWithTag("reading_item_$two").assertIsDisplayed()

        composeRule.onNodeWithTag("reading_item_$one").performClick()
        composeRule.onNodeWithTag("bookmarks_dialog").assertDoesNotExist()
        assertEquals("https://one.example/", browserVm.uiState.value.activeTab?.url)
        assertTrue(list.entries.value.first { it.id == one }.read)
        // The next time the dialog is on the bookmarks again
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_bookmarks").performScrollTo().performClick()
        composeRule.onNodeWithTag("bookmarks_new_folder").assertIsDisplayed()
    }

    @Test
    fun aPageOpenedInAPrivateTab_isNotMarkedAsRead() {
        list.add("https://one.example/", "One")
        val one = list.entries.value.single()
        browserVm.openNewTab("https://example.com/", isPrivate = true)
        launch(url = null)
        openList()
        composeRule.onNodeWithTag("reading_item_${one.id}").performClick()
        assertEquals("https://one.example/", browserVm.uiState.value.activeTab?.url)
        assertEquals(listOf(one), list.entries.value)
    }
}
