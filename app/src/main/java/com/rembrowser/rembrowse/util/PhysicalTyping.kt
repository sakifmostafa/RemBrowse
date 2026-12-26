package com.rembrowser.rembrowse.util

import android.view.InputDevice
import android.view.KeyCharacterMap
import android.view.KeyEvent

/**
 * Which keys from a physical keyboard go straight to a web page, past the keyboard app (input
 * method): Enter, with any modifiers (Ctrl+Enter sends in many web apps; no browser shortcut uses
 * Enter). Through the keyboard app it arrived as a typed line break,
 * which a chat box that sends on Enter can't tell from text; straight to the page it is a real
 * Enter keydown the page can cancel (measured with rembrowse.com/keys.html, 0.13.9).
 *
 * What is typed ([worksInTextBox]) goes that way only while the keyboard app can't type it: in a text box that is
 * cut off, until the typing pauses, and while the caret goes from one text box to the next. Otherwise it would gain
 * nothing: inside a text box, GeckoView passes just Enter, Tab, Backspace and Delete on as real keys
 * (`GeckoEditable.sendKeyEvent`); any other key becomes inserted text with a made-up keydown whichever way it is
 * sent. And it would bypass keyboards that build characters (accents, transliteration): [KeyboardAppHabits] tells
 * which of them can be passed over between two text boxes.
 */
object PhysicalTyping {

    /** A key from a physical keyboard, not an on-screen one. */
    fun isPhysical(deviceId: Int, flags: Int): Boolean =
        deviceId != KeyCharacterMap.VIRTUAL_KEYBOARD && flags and KeyEvent.FLAG_SOFT_KEYBOARD == 0

    /**
     * The same for [event], but not a gamepad's button: GeckoView tells the page of those in its own way. (Some
     * keyboards call themselves a gamepad, too. Their letters are a keyboard's all the same.)
     */
    fun isOfKeyboard(event: KeyEvent): Boolean = isPhysical(event.deviceId, event.flags) &&
        !(isPadButton(event.keyCode) && event.device?.supportsSource(InputDevice.SOURCE_GAMEPAD) == true)

    private fun isPadButton(keyCode: Int): Boolean =
        KeyEvent.isGamepadButton(keyCode) || keyCode in KeyEvent.KEYCODE_DPAD_UP..KeyEvent.KEYCODE_DPAD_CENTER

    /**
     * Whether the key goes straight to the page: Enter, whatever modifiers are held. The other
     * parameters are unused today; kept so the rule can grow without changing its callers.
     */
    @Suppress("UNUSED_PARAMETER")
    fun goesStraightToPage(keyCode: Int, unicodeChar: Int, ctrl: Boolean, meta: Boolean): Boolean =
        isEnter(keyCode)

    fun isEnter(keyCode: Int): Boolean =
        keyCode == KeyEvent.KEYCODE_ENTER || keyCode == KeyEvent.KEYCODE_NUMPAD_ENTER

    /** A dead key: its accent belongs to the letter typed next. */
    fun isAccent(unicodeChar: Int): Boolean = unicodeChar and KeyCharacterMap.COMBINING_ACCENT != 0

    /**
     * Whether the key does something in a text box: it writes, takes something away, moves the caret,
     * sends what is there (Enter), goes to the next box (Tab), or is a command with Ctrl and a letter.
     * All of these go the same way: one that didn't could overtake the letter typed before it.
     */
    fun worksInTextBox(keyCode: Int, unicodeChar: Int, ctrl: Boolean, meta: Boolean): Boolean = when {
        meta -> false
        keyCode in EDITING_KEYS -> true
        ctrl -> keyCode in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z
        else -> unicodeChar >= ' '.code
    }

    private val EDITING_KEYS = setOf(
        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_TAB,
        KeyEvent.KEYCODE_DEL, KeyEvent.KEYCODE_FORWARD_DEL,
        KeyEvent.KEYCODE_DPAD_LEFT, KeyEvent.KEYCODE_DPAD_RIGHT, KeyEvent.KEYCODE_DPAD_UP, KeyEvent.KEYCODE_DPAD_DOWN,
        KeyEvent.KEYCODE_MOVE_HOME, KeyEvent.KEYCODE_MOVE_END
    )
}
