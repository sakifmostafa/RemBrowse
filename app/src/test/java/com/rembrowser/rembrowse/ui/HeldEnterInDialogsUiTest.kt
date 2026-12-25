package com.rembrowser.rembrowse.ui

import androidx.activity.ComponentActivity
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.requestFocus
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.model.BookmarkItem
import com.rembrowser.rembrowse.model.CustomSearchEngine
import com.rembrowser.rembrowse.model.ReadingListEntry
import com.rembrowser.rembrowse.ui.components.BookmarksDialog
import com.rembrowser.rembrowse.ui.components.LocalSiteIconsEnabled
import com.rembrowser.rembrowse.ui.components.ReadingListSection
import com.rembrowser.rembrowse.ui.components.SearchEngineDialog
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * A key held on a row of a dialog presses the row, once, and none of the buttons in it: by itself
 * the focus would go on to the first of them, which the next repeat and letting go then click. A
 * dialog is a window of its own, so what the screen does against it doesn't reach there.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class HeldEnterInDialogsUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private lateinit var inputModes: InputModeManager
    private val done = mutableListOf<String>()

    private fun show(dialog: @Composable () -> Unit) {
        composeRule.setContent {
            inputModes = LocalInputModeManager.current
            CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
                RemBrowseTheme { dialog() }
            }
        }
        composeRule.runOnIdle { inputModes.requestInputMode(InputMode.Keyboard) }
    }

    private fun hold(key: Key, on: String) {
        composeRule.onNodeWithTag(on).requestFocus()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag(on).performKeyInput {
            keyDown(key)
            // With its repeats
            advanceEventTime(1200)
            keyUp(key)
        }
        composeRule.waitForIdle()
    }

    @Test
    fun onABookmark_opensIt_andDoesNotRemoveIt() {
        show {
            BookmarksDialog(
                bookmarks = (1..3).map { BookmarkItem("b$it", "Saved $it", "https://saved$it.example/") },
                onOpenBookmark = { done += "open $it" },
                onRemoveBookmark = { done += "remove $it" },
                onDismiss = {}
            )
        }
        hold(Key.Enter, on = "bookmark_item_b2")
        assertEquals(listOf("open https://saved2.example/"), done)
        composeRule.onNodeWithTag("bookmark_item_b2").assertIsFocused()
    }

    @Test
    fun onAPageToRead_opensIt_andDoesNotMarkIt() {
        show {
            BookmarksDialog(
                bookmarks = emptyList(),
                onOpenBookmark = {},
                onRemoveBookmark = {},
                onDismiss = {},
                showReadingListFirst = true,
                readingList = ReadingListSection(
                    entries = (1..3).map { ReadingListEntry("r$it", "https://read$it.example/", "Read $it", 0L) },
                    onOpen = { done += "open ${it.id}" },
                    onOpenInNewTab = {},
                    onSetRead = { id, _ -> done += "mark $id" },
                    onRemove = { done += "remove $it" }
                )
            )
        }
        hold(Key.Enter, on = "reading_item_r2")
        assertEquals(listOf("open r2"), done)
    }

    @Test
    fun aKeyHeldInAField_goesOnTyping() {
        show { SearchEngineDialog(CustomSearchEngine("", "ab", ""), onSave = { _, _ -> }, onDismiss = {}) }
        hold(Key.Spacebar, on = "search_engine_name")
        composeRule.onNodeWithTag("search_engine_name").assertTextContains("   ", substring = true)
    }
}
