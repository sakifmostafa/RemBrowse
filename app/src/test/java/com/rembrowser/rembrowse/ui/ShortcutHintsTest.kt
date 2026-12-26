package com.rembrowser.rembrowse.ui

import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToNodeAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.fakes.InterfaceBrowser
import com.rembrowser.rembrowse.model.SshHost
import com.rembrowser.rembrowse.model.TerminalTarget
import com.rembrowser.rembrowse.terminal.TerminalStatus
import com.rembrowser.rembrowse.util.BrowserShortcut
import com.rembrowser.rembrowse.util.keys
import java.io.File
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLooper

/**
 * The keys that menus, the palette, tooltips and descriptions name are the ones of now. Written out
 * by hand, they would go on naming keys that somebody has given to another command.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi-qwerty")
class ShortcutHintsTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val shortcuts = Shortcuts()
    private val app by lazy { InterfaceBrowser(shortcuts = shortcuts) }

    @After
    fun tearDown() = app.close()

    /** Keys that press no command, so that nobody can change them, in the texts of these files. */
    private val fixed = mapOf(
        // The address field's own menu
        "BrowserTopBar.kt" to listOf("Ctrl+X", "Ctrl+C", "Ctrl+V", "Ctrl+A"),
        "FindInPageBar.kt" to listOf("Previous match (Shift+Enter)"),
        // Copy and paste belong to the terminal itself
        "TerminalPage.kt" to listOf("Ctrl+C", "Ctrl+V", "Ctrl+Shift+V"),
        "TerminalSettings.kt" to listOf(
            "Ctrl+V pastes", "Turn this off to send Ctrl+V to the program instead, for vim's block selection or nano's ",
            "next page. Ctrl+Shift+V and Shift+Insert always paste."
        ),
        // A word to find the command by, not a hint
        "DevToolsCommands.kt" to listOf("f12"),
        // Which keys can be chosen
        "ShortcutRules.kt" to listOf("Hold \${whatHelps(keys, shortcut)} with it, or use F1 to F12."),
        "ShortcutSettings.kt" to listOf(
            "Hold Ctrl or Alt with another key, or use F1 to F12. Keys that Android keeps for itself never get here."
        )
    )

    /** Whoever needs a hint takes it from the table, with ShortcutHint or shortcutText. Any other keys belong in [fixed]. */
    @Test
    fun noHint_isWrittenOutByHand() {
        val found = File("src/main/java").walk().filter { it.extension == "kt" }
            .associate { file -> file.name to texts(file.readText()).filter { KEYS.containsMatchIn(it) } }
            .filterValues { it.isNotEmpty() }
        assertEquals(fixed.toSortedMap().toString(), found.toSortedMap().toString())
    }

    /** All texts in [source], without its comments. */
    private fun texts(source: String): List<String> =
        TOKENS.findAll(source).map { it.value }.filter { it.startsWith('"') }.map { it.trim('"') }.toList()

    @Test
    fun theSearchForHints_findsThem_butNotInComments() {
        val source = """
            /** Ctrl+T opens a tab. */
            val a = "New tab (Ctrl+T)" // or "Alt+T"
            val b = '"'; val c = "Reload \"F5\""
            val d = "Alt + Left"; val e = "F1000, Shiftless, WF5"
        """
        assertEquals(listOf("New tab (Ctrl+T)", "Reload \\\"F5\\", "Alt + Left"), texts(source).filter { KEYS.containsMatchIn(it) })
    }

    private fun open(tag: String) {
        composeRule.onNodeWithTag(tag).performClick()
        composeRule.waitForIdle()
    }

    /** All that can be read or heard on the screen. */
    private fun said(): List<String> =
        composeRule.onAllNodes(SemanticsMatcher("any") { true }, useUnmergedTree = true).fetchSemanticsNodes().flatMap { node ->
            node.config.getOrNull(SemanticsProperties.Text).orEmpty().map { it.text } +
                node.config.getOrNull(SemanticsProperties.ContentDescription).orEmpty()
        }

    /** Goes through what has hints: the start page, the menus and the palette, and tells [look] of each. */
    private fun everywhere(look: (String) -> Unit) {
        app.browser.navigatePane(0, "https://example.com/")
        app.browser.openNewTab()
        app.show()
        composeRule.waitForIdle()
        look("start page")
        open("more_button")
        look("More")
        composeRule.onNodeWithTag("menu_page_tools").performScrollTo()
        open("menu_page_tools")
        look("Page tools")
        composeRule.runOnUiThread { app.chrome.showCommandPalette = true }
        composeRule.waitForIdle()
        look("palette")
    }

    private fun keysNamed() = said().filter { KEYS.containsMatchIn(it) || it == "Ctrl" || it == "Alt" }

    @Test
    fun withoutAnyKeys_nothingNamesAny() {
        for (shortcut in BrowserShortcut.entries) shortcuts.choose(shortcut, null)
        everywhere { place -> assertEquals(place, emptyList<String>(), keysNamed()) }
    }

    /** Otherwise the test above would find nothing because there is nothing. */
    @Test
    fun withTheStandardKeys_allOfThoseNameSome() = everywhere { place -> assertTrue(place, keysNamed().isNotEmpty()) }

    @Test
    fun newKeys_areNamedAtOnce_whereverTheOldOnesWere() {
        val row = { tag: String ->
            composeRule.onAllNodes(hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true).fetchSemanticsNodes()
                .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty().map { text -> text.text } }
        }
        app.browser.navigatePane(0, "https://example.com/")
        app.show()
        composeRule.waitForIdle()
        open("more_button")
        assertEquals(listOf("New tab", "Ctrl+T"), row("menu_new_tab"))
        composeRule.runOnUiThread { shortcuts.choose(BrowserShortcut.NEW_TAB, keys("Ctrl+Alt+M")) }
        composeRule.waitForIdle()
        assertEquals(listOf("New tab", "Ctrl+Alt+M"), row("menu_new_tab"))
        // Keys moved from one command to another
        composeRule.runOnUiThread { shortcuts.choose(BrowserShortcut.OPEN_HISTORY, keys("Ctrl+J")) }
        composeRule.waitForIdle()
        assertEquals(listOf("History", "Ctrl+J"), row("menu_history"))
        assertEquals(listOf("Downloads"), row("menu_downloads"))

        composeRule.runOnUiThread { app.chrome.showCommandPalette = true }
        composeRule.waitForIdle()
        assertEquals(listOf("New tab", "Ctrl", "Alt", "M"), row("palette_new_tab"))
        assertTrue(said().none { it == "Ctrl+T" })
    }

    /** The keys that the row with [tag] names after its command, "" for none. */
    private fun keysIn(tag: String): String {
        val texts = composeRule.onAllNodes(hasAnyAncestor(hasTestTag(tag)), useUnmergedTree = true).fetchSemanticsNodes()
            .flatMap { it.config.getOrNull(SemanticsProperties.Text).orEmpty() }.map { it.text }
        assertTrue("$tag isn't there", texts.isNotEmpty())
        return texts.drop(1).joinToString("+")
    }

    /** That More and the palette name these keys, by the tags of their rows. */
    private fun assertNamed(inMore: Map<String, String>, inPalette: Map<String, String>) {
        open("more_button")
        assertEquals(inMore, inMore.mapValues { keysIn(it.key) })
        composeRule.onNodeWithTag("menu_page_tools").performScrollTo()
        open("menu_page_tools")
        assertEquals("Ctrl+Alt+S", keysIn("menu_screenshot"))
        open("menu_page_tools_back")
        composeRule.onNodeWithTag("menu_command_palette").performScrollTo()
        open("menu_command_palette")
        val list = composeRule.onNode(hasScrollToNodeAction() and hasAnyAncestor(hasTestTag("command_palette")))
        assertEquals(inPalette, inPalette.mapValues { (tag, _) ->
            list.performScrollToNode(hasTestTag(tag))
            keysIn(tag)
        })
        composeRule.runOnUiThread { app.chrome.showCommandPalette = false }
        composeRule.waitForIdle()
    }

    private fun assertAPagesKeysAreNamed() = assertNamed(
        inMore = mapOf(
            "menu_new_tab" to "Ctrl+T", "menu_new_private_tab" to "Ctrl+Shift+N", "menu_new_terminal" to "Ctrl+Shift+T",
            "menu_command_palette" to "Ctrl+K", "menu_history" to "Ctrl+H", "menu_downloads" to "Ctrl+J", "menu_settings" to "Ctrl+,"
        ),
        inPalette = mapOf(
            "palette_split_view" to "Ctrl+\\", "palette_new_tab" to "Ctrl+T", "palette_new_private_tab" to "Ctrl+Shift+N",
            "palette_close_tab" to "Ctrl+W", "palette_history" to "Ctrl+H", "palette_settings" to "Ctrl+,"
        )
    )

    /** In a terminal Ctrl+Shift+N opens an ordinary tab, and Ctrl+H is the shell's. */
    private fun assertATerminalsKeysAreNamed() = assertNamed(
        inMore = mapOf(
            "menu_new_tab" to "Ctrl+T", "menu_new_private_tab" to "", "menu_new_terminal" to "Ctrl+Shift+T",
            "menu_command_palette" to "Ctrl+Shift+K", "menu_history" to "", "menu_downloads" to "", "menu_settings" to "Ctrl+Shift+,"
        ),
        inPalette = mapOf(
            "palette_split_view" to "Ctrl+Shift+\\", "palette_new_tab" to "Ctrl+T", "palette_new_private_tab" to "",
            "palette_close_tab" to "Ctrl+W", "palette_history" to "", "palette_settings" to "Ctrl+Shift+,"
        )
    )

    @Test
    fun withATerminalInFront_theKeysThatWorkThereAreNamed_andNoneWhereThereAreNone() {
        val host = app.terminal.saveHost(SshHost(id = "", label = "Home", hostname = "home.example", username = "me"), password = "secret")
        app.browser.navigatePane(0, "https://example.com/")
        val page = app.browser.uiState.value.activeTabId!!
        val terminal = app.browser.openTerminal()
        app.show()
        composeRule.waitForIdle()

        // It asks for a server, and has the keyboard in a field or on a button
        assertEquals(TerminalStatus.Idle, app.terminal.session(terminal).status.value)
        assertAPagesKeysAreNamed()

        composeRule.runOnUiThread { app.terminal.connect(terminal, TerminalTarget.SavedHost(host.id)) }
        composeRule.waitUntil(5_000) {
            ShadowLooper.idleMainLooper()
            app.terminal.session(terminal).status.value is TerminalStatus.Connected
        }
        composeRule.waitForIdle()
        assertATerminalsKeysAreNamed()

        composeRule.runOnUiThread { app.browser.selectTab(page) }
        composeRule.waitForIdle()
        assertAPagesKeysAreNamed()
    }

    private companion object {
        val KEYS = Regex("""\b(ctrl|alt|shift|meta) ?\+|\bF(1[0-2]|[1-9])\b""", RegexOption.IGNORE_CASE)
        val TOKENS = Regex("\"\"\"[\\s\\S]*?\"\"\"|\"(?:\\\\.|[^\"\\\\\\n])*\"|'(?:\\\\.|[^'\\\\\\n])+'|//[^\\n]*|/\\*[\\s\\S]*?\\*/")
    }
}
