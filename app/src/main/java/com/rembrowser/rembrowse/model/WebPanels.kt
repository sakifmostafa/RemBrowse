package com.rembrowser.rembrowse.model

import com.rembrowser.rembrowse.util.UrlResolver
import java.util.Locale
import java.util.UUID

/** A site kept at the side of the window, whatever page is open: a chat, a music player, a dictionary. */
data class WebPanel(
    /** Its page's id as well ([WebPanels.pages]). */
    val id: String,
    /** Where it starts. Its page goes on from there without changing this. */
    val address: String,
    /** What its icon, the menus and the command palette call it. */
    val name: String,
    /** How wide it was left, in dp, where it stands beside the pages. */
    val width: Int = DEFAULT_WIDTH,
    /** Asks for the desktop version. Off for a new one: a panel is as narrow as a phone. */
    val desktopMode: Boolean = false
) {
    companion object {
        const val MIN_WIDTH = 320
        const val MAX_WIDTH = 600
        const val DEFAULT_WIDTH = 380

        private const val ID_PREFIX = "panel-"

        fun of(address: String, name: String) = WebPanel(id = ID_PREFIX + UUID.randomUUID(), address = address, name = name)
    }
}

/**
 * The web panels, and which one is on show.
 *
 * Their pages are kept apart from the tabs. Whatever saves, lists, counts, sorts or sends tabs never
 * comes upon one, and the rules about groups and workspaces needn't know of them. What is about a page
 * and only knows its id (a question it asks, its menu, its sound) goes through [BrowserUiState.page]
 * and [BrowserUiState.withPage], which find both.
 */
data class WebPanels(
    /** In the order of their icons, and all that is saved. */
    val all: List<WebPanel> = emptyList(),
    /**
     * The pages of the panels shown since RemBrowse started, by their ids. Each is a [BrowserTab]
     * to its session, its view and what it asks for, but none of the tabs.
     */
    val pages: Map<String, BrowserTab> = emptyMap(),
    /** The one on show. */
    val shownId: String? = null,
    /** The one shown last, for the command that shows a panel and hides it again. */
    val lastShownId: String? = null,
    /**
     * Whether the user was last in the one on show, and not in a pane or the toolbar: keys are about its
     * page then, and only then may it fill the window ([activePageId]).
     */
    val isActive: Boolean = false
) {
    /** What is on show, with its page. */
    val shown: WebPanel? get() = get(shownId)
    val shownPage: BrowserTab? get() = pages[shownId]

    /** What "Show or hide web panel" shows: the one shown last, or after a start the first. */
    val next: WebPanel? get() = get(lastShownId) ?: all.firstOrNull()

    val hasRoom: Boolean get() = all.size < MAX_PANELS

    operator fun get(id: String?): WebPanel? = all.firstOrNull { it.id == id }

    /** The panel that starts at [address], whatever tracking parts either has. */
    fun at(address: String): WebPanel? = all.firstOrNull { HomeScreenPage.isAt(it.address, address) }

    /** With [panel] at [index], the end if not given. As it is when there is no room for another. */
    fun adding(panel: WebPanel, index: Int = all.size): WebPanels =
        if (!hasRoom || get(panel.id) != null) this
        else copy(all = all.toMutableList().apply { add(index.coerceIn(0, size), panel) })

    fun removing(id: String): WebPanels = copy(
        all = all.filterNot { it.id == id },
        pages = pages - id,
        shownId = shownId.takeUnless { it == id },
        lastShownId = lastShownId.takeUnless { it == id },
        isActive = isActive && shownId != id
    )

    /** With the panel of [id] on show, in the place of any other. Its page begins the first time. */
    fun showing(id: String): WebPanels {
        val panel = get(id) ?: return this
        val page = pages[id] ?: BrowserTab(id = id, url = panel.address, title = panel.name, desktopMode = panel.desktopMode)
        return copy(pages = pages + (id to page), shownId = id, lastShownId = id, isActive = true)
    }

    fun hiding(): WebPanels = copy(shownId = null, isActive = false)

    fun changing(id: String, change: (WebPanel) -> WebPanel): WebPanels =
        copy(all = all.map { if (it.id == id) change(it) else it })

    /** What the icons show of it: of the pages' titles only the number, as some change every second. */
    fun forIcons(): WebPanels = copy(
        pages = pages.mapValues { (id, page) ->
            BrowserTab(id = id, title = newIn(page.title)?.let { "($it)" }.orEmpty(), isLoading = page.isLoading)
        }
    )

    companion object {
        /** In the place of a pane's index, the panel on show ([BrowserUiState.tabForPane]). Not -1: that is no pane at all. */
        const val PANE = -2

        /** Icons for more would leave the tabs no room on the rail. */
        const val MAX_PANELS = 8

        /** Whether [tab] shows a page that can become a panel: one from the web, and never a private one. */
        fun canHold(tab: BrowserTab?): Boolean = tab != null && HomeScreenPage.isIn(tab)

        /** "(3) Chat" or "[12] Mail": how many new messages a page's title says it has. */
        private val NEW_IN_TITLE = Regex("^\\s*[(\\[](\\d{1,6})\\+?[)\\]]\\s*")

        /** What stands between the parts of a title: "Song - Artist | Site". */
        private val BETWEEN_PARTS = Regex("\\s*[|·•—–]\\s*|\\s+[-:~]+\\s+|:\\s+")

        /** The number a page's [title] starts with in brackets, or null. Chats and mail count what is unread there. */
        fun newIn(title: String): Int? = NEW_IN_TITLE.find(title)?.groupValues?.get(1)?.toIntOrNull()?.takeIf { it > 0 }

        /**
         * What to call the panel of the page [title] at [url]: the part of the title with the site's
         * own name in it, else the address. The rest of a title is about the moment, such as the
         * conversation or the song it was added at.
         */
        fun nameFor(title: String, url: String): String {
            val host = UrlResolver.toSiteDisplay(url).orEmpty().removePrefix("www.")
            val domain = SiteOrigins.siteOf(url)?.substringAfter("://").orEmpty()
            // "telegram" of web.telegram.org. The numbers of an IP address name nothing.
            val site = domain.substringBefore('.').takeIf { label -> label.any { it.isLetter() } && !domain.startsWith("[") }
            val named = site?.let {
                title.replace(NEW_IN_TITLE, "").split(BETWEEN_PARTS).filter { part -> site.lettersOnly() in part.lettersOnly() }
            }.orEmpty()
            return named.minByOrNull { it.length }?.let(HomeScreenPage::nameFrom) ?: host
        }

        private fun String.lettersOnly() = lowercase(Locale.ROOT).filter { it.isLetterOrDigit() }
    }
}

/**
 * The page with this [id], a tab's or a web panel's. The way to look a page up when its id is all
 * there is: [BrowserUiState.tabs] doesn't have the panels' (see [WebPanels]).
 */
fun BrowserUiState.page(id: String?): BrowserTab? = tabs.firstOrNull { it.id == id } ?: panels.pages[id]

/** The index of the pane that shows the page with this [id], or [WebPanels.PANE] for the web panel; null when it isn't on screen. */
fun BrowserUiState.paneShowing(id: String): Int? =
    if (id == panels.shownId) WebPanels.PANE else paneIndexOf(id).takeIf { it >= 0 }

/** Whether the user is in the pane at [index], or in the web panel ([WebPanels.PANE]). */
fun BrowserUiState.isPaneActive(index: Int): Boolean =
    if (panels.isActive) index == WebPanels.PANE else index == activePaneIndex

/**
 * The page that keys are about, and the only one that may fill the window: the web panel's while the
 * user is in it, else that of the tab in front.
 */
val BrowserUiState.activePageId: String?
    get() = panels.shownId?.takeIf { panels.isActive } ?: activeTabId

/** With the page of this [id], a tab's or a web panel's, as [change] makes it. */
fun BrowserUiState.withPage(id: String, change: (BrowserTab) -> BrowserTab): BrowserUiState {
    val inPanel = panels.pages[id] ?: return copy(tabs = tabs.map { if (it.id == id) change(it) else it })
    return copy(panels = panels.copy(pages = panels.pages + (id to change(inPanel))))
}

/** Where the panel on show stands in the window. */
enum class PanelPlace {
    /** Between the tab rail and the panes, which make room for it. */
    BESIDE,

    /** The same place, but over the panes, which would have too little room beside it. */
    OVER,

    /** On a phone: over the page and its toolbar, from below. */
    COVER;

    /** Whether the pages are under it. */
    val isOverPages: Boolean get() = this != BESIDE

    companion object {
        /** The least width, in dp, that the pages keep beside a panel. */
        const val MIN_PAGES = 480

        /** What stays in sight of the pages under a panel that lies over them, and of the page above one on a phone. */
        const val MIN_PAGES_UNDER = 48

        /** For a panel [width] wide in a window with [room] beside the tab rail, all in dp. */
        fun of(width: Float, room: Float, isPhone: Boolean): PanelPlace = when {
            isPhone -> COVER
            room - width < MIN_PAGES -> OVER
            else -> BESIDE
        }

        /** As wide as [width] says, but never wider than leaves something of the pages in sight. */
        fun widthIn(width: Int, room: Float): Float =
            width.toFloat().coerceIn(WebPanel.MIN_WIDTH.toFloat(), WebPanel.MAX_WIDTH.toFloat())
                .coerceAtMost((room - MIN_PAGES_UNDER).coerceAtLeast(0f))
    }
}
