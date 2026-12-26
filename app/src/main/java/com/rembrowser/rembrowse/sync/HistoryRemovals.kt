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
     * The time a visit to [url] gets that is made [now]: later than the last visit there, its removal
     * and the clearing, whatever this device's clock says. They may come from a device whose clock is
     * ahead, and would count instead of this one. That goes for a history that isn't synced just now,
     * too: once it is again, what was visited meanwhile would be gone.
     */
    fun timeOfVisit(url: String, history: List<HistoryEntry>, now: Long): Long {
        val marks = marks.value
        // It never was: there is no other device's clock to get past
        if (!isSynced && marks == HistoryMarks()) return now
        val visitedAt = history.firstOrNull { it.url == url }?.visitedAtMillis ?: 0
        val removedAt = if (marks.removed.isEmpty()) 0 else marker?.let { marks.removed[it.markOf(url)] } ?: 0
        // Until this device's clock has got past the clearing, its visits still come one after the other
        val clearedAt = if (now > marks.clearedAt) 0 else maxOf(marks.clearedAt, history.firstOrNull()?.visitedAtMillis ?: 0)
        return maxOf(now, maxOf(visitedAt, removedAt, clearedAt) + 1)
    }

    /** The user removes the page [url] from the [history]. To be told before the list changes. */
    fun removing(url: String, history: List<HistoryEntry>, now: Long) {
        val visitedAt = history.firstOrNull { it.url == url }?.visitedAtMillis ?: return
        note(mapOf(url to maxOf(now, visitedAt)))
    }

    /** Notes that these pages were taken out, each with the time up to which no visit counts. */
    private fun note(pages: Map<String, Long>) {
        early?.putAll(pages)
        val marker = marker ?: return
        val removed = marks.value.removed.toMutableMap()
        for ((url, at) in pages) removed.merge(marker.markOf(url), at, ::maxOf)
        set(marks.value.copy(removed = removed))
    }

    /**
     * The user clears the [history]. To be told before the list changes. A visit more than a day
     * ahead was dated by a clock that was wrong. It is taken out by a mark of its own: cleared up to
     * that time, the history would lose all that is visited until then, on any device.
     */
    fun clearing(history: List<HistoryEntry>, now: Long) {
        if (!isSynced) return
        val visits = history.map { it.visitedAtMillis }.filter { it <= now + DAY_MILLIS }
        val at = maxOf(now, marks.value.clearedAt, visits.maxOrNull() ?: 0)
        // Of the marks of single pages, only those from later are still of use
        set(marks.value.copy(clearedAt = at, removed = marks.value.removed.filterValues { it > at }))
        note(history.filter { it.visitedAtMillis > at }.associate { it.url to it.visitedAtMillis })
    }

    /** Told a moment after each start whether the history is synced, and whenever that changes. */
    internal fun syncedWith(marker: Marker?, now: Long) {
        this.marker = marker
        val before = early
        early = null
        if (marker == null) {
            // If it was cleared before this was known, it was cleared here alone
            val noted = if (before != null) saved else marks.value
            set(noted.copy(removed = noted.removed.filterValues { it >= now - KEEP_REMOVALS_MILLIS }))
        } else if (before != null) {
            note(before)
        }
    }

    internal fun set(marks: HistoryMarks) {
        if (marks == _marks.value) return
        _marks.value = marks
        save(marks)
    }

    private companion object {
        const val DAY_MILLIS = 24 * 60 * 60_000L
    }
}
