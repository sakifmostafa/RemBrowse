package com.rembrowser.rembrowse.model

/**
 * A page in the browsing history. One entry per address: visiting it again moves it to the
 * top with the new time, as desktop browsers' history lists show it.
 */
data class HistoryEntry(
    val url: String,
    val title: String,
    val visitedAtMillis: Long
) {
    /** What a list shows: the page's title, or its address when it had none. */
    val displayTitle: String
        get() = title.ifBlank { url }
}

/**
 * What was taken out of a history that is synced, for the user's other devices to take out too:
 * whatever was visited up to [clearedAt], and of the pages in [removed] whatever up to the time
 * there. A page stands there under a keyed hash of its address (see sync.Marker), never under the
 * address: what the user removed is not to be read anywhere any more.
 */
data class HistoryMarks(
    val clearedAt: Long = 0,
    val removed: Map<String, Long> = emptyMap(),
    /** The round of syncing (SyncConfig.rounds) in which the history was last brought together, or null if it never was. */
    val syncRound: String? = null
)
