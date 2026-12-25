package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import org.junit.Assert.assertEquals
import org.junit.Test

class HttpsOnlyViewModelTest {

    private val repository = FakeBrowserStateRepository()

    @Test
    fun itIsOffUntilTurnedOn_andTheEngineIsToldAtEveryStart() {
        val engine = FakeBrowserEngine()
        val viewModel = BrowserViewModel(engine, repository)
        assertEquals(false, engine.httpsOnly)

        viewModel.setHttpsOnly(true)
        assertEquals(true, engine.httpsOnly)

        val next = FakeBrowserEngine()
        BrowserViewModel(next, repository)
        assertEquals(true, next.httpsOnly)
    }
}
