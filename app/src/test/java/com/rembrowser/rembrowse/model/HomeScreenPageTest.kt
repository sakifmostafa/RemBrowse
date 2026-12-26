package com.rembrowser.rembrowse.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Which pages can go on the Home screen, under which name and with which address. */
class HomeScreenPageTest {

    private fun page(url: String, title: String = "Example", isPrivate: Boolean = false, withoutTracking: Boolean = true) =
        HomeScreenPage.of(BrowserTab(id = "tab", url = url, title = title, isPrivate = isPrivate), withoutTracking)

    private fun nameOf(title: String, url: String = "https://www.example.com/story") = page(url, title)?.name

    @Test
    fun theName_isThePagesTitle_onOneLineAndNotEndless() {
        assertEquals("The tides", nameOf("The tides"))
        assertEquals("The tides, explained", nameOf("  The tides,\n\t explained\u0000 "))
        val long = nameOf("word ".repeat(40))!!
        assertTrue(long.length in HomeScreenPage.MAX_NAME - 5..HomeScreenPage.MAX_NAME)
        assertFalse(long.endsWith(" "))
    }

    @Test
    fun aLongName_isCutBetweenCharacters_neverWithinOne() {
        val start = "x".repeat(HomeScreenPage.MAX_NAME - 1)
        // An emoji, a family of them, a flag, a letter with its accent, and one with its vowel sign
        listOf(
            "\uD83D\uDE00", "\uD83D\uDC68\u200D\uD83D\uDC69\u200D\uD83D\uDC67", "\uD83C\uDDE7\uD83C\uDDE9", "e\u0301", "\u0995\u09CB"
        ).forEach {
            assertEquals(it, start, nameOf("$start$it and more"))
            assertEquals("Room for it", "x$it", nameOf("x$it"))
        }
        assertEquals("Exactly as long as it may be", "${start}y", nameOf("${start}y and more"))
    }

    @Test
    fun withoutATitle_theNameIsThePagesSite() {
        assertEquals("example.com", nameOf(""))
        assertEquals("example.com", nameOf(" \n"))
        assertEquals("192.168.1.20:8123", nameOf("", "http://192.168.1.20:8123/lovelace"))
        // An address java.net.URI can't read, so that not all of it becomes the name
        assertEquals("example.com", nameOf("", "https://example.com/a|b?q={x}"))
    }

    @Test
    fun theAddress_isThePagesOwn_withoutTrackingPartsWhenThatIsOn() {
        val visited = "https://example.com/story?id=7&utm_source=mail&fbclid=x#part-2"
        assertEquals("https://example.com/story?id=7#part-2", page(visited)?.url)
        assertEquals(visited, page(visited, withoutTracking = false)?.url)
        // A signed address stops working when anything is taken out of it
        val signed = "https://example.com/file?utm_source=mail&signature=abc"
        assertEquals(signed, page(signed)?.url)
    }

    @Test
    fun aNameAndPasswordInTheAddress_stayOutOfIt() {
        assertEquals("https://example.com/", page("https://ann:secret@example.com/")?.url)
        assertEquals("https://example.com/", page("https://ann:secret@example.com/", withoutTracking = false)?.url)
    }

    @Test
    fun onlyPagesOnTheWeb_canGoThere() {
        listOf(
            BrowserTab.NEW_TAB_URL, "", "rem://settings/tabs", "rem://terminal/1", "file:///sdcard/a.html", "content://a/1",
            "data:text/html,hello", "blob:https://example.com/1", "moz-extension://1/a.html", "javascript:alert(1)",
            "view-source:https://example.com/", "https://", "https:///path"
        ).forEach { assertNull(it, page(it)) }
        assertNull("Too long", page("https://example.com/" + "a".repeat(20_000)))
        assertEquals("http://example.com/", page("http://example.com/")?.url)
    }

    @Test
    fun aPageInAPrivateTab_canNot() = assertNull(page("https://example.com/", isPrivate = true))

    @Test
    fun onePage_hasOneShortcut_whateverItsTrackingParts() {
        fun id(url: String) = page(url, withoutTracking = false)!!.shortcutId
        assertEquals(id("https://example.com/story"), id("https://example.com/story"))
        assertEquals(id("https://example.com/story"), id("https://example.com/story?utm_source=mail"))
        assertNotEquals(id("https://example.com/story"), id("https://example.com/other"))
        assertNotEquals(id("https://chat.example/#one"), id("https://chat.example/#two"))
    }

    @Test
    fun theShortcutsId_doesNotGiveTheAddressAway() {
        val id = page("https://example.com/story")!!.shortcutId
        assertTrue(id, Regex("page-[0-9a-f]{64}").matches(id))
    }

    @Test
    fun aTab_isAtThePage_whenItsAddressIsTheSame_trackingPartsAside() {
        val address = "https://example.com/story"
        assertTrue(HomeScreenPage.isAt(address, address))
        assertTrue(HomeScreenPage.isAt("$address?utm_source=mail", address))
        assertTrue(HomeScreenPage.isAt(address, "$address?utm_source=mail"))
        assertTrue(HomeScreenPage.isAt("https://ann:secret@example.com/story", address))
        listOf("https://example.com/", "$address/2", "$address?page=2", "$address#end", "http://example.com/story", "about:blank")
            .forEach { assertFalse(it, HomeScreenPage.isAt(it, address)) }
    }

    @Test
    fun aTab_thatWentOnToHttps_isAtThePageOfAnHttpShortcut_butNotTheOtherWayRound() {
        val plain = "http://example.com/story?id=7"
        val secure = "https://example.com/story?id=7"
        // Or each tap would open one more tab
        assertTrue(HomeScreenPage.isSecurelyAt(secure, plain))
        assertTrue(HomeScreenPage.isSecurelyAt("$secure&utm_source=mail", plain))
        assertTrue(HomeScreenPage.isSecurelyAt("https://example.com:8443/story", "http://example.com:8443/story"))
        assertFalse("less secure than asked for", HomeScreenPage.isSecurelyAt(plain, secure) || HomeScreenPage.isAt(plain, secure))
        assertFalse("not the very address", HomeScreenPage.isAt(secure, plain) || HomeScreenPage.isSecurelyAt(plain, plain))
        assertFalse(HomeScreenPage.isSecurelyAt("https://example.com/story?id=8", plain))
        assertFalse(HomeScreenPage.isSecurelyAt("https://www.example.com/story?id=7", plain))
    }
}
