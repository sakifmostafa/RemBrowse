package com.rembrowser.rembrowse.sync

/** How long it is remembered that something was removed: as long as with bookmarks. */
internal const val KEEP_REMOVALS_MILLIS = 365L * 24 * 60 * 60 * 1000

/**
 * What a removal must be later than to count for a thing: when that last [changed], and when it was
 * last [kept], which is when a device that had it joined the others (see [RecordRules.together]).
 */
internal data class ChangeTimes(val changed: Long, val kept: Long)

/** That a thing was removed, as it was [upTo] these times: a later change to it still counts. Remembered since [at]. */
internal data class Removal(val upTo: ChangeTimes, val at: Long) {
    fun covers(times: ChangeTimes) = upTo.changed >= times.changed && upTo.kept >= times.kept

    fun with(other: Removal) = Removal(
        ChangeTimes(maxOf(upTo.changed, other.upTo.changed), maxOf(upTo.kept, other.upTo.kept)), at = maxOf(at, other.at)
    )
}

/**
 * Things that have an id, as one device knows them: those there are, and those that were removed.
 * One that is in neither this device has never heard of, which says nothing against it.
 */
internal data class RecordsById<T : Any>(val live: Map<String, T>, val removed: Map<String, Removal>)

/**
 * How a kind of thing is brought together by its ids. Of each the newest change counts, and being
 * removed is one. All the devices do the same with the same documents, their own among them, so in
 * whatever order they hear from each other they end up the same.
 */
internal abstract class RecordRules<T : Any> {
    abstract fun timesOf(record: T): ChangeTimes

    /** [record], [ChangeTimes.kept] at this time or later. Nothing of what it says is any newer for that. */
    abstract fun kept(record: T, at: Long): T

    /** What counts of two states of one thing, whichever of them is named first. */
    abstract fun newest(one: T, other: T): T

    /** What the user has only one of, such as the page at an address. */
    abstract fun uniqueBy(record: T): Any

    /** Which of the things that have the same [uniqueBy] the user has: the greatest. No two are equal. */
    abstract val preference: Comparator<T>

    /**
     * What the user has of these [records]. Two devices that hadn't heard of each other may have saved
     * the same thing, under an id each. Both are kept, and all devices show the same one. That may
     * have been removed, or made into something else, on a device that is away, and then the other is
     * all there is.
     */
    fun shown(records: Collection<T>): List<T> = records.groupBy(::uniqueBy).values.map { it.maxWith(preference) }

    /** All of these [records] that are the same to the user as [one], which they remove or change. */
    fun sameAs(one: T, records: Collection<T>): List<T> {
        val unique = uniqueBy(one)
        return records.filter { uniqueBy(it) == unique }
    }

    /**
     * What this device has [here] together with what the [others] have.
     *
     * The first time after this was turned on the device is joining. All that it has stays, or is
     * back on all of them, whatever was removed until now: of some of that it may only hear later,
     * so each thing says since when it is kept. What it says was removed itself does count for what
     * the others have: nothing is noted while this is off, so that was when it was on before, and
     * they may not have heard of it.
     */
    fun together(here: RecordsById<T>, others: List<RecordsById<T>>, isJoining: Boolean, now: Long): RecordsById<T> {
        val forgotten = now - KEEP_REMOVALS_MILLIS
        val removed = LinkedHashMap(if (isJoining) here.removed.filterValues { it.at >= forgotten } else here.removed)
        for (device in others) device.removed.forEach { (id, removal) -> removed.merge(id, removal, Removal::with) }

        val live = LinkedHashMap(here.live)
        if (isJoining) live.replaceAll { id, record -> kept(record, maxOf(now, (removed[id]?.upTo?.kept ?: 0) + 1)) }
        for (device in others) device.live.forEach { (id, record) -> live.merge(id, record, ::newest) }

        live.entries.removeAll { (id, record) -> removed[id]?.covers(timesOf(record)) == true }
        removed.keys.removeAll(live.keys)
        // A device not used for longer than that still has what was removed, and would bring it back
        removed.entries.removeAll { (id, removal) -> removal.at < forgotten && others.none { id in it.live } }
        return RecordsById(live, removed)
    }
}
