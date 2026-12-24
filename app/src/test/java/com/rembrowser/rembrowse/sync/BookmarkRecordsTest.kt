package com.rembrowser.rembrowse.sync

import com.rembrowser.rembrowse.model.BookmarkFolder
import com.rembrowser.rembrowse.model.BookmarkItem
import kotlin.random.Random
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

@RunWith(RobolectricTestRunner::class)
class BookmarkRecordsTest {
    private fun item(name: String, at: Long = 1, folder: String? = null, title: String = name) =
        BookmarkItem("id-$name", title, "https://$name.example/", at, folder)
    private fun folder(id: String, name: String = id) = BookmarkFolder(id, name, "folder")
    private fun content(vararg items: BookmarkItem, folders: List<BookmarkFolder> = emptyList()) =
        BookmarkShelfContent(items.toList(), folders)
    private fun BookmarkRecords.show(here: BookmarkShelfContent = content()) = shownOn(here) { "new" }
    private fun BookmarkShelfContent.names() = bookmarks.map { it.title }

    @Test
    fun aChangeOnEitherSideReachesTheOther() {
        val start = BookmarkRecords().noting(content(item("a"), item("b"), item("c")), now = 10)
        val one = start.noting(content(item("a", title = "A!"), item("c")), now = 20)
        val two = start.noting(content(item("d", at = 5), item("a"), item("b"), item("c")), now = 21)
        assertEquals(listOf("d", "A!", "c"), one.mergedWith(two).show().names())
        assertEquals(one.mergedWith(two), two.mergedWith(one))
    }

    @Test
    fun theNewestChangeCountsAndOneMadeAfterSeeingAnotherIsNewerWhateverTheClock() {
        val start = BookmarkRecords().noting(content(item("a")), now = 1000)
        val deleted = start.noting(content(), now = 2000)
        // This device's clock is behind; it has seen the deletion and adds the page again
        val again = deleted.noting(content(item("a")), now = 5)
        assertEquals(listOf("a"), deleted.mergedWith(again).show().names())
        assertEquals(listOf("a"), again.mergedWith(deleted).show().names())
    }

    @Test
    fun nothingChangedIsNoChange() {
        val here = content(item("a", folder = "f"), item("b"), folders = listOf(folder("f")))
        val records = BookmarkRecords().noting(here, 10)
        assertSame(records, records.noting(here, 20))
        assertEquals(here, records.show(here))
        assertSame(records, records.mergedWith(records))
    }

    @Test
    fun aDeviceThatJoinsDeletesNothingAndSharesFoldersOfTheSameName() {
        val others = BookmarkRecords().noting(content(item("a", folder = "x"), item("b"), folders = listOf(folder("x", "News"))), 10)
        val here = content(item("b", title = "mine"), item("c", folder = "y"), item("d", folder = "z"), folders = listOf(folder("y", "news"), folder("z", "Work")))
        val joined = others.joinedBy(here, 20)
        val shown = joined.show(here)
        assertEquals(setOf("a", "b", "c", "d"), shown.names().toSet())
        assertEquals(listOf("News", "Work"), shown.folders.map { it.name })
        assertEquals("x", shown.bookmarks.first { it.title == "c" }.folderId)
        assertTrue(joined.bookmarks.values.none { it.deleted } && joined.folders.values.none { it.deleted })
    }

    @Test
    fun aDevicesOwnIdsAndOrderStayAndWhatCannotBeSyncedToo() {
        val file = BookmarkItem("f", "file", "file:///a.pdf", 3)
        val here = content(item("a", at = 4), file, item("b", at = 2))
        val records = BookmarkRecords().noting(here, 10)
        assertTrue(records.bookmarks.keys.none { it.startsWith("file") })
        val more = records.mergedWith(BookmarkRecords().noting(content(item("new", at = 3), item("newest", at = 9)), 11))
        val shown = more.show(here)
        assertEquals(listOf("newest", "a", "file", "new", "b"), shown.names())
        assertEquals("id-a", shown.bookmarks[1].id)
    }

    @Test
    fun aDeletedFolderLeavesItsBookmarks() {
        val start = BookmarkRecords().noting(content(item("a", folder = "f"), folders = listOf(folder("f"))), 10)
        val without = start.noting(content(item("a")), 20)
        val added = start.noting(content(item("b", folder = "f"), item("a", folder = "f"), folders = listOf(folder("f"))), 15)
        val shown = without.mergedWith(added).show()
        assertEquals(setOf("a", "b"), shown.names().toSet())
        assertTrue(shown.folders.isEmpty() && shown.bookmarks.all { it.folderId == null })
    }

    @Test
    fun theyReadBackAsTheyWereWrittenAndOnlyWebPages() {
        val records = BookmarkRecords().noting(content(item("a", folder = "f"), item("b"), folders = listOf(folder("f"))), 10)
            .noting(content(item("a", folder = "f"), folders = listOf(folder("f"))), 20)
        assertEquals(records, BookmarkRecords.fromJson(JSONObject(records.toJson().toString())))
        val bad = JSONObject("""{"bookmarks":[{"url":"javascript:alert(1)","changed":1},{"url":"file:///x"},{},4],"folders":[{"id":"","name":"x"},{"id":"a","name":" "}]}""")
        assertEquals(BookmarkRecords(), BookmarkRecords.fromJson(bad))
    }

    @Test
    fun oldDeletionsAreForgotten() {
        val year = 365L * 24 * 60 * 60 * 1000
        val records = BookmarkRecords().noting(content(item("a"), item("b")), 10).noting(content(item("b")), 20)
        assertEquals(2, records.withoutOldDeletions(year, emptyList()).bookmarks.size)
        assertEquals(setOf("https://b.example/"), records.withoutOldDeletions(year + 21, emptyList()).bookmarks.keys)
        // Unless a device long out of use still has it
        val old = BookmarkRecords().noting(content(item("a")), 10)
        assertEquals(2, records.withoutOldDeletions(year + 21, listOf(old)).bookmarks.size)
    }

    /** Three devices that change things apart and hear of each other in any order end up the same. */
    @Test
    fun devicesAlwaysAgreeInTheEnd() {
        repeat(300) { seed ->
            val random = Random(seed)
            val shown = Array(3) { content() }
            val records = Array(3) { BookmarkRecords() }
            fun meet(a: Int, b: Int) {
                records[a] = records[a].noting(shown[a], random.nextLong(100)).mergedWith(records[b])
                shown[a] = records[a].show(shown[a])
            }
            repeat(40) { step ->
                val d = random.nextInt(3)
                val here = shown[d]
                when (random.nextInt(6)) {
                    0, 1 -> item("p${random.nextInt(8)}", at = step.toLong()).let { new ->
                        if (here.bookmarks.none { it.url == new.url }) shown[d] = here.copy(bookmarks = listOf(new) + here.bookmarks)
                    }
                    2 -> here.bookmarks.randomOrNull(random)?.let { shown[d] = here.copy(bookmarks = here.bookmarks - it) }
                    3 -> here.bookmarks.randomOrNull(random)?.let { old ->
                        shown[d] = here.copy(bookmarks = here.bookmarks.map { if (it == old) it.copy(folderId = here.folders.randomOrNull(random)?.id) else it })
                    }
                    4 -> shown[d] = if (random.nextBoolean()) here.copy(folders = here.folders.filter { it.id != "g" } + folder("g", "G$step"))
                    else BookmarkShelfContent(here.bookmarks.map { it.copy(folderId = null) }, emptyList())
                    else -> meet(d, (d + 1 + random.nextInt(2)) % 3)
                }
            }
            repeat(3) { for (a in 0..2) for (b in 0..2) if (a != b) meet(a, b) }
            fun state(d: Int) = shown[d].bookmarks.map { it.url to it.folderId }.toSet() to shown[d].folders
            assertEquals("seed $seed", state(0), state(1))
            assertEquals("seed $seed", state(1), state(2))
        }
    }
}
