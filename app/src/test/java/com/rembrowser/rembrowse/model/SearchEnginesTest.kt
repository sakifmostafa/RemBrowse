package com.rembrowser.rembrowse.model

import com.rembrowser.rembrowse.util.PrivateAddress
import com.rembrowser.rembrowse.util.UrlResolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchEnginesTest {

    private val template = "https://example.com/search/%s?x=1&q=%s"

    private fun search(words: String) = UrlResolver.resolveInput(words, template)

    @Test
    fun wordsAreEncodedWhereverTheyGo() {
        fun expected(encoded: String) = "https://example.com/search/$encoded?x=1&q=$encoded"
        assertEquals(expected("two%20words"), search("two words"))
        assertEquals(expected("a%26b%3Dc"), search("a&b=c"))
        assertEquals(expected("c%23"), search("c#"))
        assertEquals(expected("1%2B1"), search("1+1"))
        assertEquals(expected("100%25"), search("100%"))
        assertEquals(expected("%25s"), search("%s"))
        assertEquals(expected("%D0%BF%D1%80%D0%B8%D0%B2%D0%B5%D1%82%20%E6%9D%B1%E4%BA%AC"), search("привет 東京"))
    }

    @Test
    fun aBuiltInEngineHasTheWordsAfterIt() {
        assertEquals(
            "https://www.google.com/search?q=a+%26+b",
            UrlResolver.resolveInput("a & b", SearchEngine.GOOGLE.queryUrl)
        )
    }

    @Test
    fun anAddressIsStillAnAddress_andSharedWordsAreSearched() {
        assertEquals("https://example.org", UrlResolver.resolveInput("example.org", template))
        assertEquals(search("blue whale"), UrlResolver.resolveShared("blue whale", template))
    }

    @Test
    fun goodAddresses() {
        listOf(
            "https://example.com/?q=%s",
            "example.com/find/%s",
            "https://bücher.example/?q=%s&lang=de",
            "http://192.168.1.10:8888/search?q=%s",
            "http://searx.local/?q=%s",
            "http://localhost:8080/?q=%s",
            "http://[fd00::1]/?q=%s",
            "http://nas/?q=%s"
        ).forEach { assertNull(it, CustomSearchEngines.addressProblem(it)) }
        assertEquals("https://example.com/?q=%s", CustomSearchEngines.address(" example.com/?q=%s "))
    }

    @Test
    fun badAddresses() {
        listOf(
            "",
            "https://example.com/",
            "http://example.com/?q=%s",
            "http://8.8.8.8/?q=%s",
            "ftp://example.com/%s",
            "javascript://%s",
            "https://%s.example.com/",
            "https://user:secret@example.com/?q=%s",
            "https:///?q=%s",
            "https://exa mple.com/?q=%s"
        ).forEach { assertNotNull(it, CustomSearchEngines.addressProblem(it)) }
        assertNotNull(CustomSearchEngines.nameProblem("  "))
    }

    @Test
    fun privateHosts() {
        listOf("localhost", "router", "nas.local", "10.0.0.1", "172.16.0.1", "172.31.9.9", "192.168.0.1",
            "127.0.0.1", "169.254.1.1", "100.100.1.1", "[::1]", "[fe80::1]", "fd12::5", "printer.home.arpa"
        ).forEach { assertTrue(it, PrivateAddress.isPrivate(it)) }
        listOf("example.com", "8.8.8.8", "172.32.0.1", "192.169.0.1", "100.128.0.1", "2001:db8::1",
            "134744072", "0x08080808", "local.example.com", "999.1.1.1", ""
        ).forEach { assertFalse(it, PrivateAddress.isPrivate(it)) }
    }
}
