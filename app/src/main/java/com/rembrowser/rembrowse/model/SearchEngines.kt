package com.rembrowser.rembrowse.model

import com.rembrowser.rembrowse.util.PrivateAddress
import java.net.URL

/**
 * A search engine the user added: a [name], and an address with [SEARCH_WORDS] where the words
 * searched for go. The built-in ones are [SearchEngine].
 */
data class CustomSearchEngine(val id: String, val name: String, val template: String)

/** What a search engine of the user's own must be. The messages are shown under its fields. */
object CustomSearchEngines {
    const val SEARCH_WORDS = "%s"
    const val MAX_ENGINES = 50
    const val MAX_NAME = 40
    private const val MAX_ADDRESS = 2_000

    /** Stands in for the words while the address is taken apart. */
    private const val PROBE = "rembrowseprobe"

    /** [input] trimmed, with `https://` added when no scheme was typed. */
    fun address(input: String): String {
        val trimmed = input.trim()
        return if (trimmed.isEmpty() || "://" in trimmed) trimmed else "https://$trimmed"
    }

    fun nameProblem(name: String): String? = if (name.isBlank()) "Give it a name." else null

    /** Why [input] can't be used as an engine's address, or null when it can. */
    fun addressProblem(input: String): String? {
        val address = address(input)
        if (address.isEmpty()) return "Enter the address of a search, with $SEARCH_WORDS for the words."
        if (address.length > MAX_ADDRESS) return "That address is too long."
        if (address.any { it.isWhitespace() || it.isISOControl() || it == '\\' }) return NOT_AN_ADDRESS
        if (SEARCH_WORDS !in address) return "Put $SEARCH_WORDS where the search words go."
        val url = runCatching { URL(address.replace(SEARCH_WORDS, PROBE)) }.getOrNull() ?: return NOT_AN_ADDRESS
        val scheme = url.protocol.lowercase()
        if (scheme != "https" && scheme != "http") return NOT_AN_ADDRESS
        // A name and password in the address would only disguise where it goes
        if (url.host.isNullOrBlank() || url.userInfo != null) return NOT_AN_ADDRESS
        if (PROBE in url.authority.lowercase()) return "$SEARCH_WORDS can't be part of the site's name."
        if (scheme == "http" && !PrivateAddress.isPrivate(url.host)) {
            return "Use https://. http:// only works for addresses on your own network."
        }
        return null
    }

    private const val NOT_AN_ADDRESS = "That isn't a web address."
}
