package com.rembrowser.rembrowse.data

import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.model.BookmarkItem
import com.rembrowser.rembrowse.model.BrowserSettings
import com.rembrowser.rembrowse.model.CustomSearchEngine
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.SearchEngine
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class SearchEnginePersistenceTest {

    private val context = ApplicationProvider.getApplicationContext<Context>()
    private val prefs = context.getSharedPreferences("rembrowse_state_v1", Context.MODE_PRIVATE)
    private val engine = CustomSearchEngine("e1", "Mine", "https://find.example/?q=%s")
    private val bookmark = BookmarkItem("b", "Kept", "https://kept.example/", createdAtMillis = 1)

    private fun save() {
        SharedPrefsBrowserStateRepository(context).apply {
            saveState(
                PersistedBrowserState(
                    bookmarks = listOf(bookmark),
                    settings = BrowserSettings(customSearchEngines = listOf(engine), customSearchEngineId = "e1")
                )
            )
            flush()
        }
    }

    private fun load() = SharedPrefsBrowserStateRepository(context).loadState()

    private fun state() = JSONObject(prefs.getString("browser_state_json", null)!!)

    @Test
    fun theEnginesAndTheChoiceComeBack() {
        save()
        assertEquals(listOf(engine), load().settings.customSearchEngines)
        assertEquals(engine.template, load().settings.searchUrl)
    }

    /** An older version looks the name up among its own and, finding none, uses the default. */
    @Test
    fun anOlderVersionSeesNoEngineItKnows_andItsSaveKeepsTheEngines() {
        save()
        val root = state()
        val name = root.getJSONObject("settings").getString("searchEngine")
        assertNull(SearchEngine.entries.firstOrNull { it.name == name })
        assertEquals("Kept", root.getJSONArray("bookmarks").getJSONObject(0).getString("title"))

        // What the older version writes back: its own engine, and nothing it doesn't know
        root.getJSONObject("settings").put("searchEngine", "BING").remove("customSearchEngine")
        prefs.edit().putString("browser_state_json", root.toString()).commit()

        val settings = load().settings
        assertEquals(listOf(engine), settings.customSearchEngines)
        assertEquals(SearchEngine.BING.queryUrl, settings.searchUrl)
    }

    @Test
    fun brokenOrUnsafeSavedEnginesAreDropped() {
        save()
        prefs.edit().putString("search_engines_json", "not json").commit()
        assertEquals(SearchEngine.GOOGLE.queryUrl, load().settings.searchUrl)

        prefs.edit().putString(
            "search_engines_json",
            """[{"id":"e1","name":"Plain","address":"http://find.example/%s"},7]"""
        ).commit()
        assertEquals(emptyList<CustomSearchEngine>(), load().settings.customSearchEngines)
        assertNull(load().settings.customSearchEngineId)
    }
}
