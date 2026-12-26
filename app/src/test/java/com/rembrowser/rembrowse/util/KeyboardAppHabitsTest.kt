package com.rembrowser.rembrowse.util

import android.app.Application
import android.view.KeyCharacterMap
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.util.KeyboardAppHabits.Keyboard
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Which keyboard apps can be passed over: only one that was seen to type what the keys say, and never anything else. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class KeyboardAppHabitsTest {

    private val habits = KeyboardAppHabits()
    private val english = Keyboard("keyboard app", 1, "en-GB")

    /** The keys for [pressed] go to the keyboard app, which then makes one after another of [made] of its word. */
    private fun typesPlainly(pressed: String, vararg made: String, keyboard: Keyboard = english): Boolean {
        pressed.forEach { habits.onPressed(it.code) }
        made.fold("") { before, after -> after.also { habits.onTyped(before, after) { keyboard } } }
        return habits.typesPlainly(keyboard)
    }

    @Test
    fun aLetterThatComesOutAsPressed_isEnough_forThisAppWithThisLayoutAndLanguage() {
        assertFalse("Nothing was typed yet", habits.typesPlainly(english))
        assertTrue(typesPlainly("a", "a"))
        for (other in listOf(english.copy(app = "another"), english.copy(layout = 2), english.copy(language = "de-DE"))) {
            assertFalse("$other", habits.typesPlainly(other))
        }
    }

    /** With the space some put in, a capital at the start, and all that was pressed before the first letter came. */
    @Test
    fun aWordThatGrowsLetterByLetter_isPlain() {
        assertTrue(typesPlainly("hel", "H", "He", "Hel", "Hel "))
    }

    @Test
    fun oneThatMadeSomethingElseOfALetter_isNotPassedOverAgain() {
        assertTrue(typesPlainly("a", "a"))
        assertFalse(typesPlainly("ni", "n", "你"))
        assertFalse(typesPlainly("b", "b"))
    }

    /** Vietnamese is built from Latin letters. Of the others, the first Latin letter says nothing of what comes of it. */
    @Test
    fun inALanguageThatIsBuiltOfOtherLetters_nothingIsKnown() {
        for (language in listOf("vi", "hi", "bn", "ta", "zh-CN", "ja", "ko", "")) {
            assertFalse(language, typesPlainly("a5", "a", "a5", keyboard = Keyboard("keyboard app", 1, language)))
        }
        assertTrue("Russian on Russian keys", typesPlainly("д", "д", keyboard = Keyboard("keyboard app", 1, "ru")))
    }

    @Test
    fun aLetterWithItsAccent_saysNothing() {
        assertTrue(typesPlainly("a", "a"))
        habits.onPressed(KeyCharacterMap.COMBINING_ACCENT or 0x0301)
        assertTrue(typesPlainly("e", "é"))
    }

    /** What nobody pressed a key for: a word chosen from the suggestions, or dictated. */
    @Test
    fun whatWasNotPressed_saysNothing() {
        assertFalse(typesPlainly("", "hello"))
        assertTrue(typesPlainly("a", "a"))
        assertTrue(typesPlainly("", "hello"))
        habits.onPressed('x'.code)
        habits.forgetPressed()
        assertTrue("The text box is another one by now", typesPlainly("", "hello"))
    }
}
