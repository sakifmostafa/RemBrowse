package com.rembrowser.rembrowse.viewmodel

import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.model.ClearableSite
import com.rembrowser.rembrowse.model.LayoutMode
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

    /** What More names for the page in [tabId] when it is opened, and hands back on a click. */
    private fun menuSite(tabId: String = "tab-1"): ClearableSite =
        ClearableSite.of(viewModel.uiState.value.tabs.first { it.id == tabId }.url)!!

    @Test
    fun thePageSiteIsClearedWholeThenThePageReloads() {
        engine.holdSiteDataClears = true

        viewModel.clearSiteData("tab-1", menuSite())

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
    fun thePageIsStoppedBeforeTheClearStarts() {
        viewModel.clearSiteData("tab-1", menuSite())

        // Stopped by the time the engine was asked, so a load can't store the cookie again
        assertEquals(1, engine.stopsAtLastSiteDataClear["tab-1"])
        assertEquals(1, page.stopCount)
    }

    @Test
    fun theSiteClearedIsTheOneTheMenuNamedEvenIfThePageMovedOn() {
        val named = menuSite()
        // The page goes to another site while the menu is open
        page.simulatePageLoad("https://example.org/", "Example")

        viewModel.clearSiteData("tab-1", named)

        assertEquals(listOf("x.com"), engine.clearedSiteDataDomains)
        assertEquals("Cleared cookies and site data for x.com", viewModel.siteDataNotice.value?.message)
    }

    @Test
    fun aTabThatLeftTheSiteDuringTheClearIsNotReloaded() {
        engine.holdSiteDataClears = true
        viewModel.clearSiteData("tab-1", menuSite())

        page.simulatePageLoad("https://example.org/", "Example")
        engine.finishSiteDataClears()

        assertEquals(0, page.reloadCount)
        // The site was still cleared, so the note still says so
        assertEquals("Cleared cookies and site data for x.com", viewModel.siteDataNotice.value?.message)
    }

    @Test
    fun aTabStillOnTheSiteIsReloadedOnAnotherOfItsPages() {
        engine.holdSiteDataClears = true
        viewModel.clearSiteData("tab-1", menuSite())

        page.simulatePageLoad("https://x.com/explore", "Explore / X")
        engine.finishSiteDataClears()

        assertEquals(1, page.reloadCount)
    }

    @Test
    fun aFailedClearLeavesThePageAndSaysSo() {
        engine.siteDataClearSucceeds = false

        viewModel.clearSiteData("tab-1", menuSite())

        assertEquals(0, page.reloadCount)
        val notice = viewModel.siteDataNotice.value!!
        assertFalse(notice.cleared)
        assertEquals("Couldn't clear cookies and site data for x.com", notice.message)
    }

    @Test
    fun inASplitOnlyThePaneAskedForIsClearedAndReloaded() {
        viewModel.setLayoutMode(LayoutMode.SPLIT_1X2)
        val right = viewModel.openNewTab("https://foo.github.io/blog/", assignToPane = 1)
        assertEquals("tab-1", viewModel.uiState.value.tabForPane(0)?.id)
        engine.sessions.getValue(right).simulatePageLoad("https://foo.github.io/blog/", "Blog")

        viewModel.clearSiteData(right, menuSite(right))

        assertEquals(listOf("foo.github.io"), engine.clearedSiteDataDomains)
        assertEquals(1, engine.sessions.getValue(right).reloadCount)
        assertEquals(0, page.reloadCount)
        assertEquals(0, page.stopCount)
    }

    @Test
    fun aPageThatIsNotAWebSiteHasNothingToClear() {
        viewModel.openSettings(SettingsSection.PRIVACY)
        val settingsTab = viewModel.uiState.value.activeTab!!.id

        viewModel.clearSiteData(settingsTab, menuSite())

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
        viewModel.clearSiteData("tab-1", menuSite())
        val first = viewModel.siteDataNotice.value
        viewModel.clearSiteData("tab-1", menuSite())
        val second = viewModel.siteDataNotice.value

        // Alike in words, so only the serial lets the notice show for its full time again
        assertEquals(first?.message, second?.message)
        assertTrue(first != second)

        viewModel.dismissSiteDataNotice()
        assertNull(viewModel.siteDataNotice.value)
    }
}
