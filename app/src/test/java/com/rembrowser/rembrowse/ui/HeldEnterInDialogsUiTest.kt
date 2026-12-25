package com.rembrowser.rembrowse.ui

import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.onKeyEvent
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.fakes.PhysicalKeyboard
import com.rembrowser.rembrowse.model.BookmarkFolder
import com.rembrowser.rembrowse.model.BookmarkItem
import com.rembrowser.rembrowse.model.CustomSearchEngine
import com.rembrowser.rembrowse.model.PagePrompt
import com.rembrowser.rembrowse.model.PrintPreview
import com.rembrowser.rembrowse.model.ReadingListEntry
import com.rembrowser.rembrowse.ui.components.BookmarksDialog
import com.rembrowser.rembrowse.ui.components.ClearAllSiteDataDialog
import com.rembrowser.rembrowse.ui.components.DeleteFolderDialog
import com.rembrowser.rembrowse.ui.components.LocalSiteIconsEnabled
import com.rembrowser.rembrowse.ui.components.PagePromptDialog
import com.rembrowser.rembrowse.ui.components.PdfPreviewDocument
import com.rembrowser.rembrowse.ui.components.PdfPreviewInfo
import com.rembrowser.rembrowse.ui.components.PrintScreen
import com.rembrowser.rembrowse.ui.components.ReadingListSection
import com.rembrowser.rembrowse.ui.components.SearchEngineDialog
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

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

    private class NoPages : PdfPreviewDocument(File("none.pdf")) {
        override fun open(onOpened: (PdfPreviewInfo?) -> Unit): Request {
            onOpened(null)
            return Request()
        }

        override fun close() = Unit
    }

    /** Enter goes down in the browser's window and opens the question, which gets its repeats and its release. */
    @Test
    fun aKeyPressedBeforeAQuestionOpened_doesNotAnswerIt_andTheNextOneDoes() {
        val keyboard = PhysicalKeyboard(composeRule)
        var question by mutableStateOf<(@Composable () -> Unit)?>(null)
        lateinit var next: @Composable () -> Unit
        show {
            Box(Modifier.size(48.dp).testTag("browser").onKeyEvent { question = next; true }.focusable())
            question?.invoke()
        }
        fun answer(what: String) {
            done += what
            question = null
        }
        val questions = listOf<Pair<String, @Composable () -> Unit>>(
            "of a page" to { PagePromptDialog(PagePrompt.Confirm("p", "t", "Leave this page?", null, { answer("yes") }, { answer("no") }), "a.example") {} },
            "site data" to { ClearAllSiteDataDialog({ answer("clear") }, { answer("keep") }) },
            "a folder" to { DeleteFolderDialog(BookmarkFolder("f", "Boats"), 12, { answer("delete") }, { answer("keep") }) },
            "what to print" to {
                PrintScreen(
                    preview = PrintPreview("t", "none.pdf", "Tide tables", "https://a.example/", serial = 1),
                    onSaveAsPdf = { answer("save").let { true } }, onPrint = {}, onCancel = { answer("cancel") }, openDocument = { NoPages() }
                )
            }
        )
        for ((name, content) in questions) {
            next = content
            composeRule.onNodeWithTag("browser").requestFocus()
            composeRule.waitForIdle()
            keyboard.hold(KeyEvent.KEYCODE_ENTER)
            assertEquals(name, emptyList<String>(), done)
            keyboard.press(KeyEvent.KEYCODE_ENTER)
            assertEquals(name, 1, done.size)
            done.clear()
        }
    }

    @Test
    fun aKeyHeldInAField_goesOnTyping() {
        show { SearchEngineDialog(CustomSearchEngine("", "ab", ""), onSave = { _, _ -> }, onDismiss = {}) }
        hold(Key.Spacebar, on = "search_engine_name")
        composeRule.onNodeWithTag("search_engine_name").assertTextContains("   ", substring = true)
    }
}
