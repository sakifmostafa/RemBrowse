package com.rembrowser.rembrowse.model

/**
 * A page saved to read later. [id] never changes, and [changedAtMillis] is when anything about the
 * entry last did, by which two devices' lists are brought together (ReadingListSync).
 *
 * @param addedAtMillis when it was saved, or saved again after it was read.
 * @param keptAtMillis no removal before this counts: a device that joined the others then still had the page.
 */
data class ReadingListEntry(
    val id: String,
    val url: String,
    val title: String,
    val addedAtMillis: Long,
    val changedAtMillis: Long = addedAtMillis,
    val read: Boolean = false,
    val keptAtMillis: Long = 0
) {
    /** A removal counts for what was changed or kept until then. */
    val lastAtMillis: Long get() = maxOf(changedAtMillis, keptAtMillis)
}

/** That the entry [id] was removed, and when. Nothing here says which page it was. */
data class ReadingListRemoval(val id: String, val removedAtMillis: Long)

/**
 * The reading list as it is stored. The removals are for bringing it together with another
 * device's: without them, a page removed here would come back from there.
 */
data class ReadingListContent(
    /** A page may be there twice, if two devices had saved it: ReadingListRules.shown tells which entry counts. */
    val entries: List<ReadingListEntry> = emptyList(),
    val removals: List<ReadingListRemoval> = emptyList(),
    /** The round of syncing (SyncConfig.rounds) in which it was last brought together, or null if it never was. */
    val syncRound: String? = null
) {
    /** Without the page of the entry [id], and with notes that it was removed if other devices are to hear of it. */
    fun without(id: String, now: Long, isNoted: Boolean): ReadingListContent {
        val page = entries.firstOrNull { it.id == id } ?: return this
        val (gone, left) = entries.partition { it.url == page.url }
        val notes = if (isNoted) gone.map { ReadingListRemoval(it.id, changeAfter(it.lastAtMillis, now)) } else emptyList()
        return copy(entries = left, removals = removals + notes)
    }

    /** With [entry], in place of the one with its id if there is one; it no longer counts as removed. */
    fun with(entry: ReadingListEntry): ReadingListContent = copy(
        entries = entries.filterNot { it.id == entry.id } + entry,
        removals = removals.filterNot { it.id == entry.id }
    )

    /**
     * Without the removals so old that every device in use has heard of them. A list that is synced
     * keeps them until it is next brought together: only then is it known whether one still has the page.
     */
    fun withoutOldRemovals(now: Long): ReadingListContent {
        if (syncRound != null) return this
        val kept = removals.filter { it.removedAtMillis >= now - KEEP_REMOVALS_MS }
        return if (kept.size == removals.size) this else copy(removals = kept)
    }

    companion object {
        /** As long as the deleted bookmarks' (BookmarkRecords). */
        const val KEEP_REMOVALS_MS = 365L * 24 * 60 * 60 * 1000

        /** A change made after another counts as the later one, whatever the clock says. */
        fun changeAfter(previous: Long, now: Long): Long = maxOf(now, previous + 1)
    }
}

/** What to read first: unread pages, the newest at the top, then the read ones, the last read at the top. */
fun List<ReadingListEntry>.inReadingOrder(): List<ReadingListEntry> {
    val (read, unread) = partition { it.read }
    return unread.sortedByDescending { it.addedAtMillis } + read.sortedByDescending { it.changedAtMillis }
}

/** The short note after a change to the reading list. [serial] tells two alike notes apart. */
data class ReadingListNotice(val kind: Kind, val serial: Long) {
    enum class Kind { ADDED, ALREADY_THERE, REMOVED }

    val message: String
        get() = when (kind) {
            Kind.ADDED -> "Added to reading list"
            Kind.ALREADY_THERE -> "Already in your reading list"
            Kind.REMOVED -> "Removed from reading list"
        }
}
