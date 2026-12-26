package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.model.SearchEngine
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SearchEngineViewModelTest {

    private var ids = 0
    private val engine = FakeBrowserEngine()
    private val repository = FakeBrowserStateRepository()
    private val viewModel = BrowserViewModel(engine = engine, repository = repository, idGenerator = { "id-${++ids}" })
    private val settings get() = viewModel.uiState.value.settings

    private fun add(name: String = "Mine", address: String = "https://find.example/?q=%s"): String {
        assertTrue(viewModel.saveSearchEngine(null, name, address))
        return settings.customSearchEngines.last().id
    }

    @Test
    fun theChosenEngineSearchesEverywhere() {
        viewModel.setCustomSearchEngine(add())
        val tabId = viewModel.uiState.value.activeTabId!!

        viewModel.navigatePane(0, "red kite")
        assertEquals("https://find.example/?q=red%20kite", engine.sessions.getValue(tabId).loadedUrls.last())

        assertEquals("The tab it is in", viewModel.openShared("grey heron"), viewModel.uiState.value.activeTabId)
        assertEquals("https://find.example/?q=grey%20heron", viewModel.uiState.value.activeTab!!.url)
        val tabs = viewModel.uiState.value.tabs
        assertNull("Nothing in it", viewModel.openShared(" \n "))
        assertEquals(tabs, viewModel.uiState.value.tabs)
    }

    @Test
    fun editingAndChoosingABuiltInAgain() {
        val id = add()
        viewModel.setCustomSearchEngine(id)
        assertTrue(viewModel.saveSearchEngine(id, "Renamed", "other.example/%s"))
        assertEquals("https://other.example/%s", settings.searchUrl)
        assertEquals(1, settings.customSearchEngines.size)

        viewModel.setSearchEngine(SearchEngine.BING)
        assertEquals(SearchEngine.BING.queryUrl, settings.searchUrl)
    }

    @Test
    fun removingTheChosenEngineFallsBackToGoogle() {
        viewModel.setSearchEngine(SearchEngine.BRAVE)
        val id = add()
        viewModel.setCustomSearchEngine(id)

        viewModel.removeSearchEngine(id)

        assertNull(settings.customSearchEngineId)
        assertEquals(SearchEngine.GOOGLE, settings.searchEngine)
        assertEquals(SearchEngine.GOOGLE.queryUrl, repository.storedState.settings.searchUrl)
    }

    @Test
    fun removingAnotherEngineKeepsTheChoice() {
        viewModel.setSearchEngine(SearchEngine.BRAVE)
        viewModel.removeSearchEngine(add())
        assertEquals(SearchEngine.BRAVE, settings.searchEngine)
    }

    @Test
    fun aBadEngineIsNotSaved() {
        assertFalse(viewModel.saveSearchEngine(null, "", "https://find.example/?q=%s"))
        assertFalse(viewModel.saveSearchEngine(null, "Plain", "http://find.example/?q=%s"))
        assertTrue(settings.customSearchEngines.isEmpty())
    }
}
