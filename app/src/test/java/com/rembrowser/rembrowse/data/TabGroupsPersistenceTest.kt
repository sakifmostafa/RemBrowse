package com.rembrowser.rembrowse.data

import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.TabGroup
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Tab groups in the saved state: plain JVM, on encode/decode alone. */
class TabGroupsPersistenceTest {

    private val encode = SharedPrefsBrowserStateRepository.Companion::encode
    private val decode = SharedPrefsBrowserStateRepository.Companion::decode

    private val work = TabGroup(id = "g-work", name = "Work", colorKey = "blue", isCollapsed = true)
    private val unnamed = TabGroup(id = "g-2", colorKey = "rose")
    private val mail = BrowserTab("t1", "https://mail.example/", "Mail")
    private val docs = BrowserTab("t2", "https://docs.example/", "Docs", groupId = work.id)
    private val chat = BrowserTab("t3", "https://chat.example/", "Chat", desktopMode = false, groupId = work.id)
    private val shop = BrowserTab("t4", "https://shop.example/", "Shop", groupId = unnamed.id)
    private val state = PersistedBrowserState(
        tabs = listOf(mail, docs, chat, shop),
        paneTabIds = listOf("t1"),
        tabGroups = listOf(work, unnamed)
    )

    @Test
    fun groupsAndTheirTabs_surviveARoundTrip() {
        val restored = decode(encode(state))
        assertEquals(state.tabs, restored.tabs)
        assertEquals(state.tabGroups, restored.tabGroups)
    }

    @Test
    fun aStateSavedBeforeGroups_loadsUnchanged() {
        // As 0.17.0 wrote it: no groups, no groupId
        val old = """
            {"layoutMode":"SINGLE_1X1","activePaneIndex":0,"paneTabIds":["t2"],
             "tabs":[
               {"id":"t1","url":"https://mail.example/","title":"Mail","desktopMode":true},
               {"id":"t2","url":"https://docs.example/","title":"Docs","desktopMode":true}
             ]}
        """.trimIndent()
        val restored = decode(old)
        assertEquals(listOf(mail, docs.copy(groupId = null)), restored.tabs)
        assertEquals(listOf("t2"), restored.paneTabIds)
        assertTrue(restored.tabGroups.isEmpty())
    }

    @Test
    fun theGroupKeysAreAdded_besideWhatAnOlderVersionReads() {
        val json = JSONObject(encode(state))
        val tabs = json.getJSONArray("tabs")
        assertEquals("Every tab, in its place", listOf("t1", "t2", "t3", "t4"), (0 until 4).map { tabs.getJSONObject(it).getString("id") })
        val saved = tabs.getJSONObject(2)
        assertEquals("https://chat.example/", saved.getString("url"))
        assertEquals("Chat", saved.getString("title"))
        assertFalse(saved.getBoolean("desktopMode"))
        assertEquals("g-work", saved.getString("groupId"))
        // A loose tab is written as before
        assertEquals(setOf("id", "url", "title", "desktopMode"), tabs.getJSONObject(0).keys().asSequence().toSet())
        assertEquals("Work", json.getJSONArray("tabGroups").getJSONObject(0).getString("name"))
    }

    @Test
    fun whatAnOlderVersionSavedAgain_loadsWithEveryTabLoose() {
        // It writes only the keys it knows
        val json = JSONObject(encode(state))
        json.remove("tabGroups")
        val tabs = json.getJSONArray("tabs")
        (0 until tabs.length()).forEach { tabs.getJSONObject(it).remove("groupId") }
        val restored = decode(json.toString())
        assertEquals(state.tabs.map { it.copy(groupId = null) }, restored.tabs)
        assertTrue(restored.tabGroups.isEmpty())
    }

    @Test
    fun aColourThisVersionDoesNotKnow_isKept() {
        val later = unnamed.copy(colorKey = "gold")
        val restored = decode(encode(state.copy(tabGroups = listOf(work, later))))
        assertEquals("gold", restored.tabGroups.last().colorKey)
    }

    @Test
    fun damagedGroups_costNoTab() {
        val json = """
            {"tabs":[
               {"id":"t1","url":"https://mail.example/","title":"Mail","groupId":"g-gone"},
               {"id":"t2","url":"https://docs.example/","title":"Docs","groupId":"g-work"},
               {"id":"t4","url":"https://shop.example/","title":"Shop"},
               {"id":"t3","url":"https://chat.example/","title":"Chat","desktopMode":false,"groupId":"g-work"}
             ],
             "tabGroups":["nothing",{"name":"No id"},{"id":"g-empty","name":"Empty"},
               {"id":"g-work","name":"  Work ","color":"blue","collapsed":true},{"id":"g-work","name":"Again"}]}
        """.trimIndent()
        val restored = decode(json)
        assertEquals(listOf(mail, docs, chat, shop.copy(groupId = null)), restored.tabs)
        assertEquals(listOf(work), restored.tabGroups)
        assertEquals(4, decode("""{"tabs":${JSONObject(json).getJSONArray("tabs")},"tabGroups":"?"}""").tabs.size)
    }
}
