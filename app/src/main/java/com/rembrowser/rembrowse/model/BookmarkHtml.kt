package com.rembrowser.rembrowse.model

import com.rembrowser.rembrowse.sync.BookmarkShelfContent
import com.rembrowser.rembrowse.util.ErrorPages
import com.rembrowser.rembrowse.util.UrlResolver

/**
 * The "Netscape bookmark file" that Chrome, Firefox, Brave and Vivaldi read and write: nested
 * `<DL>` lists, an `<H3>` naming each folder and an `<A HREF>` for each bookmark.
 *
 * A file to be read is untrusted. It is scanned once from start to end, whatever state it is in,
 * only http and https addresses are taken, and how much is taken is limited.
 */
object BookmarkHtml {
    /** The largest file read. Other browsers put each site's icon in it, so it can be large. */
    const val MAX_BYTES = 16 * 1024 * 1024

    /** The most bookmarks there can be after an import. */
    const val MAX_BOOKMARKS = 5_000

    /**
     * The most bytes of addresses and titles after an import. All of it is synced as one document,
     * which the sync server takes up to 2 MiB of, and text that hardly compresses (any can be in
     * a file) must still fit with the rest of each record. Real bookmarks use under half of it.
     */
    const val MAX_TEXT_BYTES = 1_200_000
    private const val MAX_FOLDERS = 200
    private const val MAX_URL = 4_000
    private const val MAX_TITLE = 500
    private const val MAX_DEPTH = 32

    /** Marks a folder as one of RemBrowse's own, with its icon; other browsers ignore it. */
    private const val ICON = "rembrowse_icon"

    /** The folders other browsers keep everything in, which are no folders of the user's. */
    private val BROWSER_FOLDERS = setOf(
        "bookmarks bar", "bookmarks toolbar", "bookmarks menu", "other bookmarks", "mobile bookmarks", "favorites bar"
    )
    private val KEPT_ATTRIBUTES = setOf("href", "personal_toolbar_folder", "unfiled_bookmarks_folder", ICON)

    data class Entry(val url: String, val title: String, val folder: String? = null)

    /**
     * What a file holds.
     *
     * @param notWeb how many of its bookmarks were not web addresses.
     * @param overLimit how many were left unread beyond [MAX_BOOKMARKS].
     * @param icons the icon of each folder that says one, by the folder's name.
     */
    data class Parsed(
        val entries: List<Entry>,
        val notWeb: Int = 0,
        val overLimit: Int = 0,
        val icons: Map<String, String> = emptyMap()
    )

    /** What an import did. */
    data class Result(val added: Int, val alreadyThere: Int, val notWeb: Int, val noRoom: Int) {
        /** Said to the user once it is done. */
        fun message(): String {
            if (added + alreadyThere + notWeb + noRoom == 0) return "No bookmarks found in that file."
            fun bookmarks(count: Int) = if (count == 1) "1 bookmark" else "$count bookmarks"
            return listOfNotNull(
                "Added ${bookmarks(added)}.",
                "Skipped $alreadyThere already bookmarked.".takeIf { alreadyThere > 0 },
                "Skipped $notWeb that weren't web addresses.".takeIf { notWeb > 0 },
                "There was no room for $noRoom.".takeIf { noRoom > 0 }
            ).joinToString(" ")
        }
    }

    fun export(bookmarks: List<BookmarkItem>, folders: List<BookmarkFolder>): String = buildString {
        append("<!DOCTYPE NETSCAPE-Bookmark-file-1>\n")
        append("<META HTTP-EQUIV=\"Content-Type\" CONTENT=\"text/html; charset=UTF-8\">\n")
        append("<TITLE>Bookmarks</TITLE>\n<H1>Bookmarks</H1>\n<DL><p>\n")
        folders.forEach { folder ->
            append("    <DT><H3 ").append(ICON.uppercase()).append("=\"").append(escape(folder.iconKey))
                .append("\">").append(escape(folder.name)).append("</H3>\n    <DL><p>\n")
            BookmarkShelf.bookmarksIn(bookmarks, folder.id).forEach { appendBookmark(it, "        ") }
            append("    </DL><p>\n")
        }
        BookmarkShelf.looseBookmarks(bookmarks, folders).forEach { appendBookmark(it, "    ") }
        append("</DL><p>\n")
    }

    private fun StringBuilder.appendBookmark(bookmark: BookmarkItem, indent: String) {
        append(indent).append("<DT><A HREF=\"").append(escape(bookmark.url)).append('"')
        if (bookmark.createdAtMillis > 0) append(" ADD_DATE=\"").append(bookmark.createdAtMillis / 1000).append('"')
        append('>').append(escape(bookmark.title)).append("</A>\n")
    }

    private fun escape(text: String): String =
        ErrorPages.escapeHtml(text.map { if (it.isISOControl()) ' ' else it }.joinToString(""))

    /** A list being read: the folder its bookmarks go in, and the names leading to it. */
    private class Level(val path: List<String>)

    private class Tag(val name: String, val closing: Boolean, val attributes: Map<String, String>, val end: Int)

    fun parse(html: String): Parsed {
        val entries = ArrayList<Entry>()
        val icons = HashMap<String, String>()
        val levels = ArrayList<Level>()
        var tooDeep = 0
        var pending: Level? = null
        var notWeb = 0
        var overLimit = 0
        var at = 0
        while (true) {
            val open = html.indexOf('<', at)
            if (open < 0) break
            if (html.startsWith("<!--", open)) {
                val close = html.indexOf("-->", open + 4)
                at = if (close < 0) html.length else close + 3
                continue
            }
            val tag = readTag(html, open)
            at = tag.end
            when {
                tag.name == "h3" && !tag.closing -> {
                    val name = textAfter(html, tag.end)
                    val parent = levels.lastOrNull()?.path.orEmpty()
                    val own = ICON in tag.attributes
                    val isBrowsers = !own && (
                        "personal_toolbar_folder" in tag.attributes || "unfiled_bookmarks_folder" in tag.attributes ||
                            (levels.size <= 1 && name.lowercase() in BROWSER_FOLDERS)
                        )
                    val level = Level(if (isBrowsers || name.isEmpty()) parent else parent + name.take(MAX_TITLE))
                    tag.attributes[ICON]?.let { icon -> folderName(level)?.let { icons[it] = icon } }
                    pending = level
                }
                tag.name == "dl" && !tag.closing -> {
                    if (levels.size < MAX_DEPTH) {
                        levels.add(pending ?: Level(levels.lastOrNull()?.path.orEmpty()))
                    } else {
                        tooDeep++
                    }
                    pending = null
                }
                tag.name == "dl" -> if (tooDeep > 0) tooDeep-- else levels.removeLastOrNull()
                tag.name == "a" && !tag.closing -> {
                    val url = tag.attributes["href"]?.trim() ?: continue
                    when {
                        !isWebAddress(url) -> notWeb++
                        entries.size >= MAX_BOOKMARKS -> overLimit++
                        else -> {
                            val title = textAfter(html, tag.end).take(MAX_TITLE)
                            entries.add(
                                Entry(
                                    url,
                                    title.ifEmpty { UrlResolver.extractDisplayHost(url) },
                                    levels.lastOrNull()?.let(::folderName)
                                )
                            )
                        }
                    }
                }
            }
        }
        return Parsed(entries, notWeb, overLimit, icons)
    }

    /** Nested folders become one, named by the way to it; the nearest names are the ones kept. */
    private fun folderName(level: Level): String? =
        BookmarkShelf.folderName(level.path.joinToString(" / ").takeLast(BookmarkShelf.MAX_FOLDER_NAME))

    private fun isWebAddress(url: String): Boolean =
        url.length <= MAX_URL && UrlResolver.isWebUrl(url) &&
            url.none { it.isWhitespace() || it.isISOControl() } &&
            url.substringAfter("://").substringBefore('/').isNotEmpty()

    /** The text from [start] to the next tag: a name or a title, which have their `<` escaped. */
    private fun textAfter(html: String, start: Int): String {
        val end = html.indexOf('<', start).let { if (it < 0) html.length else it }
        // Control characters, written out or as entities, are no part of a name
        return unescape(html.substring(start, minOf(end, start + MAX_TITLE * 8)))
            .map { if (it.isISOControl()) ' ' else it }.joinToString("")
            .split(Regex("\\s+")).joinToString(" ").trim()
    }

    /** [text] as it is in the sync document: UTF-8, with what JSON escapes counted twice. */
    private fun textBytes(text: String): Int =
        text.toByteArray().size + text.count { it == '"' || it == '\\' || it == '/' }

    /** The tag opening at [open]. Whatever is there, [Tag.end] is further on. */
    private fun readTag(html: String, open: Int): Tag {
        var i = open + 1
        val closing = html.getOrNull(i) == '/'
        if (closing) i++
        val nameStart = i
        while (i < html.length && html[i].isLetterOrDigit()) i++
        val name = html.substring(nameStart, i).lowercase()
        // Not a tag at all: a lone "<", or a declaration
        if (name.isEmpty()) return Tag("", closing, emptyMap(), open + 1)
        val attributes = HashMap<String, String>()
        while (i < html.length && html[i] != '>') {
            if (html[i].isWhitespace() || html[i] == '/' || html[i] == '=') {
                i++
                continue
            }
            val keyStart = i
            while (i < html.length && !html[i].isWhitespace() && html[i] != '=' && html[i] != '>') i++
            val key = html.substring(keyStart, i).lowercase()
            while (i < html.length && html[i].isWhitespace()) i++
            var from = i
            var to = i
            if (i < html.length && html[i] == '=') {
                i++
                while (i < html.length && html[i].isWhitespace()) i++
                val quote = html.getOrNull(i)
                if (quote == '"' || quote == '\'') {
                    from = i + 1
                    to = html.indexOf(quote, from).let { if (it < 0) html.length else it }
                    i = minOf(to + 1, html.length)
                } else {
                    from = i
                    while (i < html.length && !html[i].isWhitespace() && html[i] != '>') i++
                    to = i
                }
            }
            // Only what is used is copied: an ICON can be very long
            if (key in KEPT_ATTRIBUTES) attributes[key] = unescape(html.substring(from, to))
        }
        return Tag(name, closing, attributes, minOf(i + 1, html.length))
    }

    private val ENTITY = Regex("&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|amp|lt|gt|quot|apos|nbsp);")

    private fun unescape(text: String): String {
        if ('&' !in text) return text
        return ENTITY.replace(text) { match ->
            val name = match.groupValues[1]
            when (name) {
                "amp" -> "&"
                "lt" -> "<"
                "gt" -> ">"
                "quot" -> "\""
                "apos" -> "'"
                "nbsp" -> " "
                else -> {
                    val code = if (name[1] == 'x' || name[1] == 'X') {
                        name.substring(2).toIntOrNull(16)
                    } else {
                        name.substring(1).toIntOrNull()
                    }
                    if (code != null && Character.isValidCodePoint(code) && code > 0) {
                        String(Character.toChars(code))
                    } else {
                        match.value
                    }
                }
            }
        }
    }

    /**
     * [here] with what [file] holds added to it. An address already bookmarked is left as it is.
     * The new ones go after the old, so the sites pinned to the rail stay the same, and are dated
     * older than them, which keeps that order on the user's other devices too. A folder with the
     * same name as one there is, whatever its case, is that folder.
     */
    fun merge(
        here: BookmarkShelfContent,
        file: Parsed,
        newId: () -> String,
        now: Long
    ): Pair<BookmarkShelfContent, Result> {
        val known = here.bookmarks.mapTo(HashSet()) { it.url }
        var bytes = here.bookmarks.sumOf { textBytes(it.url) + textBytes(it.title) }
        val before = here.bookmarks.map { it.createdAtMillis }.filter { it > 0 }.fold(now, ::minOf)
        val folders = here.folders.toMutableList()
        val added = ArrayList<BookmarkItem>()
        var alreadyThere = 0
        var noRoom = file.overLimit
        for (entry in file.entries) {
            if (entry.url in known) {
                alreadyThere++
                continue
            }
            val size = textBytes(entry.url) + textBytes(entry.title)
            if (here.bookmarks.size + added.size >= MAX_BOOKMARKS || bytes + size > MAX_TEXT_BYTES) {
                noRoom++
                continue
            }
            val folderId = entry.folder?.let { name ->
                folders.firstOrNull { it.name.equals(name, ignoreCase = true) }?.id
                    ?: if (folders.size >= MAX_FOLDERS) {
                        null
                    } else {
                        val folder = BookmarkFolder(newId(), name, BookmarkFolderIcons.resolve(file.icons[name]))
                        folders.add(folder)
                        folder.id
                    }
            }
            known.add(entry.url)
            bytes += size
            added.add(BookmarkItem(newId(), entry.title, entry.url, before - 1 - added.size, folderId))
        }
        return BookmarkShelfContent(here.bookmarks + added, folders) to
            Result(added.size, alreadyThere, file.notWeb, noRoom)
    }
}
