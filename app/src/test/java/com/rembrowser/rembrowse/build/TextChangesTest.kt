package com.rembrowser.rembrowse.build

import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

/** How the build applies RemBrowse's changes to Mozilla's files (buildSrc's TextChanges). */
class TextChangesTest {

    private val file = "one\ntwo\nthree\nfour\nfive\n"

    @Test
    fun aChange_isMadeWhereItsLinesAre() {
        val changes = TextChanges().add("01.patch", patch("a.js", "@@ -90,3 +90,3 @@\n two\n-three\n+THREE\n+and more\n four\n"))
        assertEquals(setOf("a.js"), changes.paths())
        assertEquals("one\ntwo\nTHREE\nand more\nfour\nfive\n", changes.apply("a.js", file))
        assertEquals("another file is left alone", file, changes.apply("b.js", file))
    }

    @Test
    fun patches_areMadeInTheirOrder() {
        val changes = TextChanges()
            .add("01.patch", "Why this changes\n\n" + patch("a.js", "@@ -1 +1 @@\n-two\n+TWO\n@@ -4 +4 @@\n-five\n+FIVE\n"))
            .add("02.patch", patch("a.js", "@@ -1,2 +1,2 @@\n one\n-TWO\n+2\n") + patch("b.js", "@@ -1 +1 @@\n-one\n+1\n"))
        assertEquals("one\n2\nthree\nfour\nFIVE\n", changes.apply("a.js", file))
        assertEquals("1\ntwo\nthree\nfour\nfive\n", changes.apply("b.js", file))
    }

    @Test
    fun linesThatAreGone_stopTheBuild() {
        val error = assertThrows(IllegalStateException::class.java) {
            TextChanges().add("07-tools.patch", patch("a.js", "@@ -1 +1 @@\n-six\n+SIX\n")).apply("a.js", file)
        }
        assertTrue(error.message!!, "changes/07-tools.patch" in error.message!! && "not at all" in error.message!!)
    }

    @Test
    fun linesThatAreThereTwice_stopTheBuild() {
        val changes = TextChanges().add("01.patch", patch("a.js", "@@ -1 +1 @@\n-two\n+TWO\n"))
        val error = assertThrows(IllegalStateException::class.java) { changes.apply("a.js", "two\none\ntwo\n") }
        assertTrue(error.message!!, "2 times" in error.message!!)
    }

    @Test
    fun aLine_isNotFoundInTheMiddleOfAnother() {
        val changes = TextChanges().add("01.patch", patch("a.js", "@@ -1 +1 @@\n-two\n+TWO\n"))
        assertEquals("not two\nTWO\n", changes.apply("a.js", "not two\ntwo\n"))
    }

    @Test
    fun whatIsNoPatch_isRefused() {
        assertThrows(IllegalStateException::class.java) { TextChanges().add("01.patch", "nothing\n") }
        assertThrows("a file, but no change to it", IllegalStateException::class.java) { TextChanges().add("01.patch", patch("a.js", "")) }
        assertThrows(IllegalStateException::class.java) {
            TextChanges().add("01.patch", "--- a/a.js\n+++ b/b.js\n@@ -1 +1 @@\n-two\n+TWO\n")
        }
        assertThrows(IllegalStateException::class.java) { TextChanges().add("01.patch", patch("a.js", "@@ -1 +1 @@\n-two\n+TWO\nstray\n")) }
        assertThrows("nothing to look for", IllegalStateException::class.java) {
            TextChanges().add("01.patch", patch("a.js", "@@ -1 +1 @@\n+TWO\n")).apply("a.js", file)
        }
    }

    private fun patch(path: String, places: String) = "diff --git a/$path b/$path\nindex 1..2 100644\n--- a/$path\n+++ b/$path\n$places"
}
