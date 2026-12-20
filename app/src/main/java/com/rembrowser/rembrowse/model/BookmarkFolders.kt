package com.rembrowser.rembrowse.model

/**
 * A folder of bookmarks, shown on the rail's pinned shelf above the loose pinned sites: its icon
 * opens it in place, its sites sliding out below it. One level only: a folder holds bookmarks,
 * never another folder. Which bookmarks it holds is said by each bookmark
 * ([BookmarkItem.folderId]), so a bookmark is in one folder at most and keeps its place in the
 * one list of bookmarks whatever folder it is in.
 *
 * @param iconKey one of [BookmarkFolderIcons.keys]. Kept as saved even when this version doesn't
 *   know it (one saved by a later version), and drawn as the plain folder then
 *   ([BookmarkFolderIcons.resolve]).
 */
data class BookmarkFolder(
    val id: String,
    val name: String,
    val iconKey: String = BookmarkFolderIcons.DEFAULT
)

/**
 * The icons a folder can have, by the stable key that is saved: never an ordinal or an icon's
 * class name, so the list can be reordered and grown, and a key this version doesn't know is
 * drawn as the plain folder. The pictures themselves are the UI's (FolderIcons in the rail).
 */
object BookmarkFolderIcons {
    const val DEFAULT = "folder"

    /** A robot's head, for a folder of AI sites. */
    const val ROBOT = "smart_toy"

    /** Every key, in the order the picker shows them. */
    val keys: List<String> = listOf(
        DEFAULT,
        ROBOT,
        "code",
        "chat",
        "work",
        "shopping",
        "finance",
        "news",
        "video",
        "music",
        "games",
        "star",
        "school",
        "travel",
        "home",
        "palette"
    )

    /** [key] when it is one of [keys], otherwise the plain folder's. */
    fun resolve(key: String?): String = key?.takeIf { it in keys } ?: DEFAULT
}

/**
 * The bookmarks and their folders, and what the rail and the bookmarks list make of them. Pure,
 * so the rules (which sites are pinned, where a deleted folder's bookmarks go) are tested
 * without a screen.
 */
object BookmarkShelf {
    /** How many loose bookmarks are pinned to the rail; the rest live in the bookmarks list. */
    const val MAX_PINNED_SITES = 6

    /** Whether [bookmark] is in one of [folders]; a folder id that names none counts as loose. */
    private fun isFoldered(bookmark: BookmarkItem, folderIds: Set<String>): Boolean =
        bookmark.folderId != null && bookmark.folderId in folderIds

    /** The bookmarks in no folder, in their saved order. */
    fun looseBookmarks(bookmarks: List<BookmarkItem>, folders: List<BookmarkFolder>): List<BookmarkItem> {
        val folderIds = folders.mapTo(HashSet()) { it.id }
        return bookmarks.filterNot { isFoldered(it, folderIds) }
    }

    /**
     * The loose sites pinned to the rail: the first [MAX_PINNED_SITES] bookmarks in no folder.
     * Bookmarks in a folder don't take a place: the folder shows them, as many as it holds.
     */
    fun pinnedSites(bookmarks: List<BookmarkItem>, folders: List<BookmarkFolder>): List<BookmarkItem> =
        looseBookmarks(bookmarks, folders).take(MAX_PINNED_SITES)

    /** The bookmarks in the folder [folderId], in their saved order. */
    fun bookmarksIn(bookmarks: List<BookmarkItem>, folderId: String): List<BookmarkItem> =
        bookmarks.filter { it.folderId == folderId }

    /**
     * By folder id, how many of the [folders]' bookmarks have a tab open ([openBookmarkIds]): a
     * folder with any has the same dot on its icon as a pinned site, and its name says how many.
     * A folder with none is left out.
     */
    fun openSiteCounts(
        folders: List<BookmarkFolder>,
        bookmarks: List<BookmarkItem>,
        openBookmarkIds: Set<String>
    ): Map<String, Int> {
        val folderIds = folders.mapTo(HashSet()) { it.id }
        return bookmarks
            .filter { it.id in openBookmarkIds && isFoldered(it, folderIds) }
            .groupingBy { it.folderId!! }
            .eachCount()
    }

    /**
     * [bookmarks] with [bookmarkId] moved into [folderId], or out of any folder when it is null.
     * A folder that isn't in [folders] moves it nowhere.
     */
    fun moveToFolder(
        bookmarks: List<BookmarkItem>,
        folders: List<BookmarkFolder>,
        bookmarkId: String,
        folderId: String?
    ): List<BookmarkItem> {
        if (folderId != null && folders.none { it.id == folderId }) return bookmarks
        return bookmarks.map { if (it.id == bookmarkId) it.copy(folderId = folderId) else it }
    }

    /**
     * [bookmarks] with every bookmark of the folder [folderId] back among the loose ones, for a
     * folder being deleted: deleting a folder never deletes what it holds.
     */
    fun releaseFolder(bookmarks: List<BookmarkItem>, folderId: String): List<BookmarkItem> =
        bookmarks.map { if (it.folderId == folderId) it.copy(folderId = null) else it }

    /**
     * [bookmarks] with any folder id that names none of [folders] cleared: a bookmark of a folder
     * deleted by an older version, say, which kept the bookmark's key but not the folder.
     */
    fun withoutStrayFolders(bookmarks: List<BookmarkItem>, folders: List<BookmarkFolder>): List<BookmarkItem> {
        val folderIds = folders.mapTo(HashSet()) { it.id }
        return bookmarks.map { if (it.folderId != null && it.folderId !in folderIds) it.copy(folderId = null) else it }
    }

    /** A folder's name as typed, trimmed, or null when nothing is left to call it. */
    fun folderName(input: String): String? = input.trim().take(MAX_FOLDER_NAME).takeIf { it.isNotEmpty() }

    /** Long enough for any sensible name; the rail cuts it short with an ellipsis anyway. */
    const val MAX_FOLDER_NAME = 60
}
