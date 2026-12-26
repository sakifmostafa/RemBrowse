package com.rembrowser.rembrowse.util

import android.view.KeyEvent

/** What is held and the key, each in its own word ("Ctrl", "Shift", "T"): the same words in the same order everywhere. */
val ShortcutKeys.words: List<String>
    get() = modifierWords(ctrl, alt, shift) + (KEY_WORDS[keyCode] ?: "Key $keyCode")

/** The keys in a line of text: "Ctrl+Shift+T". */
val ShortcutKeys.text: String
    get() = words.joinToString("+")

fun modifierWords(ctrl: Boolean, alt: Boolean, shift: Boolean): List<String> =
    listOfNotNull("Ctrl".takeIf { ctrl }, "Alt".takeIf { alt }, "Shift".takeIf { shift })

/**
 * The keys that can be chosen, by name. A key that has none here (Caps Lock, a laptop's own extra
 * keys) couldn't be named in a hint either.
 */
private val KEY_WORDS: Map<Int, String> = buildMap {
    for (code in KeyEvent.KEYCODE_A..KeyEvent.KEYCODE_Z) put(code, ('A' + (code - KeyEvent.KEYCODE_A)).toString())
    for (code in KeyEvent.KEYCODE_0..KeyEvent.KEYCODE_9) put(code, (code - KeyEvent.KEYCODE_0).toString())
    for (code in KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12) put(code, "F${code - KeyEvent.KEYCODE_F1 + 1}")
    for (code in KeyEvent.KEYCODE_NUMPAD_0..KeyEvent.KEYCODE_NUMPAD_9) put(code, "Numpad ${code - KeyEvent.KEYCODE_NUMPAD_0}")
    put(KeyEvent.KEYCODE_DPAD_LEFT, "Left")
    put(KeyEvent.KEYCODE_DPAD_RIGHT, "Right")
    put(KeyEvent.KEYCODE_DPAD_UP, "Up")
    put(KeyEvent.KEYCODE_DPAD_DOWN, "Down")
    put(KeyEvent.KEYCODE_MOVE_HOME, "Home")
    put(KeyEvent.KEYCODE_MOVE_END, "End")
    put(KeyEvent.KEYCODE_PAGE_UP, "Page Up")
    put(KeyEvent.KEYCODE_PAGE_DOWN, "Page Down")
    put(KeyEvent.KEYCODE_INSERT, "Insert")
    put(KeyEvent.KEYCODE_FORWARD_DEL, "Delete")
    put(KeyEvent.KEYCODE_DEL, "Backspace")
    put(KeyEvent.KEYCODE_TAB, "Tab")
    put(KeyEvent.KEYCODE_ENTER, "Enter")
    put(KeyEvent.KEYCODE_ESCAPE, "Esc")
    put(KeyEvent.KEYCODE_SPACE, "Space")
    // In words: next to the + between the keys, their signs would be hard to read
    put(KeyEvent.KEYCODE_EQUALS, "Plus")
    put(KeyEvent.KEYCODE_MINUS, "Minus")
    put(KeyEvent.KEYCODE_COMMA, ",")
    put(KeyEvent.KEYCODE_PERIOD, ".")
    put(KeyEvent.KEYCODE_SLASH, "/")
    put(KeyEvent.KEYCODE_BACKSLASH, "\\")
    put(KeyEvent.KEYCODE_SEMICOLON, ";")
    put(KeyEvent.KEYCODE_APOSTROPHE, "'")
    put(KeyEvent.KEYCODE_LEFT_BRACKET, "[")
    put(KeyEvent.KEYCODE_RIGHT_BRACKET, "]")
    put(KeyEvent.KEYCODE_GRAVE, "`")
    put(KeyEvent.KEYCODE_AT, "@")
    put(KeyEvent.KEYCODE_POUND, "#")
    put(KeyEvent.KEYCODE_STAR, "*")
    put(KeyEvent.KEYCODE_NUMPAD_ADD, "Numpad Plus")
    put(KeyEvent.KEYCODE_NUMPAD_SUBTRACT, "Numpad Minus")
    put(KeyEvent.KEYCODE_NUMPAD_MULTIPLY, "Numpad *")
    put(KeyEvent.KEYCODE_NUMPAD_DIVIDE, "Numpad /")
    put(KeyEvent.KEYCODE_NUMPAD_DOT, "Numpad .")
    put(KeyEvent.KEYCODE_NUMPAD_ENTER, "Numpad Enter")
}

private val FUNCTION_KEYS = KeyEvent.KEYCODE_F1..KeyEvent.KEYCODE_F12

/** Used alone all the time, wherever the keyboard is. */
private val KEYS_FOR_THEMSELVES = setOf(
    KeyEvent.KEYCODE_ESCAPE, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_TAB, KeyEvent.KEYCODE_DEL
)

/** With Ctrl, and with Ctrl and Shift: copy, paste, cut, select all, undo and redo. */
private val EDITING_KEYS = setOf(
    KeyEvent.KEYCODE_C, KeyEvent.KEYCODE_V, KeyEvent.KEYCODE_X, KeyEvent.KEYCODE_A, KeyEvent.KEYCODE_Z, KeyEvent.KEYCODE_Y
)

/**
 * Why [keys] can't be chosen for [shortcut], in a short sentence for whoever pressed them, or null
 * when they can. They need Ctrl or Alt, or a function key, so that no typing is lost.
 *
 * Of what Android keeps for itself, only Alt+Tab and everything with Meta can be named here. Android
 * looks at the keys before any app (`PhoneWindowManager.interceptKeyBeforeDispatching` in Android
 * 13 and 14, `KeyGestureController` in 16), and those are all it has there with a modifier: they
 * don't arrive, or only in part.
 */
fun whyNotChosen(
    keys: ShortcutKeys,
    shortcut: BrowserShortcut,
    /** Meta was held as well: the Search or Windows key. */
    meta: Boolean = false,
    /** The right Alt key writes something with this key. */
    typesCharacter: Boolean = false
): String? = when {
    meta -> "Android has the keys with Meta (the Search or Windows key) for itself."
    keys.keyCode !in KEY_WORDS -> "RemBrowse can't use that key."
    typesCharacter -> "With this key, the right Alt key types a character. Use the left one."
    keys.alt && !keys.ctrl && keys.keyCode == KeyEvent.KEYCODE_TAB -> "Android switches between apps with ${keys.text}."
    // The standard keys of the one command that has such keys, as in every browser
    keys == shortcut.command.keys -> null
    keys.ctrl && !keys.alt && keys.keyCode in EDITING_KEYS -> "${keys.text} is for editing text, so it stays as it is."
    keys.ctrl || keys.alt || keys.keyCode in FUNCTION_KEYS -> null
    keys.shift -> "Shift isn't enough by itself. Hold ${whatHelps(keys, shortcut)} as well."
    keys.keyCode in KEYS_FOR_THEMSELVES -> "${keys.text} alone is needed everywhere. Hold ${whatHelps(keys, shortcut)} with it."
    else -> "Hold ${whatHelps(keys, shortcut)} with it, or use F1 to F12."
}

/**
 * Which of Ctrl and Alt makes [keys], pressed without either, keys that can be chosen: "Ctrl or Alt",
 * but only Alt for V, since Ctrl+V pastes. One of them always does.
 */
private fun whatHelps(keys: ShortcutKeys, shortcut: BrowserShortcut): String =
    listOf(keys.copy(ctrl = true), keys.copy(alt = true))
        .filter { whyNotChosen(it, shortcut) == null }
        .joinToString(" or ") { if (it.ctrl) "Ctrl" else "Alt" }
