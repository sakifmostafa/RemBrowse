package com.rembrowser.rembrowse.model

/**
 * The site "Clear cookies and site data" clears for a page: the page's registrable domain (one
 * label below the public suffix), so `www.x.com` and `api.x.com` both give `x.com`, while
 * `foo.github.io` stays `foo.github.io`, since `github.io` is a public suffix whose sites belong to
 * different people. A cookie set for `.x.com`, such as Cloudflare's `cf_clearance`, belongs to
 * every page of the site, so clearing only the page's own host could leave it behind.
 *
 * [baseDomain] is what the engine is given, in ASCII; [displayName] is how the address bar shows
 * the same domain, for the menu item and the notice.
 */
data class ClearableSite(val baseDomain: String, val displayName: String) {
    companion object {
        /**
         * The site of [url], read from the list of public suffixes as [SiteOrigins.siteOf] does,
         * or null for anything that is not a web address. An IP address or a single-label host
         * (`localhost`) is its own site.
         */
        fun of(url: String?): ClearableSite? {
            val site = SiteOrigins.siteOf(url) ?: return null
            val host = site.substringAfter("://")
            if (host.isEmpty()) return null
            // Gecko names an IPv6 host without its brackets
            return ClearableSite(
                baseDomain = host.removeSurrounding("[", "]"),
                displayName = SiteOrigins.displayHost(site)
            )
        }
    }
}

/**
 * The short note shown once cookies and site data were cleared, or could not be: for the site
 * named [siteName], or for every site when it is null. [serial] tells two alike notes apart, so a
 * second clear shows its note for the full time again.
 */
data class SiteDataNotice(val siteName: String?, val cleared: Boolean, val serial: Long) {
    val message: String
        get() {
            val what = if (siteName == null) "cookies and site data" else "cookies and site data for $siteName"
            return if (cleared) "Cleared $what" else "Couldn't clear $what"
        }
}
