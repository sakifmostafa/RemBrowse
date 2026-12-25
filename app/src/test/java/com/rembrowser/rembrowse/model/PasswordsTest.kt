package com.rembrowser.rembrowse.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** What is asked after a sign-in, by what is saved already. */
class PasswordsTest {

    private fun known(username: String, hasSamePassword: Boolean = false, isShortNumber: Boolean = false) =
        SaveOffer.Known(SavedLogin("id-$username", "https://a.example", username, 0), hasSamePassword, isShortNumber)

    private fun after(username: String, vararg known: SaveOffer.Known, isShortNumber: Boolean = false) =
        SaveOffer.after(username, isShortNumber, known.toList())

    @Test
    fun aNewUserName_isToBeSaved() {
        assertEquals(SaveOffer.Save, after("alice"))
        assertEquals(SaveOffer.Save, after("alice", known("bob", hasSamePassword = true)))
        assertEquals("User names are told apart by their case", SaveOffer.Save, after("Alice", known("alice")))
        assertEquals(SaveOffer.Save, after(""))
    }

    @Test
    fun anotherPassword_isToBeUpdated_theSameIsNot() {
        val alice = known("alice")
        assertEquals(SaveOffer.Update(alice.login), after("alice", alice, known("bob")))
        assertNull(after("alice", known("alice", hasSamePassword = true), known("bob")))
        assertNull("Whoever else has it", after("alice", known("alice", hasSamePassword = true), known("bob", hasSamePassword = true)))
    }

    /** Chosen in the password field, a login fills in its password alone, beside the user name of another. */
    @Test
    fun thePasswordOfAnotherAccount_isNotJustAnUpdate() {
        val alice = known("alice")
        val bob = known("bob", hasSamePassword = true)
        assertEquals(SaveOffer.Update(alice.login, sameAs = bob.login), after("alice", alice, known("carol"), bob))
        val unnamed = known("", hasSamePassword = true)
        assertEquals(SaveOffer.Update(alice.login, sameAs = unnamed.login), after("alice", unnamed, alice))
    }

    @Test
    fun withoutAUserName_onlyTheUserKnowsWhoseItIs() {
        val alice = known("alice")
        assertEquals("Even with one saved: it may be a second account", SaveOffer.Which(listOf(alice.login)), after("", alice))
        assertTrue((after("", alice) as SaveOffer.Which).canSaveAsNew)
        assertFalse("Two without a name could not be told apart", (after("", alice, known("")) as SaveOffer.Which).canSaveAsNew)
        assertNull("One of them has that password", after("", alice, known("bob", hasSamePassword = true)))
    }

    @Test
    fun aLoginWithoutAUserName_getsItOnceItIsKnown() {
        val unnamed = known("", hasSamePassword = true)
        val update = after("alice", known("bob"), unnamed) as SaveOffer.Update
        assertEquals(SaveOffer.Update(unnamed.login), update)
        assertTrue(update.addsUsername)
        assertFalse((after("alice", known("alice")) as SaveOffer.Update).addsUsername)
        assertEquals("Another password: another login", SaveOffer.Save, after("alice", known("")))
    }

    @Test
    fun aShortNumber_neverTakesThePlaceOfAPasswordThatIsNone() {
        assertNull(after("alice", known("alice"), isShortNumber = true))
        assertNull(after("", known("alice"), isShortNumber = true))
        assertNull("Whose it is can't be known", after("", known("alice", isShortNumber = true), known("bob"), isShortNumber = true))

        // One PIN for another is an ordinary change, and a new account can have one
        val pin = known("alice", isShortNumber = true)
        assertEquals(SaveOffer.Update(pin.login), after("alice", pin, isShortNumber = true))
        assertEquals(SaveOffer.Which(listOf(pin.login)), after("", pin, isShortNumber = true))
        assertEquals(SaveOffer.Save, after("bob", known("alice"), isShortNumber = true))
        assertEquals(SaveOffer.Save, after("", isShortNumber = true))
        // The other way round it is no code
        assertEquals(SaveOffer.Update(pin.login), after("alice", pin))
    }

    @Test
    fun aShortNumber_isWhatACodeLooksLike() {
        fun isShort(password: String) = LoginWithPassword("https://a.example", "", password).isShortNumber
        for (code in listOf("1", "1234", "123456", "12345678", "123 456", "123-456", "12 34 56 78")) assertTrue(code, isShort(code))
        for (password in listOf("", " ", "-", "123456789", "12345a", "G-123456", "hunter2", "1234\u00A05", "\u0661\u0662\u0663\u0664")) {
            assertFalse(password, isShort(password))
        }
    }

    @Test
    fun whatCanBeSaved() {
        fun savable(username: String, password: String) = LoginWithPassword("https://a.example", username, password).isSavable
        assertTrue(savable("", "p"))
        assertFalse(savable("alice", ""))
        assertTrue(savable("u".repeat(4_096), "p".repeat(4_096)))
        assertFalse(savable("u", "p".repeat(4_097)))
        assertFalse(savable("u".repeat(4_097), "p"))

        fun savableFor(origin: String) = LoginWithPassword(origin, "u", "p").isSavable
        for (site in listOf("https://a.example.", "http://a_b.example:8080", "https://xn--bcher-kva.example", "http://10.0.0.1", "http://[::1]:3000", "https://nas")) {
            assertTrue(site, savableFor(site))
        }
        for (none in listOf("", "https://", "ftp://a.example", "https://a.example/", "https://a b.example", "https://b\u00FCcher.example", "https://A.example", "https://a.example:123456", "https://a.example\n")) {
            assertFalse(none, savableFor(none))
        }
    }
}
