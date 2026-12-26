package com.rembrowser.rembrowse.ui

import android.view.KeyEvent
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.BrowserKeys
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
import com.rembrowser.rembrowse.fakes.PhysicalKeyboard
import com.rembrowser.rembrowse.model.BookmarkItem
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.asLine
import com.rembrowser.rembrowse.model.workspacesFrom
import com.rembrowser.rembrowse.ui.components.LocalSiteIconsEnabled
import com.rembrowser.rembrowse.ui.components.WorkspaceEdit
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
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers
import org.robolectric.util.ReflectionHelpers.ClassParameter

/**
 * Enter held on a command of the palette. It runs as the key goes down; the repeats and the release
 * go to whatever window is in front by then, a question the command asks or the browser's own with
 * the page in it, and count for a press in neither. A state is written as in WorkspacesTest.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi-keysexposed-qwerty")
class HeldEnterFromPaletteUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val chrome = BrowserChromeState()
    private val engine = FakeBrowserEngine()
    private lateinit var browserVm: BrowserViewModel
    private lateinit var keyboard: PhysicalKeyboard

    @After
    fun tearDown() {
        uiScope.cancel()
    }

    private fun launch(line: String) {
        val written = workspacesFrom(line)
        browserVm = BrowserViewModel(
            engine,
            FakeBrowserStateRepository(
                PersistedBrowserState(
                    tabs = written.tabs.map { it.copy(url = "https://${it.id}.example/", title = "Page ${it.id}") },
                    paneTabIds = written.paneTabIds,
                    layout = written.layout,
                    tabGroups = written.tabGroups,
                    bookmarks = listOf(BookmarkItem("saved", "Saved", "https://saved.example/")),
                    workspaces = written.workspaces,
                    workspaceId = written.workspaceId,
                    otherPanes = written.otherPanes
                )
            )
        )
        keyboard = PhysicalKeyboard(composeRule, BrowserKeys(browserVm, chrome))
        val extVm = ExtensionsViewModel(FakeExtensionManager(), FakeAmoApiClient(), uiScope)
        val downloadsVm = DownloadsViewModel(FakeDownloadStorage(), FakeDownloadHistoryStore(emptyList()), uiScope, Dispatchers.Unconfined)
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

    private val line get() = browserVm.uiState.value.asLine()

    private fun node(tag: String) = composeRule.onNodeWithTag(tag)

    /** Opens the palette, goes to the command [id] among what it finds for [typed], and holds Enter on it. */
    private fun holdEnterOn(id: String, typed: String) {
        composeRule.runOnUiThread { chrome.showCommandPalette = true }
        composeRule.waitForIdle()
        node("command_palette_input").performTextInput(typed)
        composeRule.waitForIdle()
        while (!node("palette_$id").fetchSemanticsNode().config[SemanticsProperties.Selected]) keyboard.press(KeyEvent.KEYCODE_DPAD_DOWN)
        keyboard.passedOn.clear()
        keyboard.hold(KeyEvent.KEYCODE_ENTER)
        node("command_palette").assertDoesNotExist()
    }

    /** Puts every window in touch mode, as a finger does, or out of it, as the next key does. */
    private fun touchMode(on: Boolean) {
        composeRule.runOnUiThread {
            WindowInspector.getGlobalWindowViews().forEach {
                ReflectionHelpers.callInstanceMethod<Boolean>(it.parent, "ensureTouchModeLocally", ClassParameter.from(Boolean::class.java, on))
            }
        }
        composeRule.waitForIdle()
    }

    /** After a tap no button has the keyboard. The next key gave it to the first one, and Enter once more deleted. */
    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi-keysexposed-qwerty", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun onDelete_afterATap_theNextKeyFindsCancel() {
        launch(">a! b | c! d")
        composeRule.runOnUiThread { chrome.workspaceEdit = WorkspaceEdit.Delete(browserVm.uiState.value.workspaceId) }
        composeRule.waitForIdle()
        touchMode(true)
        node("delete_workspace_cancel").assertIsNotFocused()

        touchMode(false)
        node("delete_workspace_confirm").assertIsNotFocused()
        node("delete_workspace_cancel").assertIsFocused()
    }

    /** With large text the buttons of the question stand one above the other, the one that deletes on top. */
    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi-keysexposed-qwerty", fontScale = 2f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun onDelete_itOnlyAsks_andAnotherEnterCancels() {
        launch(">a! b | c! d")
        holdEnterOn("workspace_delete", "delete workspace")
        node("delete_workspace_dialog").assertIsDisplayed()
        node("delete_workspace_cancel").assertIsFocused()
        fun top(tag: String) = node(tag).fetchSemanticsNode().positionInRoot.y
        assertTrue(top("delete_workspace_confirm") < top("delete_workspace_cancel"))
        assertEquals(">a! b | c! d", line)
        keyboard.press(KeyEvent.KEYCODE_ENTER)
        node("delete_workspace_dialog").assertDoesNotExist()
        assertEquals(">a! b | c! d", line)
    }

    @Test
    fun onWhatAsksForANameOrAnIcon_itDoesNotAnswer() {
        launch(">a w:b! | c! d")
        val before = browserVm.uiState.value
        for ((command, typed, dialog) in listOf(
            Triple("workspace_new", "new workspace", "workspace_dialog"),
            Triple("workspace_rename", "rename workspace", "workspace_dialog"),
            Triple("workspace_icon", "change icon", "workspace_dialog"),
            Triple("group_new", "new group", "group_editor"),
            Triple("group_rename", "rename group", "group_editor"),
            Triple("group_colour", "change colour", "group_editor")
        )) {
            holdEnterOn(command, typed)
            node(dialog).assertIsDisplayed()
            assertEquals(command, before, browserVm.uiState.value)
            assertEquals(command, emptyList<String>(), keyboard.passedOn)
            composeRule.onNodeWithText("Cancel").performClick()
            composeRule.waitForIdle()
        }
    }

    @Test
    fun onWhatOpensAWindow_itPressesNothingThere() {
        launch(">a! b")
        holdEnterOn("bookmarks", "bookmarks")
        node("bookmarks_dialog").assertIsDisplayed()
        composeRule.runOnUiThread { chrome.closeBookmarks() }

        // Its field starts with the page's address, which Enter would open again
        val opened = engine.sessions.getValue("a").loadedUrls.toList()
        holdEnterOn("go_to_address", "go to address")
        node("go_to_address").assertIsDisplayed()
        assertEquals(opened, engine.sessions.getValue("a").loadedUrls)
        keyboard.press(KeyEvent.KEYCODE_ENTER)
        node("go_to_address").assertDoesNotExist()
        assertEquals(opened + "https://a.example/", engine.sessions.getValue("a").loadedUrls)
    }

    @Test
    fun onWhatAsksNothing_itIsDoneOnce_andThePageDoesNotHearOfIt() {
        launch(">a! b | c! d")
        holdEnterOn("workspace_next", "next workspace")
        assertEquals("a! b | >c! d", line)
        assertEquals(emptyList<String>(), keyboard.passedOn)
        keyboard.press(KeyEvent.KEYCODE_ENTER)
        assertEquals("The next one is the page's", listOf("down", "up"), keyboard.passedOn)
    }
}
