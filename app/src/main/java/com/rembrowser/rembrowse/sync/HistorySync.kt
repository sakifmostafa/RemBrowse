package com.rembrowser.rembrowse.sync

import com.rembrowser.rembrowse.data.historyEntries
import com.rembrowser.rembrowse.data.historyMarks
import com.rembrowser.rembrowse.data.toJson
import com.rembrowser.rembrowse.model.HistoryEntry
import com.rembrowser.rembrowse.model.HistoryMarks
import com.rembrowser.rembrowse.viewmodel.MAX_HISTORY_ENTRIES
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.merge
import kotlinx.coroutines.withContext
import org.json.JSONArray

/** What syncing the history needs of the browser. */
interface SyncedHistory {
    val history: StateFlow<List<HistoryEntry>>
    val historyRemovals: HistoryRemovals

    /**
     * Makes [entries] the history. Whatever else is kept of a page goes if [isGone] says so of its
     * address, and with [isCleared] all that goes when the user clears the history here.
     */
    fun applySyncedHistory(entries: List<HistoryEntry>, isCleared: Boolean, isGone: (url: String) -> Boolean)
}

/**
 * The browsing history as one of the [SyncedKind]s: of each address the last visit counts, and the
 * newest pages of all devices are kept. What was removed or cleared on one of them goes from all,
 * from one that joins later, too: the user wanted it out of the history, not off that device.
 */
class HistorySync(
    private val browser: SyncedHistory,
    private val clock: () -> Long = System::currentTimeMillis,
    private val worker: CoroutineDispatcher = Dispatchers.IO
) : SyncedKind {
    private data class Content(val entries: List<HistoryEntry>, val marks: HistoryMarks)

    private val removals = browser.historyRemovals
    private var marker: Marker? = null
    private val here get() = Content(browser.history.value, removals.marks.value)

    override val name = SyncDocs.HISTORY
    override val changes = merge(browser.history, removals.marks)
    override val revision: Any? get() = here

    /**
     * Every page opened changes it, and each time the whole list goes: some 50 KB for a thousand
     * pages, a third more for every device that gets it, and the server sends it back to this one, too.
     */
    override val gapMillis = 20 * 60_000L
    override val meteredGapMillis = 60 * 60_000L

    /** What was taken out according to each of the documents when they were last read, and according to this device's own. */
    private var said = emptyList<HistoryMarks>()
    private var saidHere: HistoryMarks? = null

    /** What is taken out here is to be gone from the other devices soon. Of what one of them took out they know. */
    override fun isUrgent(sent: Any?) = isNewTo(said + listOfNotNull((sent as? Content)?.marks))

    override fun keepsWhatIsGone(sent: Any?) = isNewTo(listOfNotNull(saidHere, (sent as? Content)?.marks))

    /** Whether something was taken out of which none of these knows. Where there are none, nobody has it. */
    private fun isNewTo(said: List<HistoryMarks>): Boolean {
        val marks = removals.marks.value
        return said.isNotEmpty() && (said.none { it.clearedAt >= marks.clearedAt } ||
            marks.removed.any { (mark, at) -> said.none { (it.removed[mark] ?: 0) >= at } })
    }

    override fun syncedWith(marker: Marker?) {
        this.marker = marker
        removals.syncedWith(marker, clock())
    }

    override suspend fun bringTogether(documents: List<KindDocument>, round: SyncRound) {
        val marker = marker ?: return
        bringTogether(worker, { here }, { apply(it, marker) }) { here ->
            saidHere = null
            val others = documents.countingIn(round, here.marks.syncRound).mapNotNull { document ->
                document.json()?.let { Content((it.optJSONArray("entries") ?: JSONArray()).historyEntries(), it.historyMarks()) }
                    ?.also { if (document.isOwn) saidHere = it.marks }
            }
            said = others.map { it.marks }
            together(here, others, marker).let { it.copy(marks = it.marks.copy(syncRound = round.id)) }
        }
    }

    private fun together(here: Content, others: List<Content>, marker: Marker): Content {
        val all = others + here
        val clearedAt = all.maxOf { it.marks.clearedAt }
        val removed = HashMap<String, Long>()
        for (device in all) device.marks.removed.forEach { (mark, at) -> if (at > clearedAt) removed.merge(mark, at, ::maxOf) }

        val last = HashMap<String, HistoryEntry>()
        for (device in all) for (entry in device.entries) last.merge(entry.url, entry) { a, b -> maxOf(a, b, laterVisit) }

        /** The mark of its page, if that was removed since the visit. */
        fun HistoryEntry.goneBy(): String? =
            if (removed.isEmpty()) null else marker.markOf(url).takeIf { visitedAtMillis <= (removed[it] ?: 0) }

        val entries = last.values.filter { it.visitedAtMillis > clearedAt && it.goneBy() == null }
            .sortedWith(newestFirst).take(MAX_HISTORY_ENTRIES)

        // A device not used for longer than that still has the page, and would bring it back
        val old = clock() - KEEP_REMOVALS_MILLIS
        if (removed.values.any { it < old }) {
            val needed = others.flatMap { it.entries }.mapNotNullTo(HashSet()) { it.goneBy() }
            removed.entries.removeAll { (mark, at) -> at < old && mark !in needed }
        }
        return Content(entries, HistoryMarks(clearedAt, removed))
    }

    private fun apply(new: Content, marker: Marker) {
        val before = removals.marks.value
        // Saved first: were RemBrowse ended in between, the pages are gone the next time
        removals.set(new.marks)
        val isCleared = new.marks.clearedAt > before.clearedAt
        val left = new.entries.mapTo(HashSet()) { it.url }
        browser.applySyncedHistory(new.entries, isCleared) { url ->
            url !in left && (isCleared || marker.markOf(url).let { (new.marks.removed[it] ?: 0) > (before.removed[it] ?: 0) })
        }
    }

    override suspend fun document(round: SyncRound): ByteArray? {
        val here = here
        if (here.marks.syncRound != round.id) return null
        return withContext(worker) {
            val entries = here.entries.sortedWith(newestFirst).mapNotNull { entry ->
                if (entry.url.length > MAX_ADDRESS) null else syncedPage(entry.url, entry.title)?.let { entry.copy(title = it.title) }
            }
            here.marks.copy(syncRound = null).toJson().put("entries", entries.toJson()).toDocument()
        }
    }

    override suspend fun hasAllItSent() = removals.marks.value.syncRound != null

    private companion object {
        /** One visit can have two titles: it was sent before the page's title had arrived, or changed. */
        val laterVisit = compareBy<HistoryEntry>({ it.visitedAtMillis }, { it.titleChanges }, { it.title })
        val newestFirst = compareByDescending<HistoryEntry> { it.visitedAtMillis }.thenBy { it.url }

        /** A longer one, of a sign-in mostly, stays on its device: a thousand of those are more than the server takes. */
        const val MAX_ADDRESS = 2_000
    }
}
