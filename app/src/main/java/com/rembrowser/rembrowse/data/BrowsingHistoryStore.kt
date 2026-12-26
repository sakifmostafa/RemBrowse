package com.rembrowser.rembrowse.data

import android.content.Context
import com.rembrowser.rembrowse.model.HistoryEntry
import com.rembrowser.rembrowse.model.HistoryMarks
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executor

/** Remembers the browsing history between launches. */
interface BrowsingHistoryStore {
    fun load(): List<HistoryEntry>
    fun save(entries: List<HistoryEntry>)

    /** Writes now anything [save] has not written yet. */
    fun flush() = Unit

    /** What was taken out of the history while it was synced. */
    fun loadMarks(): HistoryMarks = HistoryMarks()

    /** Never reaches the device after a list [save]d later: a page would be gone, and nothing say that it was removed. */
    fun saveMarks(marks: HistoryMarks) = Unit
}

/** Keeps nothing. Used where history does not need to outlive the process (tests, previews). */
object NoBrowsingHistory : BrowsingHistoryStore {
    override fun load(): List<HistoryEntry> = emptyList()
    override fun save(entries: List<HistoryEntry>) = Unit
}

/**
 * Stores the history as JSON in its own preferences file. Every page visit changes it, so
 * writes happen on a background thread a moment later, and a burst of changes (a visit, then
 * its title) is written once, with the newest list.
 */
class SharedPrefsBrowsingHistoryStore(
    context: Context,
    writer: Executor = LatestWriter.delayedExecutor()
) : BrowsingHistoryStore {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val latest = LatestWriter<List<HistoryEntry>>(writer) { entries ->
        prefs.edit().putString(KEY_ENTRIES, entries.toJson().toString()).apply()
    }

    override fun load(): List<HistoryEntry> {
        flush()
        val raw = prefs.getString(KEY_ENTRIES, null) ?: return emptyList()
        return try {
            JSONArray(raw).historyEntries()
        } catch (e: Exception) {
            logUnreadable(TAG, "a browsing history", e)
            emptyList()
        }
    }

    override fun save(entries: List<HistoryEntry>) = latest.submit(entries)

    override fun flush() = latest.flush()

    override fun loadMarks(): HistoryMarks {
        val raw = prefs.getString(KEY_MARKS, null) ?: return HistoryMarks()
        return try {
            JSONObject(raw).historyMarks()
        } catch (e: Exception) {
            logUnreadable(TAG, "what was removed from the history", e)
            HistoryMarks()
        }
    }

    // In the file with the list, whose newer state is always written with all that came before it
    override fun saveMarks(marks: HistoryMarks) = prefs.edit().putString(KEY_MARKS, marks.toJson().toString()).apply()

    private companion object {
        const val TAG = "BrowsingHistory"
        const val PREFS_NAME = "rembrowse_history"
        const val KEY_ENTRIES = "entries"
        const val KEY_MARKS = "marks"
    }
}

// Written the same way for the other devices (HistorySync)

internal fun List<HistoryEntry>.toJson(): JSONArray {
    val array = JSONArray()
    forEach { entry ->
        array.put(
            JSONObject().apply {
                put("url", entry.url)
                put("title", entry.title)
                put("visitedAt", entry.visitedAtMillis)
                if (entry.titleChanges > 0) put("titleChanges", entry.titleChanges)
            }
        )
    }
    return array
}

internal fun JSONArray.historyEntries(): List<HistoryEntry> = (0 until length()).mapNotNull { index -> parse(optJSONObject(index)) }

private fun parse(obj: JSONObject?): HistoryEntry? {
    obj ?: return null
    val url = obj.optString("url").takeIf { it.isNotBlank() } ?: return null
    return HistoryEntry(
        url = url,
        title = obj.optString("title"),
        visitedAtMillis = obj.optLong("visitedAt", 0L),
        titleChanges = obj.optInt("titleChanges")
    )
}

internal fun HistoryMarks.toJson(): JSONObject = JSONObject()
    .put("clearedAt", clearedAt)
    .put("removed", JSONObject().apply { removed.toSortedMap().forEach { (mark, at) -> put(mark, at) } })
    .putOpt("syncRound", syncRound)

internal fun JSONObject.historyMarks(): HistoryMarks {
    val removed = optJSONObject("removed") ?: JSONObject()
    return HistoryMarks(
        clearedAt = optLong("clearedAt"),
        removed = removed.keys().asSequence().associateWith(removed::optLong),
        syncRound = optString("syncRound").ifEmpty { null }
    )
}
