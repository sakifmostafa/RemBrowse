package com.rembrowser.rembrowse.engine

import android.content.SharedPreferences
import androidx.core.content.edit
import java.security.MessageDigest
import org.mozilla.geckoview.WebRequestError

/**
 * Which addresses the engine moved from http to https in each tab and then couldn't load, while
 * only secure connections are allowed. The engine says so once: a reload, Back, Forward or a
 * restored tab asks for the https address outright and fails as any site would, which would leave
 * no way on. Kept across restarts for the sake of restored tabs, and as hashes, so that no list of
 * visited addresses is written down. A private tab's are kept in memory alone.
 */
internal class HttpsUpgrades(private val prefs: SharedPreferences) {

    /** The private tabs that have any: these never reach [prefs]. */
    private val privateTabs = HashMap<String, List<String>>()

    /** [url], an https one, was upgraded from http in [tabId] and failed. */
    fun upgraded(tabId: String, url: String, isPrivate: Boolean = false) {
        if (isPrivate) privateTabs.putIfAbsent(tabId, emptyList())
        val key = key(url)
        write(tabId, (read(tabId) - key + key).takeLast(MAX_PER_TAB))
    }

    fun wasUpgraded(tabId: String, url: String): Boolean = key(url) in read(tabId)

    /** The http address [url] was in [tabId] before the engine upgraded it and failed; [url] itself if it wasn't. */
    fun addressAskedFor(tabId: String, url: String): String =
        if (url.startsWith("https://") && wasUpgraded(tabId, url)) "http://" + url.removePrefix("https://") else url

    /** The user asked for [url] as it is written, https included: http is not to be offered for it. */
    fun askedFor(tabId: String, url: String) = write(tabId, read(tabId) - key(url))

    /** A page of [origin] came over a secure connection, so its server has one after all. */
    fun loadedSecurely(tabId: String, origin: String) {
        val server = hash(serverOf(origin)) + " "
        write(tabId, read(tabId).filterNot { it.startsWith(server) })
    }

    /** Drops what is kept of tabs that are no more, such as those not reopened at the start. */
    fun keepOnly(tabIds: Set<String>) {
        val gone = prefs.all.keys - tabIds
        if (gone.isNotEmpty()) prefs.edit { gone.forEach { remove(it) } }
    }

    fun forgetTab(tabId: String) = write(tabId, emptyList())

    private fun read(tabId: String): List<String> =
        privateTabs[tabId] ?: prefs.getString(tabId, null)?.split('\n').orEmpty()

    private fun write(tabId: String, keys: List<String>) {
        if (tabId in privateTabs) {
            if (keys.isEmpty()) privateTabs.remove(tabId) else privateTabs[tabId] = keys
            return
        }
        if (keys == read(tabId)) return
        prefs.edit { if (keys.isEmpty()) remove(tabId) else putString(tabId, keys.joinToString("\n")) }
    }

    private fun key(url: String): String {
        val address = url.substringBefore('#')
        val server = serverOf(address)
        val path = address.substringAfter("://").dropWhile { it !in "/?" }
        return hash(server) + " " + hash(server + if (path.startsWith("/")) path else "/$path")
    }

    /** `https://host`, with a port only when it isn't the usual one. */
    private fun serverOf(url: String): String {
        val scheme = url.substringBefore("://").lowercase()
        val server = url.substringAfter("://").takeWhile { it !in "/?#" }.lowercase()
        return "$scheme://${server.removeSuffix(":443")}"
    }

    private fun hash(text: String): String =
        MessageDigest.getInstance("SHA-256").digest(text.toByteArray()).copyOf(16).toHexString()

    companion object {
        private const val MAX_PER_TAB = 8

        /**
         * Whether [code] can be what a site without https looks like when its address is asked
         * for outright. Not for a name that isn't found or no network: http would fail too.
         */
        fun couldBeForWantOfHttps(code: Int): Boolean = code in setOf(
            WebRequestError.ERROR_UNKNOWN,
            WebRequestError.ERROR_NET_TIMEOUT,
            WebRequestError.ERROR_CONNECTION_REFUSED,
            WebRequestError.ERROR_NET_RESET,
            WebRequestError.ERROR_NET_INTERRUPT,
            WebRequestError.ERROR_SECURITY_SSL,
            WebRequestError.ERROR_SECURITY_BAD_CERT
        )
    }
}
