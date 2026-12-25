package com.rembrowser.rembrowse.model

/** The most closed tabs remembered; the oldest drop off. */
const val MAX_CLOSED_TABS = 25

/** A tab that was closed and can be opened again. */
data class ClosedTab(
    /** The id the tab had. A tab opened again gets a new one. */
    val id: String,
    val url: String,
    val title: String,
    /** Where it was in the list of tabs, to go back there. */
    val index: Int,
    val desktopMode: Boolean,
    /** Whether it may be kept on the device: closed while the browsing history was on. */
    val isSaved: Boolean = true,
    /** The group it was in, to go back into while that is still there. */
    val groupId: String? = null
) {
    /** What a list shows: the title, or the site (or the terminal's host) when it had none. */
    val displayTitle: String
        get() = BrowserTab(id = id, url = url, title = title).displayTitle
}

/**
 * Whether this tab is worth opening again once closed: a page from the web or an extension, or a
 * terminal on a host (which connects again). Not a private tab, a start page, Settings or a
 * terminal still showing its list of hosts, which are as quick to open anew. Nor a page made on
 * the spot (`data:`, `blob:`): its address is the whole page, or means nothing once it is gone.
 */
val BrowserTab.canBeReopened: Boolean
    get() = when {
        isPrivate -> false
        isTerminal -> TerminalUrls.parse(url).let { it != null && it != TerminalTarget.Picker }
        !isWebPage || url.isBlank() -> false
        else -> UNKEPT_SCHEMES.none { url.startsWith(it, ignoreCase = true) }
    }

private val UNKEPT_SCHEMES = listOf("about:", "data:", "blob:")
