package com.rembrowser.rembrowse.model

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import okhttp3.OkHttp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Which site "Clear cookies and site data" clears for a page ([ClearableSite.of]): the
 * registrable domain from the list of public suffixes, never the host cut at its dots. OkHttp is
 * given the context its list is read through, as SiteOriginsSiteTest explains.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ClearableSiteTest {

    @Before
    fun giveOkHttpTheContext() {
        OkHttp.initialize(ApplicationProvider.getApplicationContext())
    }

    private fun baseDomainOf(url: String) = ClearableSite.of(url)?.baseDomain

    @Test
    fun aSubdomainClearsTheWholeSite() {
        // Where Cloudflare's cf_clearance lives (.x.com), whichever host the page is on
        assertEquals("x.com", baseDomainOf("https://www.x.com/home"))
        assertEquals("x.com", baseDomainOf("https://api.x.com/1.1/"))
        assertEquals("x.com", baseDomainOf("https://x.com/"))
    }

    @Test
    fun aSiteUnderAPublicSuffixKeepsItsOwnName() {
        // github.io is a public suffix: foo's pages and bar's are different sites
        assertEquals("foo.github.io", baseDomainOf("https://foo.github.io/project/"))
        assertEquals("bbc.co.uk", baseDomainOf("https://www.bbc.co.uk/news"))
    }

    @Test
    fun addressesWithoutARegistrableDomainAreTheirOwnSite() {
        assertEquals("192.168.1.20", baseDomainOf("http://192.168.1.20:8080/"))
        assertEquals("localhost", baseDomainOf("http://localhost:3000/"))
        // Bracketed, as Gecko's ClearDataService compares IPv6 sites
        assertEquals("[::1]", baseDomainOf("http://[::1]:8080/"))
        assertEquals("[2001:db8::1]", baseDomainOf("https://[2001:db8::1]/"))
    }

    @Test
    fun aHostThatIsItselfAPublicSuffixHasNoSiteToClear() {
        // Clearing it would clear every site under it
        assertNull(ClearableSite.of("https://vercel.app/"))
        assertNull(ClearableSite.of("https://pages.dev/"))
        assertNull(ClearableSite.of("https://github.io/"))
        assertNull(ClearableSite.of("https://co.uk/"))
        // A single label other than localhost could be a top-level domain such as "ai"
        assertNull(ClearableSite.of("http://ai/"))
        // A site under such a suffix is still its own
        assertEquals("my-app.vercel.app", baseDomainOf("https://my-app.vercel.app/"))
    }

    @Test
    fun onlyWebAddressesHaveASite() {
        assertNull(ClearableSite.of("about:blank"))
        assertNull(ClearableSite.of("rem://settings/privacy"))
        assertNull(ClearableSite.of(""))
        assertNull(ClearableSite.of(null))
    }

    @Test
    fun theNameShownIsTheDomain() {
        assertEquals("x.com", ClearableSite.of("https://www.x.com/home")?.displayName)
    }

    @Test
    fun theNoticeNamesTheSiteOrEverySite() {
        assertEquals("Cleared cookies and site data for x.com", SiteDataNotice("x.com", cleared = true, serial = 1).message)
        assertEquals("Couldn't clear cookies and site data for x.com", SiteDataNotice("x.com", cleared = false, serial = 1).message)
        assertEquals("Cleared cookies and site data", SiteDataNotice(null, cleared = true, serial = 1).message)
    }
}
