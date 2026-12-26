package com.rembrowser.rembrowse.sync

import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.util.UrlResolver
import org.json.JSONArray
import org.json.JSONException
import org.json.JSONObject

/** A web page open on, or sent from, another device. */
data class SyncedPage(val url: String, val title: String)

/** A page one device sent to another ([to], a device's id). */
data class SentPage(val id: String, val to: String, val page: SyncedPage, val at: Long)

/** What a device says of itself: its name, the pages open on it if it shares them, and what it sent. */
data class DeviceDocument(
    val name: String,
    val isPhone: Boolean,
    val at: Long,
    val tabs: List<SyncedPage> = emptyList(),
    val sent: List<SentPage> = emptyList(),
    /** The ids of pages sent to it that it has opened, so their senders can forget them. */
    val opened: List<String> = emptyList()
) {
    fun toJson(): JSONObject = JSONObject()
        .put("v", VERSION).put("name", name).put("phone", isPhone).put("at", at)
        .put("tabs", JSONArray(tabs.map(::pageJson)))
        .put("sent", JSONArray(sent.map(::sentJson)))
        .put("opened", JSONArray(opened))

    companion object {
        /** A document of a later version is left alone: this one can't know what it says. */
        const val VERSION = 1
        const val MAX_NAME = 40
        const val MAX_TABS = 200

        fun fromJson(json: JSONObject): DeviceDocument = DeviceDocument(
            name = json.optString("name").trim().take(MAX_NAME).ifEmpty { "Another device" },
            isPhone = json.optBoolean("phone"),
            at = json.optLong("at"),
            tabs = json.objects("tabs").mapNotNull(::pageOf).take(MAX_TABS),
            sent = json.objects("sent").mapNotNull(::sentOf),
            opened = json.strings("opened")
        )
    }
}

private const val MAX_URL = 16_000
private const val MAX_PAGE_TITLE = 300

/**
 * [url] as a page other devices can open, or null when it is only this device's: a file, a
 * terminal, a setting, or an address with a password in it.
 */
internal fun syncedPage(url: String, title: String): SyncedPage? {
    if (url.length > MAX_URL || !UrlResolver.isWebUrl(url)) return null
    if ('@' in url.substringAfter("://").takeWhile { it !in "/?#\\" }) return null
    return SyncedPage(url, title.take(MAX_PAGE_TITLE))
}

/** What the user's other devices see of these tabs: never a private one. */
internal fun List<BrowserTab>.asSyncedPages(): List<SyncedPage> =
    mapNotNull { if (it.isPrivate) null else syncedPage(it.url, it.title) }.takeLast(DeviceDocument.MAX_TABS)

private fun pageJson(page: SyncedPage) = JSONObject().put("url", page.url).put("title", page.title)
private fun pageOf(json: JSONObject) = syncedPage(json.optString("url"), json.optString("title"))

internal fun sentJson(sent: SentPage): JSONObject =
    pageJson(sent.page).put("id", sent.id).put("to", sent.to).put("at", sent.at)

internal fun sentOf(json: JSONObject): SentPage? {
    val page = pageOf(json) ?: return null
    return SentPage(json.optString("id"), json.optString("to"), page, json.optLong("at")).takeIf { it.id.isNotEmpty() }
}

/**
 * A device's documents on the server, by name: `<device id>-device`, `<device id>-bookmarks`, and
 * one for each [SyncedKind] that is on.
 */
internal object SyncDocs {
    const val DEVICE = "device"
    const val BOOKMARKS = "bookmarks"
    const val READING_LIST = "readinglist"
    const val HISTORY = "history"
    const val PASSWORDS = "passwords"
    fun name(deviceId: String, kind: String) = "$deviceId-$kind"
    fun deviceOf(docId: String) = docId.substringBefore('-')
    fun kindOf(docId: String) = docId.substringAfter('-')
}

/** What is needed to be one of the devices: the server's key and the devices' own secret. */
internal class SyncKeys(val serverKey: String, val secret: ByteArray) {
    fun encode(): String = JSONObject().put("key", serverKey).put("secret", secret.toHexString()).toString()

    companion object {
        fun decode(text: String): SyncKeys? = try {
            val json = JSONObject(text)
            SyncKeys(json.getString("key"), json.getString("secret").hexToByteArray()).takeIf { it.secret.size == 32 }
        } catch (_: JSONException) {
            null
        } catch (_: IllegalArgumentException) {
            null
        }
    }
}
