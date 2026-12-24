package com.rembrowser.rembrowse.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SharedContentTest {

    private fun request(title: String? = null, text: String? = null, url: String? = null) =
        SharedContent.of(PagePrompt.Share("p", "t", title, text, url, onResult = {}, onFailure = {}, onDismiss = {}))

    @Test
    fun aPage_isSharedByItsAddress_withItsTitleBeside() {
        assertEquals(
            SharedContent("https://example.com/a", "An example"),
            SharedContent.ofAddress("https://example.com/a", " An example ")
        )
        assertNull(SharedContent.ofAddress("https://example.com/a", "  ").title)
    }

    @Test
    fun whatAPageShares_isItsWordsThenItsAddress() {
        assertEquals("Look at this https://example.com/a", request(text = "Look at this", url = "https://example.com/a").text)
        assertEquals("https://example.com/a", request(title = "T", url = "https://example.com/a").text)
        assertEquals("With nothing else, its title", "T", request(title = "T").text)
        assertEquals("", request().text)
    }

    @Test
    fun aPageCantShareMoreThanAndroidCarries_andItsAddressIsKept() {
        val url = "https://example.com/a"
        val shared = request(title = "t".repeat(10_000), text = "x".repeat(5_000_000), url = url)
        assertTrue(shared.text.length <= SharedContent.MAX_TEXT + 1)
        assertTrue(shared.text.endsWith(" $url") || shared.text.length == SharedContent.MAX_TEXT)
        assertEquals(SharedContent.MAX_TITLE, shared.title?.length)
        assertEquals(SharedContent.MAX_TEXT, request(url = "https://example.com/" + "a".repeat(5_000_000)).text.length)
    }
}
