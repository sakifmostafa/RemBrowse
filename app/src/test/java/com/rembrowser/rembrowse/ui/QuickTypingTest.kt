package com.rembrowser.rembrowse.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.BrowserUiState
import com.rembrowser.rembrowse.model.ExtensionsTab
import com.rembrowser.rembrowse.model.ExtensionsUiState
import com.rembrowser.rembrowse.model.PaneNode
import com.rembrowser.rembrowse.ui.components.BrowserTopBar
import com.rembrowser.rembrowse.ui.components.ExtensionsPanel
import com.rembrowser.rembrowse.ui.components.ExtensionsPanelActions
import com.rembrowser.rembrowse.ui.components.LocalSiteIconsEnabled
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Fields whose text the view model keeps as well. What it was told comes back to the field a frame
 * or more later, on a slow device after the next letters have been typed. The tests hand each
 * answer back late by themselves.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
class QuickTypingTest {

    @get:Rule
    val rule = createComposeRule()

    private fun textOf(tag: String): String =
        rule.onNodeWithTag(tag).fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    /** Types [word] into the field [tag], each answer in [told] coming back through [answer] two letters late. */
    private fun type(word: String, tag: String, told: List<String>, answer: (String) -> Unit) {
        word.forEachIndexed { i, letter ->
            rule.onNodeWithTag(tag).performTextInput(letter.toString())
            rule.waitForIdle()
            assertEquals("Told at once", word.take(i + 1), told.last())
            if (i >= 2) answer(told[told.lastIndex - 2])
            rule.waitForIdle()
        }
        assertEquals(word, textOf(tag))
        told.takeLast(2).forEach {
            answer(it)
            rule.waitForIdle()
            assertEquals(word, textOf(tag))
        }
    }

    private var bar by mutableStateOf(
        BrowserUiState(
            layout = PaneNode.Leaf("tab-1"),
            tabs = listOf(BrowserTab(id = "tab-1", url = "https://example.com/page")),
            addressBarInput = "https://example.com/page"
        )
    )
    private val toldByBar = mutableListOf<String>()
    private val barFocus = FocusRequester()

    private fun showBar() = rule.setContent {
        CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
            RemBrowseTheme {
                BrowserTopBar(
                    uiState = bar,
                    compact = false,
                    installedExtensions = emptyList(),
                    addressBarFocusRequester = barFocus,
                    onAddressBarChange = { toldByBar += it },
                    onAddressBarFocusChange = { bar = bar.copy(isAddressBarFocused = it) },
                    onSubmitAddressBar = {},
                    onLeaveAddressBar = {},
                    onBack = {},
                    onForward = {},
                    onReloadOrStop = {},
                    onToggleBookmark = {},
                    onToggleDesktopMode = {},
                    onSelectLayout = {},
                    onSplit = {},
                    onSwapPanes = {},
                    onSetSplitPreset = {},
                    onClosePane = {},
                    onNewTab = {},
                    onCloseActiveTab = {},
                    onOpenTabSwitcher = {},
                    onOpenCommandPalette = {},
                    onOpenBookmarks = {},
                    onOpenDownloads = {},
                    onOpenHistory = {},
                    onFindInPage = {},
                    onOpenExtensions = {},
                    onOpenSettings = {},
                    onTriggerExtensionAction = {}
                )
            }
        }
    }

    @Test
    fun theAddressBar_keepsLettersTypedBeforeTheAnswerToTheOnesBefore() {
        showBar()
        // Focus selects the address, so the first letter takes its place
        rule.onNodeWithTag("omnibox_input").performClick()
        rule.waitForIdle()
        type("mozilla.org", "omnibox_input", toldByBar) { bar = bar.copy(addressBarInput = it) }
    }

    @Test
    fun theAddressBar_tellsOfALetterTakenBackBeforeTheAnswerToIt() {
        showBar()
        rule.onNodeWithTag("omnibox_input").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("omnibox_input").performTextInput("a")
        bar = bar.copy(addressBarInput = "a")
        rule.waitForIdle()

        rule.onNodeWithTag("omnibox_input").performTextInput("b")
        rule.waitForIdle()
        rule.onNodeWithTag("omnibox_input").performTextReplacement("a")
        rule.waitForIdle()
        assertEquals("Enter would go to it", "a", toldByBar.last())
    }

    @Test
    fun theAddressBar_takesTheTabsAddressAgainOnceItIsLeft() {
        showBar()
        rule.onNodeWithTag("omnibox_input").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("omnibox_input").performTextInput("moz")
        rule.waitForIdle()

        bar = bar.copy(isAddressBarFocused = false, addressBarInput = "https://example.com/next")
        rule.waitForIdle()
        assertEquals("https://example.com/next", textOf("omnibox_input"))
    }

    @Test
    fun theAddonSearch_keepsLettersTypedBeforeTheAnswerToTheOnesBefore() {
        var panel by mutableStateOf(ExtensionsUiState(selectedTab = ExtensionsTab.DISCOVER_AMO, searchQuery = "blo"))
        val told = mutableListOf<String>()
        rule.setContent {
            CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
                RemBrowseTheme {
                    ExtensionsPanel(
                        uiState = panel,
                        actions = ExtensionsPanelActions(
                            onSelectTab = {},
                            onSearchQueryChange = { told += it },
                            onSubmitSearch = {},
                            onInstallAddon = {},
                            onInstallUri = {},
                            onPickLocalXpi = {},
                            onSetEnabled = { _, _ -> },
                            onUninstall = {},
                            onOpenAction = {},
                            onClearMessages = {}
                        )
                    )
                }
            }
        }
        assertEquals("What was searched for last", "blo", textOf("extensions_search"))
        rule.onNodeWithTag("extensions_search").performTextReplacement("")
        rule.waitForIdle()
        type("bitwarden", "extensions_search", told) { panel = panel.copy(searchQuery = it) }
    }
}
