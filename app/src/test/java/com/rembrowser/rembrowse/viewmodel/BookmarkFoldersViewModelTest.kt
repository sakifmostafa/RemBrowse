package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.model.BookmarkHtml
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.model.BookmarkFolder
import com.rembrowser.rembrowse.model.BookmarkFolderIcons
import com.rembrowser.rembrowse.model.BookmarkItem
import com.rembrowser.rembrowse.model.BookmarkShelf
import com.rembrowser.rembrowse.model.PersistedBrowserState
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test

/** Making, filling, renaming and deleting bookmark folders, and that each is saved. */
class BookmarkFoldersViewModelTest {

    private lateinit var engine: FakeBrowserEngine
    private lateinit var repository: FakeBrowserStateRepository
    private var idCounter = 0

    private val bookmarks = (1..8).map { BookmarkItem(id = "b$it", title = "Site $it", url = "https://s$it.example/", createdAtMillis = 0L) }

    @Before
    fun setUp() {
        idCounter = 0
        engine = FakeBrowserEngine()
        repository = FakeBrowserStateRepository(PersistedBrowserState(bookmarks = bookmarks))
    }

    private fun newViewModel() = BrowserViewModel(
        engine = engine,
        repository = repository,
        idGenerator = { "id-${++idCounter}" },
        isPhone = false
    )

    @Test
    fun createFolder_addsItWithItsIcon_andSavesIt() {
        val viewModel = newViewModel()
        val id = viewModel.createBookmarkFolder("  AI ", BookmarkFolderIcons.ROBOT)!!
        val folder = BookmarkFolder(id = id, name = "AI", iconKey = BookmarkFolderIcons.ROBOT)
        assertEquals(listOf(folder), viewModel.uiState.value.bookmarkFolders)
        assertEquals(listOf(folder), repository.storedState.bookmarkFolders)
    }

    @Test
    fun createFolder_withABlankName_makesNothing() {
        val viewModel = newViewModel()
        assertNull(viewModel.createBookmarkFolder("   ", BookmarkFolderIcons.ROBOT))
        assertTrue(viewModel.uiState.value.bookmarkFolders.isEmpty())
    }

    @Test
    fun createFolder_forABookmark_movesItIn() {
        val viewModel = newViewModel()
        val id = viewModel.createBookmarkFolder("AI", "not-an-icon", bookmarkId = "b2")!!
        val state = viewModel.uiState.value
        assertEquals(BookmarkFolderIcons.DEFAULT, state.bookmarkFolders.single().iconKey)
        assertEquals(id, state.bookmarks.first { it.id == "b2" }.folderId)
    }

    @Test
    fun moveToFolder_takesTheBookmarkOffThePinnedSites_andTheNextLooseOneMovesUp() {
        val viewModel = newViewModel()
        val ai = viewModel.createBookmarkFolder("AI", BookmarkFolderIcons.ROBOT)!!
        viewModel.moveBookmarkToFolder("b1", ai)
        viewModel.moveBookmarkToFolder("b3", ai)

        val state = viewModel.uiState.value
        assertEquals(
            listOf("b2", "b4", "b5", "b6", "b7", "b8"),
            BookmarkShelf.pinnedSites(state.bookmarks, state.bookmarkFolders).map { it.id }
        )
        assertEquals(listOf("b1", "b3"), BookmarkShelf.bookmarksIn(state.bookmarks, ai).map { it.id })
        assertEquals(ai, repository.storedState.bookmarks.first { it.id == "b3" }.folderId)

        viewModel.moveBookmarkToFolder("b3", null)
        assertNull(viewModel.uiState.value.bookmarks.first { it.id == "b3" }.folderId)
    }

    @Test
    fun deleteFolder_keepsItsBookmarks_looseAgain() {
        val viewModel = newViewModel()
        val ai = viewModel.createBookmarkFolder("AI", BookmarkFolderIcons.ROBOT)!!
        viewModel.moveBookmarkToFolder("b1", ai)
        viewModel.moveBookmarkToFolder("b2", ai)

        viewModel.deleteBookmarkFolder(ai)

        val state = viewModel.uiState.value
        assertTrue(state.bookmarkFolders.isEmpty())
        assertEquals(bookmarks, state.bookmarks)
        assertEquals(bookmarks, repository.storedState.bookmarks)
    }

    @Test
    fun renameAndChangeIcon_changeOnlyThatFolder() {
        val viewModel = newViewModel()
        val ai = viewModel.createBookmarkFolder("AI", BookmarkFolderIcons.ROBOT)!!
        val work = viewModel.createBookmarkFolder("Work", "work")!!

        viewModel.renameBookmarkFolder(ai, "Tools")
        viewModel.renameBookmarkFolder(ai, "  ")
        viewModel.setBookmarkFolderIcon(work, "code")

        assertEquals(
            listOf(
                BookmarkFolder(ai, "Tools", BookmarkFolderIcons.ROBOT),
                BookmarkFolder(work, "Work", "code")
            ),
            repository.storedState.bookmarkFolders
        )
    }

    @Test
    fun foldersAreRestored_atTheNextLaunch() {
        val viewModel = newViewModel()
        val ai = viewModel.createBookmarkFolder("AI", BookmarkFolderIcons.ROBOT)!!
        viewModel.moveBookmarkToFolder("b4", ai)

        val restored = newViewModel().uiState.value
        assertEquals("AI", restored.bookmarkFolders.single().name)
        assertEquals(ai, restored.bookmarks.first { it.id == "b4" }.folderId)
    }

    @Test
    fun importedBookmarksAreSaved_andExportedAgain() {
        val viewModel = newViewModel()
        val file = BookmarkHtml.parse("<DL><DT><H3>New</H3><DL><DT><A HREF=\"https://imported.example/\">In</A></DL></DL>")

        assertEquals(1, viewModel.importBookmarks(file).added)

        val saved = repository.storedState
        val bookmark = saved.bookmarks.last()
        assertEquals("https://imported.example/", bookmark.url)
        assertEquals("New", saved.bookmarkFolders.single { it.id == bookmark.folderId }.name)
        assertTrue("https://imported.example/" in viewModel.exportBookmarks())
        assertEquals(1, viewModel.importBookmarks(file).alreadyThere)
    }

    @Test
    fun undoingAnImportRemovesWhatItAddedAndNothingElse() {
        val viewModel = newViewModel()
        val mine = viewModel.createBookmarkFolder("Mine", "folder")!!
        viewModel.importBookmarks(
            BookmarkHtml.Parsed(listOf(BookmarkHtml.Entry("https://kept.example/", "Kept")))
        )
        val before = viewModel.uiState.value

        viewModel.importBookmarks(
            BookmarkHtml.Parsed(
                listOf(
                    BookmarkHtml.Entry("https://kept.example/", "Kept"),
                    BookmarkHtml.Entry("https://a.example/", "A", "Mine"),
                    BookmarkHtml.Entry("https://b.example/", "B", "New"),
                    BookmarkHtml.Entry("https://c.example/", "C", "Used")
                )
            )
        )
        val used = viewModel.uiState.value.bookmarkFolders.single { it.name == "Used" }
        val kept = before.bookmarks.last().id
        viewModel.moveBookmarkToFolder(kept, used.id)
        viewModel.undoBookmarkImport()

        val after = viewModel.uiState.value
        assertEquals(before.bookmarks.map { it.id }, after.bookmarks.map { it.id })
        assertEquals(listOf(mine, used.id), after.bookmarkFolders.map { it.id })
        viewModel.undoBookmarkImport()
        assertEquals(after.bookmarks, viewModel.uiState.value.bookmarks)
    }
}
