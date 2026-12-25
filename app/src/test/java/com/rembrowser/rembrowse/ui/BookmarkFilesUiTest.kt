package com.rembrowser.rembrowse.ui

import android.graphics.Bitmap
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rembrowser.rembrowse.ui.components.BookmarkFiles
import com.rembrowser.rembrowse.ui.components.BookmarksDialog
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Import and export in the bookmarks list, on a phone. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h720dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class BookmarkFilesUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private var imports = 0

    @Test
    fun theListOffersImport_andExportOnceThereIsSomething_andSaysWhatHappened() {
        composeRule.setContent {
            RemBrowseTheme {
                BookmarksDialog(
                    bookmarks = emptyList(),
                    onOpenBookmark = {},
                    onRemoveBookmark = {},
                    onDismiss = {},
                    files = BookmarkFiles(
                        import = { imports++ },
                        export = {},
                        message = "Added 12 bookmarks. Skipped 3 already bookmarked.",
                        clearMessage = {}
                    )
                )
            }
        }
        composeRule.onNodeWithText("Added 12 bookmarks.", substring = true).assertIsDisplayed()
        composeRule.onNodeWithTag("bookmarks_files").performClick()
        composeRule.onNodeWithTag("bookmarks_export").assertIsNotEnabled()
        System.getProperty("rembrowse.screenshots")?.let { dir ->
            composeRule.waitForIdle()
            val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            File(File(dir).apply { mkdirs() }, "bookmarks-files.png").outputStream()
                .use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        composeRule.onNodeWithTag("bookmarks_import").performClick()
        assertEquals(1, imports)
    }
}
