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
            putString(KEY_ENTRIES, toJson(content.entries))
            putString(KEY_REMOVALS, removalsToJson(content.removals))
        }
    }

    override fun load(): ReadingListContent {
        latest.flush()
        return ReadingListContent(
            entries = read(KEY_ENTRIES, ::parse).distinctBy { it.id },
            removals = read(KEY_REMOVALS, ::parseRemoval).distinctBy { it.id }
        )
    }

    private fun <T : Any> read(key: String, parse: (JSONObject?) -> T?): List<T> {
        val raw = prefs.getString(key, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index -> parse(array.optJSONObject(index)) }
        } catch (e: Exception) {
            Log.w(TAG, "Ignoring an unreadable reading list", e)
            emptyList()
        }
    }

    override fun save(content: ReadingListContent) = latest.submit(content)

    private fun toJson(entries: List<ReadingListEntry>): String {
        val array = JSONArray()
        entries.forEach { entry ->
            array.put(
                JSONObject()
                    .put("id", entry.id)
                    .put("url", entry.url)
                    .put("title", entry.title)
                    .put("addedAt", entry.addedAtMillis)
                    .put("changedAt", entry.changedAtMillis)
                    .put("read", entry.read)
            )
        }
        return array.toString()
    }

    private fun removalsToJson(removals: List<ReadingListRemoval>): String {
        val array = JSONArray()
        removals.forEach { array.put(JSONObject().put("id", it.id).put("at", it.removedAtMillis)) }
        return array.toString()
    }

    private fun parseRemoval(obj: JSONObject?): ReadingListRemoval? {
        val id = obj?.optString("id")?.takeIf { it.isNotBlank() } ?: return null
        return ReadingListRemoval(id, obj.optLong("at", 0L))
    }

    /** An entry without an id or an address is no use and is left out. */
    private fun parse(obj: JSONObject?): ReadingListEntry? {
        val id = obj?.optString("id")?.takeIf { it.isNotBlank() } ?: return null
        val url = obj.optString("url").takeIf { it.isNotBlank() } ?: return null
        val addedAt = obj.optLong("addedAt", 0L)
        return ReadingListEntry(
            id = id,
            url = url,
            title = obj.optString("title"),
            addedAtMillis = addedAt,
            changedAtMillis = obj.optLong("changedAt", addedAt),
            read = obj.optBoolean("read", false)
        )
    }

    private companion object {
        const val TAG = "ReadingList"
        const val PREFS_NAME = "rembrowse_reading_list"
        const val KEY_ENTRIES = "entries"
        const val KEY_REMOVALS = "removals"
    }
}
