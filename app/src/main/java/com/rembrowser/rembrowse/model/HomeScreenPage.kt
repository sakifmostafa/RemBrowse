package com.rembrowser.rembrowse.model

import com.rembrowser.rembrowse.engine.withoutUserInfo
import com.rembrowser.rembrowse.util.LinkCleaner
import com.rembrowser.rembrowse.util.UrlResolver
import java.security.MessageDigest
import java.text.BreakIterator

/** A page for the Home screen: the address its shortcut opens, and the name to suggest for it. */
data class HomeScreenPage(val url: String, val name: String) {

    /**
     * What Android tells the page's shortcut from others by: the same for one page every time, so
     * that it never has two. Launchers are given it, but not the address, so it is made from the
     * address without giving it away.
     */
    val shortcutId: String
        get() = "page-" + MessageDigest.getInstance("SHA-256")
            .digest(LinkCleaner.clean(url).toByteArray())
            .joinToString("") { "%02x".format(it) }

    companion object {
        /** An address anywhere near this is no page to come back to. */
        private const val MAX_ADDRESS = 16_000

        /** Launchers cut a name short much sooner. */
        const val MAX_NAME = 60

        private const val HTTP = "http://"

        private val GAPS = Regex("[\\s\\p{Cntrl}]+")

        /** Whether [tab] has a page to put on the Home screen. */
        fun isIn(tab: BrowserTab): Boolean = addressOf(tab) != null

        /** The page in [tab], or null where there is none. [withoutTracking] cleans the address as it does a shared one. */
        fun of(tab: BrowserTab, withoutTracking: Boolean): HomeScreenPage? {
            val address = addressOf(tab) ?: return null
            val url = if (withoutTracking) LinkCleaner.clean(address) else address
            return HomeScreenPage(url, nameFrom(tab.title) ?: UrlResolver.toSiteDisplay(url).orEmpty().removePrefix("www."))
        }

        /** None in a private tab, whose address is kept nowhere, and none for anything but a page on the web. */
        private fun addressOf(tab: BrowserTab): String? = if (tab.isPrivate) null else addressIn(tab.url)

        /** [text] as an address a shortcut may have, without any name and password, or null if it is not a web page's. */
        fun addressIn(text: String): String? = text.trim().withoutUserInfo()
            .takeIf { it.length <= MAX_ADDRESS && SiteOrigins.originOf(it) != null }

        /** A page's title, or a name as typed, on one line; null when there is nothing in it. */
        fun nameFrom(text: String): String? = shortened(text.replace(GAPS, " ").trim()).trimEnd().takeIf { it.isNotEmpty() }

        /** [name] cut to [MAX_NAME], but never within an emoji or between a letter and its accents. */
        private fun shortened(name: String): String {
            if (name.length <= MAX_NAME) return name
            val characters = BreakIterator.getCharacterInstance().apply { setText(name) }
            return name.take(characters.preceding(MAX_NAME + 1))
        }

        /** Whether a tab at [url] is on the page at [address], whatever tracking parts either has. */
        fun isAt(url: String, address: String): Boolean = LinkCleaner.clean(url.withoutUserInfo()) == LinkCleaner.clean(address)

        /**
         * Whether a tab at [url] came to the page at [address] over https, which the address is
         * without: the site sent it on, or Use secure connections only did. There is no such thing
         * the other way round, which would show the page less securely than its shortcut asks for.
         */
        fun isSecurelyAt(url: String, address: String): Boolean =
            address.startsWith(HTTP) && isAt(url, "https://" + address.removePrefix(HTTP))
    }
}

/** What became of a page for the Home screen. */
enum class HomeScreenResult {
    /** Android asks where to put it, and shows how that went. */
    ASKED,

    /** The shortcut it had there has the name now. */
    RENAMED,

    /** Android or the launcher wouldn't. */
    FAILED
}
