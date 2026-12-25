package com.rembrowser.rembrowse.sync

import com.rembrowser.rembrowse.data.readingListEntries
import com.rembrowser.rembrowse.data.readingListRemovals
import com.rembrowser.rembrowse.data.removalsToJson
import com.rembrowser.rembrowse.data.toJson
import com.rembrowser.rembrowse.model.ReadingListContent
import com.rembrowser.rembrowse.model.ReadingListEntry
import com.rembrowser.rembrowse.model.ReadingListRemoval
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject

/** The reading list as one of the [SyncedKind]s: by the entries' ids, and each page once. */
class ReadingListSync(
    private val content: StateFlow<ReadingListContent>,
    private val apply: (ReadingListContent) -> Unit,
    private val clock: () -> Long = System::currentTimeMillis,
    private val worker: CoroutineDispatcher = Dispatchers.IO
) : SyncedKind {
    override val name = SyncDocs.READING_LIST
    override val changes get() = content
    override val revision get() = content.value

    override suspend fun bringTogether(documents: List<KindDocument>, round: SyncRound) =
        bringTogether(worker, { content.value }, apply) { here ->
            // What only this device can open, such as a page of an extension, stays out of it
            val (shared, own) = here.entries.partition { it.shared() != null }
            val together = ReadingListRules.together(
                here = recordsOf(shared.mapNotNull { it.shared() }, here.removals),
                others = documents.countingIn(round, here.syncRound).mapNotNull { it.json()?.let(::read) },
                joiningSince = round.since.takeIf { here.syncRound != round.id },
                now = clock()
            )
            ReadingListContent(
                entries = together.live.values + own,
                removals = together.removed.map { (id, at) -> ReadingListRemoval(id, at) },
                syncRound = round.id
            ).let { if (it.isSameAs(here)) here else it }
        }

    override suspend fun document(round: SyncRound): ByteArray? {
        val here = content.value
        if (here.syncRound != round.id) return null
        return withContext(worker) {
            JSONObject()
                .put("entries", here.entries.mapNotNull { it.shared() }.toJson())
                .put("removals", here.removals.removalsToJson())
                .toDocument()
        }
    }

    private fun read(json: JSONObject) = recordsOf(
        (json.optJSONArray("entries") ?: JSONArray()).readingListEntries().mapNotNull { it.shared() },
        (json.optJSONArray("removals") ?: JSONArray()).readingListRemovals()
    )

    private fun recordsOf(entries: List<ReadingListEntry>, removals: List<ReadingListRemoval>) =
        RecordsById(entries.associateBy { it.id }, removals.associate { it.id to it.removedAtMillis })

    /** The entry as all devices have it, or null when it is none of theirs. */
    private fun ReadingListEntry.shared(): ReadingListEntry? = syncedPage(url, title)?.let { copy(title = it.title) }

    /** The order is each device's own. */
    private fun ReadingListContent.isSameAs(other: ReadingListContent) = syncRound == other.syncRound &&
        entries.toSet() == other.entries.toSet() && removals.toSet() == other.removals.toSet()
}

internal object ReadingListRules : RecordRules<ReadingListEntry>() {
    override fun changedAt(record: ReadingListEntry) = record.changedAtMillis
    override fun touched(record: ReadingListEntry, at: Long) = record.copy(changedAtMillis = at)
    override fun uniqueBy(record: ReadingListEntry) = record.url
    override val preference: Comparator<ReadingListEntry> = compareBy({ it.changedAtMillis }, { it.id })

    // Two states with the same time are possible only by devices whose clocks differ
    private val newer = compareBy<ReadingListEntry>({ it.changedAtMillis }, { it.addedAtMillis }, { it.read }, { it.title }, { it.url })
    override fun newest(one: ReadingListEntry, other: ReadingListEntry) = if (newer.compare(one, other) >= 0) one else other
}
