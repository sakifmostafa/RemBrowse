package com.rembrowser.rembrowse.ui

import android.view.KeyEvent
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.ui.components.KeyRecorder
import com.rembrowser.rembrowse.util.BrowserShortcut
import com.rembrowser.rembrowse.util.keys
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Presses as Android reports them, looked up among the keys of now. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ShortcutsTest {

    private val shortcuts = Shortcuts()

    /** Q with an Alt key held, on a keyboard where that writes [character]. */
    private fun altQ(side: Int, character: Char? = null): KeyEvent =
        object : KeyEvent(0, 0, ACTION_DOWN, KEYCODE_Q, 0, META_ALT_ON or side) {
            override fun getUnicodeChar() = character?.code ?: 0
        }

    private fun press(text: String, repeat: Int = 0): KeyEvent {
        val keys = keys(text)
        val meta = (if (keys.ctrl) KeyEvent.META_CTRL_ON else 0) or (if (keys.shift) KeyEvent.META_SHIFT_ON else 0)
        return KeyEvent(0, 0, KeyEvent.ACTION_DOWN, keys.keyCode, repeat, meta)
    }

    /** German keyboards write @ with the right Alt key and Q, Polish ones ą with A: addresses need them. */
    @Test
    fun theRightAltKey_goesOnWritingCharacters_withChosenKeys() {
        shortcuts.choose(BrowserShortcut.PRINT, keys("Alt+Q"))
        assertNull(shortcuts.commandFor(altQ(KeyEvent.META_ALT_RIGHT_ON, '@')))
        assertEquals(BrowserShortcut.PRINT, shortcuts.commandFor(altQ(KeyEvent.META_ALT_LEFT_ON)))
        assertEquals("Where it writes nothing", BrowserShortcut.PRINT, shortcuts.commandFor(altQ(KeyEvent.META_ALT_RIGHT_ON)))
    }

    @Test
    fun theRightAltKey_isRefusedWithAReason_whereItWritesACharacter() {
        val recorder = KeyRecorder(BrowserShortcut.PRINT, onUse = {}, onLeave = {})
        assertTrue(recorder.onKey(altQ(KeyEvent.META_ALT_RIGHT_ON, '@'), fieldHasFocus = true))
        assertNull(recorder.usable)
        assertEquals("With this key, the right Alt key types a character. Use the left one.", recorder.pressed?.problem)
        recorder.onKey(altQ(KeyEvent.META_ALT_LEFT_ON), fieldHasFocus = true)
        assertEquals(keys("Alt+Q"), recorder.usable)
    }

    /** A popup is a window of its own and closes on the keys that opened it, whether a page or a terminal had the keyboard then. */
    @Test
    fun aPopupsOwnKeys_areAPagesAndATerminals_andNoRepeats() {
        fun closes(event: KeyEvent) = shortcuts.isPress(event, BrowserShortcut.GO_TO_ADDRESS)
        assertTrue(closes(press("Ctrl+G")))
        assertTrue(closes(press("Ctrl+Shift+G")))
        assertFalse(closes(press("Ctrl+G", repeat = 1)))
        assertFalse(closes(press("Ctrl+H")))
        shortcuts.choose(BrowserShortcut.GO_TO_ADDRESS, keys("Ctrl+M"))
        assertTrue(closes(press("Ctrl+M")))
        assertFalse(closes(press("Ctrl+G")))
    }
}
