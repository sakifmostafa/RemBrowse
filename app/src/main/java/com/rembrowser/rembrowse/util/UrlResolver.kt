package com.rembrowser.rembrowse.util

import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.CustomSearchEngines
import com.rembrowser.rembrowse.model.SearchEngine
import com.rembrowser.rembrowse.model.SiteOrigins
import java.net.URI
import java.net.URLEncoder
import java.nio.charset.StandardCharsets

object UrlResolver {
    /** The default engine's search address, used when no engine is passed in. */
    val DEFAULT_SEARCH_ENGINE_PREFIX: String
        get() = SearchEngine.DEFAULT.queryUrl

    private val SCHEME_REGEX = Regex("^[a-zA-Z][a-zA-Z0-9+.-]*://.*")
    private val SPECIAL_SCHEME_REGEX =
        Regex("^(about|file|resource|data|blob|moz-extension|view-source):.*", RegexOption.IGNORE_CASE)
    private val LOCAL_HOST_REGEX =
        Regex("^(([a-z0-9-]+\\.)*localhost|\\d{1,3}(\\.\\d{1,3}){3})(:\\d+)?([/?#].*)?$", RegexOption.IGNORE_CASE)

    // Labels may contain any letter or digit (IDN hosts), but the last label must look like a
    // TLD (letters only, 2+ chars) so "3.14" or "v1.2" are treated as searches, not hosts.
    private val DOMAIN_LIKE_REGEX =
        Regex("^[\\p{L}\\p{N}-]+(\\.[\\p{L}\\p{N}-]+)*\\.\\p{L}{2,}(:\\d+)?([/?#].*)?$")

    private val SHARED_ADDRESS_REGEX = Regex("https?://[^\\s<>\"]+", RegexOption.IGNORE_CASE)

    /** The most of a shared text that is searched for: a whole article is no search. */
    private const val MAX_SHARED_TEXT = 16_000
    private const val MAX_SHARED_SEARCH = 300

    /**
     * Turns what was typed into an address: a URL is kept, a bare host gets a scheme, and
     * anything else becomes a search sent to [searchUrlPrefix] (see [searchAddress]).
     */
    fun resolveInput(rawInput: String, searchUrlPrefix: String = DEFAULT_SEARCH_ENGINE_PREFIX): String {
        val trimmed = rawInput.trim()
        if (trimmed.isEmpty()) return BrowserTab.NEW_TAB_URL

        if (SCHEME_REGEX.matches(trimmed) || SPECIAL_SCHEME_REGEX.matches(trimmed)) {
            return trimmed
        }

        if (trimmed.none { it.isWhitespace() }) {
            if (LOCAL_HOST_REGEX.matches(trimmed)) {
                return "http://$trimmed"
            }
            if (DOMAIN_LIKE_REGEX.matches(trimmed)) {
                return "https://$trimmed"
            }
        }

        return searchAddress(searchUrlPrefix, trimmed)
    }

    /**
     * The search for [words] with [search]: a built-in engine's address, which the words go after,
     * or one of the user's own with `%s` where they go. There a space is `%20`, which means a
     * space in a path too, where `+` would be a plus.
     */
    fun searchAddress(search: String, words: String): String {
        val encoded = URLEncoder.encode(words, StandardCharsets.UTF_8.name())
        if (CustomSearchEngines.SEARCH_WORDS !in search) return search + encoded
        // A plus that was typed is %2B by now, so each one left is a space
        return search.replace(CustomSearchEngines.SEARCH_WORDS, encoded.replace("+", "%20"))
    }

    /**
     * What to open for [text] another app shared: the first web address in it, which often comes
     * with words around it ("Look at this: https://example.com/"), else a search for the text.
     * Never another kind of address (`file:`, `about:`), which is no other app's to open here.
     * Null when there is nothing in it.
     */
    fun resolveShared(text: String, searchUrlPrefix: String = DEFAULT_SEARCH_ENGINE_PREFIX): String? {
        // Another app can send any amount of text; no address worth opening is longer than this
        val trimmed = text.trim().take(MAX_SHARED_TEXT)
        if (trimmed.isEmpty()) return null
        SHARED_ADDRESS_REGEX.find(trimmed)?.let { found ->
            val address = withoutClosingPunctuation(found.value)
            if (address.substringAfter("://").isNotEmpty()) return address
        }
        val words = trimmed.take(MAX_SHARED_SEARCH)
        return resolveInput(words, searchUrlPrefix).takeIf { isWebUrl(it) && it.substringAfter("://").isNotBlank() }
            ?: searchAddress(searchUrlPrefix, words)
    }

    /** [address] without the full stop or bracket of the sentence it stood in; its own brackets stay. */
    private fun withoutClosingPunctuation(address: String): String {
        var end = address.length
        // How many more of each bracket close than open
        var round = address.count { it == ')' } - address.count { it == '(' }
        var square = address.count { it == ']' } - address.count { it == '[' }
        while (end > 0) {
            val closesSentence = when (val last = address[end - 1]) {
                ')' -> round-- > 0
                ']' -> square-- > 0
                else -> last in ".,;:!?'\"\u2019\u201D\u2026"
            }
            if (!closesSentence) break
            end--
        }
        return address.take(end)
    }

    fun extractDisplayHost(url: String): String {
        val trimmed = url.trim()
        if (trimmed.startsWith("about:", ignoreCase = true)) {
            return trimmed
        }
        val host = uriWithHost(trimmed)?.host ?: SiteOrigins.hostIn(withSlashes(trimmed))
        return host?.removePrefix("www.") ?: trimmed
    }

    /** [address] as a URI, or null where URI finds no host: for bücher.de, my_shop.example, or with a `|` in the path. */
    private fun uriWithHost(address: String): URI? =
        runCatching { URI(address) }.getOrNull()?.takeUnless { it.host.isNullOrBlank() }

    /** A backslash is a slash to the engine, so the site of `https://a.example\@b.example/` is a.example. */
    private fun withSlashes(address: String): String = address.replace('\\', '/')

    /**
     * What an unfocused address bar shows for [url]: the full address, minus the bare trailing
     * slash browsers add to site roots. The start page shows as an empty field.
     */
    fun toDisplayUrl(url: String): String {
        val trimmed = url.trim()
        if (trimmed.isEmpty() || trimmed == BrowserTab.NEW_TAB_URL) return ""
        if (!isWebUrl(trimmed)) return trimmed
        val pathStart = trimmed.indexOf('/', trimmed.indexOf("://") + 3)
        return if (pathStart >= 0 && pathStart == trimmed.length - 1) {
            trimmed.substring(0, pathStart)
        } else {
            trimmed
        }
    }

    /**
     * What a phone's unfocused address bar shows for [url]: a web page's site, as there is room
     * for little more, and the start of an address can pass for another site
     * (`https://accounts.google.com.sign-in.example/`). The rest shows once the bar is tapped.
     * A page made by a site (`blob:`) shows that site. Null for any other address.
     */
    fun toSiteDisplay(url: String): String? =
        SiteOrigins.originOf(url.trim().removePrefix("blob:"))?.let(SiteOrigins::displayHost)

    /** Conventional icon location for a site, or null for pages that are not on the web. */
    fun faviconUrl(url: String): String? {
        if (!isWebUrl(url)) return null
        val uri = uriWithHost(url.trim()) ?: return SiteOrigins.originOf(withSlashes(url))?.let { "$it/favicon.ico" }
        val port = if (uri.port > 0) ":${uri.port}" else ""
        return "${uri.scheme.lowercase()}://${uri.host}$port/favicon.ico"
    }

    /**
     * [input] as a home page address: an `http` or `https` address with a host, a bare host
     * given `https://` (or `http://` for localhost and IP addresses) as the address bar does,
     * or null when it is blank, words to search for, or another kind of address (`rem://`,
     * `file:`, `javascript:` and the rest), none of which a Home button should open.
     */
    fun homePageAddress(input: String): String? {
        val trimmed = input.trim()
        if (trimmed.isEmpty() || trimmed.any { it.isWhitespace() }) return null
        val address = when {
            SCHEME_REGEX.matches(trimmed) -> trimmed
            LOCAL_HOST_REGEX.matches(trimmed) -> "http://$trimmed"
            DOMAIN_LIKE_REGEX.matches(trimmed) -> "https://$trimmed"
            else -> return null
        }
        if (!isWebUrl(address)) return null
        // Read by hand rather than with URI, which has no host for a non-ASCII one (bücher.de)
        val host = address.substringAfter("://")
            .substringBefore('/').substringBefore('?').substringBefore('#')
            .substringAfterLast('@')
            .substringBefore(':')
        return address.takeUnless { host.isBlank() }
    }

    /** True for ordinary web pages. The only URLs accepted from other apps' intents. */
    fun isWebUrl(url: String): Boolean {
        val trimmed = url.trim()
        return trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("http://", ignoreCase = true)
    }

    fun isHttpUrl(url: String): Boolean = url.trim().startsWith("http://", ignoreCase = true)

    /** A single upper-case character that stands in for a site icon. */
    fun monogram(url: String, title: String = ""): String {
        val host = extractDisplayHost(url)
        val source = when {
            url.isBlank() || url == BrowserTab.NEW_TAB_URL -> title
            host.startsWith("about:", ignoreCase = true) -> host.substringAfter(':')
            else -> host
        }
        val first = source.firstOrNull { it.isLetterOrDigit() }
            ?: title.firstOrNull { it.isLetterOrDigit() }
        return first?.uppercaseChar()?.toString() ?: "•"
    }

    /**
     * Extension packages are executable code, so they may only come from an encrypted origin,
     * a local file the user picked, or a resource bundled with the app.
     */
    fun isValidExtensionUri(uri: String): Boolean {
        val trimmed = uri.trim()
        if (trimmed.isEmpty()) return false
        return trimmed.startsWith("https://", ignoreCase = true) ||
            trimmed.startsWith("file://", ignoreCase = true) ||
            trimmed.startsWith("resource://", ignoreCase = true)
    }
}
