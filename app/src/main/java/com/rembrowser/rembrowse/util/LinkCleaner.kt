package com.rembrowser.rembrowse.util

/**
 * Takes the parts that only say where a click came from off a web address. It works on the text of
 * the address: whole `name=value` parts of the query that are known to track are cut out, and every
 * other character stays as it was, so a link is never rewritten into one that leads elsewhere.
 *
 * The list is RemBrowse's own and deliberately short. A name that some site uses for something real
 * is only removed on the sites where it is known to track.
 */
object LinkCleaner {
    private const val CAMPAIGN_PREFIX = "utm_"

    // Only marks of where a click came from. mkt_tok, vero_id and Olytics' oly_ ids stay, though
    // trackers too: unsubscribe and preference pages use them to know who is asking
    private val EVERYWHERE = setOf(
        "fbclid", "igshid", "gclid", "gclsrc", "dclid", "gbraid", "wbraid", "srsltid", "_ga", "_gl",
        "msclkid", "yclid", "ysclid", "twclid", "ttclid", "li_fat_id", "epik",
        "mc_eid", "mc_cid", "_hsenc", "_hsmi", "__hstc", "__hssc", "__hsfp",
        "s_cid"
    )

    /** A signed address is checked as a whole by its server, so nothing may be taken out of it. */
    private val SIGNATURES = setOf("sig", "signature", "hmac", "x-amz-signature", "x-goog-signature")

    /** [url] without its tracking parts; [url] itself when it has none or is not a web address. */
    fun clean(url: String): String {
        if (!UrlResolver.isWebUrl(url)) return url
        val fragmentAt = url.indexOf('#').let { if (it < 0) url.length else it }
        val queryAt = url.indexOf('?')
        if (queryAt < 0 || queryAt > fragmentAt) return url
        val parts = url.substring(queryAt + 1, fragmentAt).split('&')
        if (parts.any { it.substringBefore('=').lowercase() in SIGNATURES }) return url
        val address = url.substring(0, queryAt)
        val onSite = onThisSite(address)
        val kept = parts.filterNot { part ->
            val name = part.substringBefore('=')
            name.startsWith(CAMPAIGN_PREFIX) || name in EVERYWHERE || name in onSite
        }
        if (kept.size == parts.size) return url
        val query = if (kept.all { it.isEmpty() }) "" else kept.joinToString("&", prefix = "?")
        return address + query + url.substring(fragmentAt)
    }

    /** [url] cleaned, or null when cleaning would leave it as it is. */
    fun cleanedOrNull(url: String): String? = clean(url).takeIf { it != url }

    /** The names that track on the site of [address] (everything before the query) only. */
    private fun onThisSite(address: String): Set<String> {
        val rest = address.substringAfter("://")
        val host = rest.substringBefore('/').substringAfterLast('@').substringBefore(':')
            .lowercase().removeSuffix(".")
        val path = rest.substringAfter('/', "")
        fun isOn(site: String) = host == site || host.endsWith(".$site")
        return when {
            isOn("youtube.com") || isOn("youtu.be") || host == "open.spotify.com" -> setOf("si")
            // Only on a post's address: elsewhere on the site `s` and `t` can mean something
            (isOn("x.com") || isOn("twitter.com")) && "/status/" in "/$path" -> setOf("s", "t", "ref_src", "ref_url")
            isOn("instagram.com") -> setOf("igsh")
            else -> emptySet()
        }
    }
}
