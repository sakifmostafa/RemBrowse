package com.rembrowser.rembrowse.model

import com.rembrowser.rembrowse.PageHandoff
import com.rembrowser.rembrowse.util.UrlResolver

/** The fixed layouts offered by the Split menu and the keyboard: quick ways to build a [PaneNode]. */
enum class LayoutMode(
    val label: String,
    val description: String,
    val paneCount: Int,
    val columns: Int,
    val rows: Int
) {
    SINGLE_1X1("1x1", "Single pane", 1, 1, 1),
    SPLIT_1X2("1x2", "Side by side", 2, 2, 1),
    SPLIT_2X1("2x1", "Stacked", 2, 1, 2),

    /** One pane on the left, two stacked on the right. */
    SPLIT_1_2("1+2", "One and two", 3, 2, 2),
    GRID_2X2("2x2", "Grid", 4, 2, 2);

    companion object {
        fun fromNameOrDefault(name: String?): LayoutMode {
            return entries.firstOrNull { it.name == name } ?: SINGLE_1X1
        }
    }
}

/** The selectable theme colours. [MAROON] is the RemBrowse brand accent. */
enum class AccentColor(val label: String) {
    MAROON("Maroon"),
    ROSE("Rose"),
    PURPLE("Purple"),
    BLUE("Blue"),
    TEAL("Teal"),
    GREEN("Green");

    companion object {
        fun fromNameOrDefault(name: String?): AccentColor {
            return entries.firstOrNull { it.name == name } ?: MAROON
        }
    }
}

/**
 * Light or dark. New installs follow the device; [label] is shown in Settings, with what System
 * means (SYSTEM_THEME_DESCRIPTION in ThemeResolution.kt).
 */
enum class ThemeMode(val label: String) {
    SYSTEM("System"),
    LIGHT("Light"),
    DARK("Dark");

    /** Whether the browser is dark in this mode, when the device's own setting is [systemIsDark]. */
    fun isDark(systemIsDark: Boolean): Boolean = when (this) {
        SYSTEM -> systemIsDark
        LIGHT -> false
        DARK -> true
    }

    companion object {
        val DEFAULT = SYSTEM

        fun fromNameOrNull(name: String?): ThemeMode? = entries.firstOrNull { it.name == name }
    }
}

/** Where searches typed into the address bar are sent. */
enum class SearchEngine(val label: String, val queryUrl: String) {
    GOOGLE("Google", "https://www.google.com/search?q="),
    DUCKDUCKGO("DuckDuckGo", "https://duckduckgo.com/?q="),
    BING("Bing", "https://www.bing.com/search?q="),
    BRAVE("Brave Search", "https://search.brave.com/search?q="),
    STARTPAGE("Startpage", "https://www.startpage.com/sp/search?query=");

    companion object {
        /** Used until the user picks another engine in Settings. Stored by name, not position. */
        val DEFAULT = GOOGLE

        fun fromNameOrDefault(name: String?): SearchEngine {
            return entries.firstOrNull { it.name == name } ?: DEFAULT
        }
    }
}

/**
 * How a web page's picture gets from the engine to the screen.
 *
 * The engine draws each page into a surface of its own. That surface is shown in one of two
 * ways: as a texture the app draws along with its own window ([STANDARD], [LEGACY]), or handed
 * straight to the system's compositor, behind a hole in the window ([DIRECT]).
 */
enum class PageRendering(val label: String, val description: String) {
    /**
     * A texture in the window, set up once. Everything the browser draws around and over a
     * page (rounded corners, panes over each other, moving panes) behaves as it always has.
     */
    STANDARD(
        "Standard",
        "Recommended. Pages are drawn inside the window, without the extra work for every frame " +
            "that earlier versions did."
    ),

    /**
     * The engine's own default: no copy through the app's window and no waiting for the app's
     * main thread, so it is the smoothest the engine can do. The page lies behind the window.
     */
    DIRECT(
        "Direct (experimental)",
        "Pages go straight to the screen, which can scroll more smoothly still. " +
            "A pane may flicker while it is resized or when it opens."
    ),

    /** [STANDARD] the way RemBrowse 0.13.2 and earlier did it, kept to compare against. */
    LEGACY(
        "As in 0.13.2 and earlier",
        "How earlier versions drew pages. Only useful to compare scrolling against the other two."
    );

    companion object {
        val DEFAULT = STANDARD

        fun fromNameOrDefault(name: String?): PageRendering = entries.firstOrNull { it.name == name } ?: DEFAULT
    }
}

/** The sections of the settings page. [path] is the last part of its `rem://settings/…` address. */
enum class SettingsSection(val path: String, val label: String) {
    APPEARANCE("appearance", "Appearance"),
    SEARCH("search", "Search"),
    TABS("tabs", "Tabs"),
    PRIVACY("privacy", "Privacy"),

    /** The passwords saved on the device, and the sites never to save one for. */
    PASSWORDS("passwords", "Passwords"),

    /** What each site was allowed or refused: camera, microphone, location, notifications… */
    SITE_PERMISSIONS("permissions", "Site permissions"),
    HISTORY("history", "History"),
    DOWNLOADS("downloads", "Downloads"),
    EXTENSIONS("extensions", "Extensions"),

    /** Offering to translate pages, the languages on the device, and what never to offer. */
    TRANSLATION("translation", "Translation"),

    /** RemBrowse's commands and the keys that press them. */
    SHORTCUTS("shortcuts", "Shortcuts"),
    TERMINAL("terminal", "Terminal"),

    /** The user's other devices: bookmarks kept the same, and the pages open there. */
    SYNC("sync", "Sync"),
    ABOUT("about", "About");

    val url: String
        get() = "${BrowserTab.SETTINGS_URL}/$path"

    companion object {
        /** The section a settings address points at; unknown paths open Appearance. */
        fun fromUrl(url: String): SettingsSection {
            val path = url.trim().lowercase().removePrefix(BrowserTab.SETTINGS_URL).trim('/').substringBefore('/')
            return entries.firstOrNull { it.path == path } ?: APPEARANCE
        }
    }
}

data class BrowserSettings(
    /** Light, dark, or as the device is set (the default). */
    val themeMode: ThemeMode = ThemeMode.DEFAULT,
    val accent: AccentColor = AccentColor.MAROON,
    /**
     * Take the colours from the wallpaper (Material You) instead of [accent]. Off by
     * default: the maroon accent is RemBrowse's own look.
     */
    val useSystemColors: Boolean = false,
    /** The built-in engine in use when none of [customSearchEngines] is chosen. */
    val searchEngine: SearchEngine = SearchEngine.DEFAULT,
    /** The engines the user added, in the order they were added. */
    val customSearchEngines: List<CustomSearchEngine> = emptyList(),
    /** The one of [customSearchEngines] in use, or null for [searchEngine]. */
    val customSearchEngineId: String? = null,
    /**
     * Also block known fingerprinters, cryptominers and email trackers, and clear cookies left
     * by redirect trackers. Off by default: the standard level is what keeps every site working.
     */
    val enhancedPrivacy: Boolean = false,
    /** Links handed to other apps through Share go without their tracking parts (LinkCleaner). */
    val cleanSharedLinks: Boolean = true,
    /** Load sites over https only, asking before one is opened without it. Off by default. */
    val httpsOnly: Boolean = false,
    /** Reopen the previous tabs at launch. When off, the browser starts on one new tab. */
    val restoreTabsOnStartup: Boolean = true,
    /** Put a new tab right after the current one instead of at the end of the list. */
    val openNewTabsNextToCurrent: Boolean = false,
    /**
     * New tabs ask sites for their desktop version. A tab can still be switched on its own. On
     * for tablets and laptops; a phone starts with it off ([PersistedBrowserState.desktopSiteSetForDevice]).
     */
    val desktopSiteByDefault: Boolean = true,
    /** Show a file's name, size and site, and wait for a yes, before saving it. */
    val askBeforeDownloading: Boolean = true,
    /**
     * The pages on screen stay active while RemBrowse is in the background, instead of pausing as
     * a background tab does, with a foreground service keeping the app from being frozen. Off by
     * default: running pages unseen costs battery.
     */
    val keepPagesRunningInBackground: Boolean = false,
    /**
     * A page playing music or a video goes on while RemBrowse is in the background, with a
     * foreground service and its controls; every other page pauses. Off, it is paused.
     */
    val keepPlayingInBackground: Boolean = true,
    /** Record the pages visited in the browsing history. Turning it off keeps what is there. */
    val keepHistory: Boolean = true,
    /** How pages reach the screen; see [PageRendering]. Pages that are open switch at once. */
    val pageRendering: PageRendering = PageRendering.DEFAULT,
    /**
     * A touchpad's two-finger swipe right goes back and left goes forward, when the page has
     * nothing to scroll that way.
     */
    val swipeNavigation: Boolean = true,
    /** Swipes the other way round: fingers moving left go back, right go forward. */
    val reverseSwipeDirection: Boolean = false,
    /** On a touchscreen, pulling a page down from its top and letting go loads it again. */
    val pullToReload: Boolean = true,
    /** Android 17 may offer the page in front on the user's other devices (PageHandoff). */
    val continueOnOtherDevices: Boolean = true,
    /**
     * The tab rail expanded, with each tab's title beside its icon, on windows wide enough for it
     * to sit beside the page (840dp and wider). Off by default: the rail is the narrow strip of
     * icons. Narrower windows open the expanded rail over the page for a moment instead, which is
     * not kept.
     */
    val tabRailExpanded: Boolean = false,
    /**
     * A Home button in the toolbar, after Reload. On by default, as in Firefox; Settings > Tabs
     * turns it off.
     */
    val showHomeButton: Boolean = true,
    /** Where Home (the button, Alt+Home) goes: the start page, or [customHomePageUrl]. */
    val homePage: HomePage = HomePage.START_PAGE,
    /**
     * The address typed for [HomePage.CUSTOM], already made whole (`example.com` is kept as
     * `https://example.com`). Kept while the start page is chosen, for when Custom is picked again.
     * Empty until one is saved.
     */
    val customHomePageUrl: String = "",
    /** How large RemBrowse's own interface is, in percent: one of [InterfaceSize.STEPS]. */
    val interfaceSize: Int = InterfaceSize.STANDARD,
    /** How large web pages are laid out, in percent: one of [PageZoom.LEVELS]. */
    val pageZoom: Int = PageZoom.STANDARD,
    /**
     * The sites with a zoom of their own, by [PageZoom.siteOf], the one set last at the end. A site
     * set back to [pageZoom] is not in it, and follows it from then on.
     */
    val siteZoom: Map<String, Int> = emptyMap(),
    /** How the reader view shows articles. */
    val reader: ReaderStyle = ReaderStyle()
) {
    /** The chosen one of [customSearchEngines], or null when a built-in engine is in use. */
    val customSearchEngine: CustomSearchEngine?
        get() = customSearchEngines.firstOrNull { it.id == customSearchEngineId }

    /** Where searches go: the start of the address, or an address with `%s` for the words. */
    val searchUrl: String
        get() = customSearchEngine?.template ?: searchEngine.queryUrl

    /** The zoom the page at [url] is shown at. */
    fun zoomFor(url: String): Int = PageZoom.siteOf(url)?.let(siteZoom::get) ?: pageZoom

    /**
     * The address Home goes to: [customHomePageUrl] when that is chosen and one is saved,
     * otherwise the start page ([BrowserTab.NEW_TAB_URL]).
     */
    val homePageUrl: String
        get() = if (homePage == HomePage.CUSTOM && customHomePageUrl.isNotBlank()) {
            customHomePageUrl
        } else {
            BrowserTab.NEW_TAB_URL
        }
}

/** Where the Home button goes. */
enum class HomePage {
    /** RemBrowse's own start page, as a new tab shows it. */
    START_PAGE,

    /** An address of the user's choosing ([BrowserSettings.customHomePageUrl]). */
    CUSTOM;

    companion object {
        fun fromNameOrDefault(name: String?): HomePage = entries.firstOrNull { it.name == name } ?: START_PAGE
    }
}

data class SplitRatios(
    val horizontal: Float = 0.5f,
    val vertical: Float = 0.5f
) {
    fun clamped(): SplitRatios = SplitRatios(
        horizontal = horizontal.coerceIn(MIN_RATIO, MAX_RATIO),
        vertical = vertical.coerceIn(MIN_RATIO, MAX_RATIO)
    )

    /** These ratios, updated from the outermost side-by-side and stacked splits of [layout]. */
    fun following(layout: PaneNode): SplitRatios = SplitRatios(
        horizontal = layout.firstSplit(SplitOrientation.ROW)?.ratio ?: horizontal,
        vertical = layout.firstSplit(SplitOrientation.COLUMN)?.ratio ?: vertical
    )

    companion object {
        const val MIN_RATIO = 0.2f
        const val MAX_RATIO = 0.8f
        val DEFAULT = SplitRatios(0.5f, 0.5f)
    }
}

data class BrowserTab(
    val id: String,
    val url: String = NEW_TAB_URL,
    val title: String = "",
    val isLoading: Boolean = false,
    val progress: Int = 0,
    val canGoBack: Boolean = false,
    val canGoForward: Boolean = false,
    val desktopMode: Boolean = true,
    /** True only when the engine reports a verified secure (HTTPS) connection. */
    val isSecure: Boolean = false,
    /** The content process behind this tab died and it is waiting for a manual reload. */
    val crashed: Boolean = false,
    /**
     * Created by a page (`window.open`, `target=_blank`) or an extension. Such a tab may sit at
     * `about:blank` while its opener fills it in, so it must show web content, not the start page.
     */
    val openedByPage: Boolean = false,
    /**
     * For a tab a page opened, the tab whose page opened it. Back at this tab's first page closes
     * it and shows that tab again, as closing a popup window would (and as Chrome does). Not
     * saved: after a restart the tab is an ordinary one.
     */
    val openerTabId: String? = null,
    /**
     * For a tab opened in the background from a page's link, the tab of that page: the next one
     * opened from it goes after this one ([TabGroups.open]). Not saved, and nothing to Back.
     */
    val openedFromTabId: String? = null,
    /**
     * For a tab made for a link that opened beside its page, where it was put. That pane is its own
     * until it leaves the screen ([withoutPlacesLeft]): when it closes, the pane goes again, or the tab
     * that was there is back ([Workspaces.returnToOpener]). Not saved.
     */
    val besidePlace: BesidePlace? = null,
    /**
     * A private tab: its engine session keeps what the page stores apart, in memory, and nothing
     * about the tab is saved, listed or sent anywhere (see [withoutPrivateTabs]). Set when the tab
     * is made and never changed: a session can't turn private, or back, later.
     */
    val isPrivate: Boolean = false,
    /** Whether its page is an article the reader view can show, or shows now. */
    val reader: ReaderState = ReaderState.NONE,
    /** The [TabGroup] it is in, or null. Changed only through [TabGroups], which keeps a group's tabs together. */
    val groupId: String? = null,
    /** The [Workspace] it is in. Changed only through [Workspaces], which keeps a workspace's tabs together. */
    val workspaceId: String = Workspace.FIRST_ID,
    /** Links clicked on its pages open in the pane beside it ([besidePlaceOf]), not here. */
    val opensLinksBeside: Boolean = false
) {
    /** A tab with nothing loaded yet; the UI shows the native start page instead of web content. */
    val isNewTabPage: Boolean
        get() = !openedByPage && (url.isBlank() || url == NEW_TAB_URL)

    /** This tab with only what is saved of it. The rest is about its page as it is loaded now. */
    fun asSaved() = BrowserTab(
        id = id,
        url = url,
        title = title,
        desktopMode = desktopMode,
        groupId = groupId,
        workspaceId = workspaceId,
        opensLinksBeside = opensLinksBeside
    )

    /** One of RemBrowse's own pages (`rem://…`), drawn by the app rather than the web engine. */
    val isInternalPage: Boolean
        get() = url.startsWith(INTERNAL_SCHEME, ignoreCase = true)

    val isSettingsPage: Boolean
        get() = url.startsWith(SETTINGS_URL, ignoreCase = true)

    /** A terminal (`rem://terminal…`): an SSH session drawn by the app, not a web page. */
    val isTerminal: Boolean
        get() = TerminalUrls.isTerminalUrl(url)

    /** True when the tab shows a page from the web (not the start page or an internal page). */
    val isWebPage: Boolean
        get() = !isNewTabPage && !isInternalPage

    /** True while the reader view shows the article of its page in the page's place. */
    val showsReader: Boolean
        get() = isWebPage && reader == ReaderState.OPEN

    /** Title to show in the tab rail, pane headers and tab lists. Never blank. */
    val displayTitle: String
        get() = when {
            isNewTabPage -> if (isPrivate) NEW_PRIVATE_TAB_TITLE else NEW_TAB_TITLE
            isSettingsPage -> SETTINGS_TITLE
            isTerminal -> title.ifBlank { TERMINAL_TITLE }
            title.isNotBlank() -> title
            else -> UrlResolver.extractDisplayHost(url)
        }

    companion object {
        const val NEW_TAB_URL = "about:blank"
        const val NEW_TAB_TITLE = "New tab"
        const val NEW_PRIVATE_TAB_TITLE = "New private tab"
        const val INTERNAL_SCHEME = "rem://"
        const val SETTINGS_URL = "rem://settings"
        const val SETTINGS_TITLE = "Settings"
        const val TERMINAL_TITLE = "Terminal"
    }
}

/**
 * A saved page.
 *
 * @param folderId the [BookmarkFolder] it is in, or null for a loose bookmark: one of the first
 *   few of those is pinned to the rail ([BookmarkShelf.pinnedSites]).
 */
data class BookmarkItem(
    val id: String,
    val title: String,
    val url: String,
    val createdAtMillis: Long = System.currentTimeMillis(),
    val folderId: String? = null
)

/**
 * What is saved between launches. [layout] is the arrangement of panes; it is null in a state
 * written by a version that only knew the fixed layouts, which is then rebuilt from
 * [layoutMode], [paneTabIds] and [splitRatios]. Those three are still written, so an older
 * version reading a newer state finds something it understands.
 */
data class PersistedBrowserState(
    val layoutMode: LayoutMode = LayoutMode.SINGLE_1X1,
    val splitRatios: SplitRatios = SplitRatios.DEFAULT,
    val tabs: List<BrowserTab> = emptyList(),
    val paneTabIds: List<String> = emptyList(),
    val activePaneIndex: Int = 0,
    val bookmarks: List<BookmarkItem> = emptyList(),
    val settings: BrowserSettings = BrowserSettings(),
    val layout: PaneNode? = null,
    /**
     * The folders [bookmarks] can be in. Empty in a state saved before folders, which then loads
     * as it was: every bookmark loose.
     */
    val bookmarkFolders: List<BookmarkFolder> = emptyList(),
    /**
     * Whether [BrowserSettings.desktopSiteByDefault] has been set for the kind of device, once:
     * off on a phone (0.16.0). False for a new install and for a state saved by an older version,
     * where a phone's saved `true` may be the old default rather than a choice. Saved with the
     * settings; every save after the first launch of 0.16.0 has it.
     */
    val desktopSiteSetForDevice: Boolean = false,
    /** The groups [tabs] can be in. Empty in a state saved before groups: every tab is then loose, as it was. */
    val tabGroups: List<TabGroup> = emptyList(),
    /**
     * The workspaces [tabs] are in; only the first one in a state saved before there were others.
     * [layout], [paneTabIds] and [activePaneIndex] are those of the one in front, [workspaceId].
     */
    val workspaces: List<Workspace> = listOf(Workspace.FIRST),
    val workspaceId: String = Workspace.FIRST_ID,
    /** The panes of the other workspaces. */
    val otherPanes: Map<String, WorkspacePanes> = emptyMap()
)

data class BrowserUiState(
    /**
     * The panes on screen, of the workspace in front ([workspaceId]). The placeholder default is
     * replaced before anything is shown.
     */
    val layout: PaneNode = PaneNode.Leaf(""),
    /**
     * The sizes the Side by side, Stacked and Grid presets are created with. They follow the
     * outermost divider of each direction, so a preset reopens at the size last used.
     */
    val splitRatios: SplitRatios = SplitRatios.DEFAULT,
    /**
     * Every tab, those of a workspace next to each other. To look one up by its id. Whatever lists
     * tabs, counts them or goes from one to the next takes those of one workspace ([tabsOf]).
     */
    val tabs: List<BrowserTab> = emptyList(),
    val activePaneIndex: Int = 0,
    val bookmarks: List<BookmarkItem> = emptyList(),
    /** The folders [bookmarks] can be in, in the order the shelf and the bookmarks list show them. */
    val bookmarkFolders: List<BookmarkFolder> = emptyList(),
    val addressBarInput: String = "",
    val isAddressBarFocused: Boolean = false,
    /**
     * How often the address bar began anew while it may have had the keyboard: what was being typed
     * in it was for the tab before. It keeps what is typed to itself otherwise, whatever
     * [addressBarInput] says, since that says so a moment late.
     */
    val addressBarStarts: Int = 0,
    /** The tab an address is being typed for: the one in front when the bar got the keyboard. */
    val addressBarTabId: String? = null,
    val settings: BrowserSettings = BrowserSettings(),
    /** Page dialogs (alert/confirm/prompt/select/auth) waiting for an answer, oldest first. */
    val pendingPrompts: List<PagePrompt> = emptyList(),
    /** The tab, or web panel, whose page asked to fill the screen (a video, say), or null. Always a visible one. */
    val fullscreenTabId: String? = null,
    /** The tabs making sound or muted by the user, for the rail and the tab switcher. */
    val tabSounds: Map<String, TabSound> = emptyMap(),
    /**
     * The sites zoomed in private tabs, by [PageZoom.siteOf]. It counts in those tabs only, is
     * never saved, and goes with the last of them.
     */
    val privateZoom: Map<String, Int> = emptyMap(),
    /** The groups [tabs] can be in, in the order they are shown (see [TabGroups]). */
    val tabGroups: List<TabGroup> = emptyList(),
    /** The workspaces [tabs] are in, in the order their menu shows them (see [Workspaces]). Never empty. */
    val workspaces: List<Workspace> = listOf(Workspace.FIRST),
    /** The workspace in front. */
    val workspaceId: String = Workspace.FIRST_ID,
    /** The panes of the other workspaces, as they were left. */
    val otherPanes: Map<String, WorkspacePanes> = emptyMap(),
    /** The sites at the side of the window, whatever tab is open. Their pages aren't among [tabs]: see [page]. */
    val panels: WebPanels = WebPanels()
) {
    /**
     * The web page to offer on the user's other devices: the one in front, unless it is private
     * or Settings says no.
     */
    val pageToContinue: String?
        get() = activeTab?.takeUnless { it.isPrivate }?.url?.takeIf { settings.continueOnOtherDevices && PageHandoff.canGoOn(it) }

    /** Tab ids currently shown in a pane, in pane order. */
    val paneTabIds: List<String>
        get() = layout.tabIds

    val paneCount: Int
        get() = layout.paneCount

    /** The preset the layout has the shape of, or null for an arrangement built by hand. */
    val layoutMode: LayoutMode?
        get() = layout.matchingPreset()

    val activeTabId: String?
        get() = paneTabIds.getOrNull(activePaneIndex) ?: tabs.firstOrNull { it.workspaceId == workspaceId }?.id

    val activeTab: BrowserTab?
        get() = tabs.firstOrNull { it.id == activeTabId }

    /**
     * Whether the address bar still has the keyboard from before the user went to the tab now in
     * front. What is typed in it was for the tab before, and must not send this one somewhere.
     */
    val isAddressForTabBefore: Boolean
        get() = isAddressBarFocused && addressBarTabId != activeTabId

    /**
     * Whether Back can do something in [tab]: go back in its history, or, for a tab a page
     * opened (a link with target=_blank, window.open), close it and show the tab that opened it,
     * unless one of the two was moved to another workspace since. With the reader open, Back
     * closes it and shows the page as it is.
     */
    fun canNavigateBack(tab: BrowserTab?): Boolean {
        tab ?: return false
        if (tab.canGoBack || tab.showsReader) return true
        return tab.openedByPage && openerOf(tab) != null
    }

    /** The tab whose page opened [tab], while both are in the same workspace. */
    fun openerOf(tab: BrowserTab): BrowserTab? =
        tab.openerTabId?.let { opener -> tabs.firstOrNull { it.id == opener && it.workspaceId == tab.workspaceId } }

    val visibleTabIds: List<String>
        get() = paneTabIds

    /** The pages on screen: the visible tabs' and the web panel's. */
    val visiblePageIds: List<String>
        get() = panels.shownId?.let { visibleTabIds + it } ?: visibleTabIds

    /** The page in the pane at [paneIndex], or with [WebPanels.PANE] that of the web panel on show. */
    fun tabForPane(paneIndex: Int): BrowserTab? {
        if (paneIndex == WebPanels.PANE) return panels.shownPage
        val tabId = paneTabIds.getOrNull(paneIndex) ?: return null
        return tabs.firstOrNull { it.id == tabId }
    }

    /** Index of the pane showing [tabId], or -1 when the tab is in the background. */
    fun paneIndexOf(tabId: String): Int = paneTabIds.indexOf(tabId)

    val isActiveTabBookmarked: Boolean
        get() = activeTab?.let { isBookmarked(it.url) } == true

    fun isBookmarked(url: String): Boolean = bookmarks.any { it.url == url }

    val isSplit: Boolean
        get() = paneCount > 1

    /** The oldest pending page dialog that belongs to a page the user can currently see. */
    val visiblePrompt: PagePrompt?
        get() {
            val visible = visiblePageIds
            return pendingPrompts.firstOrNull { it.tabId in visible }
        }
}

// The parts of the state that the tab rail, the panes and the toolbar each draw from, so that one of
// them is only redrawn when something it shows has changed. Each keeps the fields its part reads and
// leaves every other field at its default: a field that is read later without being added here is
// visibly wrong at once, rather than quietly out of date.

/**
 * What the tab rail reads: of the tabs, only those of the workspace in front. It only needs which
 * tab is in which pane, so the ratios are evened and dragging a divider changes nothing here. What
 * it shows of the workspaces it is handed separately ([workspaceRows]).
 */
fun BrowserUiState.forTabRail(): BrowserUiState = contentOf(workspaceId).let { content ->
    BrowserUiState(
        layout = layout.withAllRatios(0.5f),
        tabs = content.tabs.withoutProgress(),
        activePaneIndex = activePaneIndex,
        bookmarks = bookmarks,
        bookmarkFolders = bookmarkFolders,
        tabSounds = tabSounds,
        tabGroups = content.groups,
        workspaceId = workspaceId,
        panels = panels.forIcons()
    )
}

/** What the grid of panes and each pane in it read: of the tabs, only the ones in a pane. */
fun BrowserUiState.forPanes(): BrowserUiState {
    val shown = paneTabIds
    return BrowserUiState(
        layout = layout,
        tabs = tabs.filter { it.id in shown },
        activePaneIndex = activePaneIndex,
        settings = settings,
        fullscreenTabId = fullscreenTabId,
        workspaceId = workspaceId,
        panels = WebPanels(shownId = panels.shownId, isActive = panels.isActive)
    )
}

/** What the web panel on show and its bar read. */
fun BrowserUiState.forWebPanel(): BrowserUiState = BrowserUiState(
    settings = settings,
    fullscreenTabId = fullscreenTabId,
    tabSounds = tabSounds.filterKeys { it == panels.shownId },
    panels = panels.copy(
        all = listOfNotNull(panels.shown),
        pages = panels.pages.filterKeys { it == panels.shownId },
        lastShownId = null
    )
)

/**
 * What the toolbar and its menus read, with the ratios evened. The open Split menu also shows the
 * size in use, which it is handed separately ([BrowserUiState.splitRatios] is left out here). It
 * has the tabs of every workspace, as what is typed into the address bar finds them all.
 */
fun BrowserUiState.forToolbar(): BrowserUiState = BrowserUiState(
    layout = layout.withAllRatios(0.5f),
    tabs = tabs.withoutProgress(),
    activePaneIndex = activePaneIndex,
    bookmarks = bookmarks,
    addressBarInput = addressBarInput,
    isAddressBarFocused = isAddressBarFocused,
    addressBarStarts = addressBarStarts,
    settings = settings,
    privateZoom = privateZoom,
    workspaces = workspaces,
    workspaceId = workspaceId,
    panels = WebPanels(all = panels.all)
)

/**
 * The tabs without how far each has loaded. That changes many times during every page load, and
 * only the page's own pane draws it: the rail and the toolbar go by [BrowserTab.isLoading].
 */
private fun List<BrowserTab>.withoutProgress(): List<BrowserTab> =
    map { if (it.progress == 0) it else it.copy(progress = 0) }
