package com.rembrowser.rembrowse.data

import android.content.Context
import androidx.core.content.edit
import com.rembrowser.rembrowse.model.ClosedTab
import com.rembrowser.rembrowse.model.TabGroup
import com.rembrowser.rembrowse.model.TabGroupColors
import com.rembrowser.rembrowse.model.TabGroups
import com.rembrowser.rembrowse.model.Workspace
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
 * touches the open tabs. Each change is written at once, on a background thread and in turn with
 * the open tabs ([WriteQueue.forTabs]): of a tab, or a whole group, closed just before the app dies
 * this is all there is.
 */
class SharedPrefsClosedTabStore(
    context: Context,
    writer: WriteQueue = WriteQueue.forTabs
) : ClosedTabStore {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val latest = LatestWriter<List<ClosedTab>>(writer) { tabs ->
        prefs.edit(commit = true) { putString(KEY_TABS, toJson(tabs)) }
    }

    override fun load(): List<ClosedTab> {
        flush()
        val raw = prefs.getString(KEY_TABS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            (0 until array.length()).mapNotNull { index -> parse(array.optJSONObject(index)) }
        } catch (e: Exception) {
            logUnreadable(TAG, "a list of closed tabs", e)
            emptyList()
        }
    }

    override fun save(tabs: List<ClosedTab>) = latest.submit(tabs)

    override fun flush() = latest.flush()

    private fun toJson(tabs: List<ClosedTab>): String = JSONArray(
        tabs.map { tab ->
            val json = JSONObject()
                .put("id", tab.id)
                .put("url", tab.url)
                .put("title", tab.title)
                .put("index", tab.index)
                .put("desktop", tab.desktopMode)
            // Keys of their own, which an older version doesn't look for
            tab.group?.let { group ->
                json.put("group", group.id)
                    .put("groupName", group.name)
                    .put("groupColor", group.colorKey)
                    .put("groupIndex", tab.groupIndex)
            }
            // Not while there is only the first workspace, as it was made
            if (tab.workspaceId != Workspace.FIRST_ID) json.put("workspace", tab.workspaceId)
            if (tab.workspaceName != Workspace.FIRST.name) json.put("workspaceName", tab.workspaceName)
            if (tab.opensLinksBeside) json.put("linksBeside", true)
            json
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
            group = parseGroup(json),
            groupIndex = json.optInt("groupIndex").coerceAtLeast(0),
            workspaceId = json.optString("workspace").ifBlank { Workspace.FIRST_ID },
            workspaceName = json.optString("workspaceName").ifBlank { Workspace.FIRST.name },
            opensLinksBeside = json.optBoolean("linksBeside", false)
        )
    }

    /** The group a closed tab was in, or null. Its id is enough to go back into it; without the rest it is nameless and grey. */
    private fun parseGroup(json: JSONObject): TabGroup? {
        val id = json.optString("group").takeIf { it.isNotBlank() } ?: return null
        return TabGroup(
            id = id,
            name = TabGroups.groupName(json.optString("groupName")),
            colorKey = json.optString("groupColor").ifBlank { TabGroupColors.DEFAULT }
        )
    }

    private companion object {
        const val TAG = "ClosedTabStore"
        const val PREFS_NAME = "rembrowse_closed_tabs_v1"
        const val KEY_TABS = "tabs"
    }
}
