package com.rembrowser.rembrowse.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookmarkShelfTest {

    private val ai = BookmarkFolder(id = "f-ai", name = "AI", iconKey = BookmarkFolderIcons.ROBOT)
    private val work = BookmarkFolder(id = "f-work", name = "Work", iconKey = "work")

    private fun bookmark(id: String, folderId: String? = null) =
        BookmarkItem(id = id, title = id, url = "https://$id.example/", createdAtMillis = 0L, folderId = folderId)

    @Test
    fun pinnedSites_areTheFirstSixLooseBookmarks() {
        val bookmarks = (1..8).map { bookmark("b$it") }
        assertEquals((1..6).map { "b$it" }, BookmarkShelf.pinnedSites(bookmarks, emptyList()).map { it.id })
    }

    @Test
    fun pinnedSites_skipBookmarksInAFolder_whichTakeNoPlace() {
        val bookmarks = listOf(
            bookmark("chatgpt", ai.id),
            bookmark("b1"),
            bookmark("perplexity", ai.id),
            bookmark("b2"),
            bookmark("b3"),
            bookmark("gemini", ai.id),
            bookmark("b4"),
            bookmark("b5"),
            bookmark("b6"),
            bookmark("b7")
        )
        val pinned = BookmarkShelf.pinnedSites(bookmarks, listOf(ai))
        assertEquals(listOf("b1", "b2", "b3", "b4", "b5", "b6"), pinned.map { it.id })
    }

    @Test
    fun aFolderIdNamingNoFolder_countsAsLoose() {
        val bookmarks = listOf(bookmark("stray", "gone"), bookmark("b1"))
        assertEquals(listOf("stray", "b1"), BookmarkShelf.pinnedSites(bookmarks, listOf(ai)).map { it.id })
        assertEquals(listOf(null, null), BookmarkShelf.withoutStrayFolders(bookmarks, listOf(ai)).map { it.folderId })
    }

    @Test
    fun folderContents_haveNoCap_andKeepTheirOrder() {
        val bookmarks = (1..10).map { bookmark("s$it", ai.id) } + bookmark("loose")
        assertEquals((1..10).map { "s$it" }, BookmarkShelf.bookmarksIn(bookmarks, ai.id).map { it.id })
    }

    @Test
    fun moveToFolder_movesInAndOutOfFolders() {
        val bookmarks = listOf(bookmark("a"), bookmark("b"))
        val folders = listOf(ai, work)

        val inAi = BookmarkShelf.moveToFolder(bookmarks, folders, "a", ai.id)
        assertEquals(listOf(ai.id, null), inAi.map { it.folderId })

        val inWork = BookmarkShelf.moveToFolder(inAi, folders, "a", work.id)
        assertEquals(listOf(work.id, null), inWork.map { it.folderId })

        val loose = BookmarkShelf.moveToFolder(inWork, folders, "a", null)
        assertEquals(listOf(null, null), loose.map { it.folderId })
        // Its place in the list doesn't change
        assertEquals(listOf("a", "b"), loose.map { it.id })
    }

    @Test
    fun moveToFolder_aFolderThatIsNotThere_movesNothing() {
        val bookmarks = listOf(bookmark("a"))
        assertEquals(bookmarks, BookmarkShelf.moveToFolder(bookmarks, listOf(ai), "a", "missing"))
    }

    @Test
    fun releaseFolder_putsItsBookmarksBackAmongTheLooseOnes_andLeavesOthers() {
        val bookmarks = listOf(bookmark("a", ai.id), bookmark("b", work.id), bookmark("c"), bookmark("d", ai.id))
        val released = BookmarkShelf.releaseFolder(bookmarks, ai.id)
        assertEquals(listOf("a", "b", "c", "d"), released.map { it.id })
        assertEquals(listOf(null, work.id, null, null), released.map { it.folderId })
    }

    @Test
    fun openSiteCounts_countTheOpenSitesOfEachFolder() {
        val bookmarks = listOf(bookmark("chatgpt", ai.id), bookmark("perplexity", ai.id), bookmark("mail", work.id), bookmark("loose"))
        val folders = listOf(ai, work)

        assertEquals(mapOf(ai.id to 1), BookmarkShelf.openSiteCounts(folders, bookmarks, setOf("perplexity", "loose")))
        assertEquals(mapOf(ai.id to 1, work.id to 1), BookmarkShelf.openSiteCounts(folders, bookmarks, setOf("chatgpt", "mail")))
        assertEquals(mapOf(ai.id to 2), BookmarkShelf.openSiteCounts(folders, bookmarks, setOf("chatgpt", "perplexity")))
        assertTrue(BookmarkShelf.openSiteCounts(folders, bookmarks, setOf("loose")).isEmpty())
        // A deleted folder's bookmark marks nothing
        assertTrue(BookmarkShelf.openSiteCounts(listOf(work), bookmarks, setOf("chatgpt")).isEmpty())
    }

    @Test
    fun iconKeys_resolveToThemselves_andAnUnknownOneToThePlainFolder() {
        assertEquals(BookmarkFolderIcons.ROBOT, BookmarkFolderIcons.resolve("smart_toy"))
        assertEquals(BookmarkFolderIcons.DEFAULT, BookmarkFolderIcons.resolve("rocket"))
        assertEquals(BookmarkFolderIcons.DEFAULT, BookmarkFolderIcons.resolve(null))
        assertEquals(BookmarkFolderIcons.keys.size, BookmarkFolderIcons.keys.toSet().size)
    }

    @Test
    fun folderName_isTrimmed_andABlankOneIsNoName() {
        assertEquals("AI", BookmarkShelf.folderName("  AI  "))
        assertNull(BookmarkShelf.folderName("   "))
        assertEquals(BookmarkShelf.MAX_FOLDER_NAME, BookmarkShelf.folderName("x".repeat(200))!!.length)
    }
}
