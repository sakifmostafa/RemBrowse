package com.rembrowser.rembrowse.model

import androidx.test.ext.junit.runners.AndroidJUnit4
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Files of other browsers are read as they write them, and whatever a file holds does no harm. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class PasswordCsvTest {

    private fun read(text: String) = PasswordCsv.read(text.toByteArray())

    private fun login(origin: String, username: String, password: String, changed: Long? = null) =
        LoginWithPassword(origin, username, password, changed)

    @Test
    fun aFileFromChrome() {
        val content = read(
            """
            name,url,username,password,note
            shop.example,https://shop.example/account/login?next=%2F,alice@mail.example,"p,a""ss",
            forum.example,http://forum.example:8080/,bob,hunter2,"two
            lines, and a comma"
            app,android://kHh3zDcG9k==@com.example.app/,carol,secret,
            shop.example,https://shop.example/,,no name,
            """.trimIndent() + "\n"
        )!!
        assertEquals(
            listOf(
                login("https://shop.example", "alice@mail.example", "p,a\"ss"),
                login("http://forum.example:8080", "bob", "hunter2"),
                login("https://shop.example", "", "no name")
            ),
            content.logins
        )
        assertEquals("The one for an app", 1, content.leftOut)
    }

    @Test
    fun aFileFromFirefox() {
        val content = read(
            "\"url\",\"username\",\"password\",\"httpRealm\",\"formActionOrigin\",\"guid\",\"timeCreated\",\"timeLastUsed\",\"timePasswordChanged\"\r\n" +
                "\"https://shop.example\",\"alice\",\"line\r\nbreak\",,\"https://shop.example\",\"{1}\",\"1600000000000\",\"1700000000000\",\"1650000000000\"\r\n" +
                "\"https://router.example\",\"admin\",\"x\",\"Router\",,\"{2}\",\"1\",\"2\",\"3\"\r\n" +
                "\"chrome://FirefoxAccounts\",\"me\",\"{json}\",\"Firefox Accounts credentials\",,\"{3}\",\"1\",\"2\",\"3\"\r\n" +
                "\"https://shop.example\",\"alice\",\"older\",,\"https://other.example\",\"{4}\",\"1\",\"2\",\"1640000000000\"\r\n"
        )!!
        assertEquals(listOf(login("https://shop.example", "alice", "line\r\nbreak", 1_650_000_000_000)), content.logins)
        assertEquals("A sign-in of the browser's own, an account, and an older one of the same", 3, content.leftOut)
    }

    @Test
    fun aDateThatIsNone_isNotKnown() {
        for (none in listOf("", "0", "-1", "yesterday", "2024-05-01")) {
            assertNull(none, read("url,username,password,timePasswordChanged\nhttps://a.example,u,p,$none")!!.logins.single().changedMillis)
        }
    }

    @Test
    fun quotesCommasAndLineBreaks() {
        fun password(field: String) = read("url,username,password\nhttps://a.example,u,$field")!!.logins.single().password
        assertEquals("a,b", password("\"a,b\""))
        assertEquals("a\"b", password("\"a\"\"b\""))
        assertEquals("\"", password("\"\"\"\""))
        assertEquals("a\nb\r\nc", password("\"a\nb\r\nc\""))
        assertEquals("  spaces  ", password("  spaces  "))
        assertEquals("a\"b", password("a\"b"))
        assertEquals("ab", password("\"a\"b"))
        assertEquals("=1+1", password("=1+1"))
    }

    @Test
    fun columnsInAnyOrder_withAByteOrderMark_andEmptyLines() {
        val content = read("\uFEFFPassword,Notes,URL,Username\r\r\n\r\nsecret,x,https://a.example/,me\r\n\r\n\r\n")!!
        assertEquals(listOf(login("https://a.example", "me", "secret")), content.logins)
        assertEquals(0, content.leftOut)
    }

    @Test
    fun addressesBecomeTheSiteTheyAreFor() {
        fun origin(url: String) = read("url,username,password\n$url,u,p")!!.logins.singleOrNull()?.origin
        assertEquals("https://xn--bcher-kva.example", origin("https://B\u00FCcher.example/login"))
        assertEquals("https://a.example", origin("https://user:pass@a.example:443/x"))
        assertEquals("https://a.example.", origin("https://a.example./"))
        assertEquals("http://a.example:81", origin("HTTP://A.example:81"))
        for (none in listOf("", "a.example", "ftp://a.example", "file:///etc/passwd", "javascript:alert(1)", "about:blank", "https://", "data:text/html,x")) {
            assertNull(none, origin("\"$none\""))
        }
    }

    @Test
    fun theSameLoginTwice_countsOnce() {
        val content = read("url,username,password\nhttps://a.example/x,u,first\nhttps://a.example/y,u,second\nhttps://a.example,U,other")!!
        assertEquals(listOf(login("https://a.example", "u", "second"), login("https://a.example", "U", "other")), content.logins)
        assertEquals(1, content.leftOut)

        // Without a user name another password may be another account's
        val nameless = read("url,username,password\nhttps://a.example,,first\nhttps://a.example,,second\nhttps://a.example,,first")!!
        assertEquals(listOf(login("https://a.example", "", "first"), login("https://a.example", "", "second")), nameless.logins)
        assertEquals(1, nameless.leftOut)
    }

    @Test
    fun whatIsNoPasswordFile_isRefused() {
        assertNull(read(""))
        assertNull(read("\n\n"))
        assertNull(read("name,phone\nalice,123"))
        assertNull("No password column", read("url,username\nhttps://a.example,u"))
        assertNull(read("<html><body>url,username,password</body></html>"))
        assertNull("Not UTF-8, so its umlauts would come out wrong", PasswordCsv.read("url,username,password\nhttps://a.example,u,pässword".toByteArray(Charsets.ISO_8859_1)))
        assertNull(PasswordCsv.read("url,username,password\n".toByteArray(Charsets.UTF_16)))
        assertNull(PasswordCsv.read(ByteArray(5_000) { it.toByte() }))
        assertEquals("Only a header is a file with nothing in it", 0, read("url,username,password")!!.logins.size)
    }

    @Test(timeout = 60_000)
    fun aHostileFile_doesNoHarm() {
        // A quote that is never closed makes one endless field of the rest
        val open = read("url,username,password\nhttps://a.example,u,p\nhttps://b.example,\"" + "x,\n".repeat(1_000_000))!!
        assertEquals(listOf(login("https://a.example", "u", "p")), open.logins)
        assertEquals(1, open.leftOut)

        // Cut short it would be another password, or no user name
        val long = read("url,username,password\nhttps://a.example,u,${"p".repeat(200_000)}\nhttps://b.example,${"u".repeat(200_000)},p")!!
        assertEquals(0, long.logins.size)
        assertEquals(2, long.leftOut)

        val wide = read("url,username,password\nhttps://a.example,u,p" + ",".repeat(3_000_000))!!
        assertEquals(listOf(login("https://a.example", "u", "p")), wide.logins)

        val many = read("url,username,password\n" + (0 until 150_000).joinToString("\n") { "https://a.example,u$it,p" })!!
        assertEquals(PasswordCsv.MAX_LOGINS, many.logins.size)
        assertEquals(140_000, many.leftOut)

        val odd = read(
            "url,username,password\n\u0000,\u0000,\u0000\nhttps://a.example\u0000.b,u,p\nhttps://a.example,\u202Eecila,p\u0000\n" +
                // Looks like bank.example, with a slash that is none
                "https://bank.example\uFF0Flogin.b.example,u,p\nhttps://a.example /x.b,u,p"
        )!!
        assertEquals(listOf(login("https://a.example", "\u202Eecila", "p\u0000")), odd.logins)
        assertEquals(4, odd.leftOut)
        val lookAlike = read("url,username,password\nhttps://bank.example\u2044login.b.example,u,p")!!.logins.single()
        assertTrue("A host may have this one, and is listed so that nobody takes it for a slash", lookAlike.origin.startsWith("https://bank.xn--"))
        assertEquals("Fewer columns than the header has", 1, read("url,username,password\nhttps://a.example")!!.leftOut)
        assertEquals(1, read("url,username,password\nhttps://a.example,u,p,,,,,")!!.logins.size)
    }

    @Test
    fun whatIsWritten_isReadBackTheSame() {
        val logins = listOf(
            login("https://a.example", "alice", "p,a\"s\"s", 1_700_000_000_000),
            login("http://b.example:8080", "", "line\r\nbreak \u00E4\u20AC\uD83D\uDD11", changed = null),
            login("https://xn--bcher-kva.example", "=cmd|'/c calc'!A0", " leading and trailing ", 1),
            login("https://c.example", "\"", "\"\"", 1_650_000_000_000)
        )
        val file = PasswordCsv.write(
            logins.map { PasswordCsv.Line(SavedLogin("id", it.origin, it.username, it.changedMillis), it.password.toByteArray()) }
        )
        val text = String(file)
        val firstLines = "url,username,password,timePasswordChanged\r\n" +
            "\"https://a.example\",\"alice\",\"p,a\"\"s\"\"s\",\"1700000000000\"\r\n"
        assertTrue(text, text.startsWith(firstLines))
        assertTrue("A date that isn't known is an empty field", "\uD83D\uDD11\",\"\"\r\n" in text)
        assertTrue("To the last byte: nothing is left over at the end", text.endsWith("\"\"\"\"\"\",\"1650000000000\"\r\n"))
        val content = PasswordCsv.read(file)!!
        assertEquals(logins, content.logins)
        assertEquals(0, content.leftOut)
        assertEquals("With nothing saved", "url,username,password,timePasswordChanged\r\n", String(PasswordCsv.write(emptyList())))
    }
}
