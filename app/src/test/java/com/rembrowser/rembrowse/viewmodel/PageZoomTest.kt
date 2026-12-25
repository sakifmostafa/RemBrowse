package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.model.BrowserSettings
import com.rembrowser.rembrowse.model.BrowserUiState
import com.rembrowser.rembrowse.model.PageZoom
import com.rembrowser.rembrowse.model.ZoomChange
import com.rembrowser.rembrowse.model.forToolbar
import com.rembrowser.rembrowse.model.zoomOf
import com.rembrowser.rembrowse.model.zoomed
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Zooming pages: the levels, which pages share one, and what is remembered. */
class PageZoomTest {

    private val engine = FakeBrowserEngine()
    private val repository = FakeBrowserStateRepository()
    private val vm = BrowserViewModel(engine, repository)

    private val settings get() = vm.uiState.value.settings
    private val zoom get() = settings.zoomFor(vm.uiState.value.activeTab!!.url)

    private fun open(url: String) = vm.navigatePane(0, url)

    @Test
    fun levels_stepUpAndDownAndStopAtTheEnds() {
        assertEquals(110, PageZoom.larger(100))
        assertEquals(90, PageZoom.smaller(100))
        assertEquals(200, PageZoom.larger(200))
        assertEquals(50, PageZoom.smaller(50))
    }

    @Test
    fun aSiteIsItsHost_whateverTheSchemeOrPort() {
        assertEquals("example.com", PageZoom.siteOf("https://Example.com/a?b"))
        assertEquals("example.com", PageZoom.siteOf("http://example.com:8080/"))
        assertEquals("news.example.com", PageZoom.siteOf("https://news.example.com/"))
        assertEquals("::1", PageZoom.siteOf("http://[::1]:3000/"))
        assertNull(PageZoom.siteOf("rem://settings"))
        assertNull(PageZoom.siteOf("about:blank"))
        assertNull(PageZoom.siteOf("moz-extension://abc/page.html"))
    }

    @Test
    fun zoom_isKeptForTheSiteAndLeavesOthersAlone() {
        open("https://example.com/a")
        vm.zoomPage(ZoomChange.LARGER)
        vm.zoomPage(ZoomChange.LARGER)
        assertEquals(125, zoom)
        assertEquals(100 to mapOf("example.com" to 125), engine.pageZoom)

        open("https://other.org/")
        assertEquals(100, zoom)
        open("https://example.com/b")
        assertEquals(125, zoom)

        // The next start loads its pages with it
        val nextEngine = FakeBrowserEngine()
        BrowserViewModel(nextEngine, repository)
        assertEquals(100 to mapOf("example.com" to 125), nextEngine.pageZoom)
    }

    @Test
    fun aSiteBackAtTheDefault_followsItAgain() {
        open("https://example.com/")
        vm.zoomPage(ZoomChange.LARGER)
        vm.zoomPage(ZoomChange.SMALLER)
        assertEquals(emptyMap<String, Int>(), settings.siteZoom)

        vm.zoomPage(ZoomChange.SMALLER)
        vm.setDefaultPageZoom(125)
        assertEquals("Its own zoom stays", 90, zoom)
        vm.zoomPage(ZoomChange.RESET)
        assertEquals(125, zoom)
        assertEquals(125 to emptyMap<String, Int>(), engine.pageZoom)
    }

    @Test
    fun theDefault_takesOnlyLevelsThereAre() {
        vm.setDefaultPageZoom(123)
        assertEquals(100, settings.pageZoom)
        vm.setDefaultPageZoom(150)
        assertEquals(150, settings.pageZoom)
    }

    @Test
    fun forgettingTheSites_keepsTheDefault() {
        open("https://example.com/")
        vm.setDefaultPageZoom(110)
        vm.zoomPage(ZoomChange.LARGER)
        vm.forgetSiteZoom()
        assertEquals(110 to emptyMap<String, Int>(), engine.pageZoom)
    }

    @Test
    fun pagesOfTheBrowsersOwn_haveNoZoom() {
        vm.zoomPage(ZoomChange.LARGER)
        vm.openSettings()
        vm.zoomPage(ZoomChange.LARGER)
        assertEquals(100 to emptyMap<String, Int>(), engine.pageZoom)
    }

    @Test
    fun theWheel_zoomsThePageUnderThePointer_onlyWhileItIsOnScreen() {
        val first = vm.uiState.value.activeTabId!!
        open("https://example.com/")
        engine.sessions.getValue(first).simulateZoomWheel(ZoomChange.LARGER)
        assertEquals(mapOf("example.com" to 110), settings.siteZoom)

        vm.openNewTab("https://other.org/")
        engine.sessions.getValue(first).simulateZoomWheel(ZoomChange.LARGER)
        assertEquals(mapOf("example.com" to 110), settings.siteZoom)
    }

    @Test
    fun onlySoManySitesAreKept_theOnesSetLast() {
        repeat(PageZoom.MAX_SITES + 1) { n ->
            open("https://site$n.example/")
            vm.zoomPage(ZoomChange.LARGER)
        }
        assertEquals(PageZoom.MAX_SITES, settings.siteZoom.size)
        assertNull(settings.siteZoom["site0.example"])
        assertEquals(110, settings.siteZoom["site${PageZoom.MAX_SITES}.example"])
    }

    @Test
    fun aPrivateTabsZoom_isKeptApart_andNeverInTheSettings() {
        val url = "https://example.com/a"
        val ordinary = BrowserUiState(settings = BrowserSettings(siteZoom = mapOf("example.com" to 150)))
        assertEquals("It starts from the site's own", 150, ordinary.zoomOf(url, isPrivate = true))

        val larger = ordinary.zoomed(ZoomChange.LARGER, url, isPrivate = true)!!
        assertEquals(175, larger.zoomOf(url, isPrivate = true))
        assertEquals(150, larger.zoomOf(url))
        assertEquals(ordinary.settings, larger.settings)
        assertEquals("The toolbar shows it", larger.privateZoom, larger.forToolbar().privateZoom)

        val reset = larger.zoomed(ZoomChange.RESET, url, isPrivate = true)!!
        assertEquals(100, reset.zoomOf(url, isPrivate = true))
        assertEquals(150, reset.zoomOf(url))

        val back = larger.zoomed(ZoomChange.SMALLER, url, isPrivate = true)!!
        assertEquals("As outside, so nothing to keep", emptyMap<String, Int>(), back.privateZoom)
        assertNull(ordinary.zoomed(ZoomChange.RESET, "rem://settings", isPrivate = true))
    }

    @Test
    fun anOrdinaryTabsZoom_leavesThePrivateOnesAlone() {
        val url = "https://example.com/"
        val state = BrowserUiState(privateZoom = mapOf("example.com" to 125))
        assertEquals(100, state.zoomOf(url))
        val zoomed = state.zoomed(ZoomChange.LARGER, url)!!
        assertEquals(mapOf("example.com" to 110), zoomed.settings.siteZoom)
        assertEquals(state.privateZoom, zoomed.privateZoom)
    }

    @Test
    fun aBrowserThatHandedOver_leavesTheZoomToTheNewerOne() {
        val engine = FakeBrowserEngine()
        val old = BrowserViewModel(engine, FakeBrowserStateRepository())
        old.navigatePane(0, "https://example.com/")
        old.handOver()
        val before = engine.pageZoom
        old.zoomPage(ZoomChange.LARGER)
        assertEquals(before, engine.pageZoom)
    }
}
