package com.rembrowser.rembrowse.util

import com.rembrowser.rembrowse.engine.GeckoBrowserEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.geckoview.WebRequestError
import java.util.Base64

class ErrorPagesTest {

    @Test
    fun buildHtml_showsTheMessageAndARetryLinkForWebAddresses() {
        val html = ErrorPages.buildHtml("https://example.com/page", "Site not found", "Check the address.")

        assertTrue(html.contains("<h1>Site not found</h1>"))
        assertTrue(html.contains("Check the address."))
        assertTrue(html.contains("""<a class="retry" href="https://example.com/page""""))
        assertTrue(html.contains(""">Try again</a>"""))
    }

    /**
     * The page has the address that failed. A link there with a # in it only looks for that place in
     * the page itself, so nothing was tried again.
     */
    @Test
    fun buildHtml_triesAgainByLoadingThePageAgain_notByFollowingItsLink() {
        val html = ErrorPages.buildHtml("https://example.com/page#part", "Site not found", "Check the address.")

        assertTrue(html.contains("""href="https://example.com/page#part" onclick="location.reload(); return false">Try again</a>"""))
    }

    @Test
    fun buildHtml_escapesTheFailedUrlSoItCannotInjectMarkup() {
        val hostile = "https://example.com/\"><script>alert(1)</script>"
        val html = ErrorPages.buildHtml(hostile, "<b>Title</b>", "A & B")

        assertFalse("Raw script tags must never reach the page", html.contains("<script>"))
        assertTrue(html.contains("&lt;script&gt;alert(1)&lt;/script&gt;"))
        assertTrue(html.contains("&quot;&gt;"))
        assertTrue(html.contains("&lt;b&gt;Title&lt;/b&gt;"))
        assertTrue(html.contains("A &amp; B"))
    }

    @Test
    fun buildHtml_offersNoRetryLinkForNonWebSchemes() {
        val html = ErrorPages.buildHtml("javascript:alert(1)", "That address isn't valid", "Check it.")
        assertFalse(html.contains("class=\"retry\" href"))
    }

    @Test
    fun buildDataUrl_isASelfContainedBase64Page() {
        val url = ErrorPages.buildDataUrl("https://example.com", "You're offline", "Check your connection.")
        val prefix = "data:text/html;charset=utf-8;base64,"

        assertTrue(url.startsWith(prefix))
        val decoded = String(Base64.getDecoder().decode(url.removePrefix(prefix)), Charsets.UTF_8)
        assertEquals(ErrorPages.buildHtml("https://example.com", "You're offline", "Check your connection."), decoded)
        assertTrue(decoded.contains("You&#39;re offline"))
    }

    @Test
    fun theSecureConnectionsPageOffersGoingBackOrOpeningAnyway() {
        val html = ErrorPages.buildHttpsOnlyHtml("https://example.com/\"><script>x</script>", openAtOnce = false)

        assertTrue(html.contains(">Go back</button>"))
        assertTrue(html.contains(">Open anyway</button>"))
        assertFalse(
            "Nothing opens by itself for a site on the internet",
            html.contains("<script>document.reloadWithHttpsOnlyException()</script>")
        )
    }

    @Test
    fun openAnywayWaitsASecond_andAgainAfterThePageLosesTheFocus() {
        val html = ErrorPages.buildHttpsOnlyHtml("https://example.com/", openAtOnce = false)

        assertTrue("Disabled as the page shows", html.contains("id=\"open\" aria-disabled=\"true\""))
        assertTrue(html.contains("if (open.hasAttribute('aria-disabled')) wait(); else document.reloadWithHttpsOnlyException();"))
        assertTrue(html.contains("}, 1000);"))
        assertTrue(html.contains("addEventListener('blur', hold);"))
        assertTrue(html.contains("addEventListener('focus', function () { if (open.hasAttribute('aria-disabled')) wait(); });"))
        assertFalse("No way round the wait", html.contains("onclick=\"document.reload"))
    }

    @Test
    fun aLocalServerIsOpenedWithoutAsking() {
        val html = ErrorPages.buildHttpsOnlyHtml("https://nas.local/", openAtOnce = true)
        assertTrue(html.contains("<script>document.reloadWithHttpsOnlyException()</script>"))
    }

    private fun pageFor(code: Int, category: Int) =
        GeckoBrowserEngine.describeLoadError(WebRequestError(code, category))

    @Test
    fun androidRefusingTheLocalNetworkHasItsOwnPage() {
        assertEquals(
            "Local network access blocked" to
                "Android didn't let RemBrowse connect to devices on your network, so the page couldn't be loaded.",
            pageFor(WebRequestError.ERROR_LOCAL_NETWORK_ACCESS_DENIED, WebRequestError.ERROR_CATEGORY_NETWORK)
        )
    }

    @Test
    fun aHarmfulAddOnPageHasItsOwnPage() {
        assertEquals(
            "Dangerous add-on blocked" to
                "This page was reported as distributing a harmful add-on and has been blocked to protect you.",
            pageFor(WebRequestError.ERROR_HARMFULADDON_URI, WebRequestError.ERROR_CATEGORY_SAFEBROWSING)
        )
    }

    @Test
    fun anErrorWithoutAPageOfItsOwnGetsTheGeneralOne() {
        assertEquals(
            "This page couldn't be loaded" to "Something went wrong while loading the page.",
            pageFor(WebRequestError.ERROR_UNKNOWN, WebRequestError.ERROR_CATEGORY_UNKNOWN)
        )
    }
}
