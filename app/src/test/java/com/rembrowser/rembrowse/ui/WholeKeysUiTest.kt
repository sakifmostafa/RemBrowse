package com.rembrowser.rembrowse.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsNode
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isPopup
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.toSize
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.fakes.InterfaceBrowser
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.util.BrowserShortcut
import com.rembrowser.rembrowse.util.keys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Whatever keys somebody chose, and however large the text is, a row that names them names them
 * whole. Cut short they were other keys: Ctrl+Alt+Shift+B for Ctrl+Alt+Shift+Backspace. The text
 * layouts themselves are asked.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
// Text measured as on a device
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi-qwerty")
class WholeKeysUiTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    /** The longest with each of what can be held, and others that end differently. */
    private val longest = listOf(
        "Ctrl+Alt+Shift+Numpad Enter", "Ctrl+Alt+Shift+Numpad Minus", "Ctrl+Alt+Shift+Backspace", "Ctrl+Alt+Shift+Page Down",
        "Ctrl+Alt+Shift+M", "Ctrl+Alt+Shift+\\", "Ctrl+Alt+Backspace", "Ctrl+Alt+Numpad Enter", "Ctrl+Shift+Backspace",
        "Alt+Shift+Numpad *", "Ctrl+Shift+W", "Ctrl+Page Down", "Alt+Backspace", "Shift+F12", "F5"
    )

    private fun node(tag: String) = composeRule.onNodeWithTag(tag)

    /**
     * Has each of [rows], a command and the tag of its row, name each of the [longest] keys in turn,
     * with text at each of [sizes]. [open] opens what the rows are in.
     */
    private fun assertKeysAreWhole(
        vararg rows: Pair<BrowserShortcut, String>,
        sizes: List<Float> = listOf(1f, 1.3f, 2f),
        row: (tag: String) -> SemanticsNodeInteraction = { composeRule.onNodeWithTag(it, useUnmergedTree = true) },
        eachTurn: (size: Float, turn: Int) -> Unit = { _, _ -> },
        open: InterfaceBrowser.() -> Unit
    ) {
        for (size in sizes) {
            RuntimeEnvironment.setFontScale(size)
            val shortcuts = Shortcuts()
            val app = InterfaceBrowser(shortcuts = shortcuts)
            try {
                app.browser.navigatePane(0, "https://example.com/")
                app.show()
                composeRule.waitForIdle()
                app.open()
                composeRule.waitForIdle()
                for (turn in longest.indices) {
                    fun keysOf(index: Int) = longest[(index + turn) % longest.size]
                    composeRule.runOnUiThread {
                        shortcuts.useStandardKeys()
                        rows.forEachIndexed { index, (shortcut, _) -> shortcuts.choose(shortcut, keys(keysOf(index))) }
                    }
                    composeRule.waitForIdle()
                    rows.forEachIndexed { index, (_, tag) ->
                        assertWhole("$tag, text at ${(size * 100).toInt()}%", row(tag).fetchSemanticsNode(), keysOf(index))
                    }
                    eachTurn(size, turn)
                }
            } finally {
                app.close()
            }
        }
    }

    /** That [row] says a name and [keys], each whole and beside or below the other, the lines ending where they may. */
    private fun assertWhole(place: String, row: SemanticsNode, keys: String) {
        val parts = row.below().filter { it.said != null || it.config.getOrNull(SemanticsProperties.TestTag) == "menu_tick" }.toList()
        val texts = parts.filter { it.said != null }
        assertEquals("$place names", keys, texts.drop(1).joinToString("+") { it.said!! })
        texts.forEachIndexed { index, text ->
            val layout = text.layout()
            val all = layout.layoutInput.text.text
            val lines = (0 until layout.lineCount).map { all.substring(layout.getLineStart(it), layout.getLineEnd(it)) }
            val seen = "$place, $keys: $lines"
            assertEquals(seen, all, lines.joinToString(""))
            for (line in lines.indices) {
                assertFalse("$seen, cut", layout.isLineEllipsized(line))
                assertTrue("$seen, cut", layout.getLineRight(line) - layout.getLineLeft(line) <= text.size.width + 0.5f)
                assertTrue("$seen, cut", layout.getLineBottom(line) <= text.size.height + 0.5f)
            }
            // The name between words, the keys between keys
            for (line in lines.dropLast(1)) assertTrue(seen, line.trimEnd('\u200B').last() == if (index == 0) ' ' else '+')
        }
        // Without room it would be there all the same, nothing wide
        val tick = parts.firstOrNull { it.said == null }?.size
        assertTrue("$place, $keys: a tick of $tick", tick == null || tick.width > 0 && tick.width == tick.height)
        val places = parts.map { it.place }
        val inside = row.place
        for (part in places) {
            assertTrue("$place, $keys: $part is in $inside", part.left >= inside.left && part.right <= inside.right)
            assertTrue("$place, $keys: $part is in $inside", part.top >= inside.top && part.bottom <= inside.bottom)
            for (other in places) assertTrue("$place, $keys: $part and $other", part === other || !part.overlaps(other))
        }
    }

    private fun SemanticsNode.below(): Sequence<SemanticsNode> = children.asSequence().flatMap { sequenceOf(it) + it.below() }
    private val SemanticsNode.said get() = config.getOrNull(SemanticsProperties.Text)?.joinToString("") { it.text }

    /** Where it is, the part that is scrolled out of sight or cut off by what it is in included. */
    private val SemanticsNode.place get() = Rect(positionInRoot, size.toSize())

    private fun SemanticsNode.layout(): TextLayoutResult {
        val results = mutableListOf<TextLayoutResult>()
        composeRule.runOnUiThread { config[SemanticsActions.GetTextLayoutResult].action!!.invoke(results) }
        return results.single()
    }

    private fun SemanticsNodeInteraction.rightClick(at: Offset? = null) = performMouseInput {
        moveTo(at ?: center)
        press(MouseButton.Secondary)
        release(MouseButton.Secondary)
    }

    /** From 150% on More leaves the keys out. */
    private val sizesWithKeysInMore = listOf(1f, 1.3f, 1.45f)

    private val rowsOfMore = arrayOf(
        BrowserShortcut.NEW_TAB to "menu_new_tab",
        BrowserShortcut.NEW_PRIVATE_TAB to "menu_new_private_tab",
        BrowserShortcut.NEW_TERMINAL to "menu_new_terminal",
        BrowserShortcut.REOPEN_CLOSED_TAB to "menu_reopen_closed_tab",
        BrowserShortcut.COMMAND_PALETTE to "menu_command_palette",
        BrowserShortcut.FIND_IN_PAGE to "menu_find_in_page",
        BrowserShortcut.OPEN_HISTORY to "menu_history",
        BrowserShortcut.OPEN_DOWNLOADS to "menu_downloads",
        BrowserShortcut.OPEN_SETTINGS to "menu_settings"
    )

    @Test
    fun more() = assertKeysAreWhole(*rowsOfMore, sizes = sizesWithKeysInMore) { node("more_button").performClick() }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi-qwerty")
    fun more_onAPhone() = assertKeysAreWhole(*rowsOfMore, sizes = sizesWithKeysInMore) { node("more_button").performClick() }

    /** The keys' second lines make some rows taller. Between two rows More would look complete, with Settings out of sight. */
    @Test
    fun more_stillEndsInTheMiddleOfARow() {
        var turns = 0
        assertKeysAreWhole(*rowsOfMore, sizes = sizesWithKeysInMore, eachTurn = { size, turn ->
            val shares = composeRule.onAllNodes(hasClickAction() and hasAnyAncestor(isPopup())).fetchSemanticsNodes()
                .filter { it.config.getOrNull(SemanticsProperties.TestTag)?.startsWith("menu_") == true }
                .map { it.boundsInRoot.height / it.size.height }
            val cut = shares.filter { it > 0f && it < 1f }
            assertTrue("Text at $size, turn $turn: $shares", cut.size == 1 && cut.single() in 0.3f..0.75f)
            turns++
        }) { node("more_button").performClick() }
        assertEquals(sizesWithKeysInMore.size * longest.size, turns)
    }

    private val rowsOfPageTools = arrayOf(
        BrowserShortcut.PRINT to "menu_print",
        BrowserShortcut.SCREENSHOT to "menu_screenshot",
        BrowserShortcut.DEV_TOOLS to "menu_dev_tools"
    )

    private fun openPageTools() {
        node("more_button").performClick()
        node("menu_page_tools").performScrollTo().performClick()
    }

    @Test
    fun pageTools() = assertKeysAreWhole(*rowsOfPageTools, sizes = sizesWithKeysInMore) { openPageTools() }

    /** The tick stands after the keys of the developer tools, and takes of their room. */
    @Test
    fun pageTools_whileTheDeveloperToolsAreOpen() = assertKeysAreWhole(*rowsOfPageTools, sizes = sizesWithKeysInMore) {
        composeRule.runOnUiThread { devTools.show(browser.uiState.value.activeTabId!!) }
        composeRule.waitForIdle()
        openPageTools()
        composeRule.onNode(hasTestTag("menu_tick") and hasAnyAncestor(hasTestTag("menu_dev_tools")), useUnmergedTree = true).assertExists()
    }

    @Test
    fun splitMenu() = assertKeysAreWhole(
        BrowserShortcut.LAYOUT_SIDE_BY_SIDE to "layout_1x2",
        BrowserShortcut.LAYOUT_STACKED to "layout_2x1",
        BrowserShortcut.LAYOUT_GRID to "layout_2x2",
        BrowserShortcut.LAYOUT_ONE_AND_TWO to "layout_1_2"
    ) { node("split_button").performClick() }

    @Test
    fun splitMenu_inASplit() = assertKeysAreWhole(BrowserShortcut.TOGGLE_SPLIT_VIEW to "layout_1x1") {
        composeRule.runOnUiThread { browser.setLayoutMode(LayoutMode.SPLIT_1X2) }
        node("split_button").performClick()
    }

    @Test
    fun aTabsMenu() {
        lateinit var tab: String
        assertKeysAreWhole(
            BrowserShortcut.CLOSE_TAB to "tab_bar_close_",
            BrowserShortcut.REOPEN_CLOSED_TAB to "tab_bar_reopen_",
            row = { composeRule.onNodeWithTag(it + tab, useUnmergedTree = true) }
        ) {
            tab = browser.uiState.value.activeTabId!!
            node("tab_bar_item_$tab").rightClick()
        }
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi-qwerty")
    fun aTabsMenu_inAPhonesSwitcher() {
        lateinit var tab: String
        assertKeysAreWhole(
            BrowserShortcut.CLOSE_TAB to "switcher_menu_close_",
            BrowserShortcut.REOPEN_CLOSED_TAB to "switcher_menu_reopen_",
            row = { composeRule.onNodeWithTag(it + tab, useUnmergedTree = true) }
        ) {
            tab = browser.uiState.value.activeTabId!!
            composeRule.runOnUiThread { chrome.showTabSwitcher = true }
            node("switcher_tab_$tab").performTouchInput { longClick() }
        }
    }

    @Test
    fun theRailsEmptyPart() = assertKeysAreWhole(
        BrowserShortcut.NEW_TAB to "empty_menu_new_tab",
        BrowserShortcut.REOPEN_CLOSED_TAB to "empty_menu_reopen"
    ) {
        val rail = node("tab_rail").fetchSemanticsNode().boundsInRoot
        val button = node("new_tab_button").fetchSemanticsNode().boundsInRoot
        composeRule.onNode(isRoot() and hasAnyDescendant(hasTestTag("tab_rail")))
            .rightClick(at = Offset(rail.center.x, (button.bottom + rail.bottom) / 2))
    }

    @Test
    fun thePagesMenu() = assertKeysAreWhole(
        BrowserShortcut.BACK to "page_menu_back",
        BrowserShortcut.FORWARD to "page_menu_forward",
        BrowserShortcut.RELOAD to "page_menu_reload",
        BrowserShortcut.TOGGLE_BOOKMARK to "page_menu_bookmark",
        BrowserShortcut.FIND_IN_PAGE to "page_menu_find_in_page",
        BrowserShortcut.PRINT to "page_menu_print",
        BrowserShortcut.SCREENSHOT to "page_menu_screenshot"
    ) { composeRule.runOnUiThread { engine.sessions.getValue(browser.uiState.value.activeTabId!!).simulateContextMenu() } }

    @Test
    fun aTooltip() = assertKeysAreWhole(
        BrowserShortcut.HOME to "home_button",
        row = { composeRule.onNode(isPopup(), useUnmergedTree = true) }
    ) {
        node("home_button").performMouseInput { moveTo(center) }
        // Well inside the 1.5s a plain tooltip stays up
        composeRule.mainClock.advanceTimeBy(300)
    }

    private val rowsOfThePalette = arrayOf(
        BrowserShortcut.FOCUS_ADDRESS_BAR to "palette_search",
        BrowserShortcut.TOGGLE_SPLIT_VIEW to "palette_split_view",
        BrowserShortcut.NEW_PRIVATE_TAB to "palette_new_private_tab",
        BrowserShortcut.NEW_TERMINAL to "palette_new_terminal",
        BrowserShortcut.REOPEN_CLOSED_TAB to "palette_reopen_closed_tab",
        BrowserShortcut.SCREENSHOT to "palette_screenshot",
        BrowserShortcut.OPEN_DOWNLOADS to "palette_downloads",
        BrowserShortcut.OPEN_SETTINGS to "palette_settings"
    )

    private fun rowOfThePalette(tag: String): SemanticsNodeInteraction {
        composeRule.onNode(hasScrollToNodeAction() and hasAnyAncestor(hasTestTag("command_palette"))).performScrollToNode(hasTestTag(tag))
        return composeRule.onNodeWithTag(tag, useUnmergedTree = true)
    }

    private fun openPalette(app: InterfaceBrowser) = composeRule.runOnUiThread {
        // Some tab to reopen
        app.browser.openNewTab("https://closed.example/")
        app.browser.closeTab(app.browser.uiState.value.activeTabId!!)
        app.chrome.showCommandPalette = true
    }

    @Test
    fun thePalette() = assertKeysAreWhole(*rowsOfThePalette, row = ::rowOfThePalette, open = ::openPalette)

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi-qwerty")
    fun thePalette_onAPhone() = assertKeysAreWhole(*rowsOfThePalette, row = ::rowOfThePalette, open = ::openPalette)
}
