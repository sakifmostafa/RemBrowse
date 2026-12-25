package com.rembrowser.rembrowse.model

import com.rembrowser.rembrowse.sync.BookmarkRecords
import com.rembrowser.rembrowse.sync.BookmarkShelfContent
import com.rembrowser.rembrowse.ui.components.readLimited
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class BookmarkHtmlTest {

    private var ids = 0
    private val newId = { "new-${++ids}" }

    private val chrome = """
        <!DOCTYPE NETSCAPE-Bookmark-file-1>
        <!-- <DT><A HREF="https://commented.example/">no</A> -->
        <TITLE>Bookmarks</TITLE>
        <DL><p>
            <DT><H3 ADD_DATE="1" PERSONAL_TOOLBAR_FOLDER="true">Bookmarks bar</H3>
            <DL><p>
                <DT><A HREF="https://bar.example/?a=1&amp;b=2" ADD_DATE="5" ICON="data:image/png;base64,AAAA">Bar &lt;one&gt; &#x26; &#233;</A>
                <DT><H3>Work</H3>
                <DL><p>
                    <DT><a href='https://work.example/'>Work</a>
                    <DT><H3>Docs</H3>
                    <DL><p>
                        <DT><A HREF=https://docs.example/>Docs</A>
                    </DL><p>
                </DL><p>
            </DL><p>
            <DT><A HREF="javascript:alert(1)">Script</A>
            <DT><A HREF="file:///etc/passwd">File</A>
            <DT><A HREF="place:sort=8">Recent</A>
            <DT><A HREF="https://loose.example/"></A>
        </DL><p>
    """.trimIndent()

    @Test
    fun aBrowsersFileIsRead() {
        val parsed = BookmarkHtml.parse(chrome)
        assertEquals(
            listOf(
                BookmarkHtml.Entry("https://bar.example/?a=1&b=2", "Bar <one> & é"),
                BookmarkHtml.Entry("https://work.example/", "Work", "Work"),
                BookmarkHtml.Entry("https://docs.example/", "Docs", "Work / Docs"),
                BookmarkHtml.Entry("https://loose.example/", "loose.example")
            ),
            parsed.entries
        )
        assertEquals(3, parsed.notWeb)
    }

    @Test
    fun brokenFilesAreNoTrouble() {
        listOf(
            "", "<", "</", "<A", "<A HREF=", "<A HREF=\"https://open.example/", "<!-- never closed",
            "</DL></DL></DL>", "<DL>".repeat(100_000), "<A ".repeat(100_000), "&#99999999;<H3>&#1114112;",
            "\u0000\u0001 not html at all"
        ).forEach { BookmarkHtml.parse(it) }
        assertEquals(1, BookmarkHtml.parse("<DL><DT><A HREF=\"https://cut.example/\">Cut off").entries.size)
    }

    @Test
    fun whatIsExportedComesBack_withEverythingEscaped() {
        val folders = listOf(BookmarkFolder("f", "Other bookmarks", "code"), BookmarkFolder("g", "<b> \"q\"", "star"))
        val bookmarks = listOf(
            BookmarkItem("1", "Loose </A><script>x</script>", "https://a.example/?x=1&y=\"<2>'", 5_000),
            BookmarkItem("2", "In a folder", "https://b.example/", 4_000, "f"),
            BookmarkItem("3", "Another", "https://c.example/", 3_000, "g")
        )
        val html = BookmarkHtml.export(bookmarks, folders)
        assertTrue("<script>" !in html)

        val (content, result) = BookmarkHtml.merge(
            BookmarkShelfContent(emptyList(), emptyList()), BookmarkHtml.parse(html), newId, now = 10_000
        )

        assertEquals(3, result.added)
        assertEquals(folders.map { it.name to it.iconKey }, content.folders.map { it.name to it.iconKey })
        assertEquals(
            bookmarks.map { it.url to it.title }.toSet(),
            content.bookmarks.map { it.url to it.title }.toSet()
        )
        assertEquals("Other bookmarks", content.folders.first { f ->
            f.id == content.bookmarks.first { it.url == "https://b.example/" }.folderId
        }.name)
    }

    @Test
    fun importingAddsAfterWhatIsThere_skippingWhatIsBookmarked() {
        val here = BookmarkShelfContent(
            listOf(BookmarkItem("old", "Kept title", "https://work.example/", 1_000)),
            listOf(BookmarkFolder("w", "work / docs"))
        )
        val twice = chrome + chrome
        val (content, result) = BookmarkHtml.merge(here, BookmarkHtml.parse(twice), newId, now = 10_000)

        assertEquals(BookmarkHtml.Result(added = 3, alreadyThere = 5, notWeb = 6, noRoom = 0), result)
        assertEquals("old", content.bookmarks.first().id)
        assertEquals("Kept title", content.bookmarks.first().title)
        assertNull(content.bookmarks.first().folderId)
        assertEquals("The folder there is is used", 1, content.folders.size)
        assertEquals("w", content.bookmarks.first { it.url == "https://docs.example/" }.folderId)
        val dates = content.bookmarks.map { it.createdAtMillis }
        assertEquals(dates.sortedDescending(), dates)

        // Another device that hears of them through sync shows them in the same order
        val records = BookmarkRecords().noting(content, 20_000)
        val elsewhere = records.shownOn(BookmarkShelfContent(emptyList(), emptyList())) { it }
        assertEquals(content.bookmarks.map { it.url }, elsewhere.bookmarks.map { it.url })
    }

    @Test
    fun howMuchIsTakenIsLimited() {
        val many = (1..BookmarkHtml.MAX_BOOKMARKS + 3).joinToString("") { "<A HREF=\"https://e.example/$it\">t</A>" }
        val (content, result) = BookmarkHtml.merge(
            BookmarkShelfContent(emptyList(), emptyList()), BookmarkHtml.parse(many), newId, now = 10_000_000
        )
        assertEquals(BookmarkHtml.MAX_BOOKMARKS, content.bookmarks.size)
        assertEquals(3, result.noRoom)
        assertNull(readLimited(ByteArray(11).inputStream(), 10))
        assertEquals(10, readLimited(ByteArray(10).inputStream(), 10)!!.size)
        assertEquals("Added 1 bookmark. Skipped 2 already bookmarked.", BookmarkHtml.Result(1, 2, 0, 0).message())
    }
}
