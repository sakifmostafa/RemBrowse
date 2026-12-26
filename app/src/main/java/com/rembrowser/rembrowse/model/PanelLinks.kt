package com.rembrowser.rembrowse.model

import java.util.Locale
import okhttp3.HttpUrl.Companion.toHttpUrlOrNull

/**
 * Which links leave a web panel and open as an ordinary tab. A panel is there for its own site: a
 * link in a chat would otherwise put the page it leads to in the chat's place.
 *
 * Only what the user clicked is a question here. What a site starts itself, a redirect or a script,
 * stays: that is how most sign-ins go to another site and come back.
 */
object PanelLinks {

    /**
     * What sites call the address to come back to after a sign-in, without dots and dashes. Not
     * `url` or `u`: with those a link shares the page it is on.
     */
    private val WAY_BACK = Regex(".*(return|redirect|callback).*|continue|next|goto|service|wreply|back|backurl")

    /** What the path of a request as OAuth has it says. Some sites want no more than the client's id with it. */
    private val SIGN_IN_PATH = Regex("oauth|authori[sz]e")

    /**
     * Whether a link to [url] leaves the panel that starts at [address], clicked while it shows
     * [pageUrl]. A link stays that leads:
     * - to the panel's own site;
     * - to the site its page is on now, or a sign-in with a second step there would fall apart;
     * - to a sign-in, as its way back is this panel.
     */
    fun leaves(url: String, pageUrl: String?, address: String): Boolean {
        val site = domainOf(url) ?: return false
        return site != domainOf(address) && site != domainOf(pageUrl) && !isSignIn(url, address)
    }

    /** Whether [url] is another site than the panel's own, which its bar then names. */
    fun isElsewhere(url: String, address: String): Boolean = domainOf(url).let { it != null && it != domainOf(address) }

    /**
     * Whether [url] asks another site to sign the user in and send them back: it has the address of
     * the panel's site to return to, or it is a request as OAuth, OpenID Connect or SAML have it, whose
     * way back can lead over a third site.
     */
    private fun isSignIn(url: String, address: String): Boolean {
        val link = url.toHttpUrlOrNull() ?: return false
        val names = link.queryParameterNames.associateWith { name -> name.lowercase(Locale.ROOT).filter { it.isLetterOrDigit() } }
        val known = names.values
        if ("samlrequest" in known) return true
        val isRequest = "responsetype" in known || "redirecturi" in known ||
            SIGN_IN_PATH.containsMatchIn(link.encodedPath.lowercase(Locale.ROOT))
        if ("clientid" in known && isRequest) return true
        val home = domainOf(address)
        return names.any { (name, plain) ->
            WAY_BACK.matches(plain) && link.queryParameterValues(name).any { domainOf(it) == home }
        }
    }

    /** The registrable domain of [url]: with or without https and whatever its port, it is one site here. */
    private fun domainOf(url: String?): String? = SiteOrigins.siteOf(url)?.substringAfter("://")
}
