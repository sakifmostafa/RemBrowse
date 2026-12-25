package com.rembrowser.rembrowse.model

/**
 * A page saved to read later. [id] never changes, and [changedAtMillis] is when anything about the
 * entry last did, so that two devices' lists can be brought together one day.
 *
 * @param addedAtMillis when it was saved, or saved again after it was read.
 */
data class ReadingListEntry(
    val id: String,
    val url: String,
    val title: String,
    val addedAtMillis: Long,
    val changedAtMillis: Long = addedAtMillis,
    val read: Boolean = false
)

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
