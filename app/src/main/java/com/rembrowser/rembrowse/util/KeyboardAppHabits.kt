package com.rembrowser.rembrowse.util

import android.icu.lang.UScript
import android.icu.util.ULocale

/**
 * Which keyboard apps type what a physical keyboard's keys say. Only one of those can be passed over for a
 * letter without anybody noticing: others build characters from the keys. Chinese, Japanese, Korean and
 * Vietnamese are typed that way, and any language whose letters a keyboard app makes of Latin ones (Hindi,
 * Bangla, Tamil and more).
 *
 * So a letter has to have come out as the key says once, in a language that is written with such letters.
 * A keyboard app that ever made something else of one is not passed over again. What is noted is that one word
 * on each keyboard app, for as long as RemBrowse runs, and nothing of what was typed.
 */
class KeyboardAppHabits {

    /** A keyboard app as it is set now: Android's names for it and its layout, and the language's tag. */
    data class Keyboard(val app: String, val layout: Int, val language: String)

    private val typesPlainly = HashMap<Keyboard, Boolean>()

    // The letters whose keys went to the keyboard app and that haven't come out of it yet
    private val pressed = StringBuilder()
    private var isAfterAccent = false

    /** Whether [keyboard] has been seen to type what the keys say, and never anything else. */
    @Synchronized
    fun typesPlainly(keyboard: Keyboard): Boolean = typesPlainly[keyboard] == true

    /** A key that stands for [character], 0 for none, was pressed and left to the keyboard app. */
    @Synchronized
    fun onPressed(character: Int) {
        val isLetter = character in 1..Char.MAX_VALUE.code && character.toChar().isLetterOrDigit()
        // The letter after an accent comes out with it, and whatever comes after another key may be that one's
        if (isLetter && !isAfterAccent) pressed.append(character.toChar()) else pressed.clear()
        isAfterAccent = PhysicalTyping.isAccent(character)
    }

    /** What is still to come out was lost, with the text box perhaps. */
    @Synchronized
    fun forgetPressed() {
        pressed.clear()
    }

    /** The keyboard app made [after] of [before], the word it is writing; it is empty for a new one. */
    @Synchronized
    fun onTyped(before: String, after: String, keyboard: () -> Keyboard) {
        if (pressed.isEmpty() || before == after) return
        val same = before.commonPrefixWith(after).length
        val rest = before.substring(same)
        // Letters only put in, wherever the caret was. What the keyboard app adds by itself is a space
        val putIn = if (after.length > before.length && after.endsWith(rest)) {
            after.substring(same, after.length - rest.length).trim()
        } else {
            ""
        }
        val at = if (putIn.isEmpty()) -1 else pressed.indexOf(putIn, ignoreCase = true)
        val typing = keyboard()
        if (at < 0) {
            typesPlainly[typing] = false
            pressed.clear()
            return
        }
        pressed.delete(0, at + putIn.length)
        if (isWrittenWith(putIn.last(), typing.language)) typesPlainly.putIfAbsent(typing, true)
    }

    private fun isWrittenWith(letter: Char, language: String): Boolean {
        val locale = ULocale.forLanguageTag(language.replace('_', '-'))
        // Written with Latin letters, and yet built from several of them
        if (locale.language.isEmpty() || locale.language == "vi") return false
        val script = UScript.getCodeFromName(ULocale.addLikelySubtags(locale).script)
        // Digits are the same everywhere: they say nothing of what becomes of Latin letters elsewhere
        return script == if (letter.isDigit()) UScript.LATIN else UScript.getScript(letter.code)
    }

    companion object {
        /** What all pages have seen: there is one keyboard app for them, and it is the same in every tab. */
        val ofAll = KeyboardAppHabits()
    }
}
