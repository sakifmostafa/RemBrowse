package com.rembrowser.rembrowse.data

import com.rembrowser.rembrowse.model.BookmarkFolder
import com.rembrowser.rembrowse.model.BookmarkFolderIcons
import com.rembrowser.rembrowse.model.BookmarkItem
import com.rembrowser.rembrowse.model.PersistedBrowserState
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Bookmark folders in the saved state: plain JVM, on encode/decode alone. */
class BookmarkFoldersPersistenceTest {

    private val encode = SharedPrefsBrowserStateRepository.Companion::encode
    private val decode = SharedPrefsBrowserStateRepository.Companion::decode

    private val ai = BookmarkFolder(id = "f-ai", name = "AI", iconKey = BookmarkFolderIcons.ROBOT)
    private val chatgpt = BookmarkItem("b1", "ChatGPT", "https://chatgpt.com/", 1L, folderId = "f-ai")
    private val gemini = BookmarkItem("b2", "Gemini", "https://gemini.google.com/", 2L, folderId = "f-ai")
    private val mail = BookmarkItem("b3", "Mail", "https://mail.example/", 3L)

    @Test
    fun foldersAndTheirBookmarks_surviveARoundTrip() {
        val state = PersistedBrowserState(bookmarks = listOf(chatgpt, mail, gemini), bookmarkFolders = listOf(ai))
        val restored = decode(encode(state))
        assertEquals(listOf(ai), restored.bookmarkFolders)
        assertEquals(listOf(chatgpt, mail, gemini), restored.bookmarks)
    }

    @Test
    fun aStateSavedBeforeFolders_loadsUnchanged() {
        // As 0.16.6 wrote it: no folders, no folderId
        val old = """
            {"layoutMode":"SINGLE_1X1","activePaneIndex":0,"tabs":[],"paneTabIds":[],
             "bookmarks":[
               {"id":"b1","title":"ChatGPT","url":"https://chatgpt.com/","createdAtMillis":1},
               {"id":"b3","title":"Mail","url":"https://mail.example/","createdAtMillis":3}
             ]}
        """.trimIndent()
        val restored = decode(old)
        assertTrue(restored.bookmarkFolders.isEmpty())
        assertEquals(
            listOf(chatgpt.copy(folderId = null), mail),
            restored.bookmarks
        )
    }

    @Test
    fun theFolderKeysAreAdded_besideTheOldOnes() {
        val json = JSONObject(encode(PersistedBrowserState(bookmarks = listOf(chatgpt, mail), bookmarkFolders = listOf(ai))))
        val saved = json.getJSONArray("bookmarks").getJSONObject(0)
        // Everything an older version reads is where it was
        assertEquals("b1", saved.getString("id"))
        assertEquals("ChatGPT", saved.getString("title"))
        assertEquals("https://chatgpt.com/", saved.getString("url"))
        assertEquals(1L, saved.getLong("createdAtMillis"))
        assertEquals("f-ai", saved.getString("folderId"))
        // A loose bookmark is written as before
        assertFalse(json.getJSONArray("bookmarks").getJSONObject(1).has("folderId"))
        assertEquals("AI", json.getJSONArray("bookmarkFolders").getJSONObject(0).getString("name"))
    }

    @Test
    fun anIconThisVersionDoesNotKnow_isKept() {
        val later = ai.copy(iconKey = "rocket")
        val restored = decode(encode(PersistedBrowserState(bookmarkFolders = listOf(later))))
        assertEquals("rocket", restored.bookmarkFolders.single().iconKey)
    }

    @Test
    fun aBookmarkOfAFolderThatIsNotSaved_isLoose() {
        val restored = decode(encode(PersistedBrowserState(bookmarks = listOf(chatgpt), bookmarkFolders = emptyList())))
        assertNull(restored.bookmarks.single().folderId)
    }

    @Test
    fun foldersWithNoIdOrNoName_orTwiceTheSameId_areDropped() {
        val json = """
            {"bookmarks":[{"id":"b1","title":"ChatGPT","url":"https://chatgpt.com/","folderId":"f-ai"}],
             "bookmarkFolders":[
               {"id":"","name":"No id"},
               {"id":"f-blank","name":"   "},
               {"id":"f-ai","name":"AI","icon":"smart_toy"},
               {"id":"f-ai","name":"Again","icon":"code"}
             ]}
        """.trimIndent()
        val restored = decode(json)
        assertEquals(listOf(ai), restored.bookmarkFolders)
        assertEquals("f-ai", restored.bookmarks.single().folderId)
    }
}
