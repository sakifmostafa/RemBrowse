package com.rembrowser.rembrowse.util

import com.rembrowser.rembrowse.model.BrowserTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UrlResolverTest {

    @Test
    fun resolveInput_preservesHttpAndHttpsUrls() {
        assertEquals("https://mozilla.org/en-US/", UrlResolver.resolveInput("https://mozilla.org/en-US/"))
        assertEquals("http://localhost:8080/test", UrlResolver.resolveInput("http://localhost:8080/test"))
    }

    @Test(timeout = 5_000)
    fun resolveShared_takesNoTimeOverAnEndlessText() {
        assertEquals("https://a", UrlResolver.resolveShared("https://a" + ")".repeat(2_000_000)))
        assertEquals("https://a/(b)", UrlResolver.resolveShared("(see https://a/(b))"))
        assertEquals("https://a/[b]", UrlResolver.resolveShared("[https://a/[b]]."))
    }

    @Test
    fun resolveInput_addsHttpsToBareDomains() {
        assertEquals("https://github.com", UrlResolver.resolveInput("github.com"))
        assertEquals("https://addons.mozilla.org/en-US/android/", UrlResolver.resolveInput("addons.mozilla.org/en-US/android/"))
        assertEquals("http://localhost:3000", UrlResolver.resolveInput("localhost:3000"))
        assertEquals("http://app.localhost:3000/a", UrlResolver.resolveInput("app.localhost:3000/a"))
        assertEquals("https://localhost.example.com", UrlResolver.resolveInput("localhost.example.com"))
        assertEquals("http://192.168.1.10:8000", UrlResolver.resolveInput("192.168.1.10:8000"))
    }

    @Test
    fun homePageAddress_completesAddressesAsTheAddressBarDoes() {
        assertEquals("https://example.com", UrlResolver.homePageAddress("example.com"))
        assertEquals("https://example.com/start?x=1", UrlResolver.homePageAddress("  example.com/start?x=1 "))
        assertEquals("https://mozilla.org/en-US/", UrlResolver.homePageAddress("https://mozilla.org/en-US/"))
        assertEquals("http://intranet.example", UrlResolver.homePageAddress("http://intranet.example"))
        assertEquals("http://localhost:3000", UrlResolver.homePageAddress("localhost:3000"))
        assertEquals("http://192.168.1.10", UrlResolver.homePageAddress("192.168.1.10"))
        assertEquals("https://bücher.de", UrlResolver.homePageAddress("bücher.de"))
    }

    @Test
    fun homePageAddress_refusesWhatIsNotAWebAddress() {
        listOf(
            "", "   ", "rem browse", "3.14", "news", "rem://settings", "about:blank", "file:///sdcard/a.html",
            "javascript:alert(1)", "data:text/html,hi", "https://", "https:///path", "ftp://example.com"
        ).forEach { input ->
            assertEquals("\"$input\"", null, UrlResolver.homePageAddress(input))
        }
    }

    @Test
    fun resolveInput_preservesAboutSchemes() {
        assertEquals("about:blank", UrlResolver.resolveInput("about:blank"))
        assertEquals("about:config", UrlResolver.resolveInput("about:config"))
    }

    @Test
    fun resolveInput_convertsSearchTermsToSearchUrl() {
        assertEquals(
            "https://www.google.com/search?q=kotlin+jetpack+compose",
            UrlResolver.resolveInput("kotlin jetpack compose")
        )
        assertEquals(
            "https://www.google.com/search?q=weather",
            UrlResolver.resolveInput("  weather  ")
        )
    }

    @Test
    fun extractDisplayHost_stripsWwwAndExtractsDomain() {
        assertEquals("github.com", UrlResolver.extractDisplayHost("https://www.github.com/mozilla"))
        assertEquals("addons.mozilla.org", UrlResolver.extractDisplayHost("https://addons.mozilla.org/api/v5/"))
        assertEquals("about:blank", UrlResolver.extractDisplayHost("about:blank"))
    }

    @Test
    fun isValidExtensionUri_validatesSupportedSchemes() {
        assertTrue(UrlResolver.isValidExtensionUri("https://addons.mozilla.org/firefox/downloads/file/1234/ublock.xpi"))
        assertTrue(UrlResolver.isValidExtensionUri("file:///data/user/0/com.rembrowser.rembrowse/cache/ext.xpi"))
        assertTrue(UrlResolver.isValidExtensionUri("resource://android/assets/ext/"))
        assertFalse(UrlResolver.isValidExtensionUri(""))
        assertFalse(UrlResolver.isValidExtensionUri("javascript:alert(1)"))
        // Extension packages are code: never accept them over an unencrypted connection
        assertFalse(UrlResolver.isValidExtensionUri("http://example.com/extension.xpi"))
    }

    @Test
    fun resolveInput_treatsNumbersAndVersionsAsSearchesNotHosts() {
        assertEquals("https://www.google.com/search?q=3.14", UrlResolver.resolveInput("3.14"))
        assertEquals("https://www.google.com/search?q=v1.2.3", UrlResolver.resolveInput("v1.2.3"))
        assertEquals("https://www.google.com/search?q=e.g", UrlResolver.resolveInput("e.g"))
        // ...while real addresses, including ones with a query or an IDN host, still load
        assertEquals("https://example.com?q=1", UrlResolver.resolveInput("example.com?q=1"))
        assertEquals("https://münchen.de", UrlResolver.resolveInput("münchen.de"))
        assertEquals("http://localhost", UrlResolver.resolveInput("localhost"))
    }

    @Test
    fun resolveInput_sendsSearchesToTheChosenEngine() {
        // Not the default engine, so this can only pass if the argument is honoured
        val brave = "https://search.brave.com/search?q="
        assertEquals("https://search.brave.com/search?q=kotlin+flow", UrlResolver.resolveInput("kotlin flow", brave))
        assertEquals("An address is not a search", "https://github.com", UrlResolver.resolveInput("github.com", brave))
        assertEquals("rem://settings/privacy", UrlResolver.resolveInput("rem://settings/privacy", brave))
    }

    @Test
    fun resolveInput_searchesWithGoogleWhenNoEngineIsGiven() {
        assertEquals("https://www.google.com/search?q=", UrlResolver.DEFAULT_SEARCH_ENGINE_PREFIX)
        assertEquals("https://www.google.com/search?q=kotlin+flow", UrlResolver.resolveInput("kotlin flow"))
    }

    @Test
    fun resolveInput_blankInputMeansTheStartPage() {
        assertEquals("about:blank", UrlResolver.resolveInput("   "))
    }

    @Test
    fun toDisplayUrl_keepsTheAddressButTidiesTheRootSlash() {
        assertEquals("https://www.archdaily.com", UrlResolver.toDisplayUrl("https://www.archdaily.com/"))
        assertEquals("https://example.com/docs/", UrlResolver.toDisplayUrl("https://example.com/docs/"))
        assertEquals("http://localhost:3000", UrlResolver.toDisplayUrl("http://localhost:3000/"))
        assertEquals("about:config", UrlResolver.toDisplayUrl("about:config"))
        assertEquals("The start page shows an empty address bar", "", UrlResolver.toDisplayUrl("about:blank"))
    }

    @Test
    fun isWebUrl_acceptsOnlyHttpAndHttps() {
        assertTrue(UrlResolver.isWebUrl("https://example.com"))
        assertTrue(UrlResolver.isWebUrl("HTTP://example.com"))
        assertFalse(UrlResolver.isWebUrl("file:///data/data/com.rembrowser.rembrowse/files/secret"))
        assertFalse(UrlResolver.isWebUrl("javascript:alert(1)"))
        assertFalse(UrlResolver.isWebUrl("about:config"))
        assertFalse(UrlResolver.isWebUrl("moz-extension://abc/options.html"))
        assertFalse(UrlResolver.isWebUrl("intent://example.com#Intent;end"))
    }

    @Test
    fun faviconUrl_pointsAtTheSiteRootAndSkipsNonWebPages() {
        assertEquals("https://github.com/favicon.ico", UrlResolver.faviconUrl("https://github.com/mozilla/gecko?tab=1"))
        assertEquals("http://localhost:3000/favicon.ico", UrlResolver.faviconUrl("http://localhost:3000/app"))
        assertEquals(null, UrlResolver.faviconUrl("about:blank"))
        assertEquals(null, UrlResolver.faviconUrl("file:///sdcard/page.html"))
    }

    @Test
    fun monogram_usesTheFirstLetterOfTheHost() {
        assertEquals("G", UrlResolver.monogram("https://www.github.com/mozilla"))
        assertEquals("1", UrlResolver.monogram("http://192.168.1.10:8000"))
        assertEquals("C", UrlResolver.monogram("about:config"))
        assertEquals("N", UrlResolver.monogram("about:blank", "New tab"))
        assertEquals("•", UrlResolver.monogram("", ""))
    }

    @Test
    fun aSite_isFoundInAddressesUriCannotRead() {
        listOf(
            "https://example.com/a|b", "https://www.example.com/a?q={x}", "https://example.com/a?x=1^2",
            "https://example.com/a[1]", "https://example.com/s?f[0]=x|y", "https://ann:secret@example.com/a|b"
        ).forEach {
            assertEquals(it, "example.com", UrlResolver.extractDisplayHost(it))
            assertEquals(it, "E", UrlResolver.monogram(it))
        }
        assertEquals("https://example.com/favicon.ico", UrlResolver.faviconUrl("https://example.com/a|b"))
        assertEquals("http://example.com:8080/favicon.ico", UrlResolver.faviconUrl("http://example.com:8080/a|b"))

        // As it is written, so that its letter is its own; asked for in ASCII
        assertEquals("b\u00fccher.de", UrlResolver.extractDisplayHost("https://www.b\u00fccher.de/a"))
        assertEquals("B", UrlResolver.monogram("https://b\u00fccher.de/a"))
        assertEquals("https://xn--bcher-kva.de/favicon.ico", UrlResolver.faviconUrl("https://b\u00fccher.de/a"))
        assertEquals("M", UrlResolver.monogram("https://my_shop.example/"))
        assertEquals("https://my_shop.example/favicon.ico", UrlResolver.faviconUrl("https://my_shop.example/"))
    }

    @Test
    fun aBackslashInAnAddress_doesNotPassItOffAsAnotherSites() {
        val address = "https://a.example\\@b.example/"
        assertEquals("a.example", UrlResolver.extractDisplayHost(address))
        assertEquals("https://a.example/favicon.ico", UrlResolver.faviconUrl(address))
    }

    @Test
    fun whatHasNoSite_isShownAsItIs() {
        listOf("https://", "https:///a|b", "mailto:ann@example.com", "some words", "data:text/html,a|b").forEach {
            assertEquals(it, UrlResolver.extractDisplayHost(it))
            assertEquals(it, null, UrlResolver.faviconUrl(it))
        }
    }

    @Test
    fun resolveShared_findsTheAddressAmongTheWords() {
        listOf(
            "https://example.com/a?b=c#d" to "https://example.com/a?b=c#d",
            "Look at this: https://example.com/a." to "https://example.com/a",
            "Title\nhttps://example.com/a\nsent from an app" to "https://example.com/a",
            "(see https://example.com/a)" to "https://example.com/a",
            "“https://example.com/a”, they said" to "https://example.com/a",
            "https://en.wikipedia.org/wiki/Mercury_(planet)" to "https://en.wikipedia.org/wiki/Mercury_(planet)",
            "HTTPS://Example.com and http://other.example" to "HTTPS://Example.com",
            "example.com/a" to "https://example.com/a"
        ).forEach { (text, address) -> assertEquals(text, address, UrlResolver.resolveShared(text)) }
    }

    @Test
    fun resolveShared_searchesForWords_andOpensNoOtherKindOfAddress() {
        val brave = "https://search.brave.com/search?q="
        assertEquals("${brave}best+ramen+nearby", UrlResolver.resolveShared(" best ramen nearby ", brave))
        listOf("file:///sdcard/a.html", "about:config", "javascript:alert(1)", "rem://settings", "data:text/html,x", "https://").forEach {
            val opened = UrlResolver.resolveShared(it, brave)!!
            assertTrue("$it → $opened", opened.startsWith(brave))
        }
        assertNull(UrlResolver.resolveShared("  \n "))
        assertTrue("A whole article is no search", UrlResolver.resolveShared("word ".repeat(100_000), brave)!!.length < 1_000)
    }

    @Test
    fun toSiteDisplay_isThePagesSite_andNothingForOtherAddresses() {
        mapOf(
            "https://www.archdaily.com/a?b#c" to "www.archdaily.com",
            "blob:https://evil.example/1-2#https://accounts.google.com" to "evil.example",
            "http://user:pw@example.com:8080/" to "example.com:8080",
            "https://accounts.google.com@evil.example/" to "evil.example",
            "http://localhost:3000/x" to "localhost:3000",
            "rem://settings/tabs" to null,
            "about:blank#https://accounts.google.com" to null,
            "data:text/html,https://accounts.google.com" to null,
            BrowserTab.NEW_TAB_URL to null,
            "" to null
        ).forEach { (url, shown) -> assertEquals(url, shown, UrlResolver.toSiteDisplay(url)) }
    }
}
