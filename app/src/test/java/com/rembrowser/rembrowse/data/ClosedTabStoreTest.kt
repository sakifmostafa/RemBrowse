package com.rembrowser.rembrowse.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.model.ClosedTab
import com.rembrowser.rembrowse.model.TabGroup
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Closed tabs survive a restart in real SharedPreferences. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ClosedTabStoreTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun clear() {
        context.getSharedPreferences("rembrowse_closed_tabs_v1", Context.MODE_PRIVATE).edit().clear().commit()
    }

    // Writes on the calling thread, so the saved list is there when save() returns
    private fun store() = SharedPrefsClosedTabStore(context, WriteQueue { it.run() })

    @Test
    fun savedTabs_loadsBackInOrder() {
        val tabs = listOf(
            ClosedTab("2", "https://two.example/", "Two", 3, desktopMode = false),
            ClosedTab("1", "https://one.example/", "", 0, desktopMode = true)
        )
        store().save(tabs)

        assertEquals(tabs, store().load())
    }

    private val saved get() = context.getSharedPreferences("rembrowse_closed_tabs_v1", Context.MODE_PRIVATE)

    @Test
    fun theGroupOfAClosedTab_isKeptWithIt_besideWhatAnOlderVersionReads() {
        val work = TabGroup("g", "Work", "teal")
        val grouped = ClosedTab("2", "https://two.example/", "Two", 3, desktopMode = true, group = work, groupIndex = 2)
        val unnamed = ClosedTab("3", "https://three.example/", "Three", 4, desktopMode = true, group = TabGroup("h", colorKey = "a later one"))
        val loose = ClosedTab("1", "https://one.example/", "One", 0, desktopMode = true)
        store().save(listOf(grouped, unnamed, loose))
        assertEquals(listOf(grouped, unnamed, loose), store().load())

        val json = JSONArray(saved.getString("tabs", null))
        val older = setOf("id", "url", "title", "index", "desktop")
        assertEquals("A tab in no group is written as before", older, json.getJSONObject(2).keys().asSequence().toSet())
        assertEquals("One in a group has more", older, json.getJSONObject(0).keys().asSequence().toSet().filterNot { it.startsWith("group") }.toSet())
        assertEquals("https://two.example/", json.getJSONObject(0).getString("url"))
    }

    @Test
    fun theWorkspaceOfAClosedTab_isKeptWithIt_andTheFirstOnesTabsAreWrittenAsBefore() {
        val elsewhere = ClosedTab("2", "https://two.example/", "Two", 3, desktopMode = true, workspaceId = "w", workspaceName = "Work")
        val first = ClosedTab("1", "https://one.example/", "One", 0, desktopMode = true)
        val renamed = first.copy(id = "3", workspaceName = "Home")
        store().save(listOf(elsewhere, first, renamed))
        assertEquals(listOf(elsewhere, first, renamed), store().load())
        val json = JSONArray(saved.getString("tabs", null))
        assertEquals(setOf("id", "url", "title", "index", "desktop"), json.getJSONObject(1).keys().asSequence().toSet())
        assertEquals("https://two.example/", json.getJSONObject(0).getString("url"))
    }

    @Test
    fun aClosedTabWhoseLinksOpenBeside_isKeptAsOne_andAnyOtherIsWrittenAsBefore() {
        val feed = ClosedTab("2", "https://two.example/", "Two", 3, desktopMode = true, opensLinksBeside = true)
        val other = ClosedTab("1", "https://one.example/", "One", 0, desktopMode = true)
        store().save(listOf(feed, other))
        assertEquals(listOf(feed, other), store().load())
        val json = JSONArray(saved.getString("tabs", null))
        assertEquals(setOf("id", "url", "title", "index", "desktop"), json.getJSONObject(1).keys().asSequence().toSet())
    }

    @Test
    fun aListSavedWithoutGroups_orWithTheirIdsOnly_loads() {
        saved.edit().putString(
            "tabs",
            """[{"id":"2","url":"https://two.example/","title":"Two","index":3,"desktop":true,"group":"g"},
                {"id":"1","url":"https://one.example/","title":"One","index":0,"desktop":true}]"""
        ).commit()
        assertEquals(
            listOf(
                ClosedTab("2", "https://two.example/", "Two", 3, desktopMode = true, group = TabGroup("g")),
                ClosedTab("1", "https://one.example/", "One", 0, desktopMode = true)
            ),
            store().load()
        )
    }

    @Test
    fun loadRightAfterASave_returnsIt_beforeTheExecutorHasRun() {
        val held = SharedPrefsClosedTabStore(context, WriteQueue { })
        val tabs = listOf(ClosedTab("1", "https://one.example/", "One", 0, desktopMode = true))

        held.save(tabs)

        assertEquals(tabs, held.load())
    }

    @Test
    fun nothingSaved_orUnreadable_loadsEmpty() {
        assertTrue(store().load().isEmpty())
        context.getSharedPreferences("rembrowse_closed_tabs_v1", Context.MODE_PRIVATE).edit()
            .putString("tabs", "not json").commit()
        assertTrue(store().load().isEmpty())
    }
}
