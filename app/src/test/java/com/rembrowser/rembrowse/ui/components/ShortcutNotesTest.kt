package com.rembrowser.rembrowse.ui.components

import com.rembrowser.rembrowse.util.BrowserShortcut
import com.rembrowser.rembrowse.util.SHORTCUT_GROUPS
import com.rembrowser.rembrowse.util.ShortcutKeys
import com.rembrowser.rembrowse.util.ShortcutTable
import com.rembrowser.rembrowse.util.keys
import com.rembrowser.rembrowse.util.text
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What the dialog for new keys says of those a command has so far. */
class ShortcutNotesTest {

    private fun whatStops(keys: String, shortcut: BrowserShortcut, table: ShortcutTable = ShortcutTable.STANDARD) =
        table.whatStops(keys(keys), shortcut)

    @Test
    fun secondKeys_andThoseOfATerminal_stopWithTheOthers() {
        assertEquals("Ctrl+R and F5 will stop working.", whatStops("Ctrl+M", BrowserShortcut.RELOAD))
        assertEquals("Ctrl+R will stop working.", whatStops("F5", BrowserShortcut.RELOAD))
        assertEquals(
            "Ctrl+L and Alt+D will stop working, and Ctrl+Shift+L in a terminal.", whatStops("Ctrl+M", BrowserShortcut.FOCUS_ADDRESS_BAR)
        )
        assertEquals("Ctrl+L and Alt+D will stop working.", whatStops("Ctrl+Shift+L", BrowserShortcut.FOCUS_ADDRESS_BAR))
        assertEquals("Ctrl+W will stop working, and Ctrl+Shift+W in a terminal.", whatStops("Ctrl+M", BrowserShortcut.CLOSE_TAB))
        assertEquals("Ctrl+Plus and Ctrl+Numpad Plus will stop working.", whatStops("Ctrl+M", BrowserShortcut.ZOOM_IN))
        assertEquals(
            "In a terminal Ctrl+Shift+L will stop working.",
            whatStops("Alt+D", BrowserShortcut.FOCUS_ADDRESS_BAR, ShortcutTable(mapOf(BrowserShortcut.PRINT to keys("Ctrl+L"))))
        )
    }

    /** New keys come for the old ones, which nobody needs to be told. */
    @Test
    fun theOnlyKeys_areNotNamed() {
        assertNull(whatStops("Ctrl+M", BrowserShortcut.PRINT))
        assertNull("They come back with the others", whatStops("Ctrl+R", BrowserShortcut.RELOAD))
        val printHasF5 = ShortcutTable(mapOf(BrowserShortcut.PRINT to keys("F5")))
        assertNull("F5 is Print's by now", whatStops("Ctrl+M", BrowserShortcut.RELOAD, printHasF5))
        assertNull("Nothing to lose", whatStops("Ctrl+M", BrowserShortcut.RELOAD, ShortcutTable(mapOf(BrowserShortcut.RELOAD to null))))
    }

    /** For every command, with keys that are free, its own or another's. */
    @Test
    fun allThatStops_isNamed_andNothingThatStillWorks() {
        val table = ShortcutTable.STANDARD
        val every = SHORTCUT_GROUPS.flatMap { it.commands }.flatMap { listOf(it.keys) + it.aliases + it.inTerminal }.distinct()
        val texts = every.map { it.text }
        var notes = 0
        for (shortcut in BrowserShortcut.entries) for (new in every + keys("Ctrl+M") + keys("Ctrl+Alt+M")) {
            fun ShortcutTable.keysHere() = listOf(false, true).map { allKeysOf(shortcut, inTerminal = it) }
            val gone = table.keysHere().zip(table.with(shortcut, new).keysHere()) { before, after -> before - after.toSet() }.flatten()
            val note = table.whatStops(new, shortcut)
            val seen = "$shortcut with ${new.text}: $note"
            if (table.keysHere().flatten().distinct().size < 2) {
                assertNull(seen, note)
                continue
            }
            // Ctrl+Shift+Plus is only there for a Plus that takes Shift
            val inPage = table.allKeysOf(shortcut)
            fun isShifted(keys: ShortcutKeys) = keys in inPage && keys.shift && keys.copy(shift = false) in inPage
            val named = texts.filter { Regex("(?<![\\w+])${Regex.escape(it)}(?![\\w+])").containsMatchIn(note.orEmpty()) }
            assertEquals(seen, gone.filterNot(::isShifted).map { it.text }.toSet(), named.toSet())
            if (note != null) notes++
        }
        assertTrue("$notes", notes > 100)
    }
}
