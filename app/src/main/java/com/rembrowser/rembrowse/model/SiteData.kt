package com.rembrowser.rembrowse.model

import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * The site "Clear cookies and site data" clears for a page: the page's registrable domain (one
 * label below the public suffix), so `www.x.com` and `api.x.com` both give `x.com`, while
 * `foo.github.io` stays `foo.github.io`, since `github.io` is a public suffix whose sites belong to
 * different people. A cookie set for `.x.com`, such as Cloudflare's `cf_clearance`, belongs to
 * every page of the site, so clearing only the page's own host could leave it behind.
 *
 * [baseDomain] is what the engine is given, in ASCII; [displayName] is how the address bar shows
 * the same domain, for the menu item and the notice. The menu hands the very site it named to
 * the view model, so what is cleared is always what the item said.
 */
data class ClearableSite(val baseDomain: String, val displayName: String) {
    companion object {
        private val ipv4 = Regex("^\\d{1,3}(\\.\\d{1,3}){3}$")

        /**
         * The site of [url], or null when there is none that can be cleared on its own:
         * - anything that is not a web address;
         * - a host that is itself a public suffix, such as `vercel.app` or `pages.dev` opened
         *   directly: Gecko clears a site with everything under it, which there would be every
         *   site anyone has on that suffix;
         * - a single-label host other than `localhost`, which the list of public suffixes can't
         *   tell from a top-level domain such as `ai` (a page can be served there), for the same
         *   reason;
         * - a host whose suffix can't be looked up (the list unread), rather than guess.
         *
         * An IP address is its own site; an IPv6 one keeps its brackets, the form Gecko's
         * ClearDataService compares sites in (its `maybeFixupIpv6`).
         */
        fun of(url: String?): ClearableSite? {
            val origin = SiteOrigins.originOf(url) ?: return null
            val authority = origin.substringAfter("://")
            val host = if (authority.startsWith("[")) {
                authority.substringBefore("]") + "]"
            } else {
                authority.substringBefore(':')
            }
            if (host.isEmpty()) return null
            val baseDomain = when {
                host.startsWith("[") || ipv4.matches(host) || host == "localhost" -> host
                '.' !in host -> return null
                // Since OkHttp 5 its list of public suffixes is an Android asset (see
                // SiteOrigins.siteOf); null from the lookup means the host is a public suffix
                else -> runCatching { "https://$host/".toHttpUrlOrNull()?.topPrivateDomain() }.getOrNull() ?: return null
            }
            return ClearableSite(baseDomain = baseDomain, displayName = SiteOrigins.displayHost("https://$baseDomain"))
        }
    }
}

/**
 * The short note shown once cookies and site data were cleared, or the engine refused to start
 * (see BrowserEngine.clearSiteData): for the site named [siteName], or for every site when it is
 * null. [serial] tells two alike notes apart, so a
 * second clear shows its note for the full time again.
 */
data class SiteDataNotice(val siteName: String?, val cleared: Boolean, val serial: Long) {
    val message: String
        get() {
            val what = if (siteName == null) "cookies and site data" else "cookies and site data for $siteName"
            return if (cleared) "Cleared $what" else "Couldn't clear $what"
        }
}
