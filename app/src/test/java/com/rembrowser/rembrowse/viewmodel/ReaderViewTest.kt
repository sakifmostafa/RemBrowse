package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.model.ReaderState
import com.rembrowser.rembrowse.model.ReaderStyle
import com.rembrowser.rembrowse.model.ReaderTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The reader view as the rest of the browser sees it: opening, Back, and what is remembered. */
class ReaderViewTest {

    private val engine = FakeBrowserEngine()
    private val repository = FakeBrowserStateRepository()
    private val vm = BrowserViewModel(engine, repository)
    private val state get() = vm.uiState.value
    private val tab get() = state.activeTab!!
    private val page get() = engine.sessions.getValue(tab.id)

    private fun openArticle() {
        vm.navigatePane(0, "https://example.com/story")
        page.simulateReader(ReaderState.AVAILABLE)
    }

    @Test
    fun onlyAnArticle_opensInTheReader() {
        vm.navigatePane(0, "https://example.com/")
        vm.toggleReader()
        assertTrue(engine.readersOpened.isEmpty())

        page.simulateReader(ReaderState.AVAILABLE)
        vm.toggleReader()
        assertEquals(listOf(tab.id to ReaderStyle()), engine.readersOpened)
        assertFalse("Not before the page says so", tab.showsReader)
        page.simulateReader(ReaderState.OPEN)
        assertTrue(tab.showsReader)
        assertEquals("The address stays the article's", "https://example.com/", tab.url)
    }

    @Test
    fun back_closesTheReaderFirst_andOnlyOnce() {
        openArticle()
        assertFalse(state.canNavigateBack(tab))
        page.simulateReader(ReaderState.OPEN)
        assertTrue("Even at the tab's first page", state.canNavigateBack(tab))
        vm.goBack(pageFirst = true)
        assertEquals(listOf(tab.id), engine.readersClosed)
        assertEquals(ReaderState.AVAILABLE, tab.reader)
        vm.goBack()
        assertEquals("The next one is the page's", 1, engine.readersClosed.size)
    }

    @Test
    fun theLook_isRemembered_andReachesArticlesOpen() {
        openArticle()
        val sepia = ReaderStyle(size = 24, theme = ReaderTheme.SEPIA)
        vm.setReaderStyle(sepia)
        assertEquals(sepia, engine.readersStyle)
        val next = BrowserViewModel(FakeBrowserEngine(), repository)
        assertEquals(sepia, next.uiState.value.settings.reader)
        assertEquals("An open reader is not saved", ReaderState.NONE, next.uiState.value.activeTab!!.reader)
    }

    @Test
    fun aPageWithoutAnArticleAfterAll_saysSo() {
        openArticle()
        vm.toggleReader()
        page.simulateReaderFailed()
        page.simulateReader(ReaderState.NONE)
        assertNotNull(vm.readerFailure.value)
        assertFalse(tab.showsReader)
        vm.dismissReaderFailure()
        assertNull(vm.readerFailure.value)
    }

    @Test
    fun sizes_stopAtTheEnds() {
        val largest = ReaderStyle(size = ReaderStyle.SIZES.last())
        assertEquals(largest, largest.larger())
        assertEquals(ReaderStyle(size = 17), ReaderStyle().smaller())
    }
}
