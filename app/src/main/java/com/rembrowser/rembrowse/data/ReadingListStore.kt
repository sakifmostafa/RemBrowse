package com.rembrowser.rembrowse.data

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import com.rembrowser.rembrowse.model.ReadingListContent
import com.rembrowser.rembrowse.model.ReadingListEntry
import com.rembrowser.rembrowse.model.ReadingListRemoval
import org.json.JSONArray
import org.json.JSONObject
import java.util.concurrent.Executor

/** Remembers the reading list between launches. */
interface ReadingListStore {
    fun load(): ReadingListContent
    fun save(content: ReadingListContent)
}

/**
 * Stores the reading list as JSON in its own preferences file, apart from the tabs and bookmarks:
 * an older version of the app leaves it alone. Each change is written at once, in the background.
 */
class SharedPrefsReadingListStore(
    context: Context,
    writer: Executor = LatestWriter.backgroundExecutor()
) : ReadingListStore {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val latest = LatestWriter<ReadingListContent>(writer) { content ->
        prefs.edit {
            putString(KEY_ENTRIES, content.entries.toJson().toString())
            putString(KEY_REMOVALS, content.removals.removalsToJson().toString())
            putString(KEY_ROUND, content.syncRound)
        }
    }

    override fun load(): ReadingListContent {
        latest.flush()
        return ReadingListContent(
            entries = read(KEY_ENTRIES) { it.readingListEntries() },
            removals = read(KEY_REMOVALS) { it.readingListRemovals() },
            syncRound = prefs.getString(KEY_ROUND, null)
        )
    }

    private fun <T> read(key: String, parse: (JSONArray) -> List<T>): List<T> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return try {
            parse(JSONArray(raw))
        } catch (e: Exception) {
            Log.w(TAG, "Ignoring an unreadable reading list", e)
            emptyList()
        }
    }

    override fun save(content: ReadingListContent) = latest.submit(content)

    private companion object {
        const val TAG = "ReadingList"
        const val PREFS_NAME = "rembrowse_reading_list"
        const val KEY_ENTRIES = "entries"
        const val KEY_REMOVALS = "removals"
        const val KEY_ROUND = "syncRound"
    }
}

// Written the same way for the other devices (ReadingListSync)

internal fun List<ReadingListEntry>.toJson(): JSONArray {
    val array = JSONArray()
    forEach { entry ->
        array.put(
            JSONObject()
                .put("id", entry.id)
                .put("url", entry.url)
                .put("title", entry.title)
                .put("addedAt", entry.addedAtMillis)
                .put("changedAt", entry.changedAtMillis)
                .put("read", entry.read)
                .putOpt("keptAt", entry.keptAtMillis.takeIf { it > 0 })
        )
    }
    return array
}

internal fun List<ReadingListRemoval>.removalsToJson(): JSONArray {
    val array = JSONArray()
    forEach { array.put(JSONObject().put("id", it.id).put("at", it.removedAtMillis)) }
    return array
}

internal fun JSONArray.readingListEntries(): List<ReadingListEntry> =
    (0 until length()).mapNotNull { parseEntry(optJSONObject(it)) }.distinctBy { it.id }

internal fun JSONArray.readingListRemovals(): List<ReadingListRemoval> =
    (0 until length()).mapNotNull { parseRemoval(optJSONObject(it)) }.distinctBy { it.id }

private fun parseRemoval(obj: JSONObject?): ReadingListRemoval? {
    val id = obj?.optString("id")?.takeIf { it.isNotBlank() } ?: return null
    return ReadingListRemoval(id, obj.optLong("at", 0L))
}

/** An entry without an id or an address is no use and is left out. */
private fun parseEntry(obj: JSONObject?): ReadingListEntry? {
    val id = obj?.optString("id")?.takeIf { it.isNotBlank() } ?: return null
    val url = obj.optString("url").takeIf { it.isNotBlank() } ?: return null
    val addedAt = obj.optLong("addedAt", 0L)
    return ReadingListEntry(
        id = id,
        url = url,
        title = obj.optString("title"),
        addedAtMillis = addedAt,
        changedAtMillis = obj.optLong("changedAt", addedAt),
        read = obj.optBoolean("read", false),
        keptAtMillis = obj.optLong("keptAt", 0L)
    )
}
