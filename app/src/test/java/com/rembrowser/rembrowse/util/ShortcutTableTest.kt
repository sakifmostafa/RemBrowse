package com.rembrowser.rembrowse.util

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** "Ctrl+Shift+T" as keys. */
internal fun keys(text: String): ShortcutKeys {
    val parts = text.split('+')
    val code = (0..400).first { ShortcutKeys(it).words == listOf(parts.last()) }
    return ShortcutKeys(code, ctrl = "Ctrl" in parts, alt = "Alt" in parts, shift = "Shift" in parts)
}

/** Which keys press which command: the standard ones, and those chosen instead. */
class ShortcutTableTest {

    private fun ShortcutTable.press(text: String, inTerminal: Boolean = false, inDevTools: Boolean = false, typesCharacter: Boolean = false) =
        keys(text).let {
            KeyboardShortcuts.resolve(
                it.keyCode, ctrl = it.ctrl, shift = it.shift, alt = it.alt,
                inTerminal = inTerminal, inDevTools = inDevTools, typesCharacter = typesCharacter, table = this
            )
        }

    private fun ShortcutTable.inATerminal(text: String) = press(text, inTerminal = true)

    /** Each press there is that gives a command, as "Ctrl+T new_tab". */
    private fun everyPress(inTerminal: Boolean = false, inDevTools: Boolean = false): Set<String> = buildSet {
        for (code in 0..400) for (held in 0..7) {
            val keys = ShortcutKeys(code, ctrl = held and 1 != 0, alt = held and 2 != 0, shift = held and 4 != 0)
            KeyboardShortcuts.resolve(
                code, ctrl = keys.ctrl, shift = keys.shift, alt = keys.alt, inTerminal = inTerminal, inDevTools = inDevTools
            )?.let { add("${keys.text} ${it.id}") }
        }
    }

    private fun lines(text: String) = text.trimIndent().lines().toSet()

    /** Key 81 is a keyboard's own Plus key, 125 a mouse's Forward button. */
    @Test
    fun whoeverChoosesNothing_hasTheKeysThatWereThereBefore() {
        assertEquals(
            lines(
                """
                Ctrl+T new_tab
                Ctrl+Shift+N new_private_tab
                Ctrl+Shift+T new_terminal
                Ctrl+W close_tab
                Alt+Shift+T reopen_closed_tab
                Ctrl+Tab next_tab
                Ctrl+Shift+Tab previous_tab
                Alt+Left back
                Alt+Right forward
                Key 125 forward
                Alt+Home home
                Ctrl+R reload
                F5 reload
                Ctrl+L focus_address_bar
                Alt+D focus_address_bar
                Ctrl+G go_to_address
                Ctrl+F find_in_page
                F3 find_next
                Shift+F3 find_previous
                Ctrl+P print
                Ctrl+Plus zoom_in
                Ctrl+Shift+Plus zoom_in
                Ctrl+Key 81 zoom_in
                Ctrl+Shift+Key 81 zoom_in
                Ctrl+Numpad Plus zoom_in
                Ctrl+Shift+Numpad Plus zoom_in
                Ctrl+Minus zoom_out
                Ctrl+Numpad Minus zoom_out
                Ctrl+0 zoom_reset
                Ctrl+Numpad 0 zoom_reset
                Ctrl+Alt+R reader_view
                F9 reader_view
                Ctrl+D toggle_bookmark
                Ctrl+Alt+S screenshot
                Ctrl+Shift+I dev_tools
                F12 dev_tools
                Ctrl+Shift+C pick_element
                Ctrl+Shift+J page_console
                Ctrl+\ toggle_split_view
                Ctrl+1 layout_single
                Ctrl+2 layout_side_by_side
                Ctrl+3 layout_stacked
                Ctrl+4 layout_grid
                Ctrl+5 layout_one_and_two
                Ctrl+K command_palette
                Ctrl+H open_history
                Ctrl+J open_downloads
                Ctrl+, open_settings
                """
            ),
            everyPress()
        )
        assertEquals(
            lines(
                """
                Ctrl+T new_tab
                Ctrl+Shift+N new_tab
                Ctrl+Shift+T new_terminal
                Ctrl+W close_tab
                Ctrl+Shift+W close_tab
                Ctrl+Tab next_tab
                Ctrl+Shift+Tab previous_tab
                Key 125 forward
                Ctrl+Shift+L focus_address_bar
                Ctrl+Shift+G go_to_address
                Ctrl+Plus zoom_in
                Ctrl+Shift+Plus zoom_in
                Ctrl+Key 81 zoom_in
                Ctrl+Shift+Key 81 zoom_in
                Ctrl+Numpad Plus zoom_in
                Ctrl+Shift+Numpad Plus zoom_in
                Ctrl+Minus zoom_out
                Ctrl+Numpad Minus zoom_out
                Ctrl+0 zoom_reset
                Ctrl+Numpad 0 zoom_reset
                Ctrl+Alt+S screenshot
                Ctrl+Shift+\ toggle_split_view
                Ctrl+Shift+K command_palette
                Ctrl+Shift+, open_settings
                """
            ),
            everyPress(inTerminal = true)
        )
        assertEquals(
            lines(
                """
                Ctrl+T new_tab
                Ctrl+Shift+N new_private_tab
                Ctrl+Shift+T new_terminal
                Ctrl+W close_tab
                Alt+Shift+T reopen_closed_tab
                Ctrl+Tab next_tab
                Ctrl+Shift+Tab previous_tab
                Key 125 forward
                Ctrl+R reload
                F5 reload
                Ctrl+L focus_address_bar
                Alt+D focus_address_bar
                Ctrl+Alt+S screenshot
                Ctrl+Shift+I dev_tools
                F12 dev_tools
                Ctrl+Shift+C pick_element
                Ctrl+Shift+J page_console
                Ctrl+K command_palette
                Ctrl+, open_settings
                """
            ),
            everyPress(inDevTools = true)
        )
    }

    @Test
    fun everyCommand_isInOneGroup_withKeysThatPressIt() {
        val commands = SHORTCUT_GROUPS.flatMap { it.commands }
        assertEquals(BrowserShortcut.entries, commands.map { it.shortcut }.sorted())
        for (command in commands) {
            assertEquals(command, command.shortcut.command)
            assertEquals(command.keys, ShortcutTable.STANDARD.keysOf(command.shortcut))
            assertEquals(
                "${command.label} has keys that another command has, too",
                listOfNotNull(command.keys) + command.aliases,
                ShortcutTable.STANDARD.allKeysOf(command.shortcut)
            )
            assertEquals(command.inTerminal, ShortcutTable.STANDARD.allKeysOf(command.shortcut, inTerminal = true))
            // Settings offers them, and must be able to bring them back
            command.keys?.let { assertNull(command.label, whyNotChosen(it, command.shortcut)) }
        }
    }

    /** They are what is saved: with another name, whoever chose keys for the command would lose them. */
    @Test
    fun theNames_stayAsTheyAre() {
        assertEquals(
            "new_tab, new_private_tab, new_terminal, close_tab, reopen_closed_tab, next_tab, previous_tab, back, forward, home, " +
                "reload, focus_address_bar, go_to_address, find_in_page, find_next, find_previous, print, zoom_in, zoom_out, " +
                "zoom_reset, reader_view, toggle_bookmark, screenshot, dev_tools, pick_element, page_console, toggle_split_view, " +
                "layout_single, layout_side_by_side, layout_stacked, layout_grid, layout_one_and_two, command_palette, " +
                "open_history, open_downloads, open_settings, toggle_web_panel",
            SHORTCUT_GROUPS.flatMap { it.commands }.joinToString { it.shortcut.id }
        )
    }

    @Test
    fun chosenKeys_pressTheCommand_andItsStandardOnesAndAliasesNoLongerDo() {
        val table = ShortcutTable().with(BrowserShortcut.RELOAD, keys("Ctrl+M"))
        assertEquals(BrowserShortcut.RELOAD, table.press("Ctrl+M"))
        assertNull(table.press("Ctrl+R"))
        assertNull(table.press("F5"))
        assertEquals(listOf(keys("Ctrl+M")), table.allKeysOf(BrowserShortcut.RELOAD))
        assertEquals("The others have theirs", BrowserShortcut.READER_VIEW, table.press("F9"))
        assertEquals(mapOf(BrowserShortcut.RELOAD to keys("Ctrl+M")), table.chosen)
    }

    @Test
    fun aHeldKey_neverRepeatsAChosenCommand_andMetaIsTheSystems() {
        val table = ShortcutTable().with(BrowserShortcut.NEW_TAB, keys("Ctrl+M"))
        assertNull(KeyboardShortcuts.resolve(KeyEvent.KEYCODE_M, ctrl = true, repeatCount = 1, table = table))
        assertNull(KeyboardShortcuts.resolve(KeyEvent.KEYCODE_M, ctrl = true, meta = true, table = table))
        assertEquals(BrowserShortcut.NEW_TAB, KeyboardShortcuts.resolve(KeyEvent.KEYCODE_M, ctrl = true, table = table))
    }

    @Test
    fun anAliasWorks_untilItsKeysAreGivenToAnotherCommand() {
        val f5ToPrint = ShortcutTable().with(BrowserShortcut.PRINT, keys("F5"))
        assertEquals(BrowserShortcut.PRINT, f5ToPrint.press("F5"))
        assertEquals("Its other keys stay", BrowserShortcut.RELOAD, f5ToPrint.press("Ctrl+R"))
        assertEquals(listOf(keys("Ctrl+R")), f5ToPrint.allKeysOf(BrowserShortcut.RELOAD))

        val ctrlRToPrint = ShortcutTable().with(BrowserShortcut.PRINT, keys("Ctrl+R"))
        assertEquals(BrowserShortcut.PRINT, ctrlRToPrint.press("Ctrl+R"))
        assertEquals(BrowserShortcut.RELOAD, ctrlRToPrint.press("F5"))
        assertEquals("The hints name what is left", keys("F5"), ctrlRToPrint.keysOf(BrowserShortcut.RELOAD))
    }

    @Test
    fun standardKeysGivenToAnother_areBackOnceThatOneHasOthers() {
        val moved = ShortcutTable().with(BrowserShortcut.OPEN_DOWNLOADS, keys("Ctrl+P"))
        assertEquals(BrowserShortcut.OPEN_DOWNLOADS, moved.press("Ctrl+P"))
        assertNull("Print is without", moved.keysOf(BrowserShortcut.PRINT))
        assertNull("Nobody chose anything for it", moved.chosen[BrowserShortcut.PRINT])
        assertTrue(BrowserShortcut.PRINT !in moved.chosen)

        for (next in listOf(
            moved.with(BrowserShortcut.OPEN_DOWNLOADS, keys("Ctrl+J")),
            moved.with(BrowserShortcut.OPEN_DOWNLOADS, keys("F8")),
            moved.with(BrowserShortcut.OPEN_DOWNLOADS, null)
        )) assertEquals(BrowserShortcut.PRINT, next.press("Ctrl+P"))
    }

    @Test
    fun chosenKeysGivenToAnother_leaveTheFirstWithout_notWithItsStandardOnes() {
        val table = ShortcutTable()
            .with(BrowserShortcut.PRINT, keys("Ctrl+M"))
            .with(BrowserShortcut.OPEN_HISTORY, keys("Ctrl+M"))
        assertEquals(BrowserShortcut.OPEN_HISTORY, table.press("Ctrl+M"))
        assertNull(table.keysOf(BrowserShortcut.PRINT))
        assertNull("Ctrl+P was given up before", table.press("Ctrl+P"))
        assertEquals(mapOf(BrowserShortcut.PRINT to null, BrowserShortcut.OPEN_HISTORY to keys("Ctrl+M")), table.chosen)
    }

    @Test
    fun noKeys_andTheStandardKeysAgain() {
        val without = ShortcutTable().with(BrowserShortcut.RELOAD, null)
        assertNull(without.press("Ctrl+R"))
        assertNull(without.press("F5"))
        assertEquals(emptyList<ShortcutKeys>(), without.allKeysOf(BrowserShortcut.RELOAD))
        assertEquals("Free for another", null, without.takenFor(BrowserShortcut.PRINT, keys("Ctrl+R")))

        val again = without.with(BrowserShortcut.RELOAD, keys("Ctrl+R"))
        assertEquals("The aliases come along", listOf(keys("Ctrl+R"), keys("F5")), again.allKeysOf(BrowserShortcut.RELOAD))
        assertTrue("Nothing to save", again.chosen.isEmpty())
    }

    /** "No keys" is what such a command has anyway: noted as a choice, it would keep keys it is given one day from everyone. */
    @Test
    fun aCommandThatComesWithoutKeys_canBeGivenSome_andHasNoneAgain() {
        val panel = BrowserShortcut.TOGGLE_WEB_PANEL
        assertNull(panel.command.keys)
        assertEquals(emptyList<ShortcutKeys>(), ShortcutTable.STANDARD.allKeysOf(panel))
        assertTrue("Not in the sheet of keys", ShortcutTable.STANDARD.helpGroups().flatMap { it.second }.none { it.shortcut == panel })
        assertTrue(ShortcutTable().with(panel, null).chosen.isEmpty())

        val given = ShortcutTable().with(panel, keys("Ctrl+Shift+M"))
        assertEquals(panel, given.press("Ctrl+Shift+M"))
        assertEquals(panel, given.inATerminal("Ctrl+Shift+M"))
        assertEquals("The tools have no use for it", panel, given.press("Ctrl+Shift+M", inDevTools = true))
        assertTrue(given.helpGroups().flatMap { it.second }.any { it.shortcut == panel })
        assertTrue(given.with(panel, null).chosen.isEmpty())
        assertEquals("Taken by another", setOf(BrowserShortcut.PRINT), given.with(BrowserShortcut.PRINT, keys("Ctrl+Shift+M")).chosen.keys)
    }

    @Test
    fun aTerminal_leavesTheShellWhatItsProgramsCanUse() {
        fun reaches(text: String): Boolean {
            val table = ShortcutTable().with(BrowserShortcut.PRINT, keys(text))
            assertEquals(text, BrowserShortcut.PRINT, table.press(text))
            return table.inATerminal(text) == BrowserShortcut.PRINT
        }
        for (text in listOf("Ctrl+M", "Alt+M", "F8", "Shift+F8", "Ctrl+F8", "Alt+Up", "Ctrl+Space", "Ctrl+R", "Ctrl+L")) {
            assertEquals(text, false, reaches(text))
        }
        for (text in listOf("Ctrl+Shift+M", "Ctrl+Alt+M", "Alt+Shift+M", "Ctrl+Alt+Shift+M", "Ctrl+Shift+F8")) {
            assertEquals(text, true, reaches(text))
        }
        // The browser's there anyway
        for (text in listOf("Ctrl+T", "Ctrl+W", "Ctrl+Tab", "Ctrl+0", "Ctrl+Minus")) assertEquals(text, true, reaches(text))
    }

    @Test
    fun aCommandWithChosenKeys_hasNoOthersInATerminal() {
        val table = ShortcutTable().with(BrowserShortcut.FOCUS_ADDRESS_BAR, keys("Ctrl+M"))
        assertNull(table.inATerminal("Ctrl+M"))
        assertNull("Its standard keys there are free", table.inATerminal("Ctrl+Shift+L"))
        assertNull(table.keysOf(BrowserShortcut.FOCUS_ADDRESS_BAR, inTerminal = true))

        // Given away in a terminal only, they still work in a page
        val moved = ShortcutTable().with(BrowserShortcut.PRINT, keys("Ctrl+Shift+L"))
        assertEquals(BrowserShortcut.PRINT, moved.inATerminal("Ctrl+Shift+L"))
        assertEquals(BrowserShortcut.FOCUS_ADDRESS_BAR, moved.press("Ctrl+L"))
        assertNull(moved.keysOf(BrowserShortcut.FOCUS_ADDRESS_BAR, inTerminal = true))
    }

    @Test
    fun theDeveloperTools_leaveTheBrowserTheSameCommands_whateverTheirKeys() {
        val table = ShortcutTable()
            .with(BrowserShortcut.CLOSE_TAB, keys("Ctrl+F"))
            .with(BrowserShortcut.PRINT, keys("Ctrl+T"))
        assertEquals("Kept there", BrowserShortcut.CLOSE_TAB, table.press("Ctrl+F", inDevTools = true))
        assertNull("Not kept, so the key is the tools'", table.press("Ctrl+T", inDevTools = true))
        assertEquals(BrowserShortcut.PRINT, table.press("Ctrl+T"))
        assertEquals(keys("Ctrl+F"), table.keysOf(BrowserShortcut.CLOSE_TAB, inDevTools = true))
        assertNull(table.keysOf(BrowserShortcut.PRINT, inDevTools = true))
    }

    /** On a German keyboard the right Alt key and Q write @: that must stay possible with Alt+Q chosen for something. */
    @Test
    fun aCharacterWrittenWithTheRightAltKey_isNoChosenShortcut() {
        val table = ShortcutTable().with(BrowserShortcut.PRINT, keys("Alt+Q"))
        assertEquals(BrowserShortcut.PRINT, table.press("Alt+Q"))
        assertNull(table.press("Alt+Q", typesCharacter = true))
        assertEquals("The standard keys never asked", BrowserShortcut.FOCUS_ADDRESS_BAR, table.press("Alt+D", typesCharacter = true))
    }

    @Test
    fun theMousesForwardButton_goesForward_whateverForwardsKeysAre() {
        for (table in listOf(
            ShortcutTable.STANDARD,
            ShortcutTable().with(BrowserShortcut.FORWARD, keys("Ctrl+M")),
            ShortcutTable().with(BrowserShortcut.FORWARD, null)
        )) for (inTerminal in listOf(false, true)) {
            assertEquals(
                BrowserShortcut.FORWARD,
                KeyboardShortcuts.resolve(KeyEvent.KEYCODE_FORWARD, ctrl = false, inTerminal = inTerminal, table = table)
            )
        }
    }

    @Test
    fun plusIsOneKey_whicheverOfItsTwoAKeyboardHas() {
        assertEquals(keys("Ctrl+Plus"), ShortcutKeys.pressed(KeyEvent.KEYCODE_PLUS, ctrl = true, alt = false, shift = false))
        val table = ShortcutTable().with(BrowserShortcut.PRINT, keys("Alt+Plus"))
        for (code in listOf(KeyEvent.KEYCODE_PLUS, KeyEvent.KEYCODE_EQUALS)) {
            assertEquals(BrowserShortcut.PRINT, KeyboardShortcuts.resolve(code, ctrl = false, alt = true, table = table))
        }
    }

    @Test
    fun whoeverHasTheKeys_isNamedBeforeTheyAreMoved() {
        val standard = ShortcutTable.STANDARD
        fun taken(keys: String, table: ShortcutTable = standard) = table.takenFor(BrowserShortcut.PRINT, keys(keys))
        assertNull("Its own", taken("Ctrl+P"))
        assertNull("Nobody's", taken("Ctrl+M"))
        assertEquals(KeysTaken(BrowserShortcut.OPEN_HISTORY, null), taken("Ctrl+H"))
        assertEquals("An alias", KeysTaken(BrowserShortcut.RELOAD, null), taken("F5"))
        assertEquals("The same in both is said once", KeysTaken(BrowserShortcut.CLOSE_TAB, null), taken("Ctrl+W"))
        assertEquals("Only in a terminal", KeysTaken(null, BrowserShortcut.FOCUS_ADDRESS_BAR), taken("Ctrl+Shift+L"))
        assertEquals(KeysTaken(BrowserShortcut.NEW_PRIVATE_TAB, BrowserShortcut.NEW_TAB), taken("Ctrl+Shift+N"))
        assertEquals(
            "Chosen ones",
            KeysTaken(BrowserShortcut.OPEN_HISTORY, null),
            taken("Ctrl+M", standard.with(BrowserShortcut.OPEN_HISTORY, keys("Ctrl+M")))
        )
        // Its standard keys, which another command got in the meantime
        assertEquals(
            KeysTaken(BrowserShortcut.OPEN_HISTORY, null),
            taken("Ctrl+P", standard.with(BrowserShortcut.OPEN_HISTORY, keys("Ctrl+P")))
        )
    }

    /** Nobody can choose the same keys twice, but a file can hold them: put together by hand, or by two versions. */
    @Test
    fun keysSavedTwice_areTheFirstCommandsInTheList() {
        val both = linkedMapOf<BrowserShortcut, ShortcutKeys?>(
            BrowserShortcut.OPEN_HISTORY to keys("Ctrl+M"), BrowserShortcut.NEW_TAB to keys("Ctrl+M")
        )
        val table = ShortcutTable(both)
        assertEquals(BrowserShortcut.NEW_TAB, table.press("Ctrl+M"))
        assertEquals(keys("Ctrl+M"), table.keysOf(BrowserShortcut.NEW_TAB))
        assertNull("No hint names keys that do something else", table.keysOf(BrowserShortcut.OPEN_HISTORY))
    }

    @Test
    fun theSystemsSheet_listsTheKeysOfNow() {
        val table = ShortcutTable()
            .with(BrowserShortcut.PRINT, keys("Alt+Shift+F8"))
            .with(BrowserShortcut.OPEN_HISTORY, null)
        val rows = table.helpGroups().flatMap { it.second }.associateBy { it.shortcut }
        val print = assertNotNull(rows[BrowserShortcut.PRINT]).let { rows.getValue(BrowserShortcut.PRINT) }
        assertEquals(ShortcutHelp("Print", KeyEvent.KEYCODE_F8, ctrl = false, shift = true, alt = true, BrowserShortcut.PRINT), print)
        assertNull("Nothing to list", rows[BrowserShortcut.OPEN_HISTORY])
        assertNull("In the guide and in Settings, not there", rows[BrowserShortcut.FIND_NEXT])

        val splitOff = SHORTCUT_GROUPS.single { it.title == "Split view" }.commands
            .fold(ShortcutTable()) { changed, command -> changed.with(command.shortcut, null) }
        assertTrue("A group with nothing left has no title", splitOff.helpGroups().none { it.first == "Split view" })
    }

    /** Whatever is chosen in whatever order: a hint only ever names keys that press the command, and no keys press two. */
    @Test
    fun afterManyChanges_theHintsAndThePressesAgree() {
        val random = java.util.Random(7)
        val candidates = (
            SHORTCUT_GROUPS.flatMap { it.commands }.flatMap { listOfNotNull(it.keys) + it.aliases + it.inTerminal } +
                listOf("Ctrl+M", "Ctrl+Shift+M", "Alt+M", "F8", "Ctrl+Alt+M").map { keys(it) }
            ).distinct()
        repeat(200) {
            var table = ShortcutTable()
            repeat(25) {
                val shortcut = BrowserShortcut.entries[random.nextInt(BrowserShortcut.entries.size)]
                val keys = candidates[random.nextInt(candidates.size)].takeIf { random.nextInt(6) != 0 }
                if (keys != null && whyNotChosen(keys, shortcut) != null) return@repeat
                val taken = keys?.let { table.takenFor(shortcut, it) }
                val before = table
                table = table.with(shortcut, keys)
                if (keys != null) assertEquals(shortcut, table.commandFor(keys))
                for (other in BrowserShortcut.entries) {
                    for (inTerminal in listOf(false, true)) {
                        for (its in table.allKeysOf(other, inTerminal)) assertEquals(other, table.commandFor(its, inTerminal))
                        if (other == shortcut || other == taken?.inPage || other == taken?.inTerminal) continue
                        val lost = before.allKeysOf(other, inTerminal) - table.allKeysOf(other, inTerminal).toSet()
                        assertTrue("$other lost $lost, and nobody said so", lost.isEmpty())
                    }
                }
            }
        }
    }
}
