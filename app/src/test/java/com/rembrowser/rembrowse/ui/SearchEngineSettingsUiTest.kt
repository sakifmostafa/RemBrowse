package com.rembrowser.rembrowse.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsSelected
import androidx.activity.ComponentActivity
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.platform.app.InstrumentationRegistry
import android.graphics.Bitmap
import org.junit.Assume.assumeTrue
import org.robolectric.annotation.GraphicsMode
import java.io.File
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.model.BrowserSettings
import com.rembrowser.rembrowse.model.CustomSearchEngine
import com.rembrowser.rembrowse.ui.components.SearchSection
import com.rembrowser.rembrowse.ui.components.SettingsActions
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Settings → Search on a phone: the user's own engines. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h720dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class SearchEngineSettingsUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private var settings by mutableStateOf(BrowserSettings())
    private val saved = mutableListOf<Pair<String, String>>()
    private val removed = mutableListOf<String>()

    private fun show() {
        val actions = SettingsActions(
            onSetThemeMode = {},
            onSetAccent = {},
            onSetSearchEngine = {},
            onSetRestoreTabsOnStartup = {},
            onSetOpenNewTabsNextToCurrent = {},
            onSetDesktopSiteByDefault = {},
            onSetEnhancedPrivacy = {},
            onSetAdBlocker = {},
            onSetAskBeforeDownloading = {},
            onSaveSearchEngine = { _, name, address -> saved += name to address },
            onRemoveSearchEngine = { removed += it }
        )
        composeRule.setContent {
            RemBrowseTheme {
                Column(modifier = Modifier.verticalScroll(rememberScrollState())) { SearchSection(settings, actions) }
            }
        }
    }

    @Test
    fun addingSaysWhatIsWrongUnderTheFieldThenSaves() {
        show()
        composeRule.onNodeWithTag("search_engine_add").performScrollTo().performClick()
        composeRule.onNodeWithTag("search_engine_name").performTextInput("Mine")
        composeRule.onNodeWithTag("search_engine_address").performTextInput("http://find.example/?q=%s")
        composeRule.onNodeWithTag("search_engine_save").performClick()

        composeRule.onNodeWithText("Use https://.", substring = true).assertIsDisplayed()
        assertEquals(emptyList<Pair<String, String>>(), saved)

        composeRule.onNodeWithTag("search_engine_address").performTextReplacement("https://find.example/?q=%s")
        composeRule.onNodeWithTag("search_engine_save").performClick()
        assertEquals(listOf("Mine" to "https://find.example/?q=%s"), saved)
    }

    @Test
    fun anOwnEngineIsChosenAndRemovedFromItsRow() {
        settings = BrowserSettings(
            customSearchEngines = listOf(CustomSearchEngine("e1", "Mine", "https://find.example/?q=%s")),
            customSearchEngineId = "e1"
        )
        show()
        composeRule.onNodeWithTag("search_engine_e1").performScrollTo().assertIsSelected()
        composeRule.onNodeWithTag("search_engine_remove_e1", useUnmergedTree = true).performClick()
        assertEquals(listOf("e1"), removed)
    }

    /** `-Prembrowse.screenshots=<dir>` renders the section and the dialog with its messages. */
    @Test
    fun snapshots() {
        val dir = System.getProperty("rembrowse.screenshots")?.let(::File)
        assumeTrue(dir != null)
        settings = BrowserSettings(
            customSearchEngines = listOf(
                CustomSearchEngine("e1", "A search engine with a long name", "https://find.example/?q=%s")
            ),
            customSearchEngineId = "e1"
        )
        show()
        fun save(name: String) {
            composeRule.waitForIdle()
            val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            File(dir!!.apply { mkdirs() }, "$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
        }
        save("search-phone")
        composeRule.onNodeWithTag("search_engine_add").performScrollTo().performClick()
        composeRule.onNodeWithTag("search_engine_save").performClick()
        save("search-phone-dialog")
    }
}
