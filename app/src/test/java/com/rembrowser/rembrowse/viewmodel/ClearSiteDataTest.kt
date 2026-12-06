package com.rembrowser.rembrowse.viewmodel

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.model.SettingsSection
import okhttp3.OkHttp
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * Clear cookies and site data, from More for the page's site and from Settings for every site.
 * Robolectric, for the list of public suffixes the site is read from (see ClearableSiteTest).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ClearSiteDataTest {

    private lateinit var engine: FakeBrowserEngine
    private lateinit var viewModel: BrowserViewModel
    private var idCounter = 0

    @Before
    fun setUp() {
        OkHttp.initialize(ApplicationProvider.getApplicationContext())
        engine = FakeBrowserEngine()
        viewModel = BrowserViewModel(engine, FakeBrowserStateRepository(), idGenerator = { "tab-${++idCounter}" })
        engine.sessions.getValue("tab-1").simulatePageLoad("https://www.x.com/home", "Home / X")
    }

    private val page get() = engine.sessions.getValue("tab-1")

    @Test
    fun thePageSiteIsClearedWholeThenThePageReloads() {
        engine.holdSiteDataClears = true

        viewModel.clearSiteData()

        // The registrable domain, so the cookies set for .x.com go too
        assertEquals(listOf("x.com"), engine.clearedSiteDataDomains)
        // Reloading before the engine is done would let the page find its old cookies
        assertEquals(0, page.reloadCount)
        assertNull(viewModel.siteDataNotice.value)

        engine.finishSiteDataClears()

        assertEquals(1, page.reloadCount)
        assertEquals("Cleared cookies and site data for x.com", viewModel.siteDataNotice.value?.message)
    }

    @Test
    fun aFailedClearLeavesThePageAndSaysSo() {
        engine.siteDataClearSucceeds = false

        viewModel.clearSiteData()

        assertEquals(0, page.reloadCount)
        val notice = viewModel.siteDataNotice.value!!
        assertFalse(notice.cleared)
        assertEquals("Couldn't clear cookies and site data for x.com", notice.message)
    }

    @Test
    fun theActionFollowsThePaneItIsFor() {
        val other = viewModel.openNewTab("https://foo.github.io/blog/")
        engine.sessions.getValue(other).simulatePageLoad("https://foo.github.io/blog/", "Blog")

        viewModel.clearSiteData()

        assertEquals(listOf("foo.github.io"), engine.clearedSiteDataDomains)
        assertEquals(1, engine.sessions.getValue(other).reloadCount)
        assertEquals(0, page.reloadCount)
    }

    @Test
    fun aPageThatIsNotAWebSiteHasNothingToClear() {
        viewModel.openSettings(SettingsSection.PRIVACY)

        viewModel.clearSiteData()

        assertTrue(engine.clearedSiteDataDomains.isEmpty())
        assertNull(viewModel.siteDataNotice.value)
    }

    @Test
    fun everySiteIsClearedWithoutReloadingThePages() {
        viewModel.clearAllSiteData()

        assertEquals(1, engine.allSiteDataClears)
        assertTrue(engine.clearedSiteDataDomains.isEmpty())
        assertEquals(0, page.reloadCount)
        assertEquals("Cleared cookies and site data", viewModel.siteDataNotice.value?.message)
    }

    @Test
    fun aSecondClearIsANewNoticeAndDismissingRemovesIt() {
        viewModel.clearSiteData()
        val first = viewModel.siteDataNotice.value
        viewModel.clearSiteData()
        val second = viewModel.siteDataNotice.value

        // Alike in words, so only the serial lets the notice show for its full time again
        assertEquals(first?.message, second?.message)
        assertTrue(first != second)

        viewModel.dismissSiteDataNotice()
        assertNull(viewModel.siteDataNotice.value)
    }
}
