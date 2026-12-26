package com.rembrowser.rembrowse.data

import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.PersistedBrowserState
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Test

/** That a tab's links open beside it, in the saved state: plain JVM, on encode/decode alone. */
class LinksBesidePersistenceTest {

    private val encode = SharedPrefsBrowserStateRepository.Companion::encode
    private val decode = SharedPrefsBrowserStateRepository.Companion::decode

    private val feed = BrowserTab("t1", "https://feed.example/", "Feed", opensLinksBeside = true)
    private val mail = BrowserTab("t2", "https://mail.example/", "Mail")
    private val state = PersistedBrowserState(tabs = listOf(feed, mail), paneTabIds = listOf("t1", "t2"))

    private fun tabsIn(json: JSONObject): List<JSONObject> =
        json.getJSONArray("tabs").let { tabs: JSONArray -> (0 until tabs.length()).map(tabs::getJSONObject) }

    @Test
    fun itSurvivesARoundTrip_withItsTab() {
        assertEquals(listOf(true, false), decode(encode(state)).tabs.map { it.opensLinksBeside })
        assertEquals(state.tabs, decode(encode(state)).tabs)
    }

    @Test
    fun onlyATabThatHasItOn_isSavedWithMoreThanBefore() {
        val before = setOf("id", "url", "title", "desktopMode")
        val (first, second) = tabsIn(JSONObject(encode(state))).map { it.keys().asSequence().toSet() }
        assertEquals("An older version finds all it knows", before + "linksBeside", first)
        assertEquals(before, second)
    }

    @Test
    fun aStateOfAnOlderVersion_hasItOff() {
        val older = JSONObject(encode(state)).also { json -> tabsIn(json).forEach { it.remove("linksBeside") } }
        assertFalse(decode(older.toString()).tabs.any { it.opensLinksBeside })
        val damaged = JSONObject(encode(state)).also { json -> tabsIn(json).forEach { it.put("linksBeside", "sometimes") } }
        assertEquals("Off, and no tab is lost", listOf(feed.copy(opensLinksBeside = false), mail), decode(damaged.toString()).tabs)
    }
}
