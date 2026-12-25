package com.rembrowser.rembrowse.sync

/** How long it is remembered that something was removed: as long as with bookmarks. */
internal const val KEEP_REMOVALS_MILLIS = 365L * 24 * 60 * 60 * 1000

/**
 * Things that have an id, as one device knows them: those there are, and when others were removed.
 * One that is in neither this device has never heard of, which says nothing against it.
 */
internal data class RecordsById<T : Any>(val live: Map<String, T>, val removed: Map<String, Long>)

/**
 * How a kind of thing is brought together by its ids. Of each the newest change counts, and being
 * removed is one. All the devices do the same with the same documents, their own among them, so in
 * whatever order they hear from each other they end up the same.
 */
internal abstract class RecordRules<T : Any> {
    abstract fun changedAt(record: T): Long

    /** [record] as if it had changed [at] this time, though it is the same. */
    abstract fun touched(record: T, at: Long): T

    /** What counts of two states of one thing, whichever of them is named first. */
    abstract fun newest(one: T, other: T): T

    /** What only one thing can have, such as a page's address; null if others may have the same. */
    abstract fun uniqueBy(record: T): Any?

    /** Which of the things that have the same [uniqueBy] stays: the greatest. No two are equal. */
    abstract val preference: Comparator<T>

    /**
     * What this device has [here] together with what the [others] have.
     *
     * The first time after this was turned on, the device is joining, as it does since [joiningSince],
     * and nothing is removed for it on either side: what it removed before then stays on the others,
     * and what they removed and it still has is back on all of them.
     */
    fun together(here: RecordsById<T>, others: List<RecordsById<T>>, joiningSince: Long?, now: Long): RecordsById<T> {
        val isJoining = joiningSince != null
        val removed = LinkedHashMap(if (joiningSince == null) here.removed else here.removed.filterValues { it > joiningSince })
        for (device in others) device.removed.forEach { (id, at) -> removed.merge(id, at, ::maxOf) }

        val live = LinkedHashMap(here.live)
        if (isJoining) {
            live.replaceAll { id, record ->
                val at = removed[id]
                if (at != null && at >= changedAt(record)) touched(record, at + 1) else record
            }
        }
        for (device in others) device.live.forEach { (id, record) -> live.merge(id, record, ::newest) }

        live.entries.removeAll { (id, record) -> removed[id].let { it != null && it >= changedAt(record) } }
        removed.keys.removeAll(live.keys)

        // The same thing under two ids, from two devices that hadn't heard of each other. The time is the earliest that
        // removes it: were it a later one, or this device's, a change made to it elsewhere meanwhile would be lost
        live.entries.groupBy({ uniqueBy(it.value) }, { it.key to it.value }).forEach { (shared, records) ->
            if (shared == null || records.size == 1) return@forEach
            val kept = records.maxWith { a, b -> preference.compare(a.second, b.second) }
            for ((id, record) in records) if (id != kept.first) {
                live -= id
                removed[id] = changedAt(record) + 1
            }
        }

        // A device not used for longer than that still has what was removed, and would bring it back
        removed.entries.removeAll { (id, at) -> at < now - KEEP_REMOVALS_MILLIS && others.none { id in it.live } }
        return RecordsById(live, removed)
    }
}
