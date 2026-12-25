package com.rembrowser.rembrowse.data

import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.PaneNode
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.SplitOrientation
import com.rembrowser.rembrowse.model.TabGroup
import com.rembrowser.rembrowse.model.Workspace
import com.rembrowser.rembrowse.model.WorkspaceIcons
import com.rembrowser.rembrowse.model.WorkspacePanes
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Workspaces in the saved state: plain JVM, on encode/decode alone. */
class WorkspacesPersistenceTest {

    private val encode = SharedPrefsBrowserStateRepository.Companion::encode
    private val decode = SharedPrefsBrowserStateRepository.Companion::decode

    private val home = Workspace(Workspace.FIRST_ID, "Home", "home")
    private val work = Workspace("w-work", "Work", "work")
    private val team = TabGroup(id = "g-team", name = "Team", colorKey = "blue")
    private val mail = BrowserTab("t1", "https://mail.example/", "Mail")
    private val shop = BrowserTab("t2", "https://shop.example/", "Shop")
    private val docs = BrowserTab("t3", "https://docs.example/", "Docs", groupId = team.id, workspaceId = work.id)
    private val chat = BrowserTab("t4", "https://chat.example/", "Chat", workspaceId = work.id)
    private val split = PaneNode.Split(SplitOrientation.ROW, 0.7f, PaneNode.Leaf("t1"), PaneNode.Leaf("t2"))
    private val state = PersistedBrowserState(
        tabs = listOf(mail, shop, docs, chat),
        paneTabIds = listOf("t4"),
        layout = PaneNode.Leaf("t4"),
        tabGroups = listOf(team),
        workspaces = listOf(home, work),
        workspaceId = work.id,
        otherPanes = mapOf(home.id to WorkspacePanes(split, activePaneIndex = 1))
    )

    private fun JSONObject.keyList() = keys().asSequence().toList()
    private fun JSONArray.objects() = (0 until length()).map(::getJSONObject)

    @Test
    fun workspaces_theirTabsAndTheirPanes_surviveARoundTrip() {
        assertEquals(state, decode(encode(state)))
    }

    @Test
    fun oneWorkspace_asItWasMade_isSavedAsBeforeThereWereAny() {
        val single = PersistedBrowserState(tabs = listOf(mail, shop), paneTabIds = listOf("t1"), layout = PaneNode.Leaf("t1"))
        val json = JSONObject(encode(single))
        assertEquals(
            // What 0.17 with tab groups wrote, and nothing else
            setOf(
                "layoutMode", "splitHorizontal", "splitVertical", "activePaneIndex", "tabs", "tabGroups", "paneTabIds", "layout",
                "bookmarks", "bookmarkFolders", "settings"
            ),
            json.keyList().toSet()
        )
        json.getJSONArray("tabs").objects().forEach { assertEquals(setOf("id", "url", "title", "desktopMode"), it.keyList().toSet()) }
        assertFalse("orkspace" in json.toString())
        assertEquals(single, decode(json.toString()))
    }

    @Test
    fun theOnlyWorkspaceLeft_keepsItsNameAndIcon() {
        val left = state.copy(tabs = listOf(docs, chat), workspaces = listOf(work), otherPanes = emptyMap())
        assertEquals(left, decode(encode(left)))
        val renamed = PersistedBrowserState(tabs = listOf(mail), workspaces = listOf(home))
        assertEquals(renamed, decode(encode(renamed)))
    }

    @Test
    fun aStateSavedBeforeWorkspaces_loadsAsOne() {
        // As 0.17.0 wrote it
        val old = """
            {"layoutMode":"SPLIT_1X2","activePaneIndex":1,"paneTabIds":["t1","t2"],
             "layout":{"split":"ROW","ratio":0.7,"first":{"tab":"t1"},"second":{"tab":"t2"}},
             "tabs":[
               {"id":"t1","url":"https://mail.example/","title":"Mail","desktopMode":true},
               {"id":"t2","url":"https://shop.example/","title":"Shop","desktopMode":true}
             ]}
        """.trimIndent()
        val restored = decode(old)
        assertEquals(listOf(mail, shop), restored.tabs)
        assertEquals(listOf(Workspace.FIRST), restored.workspaces)
        assertEquals(Workspace.FIRST_ID, restored.workspaceId)
        assertTrue(restored.otherPanes.isEmpty())
        assertEquals(listOf("t1", "t2"), restored.paneTabIds)
    }

    @Test
    fun anOlderVersion_findsEveryTab_andThePanesOfTheWorkspaceInFront() {
        val json = JSONObject(encode(state))
        val tabs = json.getJSONArray("tabs").objects()
        assertEquals(listOf("t1", "t2", "t3", "t4"), tabs.map { it.getString("id") })
        assertEquals(listOf("https://mail.example/", "Mail"), tabs[0].let { listOf(it.getString("url"), it.getString("title")) })
        assertEquals("Panes of tabs it finds in the list", "t4", json.getJSONArray("paneTabIds").getString(0))
        assertFalse("One in the first workspace is written as before", tabs[0].has("workspaceId"))
        assertEquals("w-work", tabs[2].getString("workspaceId"))
    }

    @Test
    fun whatAnOlderVersionSavedAgain_loadsAsOneWorkspace_withEveryTab() {
        // It writes only the keys it knows
        val json = JSONObject(encode(state))
        json.remove("workspaces")
        json.remove("workspaceId")
        json.getJSONArray("tabs").objects().forEach { it.remove("workspaceId") }
        val restored = decode(json.toString())
        assertEquals(state.tabs.map { it.copy(workspaceId = Workspace.FIRST_ID) }, restored.tabs)
        assertEquals(listOf(Workspace.FIRST), restored.workspaces)
        assertEquals(listOf(team), restored.tabGroups)
    }

    @Test
    fun anIconThisVersionDoesNotKnow_isKept_andDrawnAsTheDefault() {
        val later = work.copy(iconKey = "rocket")
        val restored = decode(encode(state.copy(workspaces = listOf(home, later))))
        assertEquals("rocket", restored.workspaces.last().iconKey)
        assertEquals(WorkspaceIcons.DEFAULT, WorkspaceIcons.resolve("rocket"))
    }

    @Test
    fun damagedWorkspaces_costNoTab() {
        val json = JSONObject(encode(state))
        fun tabIds() = decode(json.toString()).tabs.map { it.id }.toSet()
        val all = setOf("t1", "t2", "t3", "t4")

        json.put("workspaceId", "gone")
        assertEquals(all, tabIds())
        assertEquals("With none of that id, the first is in front", home.id, decode(json.toString()).workspaceId)

        json.put("workspaces", JSONArray("""["nothing",{"name":"No id"},{"id":"w-work","layout":{"nonsense":1},"activePaneIndex":-3}]"""))
        val restored = decode(json.toString())
        assertEquals(all, restored.tabs.map { it.id }.toSet())
        assertEquals("One without a name gets one", listOf(Workspace("w-work", "Workspace")), restored.workspaces)
        assertTrue("All are in the one there is", restored.tabs.all { it.workspaceId == "w-work" })

        json.put("workspaces", "?")
        assertEquals(all, tabIds())
        assertEquals(listOf(Workspace.FIRST), decode(json.toString()).workspaces)
    }
}
