package com.rembrowser.rembrowse.ui.components

import com.rembrowser.rembrowse.util.ShortcutKeys
import com.rembrowser.rembrowse.util.text
import kotlin.random.Random
import org.junit.Assert.assertEquals
import org.junit.Test

/** Where the keys in a row may go on to another line, and how wide they are then. */
class NameAndKeysTest {

    @Test
    fun keys_goOnToAnotherLineAfterAPlus_andNowhereElse() {
        assertEquals(listOf("F5"), unbrokenKeys("F5"))
        assertEquals(listOf("Ctrl+\u200B", "Alt+\u200B", "Page\u00A0Up"), unbrokenKeys("Ctrl+Alt+Page Up"))
        // A plus in a key's own name would be taken for one between two keys
        for (code in 0..400) {
            val text = ShortcutKeys(code, ctrl = true, alt = true, shift = true).text
            assertEquals(text, 4, unbrokenKeys(text).size)
        }
    }

    private fun width(parts: List<Int>, gap: Int) = parts.sum() + gap * (parts.size - 1)

    /** The least width for at most [lines] lines, by trying every way to share out [parts]. */
    private fun narrowest(parts: List<Int>, gap: Int, lines: Int): Int = if (lines == 1) {
        width(parts, gap)
    } else {
        (1..parts.size).minOf { first ->
            val rest = parts.drop(first)
            maxOf(width(parts.take(first), gap), if (rest.isEmpty()) 0 else narrowest(rest, gap, lines - 1))
        }
    }

    @Test
    fun forEachNumberOfLines_theKeysAreAsNarrowAsTheyCanBe() {
        assertEquals(listOf(40), lineWidths(listOf(40)))
        // Ctrl+, Alt+, Shift+ and Backspace, say: two lines are the first three and the last
        assertEquals(listOf(180, 90), lineWidths(listOf(30, 25, 35, 90)))
        // With room between them three lines are narrower than two
        assertEquals(listOf(192, 98, 90), lineWidths(listOf(30, 25, 35, 90), gap = 4))
        val random = Random(7)
        repeat(300) {
            val parts = List(random.nextInt(1, 6)) { random.nextInt(5, 90) }
            val gap = random.nextInt(0, 6)
            assertEquals("$parts, $gap apart", parts.indices.map { narrowest(parts, gap, it + 1) }.distinct(), lineWidths(parts, gap))
        }
    }
}
