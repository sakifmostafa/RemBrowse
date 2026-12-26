package com.rembrowser.rembrowse.ui

import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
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
import org.junit.Assert.assertNull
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

    /** Gives the bar the keyboard in the frame that first shows this tab, as Android does when a page's view goes. */
    private var fallsToTheBarWith: String? = null

    private fun showBar(compact: Boolean = false) = rule.setContent {
        CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
            RemBrowseTheme {
                BrowserTopBar(
                    uiState = bar,
                    compact = compact,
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
        val shownTab = bar.activeTabId
        SideEffect {
            if (shownTab == fallsToTheBarWith) {
                fallsToTheBarWith = null
                barFocus.requestFocus()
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

    /** Asked for by a key, it was selected two frames later: what was typed by then stood before the old address. */
    @Test
    fun theAddressBar_askedForByAKey_isReplacedByWhatIsTypedRightBehindIt() {
        showBar()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.runOnUiThread { barFocus.requestFocus() }
        rule.mainClock.advanceTimeByFrame()
        rule.onNodeWithTag("omnibox_input").performTextInput("m")
        rule.mainClock.advanceTimeByFrame()
        rule.onNodeWithTag("omnibox_input").performTextInput("o")
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals("mo", textOf("omnibox_input"))
    }

    /** In a narrow window the keyboard falls to the bar as a page's view goes, in the frame that shows the new tab. */
    @Test
    fun theAddressBar_ofAnotherTab_hasNothingLeftOfTheOneBefore() {
        showBar(compact = true)
        rule.waitForIdle()
        assertEquals("example.com", textOf("omnibox_input"))
        rule.mainClock.autoAdvance = false
        fallsToTheBarWith = "tab-2"
        rule.runOnUiThread {
            bar = bar.copy(layout = PaneNode.Leaf("tab-2"), tabs = bar.tabs + BrowserTab(id = "tab-2", url = ""), addressBarInput = "")
        }
        rule.waitForIdle() // tells the composition of the change; the clock stands still
        repeat(5) { if (fallsToTheBarWith != null) rule.mainClock.advanceTimeByFrame() }
        assertNull("The new tab is shown", fallsToTheBarWith)
        rule.onNodeWithTag("omnibox_input").performTextInput("k")
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        assertEquals("k", textOf("omnibox_input"))
    }

    /** A page's button can open a tab seconds after it was clicked. */
    @Test
    fun anAddressBeingTyped_goesOnWhereItWas_whenAPageOpensATabInFront() {
        showBar()
        rule.onNodeWithTag("omnibox_input").performClick()
        rule.waitForIdle()
        rule.onNodeWithTag("omnibox_input").performTextInput("moz")
        bar = bar.copy(addressBarInput = "moz")
        rule.waitForIdle()
        bar = bar.copy(layout = PaneNode.Leaf("tab-2"), tabs = bar.tabs + BrowserTab(id = "tab-2", url = "https://popup.example/"))
        rule.waitForIdle()
        rule.onNodeWithTag("omnibox_input").performTextInput("i")
        rule.waitForIdle()
        assertEquals("mozi", textOf("omnibox_input"))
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
