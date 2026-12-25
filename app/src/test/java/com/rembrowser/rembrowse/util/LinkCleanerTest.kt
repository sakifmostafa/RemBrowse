package com.rembrowser.rembrowse.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LinkCleanerTest {

    private fun assertCleans(from: String, to: String) = assertEquals(from, to, LinkCleaner.clean(from))

    private fun assertUntouched(url: String) {
        assertEquals(url, LinkCleaner.clean(url))
        assertNull(url, LinkCleaner.cleanedOrNull(url))
    }

    @Test
    fun knownPartsGoAndTheRestStaysByteForByte() {
        assertCleans(
            "https://Example.com:443/a%20b/?z=1&utm_source=x&q=a+b%2F%c3%a9&fbclid=abc&flag&empty=#top?utm_source=kept",
            "https://Example.com:443/a%20b/?z=1&q=a+b%2F%c3%a9&flag&empty=#top?utm_source=kept"
        )
        assertCleans("https://example.com/?gclid=1&igshid=2&msclkid=3&mc_eid=4", "https://example.com/")
        assertCleans("https://example.com/p?utm_id=1#part", "https://example.com/p#part")
        assertCleans("https://example.com/?a=1&&utm_medium=m&b=ü 2", "https://example.com/?a=1&&b=ü 2")
        assertCleans("https://example.com/?&utm_medium=m", "https://example.com/")
    }

    @Test
    fun someNamesOnlyTrackOnTheirOwnSites() {
        assertCleans("https://youtu.be/abc?si=xyz&t=42", "https://youtu.be/abc?t=42")
        assertCleans("https://www.youtube.com/watch?v=abc&si=xyz", "https://www.youtube.com/watch?v=abc")
        assertCleans("https://x.com/a/status/1?s=20&t=abc", "https://x.com/a/status/1")
        assertCleans("https://www.instagram.com/p/a/?igsh=xyz", "https://www.instagram.com/p/a/")
        assertUntouched("https://x.com/search?q=kites&s=1")
        assertUntouched("https://example.com/?s=search&t=2&si=3&ref=home")
        assertUntouched("https://notyoutube.com/?si=1")
    }

    @Test
    fun nothingElseIsTouched() {
        assertUntouched("https://example.com/")
        assertUntouched("https://example.com/?UTM_SOURCE=unknown&fbclid2=1")
        assertUntouched("https://example.com/#/route?fbclid=1")
        assertUntouched("https://files.example/a.zip?utm_source=m&X-Amz-Signature=abc")
        assertUntouched("https://files.example/a?fbclid=1&sig=abc")
        assertUntouched("mailto:a@example.com?utm_source=1")
        assertUntouched("data:text/plain,?fbclid=1")
        assertUntouched("rem://settings?utm_source=1")
    }

    @Test
    fun whatAnUnsubscribePageNeedsIsKept() {
        val url = "https://example.com/unsubscribe?mkt_tok=abc&vero_id=1&oly_enc_id=2&oly_anon_id=3"
        assertEquals(url, LinkCleaner.clean(url))
    }
}
