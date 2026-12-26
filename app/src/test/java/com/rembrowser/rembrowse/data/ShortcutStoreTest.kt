package com.rembrowser.rembrowse.data

import android.content.Context
import android.content.SharedPreferences
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.ui.Shortcuts
import com.rembrowser.rembrowse.util.BrowserShortcut
import com.rembrowser.rembrowse.util.ShortcutKeys
import com.rembrowser.rembrowse.util.ShortcutTable
import com.rembrowser.rembrowse.util.keys
import com.rembrowser.rembrowse.util.whyNotChosen
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** What is saved of the chosen keys, and what other versions of RemBrowse saved. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ShortcutStoreTest {

    private val prefs: SharedPreferences =
        ApplicationProvider.getApplicationContext<Context>().getSharedPreferences("shortcuts_test", Context.MODE_PRIVATE)

    private fun start() = Shortcuts(SharedPrefsShortcutStore(prefs))

    private fun save(vararg entries: Pair<String, String>) =
        prefs.edit().also { edit -> entries.forEach { (name, text) -> edit.putString(name, text) } }.commit()

    @Test
    fun chosenKeys_areThereAfterARestart() {
        start().apply {
            choose(BrowserShortcut.PRINT, keys("Ctrl+Alt+Shift+M"))
            choose(BrowserShortcut.OPEN_HISTORY, null)
            choose(BrowserShortcut.RELOAD, keys("F8"))
        }
        val again = start().table
        assertEquals(keys("Ctrl+Alt+Shift+M"), again.keysOf(BrowserShortcut.PRINT))
        assertNull(again.keysOf(BrowserShortcut.OPEN_HISTORY))
        assertEquals(keys("F8"), again.keysOf(BrowserShortcut.RELOAD))
        assertEquals("Nothing else is changed", 3, again.chosen.size)
    }

    /** These texts are in people's files from the first version on: another way of writing them would lose the keys. */
    @Test
    fun onlyTheDifferencesAreSaved_byName() {
        val shortcuts = start()
        assertTrue(prefs.all.isEmpty())
        shortcuts.choose(BrowserShortcut.PRINT, keys("Ctrl+Shift+T"))
        shortcuts.choose(BrowserShortcut.OPEN_HISTORY, null)
        shortcuts.choose(BrowserShortcut.RELOAD, keys("F8"))
        shortcuts.choose(BrowserShortcut.NEW_TAB, keys("Ctrl+Alt+Tab"))
        assertEquals(
            mapOf("print" to "ctrl+shift+48", "open_history" to "", "reload" to "138", "new_tab" to "ctrl+alt+61"),
            prefs.all
        )
        // Its standard keys are no difference
        shortcuts.choose(BrowserShortcut.PRINT, keys("Ctrl+P"))
        assertEquals(setOf("open_history", "reload", "new_tab"), prefs.all.keys)
    }

    @Test
    fun aCommandThatComesWithoutKeys_isSavedOnlyWithSome() {
        val shortcuts = start()
        shortcuts.choose(BrowserShortcut.TOGGLE_WEB_PANEL, keys("Ctrl+Shift+M"))
        assertEquals(mapOf("toggle_web_panel" to "ctrl+shift+41"), prefs.all)
        assertEquals(keys("Ctrl+Shift+M"), start().table.keysOf(BrowserShortcut.TOGGLE_WEB_PANEL))
        shortcuts.choose(BrowserShortcut.TOGGLE_WEB_PANEL, null)
        assertTrue(prefs.all.isEmpty())

        save("toggle_web_panel" to "")
        assertTrue("None is what it has anyway", start().table.chosen.isEmpty())
    }

    @Test
    fun keysMovedToAnotherCommand_areSavedForBoth() {
        val shortcuts = start()
        shortcuts.choose(BrowserShortcut.PRINT, keys("Ctrl+M"))
        shortcuts.choose(BrowserShortcut.OPEN_HISTORY, keys("Ctrl+M"))
        assertEquals(mapOf("print" to "", "open_history" to "ctrl+41"), prefs.all)
        assertEquals(shortcuts.table.chosen, start().table.chosen)

        // A standard key moved away is no choice of the command that had it
        shortcuts.choose(BrowserShortcut.OPEN_HISTORY, keys("Ctrl+J"))
        assertEquals(mapOf("print" to "", "open_history" to "ctrl+38"), prefs.all)
        assertNull(start().table.keysOf(BrowserShortcut.OPEN_DOWNLOADS))
    }

    @Test
    fun whatANewerVersionSaved_survivesThisOne() {
        save(
            "summarise_page" to "ctrl+shift+44", // a command this version doesn't have
            "print" to "ctrl+41;ctrl+42", // keys written in a way it doesn't know
            "reload" to "meta+46", // something held that it doesn't know
            "open_history" to "ctrl+9999" // a key it can't name
        )
        val shortcuts = start()
        assertTrue("All with their standard keys here", shortcuts.table.chosen.isEmpty())
        assertEquals(BrowserShortcut.PRINT, shortcuts.table.commandFor(keys("Ctrl+P")))

        shortcuts.choose(BrowserShortcut.NEW_TAB, keys("F8"))
        shortcuts.choose(BrowserShortcut.NEW_TAB, keys("Ctrl+T"))
        assertEquals(
            mapOf(
                "summarise_page" to "ctrl+shift+44", "print" to "ctrl+41;ctrl+42", "reload" to "meta+46", "open_history" to "ctrl+9999"
            ),
            prefs.all
        )
        // Until somebody chooses keys for that very command here, be it the standard ones
        shortcuts.choose(BrowserShortcut.PRINT, keys("Ctrl+P"))
        assertEquals(setOf("summarise_page", "reload", "open_history"), prefs.all.keys)
    }

    @Test
    fun whatIsNoText_orNotAllowed_countsAsNothing() {
        prefs.edit().putInt("new_tab", 48).commit()
        save(
            "print" to "31", // C alone, which would make typing impossible
            "reload" to "ctrl+50", // Ctrl+V
            "open_history" to "ctrl+36", // its own standard keys
            "close_tab" to "shift+ctrl+41", // not the way it is written
            "home" to "ctrl+",
            "back" to "+",
            "find_next" to "ctrl"
        )
        assertTrue(start().table.chosen.isEmpty())
    }

    @Test
    fun allStandardKeys_forgetEverythingSaved() {
        save("summarise_page" to "ctrl+shift+44")
        val shortcuts = start()
        shortcuts.choose(BrowserShortcut.PRINT, null)
        shortcuts.useStandardKeys()
        assertEquals(ShortcutTable.STANDARD.chosen, shortcuts.table.chosen)
        assertTrue(prefs.all.isEmpty())
    }

    @Test
    fun everyChoosableKey_readsBackAsItself() {
        val shortcuts = start()
        for (code in 0..400) for (held in 1..7) {
            val keys = ShortcutKeys(code, ctrl = held and 1 != 0, alt = held and 2 != 0, shift = held and 4 != 0)
            val saved = chosenKeys(mapOf("print" to savedText(keys)))
            if (whyNotChosen(keys, BrowserShortcut.PRINT) == null && keys != keys("Ctrl+P")) {
                assertEquals(mapOf(BrowserShortcut.PRINT to keys), saved)
            } else {
                assertTrue(saved.isEmpty())
            }
        }
        assertTrue(shortcuts.table.chosen.isEmpty())
    }
}
