package com.rembrowser.rembrowse.sync

import com.rembrowser.rembrowse.model.HistoryEntry
import com.rembrowser.rembrowse.model.HistoryMarks
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Notes what the user takes out of the history while it is synced, for [HistorySync] to have it
 * taken out on their other devices. While it isn't synced nothing is noted: it would only say that
 * there was something to take out. What was noted before is kept, as a device that was away has not
 * heard of it. Main thread only.
 */
class HistoryRemovals(private val saved: HistoryMarks, private val save: (HistoryMarks) -> Unit) {
    private val _marks = MutableStateFlow(saved)
    val marks: StateFlow<HistoryMarks> = _marks.asStateFlow()

    /** Makes the pages' marks for the devices it is synced with; null while it isn't synced. */
    private var marker: Marker? = null

    /** The pages removed before it is known whether the history is synced, a moment after each start; then null. */
    private var early: MutableMap<String, Long>? = mutableMapOf()
    private val isSynced get() = marker != null || early != null

    /**
     * The time a visit to [url] gets that is made [now]. While the history is synced it is later than
     * the last visit there, its removal and the clearing, whatever this device's clock says: they may
     * come from a device whose clock is ahead, and would count instead of this one.
     */
    fun timeOfVisit(url: String, history: List<HistoryEntry>, now: Long): Long {
        if (!isSynced) return now
        val marks = marks.value
        val visitedAt = history.firstOrNull { it.url == url }?.visitedAtMillis ?: 0
        val removedAt = if (marks.removed.isEmpty()) 0 else marker?.let { marks.removed[it.markOf(url)] } ?: 0
        // Until this device's clock has got past the clearing, its visits still come one after the other
        val clearedAt = if (now > marks.clearedAt) 0 else maxOf(marks.clearedAt, history.firstOrNull()?.visitedAtMillis ?: 0)
        return maxOf(now, maxOf(visitedAt, removedAt, clearedAt) + 1)
    }

    /** The user removes the page [url] from the [history]. To be told before the list changes. */
    fun removing(url: String, history: List<HistoryEntry>, now: Long) {
        val visitedAt = history.firstOrNull { it.url == url }?.visitedAtMillis ?: return
        val at = maxOf(now, visitedAt)
        early?.put(url, at)
        marker?.let { note(url, at, it) }
    }

    private fun note(url: String, at: Long, marker: Marker) {
        val removed = marks.value.removed
        val mark = marker.markOf(url)
        set(marks.value.copy(removed = removed + (mark to maxOf(at, removed[mark] ?: 0))))
    }

    /** The user clears the [history]. To be told before the list changes. */
    fun clearing(history: List<HistoryEntry>, now: Long) {
        if (!isSynced) return
        val at = maxOf(now, marks.value.clearedAt, history.maxOfOrNull { it.visitedAtMillis } ?: 0)
        // Leaves no use for the marks of single pages
        set(marks.value.copy(clearedAt = at, removed = emptyMap()))
    }

    /** Told a moment after each start whether the history is synced, and whenever that changes. */
    internal fun syncedWith(marker: Marker?, now: Long) {
        this.marker = marker
        if (marker == null) {
            // If it was cleared before this was known, it was cleared here alone
            val noted = if (early != null) saved else marks.value
            set(noted.copy(removed = noted.removed.filterValues { it >= now - KEEP_REMOVALS_MILLIS }))
        } else {
            early?.forEach { (url, at) -> note(url, at, marker) }
        }
        early = null
    }

    internal fun set(marks: HistoryMarks) {
        if (marks == _marks.value) return
        _marks.value = marks
        save(marks)
    }
}
