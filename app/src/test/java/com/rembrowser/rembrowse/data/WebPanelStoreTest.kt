package com.rembrowser.rembrowse.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.WebPanel
import org.json.JSONArray
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Web panels survive a restart, a version that doesn't know them, and one that knows more of them. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class WebPanelStoreTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = context.getSharedPreferences("rembrowse_web_panels_v1", Context.MODE_PRIVATE)

    private val chat = WebPanel("a", "https://chat.example/", "Chat", width = 400)
    private val music = WebPanel("b", "http://music.local:8123/", "Music", desktopMode = true)

    @Before
    fun clear() {
        prefs.edit().clear().commit()
    }

    // Writes on the calling thread, so what is saved is there when save() returns
    private fun store() = SharedPrefsWebPanelStore(context, WriteQueue { it.run() })

    @Test
    fun savedPanels_loadBackInOrder() {
        assertEquals("A version before had none", emptyList<WebPanel>(), store().load())
        store().save(listOf(music, chat))
        assertEquals(listOf(music, chat), store().load())
        store().save(emptyList())
        assertEquals(emptyList<WebPanel>(), store().load())
    }

    @Test
    fun anOlderVersion_loadsItsTabsAsBefore_andLeavesThePanelsAlone() {
        store().save(listOf(chat, music))
        // What it does on every change: it writes all it knows of anew
        val older = SharedPrefsBrowserStateRepository(context)
        val state = PersistedBrowserState(tabs = listOf(BrowserTab("t", "https://one.example/")), paneTabIds = listOf("t"))
        older.saveState(state)
        older.flush()
        val saved = context.getSharedPreferences("rembrowse_state_v1", Context.MODE_PRIVATE).all.values.joinToString()
        assertFalse("Nothing of a panel is with the tabs", "chat.example" in saved || "panel" in saved.lowercase())
        assertEquals(listOf("t"), SharedPrefsBrowserStateRepository(context).loadState().tabs.map { it.id })
        assertEquals(listOf(chat, music), store().load())
    }

    @Test
    fun whatANewerVersionSaved_isStillThereForIt() {
        prefs.edit().putString(
            "panels",
            """[{"id":"a","url":"https://chat.example/","name":"Chat","width":400,"colour":"teal"},
                {"id":"x","kind":"terminal","host":"home"},
                {"id":"b","url":"http://music.local:8123/","name":"Music"}]"""
        ).commit()
        val store = store()
        assertEquals(listOf(chat, music.copy(desktopMode = false)), store.load())

        store.save(listOf(chat.copy(width = 500)))
        val now = JSONArray(prefs.getString("panels", null))
        assertEquals(2, now.length())
        assertEquals("teal", now.getJSONObject(0).getString("colour"))
        assertEquals(500, now.getJSONObject(0).getInt("width"))
        assertEquals("home", now.getJSONObject(1).getString("host"))
    }

    @Test
    fun aDamagedOrStrangeEntry_doesntTakeTheOthersWithIt() {
        prefs.edit().putString(
            "panels",
            """["what", {"id":"","url":"https://one.example/"}, {"id":"s","url":"rem://settings","name":"Settings"},
                {"id":"b","url":"https://user:secret@music.example/","name":" ","width":5000},
                {"id":"b","url":"https://again.example/","name":"Again"}]"""
        ).commit()
        val loaded = store().load()
        assertEquals(listOf("b"), loaded.map { it.id })
        assertEquals("No password is kept in an address", "https://music.example/", loaded.single().address)
        assertEquals(WebPanel.MAX_WIDTH, loaded.single().width)
        assertTrue(loaded.single().name.isNotBlank())

        prefs.edit().putString("panels", "{not json").commit()
        assertEquals(emptyList<WebPanel>(), store().load())
    }

    @Test
    fun whatIsNotWrittenYet_isThereForTheNextWindow() {
        val waiting = mutableListOf<Runnable>()
        val slow = SharedPrefsWebPanelStore(context, WriteQueue(waiting::add))
        slow.save(listOf(chat))
        assertFalse(prefs.contains("panels"))
        assertEquals(listOf(chat), slow.load())
    }
}
