package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.relocation.BringIntoViewRequester
import androidx.compose.foundation.relocation.bringIntoViewRequester
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Cookie
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.FileDownload
import androidx.compose.material.icons.outlined.ErrorOutline
import androidx.compose.material.icons.outlined.History
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.outlined.Key
import androidx.compose.material.icons.outlined.Keyboard
import androidx.compose.material.icons.outlined.Sync
import androidx.compose.material.icons.outlined.Terminal
import androidx.compose.material.icons.outlined.Palette
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material.icons.outlined.Tab
import androidx.compose.material.icons.outlined.Translate
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.LinearWavyProgressIndicator
import androidx.compose.material3.ListItemDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.SegmentedListItem
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.error
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.toggleableState
import androidx.compose.ui.state.ToggleableState
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.LifecycleResumeEffect
import com.rembrowser.rembrowse.PageHandoff
import com.rembrowser.rembrowse.R
import com.rembrowser.rembrowse.data.UpdateChannel
import com.rembrowser.rembrowse.model.AccentColor
import com.rembrowser.rembrowse.model.BrowserSettings
import com.rembrowser.rembrowse.model.CustomSearchEngine
import com.rembrowser.rembrowse.model.CustomSearchEngines
import com.rembrowser.rembrowse.model.DownloadsUiState
import com.rembrowser.rembrowse.model.ExtensionsUiState
import com.rembrowser.rembrowse.model.ClosedTab
import com.rembrowser.rembrowse.model.HistoryEntry
import com.rembrowser.rembrowse.model.HomePage
import com.rembrowser.rembrowse.model.PageRendering
import com.rembrowser.rembrowse.model.SearchEngine
import com.rembrowser.rembrowse.model.SettingsSection
import com.rembrowser.rembrowse.model.SitePermissionEntry
import com.rembrowser.rembrowse.model.ThemeMode
import com.rembrowser.rembrowse.viewmodel.SyncUiState
import com.rembrowser.rembrowse.viewmodel.TerminalUiState
import com.rembrowser.rembrowse.model.UpdateStatus
import com.rembrowser.rembrowse.model.UpdatesUiState
import com.rembrowser.rembrowse.SYSTEM_THEME_DESCRIPTION
import com.rembrowser.rembrowse.ui.theme.tones
import com.rembrowser.rembrowse.util.BrowserShortcut
import com.rembrowser.rembrowse.util.ByteSizes
import com.rembrowser.rembrowse.util.UrlResolver
import com.rembrowser.rembrowse.viewmodel.TranslationUiState
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.util.Locale

/** Settings rows are capped to this width so a label and its switch stay close on wide windows. */
private val ContentMaxWidth = 760.dp

/**
 * From this width the section list stands beside the section instead of above it: a little
 * past where a window stops being compact (600dp), so a medium window's section still gets a
 * readable width beside the list.
 */
private val SectionsBesideMinWidth = 640.dp

private val SettingsSection.icon: ImageVector
    get() = when (this) {
        SettingsSection.APPEARANCE -> Icons.Outlined.Palette
        SettingsSection.SEARCH -> Icons.Outlined.Search
        SettingsSection.TABS -> Icons.Outlined.Tab
        SettingsSection.PRIVACY -> Icons.Outlined.Shield
        SettingsSection.PASSWORDS -> Icons.Outlined.Key
        SettingsSection.SITE_PERMISSIONS -> Icons.Outlined.Tune
        SettingsSection.HISTORY -> Icons.Outlined.History
        SettingsSection.DOWNLOADS -> Icons.Outlined.FileDownload
        SettingsSection.EXTENSIONS -> Icons.Outlined.Extension
        SettingsSection.TRANSLATION -> Icons.Outlined.Translate
        SettingsSection.SHORTCUTS -> Icons.Outlined.Keyboard
        SettingsSection.TERMINAL -> Icons.Outlined.Terminal
        SettingsSection.SYNC -> Icons.Outlined.Sync
        SettingsSection.ABOUT -> Icons.Outlined.Info
    }

/** What the settings page can change. Grouped so the page is not a wall of parameters. */
class SettingsActions(
    val onSetThemeMode: (ThemeMode) -> Unit,
    val onSetAccent: (AccentColor) -> Unit,
    val onSetSearchEngine: (SearchEngine) -> Unit,
    val onSetRestoreTabsOnStartup: (Boolean) -> Unit,
    val onSetOpenNewTabsNextToCurrent: (Boolean) -> Unit,
    val onSetDesktopSiteByDefault: (Boolean) -> Unit,
    val onSetEnhancedPrivacy: (Boolean) -> Unit,
    val onSetAdBlocker: (Boolean) -> Unit,
    val onSetAskBeforeDownloading: (Boolean) -> Unit,
    val onSetKeepPagesRunningInBackground: (Boolean) -> Unit = {},
    val onSetKeepPlayingInBackground: (Boolean) -> Unit = {},
    val onSetKeepHistory: (Boolean) -> Unit = {},
    val onSetPageRendering: (PageRendering) -> Unit = {},
    val onSetInterfaceSize: (Int) -> Unit = {},
    val onSetPageZoom: (Int) -> Unit = {},
    /** Every site goes back to the zoom for all sites. */
    val onForgetSiteZoom: () -> Unit = {},
    val onSetPullToReload: (Boolean) -> Unit = {},
    val onSetContinueOnOtherDevices: (Boolean) -> Unit = {},
    val onSetSwipeNavigation: (Boolean) -> Unit = {},
    val onSetReverseSwipeDirection: (Boolean) -> Unit = {},
    val onSetSystemColors: (Boolean) -> Unit = {},
    val onSetTabRailExpanded: (Boolean) -> Unit = {},
    val onSetShowHomeButton: (Boolean) -> Unit = {},
    val onSetHomePage: (HomePage) -> Unit = {},
    /** Saves a typed custom home page; false when it is not a web address, and nothing is saved. */
    val onSaveCustomHomePage: (String) -> Boolean = { false },
    /** Clears every site's cookies and site data; asked for only after the user confirmed it. */
    val onClearAllSiteData: () -> Unit = {},
    val onSetCustomSearchEngine: (String) -> Unit = {},
    /** Adds (null id) or changes a search engine of the user's own. */
    val onSaveSearchEngine: (id: String?, name: String, address: String) -> Unit = { _, _, _ -> },
    val onRemoveSearchEngine: (String) -> Unit = {},
    val onSetCleanSharedLinks: (Boolean) -> Unit = {},
    val onSetHttpsOnly: (Boolean) -> Unit = {}
)

/** The choice of the browser that other apps' links open in, for About. */
class DefaultBrowserActions(
    /** Whether that is RemBrowse; null where Android offers no choice. */
    val isRemBrowse: () -> Boolean?,
    val onChoose: () -> Unit
)

/**
 * RemBrowse's own settings page, shown inside a tab at `rem://settings/<section>`.
 *
 * Sections are listed on the left (as a chip row on narrow windows) and each has its own
 * address, so a section can be typed into the address bar and the tab reopens on the same
 * section after a restart. Only sections that change real behaviour are listed.
 *
 * The page is drawn entirely by the app: its tab has no engine session, and web content
 * cannot open or navigate to a `rem://` address.
 */
// BringIntoViewRequester is stable from Compose Foundation 1.8; this build is on 1.7.
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun SettingsPage(
    section: SettingsSection,
    onSelectSection: (SettingsSection) -> Unit,
    settings: BrowserSettings,
    versionName: String,
    extensionsState: ExtensionsUiState,
    downloadsState: DownloadsUiState,
    downloadLocation: String,
    canShowDownloadFolder: Boolean,
    actions: SettingsActions,
    extensionActions: ExtensionsPanelActions,
    downloadActions: DownloadsPanelActions,
    modifier: Modifier = Modifier,
    history: List<HistoryEntry> = emptyList(),
    historyActions: HistoryActions = HistoryActions(onOpen = {}, onRemove = {}, onClear = {}),
    closedTabs: List<ClosedTab> = emptyList(),
    /** The app's own updates, for About; null leaves the update controls out. */
    updates: UpdatesUiState? = null,
    updateActions: UpdateActions? = null,
    /** For About too; null leaves the default browser out. */
    defaultBrowser: DefaultBrowserActions? = null,
    /** Saved hosts and keys, for Terminal; null leaves the section empty. */
    terminal: TerminalUiState? = null,
    terminalActions: TerminalSettingsActions? = null,
    /** The user's other devices, for Sync; null leaves the section empty. */
    sync: SyncUiState? = null,
    syncActions: SyncActions = SyncActions(),
    /** For Translation; null leaves the section empty. */
    translation: TranslationUiState? = null,
    translationActions: TranslationActions = TranslationActions(),
    /** The remembered site permission decisions, for Site permissions. */
    sitePermissions: List<SitePermissionEntry> = emptyList(),
    sitePermissionActions: SitePermissionActions = SitePermissionActions(),
    /** The whole of Passwords; null leaves the section empty. */
    passwords: (@Composable () -> Unit)? = null
) {
    val colors = MaterialTheme.colorScheme

    // A Surface, not a plain box: it also sets the text colour for everything on the page.
    // Without it, unstyled text falls back to black and vanishes on the dark theme.
    Surface(
        modifier = modifier.testTag("settings_page"),
        color = colors.surfaceContainerLowest,
        contentColor = colors.onSurface
    ) {
    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val wide = maxWidth >= SectionsBesideMinWidth

        // The body takes the remaining space; its content is capped to a readable width inside
        // it. (A cap on the weighted element itself would be ignored.)
        val body: @Composable (Modifier) -> Unit = { bodyModifier ->
            Box(modifier = bodyModifier.fillMaxHeight()) {
            if (section == SettingsSection.EXTENSIONS) {
                // The extension lists scroll on their own, so this section gets a fixed height
                // instead of sitting inside the page's scroll container.
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .widthIn(max = ContentMaxWidth)
                        .padding(start = 24.dp, end = 24.dp, top = 20.dp)
                ) {
                    SectionHeader(
                        title = section.label,
                        subtitle = "Add-ons from Firefox Add-ons (addons.mozilla.org) run here as they do in Firefox."
                    )
                    ExtensionsPanel(
                        uiState = extensionsState,
                        actions = extensionActions,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else if (section == SettingsSection.HISTORY) {
                // The history list scrolls on its own, like the extension lists
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .widthIn(max = ContentMaxWidth)
                        .padding(start = 24.dp, end = 24.dp, top = 20.dp)
                ) {
                    SectionHeader(title = section.label, subtitle = null)
                    SwitchRow(
                        title = "Keep browsing history",
                        description = "Lists the web pages you open, newest first. Turning this off stops recording " +
                            "and keeps what is already here.",
                        checked = settings.keepHistory,
                        onCheckedChange = actions.onSetKeepHistory,
                        testTag = "setting_keep_history"
                    )
                    Spacer(modifier = Modifier.height(24.dp))
                    HistoryPanel(
                        entries = history,
                        keepHistory = settings.keepHistory,
                        actions = historyActions,
                        closedTabs = closedTabs,
                        modifier = Modifier.weight(1f)
                    )
                }
            } else {
                val scroll = rememberHeldScroll()
                Column(
                    modifier = Modifier
                        .fillMaxHeight()
                        .then(scroll.page)
                        .widthIn(max = ContentMaxWidth)
                        .padding(horizontal = 24.dp, vertical = 20.dp)
                ) {
                    SectionHeader(
                        title = section.label,
                        subtitle = if (section == SettingsSection.SITE_PERMISSIONS) SitePermissionsSubtitle else null
                    )
                    when (section) {
                        SettingsSection.APPEARANCE -> AppearanceSection(
                            settings = settings,
                            onSetThemeMode = actions.onSetThemeMode,
                            onSetAccent = actions.onSetAccent,
                            onSetSystemColors = actions.onSetSystemColors,
                            onSetPageRendering = actions.onSetPageRendering,
                            onSetInterfaceSize = actions.onSetInterfaceSize,
                            interfaceSizeModifier = scroll.hold,
                            onSetPageZoom = actions.onSetPageZoom,
                            onForgetSiteZoom = actions.onForgetSiteZoom
                        )
                        SettingsSection.SEARCH -> SearchSection(settings = settings, actions = actions)
                        SettingsSection.TABS -> TabsSection(settings = settings, actions = actions)
                        SettingsSection.DOWNLOADS -> DownloadsSection(
                            askBeforeDownloading = settings.askBeforeDownloading,
                            onSetAskBeforeDownloading = actions.onSetAskBeforeDownloading,
                            downloadsState = downloadsState,
                            downloadLocation = downloadLocation,
                            canShowDownloadFolder = canShowDownloadFolder,
                            downloadActions = downloadActions
                        )
                        SettingsSection.PRIVACY -> PrivacySection(
                            settings = settings,
                            adBlockerOn = extensionsState.isAdBlockerOn,
                            adBlockerBusy = extensionsState.isInstallingAdBlocker,
                            adBlockerError = extensionsState.adBlockerError,
                            onSetAdBlocker = actions.onSetAdBlocker,
                            onSetEnhancedPrivacy = actions.onSetEnhancedPrivacy,
                            onSetCleanSharedLinks = actions.onSetCleanSharedLinks,
                            onSetHttpsOnly = actions.onSetHttpsOnly,
                            onClearAllSiteData = actions.onClearAllSiteData
                        )
                        SettingsSection.PASSWORDS -> passwords?.invoke()
                        SettingsSection.SITE_PERMISSIONS -> SitePermissionsSection(
                            entries = sitePermissions,
                            actions = sitePermissionActions
                        )
                        SettingsSection.ABOUT -> AboutSection(versionName, updates, updateActions, defaultBrowser)
                        SettingsSection.TERMINAL -> if (terminal != null && terminalActions != null) {
                            TerminalSettingsSection(state = terminal, actions = terminalActions)
                        }
                        SettingsSection.SYNC -> if (sync != null) SyncSettingsSection(state = sync, actions = syncActions)
                        SettingsSection.TRANSLATION -> if (translation != null) {
                            TranslationSettingsSection(state = translation, actions = translationActions)
                        }
                        SettingsSection.SHORTCUTS -> ShortcutSettingsSection()
                        SettingsSection.EXTENSIONS, SettingsSection.HISTORY -> Unit
                    }
                }
            }
            }
        }

        SettingsFrame(beside = wide, page = { body(Modifier) }) {
        if (wide) {
            Row {
                Column(
                    modifier = Modifier
                        .width(232.dp)
                        .fillMaxHeight()
                        .background(colors.surfaceContainerLow)
                        .verticalScroll(rememberScrollState())
                        .padding(12.dp)
                        .selectableGroup(),
                    verticalArrangement = Arrangement.spacedBy(2.dp)
                ) {
                    Text(
                        text = "Settings",
                        style = MaterialTheme.typography.titleLarge,
                        modifier = Modifier
                            .padding(start = 12.dp, top = 8.dp, bottom = 16.dp)
                            .semantics { heading() }
                    )
                    SettingsSection.entries.forEach { item ->
                        SectionNavItem(
                            section = item,
                            selected = item == section,
                            onClick = { onSelectSection(item) },
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
                VerticalHairline()
            }
        } else {
            Column {
                Row(
                    modifier = Modifier
                        .horizontalScroll(rememberScrollState())
                        .padding(horizontal = 12.dp, vertical = 8.dp)
                        .selectableGroup(),
                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                ) {
                    SettingsSection.entries.forEach { item ->
                        val selected = item == section
                        // The row scrolls, so the open section's chip is brought into view:
                        // opening Extensions directly must not leave its chip off screen.
                        val bringIntoView = remember { BringIntoViewRequester() }
                        LaunchedEffect(selected) {
                            if (selected) bringIntoView.bringIntoView()
                        }
                        SectionNavItem(
                            section = item,
                            selected = selected,
                            onClick = { onSelectSection(item) },
                            modifier = Modifier.bringIntoViewRequester(bringIntoView)
                        )
                    }
                }
                HorizontalDivider(color = colors.outlineVariant)
            }
        }
        }
    }
    }
}

/** The title of a group of settings ("Theme color"), marked as a heading for screen readers. */
@Composable
internal fun GroupTitle(text: String, modifier: Modifier = Modifier) {
    Text(text = text, style = MaterialTheme.typography.titleSmall, modifier = modifier.semantics { heading() })
}

@Composable
private fun SectionHeader(title: String, subtitle: String?) {
    Text(text = title, style = MaterialTheme.typography.headlineSmall, modifier = Modifier.semantics { heading() })
    if (subtitle != null) {
        Text(
            text = subtitle,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(top = 4.dp)
        )
    }
    Spacer(modifier = Modifier.height(16.dp))
}

@Composable
internal fun SearchSection(settings: BrowserSettings, actions: SettingsActions) {
    val colors = MaterialTheme.colorScheme
    val own = settings.customSearchEngines
    val chosenOwn = settings.customSearchEngine
    val count = SearchEngine.entries.size + own.size
    // The engine being changed, or an empty one being added
    var editing by remember { mutableStateOf<CustomSearchEngine?>(null) }
    GroupTitle("Search engine")
    Text(
        text = "Used when you type words, rather than an address, into the address bar or the command palette.",
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurfaceVariant,
        modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
    )
    SettingsRows(choices = true) {
        SearchEngine.entries.forEachIndexed { index, engine ->
            RadioRow(
                title = engine.label,
                description = null,
                selected = chosenOwn == null && engine == settings.searchEngine,
                onClick = { actions.onSetSearchEngine(engine) },
                testTag = "search_engine_${engine.name.lowercase()}",
                place = RowPlace(index, count)
            )
        }
        own.forEachIndexed { index, engine ->
            CustomSearchEngineRow(
                engine = engine,
                selected = engine.id == chosenOwn?.id,
                onSelect = { actions.onSetCustomSearchEngine(engine.id) },
                onEdit = { editing = engine },
                onRemove = { actions.onRemoveSearchEngine(engine.id) },
                place = RowPlace(SearchEngine.entries.size + index, count)
            )
        }
    }
    if (own.size < CustomSearchEngines.MAX_ENGINES) {
        Spacer(modifier = Modifier.height(12.dp))
        AddSearchEngineButton(onClick = { editing = CustomSearchEngine("", "", "") })
    }
    editing?.let { engine ->
        SearchEngineDialog(
            engine = engine,
            onSave = { name, address ->
                actions.onSaveSearchEngine(engine.id.ifEmpty { null }, name, address)
                editing = null
            },
            onDismiss = { editing = null }
        )
    }
}

@Composable
private fun TabsSection(settings: BrowserSettings, actions: SettingsActions) {
    GroupTitle("When RemBrowse starts")
    Spacer(modifier = Modifier.height(8.dp))
    SettingsRows(choices = true) {
        RadioRow(
            title = "Continue where you left off",
            description = "Reopens the tabs and the layout you had last time.",
            selected = settings.restoreTabsOnStartup,
            onClick = { actions.onSetRestoreTabsOnStartup(true) },
            testTag = "setting_startup_restore",
            place = RowPlace(0, 2)
        )
        RadioRow(
            title = "Open a new tab",
            description = "Last time's tabs are closed. Bookmarks and settings are kept.",
            selected = !settings.restoreTabsOnStartup,
            onClick = { actions.onSetRestoreTabsOnStartup(false) },
            testTag = "setting_startup_new_tab",
            place = RowPlace(1, 2)
        )
    }
    Spacer(modifier = Modifier.height(24.dp))

    GroupTitle("Open new tabs")
    Spacer(modifier = Modifier.height(8.dp))
    SettingsRows(choices = true) {
        RadioRow(
            title = "At the end of the tab list",
            description = null,
            selected = !settings.openNewTabsNextToCurrent,
            onClick = { actions.onSetOpenNewTabsNextToCurrent(false) },
            testTag = "setting_new_tab_end",
            place = RowPlace(0, 2)
        )
        RadioRow(
            title = "Next to the current tab",
            description = null,
            selected = settings.openNewTabsNextToCurrent,
            onClick = { actions.onSetOpenNewTabsNextToCurrent(true) },
            testTag = "setting_new_tab_next",
            place = RowPlace(1, 2)
        )
    }
    Spacer(modifier = Modifier.height(24.dp))

    // The pages, the touchscreen and the touchpad: switches, one group
    val switches = if (settings.swipeNavigation) 4 else 3
    SettingsRows {
        SwitchRow(
            title = "Ask for desktop sites",
            description = "New tabs ask websites for their desktop version rather than the mobile one. " +
                "To change it for one tab, use More → Page tools → Desktop site.",
            checked = settings.desktopSiteByDefault,
            onCheckedChange = actions.onSetDesktopSiteByDefault,
            testTag = "setting_desktop_default",
            place = RowPlace(0, switches)
        )
        SwitchRow(
            title = "Pull down to reload",
            description = "On a touchscreen, pull a page down from its top and let go to load it again.",
            checked = settings.pullToReload,
            onCheckedChange = actions.onSetPullToReload,
            testTag = "setting_pull_to_reload",
            place = RowPlace(1, switches)
        )
        SwitchRow(
            title = "Swipe with two fingers to go back",
            description = "On a touchpad, swipe right with two fingers to go back and left to go forward. " +
                "Pages that scroll sideways keep the swipe until they reach their edge.",
            checked = settings.swipeNavigation,
            onCheckedChange = actions.onSetSwipeNavigation,
            testTag = "setting_swipe_navigation",
            place = RowPlace(2, switches)
        )
        if (settings.swipeNavigation) {
            SwitchRow(
                title = "Swipe the other way",
                description = "Swipe left to go back and right to go forward. RemBrowse already follows the " +
                    "touchpad's Reverse scrolling setting; use this if swipes still go the wrong way.",
                checked = settings.reverseSwipeDirection,
                onCheckedChange = actions.onSetReverseSwipeDirection,
                testTag = "setting_reverse_swipe",
                place = RowPlace(3, switches)
            )
        }
    }
    Spacer(modifier = Modifier.height(24.dp))

    if (PageHandoff.isSupported) {
        GroupTitle("On your other devices")
        Spacer(modifier = Modifier.height(8.dp))
        SwitchRow(
            title = "Offer the page in front",
            description = "Android shows it on your other devices nearby, such as in your laptop's taskbar for a " +
                "page on your phone, to go on there. It needs Android 17 and \"Continue activity\" in Android's " +
                "settings on both.",
            checked = settings.continueOnOtherDevices,
            onCheckedChange = actions.onSetContinueOnOtherDevices,
            testTag = "setting_continue_elsewhere"
        )
        Spacer(modifier = Modifier.height(24.dp))
    }

    GroupTitle("In the background")
    Spacer(modifier = Modifier.height(8.dp))
    SettingsRows {
        SwitchRow(
            title = "Keep playing in the background",
            description = "Music and videos go on while you use other apps, with controls in your notifications " +
                "and on the lock screen.",
            checked = settings.keepPlayingInBackground,
            onCheckedChange = actions.onSetKeepPlayingInBackground,
            testTag = "setting_keep_playing",
            place = RowPlace(0, 2)
        )
        SwitchRow(
            title = "Keep pages running in the background",
            description = "Pages on screen keep running while you use other apps. Uses more battery.",
            checked = settings.keepPagesRunningInBackground,
            onCheckedChange = actions.onSetKeepPagesRunningInBackground,
            testTag = "setting_keep_pages_running",
            place = RowPlace(1, 2)
        )
    }
    Spacer(modifier = Modifier.height(24.dp))

    GroupTitle("Tab rail")
    Spacer(modifier = Modifier.height(8.dp))
    SwitchRow(
        title = "Show tab titles",
        description = "On a wide window, such as a laptop's, the tab rail is wider, with each tab's title " +
            "beside its icon, and the page moves over to make room. On a narrower window, the menu button " +
            "at the top of the rail shows the titles over the page instead.",
        checked = settings.tabRailExpanded,
        onCheckedChange = actions.onSetTabRailExpanded,
        testTag = "setting_tab_rail_expanded"
    )
    Spacer(modifier = Modifier.height(24.dp))
    HomeButtonGroup(settings = settings, actions = actions)
}

@Composable
private fun DownloadsSection(
    askBeforeDownloading: Boolean,
    onSetAskBeforeDownloading: (Boolean) -> Unit,
    downloadsState: DownloadsUiState,
    downloadLocation: String,
    canShowDownloadFolder: Boolean,
    downloadActions: DownloadsPanelActions
) {
    SwitchRow(
        title = "Ask before downloading",
        description = "Shows the file's name, size and the site it comes from, and waits for your OK. " +
            "When this is off, files are saved as soon as a page offers them.",
        checked = askBeforeDownloading,
        onCheckedChange = onSetAskBeforeDownloading,
        testTag = "setting_ask_before_download"
    )
    Spacer(modifier = Modifier.height(24.dp))
    DownloadsPanel(
        uiState = downloadsState,
        locationLabel = downloadLocation,
        actions = downloadActions,
        showOpenFolder = canShowDownloadFolder
    )
}

/**
 * Where a row sits in a group of settings that go together, for Material 3 Expressive's segmented
 * list: the first is rounded at the top, the last at the bottom, the ones between barely.
 */
internal data class RowPlace(val index: Int, val count: Int) {
    companion object {
        val Alone = RowPlace(0, 1)
    }
}

/**
 * A group of settings rows ([SwitchRow], [RadioRow]), Material 3 Expressive's segmented list:
 * each row its own rounded container, 2dp apart. [choices] makes it one radio group.
 */
@Composable
internal fun SettingsRows(
    modifier: Modifier = Modifier,
    choices: Boolean = false,
    content: @Composable ColumnScope.() -> Unit
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .then(if (choices) Modifier.selectableGroup() else Modifier),
        verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap),
        content = content
    )
}

/**
 * The segmented list's colours on the settings page: the rows a step off the page
 * (surfaceContainer on surfaceContainerLowest, which in the light theme is white like Material's
 * own row colour), the chosen one in secondaryContainer as Material has it.
 */
@Composable
internal fun settingsRowColors() = ListItemDefaults.segmentedColors(
    containerColor = MaterialTheme.colorScheme.surfaceContainer
)

/**
 * One choice in a group: a segmented list item with a radio button, the whole row the touch
 * target. The chosen row is filled and rounder, besides its radio button.
 */
@Composable
internal fun RadioRow(
    title: String,
    description: String?,
    selected: Boolean,
    onClick: () -> Unit,
    testTag: String,
    place: RowPlace = RowPlace.Alone,
    /** Buttons of the row's own, after its words. */
    trailing: (@Composable () -> Unit)? = null
) {
    SegmentedListItem(
        selected = selected,
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = place.index, count = place.count),
        modifier = Modifier.testTag(testTag),
        leadingContent = { RadioButton(selected = selected, onClick = null) },
        supportingContent = description?.let { { Text(it) } },
        trailingContent = trailing,
        colors = settingsRowColors()
    ) {
        Text(title)
    }
}

@Composable
private fun SectionNavItem(
    section: SettingsSection,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    val content = if (selected) colors.onPrimaryContainer else colors.onSurfaceVariant
    Row(
        modifier = modifier
            .heightIn(min = 48.dp)
            // Outside its border, which is the accent on the section shown (see keyboardFocusRing)
            .keyboardFocusRing(MaterialTheme.shapes.small)
            .clip(MaterialTheme.shapes.small)
            .background(if (selected) colors.primaryContainer else Color.Transparent)
            .border(1.dp, if (selected) colors.primary else Color.Transparent, MaterialTheme.shapes.small)
            .selectable(
                selected = selected,
                interactionSource = null,
                indication = ringOutsideRipple(),
                role = Role.Tab,
                onClick = onClick
            )
            .testTag("settings_section_${section.path}")
            .padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = section.icon,
            contentDescription = null,
            tint = content,
            modifier = Modifier.size(20.dp)
        )
        Spacer(modifier = Modifier.width(12.dp))
        Text(text = section.label, style = MaterialTheme.typography.labelLarge, color = content)
    }
}

@Composable
private fun AppearanceSection(
    settings: BrowserSettings,
    onSetThemeMode: (ThemeMode) -> Unit,
    onSetAccent: (AccentColor) -> Unit,
    onSetSystemColors: (Boolean) -> Unit,
    onSetPageRendering: (PageRendering) -> Unit,
    onSetInterfaceSize: (Int) -> Unit,
    interfaceSizeModifier: Modifier,
    onSetPageZoom: (Int) -> Unit,
    onForgetSiteZoom: () -> Unit
) {
    val colors = MaterialTheme.colorScheme
    GroupTitle("Theme")
    Spacer(modifier = Modifier.height(12.dp))
    // Three choices, one on: a connected button group. It keeps the tag of the dark theme switch
    // it replaced.
    ConnectedChoiceGroup(
        options = ThemeMode.entries,
        selected = settings.themeMode,
        onSelect = onSetThemeMode,
        label = { it.label },
        testTag = { "theme_${it.name.lowercase()}" },
        modifier = Modifier.testTag("setting_dark_theme")
    )
    // What System means here
    Text(
        text = SYSTEM_THEME_DESCRIPTION,
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurfaceVariant,
        modifier = Modifier.padding(top = 8.dp)
    )
    Spacer(modifier = Modifier.height(24.dp))

    GroupTitle("Theme color")
    // The accents stay chosen while the wallpaper's colours are used, for when they are turned off
    val accentsInUse = !settings.useSystemColors
    Spacer(modifier = Modifier.height(8.dp))
    SwitchRow(
        title = "Use system colors",
        description = "Takes its colors from your wallpaper (Material You). The theme color below " +
            "comes back when this is off.",
        checked = settings.useSystemColors,
        onCheckedChange = onSetSystemColors,
        testTag = "setting_system_colors"
    )
    Spacer(modifier = Modifier.height(8.dp))
    Row(
        modifier = Modifier
            .horizontalScroll(rememberScrollState())
            .selectableGroup(),
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        AccentColor.entries.forEach { accent ->
            val selected = accent == settings.accent
            Box(
                modifier = Modifier
                    .minimumInteractiveComponentSize()
                    .size(40.dp)
                    .keyboardFocusRing(CircleShape)
                    .clip(CircleShape)
                    .selectable(
                        selected = selected,
                        interactionSource = null,
                        // The ring is keyboardFocusRing's, outside the swatch (see below)
                        indication = ringOutsideRipple(),
                        enabled = accentsInUse,
                        role = Role.RadioButton,
                        onClick = { onSetAccent(accent) }
                    )
                    // Material's disabled emphasis
                    .alpha(if (accentsInUse) 1f else 0.38f)
                    .semantics { contentDescription = accent.label }
                    .testTag("accent_${accent.name.lowercase()}"),
                contentAlignment = Alignment.Center
            ) {
                // The selected swatch gets a ring, so the choice does not rely on hue alone. The
                // keyboard's ring stays outside it (keyboardFocusRing): Material's inset ring would
                // sit on this one and hide which swatch is chosen.
                if (selected) {
                    Box(
                        modifier = Modifier
                            .size(40.dp)
                            .border(2.dp, colors.onSurface, CircleShape)
                    )
                }
                Box(
                    modifier = Modifier
                        .size(28.dp)
                        .clip(CircleShape)
                        .background(accent.tones().swatch)
                )
            }
        }
    }
    Spacer(modifier = Modifier.height(24.dp))

    GroupTitle("Interface size")
    Text(
        text = "How large RemBrowse's toolbar, tabs, menus and settings are shown. Web pages stay as " +
            "they are; for them there is Page zoom.",
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurfaceVariant,
        modifier = Modifier.padding(top = 2.dp, bottom = 12.dp)
    )
    InterfaceSizeChoice(chosen = settings.interfaceSize, onChange = onSetInterfaceSize, modifier = interfaceSizeModifier)
    Spacer(modifier = Modifier.height(24.dp))

    GroupTitle("Page zoom")
    Text(
        text = "How large web pages are shown. To change one site only, use Zoom in the More menu; " +
            "RemBrowse remembers it.",
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurfaceVariant,
        modifier = Modifier.padding(top = 2.dp)
    )
    DefaultZoomRow(percent = settings.pageZoom, onChange = onSetPageZoom)
    if (settings.siteZoom.isNotEmpty()) {
        val count = settings.siteZoom.size
        TextButton(onClick = onForgetSiteZoom, modifier = Modifier.testTag("forget_site_zoom")) {
            Text(if (count == 1) "Reset the zoom of 1 site" else "Reset the zoom of $count sites")
        }
    }
    Spacer(modifier = Modifier.height(24.dp))

    GroupTitle("Page rendering")
    Text(
        text = "How web pages are put on the screen. Try another choice if scrolling stutters; " +
            "pages that are open switch at once.",
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurfaceVariant,
        modifier = Modifier.padding(top = 2.dp, bottom = 8.dp)
    )
    SettingsRows(choices = true) {
        PageRendering.entries.forEachIndexed { index, rendering ->
            RadioRow(
                title = rendering.label,
                description = rendering.description,
                selected = rendering == settings.pageRendering,
                onClick = { onSetPageRendering(rendering) },
                testTag = "page_rendering_${rendering.name.lowercase()}",
                place = RowPlace(index, PageRendering.entries.size)
            )
        }
    }
}

/**
 * The toolbar's optional Home button and, while it is on, where it goes: one tile, the switch
 * on top and the choice of page beneath it. A custom address is typed under the tile.
 */
@Composable
private fun HomeButtonGroup(settings: BrowserSettings, actions: SettingsActions) {
    val on = settings.showHomeButton
    val rows = if (on) 3 else 1
    val homeKeys = shortcutText(BrowserShortcut.HOME)
    GroupTitle("Home button")
    Spacer(modifier = Modifier.height(8.dp))
    SettingsRows {
        SwitchRow(
            title = "Show home button",
            description = "A Home button beside Reload" + if (homeKeys == null) "" else ". $homeKeys works either way",
            checked = on,
            onCheckedChange = actions.onSetShowHomeButton,
            testTag = "setting_show_home_button",
            leadingIcon = Icons.Outlined.Home,
            place = RowPlace(0, rows)
        )
        if (on) {
            Column(
                modifier = Modifier.selectableGroup(),
                verticalArrangement = Arrangement.spacedBy(ListItemDefaults.SegmentedGap)
            ) {
                Text(
                    text = "Home page",
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier
                        .padding(start = 16.dp, top = 8.dp, bottom = 4.dp)
                        .semantics { heading() }
                )
                RadioRow(
                    title = "Start page",
                    description = "RemBrowse's clock and new tab page",
                    selected = settings.homePage == HomePage.START_PAGE,
                    onClick = { actions.onSetHomePage(HomePage.START_PAGE) },
                    testTag = "setting_home_start_page",
                    place = RowPlace(1, rows)
                )
                RadioRow(
                    title = "Custom address",
                    description = null,
                    selected = settings.homePage == HomePage.CUSTOM,
                    onClick = { actions.onSetHomePage(HomePage.CUSTOM) },
                    testTag = "setting_home_custom",
                    place = RowPlace(2, rows)
                )
            }
        }
    }
    if (on && settings.homePage == HomePage.CUSTOM) {
        Spacer(modifier = Modifier.height(12.dp))
        CustomHomePageField(saved = settings.customHomePageUrl, onSave = actions.onSaveCustomHomePage)
    }
}

/**
 * The custom home page's address, saved with Save or Enter. What was typed is checked as the
 * address bar reads it ([UrlResolver.homePageAddress]); anything
 * that is not a web address is kept out, with the reason under the field.
 */
private const val InvalidHomePageMessage = "Enter a web address, like example.com. The last good one is kept."

@Composable
private fun CustomHomePageField(saved: String, onSave: (String) -> Boolean) {
    // Starts from the saved address, and again whenever another one is saved
    var text by remember(saved) { mutableStateOf(saved) }
    var error by remember(saved) { mutableStateOf<String?>(null) }
    val save = {
        error = if (text.isNotBlank() && onSave(text)) {
            // Shown as it was saved: example.com becomes https://example.com
            text = UrlResolver.homePageAddress(text) ?: text
            null
        } else {
            // Blank or not a web address: nothing is saved, the last good one stays
            InvalidHomePageMessage
        }
    }
    val unsaved = text.trim() != saved
    Row(verticalAlignment = Alignment.Top) {
        OutlinedTextField(
            value = text,
            onValueChange = {
                text = it
                error = null
            },
            label = { Text("Home page address") },
            placeholder = { Text("example.com") },
            singleLine = true,
            isError = error != null,
            supportingText = {
                Text(
                    text = error ?: when {
                        saved.isBlank() -> "Until an address is saved, Home opens the start page."
                        unsaved -> "Press Save to use this address. Saved now: $saved"
                        else -> "Saved as $saved"
                    },
                    modifier = Modifier
                        .semantics { liveRegion = LiveRegionMode.Polite }
                        .testTag("home_page_message")
                )
            },
            trailingIcon = error?.let {
                { Icon(Icons.Outlined.ErrorOutline, contentDescription = null) }
            },
            keyboardOptions = KeyboardOptions(
                keyboardType = KeyboardType.Uri,
                imeAction = ImeAction.Done,
                autoCorrectEnabled = false
            ),
            keyboardActions = KeyboardActions(onDone = { save() }),
            modifier = Modifier
                .weight(1f)
                // Read out with the field, not only as "invalid input"
                .semantics { error?.let { error(it) } }
                .testTag("home_page_field")
        )
        Spacer(modifier = Modifier.width(8.dp))
        // Level with the field's box (Material's label sits 8dp above it)
        PrimaryDialogButton(
            label = "Save",
            enabled = unsaved || saved.isBlank(),
            onClick = save,
            modifier = Modifier
                .padding(top = 12.dp)
                .heightIn(min = 48.dp)
                .testTag("home_page_save")
        )
    }
}

@Composable
private fun PrivacySection(
    settings: BrowserSettings,
    adBlockerOn: Boolean,
    adBlockerBusy: Boolean,
    adBlockerError: String?,
    onSetAdBlocker: (Boolean) -> Unit,
    onSetEnhancedPrivacy: (Boolean) -> Unit,
    onSetCleanSharedLinks: (Boolean) -> Unit,
    onSetHttpsOnly: (Boolean) -> Unit,
    onClearAllSiteData: () -> Unit
) {
    var confirmClear by remember { mutableStateOf(false) }
    SettingsRows {
        SwitchRow(
            title = "Block ads and trackers",
            description = when {
                adBlockerBusy -> "Installing uBlock Origin…"
                adBlockerError != null -> adBlockerError
                else -> "Uses the uBlock Origin extension from addons.mozilla.org. To filter pages " +
                    "it can read and change the sites you visit. Manage or remove it under Extensions."
            },
            checked = adBlockerOn,
            onCheckedChange = onSetAdBlocker,
            testTag = "setting_ad_blocker",
            enabled = !adBlockerBusy,
            isError = adBlockerError != null && !adBlockerBusy,
            place = RowPlace(0, 4)
        )
        SwitchRow(
            title = "Enhanced privacy (restricts tracking)",
            description = "Also blocks known fingerprinters, cryptominers and email trackers, and clears " +
                "cookies left by redirect trackers. Standard tracking protection stays on either way. " +
                "Turn this off if a site stops working.",
            checked = settings.enhancedPrivacy,
            onCheckedChange = onSetEnhancedPrivacy,
            testTag = "setting_enhanced_privacy",
            place = RowPlace(1, 4)
        )
        SwitchRow(
            title = "Remove tracking parts from shared links",
            description = "Share leaves off the parts of an address that only say where a click came from.",
            checked = settings.cleanSharedLinks,
            onCheckedChange = onSetCleanSharedLinks,
            testTag = "setting_clean_shared_links",
            place = RowPlace(2, 4)
        )
        SwitchRow(
            title = "Use secure connections only",
            description = "Asks before opening a site that has no https. Servers on your own network " +
                "keep working.",
            checked = settings.httpsOnly,
            onCheckedChange = onSetHttpsOnly,
            testTag = "setting_https_only",
            place = RowPlace(3, 4)
        )
    }
    // An action, not a setting, so a group of its own under the switches. Every site at once
    // signs the user out of all of them, so it is confirmed first; one site is cleared from More.
    Spacer(modifier = Modifier.height(24.dp))
    ActionRow(
        title = "Clear cookies and site data",
        description = "Signs you out of sites. Keeps history, bookmarks, SSH hosts and extensions.",
        icon = Icons.Outlined.Cookie,
        onClick = { confirmClear = true },
        testTag = "setting_clear_site_data"
    )
    if (confirmClear) {
        ClearAllSiteDataDialog(
            onConfirm = {
                confirmClear = false
                onClearAllSiteData()
            },
            onDismiss = { confirmClear = false }
        )
    }
}

/**
 * Asks before clearing every site's cookies and site data: what it does to the user (signed out
 * everywhere), what it leaves alone, and Clear in the error colours, since it can't be undone.
 */
@Composable
internal fun ClearAllSiteDataDialog(onConfirm: () -> Unit, onDismiss: () -> Unit) {
    val colors = MaterialTheme.colorScheme
    AlertDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier
            .widthIn(max = ConfirmDialogMaxWidth)
            .testTag("clear_site_data_dialog"),
        icon = { Icon(Icons.Outlined.Cookie, contentDescription = null) },
        title = { Text("Clear cookies and site data?") },
        text = {
            Text(
                text = "This signs you out of sites and removes what they saved on this device. " +
                    "Your history, bookmarks, saved passwords, SSH hosts and extensions stay as they are.",
                color = colors.onSurfaceVariant
            )
        },
        confirmButton = {
            // Filled, as a dialog's one main action is here (PrimaryDialogButton), but in the error
            // colours: the accent can be red too, and Cancel takes the accent
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = colors.error, contentColor = colors.onError),
                modifier = Modifier.testTag("clear_site_data_confirm")
            ) {
                Text("Clear")
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, modifier = Modifier.testTag("clear_site_data_cancel")) { Text("Cancel") }
        }
    )
}

/**
 * Material's narrowest dialog width, so a short confirmation keeps its text to about 50
 * characters a line instead of stretching to the 560dp a dialog may take.
 */
private val ConfirmDialogMaxWidth = 400.dp

@Composable
private fun AboutSection(
    versionName: String,
    updates: UpdatesUiState?,
    updateActions: UpdateActions?,
    defaultBrowser: DefaultBrowserActions?
) {
    val colors = MaterialTheme.colorScheme
    Image(
        painter = painterResource(R.drawable.rembrowse_mark),
        contentDescription = "RemBrowse logo",
        modifier = Modifier.size(72.dp)
    )
    Spacer(modifier = Modifier.height(12.dp))
    GroupTitle("RemBrowse $versionName")
    Spacer(modifier = Modifier.height(4.dp))
    Text(
        text = "A private, native browser made for Googlebook, where SSH is just another tab.",
        style = MaterialTheme.typography.bodyMedium,
        color = colors.onSurfaceVariant
    )
    if (updates != null && updateActions != null) {
        Spacer(modifier = Modifier.height(32.dp))
        UpdatesBlock(state = updates, actions = updateActions)
    }
    if (defaultBrowser != null) DefaultBrowserBlock(defaultBrowser)
}

/** Whether other apps' links open in RemBrowse, with a button to have them do so. */
@Composable
private fun DefaultBrowserBlock(actions: DefaultBrowserActions) {
    var isRemBrowse by remember { mutableStateOf(actions.isRemBrowse()) }
    // It is chosen outside the app: in Android's question or its settings
    LifecycleResumeEffect(actions) {
        isRemBrowse = actions.isRemBrowse()
        onPauseOrDispose { }
    }
    val chosen = isRemBrowse ?: return
    Spacer(modifier = Modifier.height(32.dp))
    GroupTitle("Default browser")
    Text(
        text = if (chosen) {
            "Links in your other apps open in RemBrowse."
        } else {
            "Links in your other apps don't open in RemBrowse yet."
        },
        style = MaterialTheme.typography.bodyMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier
            .padding(top = 2.dp, bottom = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag("default_browser_status")
    )
    if (!chosen) {
        RemOutlinedButton(onClick = actions.onChoose, modifier = Modifier.testTag("default_browser_choose")) {
            Text("Make RemBrowse the default")
        }
    }
}

/** Where the app's own update stands, the one button that moves it on, and the daily check. */
@Composable
private fun UpdatesBlock(state: UpdatesUiState, actions: UpdateActions) {
    val colors = MaterialTheme.colorScheme
    val status = state.status
    val lastChecked = state.lastCheckedMillis?.let(::lastCheckedText)

    GroupTitle("Updates")
    Text(
        text = when (status) {
            UpdateStatus.Idle -> lastChecked?.let { withFullStop("Last checked $it") } ?: "See whether a newer RemBrowse is out."
            UpdateStatus.Checking -> "Checking for updates…"
            UpdateStatus.UpToDate -> "RemBrowse is up to date." + (lastChecked?.let { " " + withFullStop("Last checked $it") } ?: "")
            is UpdateStatus.Available ->
                "RemBrowse ${status.update.versionName} is available (${ByteSizes.format(status.update.size)})."
            is UpdateStatus.Downloading ->
                "Downloading RemBrowse ${status.update.versionName}: ${ByteSizes.format(status.receivedBytes)} " +
                    "of ${ByteSizes.format(status.update.size)}"
            is UpdateStatus.ReadyToInstall ->
                "RemBrowse ${status.update.versionName} is downloaded. Android asks you to confirm the update; " +
                    "your tabs and settings are kept."
            is UpdateStatus.Failed -> status.message
        },
        style = MaterialTheme.typography.bodyMedium,
        color = if (status is UpdateStatus.Failed) colors.error else colors.onSurfaceVariant,
        modifier = Modifier
            .padding(top = 2.dp, bottom = 12.dp)
            .semantics { liveRegion = LiveRegionMode.Polite }
            .testTag("update_status")
    )
    if (status is UpdateStatus.Downloading) {
        // Material 3 Expressive's wavy line, as for downloads
        LinearWavyProgressIndicator(
            progress = { status.fraction },
            modifier = Modifier
                .fillMaxWidth()
                .padding(bottom = 12.dp)
        )
    }
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        when (status) {
            UpdateStatus.Idle, UpdateStatus.UpToDate, UpdateStatus.Checking -> PrimaryDialogButton(
                label = "Check for updates",
                enabled = status != UpdateStatus.Checking,
                onClick = actions.onCheck,
                modifier = Modifier.testTag("update_action")
            )
            is UpdateStatus.Available -> PrimaryDialogButton(
                label = "Download and install",
                onClick = actions.onDownload,
                modifier = Modifier.testTag("update_action")
            )
            is UpdateStatus.Downloading -> RemOutlinedButton(
                onClick = actions.onCancel,
                modifier = Modifier.testTag("update_cancel")
            ) { Text("Cancel") }
            is UpdateStatus.ReadyToInstall -> PrimaryDialogButton(
                label = "Install",
                onClick = actions.onInstall,
                modifier = Modifier.testTag("update_action")
            )
            is UpdateStatus.Failed -> PrimaryDialogButton(
                label = if (status.update != null) "Try again" else "Check for updates",
                onClick = if (status.update != null) actions.onDownload else actions.onCheck,
                modifier = Modifier.testTag("update_action")
            )
        }
    }
    state.message?.let { message ->
        Text(
            text = message,
            style = MaterialTheme.typography.bodyMedium,
            color = colors.onSurfaceVariant,
            modifier = Modifier
                .padding(top = 12.dp)
                .testTag("update_message")
        )
    }
    Spacer(modifier = Modifier.height(16.dp))
    SwitchRow(
        title = "Check for updates automatically",
        description = "Once a day RemBrowse looks for a newer version on its update channel and lets you know. " +
            "Nothing is downloaded until you choose to.",
        checked = state.checkAutomatically,
        onCheckedChange = actions.onSetCheckAutomatically,
        testTag = "setting_check_updates"
    )
    Spacer(modifier = Modifier.height(24.dp))
    UpdateChannelChoice(state = state, onSelect = actions.onSetChannel)
}

/**
 * Stable or Nightly. Leaving Nightly for Stable can't go back to an older version, which Android
 * doesn't allow, so a line says when the move happens.
 */
@Composable
private fun UpdateChannelChoice(state: UpdatesUiState, onSelect: (UpdateChannel) -> Unit) {
    GroupTitle("Update channel")
    Spacer(modifier = Modifier.height(8.dp))
    SettingsRows(choices = true) {
        RadioRow(
            title = UpdateChannel.STABLE.label,
            description = "Finished releases, tested before they go out.",
            selected = state.channel == UpdateChannel.STABLE,
            onClick = { onSelect(UpdateChannel.STABLE) },
            testTag = "setting_update_channel_stable",
            place = RowPlace(0, 2)
        )
        RadioRow(
            title = UpdateChannel.NIGHTLY.label,
            description = "Newest changes, built most nights; may have bugs.",
            selected = state.channel == UpdateChannel.NIGHTLY,
            onClick = { onSelect(UpdateChannel.NIGHTLY) },
            testTag = "setting_update_channel_nightly",
            place = RowPlace(1, 2)
        )
    }
    if (state.waitingForStable) {
        Text(
            text = "You'll move to Stable when a stable version newer than this one comes out.",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            // In line with the rows' text, as a field's supporting text is
            modifier = Modifier
                .padding(start = 16.dp, top = 8.dp, end = 16.dp)
                .semantics { liveRegion = LiveRegionMode.Polite }
                .testTag("update_channel_note")
        )
    }
}

/** [text] ending in one full stop, also when it ends with a time such as "9:23 a.m." */
internal fun withFullStop(text: String): String = if (text.endsWith(".")) text else "$text."

/** "today at 10:42", or "on 18 Nov 2026". */
internal fun lastCheckedText(millis: Long): String {
    val zone = ZoneId.systemDefault()
    val time = Instant.ofEpochMilli(millis).atZone(zone)
    val locale = Locale.getDefault()
    return if (time.toLocalDate() == LocalDate.now(zone)) {
        "today at " + time.toLocalTime().format(DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT).withLocale(locale))
    } else {
        "on " + time.toLocalDate().format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM).withLocale(locale))
    }
}

/**
 * A setting that does something when pressed rather than staying on or off, such as Clear
 * cookies and site data: a segmented list item like [SwitchRow]'s, with a decorative icon before
 * the title (the title names the action), the whole row the button.
 */
@Composable
internal fun ActionRow(
    title: String,
    description: String?,
    icon: ImageVector,
    onClick: () -> Unit,
    testTag: String,
    place: RowPlace = RowPlace.Alone
) {
    SegmentedListItem(
        onClick = onClick,
        shapes = ListItemDefaults.segmentedShapes(index = place.index, count = place.count),
        modifier = Modifier
            .semantics { role = Role.Button }
            .testTag(testTag),
        leadingContent = { Icon(icon, contentDescription = null) },
        supportingContent = description?.let { { Text(it) } },
        colors = settingsRowColors()
    ) {
        Text(title)
    }
}

/**
 * A setting that is on or off: a segmented list item with a switch, the whole row the touch target
 * and the switch's label. A finger flipping it gets Android's switch haptics; a mouse, the
 * touchpad, the keyboard and screen readers flip it silently (see [hapticToggleable]).
 */
@Composable
internal fun SwitchRow(
    title: String,
    description: String?,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit,
    testTag: String,
    enabled: Boolean = true,
    isError: Boolean = false,
    place: RowPlace = RowPlace.Alone,
    /** A decorative icon before the title; the title names the setting. */
    leadingIcon: ImageVector? = null
) {
    val colors = MaterialTheme.colorScheme
    val haptics = rememberTouchHaptics()
    // The clickable overload with a switch's semantics, rather than the checkable one: that one
    // fills and rounds a row while it is on, as for a list's checked items; here the switch shows it
    SegmentedListItem(
        onClick = {
            haptics.perform(if (checked) HapticFeedbackType.ToggleOff else HapticFeedbackType.ToggleOn)
            onCheckedChange(!checked)
        },
        shapes = ListItemDefaults.segmentedShapes(index = place.index, count = place.count),
        modifier = Modifier
            .touchPressFor(haptics)
            .semantics {
                role = Role.Switch
                toggleableState = ToggleableState(checked)
            }
            .testTag(testTag),
        enabled = enabled,
        leadingContent = leadingIcon?.let { { Icon(it, contentDescription = null) } },
        supportingContent = description?.let {
            { Text(text = it, color = if (isError) colors.error else Color.Unspecified) }
        },
        trailingContent = {
            Switch(
                checked = checked,
                onCheckedChange = null,
                enabled = enabled,
                colors = SwitchDefaults.colors(
                    checkedTrackColor = colors.primaryContainer,
                    checkedThumbColor = colors.onPrimaryContainer,
                    checkedBorderColor = colors.primaryContainer
                )
            )
        },
        colors = settingsRowColors()
    ) {
        Text(title)
    }
}
