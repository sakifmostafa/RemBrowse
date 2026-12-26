package com.rembrowser.rembrowse.data

import android.content.Context
import androidx.core.content.edit
import com.rembrowser.rembrowse.model.HomeScreenPage
import com.rembrowser.rembrowse.model.WebPanel
import org.json.JSONArray
import org.json.JSONObject

/** Remembers the web panels between launches. */
interface WebPanelStore {
    fun load(): List<WebPanel>
    fun save(panels: List<WebPanel>)

    /** Writes now anything [save] has not written yet. */
    fun flush() = Unit
}

/** Keeps nothing. Used where panels do not need to outlive the process (tests, previews). */
object NoWebPanels : WebPanelStore {
    override fun load(): List<WebPanel> = emptyList()
    override fun save(panels: List<WebPanel>) = Unit
}

/**
 * Stores the panels as JSON in a preferences file of their own. A version without panels writes the
 * open tabs anew without anything it doesn't know, and would have dropped them there; this file it
 * leaves alone. For the same reason what this version can't read of a newer one's panels is written
 * back as it was.
 */
class SharedPrefsWebPanelStore(
    context: Context,
    writer: WriteQueue = WriteQueue.forTabs
) : WebPanelStore {

    private val prefs = context.applicationContext.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE)
    private val latest = LatestWriter<String>(writer) { json -> prefs.edit(commit = true) { putString(KEY_PANELS, json) } }

    /** Each panel as it was read, by its id, and those that say nothing to this version. */
    private var read = emptyMap<String, JSONObject>()
    private var unknown = emptyList<JSONObject>()

    override fun load(): List<WebPanel> {
        flush()
        val raw = prefs.getString(KEY_PANELS, null) ?: return emptyList()
        return try {
            val array = JSONArray(raw)
            val saved = (0 until array.length()).mapNotNull(array::optJSONObject).map { it to parse(it) }
            read = saved.mapNotNull { (json, panel) -> panel?.let { it.id to json } }.toMap()
            unknown = saved.filter { (_, panel) -> panel == null }.map { (json, _) -> json }
            saved.mapNotNull { (_, panel) -> panel }.distinctBy { it.id }
        } catch (e: Exception) {
            logUnreadable(TAG, "a list of web panels", e)
            emptyList()
        }
    }

    // Made into text at once: what was read is not for two threads
    override fun save(panels: List<WebPanel>) = latest.submit(JSONArray(panels.map(::toJson) + unknown).toString())

    override fun flush() = latest.flush()

    private fun toJson(panel: WebPanel): JSONObject = (read[panel.id] ?: JSONObject())
        .put("id", panel.id)
        .put("url", panel.address)
        .put("name", panel.name)
        .put("width", panel.width)
        .put("desktop", panel.desktopMode)

    private fun parse(json: JSONObject): WebPanel? {
        val id = json.optString("id").takeIf { it.isNotBlank() } ?: return null
        val address = HomeScreenPage.addressIn(json.optString("url")) ?: return null
        return WebPanel(
            id = id,
            address = address,
            name = HomeScreenPage.nameFrom(json.optString("name")) ?: address,
            width = json.optInt("width", WebPanel.DEFAULT_WIDTH).coerceIn(WebPanel.MIN_WIDTH, WebPanel.MAX_WIDTH),
            desktopMode = json.optBoolean("desktop", false)
        )
    }

    private companion object {
        const val TAG = "WebPanelStore"
        const val PREFS_NAME = "rembrowse_web_panels_v1"
        const val KEY_PANELS = "panels"
    }
}
