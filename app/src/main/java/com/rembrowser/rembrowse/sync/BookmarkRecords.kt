package com.rembrowser.rembrowse.sync

import com.rembrowser.rembrowse.model.BookmarkFolder
import com.rembrowser.rembrowse.model.BookmarkFolderIcons
import com.rembrowser.rembrowse.model.BookmarkItem
import com.rembrowser.rembrowse.model.BookmarkShelf
import com.rembrowser.rembrowse.util.UrlResolver
import org.json.JSONArray
import org.json.JSONObject

/** A bookmark as the devices agree on it. Its address is what tells it from others: ids are each device's own. */
data class BookmarkRecord(
    val url: String,
    val title: String,
    val createdAt: Long,
    val folderId: String?,
    val changedAt: Long,
    val deleted: Boolean = false
)

/** A bookmark folder as the devices agree on it. [order] is its place among the others. */
data class FolderRecord(
    val id: String,
    val name: String,
    val iconKey: String,
    val order: Long,
    val changedAt: Long,
    val deleted: Boolean = false
)

data class BookmarkShelfContent(val bookmarks: List<BookmarkItem>, val folders: List<BookmarkFolder>)

/**
 * The bookmarks and folders with when each was last changed, deleted ones too, so that two devices
 * changed apart from each other can be brought together: of each, the newest change counts. Every
 * device holds all of it, and in whichever order they hear from each other they end up the same.
 */
data class BookmarkRecords(
    val bookmarks: Map<String, BookmarkRecord> = emptyMap(),
    val folders: Map<String, FolderRecord> = emptyMap()
) {
    val hasBookmarks: Boolean get() = bookmarks.values.any { !it.deleted }

    /** These with what was changed on this device since: [here] is what it shows now. */
    fun noting(here: BookmarkShelfContent, now: Long): BookmarkRecords {
        val shownFolders = here.folders.associateBy { it.id }
        val newFolders = folders.toMutableMap()
        here.folders.forEachIndexed { index, folder ->
            val old = folders[folder.id]
            if (old == null || old.deleted || old.name != folder.name || old.iconKey != folder.iconKey) {
                newFolders[folder.id] = FolderRecord(
                    folder.id, folder.name, folder.iconKey,
                    order = old?.order ?: (now + index), changedAt = after(old?.changedAt, now)
                )
            }
        }
        folders.values.filter { !it.deleted && it.id !in shownFolders }
            .forEach { newFolders[it.id] = it.copy(deleted = true, changedAt = after(it.changedAt, now)) }

        val shown = here.bookmarks.filter(::canSync).distinctBy { it.url }
            .associate { it.url to it.copy(title = it.title.take(MAX_TITLE)) }
        val newBookmarks = bookmarks.toMutableMap()
        shown.values.forEach { item ->
            val old = bookmarks[item.url]
            if (old == null || old.deleted || old.title != item.title || old.folderId != item.folderId) {
                newBookmarks[item.url] = BookmarkRecord(
                    item.url, item.title, item.createdAtMillis, item.folderId, changedAt = after(old?.changedAt, now)
                )
            }
        }
        bookmarks.values.filter { !it.deleted && it.url !in shown }
            .forEach { newBookmarks[it.url] = it.copy(deleted = true, changedAt = after(it.changedAt, now)) }
        return if (newBookmarks == bookmarks && newFolders == folders) this else BookmarkRecords(newBookmarks, newFolders)
    }

    /**
     * These together with a device's that has not synced before: nothing is deleted on either
     * side. A folder it has under the same name is taken for the same one.
     */
    fun joinedBy(here: BookmarkShelfContent, now: Long): BookmarkRecords {
        val live = folders.values.filterNot { it.deleted }
        val sameAs = here.folders.mapNotNull { folder ->
            if (live.any { it.id == folder.id }) return@mapNotNull null
            live.sortedBy { it.id }.firstOrNull { it.name.equals(folder.name, ignoreCase = true) }?.let { folder.id to it.id }
        }.toMap()
        val content = shownOn(BookmarkShelfContent(emptyList(), emptyList())) { it }
        val ownFolders = here.folders.filter { it.id !in sameAs && content.folders.none { folder -> folder.id == it.id } }
        val known = content.bookmarks.mapTo(HashSet()) { it.url }
        val ownBookmarks = here.bookmarks.filter { it.url !in known }
            .map { it.copy(folderId = it.folderId?.let { id -> sameAs[id] ?: id }) }
        return noting(BookmarkShelfContent(content.bookmarks + ownBookmarks, content.folders + ownFolders), now)
    }

    /** These and [other]'s, the newer of each. */
    fun mergedWith(other: BookmarkRecords): BookmarkRecords = BookmarkRecords(
        merge(bookmarks, other.bookmarks) { a, b -> compareValuesBy(a, b, { it.changedAt }, { it.deleted }, { it.toString() }) },
        merge(folders, other.folders) { a, b -> compareValuesBy(a, b, { it.changedAt }, { it.deleted }, { it.toString() }) }
    ).let { if (it == this) this else it }

    /**
     * What a device showing [here] shows by these records: its own order and ids are kept, new
     * bookmarks go in by their age (the newest are first), and what can't be synced stays.
     */
    fun shownOn(here: BookmarkShelfContent, newId: (url: String) -> String): BookmarkShelfContent {
        val liveFolders = folders.values.filterNot { it.deleted }
            .sortedWith(compareBy({ it.order }, { it.id }))
            .map { BookmarkFolder(it.id, it.name, BookmarkFolderIcons.resolve(it.iconKey)) }
        val seen = HashSet<String>()
        val items = here.bookmarks.mapNotNull { item ->
            if (!canSync(item)) return@mapNotNull item
            val record = bookmarks[item.url]?.takeUnless { it.deleted } ?: return@mapNotNull null
            if (!seen.add(item.url)) return@mapNotNull null
            item.copy(title = record.title, folderId = record.folderId)
        }.toMutableList()
        bookmarks.values.filter { !it.deleted && it.url !in seen }.sortedBy { it.createdAt }.forEach { record ->
            val at = items.indexOfFirst { it.createdAtMillis < record.createdAt }.let { if (it < 0) items.size else it }
            items.add(at, BookmarkItem(newId(record.url), record.title, record.url, record.createdAt, record.folderId))
        }
        return BookmarkShelfContent(BookmarkShelf.withoutStrayFolders(items, liveFolders), liveFolders)
    }

    /**
     * Without what was deleted so long ago that every device in use has heard of it. One that any
     * of [others] still has is kept: a device not used since would bring it back.
     */
    fun withoutOldDeletions(now: Long, others: Collection<BookmarkRecords>): BookmarkRecords {
        fun isOld(deleted: Boolean, at: Long) = deleted && at < now - KEEP_DELETIONS_MS
        return BookmarkRecords(
            bookmarks.filterValues { r -> !isOld(r.deleted, r.changedAt) || others.any { it.bookmarks[r.url]?.deleted == false } },
            folders.filterValues { r -> !isOld(r.deleted, r.changedAt) || others.any { it.folders[r.id]?.deleted == false } }
        )
    }

    fun toJson(): JSONObject = JSONObject()
        .put("bookmarks", JSONArray(bookmarks.values.map {
            JSONObject().put("url", it.url).put("title", it.title).put("created", it.createdAt)
                .put("folder", it.folderId).put("changed", it.changedAt).apply { if (it.deleted) put("deleted", true) }
        }))
        .put("folders", JSONArray(folders.values.map {
            JSONObject().put("id", it.id).put("name", it.name).put("icon", it.iconKey).put("order", it.order)
                .put("changed", it.changedAt).apply { if (it.deleted) put("deleted", true) }
        }))

    companion object {
        private const val KEEP_DELETIONS_MS = 365L * 24 * 60 * 60 * 1000
        private const val MAX_TITLE = 500

        fun fromJson(json: JSONObject): BookmarkRecords = BookmarkRecords(
            bookmarks = json.objects("bookmarks").mapNotNull { o ->
                BookmarkRecord(
                    url = o.optString("url"), title = o.optString("title").take(MAX_TITLE), createdAt = o.optLong("created"),
                    folderId = o.optString("folder").takeIf { it.isNotEmpty() },
                    changedAt = o.optLong("changed"), deleted = o.optBoolean("deleted")
                ).takeIf { UrlResolver.isWebUrl(it.url) }
            }.associateBy { it.url },
            folders = json.objects("folders").mapNotNull { o ->
                val name = BookmarkShelf.folderName(o.optString("name")) ?: return@mapNotNull null
                FolderRecord(
                    id = o.optString("id"), name = name, iconKey = o.optString("icon"), order = o.optLong("order"),
                    changedAt = o.optLong("changed"), deleted = o.optBoolean("deleted")
                ).takeIf { it.id.isNotEmpty() }
            }.associateBy { it.id }
        )

        private fun canSync(item: BookmarkItem) = UrlResolver.isWebUrl(item.url)

        /** A change made after seeing another counts as the later one, whatever the devices' clocks say. */
        private fun after(previous: Long?, now: Long): Long = if (previous == null) now else maxOf(now, previous + 1)

        private fun <T> merge(a: Map<String, T>, b: Map<String, T>, order: Comparator<T>): Map<String, T> {
            val both = a.toMutableMap()
            b.forEach { (key, value) -> both.merge(key, value!!) { x, y -> if (order.compare(x, y) >= 0) x else y } }
            return both
        }
    }
}

internal fun JSONObject.strings(name: String): List<String> {
    val array = optJSONArray(name) ?: return emptyList()
    return (0 until array.length()).map(array::optString)
}

internal fun JSONObject.objects(name: String): List<JSONObject> {
    val array = optJSONArray(name) ?: return emptyList()
    return (0 until array.length()).mapNotNull(array::optJSONObject)
}
