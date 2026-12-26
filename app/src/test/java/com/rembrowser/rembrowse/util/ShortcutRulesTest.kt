package com.rembrowser.rembrowse.util

import android.view.KeyEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** How keys are named, and which can be chosen. */
class ShortcutRulesTest {

    private fun why(text: String, shortcut: BrowserShortcut = BrowserShortcut.PRINT) = whyNotChosen(keys(text), shortcut)

    @Test
    fun keysAreNamed_inTheSameOrderEverywhere() {
        assertEquals("Ctrl+Alt+Shift+T", ShortcutKeys(KeyEvent.KEYCODE_T, ctrl = true, alt = true, shift = true).text)
        assertEquals(listOf("Alt", "Left"), ShortcutKeys(KeyEvent.KEYCODE_DPAD_LEFT, alt = true).words)
        assertEquals("F12", ShortcutKeys(KeyEvent.KEYCODE_F12).text)
        assertEquals("Ctrl+Plus", ShortcutKeys(KeyEvent.KEYCODE_EQUALS, ctrl = true).text)
        assertEquals("Ctrl+Numpad 0", ShortcutKeys(KeyEvent.KEYCODE_NUMPAD_0, ctrl = true).text)
        assertEquals("Ctrl+\\", ShortcutKeys(KeyEvent.KEYCODE_BACKSLASH, ctrl = true).text)
    }

    /** Two keys with one name couldn't be told apart in the list. */
    @Test
    fun everyKeyHasANameOfItsOwn() {
        val names = (0..400).map { ShortcutKeys(it).text }
        assertEquals(names.size, names.toSet().size)
    }

    @Test
    fun ctrlOrAltWithAKey_andTheFunctionKeys_canBeChosen() {
        for (text in listOf(
            "Ctrl+M", "Alt+M", "Ctrl+Shift+M", "Alt+Shift+M", "Ctrl+Alt+M", "Ctrl+Alt+Shift+M", "Ctrl+Tab", "Ctrl+Shift+Tab",
            "Ctrl+Enter", "Alt+Enter", "Ctrl+Esc", "Alt+Backspace", "Ctrl+Space", "Ctrl+Up", "Ctrl+7", "Ctrl+Numpad 7", "Ctrl+;",
            "F1", "F12", "Shift+F1", "Ctrl+F4", "Alt+F4", "Ctrl+Alt+C", "Alt+C", "Alt+Shift+Z", "Ctrl+Alt+Tab"
        )) assertNull(text, why(text))
    }

    @Test
    fun whatCantBeChosen_saysWhy() {
        for (text in listOf("M", "7", "Up", "Space", "Delete", "Home", ",")) {
            assertEquals(text, "Hold Ctrl or Alt with it, or use F1 to F12.", why(text))
        }
        for (text in listOf("Esc", "Enter", "Backspace", "Numpad Enter")) {
            assertEquals("$text alone is needed everywhere. Hold Ctrl or Alt with it.", why(text))
        }
        for (text in listOf("Shift+M", "Shift+7", "Shift+Enter")) {
            assertEquals(text, "Shift isn't enough by itself. Hold Ctrl or Alt as well.", why(text))
        }
        for (letter in "CVXAZY") for (held in listOf("Ctrl", "Ctrl+Shift")) {
            assertEquals("$held+$letter is for editing text, so it stays as it is.", why("$held+$letter"))
        }
        for (text in listOf("Alt+Tab", "Alt+Shift+Tab")) assertEquals("Android switches between apps with $text.", why(text))
        assertEquals(
            "Android has the keys with Meta (the Search or Windows key) for itself.",
            whyNotChosen(keys("Ctrl+M"), BrowserShortcut.PRINT, meta = true)
        )
        assertEquals(
            "With this key, the right Alt key types a character. Use the left one.",
            whyNotChosen(keys("Alt+Q"), BrowserShortcut.PRINT, typesCharacter = true)
        )
        for (unnamed in listOf(KeyEvent.KEYCODE_CAPS_LOCK, KeyEvent.KEYCODE_FORWARD, KeyEvent.KEYCODE_BUTTON_A)) {
            assertEquals("RemBrowse can't use that key.", whyNotChosen(ShortcutKeys(unnamed, ctrl = true), BrowserShortcut.PRINT))
        }
    }

    /** Alt+Tab is Android's and Ctrl+V pastes, so what a reason says to hold must make keys that can be chosen. */
    @Test
    fun whatAReasonSaysToHold_helps() {
        for (shortcut in BrowserShortcut.entries) for (code in 0..400) for (shift in listOf(false, true)) {
            val keys = ShortcutKeys(code, shift = shift)
            val reason = whyNotChosen(keys, shortcut) ?: continue
            val seen = "${keys.text} for $shortcut: $reason"
            assertEquals(seen, whyNotChosen(keys.copy(ctrl = true), shortcut) == null, "Ctrl" in reason)
            assertEquals(seen, whyNotChosen(keys.copy(alt = true), shortcut) == null, "Alt" in reason)
        }
        assertEquals("Tab alone is needed everywhere. Hold Ctrl with it.", why("Tab"))
        assertEquals("Shift isn't enough by itself. Hold Ctrl as well.", why("Shift+Tab"))
        assertEquals("Hold Alt with it, or use F1 to F12.", why("V"))
        assertEquals("Shift isn't enough by itself. Hold Alt as well.", why("Shift+C"))
        // Its standard keys, which only this command can have
        assertEquals("Shift isn't enough by itself. Hold Ctrl or Alt as well.", why("Shift+C", BrowserShortcut.PICK_ELEMENT))
    }

    /** Ctrl+Shift+C picks an element, as in every browser. It is that command's, and nobody else can have it. */
    @Test
    fun pickingAnElement_canHaveItsStandardKeysBack() {
        assertNull(why("Ctrl+Shift+C", BrowserShortcut.PICK_ELEMENT))
        assertEquals("Ctrl+C is for editing text, so it stays as it is.", why("Ctrl+C", BrowserShortcut.PICK_ELEMENT))
        assertEquals("Ctrl+Shift+C is for editing text, so it stays as it is.", why("Ctrl+Shift+C", BrowserShortcut.DEV_TOOLS))
    }

    @Test
    fun everyReason_isShort() {
        val reasons = (0..400).flatMap { code ->
            (0..7).mapNotNull { held ->
                whyNotChosen(ShortcutKeys(code, held and 1 != 0, held and 2 != 0, held and 4 != 0), BrowserShortcut.PRINT)
            }
        }.toSet()
        for (reason in reasons) assertTrue(reason, reason.length <= 80 && reason.endsWith(".") && '!' !in reason)
    }
}
