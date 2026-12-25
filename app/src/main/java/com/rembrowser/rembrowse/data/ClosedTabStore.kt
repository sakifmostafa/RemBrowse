package com.rembrowser.rembrowse.data

import android.content.Context
import android.util.Log
import androidx.core.content.edit
import com.rembrowser.rembrowse.model.ClosedTab
import java.util.concurrent.Executor
import org.json.JSONArray
import org.json.JSONObject

/** Remembers the tabs closed last between launches. */
interface ClosedTabStore {
    fun load(): List<ClosedTab>
    fun save(tabs: List<ClosedTab>)

    /** Writes now anything [save] has not written yet. */
    fun flush() = Unit
}

/** Keeps nothing. Used where closed tabs do not need to outlive the process (tests, previews). */
object NoClosedTabs : ClosedTabStore {
    override fun load(): List<ClosedTab> = emptyList()
    override fun save(tabs: List<ClosedTab>) = Unit
}

/**
 * Stores the closed tabs as JSON in a preferences file of their own, so clearing them never
 * touches the open tabs. Closing several at once is written once, on a background thread.
 */
class SharedPrefsClosedTabStore(
    context: Context,
    writer: Executor = LatestWriter.delayedExecutor()
) : ClosedTabStore {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val latest = LatestWriter<List<ClosedTab>>(writer) { tabs ->
        prefs.edit { putString(KEY_TABS, toJson(tabs)) }
    }

    override fun load(): List<ClosedTab> {
        flush()
        val raw = prefs.getString(KEY_TABS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index -> parse(array.optJSONObject(index)) }
        } catch (e: Exception) {
            Log.w(TAG, "Ignoring unreadable closed tabs", e)
            emptyList()
        }
    }

    override fun save(tabs: List<ClosedTab>) = latest.submit(tabs)

    override fun flush() = latest.flush()

    private fun toJson(tabs: List<ClosedTab>): String = JSONArray(
        tabs.map { tab ->
            JSONObject()
                .put("id", tab.id)
                .put("url", tab.url)
                .put("title", tab.title)
                .put("index", tab.index)
                .put("desktop", tab.desktopMode)
                // Left out when it is null; an older version doesn't look for it
                .putOpt("group", tab.groupId)
        }
    ).toString()

    private fun parse(json: JSONObject?): ClosedTab? {
        val id = json?.optString("id").orEmpty()
        val url = json?.optString("url").orEmpty()
        if (json == null || id.isEmpty() || url.isEmpty()) return null
        return ClosedTab(
            id = id,
            url = url,
            title = json.optString("title"),
            index = json.optInt("index").coerceAtLeast(0),
            desktopMode = json.optBoolean("desktop", true),
            groupId = json.optString("group").takeIf { it.isNotBlank() }
        )
    }

    private companion object {
        const val TAG = "ClosedTabStore"
        const val PREFS_NAME = "rembrowse_closed_tabs_v1"
        const val KEY_TABS = "tabs"
    }
}
