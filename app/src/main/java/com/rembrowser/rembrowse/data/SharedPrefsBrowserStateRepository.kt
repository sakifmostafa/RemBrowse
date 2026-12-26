package com.rembrowser.rembrowse.data

import android.content.Context
import android.content.SharedPreferences
import androidx.core.content.edit
import com.rembrowser.rembrowse.model.AccentColor
import com.rembrowser.rembrowse.model.BookmarkFolder
import com.rembrowser.rembrowse.model.BookmarkFolderIcons
import com.rembrowser.rembrowse.model.BookmarkItem
import com.rembrowser.rembrowse.model.BookmarkShelf
import com.rembrowser.rembrowse.model.BrowserSettings
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.CustomSearchEngine
import com.rembrowser.rembrowse.model.CustomSearchEngines
import com.rembrowser.rembrowse.model.HomePage
import com.rembrowser.rembrowse.model.InterfaceSize
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.model.PageRendering
import com.rembrowser.rembrowse.model.PageZoom
import com.rembrowser.rembrowse.model.ReaderFont
import com.rembrowser.rembrowse.model.ReaderStyle
import com.rembrowser.rembrowse.model.ReaderTheme
import com.rembrowser.rembrowse.model.ReaderWidth
import com.rembrowser.rembrowse.model.PaneNode
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.SearchEngine
import com.rembrowser.rembrowse.model.SplitOrientation
import com.rembrowser.rembrowse.model.SplitRatios
import com.rembrowser.rembrowse.model.TabGroup
import com.rembrowser.rembrowse.model.TabGroupColors
import com.rembrowser.rembrowse.model.TabGroups
import com.rembrowser.rembrowse.model.ThemeMode
import com.rembrowser.rembrowse.model.Workspace
import com.rembrowser.rembrowse.model.WorkspaceIcons
import com.rembrowser.rembrowse.model.WorkspacePanes
import com.rembrowser.rembrowse.model.Workspaces
import com.rembrowser.rembrowse.util.UrlResolver
import org.json.JSONArray
import org.json.JSONObject

/**
 * Stores the browser state as JSON in preferences. It is saved at every page load, so it is
 * turned into JSON on a background thread.
 */
class SharedPrefsBrowserStateRepository(
    private val prefs: SharedPreferences,
    writer: WriteQueue = WriteQueue.forTabs
) : BrowserStateRepository {

    constructor(context: Context, writer: WriteQueue = WriteQueue.forTabs) : this(
        context.getSharedPreferences(PREFS_NAME, Context.MODE_PRIVATE),
        writer
    )

    private val latest = LatestWriter<PersistedBrowserState>(writer) { state ->
        prefs.edit(commit = true) {
            putString(KEY_STATE_JSON, encode(state))
            putString(KEY_SEARCH_ENGINES, encodeSearchEngines(state.settings.customSearchEngines))
        }
    }

    override fun loadState(): PersistedBrowserState {
        // The browser can be opened again in the same process, before the last save was written
        flush()
        val raw = prefs.getString(KEY_STATE_JSON, null) ?: return PersistedBrowserState()
        val state = runCatching { decode(raw) }.getOrElse { PersistedBrowserState() }
        val engines = decodeSearchEngines(prefs.getString(KEY_SEARCH_ENGINES, null))
        return state.copy(
            settings = state.settings.copy(
                customSearchEngines = engines,
                customSearchEngineId = state.settings.customSearchEngineId?.takeIf { id -> engines.any { it.id == id } }
            )
        )
    }

    override fun saveState(state: PersistedBrowserState) = latest.submit(state)

    override fun flush() = latest.flush()

    companion object {
        private const val PREFS_NAME = "rembrowse_state_v1"
        private const val KEY_STATE_JSON = "browser_state_json"

        // The user's own search engines, apart from the state: an older version saves the state
        // without what it doesn't know, and would drop them
        private const val KEY_SEARCH_ENGINES = "search_engines_json"

        /**
         * Saved as the engine's name while one of the user's own is in use. An older version knows
         * no such engine, and so searches with the default.
         */
        private const val CUSTOM_ENGINE_NAME = "CUSTOM"
        private const val KEY_CUSTOM_ENGINE = "customSearchEngine"

        internal fun encodeSearchEngines(engines: List<CustomSearchEngine>): String =
            JSONArray(engines.map { JSONObject().put("id", it.id).put("name", it.name).put("address", it.template) })
                .toString()

        /** The engines saved, without any that no longer pass the check they were added under. */
        internal fun decodeSearchEngines(json: String?): List<CustomSearchEngine> {
            val array = runCatching { JSONArray(json.orEmpty()) }.getOrNull() ?: return emptyList()
            return (0 until array.length()).mapNotNull { index ->
                val obj = array.optJSONObject(index) ?: return@mapNotNull null
                val engine = CustomSearchEngine(obj.optString("id"), obj.optString("name"), obj.optString("address"))
                engine.takeIf {
                    it.id.isNotBlank() && CustomSearchEngines.nameProblem(it.name) == null &&
                        CustomSearchEngines.addressProblem(it.template) == null
                }
            }.distinctBy { it.id }.take(CustomSearchEngines.MAX_ENGINES)
        }

        // v0.02 saved "enhancedPrivacy": true for everyone without asking, and that mode broke
        // Cloudflare-protected sites. The value is stored under a new key so those installs
        // return to the standard level instead of keeping a choice the user never made.
        private const val KEY_ENHANCED_PRIVACY = "enhancedTrackingProtection"
        private const val KEY_THEME_MODE = "themeMode"

        /**
         * The light/dark switch that came before [KEY_THEME_MODE]: read to carry it over, and
         * still written ([legacyDarkThemeSwitch]) for an older build installed over this one.
         */
        private const val KEY_LEGACY_DARK_THEME = "useDarkTheme"

        /**
         * The bookmark folders, and a bookmark's folder: new keys beside the old ones, so
         * a state saved before folders reads as before, and an older version reading this one
         * finds every bookmark where it was, only out of its folder.
         */
        private const val KEY_BOOKMARK_FOLDERS = "bookmarkFolders"
        private const val KEY_BOOKMARK_FOLDER_ID = "folderId"

        /**
         * The tab groups, and a tab's group: new keys too, for the same reason. An older version
         * finds every tab where it was, in no group, and saves them that way.
         */
        private const val KEY_TAB_GROUPS = "tabGroups"
        private const val KEY_TAB_GROUP_ID = "groupId"

        /**
         * The workspaces, and a tab's (or, at the root, the one in front): new keys again, and none
         * of them while there is only the first one, as it was made. An older version finds the tabs
         * of all of them, with the panes of the one in front, and saves them so: they are one
         * workspace then, here too.
         */
        private const val KEY_WORKSPACES = "workspaces"
        private const val KEY_WORKSPACE_ID = "workspaceId"

        /** [BrowserTab.opensLinksBeside], only for a tab that has it on. An older version follows its links as ever. */
        private const val KEY_LINKS_BESIDE = "linksBeside"

        /** [PersistedBrowserState.desktopSiteSetForDevice], in the saved settings. */
        private const val KEY_DESKTOP_SITE_SET_FOR_DEVICE = "desktopSiteSetForDevice"

        /**
         * The old switch as 0.14.0 and older read it, should one of them be installed over this
         * version: Dark and Light as they are, System default as dark, the default those builds
         * had. Not the side the device was on at the last save: that would leave the older build
         * light or dark depending on when the state happened to be saved. This version reads
         * [KEY_THEME_MODE] first, so the switch never changes its own choice.
         */
        internal fun legacyDarkThemeSwitch(mode: ThemeMode): Boolean = mode != ThemeMode.LIGHT

        internal fun encode(state: PersistedBrowserState): String {
            val root = JSONObject()
            root.put("layoutMode", state.layoutMode.name)
            root.put("splitHorizontal", state.splitRatios.horizontal.toDouble())
            root.put("splitVertical", state.splitRatios.vertical.toDouble())
            root.put("activePaneIndex", state.activePaneIndex)

            val tabsArray = JSONArray()
            state.tabs.forEach { tab ->
                tabsArray.put(
                    JSONObject().apply {
                        put("id", tab.id)
                        put("url", tab.url)
                        put("title", tab.title)
                        put("desktopMode", tab.desktopMode)
                        tab.groupId?.let { put(KEY_TAB_GROUP_ID, it) }
                        if (tab.workspaceId != Workspace.FIRST_ID) put(KEY_WORKSPACE_ID, tab.workspaceId)
                        if (tab.opensLinksBeside) put(KEY_LINKS_BESIDE, true)
                    }
                )
            }
            root.put("tabs", tabsArray)

            val groupsArray = JSONArray()
            state.tabGroups.forEach { group ->
                groupsArray.put(
                    JSONObject().apply {
                        put("id", group.id)
                        put("name", group.name)
                        put("color", group.colorKey)
                        put("collapsed", group.isCollapsed)
                    }
                )
            }
            root.put(KEY_TAB_GROUPS, groupsArray)

            val paneIdsArray = JSONArray()
            state.paneTabIds.forEach { paneIdsArray.put(it) }
            root.put("paneTabIds", paneIdsArray)
            state.layout?.let { root.put("layout", encodeLayout(it)) }

            if (state.workspaces != listOf(Workspace.FIRST)) {
                val workspacesArray = JSONArray()
                state.workspaces.forEach { workspace ->
                    workspacesArray.put(
                        JSONObject().apply {
                            put("id", workspace.id)
                            put("name", workspace.name)
                            put("icon", workspace.iconKey)
                            state.otherPanes[workspace.id]?.let { panes ->
                                put("layout", encodeLayout(panes.layout))
                                put("activePaneIndex", panes.activePaneIndex)
                            }
                        }
                    )
                }
                root.put(KEY_WORKSPACES, workspacesArray)
                root.put(KEY_WORKSPACE_ID, state.workspaceId)
            }

            val bookmarksArray = JSONArray()
            state.bookmarks.forEach { bookmark ->
                bookmarksArray.put(
                    JSONObject().apply {
                        put("id", bookmark.id)
                        put("title", bookmark.title)
                        put("url", bookmark.url)
                        put("createdAtMillis", bookmark.createdAtMillis)
                        bookmark.folderId?.let { put(KEY_BOOKMARK_FOLDER_ID, it) }
                    }
                )
            }
            root.put("bookmarks", bookmarksArray)

            val foldersArray = JSONArray()
            state.bookmarkFolders.forEach { folder ->
                foldersArray.put(
                    JSONObject().apply {
                        put("id", folder.id)
                        put("name", folder.name)
                        put("icon", folder.iconKey)
                    }
                )
            }
            root.put(KEY_BOOKMARK_FOLDERS, foldersArray)

            root.put(
                "settings",
                JSONObject().apply {
                    put(KEY_THEME_MODE, state.settings.themeMode.name)
                    put(KEY_LEGACY_DARK_THEME, legacyDarkThemeSwitch(state.settings.themeMode))
                    put("accent", state.settings.accent.name)
                    put("systemColors", state.settings.useSystemColors)
                    val custom = state.settings.customSearchEngineId
                    put("searchEngine", if (custom != null) CUSTOM_ENGINE_NAME else state.settings.searchEngine.name)
                    custom?.let { put(KEY_CUSTOM_ENGINE, it) }
                    put(KEY_ENHANCED_PRIVACY, state.settings.enhancedPrivacy)
                    put("cleanSharedLinks", state.settings.cleanSharedLinks)
                    put("httpsOnly", state.settings.httpsOnly)
                    put("restoreTabsOnStartup", state.settings.restoreTabsOnStartup)
                    put("openNewTabsNextToCurrent", state.settings.openNewTabsNextToCurrent)
                    put("desktopSiteByDefault", state.settings.desktopSiteByDefault)
                    put(KEY_DESKTOP_SITE_SET_FOR_DEVICE, state.desktopSiteSetForDevice)
                    put("askBeforeDownloading", state.settings.askBeforeDownloading)
                    put("keepPagesRunningInBackground", state.settings.keepPagesRunningInBackground)
                    put("keepPlayingInBackground", state.settings.keepPlayingInBackground)
                    put("keepHistory", state.settings.keepHistory)
                    put("pageRendering", state.settings.pageRendering.name)
                    put("swipeNavigation", state.settings.swipeNavigation)
                    put("pullToReload", state.settings.pullToReload)
                    put("continueOnOtherDevices", state.settings.continueOnOtherDevices)
                    put("reverseSwipeDirection", state.settings.reverseSwipeDirection)
                    put("tabRailExpanded", state.settings.tabRailExpanded)
                    // Saved under a new name: the first nightly saved "showHomeButton" as off, its default then,
                    // and the button is on by default now
                    put("homeButtonShown", state.settings.showHomeButton)
                    put("homePage", state.settings.homePage.name)
                    put("customHomePageUrl", state.settings.customHomePageUrl)
                    put("interfaceSize", state.settings.interfaceSize)
                    put("pageZoom", state.settings.pageZoom)
                    put("reader", JSONObject().apply {
                        put("size", state.settings.reader.size)
                        put("font", state.settings.reader.font.name)
                        put("width", state.settings.reader.width.name)
                        put("theme", state.settings.reader.theme.name)
                    })
                    // An array, not an object by site: the order says which were set longest ago
                    put("siteZoom", JSONArray().apply {
                        state.settings.siteZoom.forEach { (site, percent) ->
                            put(JSONObject().put("site", site).put("percent", percent))
                        }
                    })
                }
            )

            return root.toString()
        }

        internal fun decode(json: String): PersistedBrowserState {
            val root = JSONObject(json)
            val layoutMode = LayoutMode.fromNameOrDefault(root.optString("layoutMode", ""))
            val splitRatios = SplitRatios(
                horizontal = root.optDouble("splitHorizontal", 0.5).toFloat(),
                vertical = root.optDouble("splitVertical", 0.5).toFloat()
            ).clamped()
            val activePaneIndex = root.optInt("activePaneIndex", 0).coerceAtLeast(0)

            val tabs = mutableListOf<BrowserTab>()
            val tabsArray = root.optJSONArray("tabs")
            if (tabsArray != null) {
                for (i in 0 until tabsArray.length()) {
                    val obj = tabsArray.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").takeIf { it.isNotBlank() } ?: continue
                    tabs.add(
                        BrowserTab(
                            id = id,
                            url = obj.optString("url", BrowserTab.NEW_TAB_URL),
                            title = obj.optString("title", ""),
                            desktopMode = obj.optBoolean("desktopMode", true),
                            groupId = obj.optString(KEY_TAB_GROUP_ID, "").takeIf { it.isNotBlank() },
                            workspaceId = obj.optString(KEY_WORKSPACE_ID, "").ifBlank { Workspace.FIRST_ID },
                            opensLinksBeside = obj.optBoolean(KEY_LINKS_BESIDE, false)
                        )
                    )
                }
            }

            // Absent before groups. Whatever is wrong with them, every tab is kept (Workspaces.tidied)
            val groups = mutableListOf<TabGroup>()
            val groupsArray = root.optJSONArray(KEY_TAB_GROUPS)
            if (groupsArray != null) {
                for (i in 0 until groupsArray.length()) {
                    val obj = groupsArray.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").takeIf { it.isNotBlank() } ?: continue
                    groups.add(
                        TabGroup(
                            id = id,
                            name = TabGroups.groupName(obj.optString("name", "")),
                            // A colour only a later version knows is kept, and drawn in grey
                            colorKey = obj.optString("color", "").ifBlank { TabGroupColors.DEFAULT },
                            isCollapsed = obj.optBoolean("collapsed", false)
                        )
                    )
                }
            }

            // Absent while there is only the first one
            val workspaces = mutableListOf<Workspace>()
            val otherPanes = mutableMapOf<String, WorkspacePanes>()
            val workspacesArray = root.optJSONArray(KEY_WORKSPACES)
            if (workspacesArray != null) {
                for (i in 0 until workspacesArray.length()) {
                    val obj = workspacesArray.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").takeIf { it.isNotBlank() } ?: continue
                    // An icon only a later version knows is kept, and drawn as the default
                    workspaces.add(Workspace(id, obj.optString("name", ""), obj.optString("icon", "").ifBlank { WorkspaceIcons.DEFAULT }))
                    val layout = obj.optJSONObject("layout")?.let { decodeLayout(it, depth = 0) } ?: continue
                    otherPanes[id] = WorkspacePanes(layout, obj.optInt("activePaneIndex", 0).coerceAtLeast(0))
                }
            }

            val paneTabIds = mutableListOf<String>()
            val paneIdsArray = root.optJSONArray("paneTabIds")
            if (paneIdsArray != null) {
                for (i in 0 until paneIdsArray.length()) {
                    val id = paneIdsArray.optString(i, "")
                    if (id.isNotBlank()) paneTabIds.add(id)
                }
            }

            val bookmarks = mutableListOf<BookmarkItem>()
            val bookmarksArray = root.optJSONArray("bookmarks")
            if (bookmarksArray != null) {
                for (i in 0 until bookmarksArray.length()) {
                    val obj = bookmarksArray.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").takeIf { it.isNotBlank() } ?: continue
                    val url = obj.optString("url", "").takeIf { it.isNotBlank() } ?: continue
                    bookmarks.add(
                        BookmarkItem(
                            id = id,
                            title = obj.optString("title", url),
                            url = url,
                            createdAtMillis = obj.optLong("createdAtMillis", 0L),
                            folderId = obj.optString(KEY_BOOKMARK_FOLDER_ID, "").takeIf { it.isNotBlank() }
                        )
                    )
                }
            }

            // Absent before folders: every bookmark is then loose, as it was
            val folders = mutableListOf<BookmarkFolder>()
            val foldersArray = root.optJSONArray(KEY_BOOKMARK_FOLDERS)
            if (foldersArray != null) {
                for (i in 0 until foldersArray.length()) {
                    val obj = foldersArray.optJSONObject(i) ?: continue
                    val id = obj.optString("id", "").takeIf { it.isNotBlank() } ?: continue
                    if (folders.any { it.id == id }) continue
                    val name = BookmarkShelf.folderName(obj.optString("name", "")) ?: continue
                    folders.add(
                        BookmarkFolder(
                            id = id,
                            name = name,
                            // An icon only a later version knows is kept, and drawn as the plain folder
                            iconKey = obj.optString("icon", "").ifBlank { BookmarkFolderIcons.DEFAULT }
                        )
                    )
                }
            }

            val defaults = BrowserSettings()
            val settingsObj = root.optJSONObject("settings")
            val settings = if (settingsObj == null) {
                defaults
            } else {
                BrowserSettings(
                    themeMode = decodeThemeMode(settingsObj),
                    accent = AccentColor.fromNameOrDefault(settingsObj.optString("accent", "")),
                    useSystemColors = settingsObj.optBoolean("systemColors", defaults.useSystemColors),
                    searchEngine = SearchEngine.fromNameOrDefault(settingsObj.optString("searchEngine", "")),
                    customSearchEngineId = settingsObj.optString(KEY_CUSTOM_ENGINE, "").takeIf {
                        it.isNotBlank() && settingsObj.optString("searchEngine") == CUSTOM_ENGINE_NAME
                    },
                    enhancedPrivacy = settingsObj.optBoolean(KEY_ENHANCED_PRIVACY, defaults.enhancedPrivacy),
                    cleanSharedLinks = settingsObj.optBoolean("cleanSharedLinks", defaults.cleanSharedLinks),
                    httpsOnly = settingsObj.optBoolean("httpsOnly", defaults.httpsOnly),
                    restoreTabsOnStartup = settingsObj.optBoolean("restoreTabsOnStartup", defaults.restoreTabsOnStartup),
                    openNewTabsNextToCurrent = settingsObj.optBoolean(
                        "openNewTabsNextToCurrent",
                        defaults.openNewTabsNextToCurrent
                    ),
                    desktopSiteByDefault = settingsObj.optBoolean("desktopSiteByDefault", defaults.desktopSiteByDefault),
                    askBeforeDownloading = settingsObj.optBoolean("askBeforeDownloading", defaults.askBeforeDownloading),
                    keepPagesRunningInBackground = settingsObj.optBoolean(
                        "keepPagesRunningInBackground",
                        defaults.keepPagesRunningInBackground
                    ),
                    keepPlayingInBackground = settingsObj.optBoolean(
                        "keepPlayingInBackground",
                        defaults.keepPlayingInBackground
                    ),
                    keepHistory = settingsObj.optBoolean("keepHistory", defaults.keepHistory),
                    pageRendering = PageRendering.fromNameOrDefault(settingsObj.optString("pageRendering", "")),
                    swipeNavigation = settingsObj.optBoolean("swipeNavigation", defaults.swipeNavigation),
                    pullToReload = settingsObj.optBoolean("pullToReload", defaults.pullToReload),
                    continueOnOtherDevices = settingsObj.optBoolean("continueOnOtherDevices", defaults.continueOnOtherDevices),
                    reverseSwipeDirection = settingsObj.optBoolean("reverseSwipeDirection", defaults.reverseSwipeDirection),
                    tabRailExpanded = settingsObj.optBoolean("tabRailExpanded", defaults.tabRailExpanded),
                    showHomeButton = settingsObj.optBoolean("homeButtonShown", defaults.showHomeButton),
                    homePage = HomePage.fromNameOrDefault(settingsObj.optString("homePage", "")),
                    // Saved only after it passed the check, but read back through it all the same
                    customHomePageUrl = UrlResolver.homePageAddress(settingsObj.optString("customHomePageUrl", "")).orEmpty(),
                    interfaceSize = InterfaceSize.stepOrNull(settingsObj.optInt("interfaceSize")) ?: defaults.interfaceSize,
                    pageZoom = PageZoom.levelOrNull(settingsObj.optInt("pageZoom")) ?: defaults.pageZoom,
                    siteZoom = decodeSiteZoom(settingsObj.optJSONArray("siteZoom")),
                    reader = decodeReaderStyle(settingsObj.optJSONObject("reader"))
                )
            }

            val saved = PersistedBrowserState(
                layoutMode = layoutMode,
                splitRatios = splitRatios,
                tabs = tabs,
                paneTabIds = paneTabIds,
                activePaneIndex = activePaneIndex,
                // A bookmark whose folder is gone (dropped above, or never saved) is loose again
                bookmarks = BookmarkShelf.withoutStrayFolders(bookmarks, folders),
                bookmarkFolders = folders,
                settings = settings,
                // Absent in states saved before layouts became free-form; unreadable ones are
                // dropped the same way, and the layout is rebuilt from the fields above.
                layout = root.optJSONObject("layout")?.let { decodeLayout(it, depth = 0) },
                desktopSiteSetForDevice = settingsObj?.optBoolean(KEY_DESKTOP_SITE_SET_FOR_DEVICE, false) ?: false,
                tabGroups = groups,
                workspaces = workspaces,
                workspaceId = root.optString(KEY_WORKSPACE_ID, "").ifBlank { Workspace.FIRST_ID },
                otherPanes = otherPanes
            )
            return Workspaces.tidied(saved)
        }

        /** The reader view's look; a part that is missing or makes no sense is the usual one. */
        private fun decodeReaderStyle(saved: JSONObject?): ReaderStyle {
            val usual = ReaderStyle()
            if (saved == null) return usual
            return ReaderStyle(
                size = ReaderStyle.sizeOrNull(saved.optInt("size")) ?: usual.size,
                font = ReaderFont.entries.firstOrNull { it.name == saved.optString("font") } ?: usual.font,
                width = ReaderWidth.entries.firstOrNull { it.name == saved.optString("width") } ?: usual.width,
                theme = ReaderTheme.entries.firstOrNull { it.name == saved.optString("theme") } ?: usual.theme
            )
        }

        /** The zoom of each site; an entry that makes no sense is left out. */
        private fun decodeSiteZoom(saved: JSONArray?): Map<String, Int> = buildMap {
            for (i in 0 until (saved?.length() ?: 0)) {
                val entry = saved?.optJSONObject(i) ?: continue
                val site = entry.optString("site", "").ifBlank { null } ?: continue
                PageZoom.levelOrNull(entry.optInt("percent"))?.let { put(site, it) }
            }
        }

        /**
         * The saved theme. Earlier versions saved a dark theme switch instead, written by every
         * install whether it was touched or not: that choice is kept, so nobody's theme changes
         * on the update. Only saved settings with neither (none at all, or a new install) follow
         * the device.
         */
        internal fun decodeThemeMode(settings: JSONObject): ThemeMode {
            ThemeMode.fromNameOrNull(settings.optString(KEY_THEME_MODE, ""))?.let { return it }
            if (!settings.has(KEY_LEGACY_DARK_THEME)) return ThemeMode.DEFAULT
            return if (settings.optBoolean(KEY_LEGACY_DARK_THEME, true)) ThemeMode.DARK else ThemeMode.LIGHT
        }

        private fun encodeLayout(node: PaneNode): JSONObject = when (node) {
            is PaneNode.Leaf -> JSONObject().put("tab", node.tabId)
            is PaneNode.Split -> JSONObject()
                .put("split", node.orientation.name)
                .put("ratio", node.ratio.toDouble())
                .put("first", encodeLayout(node.first))
                .put("second", encodeLayout(node.second))
        }

        private fun decodeLayout(obj: JSONObject, depth: Int): PaneNode? {
            if (depth > MAX_LAYOUT_DEPTH) return null
            val tabId = obj.optString("tab", "")
            if (tabId.isNotBlank()) return PaneNode.Leaf(tabId)
            val orientation = SplitOrientation.entries.firstOrNull { it.name == obj.optString("split", "") } ?: return null
            val first = obj.optJSONObject("first")?.let { decodeLayout(it, depth + 1) } ?: return null
            val second = obj.optJSONObject("second")?.let { decodeLayout(it, depth + 1) } ?: return null
            return PaneNode.Split(
                orientation = orientation,
                ratio = PaneNode.clampRatio(obj.optDouble("ratio", 0.5).toFloat()),
                first = first,
                second = second
            )
        }

        /** Four panes never nest deeper than this; anything deeper is not a layout we wrote. */
        private const val MAX_LAYOUT_DEPTH = 8
    }
}
