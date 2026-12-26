package com.rembrowser.rembrowse.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterExitState
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.snap
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.expandVertically
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.gestures.animateScrollBy
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.MenuOpen
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Extension
import androidx.compose.material.icons.outlined.Menu
import androidx.compose.material.icons.outlined.MoreHoriz
import androidx.compose.material.icons.outlined.Tab
import androidx.compose.material3.ColorScheme
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.PlainTooltip
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TooltipAnchorPosition
import androidx.compose.material3.TooltipBox
import androidx.compose.material3.TooltipDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.material3.rememberTooltipState
import androidx.compose.material3.ripple
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.material.icons.outlined.Close
import androidx.compose.foundation.interaction.collectIsHoveredAsState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.hoverable
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.graphics.drawscope.inset
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawOutline
import androidx.compose.ui.focus.focusProperties
import androidx.compose.ui.focus.FocusDirection
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.foundation.focusGroup
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.RectangleShape
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.isShiftPressed
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.model.BookmarkFolder
import com.rembrowser.rembrowse.model.BookmarkItem
import com.rembrowser.rembrowse.model.BookmarkShelf
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.BrowserUiState
import com.rembrowser.rembrowse.model.TabSound
import com.rembrowser.rembrowse.model.DropZone
import com.rembrowser.rembrowse.model.GroupedTabs
import com.rembrowser.rembrowse.model.InstalledExtension
import com.rembrowser.rembrowse.model.PageAddress
import com.rembrowser.rembrowse.model.TabGroup
import com.rembrowser.rembrowse.model.TabGroups
import com.rembrowser.rembrowse.model.TabRow
import com.rembrowser.rembrowse.model.WebPanels
import com.rembrowser.rembrowse.model.WorkspaceRow
import com.rembrowser.rembrowse.model.groupedTabs
import com.rembrowser.rembrowse.model.page
import com.rembrowser.rembrowse.ui.theme.RemDimens
import com.rembrowser.rembrowse.ui.theme.RemMotion
import com.rembrowser.rembrowse.util.BrowserShortcut
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.first

/**
 * How far a tile sits in from the rail's edges, so a 40dp tile is in the middle of the 56dp
 * rail. An expanded rail's tiles keep the same edge, so their icons stay where they were.
 */
internal val RailTileInset = 8.dp

/** Between two lines of the rail's list. */
internal val RailRowGap = 2.dp

/**
 * How far the pinned sites' shelf sits in from the rail's edges, and its pins from the shelf's:
 * the collapsed shelf is the rail's width less 4dp each side, 48dp.
 */
private val PinnedShelfInset = 4.dp

/** Pinned sites' icons, a little smaller than a tab's ([RemDimens.IconSize]). */
private val PinnedIconSize = 18.dp

/**
 * Room between the shelf and the line under it, which sets the tabs apart as a group of their own:
 * with the line's own margin, as much above it as below it (the list's 2dp gap included).
 */
private val PinnedShelfGap = 2.dp

/** The most folders the shelf shows, and the most sites of each; the bookmarks list has them all. */
internal const val MAX_RAIL_FOLDERS = 12
internal const val MAX_RAIL_FOLDER_SITES = 40

/** A folder's icon, a little larger than a site's: it is a symbol, with no margin of its own. */
private val FolderIconSize = 20.dp

/**
 * How long the pointer rests on a folder before it opens: long enough that passing over it on the
 * way to a tab leaves it shut, short enough to feel like it follows the pointer.
 */
internal const val FolderHoverOpenDelayMillis = 150L

/**
 * How long a folder opened by the pointer stays open once the pointer has left it and its sites:
 * a slip off the edge on the way down to a site doesn't close it under the pointer.
 */
internal const val FolderHoverCloseDelayMillis = 300L

/**
 * Whether a folder on the shelf is open, and why. A click, a tap or Enter opens it until the next
 * one ([pinned]); the pointer resting on it opens it while it stays there ([hoverOpen]). A click on
 * a folder the pointer opened keeps it open; a click on one already kept open closes it, and when
 * the pointer is on the folder the pointer then doesn't open it again until it has left and come
 * back ([hoverSuppressed]), so the click isn't undone under the pointer. A tap or Enter with no
 * pointer on it suppresses nothing, so the next time the pointer comes it opens the folder as
 * usual. Pure, so the rules are tested without a screen.
 */
internal data class FolderExpansion(
    val pinned: Boolean = false,
    val hoverOpen: Boolean = false,
    val hoverSuppressed: Boolean = false
) {
    val expanded: Boolean
        get() = pinned || hoverOpen

    /** A click, a tap or Enter on the folder, [hovering] when the mouse's pointer is on it or its sites. */
    fun clicked(hovering: Boolean): FolderExpansion =
        if (pinned) FolderExpansion(hoverSuppressed = hovering) else copy(pinned = true, hoverSuppressed = false)

    /** The pointer has rested on the folder or its sites for [FolderHoverOpenDelayMillis]. */
    fun hoverOpened(): FolderExpansion = if (hoverSuppressed) this else copy(hoverOpen = true)

    /** The pointer has just left the folder and its sites. */
    fun pointerLeft(): FolderExpansion = copy(hoverSuppressed = false)

    /** The pointer has stayed away for [FolderHoverCloseDelayMillis]; a click-opened folder stays. */
    fun hoverClosed(): FolderExpansion = copy(hoverOpen = false)

    companion object {
        /**
         * The folders of [states] no longer on the shelf ([shownFolderIds]): deleted, or emptied.
         * Their state is dropped, so one that comes back (a bookmark moved into it again) comes
         * back closed rather than as it was left.
         */
        fun gone(states: Map<String, FolderExpansion>, shownFolderIds: Set<String>): Set<String> =
            states.keys.filterTo(HashSet()) { it !in shownFolderIds }
    }
}

/**
 * The shelf's places to hand the keyboard's focus to when the place at [at] in the shelf as it was
 * has gone: [ids] (the shelf now) from the nearest out, the one that took its place first, then
 * the one before it, then the one after that, and so on. A place inside a closed folder can't take
 * the focus and is passed over by the caller, so the focus stays on the shelf while anything on it
 * can have it.
 */
internal fun nearestShelfPlaces(ids: List<String>, at: Int): List<String> {
    if (ids.isEmpty()) return emptyList()
    val start = at.coerceIn(0, ids.size)
    val order = ArrayList<String>(ids.size)
    var offset = 0
    while (order.size < ids.size) {
        ids.getOrNull(start + offset)?.let(order::add)
        ids.getOrNull(start - offset - 1)?.let(order::add)
        offset++
    }
    return order
}

/**
 * The expanded rail drawn over the page (see [TabRail]'s `floating`): rounded on the page's side
 * as Material's modal navigation rail is (its large shape, 16dp), with a level 2 shadow.
 */
private val FloatingRailCorner = 16.dp
internal val FloatingRailShape = RoundedCornerShape(topEnd = FloatingRailCorner, bottomEnd = FloatingRailCorner)
internal val FloatingRailElevation = 3.dp

/** How much the page behind the rail drawn over it is dimmed: Material's scrim, 32%. */
internal const val RailScrimAlpha = 0.32f

/**
 * The same in the dark theme, 50%: over the dark toolbar and a dark page Material's 32% hardly
 * shows, and a light page dimmed this far still stands 4.5:1 from the rail's dark fill.
 */
internal const val DarkRailScrimAlpha = 0.5f

internal fun ColorScheme.isDark(): Boolean = background.luminance() < 0.5f

/** How much the page behind the rail drawn over it is dimmed in [scheme]. */
internal fun railScrimAlpha(scheme: ColorScheme): Float = if (scheme.isDark()) DarkRailScrimAlpha else RailScrimAlpha

/**
 * The line along the page side of the rail drawn over the page, in the dark theme: there its
 * shadow doesn't show, and its fill is the toolbar's, so without it the rail's edge was lost
 * against the toolbar and a dark page. The theme's outline, 3:1 against them dimmed (and against
 * the rail). The light theme needs none: its shadow and the dimmed toolbar mark the edge.
 */
internal fun floatingRailEdge(scheme: ColorScheme): Color? = if (scheme.isDark()) scheme.outline else null

internal val FloatingRailEdgeWidth = 1.dp

/**
 * The colours of the pinned sites' shelf, from the theme's roles only: the same tonal surface and
 * hairline as the find bar and the permission card, the secondary content colour for the icons,
 * and the accent for the dot of a site with a tab open.
 */
internal data class PinnedShelfColors(
    val container: Color,
    val border: Color,
    val icon: Color,
    val openDot: Color,
    /** Under an open folder and its sites: the next tone up from [container]. */
    val openFolder: Color
)

internal fun pinnedShelfColors(scheme: ColorScheme) = PinnedShelfColors(
    container = scheme.surfaceContainerHigh,
    border = scheme.outlineVariant,
    icon = scheme.onSurfaceVariant,
    openDot = scheme.primary,
    openFolder = scheme.surfaceContainerHighest
)

/** What a pinned site is called to a screen reader and in its tooltip. */
internal fun pinnedSiteLabel(title: String, open: Boolean): String =
    if (open) "$title, pinned, open" else "$title, pinned"

/**
 * The ids of the [bookmarks] with a tab open on them: a web page in [tabs] at the bookmark's page
 * or below it ([PageAddress.isUnder]), the same rule that decides which tab a click shows.
 */
internal fun openBookmarkIds(bookmarks: List<BookmarkItem>, tabs: List<BrowserTab>): Set<String> {
    val pages = tabs.mapNotNull { tab -> if (tab.isWebPage) PageAddress.of(tab.url) else null }
    return bookmarks.filter { bookmark ->
        val address = PageAddress.of(bookmark.url)
        address != null && pages.any { it.isUnder(address) }
    }.mapTo(HashSet()) { it.id }
}

/**
 * How many extension buttons sit at the bottom of the rail. With more extensions than this,
 * the last place goes to a button listing the rest, so the tabs keep their room.
 */
internal const val MAX_RAIL_EXTENSIONS = 4

/** A rail button's or tab's height: its 48dp touch target. */
private val RailTileHeight = 48.dp

/** One rail button and the 2dp gap that follows it. */
private val RailSlot = RailTileHeight + 2.dp

/**
 * Whether the tab switcher button (and the workspace's above it) scrolls with the list on a rail
 * [railHeight] tall: on a short window (below Material's medium height, 480dp: a phone held
 * sideways, or with the keyboard up) it does, so the list keeps the room it had before the rail had
 * a header. Elsewhere it stays put under the header.
 */
private fun switcherScrolls(railHeight: Dp): Boolean = railHeight < RemDimens.MediumHeight

/**
 * Above the list: the header, level with the toolbar, with the button that expands and collapses
 * the rail, and the [topButtons] under it unless they scroll with the list.
 */
private fun railTopArea(railHeight: Dp, topButtons: Int): Dp =
    RemDimens.ToolbarHeight + if (switcherScrolls(railHeight)) 0.dp else RailSlot * topButtons

/** The extension section's divider (13dp) and its bottom margin (6dp). */
private val RailExtensionsChrome = 19.dp

/** The divider of the web panels' section, when there are extensions below it. */
private val RailPanelsChrome = 13.dp

/** Room the tabs always keep: two tabs, the divider and the new-tab button. */
private val MinTabArea = RailSlot * 2 + 13.dp + 48.dp

/**
 * How many extension buttons, the overflow button included, fit at the foot of a rail
 * [railHeight] tall without crowding out the tabs. On a short window (a phone in landscape,
 * or with the keyboard up) that can be a single button listing every extension, which keeps
 * them all reachable.
 */
internal fun railExtensionSlots(
    railHeight: Dp,
    /** Under the header: the tab switcher's button, and with a second workspace theirs. */
    topButtons: Int = 1
): Int {
    val room = railHeight - railTopArea(railHeight, topButtons) - MinTabArea - RailExtensionsChrome
    return (room / RailSlot).toInt().coerceIn(1, MAX_RAIL_EXTENSIONS)
}

/**
 * How many buttons the web panels ([panels] with the one to add another) and the [extensions] have
 * at the foot of a rail [railHeight] tall. Where not all fit, the extensions' go into their menu
 * first, down to the one that opens it, and then the panels'. A rail too low for both, with the
 * on-screen keyboard up, has none for the panels.
 */
internal fun railFoot(railHeight: Dp, topButtons: Int, panels: Int, extensions: Int): RailFoot {
    val alone = RailFoot(panels = 0, extensions = railExtensionSlots(railHeight, topButtons))
    val hasExtensions = extensions > 0
    // The margin at the bottom is there either way
    val chrome = RailExtensionsChrome + if (hasExtensions) RailPanelsChrome else 0.dp
    val room = railHeight - railTopArea(railHeight, topButtons) - MinTabArea - chrome
    if (panels == 0 || room < 0.dp) return alone
    val slots = (room / RailSlot).toInt()
    val forPanels = (slots - if (hasExtensions) 1 else 0).coerceIn(1, panels)
    return RailFoot(forPanels, (slots - forPanels).coerceIn(1, MAX_RAIL_EXTENSIONS))
}

/**
 * The vertical strip on the left edge: the button that expands and collapses it, the tab
 * switcher, the shelf of pinned sites, open tabs, new tab, and at the bottom the web panels and the
 * toolbar buttons of extensions. Shown on medium and large windows; compact windows use the
 * tab-count button instead, and their panels and extension buttons live in the More menu.
 *
 * Collapsed it is a 56dp strip of icons. Expanded ([expanded]) it is Material 3 Expressive's
 * expanded navigation rail: [RemDimens.RailExpandedWidth] wide, each tab, pinned site and button
 * with its title beside its icon, in Material's label type. The icons stay where they were, the
 * width moves with the theme's spatial spring and the titles fade in. Everything works as on the
 * collapsed rail: menus, the middle click, dragging tabs onto the panes, the open dots, the
 * extension badges, keyboard focus; tooltips stand aside where the title is in sight.
 *
 * @param floating drawn over the page rather than beside it, on a window too narrow for the
 *   expanded rail to push the page aside: while wider than the collapsed rail it is a raised
 *   surface, and Esc closes it ([onDismiss]). The screen dims the page behind it ([TabRailScrim]).
 * @param extensions extensions with a toolbar button, in the order they are shown.
 * @param openPopupExtensionId the extension whose popup is open, marked like a selected tab.
 * @param extensionButtons where the extension buttons note themselves, so a click on one reaches
 *   it under an open popup's window.
 * @param dragState when given, tab tiles can be dragged onto the panes, where [onDropTab] gets the
 *   drop, and tabs and groups to another place on the rail, where [groupActions] does.
 * @param groupActions what the groups' headings and menus do; see [RailGroupHeading].
 * @param workspaces all of them, for their button and menus ([uiState] has only the tabs of the one
 *   in front); [workspaceActions] does what is chosen there.
 * @param onOpenBookmark a pinned site was clicked: show its open tab, or open it.
 * @param onOpenBookmarkInNewTab "Open in new tab" from a pinned site's menu.
 * @param onRenameFolder, onSetFolderIcon, onDeleteFolder a folder's menu on the shelf: Rename,
 *   Change icon and Delete folder (which keeps its bookmarks).
 */
@Composable
fun TabRail(
    uiState: BrowserUiState,
    expanded: Boolean,
    onToggleExpanded: () -> Unit,
    onOpenTabSwitcher: () -> Unit,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onCloseOtherTabs: (String) -> Unit,
    onAssignTabToPane: (paneIndex: Int, tabId: String) -> Unit,
    onNewTab: () -> Unit,
    onOpenBookmark: (String) -> Unit,
    onOpenBookmarkInNewTab: (String) -> Unit,
    onRemoveBookmark: (String) -> Unit,
    modifier: Modifier = Modifier,
    floating: Boolean = false,
    onDismiss: () -> Unit = {},
    onClosePane: (paneIndex: Int) -> Unit = {},
    /** "Mute tab" and "Unmute tab", in the menu of a tab with sound. */
    onSetTabMuted: (tabId: String, muted: Boolean) -> Unit = { _, _ -> },
    dragState: TabDragState? = null,
    onDropTab: (tabId: String, paneIndex: Int, zone: DropZone) -> Unit = { _, _, _ -> },
    extensions: List<InstalledExtension> = emptyList(),
    openPopupExtensionId: String? = null,
    onTriggerExtensionAction: (String) -> Unit = {},
    onManageExtensions: () -> Unit = {},
    extensionButtons: ExtensionButtonTargets? = null,
    onRenameFolder: (folderId: String, name: String) -> Unit = { _, _ -> },
    onSetFolderIcon: (folderId: String, iconKey: String) -> Unit = { _, _ -> },
    onDeleteFolder: (folderId: String) -> Unit = {},
    /** "Reopen closed tab" in a tab's menu; null while there is none to reopen. */
    onReopenClosedTab: (() -> Unit)? = null,
    /** Opens the bookmarks list, at the folder [folderId] if one is given: what the shelf leaves out. */
    onShowBookmarks: (folderId: String?) -> Unit = {},
    groupActions: TabGroupActions = TabGroupActions.None,
    workspaces: List<WorkspaceRow> = emptyList(),
    workspaceActions: WorkspaceActions = WorkspaceActions.None,
    /** What the web panels' icons do; null for a rail without them. */
    panelActions: RailPanelActions? = null
) {
    val pinned = remember(uiState.bookmarks, uiState.bookmarkFolders) {
        BookmarkShelf.pinnedSites(uiState.bookmarks, uiState.bookmarkFolders)
    }
    // Folders with something in them, above the loose sites; an empty one waits in the bookmarks list
    val folders = remember(uiState.bookmarkFolders, uiState.bookmarks) {
        uiState.bookmarkFolders.mapNotNull { folder ->
            BookmarkShelf.bookmarksIn(uiState.bookmarks, folder.id).takeIf { it.isNotEmpty() }?.let { folder to it }
        }
    }
    val shelfSites = remember(pinned, folders) { folders.flatMap { it.second } + pinned }
    // The tabs a pinned site would show: private ones from a private tab, the others otherwise
    val inPrivate = uiState.activeTab?.isPrivate == true
    val pinTabs = uiState.tabs.filter { it.isPrivate == inPrivate }
    // An import can bring hundreds of folders of thousands of sites: the shelf shows the first of each
    val railFolders = remember(folders) { folders.take(MAX_RAIL_FOLDERS) }
    // Only the addresses of the web pages count, not a tab's title or how far it has loaded
    val openAddresses = pinTabs.mapNotNull { tab -> tab.url.takeIf { tab.isWebPage } }
    val openPins = remember(shelfSites, openAddresses) { openBookmarkIds(shelfSites, pinTabs) }
    val openSiteCounts = remember(folders, openPins) {
        BookmarkShelf.openSiteCounts(folders.map { it.first }, shelfSites, openPins)
    }
    // Kept here, by folder, so a folder scrolled out of sight and back is as it was
    val folderExpansion = remember { mutableStateMapOf<String, FolderExpansion>() }
    val shownFolderIds = folders.mapTo(HashSet()) { it.first.id }
    LaunchedEffect(shownFolderIds) {
        FolderExpansion.gone(folderExpansion, shownFolderIds).forEach { folderExpansion.remove(it) }
    }
    val showShelf = pinned.isNotEmpty() || folders.isNotEmpty()
    val reduceMotion = rememberReduceMotion()
    val listState = rememberLazyListState()
    // Read while laying out and drawing only, so the rail is not recomposed on every frame
    val width = animateDpAsState(
        targetValue = if (expanded) RemDimens.RailExpandedWidth else RemDimens.RailWidth,
        animationSpec = RemMotion.defaultSpatial(),
        label = "railWidth"
    )
    val colors = MaterialTheme.colorScheme
    val edge = floatingRailEdge(colors)
    val floatingOpen = floating && expanded
    // Opened over the page, it holds the keyboard as a dialog does. From the keyboard the focus
    // moves into it; opened with a pointer, the focus leaves the page, so Tab starts in the rail
    // rather than in a page under the scrim. Tab and Shift+Tab then go round the rail (its first
    // place, the menu button, and its last), and the arrows stop at its ends (onExit below).
    val toggleFocus = remember { FocusRequester() }
    val lastFocus = remember { FocusRequester() }
    val inputModes = LocalInputModeManager.current
    val focusManager = LocalFocusManager.current
    LaunchedEffect(floatingOpen) {
        if (!floatingOpen) return@LaunchedEffect
        if (inputModes.inputMode == InputMode.Keyboard) {
            runCatching { toggleFocus.requestFocus() }
        } else {
            focusManager.clearFocus()
        }
    }
    val trapsFocus by rememberUpdatedState(floatingOpen)
    val dismiss by rememberUpdatedState(onDismiss)
    // Whether the rail was last used with a finger: the expanded rail's close buttons then stay
    // in sight, as there is no pointer to hover with (RailTile's trailing)
    var touchUsed by remember { mutableStateOf(false) }
    // Whether the last key pressed in the rail was Shift+Tab, and on which tab's row (or its close
    // button): another tab's row it lands on hands the focus on to its close button, the row's
    // last place, as Tab from the row reaches the button first
    val shiftTabbed = remember { booleanArrayOf(false) }
    val shiftTabbedFrom = remember { arrayOfNulls<String>(1) }

    // The list's lines: the groups' headings, and the tabs but for those hidden in a collapsed group
    val groupedTabs = uiState.groupedTabs
    val rows = remember(uiState.tabs, uiState.tabGroups, uiState.paneTabIds) {
        TabGroups.rows(groupedTabs, uiState.paneTabIds)
    }
    val latestGroupedTabs by rememberUpdatedState(groupedTabs)
    val latestWorkspaces by rememberUpdatedState(workspaces)
    val shownRows = remember(uiState.workspaceId) { ShownRows(rows, uiState.tabs) }
    val places = remember { WorkspacePlaces(uiState.workspaceId) }
    val rowFade = Modifier.workspaceFade(uiState.workspaceId)
    val density = LocalDensity.current
    val scope = rememberCoroutineScope()
    val glide by rememberUpdatedState(if (reduceMotion) null else RemMotion.defaultSpatial<Float>())
    val keptRoom = remember(listState, density) { KeptRoom(listState, density, scope) { glide } }
    LaunchedEffect(keptRoom) { keptRoom.shrinkWhenScrolled() }
    LaunchedEffect(uiState.activeTabId, uiState.tabs.size) { keptRoom.onSomethingElse() }
    SideEffect {
        places.goOnFrom(uiState.workspaceId, listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)?.let { (index, offset) ->
            keptRoom.drop()
            listState.requestScrollToItem(index, offset)
        }
        when (val cause = shownRows.show(rows, uiState.tabs, uiState.activeTabId)) {
            // Around a drop the list stays as it is; by itself it would follow its first line in
            // sight to wherever that was moved
            RowsChange.Drop -> listState.requestScrollToItem(listState.firstVisibleItemIndex, listState.firstVisibleItemScrollOffset)
            is RowsChange.Fold -> keptRoom.keepUnder(
                key = cause.key,
                linesBelow = rows.lastIndex - rows.indexOfFirst { it.key == cause.key },
                pitch = RailSlot
            )
            is RowsChange.Step, null -> Unit
        }
    }

    // The keyboard's place among them: the line that has the focus (a heading, or a tab's row or its
    // close button), kept while that line goes, so the focus goes on to the one that takes its
    // place, or the one before it, or the menu button, rather than nowhere. From a tab folded away
    // with its group it goes to the group's heading.
    val rowFocus = remember { HashMap<String, FocusRequester>() }
    val focusedRow = remember { arrayOfNulls<String>(1) }
    val rowKeys = rows.map { it.key }
    val shownRowKeys by rememberUpdatedState(rowKeys)
    val rowKeysBefore = remember { arrayOf(rowKeys) }
    LaunchedEffect(rowKeys) {
        val before = rowKeysBefore[0]
        rowKeysBefore[0] = rowKeys
        val gone = focusedRow[0]?.takeIf { it !in rowKeys } ?: return@LaunchedEffect
        focusedRow[0] = null
        val at = before.indexOf(gone)
        val heading = groupedTabs.tab(gone)?.groupId?.let(::groupRowKey)
        val moved = listOfNotNull(heading, rowKeys.getOrNull(at), rowKeys.getOrNull(at - 1)).any { key ->
            rowFocus[key]?.let { runCatching { it.requestFocus() }.getOrDefault(false) } == true
        }
        if (!moved) runCatching { toggleFocus.requestFocus() }
    }
    val rowModifier: @Composable (String) -> Modifier = { key ->
        val focus = remember { FocusRequester() }
        DisposableEffect(key) {
            rowFocus[key] = focus
            onDispose { if (rowFocus[key] === focus) rowFocus.remove(key) }
        }
        Modifier
            .focusRequester(focus)
            .onFocusChanged {
                if (it.hasFocus) {
                    focusedRow[0] = key
                } else if (focusedRow[0] == key && key in shownRowKeys) {
                    // Left for somewhere else; a line going keeps its place
                    focusedRow[0] = null
                }
            }
    }

    // The same for the shelf: a pin removed while it has the focus (its menu's Remove bookmark,
    // Ctrl+D on its page), or a folder deleted, hands it to the place that took its place, else the
    // one before it, else the first tab, else the menu button. The shelf's places in order: each
    // folder, then its sites (only there while it is open, else passed over), then the loose pins.
    val pinFocus = remember { HashMap<String, FocusRequester>() }
    val focusedPin = remember { arrayOfNulls<String>(1) }
    val pinIds = railFolders.flatMap { (folder, sites) ->
        listOf(folderFocusKey(folder.id)) + sites.take(MAX_RAIL_FOLDER_SITES).map { it.id }
    } + pinned.map { it.id }
    val shownPinIds by rememberUpdatedState(pinIds)
    val pinIdsBefore = remember { arrayOf(pinIds) }
    LaunchedEffect(pinIds) {
        val before = pinIdsBefore[0]
        pinIdsBefore[0] = pinIds
        val removed = focusedPin[0]?.takeIf { it !in pinIds } ?: return@LaunchedEffect
        focusedPin[0] = null
        val at = before.indexOf(removed)
        val places = nearestShelfPlaces(pinIds, at).mapNotNull { pinFocus[it] } +
            listOfNotNull(rowKeys.firstOrNull()?.let { rowFocus[it] }) + toggleFocus
        places.firstOrNull { runCatching { it.requestFocus() }.getOrDefault(false) }
    }
    val pinModifier: @Composable (String) -> Modifier = { id ->
        val focus = remember { FocusRequester() }
        DisposableEffect(id) {
            pinFocus[id] = focus
            onDispose { if (pinFocus[id] === focus) pinFocus.remove(id) }
        }
        Modifier
            .focusRequester(focus)
            .onFocusChanged {
                if (it.hasFocus) {
                    focusedPin[0] = id
                } else if (focusedPin[0] == id && id in shownPinIds) {
                    // Left for somewhere else; a pin being removed keeps its place
                    focusedPin[0] = null
                }
            }
    }

    // What is dragged along the rail: where it would go, and the list scrolling under it
    val placement = remember { RailPlacement() }
    // The group a tab let go now would be in, whose heading is lit
    val dropGroupId by remember(dragState) { derivedStateOf { dragState?.railTarget?.slot?.groupId } }
    if (dragState != null) {
        RailDropTarget(dragState, placement, listState, rows, groupedTabs, floatingOpen)
        ScrollDuringDrag(listState) {
            if (dragState.isOverRail && !dragState.isOverPanels) placement.inList(dragState.position) else null
        }
    }
    val onDropped = { dragged: DraggedItem, drop: TabDrop ->
        when (drop) {
            is TabDrop.OnPane -> (dragged as? DraggedItem.Tab)?.let { onDropTab(it.tabId, drop.target.paneIndex, drop.target.zone) }
            is TabDrop.OnRail -> {
                shownRows.cause = RowsChange.Drop
                when (dragged) {
                    is DraggedItem.Tab -> groupActions.moveTab(dragged.tabId, drop.slot)
                    is DraggedItem.Group -> groupActions.moveGroup(dragged.groupId, drop.slot.beforeTabId)
                }
            }
            TabDrop.OnPanels -> (dragged as? DraggedItem.Tab)?.let { panelActions?.onDropTab(it.tabId) }
        }
        Unit
    }

    BoxWithConstraints(
        modifier = modifier
            .fillMaxHeight()
            .testTag("tab_rail")
    ) {
        val showWorkspaces = workspaces.size > 1
        val topButtons = if (showWorkspaces) 2 else 1
        val foot = railFoot(maxHeight, topButtons, if (panelActions == null) 0 else uiState.panels.buttons, extensions.size)
        val switcherInList = switcherScrolls(maxHeight)
        // Before the tabs in the list: the top buttons on a short window, then the shelf
        val itemsBeforeTabs = (if (switcherInList) topButtons else 0) + (if (showShelf) 1 else 0)
        val activeIndex = rowKeys.indexOf(uiState.activeTabId).let { if (it < 0) it else it + itemsBeforeTabs }
        // What the list and the New tab button have together
        var room by remember { mutableIntStateOf(0) }
        KeepActiveTabInView(
            state = listState,
            workspaceId = uiState.workspaceId,
            activeTabId = uiState.activeTabId,
            activeIndex = activeIndex,
            // Not a folder opening: that is the user looking at the shelf, which stays where it is
            pinnedCount = pinned.size + railFolders.size,
            room = { room },
            reduceMotion = reduceMotion
        )
        KeepMovedLineInSight(listState, shownRows, rows, itemsBeforeTabs)
        val workspaceButton = @Composable {
            RailWorkspaceButton(workspaces, showTitle = expanded, actions = workspaceActions)
        }
        val tabSwitcherButton = @Composable {
            RailTile(
                label = "Tab switcher",
                selected = false,
                highlighted = false,
                role = Role.Button,
                onClick = onOpenTabSwitcher,
                onOpenMenu = null,
                title = "Tab switcher",
                showTitle = expanded,
                titleTag = "tab_switcher_title",
                modifier = Modifier.testTag("tab_switcher_button")
            ) {
                RailIcon(Icons.Outlined.Tab)
            }
        }
        val emptyPartMenu = remember { EmptyPartMenuState() }
        Column(
            modifier = Modifier
                .fillMaxHeight()
                .layout { measurable, constraints ->
                    // A spring may overshoot on its way back; the rail is never narrower than its icons
                    val px = width.value.coerceAtLeast(RemDimens.RailWidth).roundToPx()
                    val placeable = measurable.measure(constraints.copy(minWidth = px, maxWidth = px))
                    layout(px, placeable.height) { placeable.place(0, 0) }
                }
                .onGloballyPositioned { placement.rail = it }
                .graphicsLayer {
                    // Over the page it casts a shadow while it is wider than the collapsed rail
                    val raised = floating && width.value > RemDimens.RailWidth + 1.dp
                    shadowElevation = if (raised) FloatingRailElevation.toPx() else 0f
                    shape = if (floating) FloatingRailShape else RectangleShape
                    clip = false
                }
                // The chrome's colour, so a page beside it never shows through while it narrows
                .background(colors.background, if (floating) FloatingRailShape else RectangleShape)
                .drawWithContent {
                    drawContent()
                    // In the dark theme, an edge along its page side while it is over the page
                    if (edge != null && floating && width.value > RemDimens.RailWidth + 1.dp) {
                        val stroke = FloatingRailEdgeWidth.toPx()
                        val corner = FloatingRailCorner.toPx()
                        val rtl = layoutDirection == LayoutDirection.Rtl
                        // The page side only: not along the window's edges at the top, bottom and start
                        clipRect(
                            left = if (rtl) 0f else size.width - corner - stroke,
                            right = if (rtl) corner + stroke else size.width
                        ) {
                            inset(stroke / 2) {
                                drawOutline(
                                    outline = FloatingRailShape.createOutline(size, layoutDirection, this),
                                    color = edge,
                                    style = Stroke(stroke)
                                )
                            }
                        }
                    }
                }
                .focusProperties {
                    onExit = {
                        if (trapsFocus) {
                            val wrapped = when (requestedFocusDirection) {
                                FocusDirection.Next -> toggleFocus.requestFocus(FocusDirection.Enter)
                                FocusDirection.Previous -> lastFocus.requestFocus(FocusDirection.Enter)
                                else -> false
                            }
                            if (!wrapped) cancelFocusChange()
                        }
                    }
                }
                .focusGroup()
                // Only looks, before anything on the rail sees the events, and takes nothing
                .pointerInput(keptRoom) {
                    awaitPointerEventScope {
                        while (true) {
                            val event = awaitPointerEvent(PointerEventPass.Initial)
                            keptRoom.onPointer(event, size.width)
                            val change = event.changes.firstOrNull() ?: continue
                            when (event.type) {
                                PointerEventType.Press -> {
                                    touchUsed = isFingerPress(change.type, event.buttons)
                                    shiftTabbed[0] = false
                                }
                                PointerEventType.Enter, PointerEventType.Move ->
                                    if (change.type == PointerType.Mouse && !change.pressed) touchUsed = false
                            }
                        }
                    }
                }
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown) {
                        keptRoom.onKeyDown(event)
                        shiftTabbed[0] = event.key == Key.Tab && event.isShiftPressed
                        shiftTabbedFrom[0] = focusedRow[0]
                    }
                    if (floatingOpen && event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                        dismiss()
                        true
                    } else {
                        false
                    }
                }
                .emptyPartMenu(emptyPartMenu),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            // The header, level with the toolbar: Material's menu button, which keeps its place
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .height(RemDimens.ToolbarHeight),
                contentAlignment = Alignment.CenterStart
            ) {
                Box(modifier = Modifier.width(RemDimens.RailWidth)) {
                    RailTile(
                        label = if (expanded) "Collapse tab rail" else "Expand tab rail",
                        selected = false,
                        highlighted = false,
                        role = Role.Button,
                        onClick = onToggleExpanded,
                        onOpenMenu = null,
                        stateDescription = if (expanded) "Expanded" else "Collapsed",
                        modifier = Modifier
                            .focusRequester(toggleFocus)
                            .testTag("tab_rail_toggle")
                    ) {
                        RailIcon(if (expanded) Icons.AutoMirrored.Outlined.MenuOpen else Icons.Outlined.Menu)
                    }
                }
            }
            if (!switcherInList) {
                if (showWorkspaces) workspaceButton()
                tabSwitcherButton()
            }

            // Tabs and the new-tab button take the room the extensions leave; the new-tab button
            // follows the last tab until the list has to scroll.
            Column(
                modifier = Modifier
                    .padding(top = 2.dp)
                    .weight(1f)
                    .fillMaxWidth()
                    .onSizeChanged { room = it.height },
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                RailLines(
                    state = listState,
                    room = keptRoom,
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .fillMaxWidth()
                        .onGloballyPositioned { placement.list = it }
                        .railDropLine(dragState, looseColor = colors.primary) { groupId ->
                            tabGroupTones(latestGroupedTabs.group(groupId)?.colorKey, colors).line
                        }
                        .testTag("tab_rail_list")
                ) {
                    if (switcherInList) {
                        if (showWorkspaces) item(key = "workspace") { workspaceButton() }
                        item(key = "tab-switcher") { tabSwitcherButton() }
                    }
                    if (showShelf) {
                        item(key = "pinned-shelf") {
                            Column(modifier = Modifier.fillMaxWidth(), horizontalAlignment = Alignment.CenterHorizontally) {
                                PinnedShelf(
                                    pinned = pinned,
                                    folders = railFolders,
                                    hiddenFolders = folders.size - railFolders.size,
                                    onShowBookmarks = onShowBookmarks,
                                    openPins = openPins,
                                    openSiteCounts = openSiteCounts,
                                    folderExpansion = { folderExpansion[it] ?: FolderExpansion() },
                                    onFolderExpansion = { id, change ->
                                        folderExpansion[id] = change(folderExpansion[id] ?: FolderExpansion())
                                    },
                                    showTitles = expanded,
                                    reduceMotion = reduceMotion,
                                    onOpen = onOpenBookmark,
                                    onOpenInNewTab = onOpenBookmarkInNewTab,
                                    onRemove = onRemoveBookmark,
                                    onRenameFolder = onRenameFolder,
                                    onSetFolderIcon = onSetFolderIcon,
                                    onDeleteFolder = { id ->
                                        folderExpansion.remove(id)
                                        onDeleteFolder(id)
                                    },
                                    pinModifier = pinModifier
                                )
                                // The line between the shelf and the open tabs
                                RailSeparator(Modifier.testTag("pinned_shelf_divider"))
                            }
                        }
                    }
                    items(rows, key = { it.key }, contentType = { it is TabRow.Tab }) { row ->
                        if (row is TabRow.Heading) {
                            RailGroupHeading(
                                row = row,
                                showTitle = expanded,
                                lit = dropGroupId == row.group.id,
                                reduceMotion = reduceMotion,
                                actions = groupActions,
                                onSetCollapsed = { collapsed ->
                                    shownRows.cause = RowsChange.Fold(row.key)
                                    groupActions.setCollapsed(row.group.id, collapsed)
                                },
                                onStep = { delta ->
                                    shownRows.cause = RowsChange.Step(row.key)
                                    groupActions.stepGroup(row.group.id, delta)
                                },
                                dragState = dragState,
                                onDrop = { drop -> onDropped(DraggedItem.Group(row.group.id), drop) },
                                workspaces = { latestWorkspaces },
                                workspaceActions = workspaceActions,
                                modifier = rowModifier(row.key),
                                fade = rowFade
                            )
                            return@items
                        }
                        val (tab, group) = row as TabRow.Tab
                        val paneIndex = uiState.paneIndexOf(tab.id)
                        RailTabItem(
                            tab = tab,
                            group = group,
                            groupedTabs = { latestGroupedTabs },
                            groupActions = groupActions,
                            onStep = { delta ->
                                shownRows.cause = RowsChange.Step(tab.id)
                                groupActions.stepTab(tab.id, delta)
                            },
                            isActive = tab.id == uiState.activeTabId,
                            isVisibleInPane = paneIndex >= 0,
                            paneCount = uiState.paneCount,
                            showTitle = expanded,
                            touchUsed = touchUsed,
                            onSelect = { onSelectTab(tab.id) },
                            onClose = { onCloseTab(tab.id) },
                            onCloseOthers = { onCloseOtherTabs(tab.id) },
                            sound = uiState.tabSounds[tab.id],
                            onSetMuted = { muted -> onSetTabMuted(tab.id, muted) },
                            onReopenClosed = onReopenClosedTab,
                            onShowInPane = { pane -> onAssignTabToPane(pane, tab.id) },
                            onClosePane = { onClosePane(paneIndex) },
                            dragState = dragState,
                            onDrop = { drop -> onDropped(DraggedItem.Tab(tab.id), drop) },
                            arrivedByShiftTab = {
                                val fromElsewhere = shiftTabbed[0] && shiftTabbedFrom[0] != tab.id
                                shiftTabbed[0] = false
                                fromElsewhere
                            },
                            workspaces = { latestWorkspaces },
                            workspaceActions = workspaceActions,
                            modifier = rowModifier(tab.id),
                            fade = rowFade
                        )
                    }
                }

                RailSeparator()
                RailTile(
                    label = "New tab",
                    selected = false,
                    highlighted = false,
                    role = Role.Button,
                    onClick = onNewTab,
                    onOpenMenu = null,
                    title = "New tab",
                    showTitle = expanded,
                    titleTag = "new_tab_title",
                    modifier = Modifier
                        .testTag("new_tab_button")
                        .then(if (extensions.isEmpty() && foot.panels == 0) Modifier.focusRequester(lastFocus) else Modifier)
                ) {
                    RailIcon(Icons.Outlined.Add)
                }
            }

            if (panelActions != null && foot.panels > 0) {
                RailPanels(
                    panels = uiState.panels,
                    sounds = uiState.tabSounds,
                    slots = foot.panels,
                    showTitles = expanded,
                    actions = panelActions,
                    dragState = dragState,
                    takesTab = { id -> WebPanels.canHold(uiState.page(id)) },
                    lastFocus = lastFocus.takeIf { extensions.isEmpty() },
                    modifier = if (extensions.isEmpty()) Modifier.padding(bottom = 6.dp) else Modifier
                )
            }
            if (extensions.isNotEmpty()) {
                RailExtensions(
                    extensions = extensions,
                    slots = foot.extensions,
                    showTitles = expanded,
                    openPopupExtensionId = openPopupExtensionId,
                    onTrigger = onTriggerExtensionAction,
                    onManage = onManageExtensions,
                    lastFocus = lastFocus,
                    buttonTargets = extensionButtons
                )
            }
        }
        EmptyPartMenu(emptyPartMenu, onNewTab = onNewTab, onReopenClosedTab = onReopenClosedTab, workspaceActions = workspaceActions)
    }
}

/**
 * The page dimmed behind the expanded rail drawn over it, Material's scrim (stronger in the dark
 * theme, [railScrimAlpha]). A click or tap on it closes the rail ([onDismiss]), as does a screen
 * reader's "Close the tab rail" on it: the page under it is hidden from screen readers meanwhile
 * (RemBrowseScreen), so this is what they find beside the rail. Once the rail is closing it only
 * fades: a click or tap straight after reaches the page under it.
 */
@Composable
fun TabRailScrim(visible: Boolean, onDismiss: () -> Unit, modifier: Modifier = Modifier) {
    val dismiss by rememberUpdatedState(onDismiss)
    AnimatedVisibility(
        visible = visible,
        enter = fadeIn(RemMotion.defaultEffects()),
        exit = fadeOut(RemMotion.fastEffects()),
        modifier = modifier
    ) {
        // Not while it fades out: the rail is already closed
        val open = transition.targetState == EnterExitState.Visible
        Box(
            modifier = Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.scrim.copy(alpha = railScrimAlpha(MaterialTheme.colorScheme)))
                .then(
                    if (open) {
                        Modifier
                            // Taken here, so nothing under it (a page, the toolbar) is clicked through it
                            .pointerInput(Unit) { detectTapGestures { dismiss() } }
                            .semantics {
                                contentDescription = "Close the tab rail"
                                onClick {
                                    dismiss()
                                    true
                                }
                            }
                    } else {
                        Modifier
                    }
                )
                .testTag("tab_rail_scrim")
        )
    }
}

/**
 * Keeps the active tab's tile in view on the rail. When another tab becomes the active one (a
 * click, Ctrl+Tab, a new tab, a tab chosen in the switcher) the list glides to it, or jumps with
 * Android's animations off, and where another workspace comes in front, whose list was elsewhere.
 * When the room the list has changes under it (the window is resized,
 * extension buttons come or go, a site is pinned or unpinned), it jumps to it if it was left out
 * of sight: on a phone held sideways, five pinned sites can fill the rail on their own.
 *
 * Scrolling the rail by hand changes none of these, so a list being looked through is never
 * pulled back to the active tab. Nor does folding or unfolding a group, or opening a folder on the
 * shelf: the list may get longer or shorter, but its [room] is the same, and what was clicked stays
 * under the pointer.
 */
@Composable
private fun KeepActiveTabInView(
    state: LazyListState,
    workspaceId: String,
    activeTabId: String?,
    activeIndex: Int,
    pinnedCount: Int,
    /** The height there is for the list, however long it is; read where it is watched. */
    room: () -> Int,
    reduceMotion: Boolean
) {
    val spec = RemMotion.defaultSpatial<Float>()
    val tileHeight = with(LocalDensity.current) { RailTileHeight.roundToPx() }
    val index by rememberUpdatedState(activeIndex)
    val glide by rememberUpdatedState(if (reduceMotion) null else spec)
    val pins by rememberUpdatedState(pinnedCount)
    val latestRoom by rememberUpdatedState(room)
    // The first time is the rail being laid out, which shows it in place rather than gliding there
    val shownIn = remember { arrayOfNulls<String>(1) }
    LaunchedEffect(state, activeTabId) {
        // A new tab is laid out after this starts
        snapshotFlow { state.layoutInfo.visibleItemsInfo.isNotEmpty() && index < state.layoutInfo.totalItemsCount }
            .first { it }
        // Scrolled on the next frame, not in the middle of the layout that was just noticed
        withFrameNanos { }
        state.revealItem(index, tileHeight, glide.takeIf { shownIn[0] == workspaceId })
        shownIn[0] = workspaceId
    }
    LaunchedEffect(state) {
        snapshotFlow { latestRoom() to pins }
            .distinctUntilChanged()
            .collect {
                withFrameNanos { }
                state.revealItem(index, tileHeight, null)
            }
    }
}

/** What somebody did on the rail that changes the lines of its list. */
private sealed interface RowsChange {
    /** Something was let go on it. */
    data object Drop : RowsChange

    /** A click on the heading [key] folded or unfolded its group. */
    data class Fold(val key: String) : RowsChange

    /** A screen reader's Move up or Move down of the line [key]. */
    data class Step(val key: String) : RowsChange
}

/** The lines of the rail's list as last shown, and what was moved since. */
private class ShownRows(private var rows: List<TabRow>, private var tabs: List<BrowserTab>) {
    /** What the next lines come of; null for anything done elsewhere. */
    var cause: RowsChange? = null

    /**
     * The line that was moved without dragging it: a tab put into a group or taken out of one, from
     * a menu or the palette, or a line moved one place, by a screen reader or (the active tab) from
     * the palette.
     */
    private var moved: String? = null

    fun takeMoved(): String? = moved.also { moved = null }

    /** Notes the lines shown now and what was [moved]. What they come of, or null when they are the same as before. */
    fun show(rowsNow: List<TabRow>, tabsNow: List<BrowserTab>, activeTabId: String?): RowsChange? {
        if (rowsNow === rows) return null
        val before = rows.map { it.key }
        val now = rowsNow.map { it.key }
        val regrouped = TabGroups.regrouped(tabs, tabsNow)
        val by = cause
        rows = rowsNow
        tabs = tabsNow
        cause = null
        // A title or an icon is new, nothing else
        if (now == before && regrouped == null) return null
        // Not yet scrolled to, it may still be the one before
        moved = if (by == RowsChange.Drop) null else regrouped ?: steppedIn(before, now, (by as? RowsChange.Step)?.key, activeTabId) ?: moved
        return by
    }

    /** Which line moved a place, when the same ones are in another order: the one [stepped], or the active tab from the palette. */
    private fun steppedIn(before: List<String>, now: List<String>, stepped: String?, activeTabId: String?): String? {
        if (now.size != before.size || now.toSet() != before.toSet()) return null
        // A step from the end of the list led nowhere, and is still noted
        return listOfNotNull(stepped, activeTabId).firstOrNull { now.indexOf(it) != before.indexOf(it) }
    }
}

/** Keeps in sight what was moved without dragging it ([ShownRows.takeMoved]), wherever the list stood. */
@Composable
private fun KeepMovedLineInSight(state: LazyListState, shownRows: ShownRows, rows: List<TabRow>, itemsBeforeTabs: Int) {
    val tileHeight = with(LocalDensity.current) { RailTileHeight.roundToPx() }
    LaunchedEffect(rows) {
        // On the next frame, when the list knows where its lines are now
        withFrameNanos { }
        val moved = shownRows.takeMoved() ?: return@LaunchedEffect
        val index = rows.indexOfFirst { it.key == moved }
        // Not one that went into a collapsed group, which is out of sight there
        if (index >= 0) state.revealItem(index + itemsBeforeTabs, tileHeight, null)
    }
}

/**
 * Scrolls the item at [index] into full view, or as much of it as fits from its top, moving the
 * list as little as possible: an item above comes to the top edge, one below to the bottom edge.
 * With a [spec] it glides there, otherwise it jumps.
 */
private suspend fun LazyListState.revealItem(index: Int, tileHeight: Int, spec: AnimationSpec<Float>?) {
    // An item off screen below is reached by estimate (the tiles there are [tileHeight] tall),
    // then put exactly in place
    repeat(3) { attempt ->
        val layout = layoutInfo
        val visible = layout.visibleItemsInfo
        if (index !in 0 until layout.totalItemsCount || visible.isEmpty()) return
        val start = layout.viewportStartOffset
        val end = layout.viewportEndOffset
        val item = visible.firstOrNull { it.index == index }
        val (top, bottom) = when {
            item != null -> item.offset to item.offset + item.size
            index < visible.first().index -> {
                if (spec == null || attempt > 0) scrollToItem(index) else animateScrollToItem(index)
                return
            }
            else -> {
                val last = visible.last()
                val bottom = last.offset + last.size + (index - last.index) * (tileHeight + layout.mainAxisItemSpacing)
                bottom - tileHeight to bottom
            }
        }
        val delta = when {
            top < start -> top - start
            bottom > end -> minOf(bottom - end, top - start)
            else -> 0
        }
        if (delta == 0) return
        if (spec == null || attempt > 0) scrollBy(delta.toFloat()) else animateScrollBy(delta.toFloat(), spec)
        if (item != null) return
    }
}

/** The rail's dividers: 24dp on the collapsed rail, across the expanded one less 16dp each side. */
@Composable
internal fun RailSeparator(modifier: Modifier = Modifier) {
    Box(
        modifier = Modifier
            .padding(horizontal = 16.dp, vertical = 6.dp)
            // The line itself, inside its margin
            .then(modifier)
            .fillMaxWidth()
            .height(1.dp)
            .background(MaterialTheme.colorScheme.outlineVariant)
    )
}

/** A rail button's icon, in the secondary content colour as the toolbar's are. */
@Composable
internal fun RailIcon(icon: ImageVector) {
    Icon(
        imageVector = icon,
        contentDescription = null,
        tint = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.size(RemDimens.IconSize)
    )
}

/**
 * Extension buttons pinned to the bottom of the rail, like a desktop browser's toolbar. When
 * there are more extensions than [slots], the last slot lists the rest.
 */
@Composable
private fun RailExtensions(
    extensions: List<InstalledExtension>,
    slots: Int,
    showTitles: Boolean,
    openPopupExtensionId: String?,
    onTrigger: (String) -> Unit,
    onManage: () -> Unit,
    /** Given to the last button, the rail's last place (see TabRail). */
    lastFocus: FocusRequester,
    buttonTargets: ExtensionButtonTargets?
) {
    val shown = if (extensions.size > slots) extensions.take(slots - 1) else extensions
    val overflow = extensions.drop(shown.size)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp)
            .testTag("rail_extensions"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(2.dp)
    ) {
        RailSeparator()
        shown.forEachIndexed { index, extension ->
            RailExtensionItem(
                extension = extension,
                showTitle = showTitles,
                popupOpen = extension.id == openPopupExtensionId,
                onClick = { onTrigger(extension.id) },
                onManage = onManage,
                modifier = if (overflow.isEmpty() && index == shown.lastIndex) Modifier.focusRequester(lastFocus) else Modifier,
                buttonTargets = buttonTargets
            )
        }
        if (overflow.isNotEmpty()) {
            RailExtensionsOverflow(
                extensions = overflow,
                showsAll = shown.isEmpty(),
                showTitle = showTitles,
                popupOpen = overflow.any { it.id == openPopupExtensionId },
                onTrigger = onTrigger,
                onManage = onManage,
                modifier = Modifier.focusRequester(lastFocus),
                buttonTargets = buttonTargets
            )
        }
    }
}

@Composable
private fun RailExtensionItem(
    extension: InstalledExtension,
    showTitle: Boolean,
    popupOpen: Boolean,
    onClick: () -> Unit,
    onManage: () -> Unit,
    modifier: Modifier = Modifier,
    buttonTargets: ExtensionButtonTargets? = null
) {
    var showMenu by remember { mutableStateOf(false) }
    val badge = extension.badgeText?.takeIf { it.isNotBlank() }
    // Off, it opens its menu, which says why and leads to where that can be changed
    val isOff = extension.isKeptFromPage
    val click = if (isOff) ({ showMenu = true }) else onClick
    Box {
        RailTile(
            // The badge is part of the name, so a screen reader hears the count too
            label = if (badge != null) "${extension.name} ($badge)" else extension.name,
            selected = popupOpen,
            highlighted = false,
            role = Role.Button,
            selectable = true,
            onClick = click,
            onOpenMenu = { showMenu = true },
            tooltip = if (isOff) "${extension.name}: ${KEPT_FROM_PRIVATE_TABS.replaceFirstChar(Char::lowercase)}" else extension.name,
            stateDescription = KEPT_FROM_PRIVATE_TABS.takeIf { isOff },
            title = extension.name,
            showTitle = showTitle,
            titleTag = "rail_extension_title_${extension.id}",
            modifier = modifier
                .extensionButtonTarget(buttonTargets, extension.id, onMenu = { showMenu = true }, onClick = click)
                .testTag("rail_extension_${extension.id}")
        ) {
            ExtensionIcon(
                icon = extension.icon,
                modifier = Modifier.align(Alignment.Center).alpha(if (isOff) 0.38f else 1f)
            )
            if (badge != null) {
                ExtensionBadge(
                    text = badge,
                    backgroundColor = extension.badgeBackgroundColor,
                    textColor = extension.badgeTextColor,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(top = 2.dp, end = 1.dp)
                )
            }
        }
        RemDropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            if (isOff) {
                ExtensionMenuItem(extension = extension, onClick = {})
            } else {
                RemMenuItem(
                    text = { Text("Open ${extension.name}") },
                    onClick = {
                        showMenu = false
                        onClick()
                    }
                )
            }
            RemMenuItem(
                text = { Text("Manage extensions") },
                onClick = {
                    showMenu = false
                    onManage()
                }
            )
        }
    }
}

/** The last place on the rail when there are too many extensions: a menu of the rest. */
@Composable
private fun RailExtensionsOverflow(
    extensions: List<InstalledExtension>,
    showsAll: Boolean,
    showTitle: Boolean,
    popupOpen: Boolean,
    onTrigger: (String) -> Unit,
    onManage: () -> Unit,
    modifier: Modifier = Modifier,
    buttonTargets: ExtensionButtonTargets? = null
) {
    var showMenu by remember { mutableStateOf(false) }
    val label = if (showsAll) "Extensions" else "More extensions"
    Box {
        RailTile(
            label = label,
            selected = popupOpen,
            highlighted = showMenu,
            role = Role.Button,
            selectable = true,
            onClick = { showMenu = true },
            onOpenMenu = { showMenu = true },
            title = label,
            showTitle = showTitle,
            titleTag = "rail_extensions_more_title",
            modifier = modifier
                .extensionButtonTarget(buttonTargets, extensionId = null, onMenu = { showMenu = true }) { showMenu = true }
                .testTag("rail_extensions_more")
        ) {
            RailIcon(Icons.Outlined.Extension)
        }
        RemDropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            extensions.forEach { extension ->
                ExtensionMenuItem(
                    extension = extension,
                    onClick = {
                        showMenu = false
                        onTrigger(extension.id)
                    }
                )
            }
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            RemMenuItem(
                text = { Text("Manage extensions") },
                onClick = {
                    showMenu = false
                    onManage()
                }
            )
        }
    }
}

/** How a [RailTile] looks when it is neither selected nor highlighted. */
internal enum class RailTileStyle {
    /** A bare button, such as an extension's. */
    Button,

    /** An open tab: a subtle tile of its own, a bordered card like [ListCard]. */
    Tab,

    /** A pinned site: a bare icon on the shelf, with a round hover and press area. */
    Pinned
}

/**
 * One place on the rail: a 40dp tile (48dp to touch) with its [icon] in a 40dp square at its
 * start. On the collapsed rail that square is all of it. On the expanded rail the tile reaches
 * across the rail, keeping the same edge, so the icon doesn't move, and its [title] fades in
 * beside the icon ([showTitle]); the tooltip then stands aside, unless the title is cut short.
 */
@OptIn(ExperimentalFoundationApi::class, ExperimentalMaterial3Api::class)
@Composable
internal fun RailTile(
    label: String,
    /** Filled and marked as the one shown; to screen readers too only when [selectable]. */
    selected: Boolean,
    highlighted: Boolean,
    role: Role,
    onClick: () -> Unit,
    /** A right-click or a long press: the tile's menu. Null for a plain button. */
    onOpenMenu: (() -> Unit)?,
    modifier: Modifier = Modifier,
    style: RailTileStyle = RailTileStyle.Button,
    /** What the tooltip shows, when it says less than [label], the accessible name. */
    tooltip: String = label,
    /**
     * A middle click (a mouse's middle button, or a touchpad's three-finger tap): closes a tab,
     * opens a pinned site in a new tab.
     */
    onMiddleClick: (() -> Unit)? = null,
    /** What the expanded rail shows beside the icon. */
    title: String? = null,
    showTitle: Boolean = false,
    titleTag: String? = null,
    /** Said after the name by a screen reader, such as whether the rail is expanded. */
    stateDescription: String? = null,
    /**
     * Whether screen readers hear if it is [selected]: a tab, and an extension's button (selected
     * while its popup is open), as in 0.14.0. A plain button (the menu button, Tab switcher, New
     * tab, a pinned site) has no such state, which Android would otherwise announce ("Not
     * selected") as a checkable one's.
     */
    selectable: Boolean = false,
    /**
     * Actions a screen reader offers on the tile itself, such as a tab's "Close tab": the
     * [trailing] button is only there under the pointer or the focus, so a screen reader moving
     * through the rail may never meet it.
     */
    accessibilityActions: List<CustomAccessibilityAction> = emptyList(),
    /**
     * At the end of the expanded tile, such as a tab's close button: shown while the pointer is
     * over the tile or the keyboard's focus is in it, and always while [trailingAlways] (the
     * rail used with a finger, which has no pointer to hover with).
     */
    trailing: (@Composable () -> Unit)? = null,
    trailingAlways: Boolean = false,
    /**
     * Asked when the keyboard's focus lands on the tile itself: true when Shift+Tab brought it
     * from outside the tile, and it then goes on to [trailing], the tile's last place, so
     * Shift+Tab stops at the same places as Tab, the other way round.
     */
    arrivedByShiftTab: () -> Boolean = { false },
    /** Right after the [title] on the expanded rail, fading in with it: a folder's chevron. */
    titleEnd: (@Composable () -> Unit)? = null,
    icon: @Composable BoxScope.() -> Unit
) {
    val colors = MaterialTheme.colorScheme
    val fill by animateColorAsState(
        targetValue = when {
            selected -> colors.surfaceContainerHighest
            highlighted -> colors.surfaceContainerHigh
            style == RailTileStyle.Tab -> colors.surfaceContainerLow
            else -> Color.Transparent
        },
        label = "railTileFill"
    )
    val shape: Shape = if (style == RailTileStyle.Pinned) CircleShape else MaterialTheme.shapes.medium
    // The rail's tiles ring outside their edge, as tabs must outside their border (see
    // keyboardFocusRing); the 48dp touch target leaves the room. A pin, on the shelf, which would
    // cut such a ring, keeps Material's inset ring: it has no border of its own.
    val ringOutside = style != RailTileStyle.Pinned
    var titleCut by remember { mutableStateOf(false) }
    val hover = remember { MutableInteractionSource() }
    val hovered by hover.collectIsHoveredAsState()
    var focusInside by remember { mutableStateOf(false) }
    // The trailing button stays while it has the keyboard's focus, the rail collapsing included, so
    // the focus never leaves with it: the tile takes it first (below), and then it goes
    var trailingFocused by remember { mutableStateOf(false) }
    val tileFocus = remember { FocusRequester() }
    val trailingFocus = remember { FocusRequester() }
    var focusTrailing by remember { mutableStateOf(false) }
    val showTrailing = trailing != null && (showTitle || trailingFocused) && (trailingAlways || hovered || focusInside)
    LaunchedEffect(showTitle, trailingFocused) {
        if (!showTitle && trailingFocused) runCatching { tileFocus.requestFocus() }
    }
    LaunchedEffect(focusTrailing) {
        if (focusTrailing) {
            focusTrailing = false
            runCatching { trailingFocus.requestFocus() }
        }
    }
    TooltipBox(
        // Beside the rail, as on desktop, so it never covers the tile above
        positionProvider = TooltipDefaults.rememberTooltipPositionProvider(TooltipAnchorPosition.End),
        tooltip = { PlainTooltip { Text(tooltip) } },
        state = rememberTooltipState(),
        focusable = false,
        // Not while the whole title is in sight beside the icon
        enableUserInput = !(showTitle && title != null) || titleCut
    ) {
        Box(contentAlignment = Alignment.CenterStart) {
            Box(
                modifier = modifier
                    // On the shelf the pins sit in from the shelf's edges instead
                    .padding(horizontal = if (style == RailTileStyle.Pinned) PinnedShelfInset else RailTileInset)
                    .fillMaxWidth()
                    .minimumInteractiveComponentSize()
                    .height(RemDimens.ControlSize)
                    .then(if (ringOutside) Modifier.keyboardFocusRing(shape) else Modifier)
                    .clip(shape)
                    .background(fill)
                    .then(
                        if (style == RailTileStyle.Tab) {
                            Modifier.border(1.dp, colors.outlineVariant, shape)
                        } else {
                            Modifier
                        }
                    )
                    .then(if (onOpenMenu != null) Modifier.contextMenuTrigger(onOpenMenu) else Modifier)
                    .then(if (onMiddleClick != null) Modifier.middleClickTrigger(onMiddleClick) else Modifier)
                    .then(
                        if (trailing != null) {
                            Modifier
                                .hoverable(hover)
                                .focusRequester(tileFocus)
                                .onFocusChanged {
                                    focusInside = it.hasFocus
                                    if (it.isFocused && showTitle && arrivedByShiftTab()) focusTrailing = true
                                }
                        } else {
                            Modifier
                        }
                    )
                    .combinedClickable(
                        interactionSource = null,
                        indication = if (ringOutside) ringOutsideRipple() else ripple(focusRingShape = shape),
                        role = role,
                        onClick = onClick,
                        onLongClick = onOpenMenu,
                        onLongClickLabel = if (onOpenMenu != null) "More options" else null
                    )
                    .semantics {
                        contentDescription = label
                        if (selectable) this.selected = selected
                        if (stateDescription != null) this.stateDescription = stateDescription
                        if (accessibilityActions.isNotEmpty()) customActions = accessibilityActions
                    },
                contentAlignment = Alignment.CenterStart
            ) {
                Row(modifier = Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        modifier = Modifier.size(RemDimens.ControlSize),
                        contentAlignment = Alignment.Center,
                        content = icon
                    )
                    if (title != null) {
                        AnimatedVisibility(
                            visible = showTitle,
                            enter = fadeIn(RemMotion.defaultEffects()),
                            exit = fadeOut(RemMotion.fastEffects()),
                            modifier = Modifier.weight(1f)
                        ) {
                            val text = @Composable { textModifier: Modifier ->
                                Text(
                                    text = title,
                                    // Material's navigation rail label, as a menu row's
                                    style = MaterialTheme.typography.labelLarge,
                                    color = if (selected) colors.onSurface else colors.onSurfaceVariant,
                                    maxLines = 1,
                                    softWrap = false,
                                    overflow = TextOverflow.Ellipsis,
                                    onTextLayout = { titleCut = it.hasVisualOverflow },
                                    modifier = textModifier
                                        .then(if (titleTag != null) Modifier.testTag(titleTag) else Modifier)
                                )
                            }
                            if (titleEnd == null) {
                                text(Modifier.padding(end = if (showTrailing) 0.dp else 12.dp))
                            } else {
                                Row(
                                    modifier = Modifier.padding(end = 12.dp),
                                    verticalAlignment = Alignment.CenterVertically,
                                    horizontalArrangement = Arrangement.spacedBy(4.dp)
                                ) {
                                    text(Modifier.weight(1f, fill = false))
                                    titleEnd()
                                }
                            }
                        }
                    }
                    if (showTrailing) {
                        Box(
                            modifier = Modifier
                                .focusRequester(trailingFocus)
                                .onFocusChanged { trailingFocused = it.hasFocus }
                        ) {
                            trailing()
                        }
                    }
                }
            }
            if (selected) {
                // Shape as well as colour marks the focused tab
                Box(
                    modifier = Modifier
                        .width(3.dp)
                        .height(16.dp)
                        .clip(CircleShape)
                        .background(colors.primary)
                )
            }
        }
    }
}

@Composable
private fun RailTabItem(
    tab: BrowserTab,
    /** The group it is in, whose line runs beside it. */
    group: TabGroup?,
    /** All tabs and groups, read when its menu offers the groups it can go to. */
    groupedTabs: () -> GroupedTabs,
    groupActions: TabGroupActions,
    /** One place down (1) or up (-1): a screen reader's way to drag it. */
    onStep: (delta: Int) -> Unit,
    isActive: Boolean,
    isVisibleInPane: Boolean,
    paneCount: Int,
    showTitle: Boolean,
    touchUsed: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onCloseOthers: () -> Unit,
    sound: TabSound?,
    onSetMuted: (Boolean) -> Unit,
    onReopenClosed: (() -> Unit)?,
    onShowInPane: (Int) -> Unit,
    onClosePane: () -> Unit,
    dragState: TabDragState?,
    onDrop: (TabDrop) -> Unit,
    arrivedByShiftTab: () -> Boolean,
    /** All of them, read when its menu offers those it can go to. */
    workspaces: () -> List<WorkspaceRow>,
    workspaceActions: WorkspaceActions,
    modifier: Modifier = Modifier,
    /** On the whole row, the line beside the tile too: how it comes in with another workspace. */
    fade: Modifier = Modifier
) {
    var showMenu by remember { mutableStateOf(false) }
    val close by rememberUpdatedState(onClose)
    val step by rememberUpdatedState(onStep)
    val accessibilityActions = remember {
        listOf(
            CustomAccessibilityAction("Close tab") {
                close()
                true
            }
        ) + moveActions { step(it) }
    }
    Box(modifier = fade.tabGroupLine(group?.let { tabGroupTones(it.colorKey, MaterialTheme.colorScheme).line })) {
        RailTile(
            label = groupedTabLabel(tab, group),
            tooltip = tabLabel(tab),
            selected = isActive,
            highlighted = isVisibleInPane || dragState?.draggedTabId == tab.id,
            role = Role.Tab,
            selectable = true,
            onClick = onSelect,
            onOpenMenu = { showMenu = true },
            onMiddleClick = onClose,
            style = RailTileStyle.Tab,
            title = tabTitle(tab),
            showTitle = showTitle,
            titleTag = "rail_tab_title_${tab.id}",
            stateDescription = sound?.label,
            // A desktop browser's vertical tabs' close button, at the end of the expanded row.
            // A tap closes the tab; a finger held on it opens the row's menu, as anywhere else on
            // the row, and the lift closes nothing (a plain click closed it however long it was
            // held). Its tooltip would come up with that menu, so a finger gets none. A mouse
            // click, however long, and Enter still close.
            trailing = {
                RemIconButton(
                    icon = Icons.Outlined.Close,
                    label = "Close tab",
                    onClick = onClose,
                    size = 32.dp,
                    iconSize = 18.dp,
                    tooltipEnabled = !touchUsed,
                    modifier = Modifier
                        .padding(end = 4.dp)
                        .touchLongPress("More options") { showMenu = true }
                        .testTag("rail_tab_close_${tab.id}")
                )
            },
            trailingAlways = touchUsed,
            // The close button, for screen readers, which may not meet it, on the collapsed rail too
            accessibilityActions = accessibilityActions,
            arrivedByShiftTab = arrivedByShiftTab,
            modifier = modifier
                .testTag("tab_bar_item_${tab.id}")
                .then(
                    if (dragState != null) {
                        Modifier.tabDragSource(
                            item = DraggedItem.Tab(tab.id),
                            dragState = dragState,
                            // A long press opened the menu before the finger moved on
                            onDragStart = { showMenu = false },
                            onDrop = onDrop
                        )
                    } else {
                        Modifier
                    }
                )
        ) {
            if (tab.isLoading) {
                // In place of the site's icon, about its size
                val indicator = @Composable { RemLoadingIndicator(modifier = Modifier.size(24.dp)) }
                if (tab.isPrivate) PrivateBadged(content = indicator) else indicator()
            } else {
                TabIcon(
                    tab = tab,
                    tint = if (isActive) {
                        MaterialTheme.colorScheme.onSurface
                    } else {
                        MaterialTheme.colorScheme.onSurfaceVariant
                    }
                )
            }
            if (sound != null) {
                // At the upper corner: the lower one has a private tab's sign
                TabSoundBadge(sound, Modifier.align(Alignment.TopEnd).padding(end = 2.dp, top = 2.dp).testTag("rail_tab_sound_${tab.id}"))
            }
        }
        RemDropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            val moving = WorkspaceMove.Tab(tab.id)
            val otherWorkspaces = workspaces().filterNot { it.isCurrent }
            val workspaceMenu = remember { MenuChoiceState() }
            if (workspaceMenu.choosing) {
                WorkspaceChoices(moving, otherWorkspaces, workspaceMenu, workspaceActions, onDismiss = { showMenu = false })
                return@RemDropdownMenu
            }
            val groupMenu = remember { MenuChoiceState() }
            val groupChoices = TabGroups.choicesFor(groupedTabs(), tab)
            if (groupMenu.choosing) {
                TabGroupChoices(
                    tab = tab,
                    choices = groupChoices,
                    tabCount = { groupedTabs().tabsIn(it).size },
                    menu = groupMenu,
                    actions = groupActions,
                    onDismiss = { showMenu = false }
                )
                return@RemDropdownMenu
            }
            if (sound != null) {
                MuteTabMenuItem(
                    sound = sound,
                    onSetMuted = {
                        showMenu = false
                        onSetMuted(it)
                    },
                    testTag = "tab_bar_mute_${tab.id}"
                )
            }
            RemMenuItem(
                text = { Text("Close tab") },
                trailingIcon = { ShortcutHint(BrowserShortcut.CLOSE_TAB) },
                onClick = {
                    showMenu = false
                    onClose()
                },
                modifier = Modifier.testTag("tab_bar_close_${tab.id}")
            )
            RemMenuItem(
                text = { Text("Close other tabs") },
                onClick = {
                    showMenu = false
                    onCloseOthers()
                }
            )
            RemMenuItem(
                text = { Text("Reopen closed tab") },
                trailingIcon = { ShortcutHint(BrowserShortcut.REOPEN_CLOSED_TAB) },
                enabled = onReopenClosed != null,
                onClick = {
                    showMenu = false
                    onReopenClosed?.invoke()
                },
                modifier = Modifier.testTag("tab_bar_reopen_${tab.id}")
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            TabGroupMenuItems(tab, groupChoices, groupMenu, groupActions, onDismiss = { showMenu = false })
            MoveToWorkspaceItem(moving, otherWorkspaces, workspaceMenu, workspaceActions, onDismiss = { showMenu = false })
            if (paneCount > 1) {
                HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
                for (pane in 0 until paneCount) {
                    RemMenuItem(
                        text = { Text("Show in pane ${pane + 1}") },
                        onClick = {
                            showMenu = false
                            onShowInPane(pane)
                        }
                    )
                }
                if (isVisibleInPane) {
                    // The pane goes, the tab stays open here in the rail
                    RemMenuItem(
                        text = { Text("Close pane") },
                        onClick = {
                            showMenu = false
                            onClosePane()
                        },
                        modifier = Modifier.testTag("tab_bar_close_pane_${tab.id}")
                    )
                }
            }
        }
    }
}

/** The key a folder's tile has among the shelf's places, apart from its sites' bookmark ids. */
private fun folderFocusKey(folderId: String): String = "folder:$folderId"

/**
 * The pinned sites, together on one tonal capsule at the top of the rail, so they never read as
 * open tabs: the folders first, then the loose sites. A dot on a site's icon says a tab is open at
 * its page or below it ([openPins]), and on a folder's that one of its sites has ([openSiteCounts]).
 * On the expanded rail the shelf widens with it and each site's and folder's name shows beside its
 * icon, the round hover area stretching to a pill that still fits the shelf's round ends.
 */
@Composable
private fun PinnedShelf(
    pinned: List<BookmarkItem>,
    folders: List<Pair<BookmarkFolder, List<BookmarkItem>>>,
    /** How many more folders there are than [folders]; they are in the bookmarks list. */
    hiddenFolders: Int,
    onShowBookmarks: (folderId: String?) -> Unit,
    openPins: Set<String>,
    /** By folder id, how many of its sites have a tab open; a folder with none is left out. */
    openSiteCounts: Map<String, Int>,
    folderExpansion: (String) -> FolderExpansion,
    onFolderExpansion: (String, (FolderExpansion) -> FolderExpansion) -> Unit,
    showTitles: Boolean,
    reduceMotion: Boolean,
    onOpen: (String) -> Unit,
    onOpenInNewTab: (String) -> Unit,
    onRemove: (String) -> Unit,
    onRenameFolder: (String, String) -> Unit,
    onSetFolderIcon: (String, String) -> Unit,
    onDeleteFolder: (String) -> Unit,
    /** Each pin's own, by its bookmark's id: where the keyboard's focus goes when one is removed. */
    pinModifier: @Composable (String) -> Modifier = { Modifier }
) {
    val shelf = pinnedShelfColors(MaterialTheme.colorScheme)
    val site = @Composable { bookmark: BookmarkItem, onMenuShown: (Boolean) -> Unit ->
        // By its bookmark, so a pin removed takes its own place with it, the focus included
        key(bookmark.id) {
            PinnedSiteItem(
                onMenuShown = onMenuShown,
                bookmark = bookmark,
                isOpen = bookmark.id in openPins,
                showTitle = showTitles,
                colors = shelf,
                reduceMotion = reduceMotion,
                onOpen = { onOpen(bookmark.url) },
                onOpenInNewTab = { onOpenInNewTab(bookmark.url) },
                onRemove = { onRemove(bookmark.id) },
                modifier = pinModifier(bookmark.id)
            )
        }
    }
    Surface(
        modifier = Modifier
            .padding(bottom = PinnedShelfGap)
            .padding(horizontal = PinnedShelfInset)
            .fillMaxWidth()
            .testTag("pinned_shelf"),
        // Half the shelf's collapsed width, so its ends are round and each icon's hover circle sits in them
        shape = MaterialTheme.shapes.extraLarge,
        color = shelf.container,
        contentColor = MaterialTheme.colorScheme.onSurface,
        border = BorderStroke(1.dp, shelf.border)
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            folders.forEach { (folder, sites) ->
                key(folderFocusKey(folder.id)) {
                    PinnedFolder(
                        folder = folder,
                        siteCount = sites.size,
                        openSites = openSiteCounts[folder.id] ?: 0,
                        expansion = folderExpansion(folder.id),
                        onExpansion = { change -> onFolderExpansion(folder.id, change) },
                        showTitle = showTitles,
                        colors = shelf,
                        reduceMotion = reduceMotion,
                        onRename = { onRenameFolder(folder.id, it) },
                        onSetIcon = { onSetFolderIcon(folder.id, it) },
                        onDelete = { onDeleteFolder(folder.id) },
                        pinModifier = pinModifier
                    ) { onMenuShown ->
                        sites.take(MAX_RAIL_FOLDER_SITES).forEach { bookmark ->
                            site(bookmark) { shown -> onMenuShown(bookmark.id, shown) }
                        }
                        val more = sites.size - MAX_RAIL_FOLDER_SITES
                        if (more > 0) {
                            MoreTile(
                                title = "$more more",
                                label = "$more more in ${folder.name}, shown in Bookmarks",
                                showTitle = showTitles,
                                colors = shelf,
                                onClick = { onShowBookmarks(folder.id) },
                                modifier = Modifier.testTag("pinned_folder_more_${folder.id}")
                            )
                        }
                    }
                }
            }
            if (hiddenFolders > 0) {
                val folderWord = if (hiddenFolders == 1) "folder" else "folders"
                MoreTile(
                    title = "$hiddenFolders more $folderWord",
                    label = "$hiddenFolders more $folderWord, shown in Bookmarks",
                    showTitle = showTitles,
                    colors = shelf,
                    onClick = { onShowBookmarks(null) },
                    modifier = Modifier.testTag("pinned_more_folders")
                )
            }
            pinned.forEach { site(it) {} }
        }
    }
}

/** Stands on the shelf for what it leaves out, and opens the bookmarks list, which has it all. */
@Composable
private fun MoreTile(
    title: String,
    label: String,
    showTitle: Boolean,
    colors: PinnedShelfColors,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    RailTile(
        label = label,
        selected = false,
        highlighted = false,
        role = Role.Button,
        onClick = onClick,
        onOpenMenu = null,
        style = RailTileStyle.Pinned,
        title = title,
        showTitle = showTitle,
        modifier = modifier
    ) {
        Icon(imageVector = Icons.Outlined.MoreHoriz, contentDescription = null, tint = colors.icon)
    }
}

/**
 * A folder on the shelf: its icon (one chosen from [FolderIcons], the robot's head say), and under
 * it, while it is open, its sites, which slide out below it inside the shelf and push the tabs
 * down. The folder and its open sites sit on a deeper tone of the shelf, so they read as one.
 *
 * It opens with a click, a tap or Enter and stays open until the next; or with the pointer resting
 * on it ([FolderHoverOpenDelayMillis]), staying open while the pointer is over it or its sites and
 * a moment after it leaves ([FolderHoverCloseDelayMillis]). See [FolderExpansion]. A finger has no
 * pointer to hover with, so it is the tap alone. While the keyboard's focus is on one of its sites
 * it stays open, so the focus is never left on a site that has gone. Screen readers hear whether it
 * is expanded or collapsed after its name.
 */
@Composable
private fun PinnedFolder(
    folder: BookmarkFolder,
    siteCount: Int,
    /** How many of its sites have a tab open. */
    openSites: Int,
    expansion: FolderExpansion,
    onExpansion: ((FolderExpansion) -> FolderExpansion) -> Unit,
    showTitle: Boolean,
    colors: PinnedShelfColors,
    reduceMotion: Boolean,
    onRename: (String) -> Unit,
    onSetIcon: (String) -> Unit,
    onDelete: () -> Unit,
    /** The shelf's, given the folder tile's key ([folderFocusKey]): where the keyboard's focus goes. */
    pinModifier: @Composable (String) -> Modifier,
    /** Its sites, each saying, by its bookmark's id, when its menu opens and closes. */
    sites: @Composable (onMenuShown: (String, Boolean) -> Unit) -> Unit
) {
    var showMenu by remember { mutableStateOf(false) }
    var hovering by remember { mutableStateOf(false) }
    var focusInSites by remember { mutableStateOf(false) }
    // The sites whose menu is open. A menu is a window of its own, so the pointer moving onto it
    // leaves the folder: the folder stays open while one is, or the site and its menu would go
    val sitesWithMenu = remember { mutableStateMapOf<String, Boolean>() }
    // Whether it was open when its own menu opened: it stays so until the menu closes
    var openUnderMenu by remember { mutableStateOf(false) }
    val isOpen = openSites > 0
    val tileFocus = remember { FocusRequester() }
    val change by rememberUpdatedState(onExpansion)
    LaunchedEffect(hovering) {
        if (hovering) {
            delay(FolderHoverOpenDelayMillis)
            change { it.hoverOpened() }
        } else {
            change { it.pointerLeft() }
            delay(FolderHoverCloseDelayMillis)
            change { it.hoverClosed() }
        }
    }
    // Its own menu too keeps it as it was, its entries' dialogs aside
    val open = expansion.expanded || focusInSites || sitesWithMenu.isNotEmpty() || (showMenu && openUnderMenu)
    val groupFill by animateColorAsState(
        targetValue = if (open) colors.openFolder else colors.openFolder.copy(alpha = 0f),
        animationSpec = if (reduceMotion) snap() else RemMotion.defaultEffects(),
        label = "folderFill"
    )
    val chevronTurn by animateFloatAsState(
        targetValue = if (open) 180f else 0f,
        animationSpec = if (reduceMotion) snap() else RemMotion.defaultSpatial(),
        label = "folderChevron"
    )
    val icon = folderIcon(folder.iconKey)
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .clip(MaterialTheme.shapes.extraLarge)
            .background(groupFill)
            // The folder and its sites are one place to the pointer: moving down from the folder
            // to a site keeps it open. Only looks, before the tiles see the events, and takes nothing.
            .pointerInput(Unit) {
                awaitPointerEventScope {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val pointer = event.changes.firstOrNull() ?: continue
                        when (event.type) {
                            // A mouse, or a touchpad, which moves one; a finger never hovers. Not
                            // with a button held: a tab dragged past on its way to a pane
                            PointerEventType.Enter, PointerEventType.Move ->
                                if (pointer.type == PointerType.Mouse && !pointer.pressed) hovering = true
                            PointerEventType.Exit -> hovering = false
                        }
                    }
                }
            }
            .testTag("pinned_folder_${folder.id}"),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        Box {
            RailTile(
                label = pinnedFolderLabel(folder.name, siteCount, openSites),
                tooltip = folder.name,
                selected = false,
                highlighted = false,
                role = Role.Button,
                onClick = {
                    // Closed by a click while the keyboard's focus is on one of its sites (which
                    // would keep it open): the focus comes back to the folder, and it closes
                    if (expansion.pinned && focusInSites) runCatching { tileFocus.requestFocus() }
                    change { it.clicked(hovering) }
                },
                onOpenMenu = {
                    openUnderMenu = open
                    showMenu = true
                },
                style = RailTileStyle.Pinned,
                title = folder.name,
                showTitle = showTitle,
                titleTag = "pinned_folder_title_${folder.id}",
                stateDescription = if (open) "Expanded" else "Collapsed",
                titleEnd = {
                    Icon(
                        imageVector = Icons.Outlined.ExpandMore,
                        contentDescription = null,
                        tint = colors.icon,
                        modifier = Modifier
                            .size(18.dp)
                            .graphicsLayer { rotationZ = chevronTurn }
                    )
                },
                modifier = pinModifier(folderFocusKey(folder.id))
                    .focusRequester(tileFocus)
                    .testTag("pinned_folder_tile_${folder.id}")
            ) {
                Box(modifier = Modifier.size(PinnedIconSize + 8.dp)) {
                    Icon(
                        imageVector = icon.vector,
                        contentDescription = null,
                        tint = colors.icon,
                        modifier = Modifier
                            .size(FolderIconSize)
                            .align(Alignment.Center)
                    )
                    OpenSiteDot(
                        visible = isOpen,
                        colors = colors,
                        reduceMotion = reduceMotion,
                        // Ringed in the tone under it, the folder's own while it is open
                        ring = if (open) colors.openFolder else colors.container,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .testTag("pinned_folder_open_dot_${folder.id}")
                    )
                }
            }
            FolderMenu(
                folder = folder,
                siteCount = siteCount,
                expanded = showMenu,
                onDismiss = { showMenu = false },
                onRename = onRename,
                onSetIcon = onSetIcon,
                onDelete = onDelete
            )
        }
        AnimatedVisibility(
            visible = open,
            enter = if (reduceMotion) {
                EnterTransition.None
            } else {
                expandVertically(RemMotion.defaultSpatial(), expandFrom = Alignment.Top) + fadeIn(RemMotion.defaultEffects())
            },
            exit = if (reduceMotion) {
                ExitTransition.None
            } else {
                shrinkVertically(RemMotion.fastSpatial(), shrinkTowards = Alignment.Top) + fadeOut(RemMotion.fastEffects())
            }
        ) {
            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .onFocusChanged { focusInSites = it.hasFocus }
                    .testTag("pinned_folder_sites_${folder.id}"),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                sites { id, shown -> if (shown) sitesWithMenu[id] = true else sitesWithMenu.remove(id) }
            }
        }
    }
}

@Composable
private fun PinnedSiteItem(
    bookmark: BookmarkItem,
    isOpen: Boolean,
    showTitle: Boolean,
    colors: PinnedShelfColors,
    reduceMotion: Boolean,
    onOpen: () -> Unit,
    onOpenInNewTab: () -> Unit,
    onRemove: () -> Unit,
    modifier: Modifier = Modifier,
    /** Told when its menu opens and closes, and closed when it goes with its menu open. */
    onMenuShown: (Boolean) -> Unit = {}
) {
    var showMenu by remember { mutableStateOf(false) }
    val menuShown by rememberUpdatedState(onMenuShown)
    DisposableEffect(showMenu) {
        menuShown(showMenu)
        onDispose { if (showMenu) menuShown(false) }
    }
    Box {
        RailTile(
            // Said in words as well as shown by the dot, which is never the only sign; the
            // tooltip, beside the dot, needs only the name
            label = pinnedSiteLabel(bookmark.title, isOpen),
            tooltip = bookmark.title,
            selected = false,
            highlighted = false,
            // A plain button to screen readers: it is never selected, and whether its site is open
            // is in its name
            role = Role.Button,
            onClick = onOpen,
            onOpenMenu = { showMenu = true },
            onMiddleClick = onOpenInNewTab,
            style = RailTileStyle.Pinned,
            title = bookmark.title,
            showTitle = showTitle,
            titleTag = "pinned_site_title_${bookmark.id}",
            modifier = modifier.testTag("pinned_site_${bookmark.id}")
        ) {
            Box(modifier = Modifier.size(PinnedIconSize + 8.dp)) {
                SiteIcon(
                    url = bookmark.url,
                    title = bookmark.title,
                    size = PinnedIconSize,
                    tint = colors.icon,
                    modifier = Modifier.align(Alignment.Center)
                )
                OpenSiteDot(
                    visible = isOpen,
                    colors = colors,
                    reduceMotion = reduceMotion,
                    modifier = Modifier
                        .align(Alignment.BottomEnd)
                        .testTag("pinned_open_dot_${bookmark.id}")
                )
            }
        }
        RemDropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            RemMenuItem(
                text = { Text("Open") },
                onClick = {
                    showMenu = false
                    onOpen()
                }
            )
            RemMenuItem(
                text = { Text("Open in new tab") },
                onClick = {
                    showMenu = false
                    onOpenInNewTab()
                }
            )
            RemMenuItem(
                text = { Text("Remove bookmark") },
                onClick = {
                    showMenu = false
                    onRemove()
                }
            )
        }
    }
}

/**
 * The accent dot on a pinned site with a tab open, ringed in the shelf's colour so it stands
 * clear of any favicon. It fades in and out, or just appears with Android's animations off.
 */
@Composable
private fun OpenSiteDot(
    visible: Boolean,
    colors: PinnedShelfColors,
    reduceMotion: Boolean,
    modifier: Modifier = Modifier,
    /** The colour of the ring, that of what is under the dot. */
    ring: Color = colors.container
) {
    AnimatedVisibility(
        visible = visible,
        enter = if (reduceMotion) EnterTransition.None else fadeIn(RemMotion.defaultEffects()),
        exit = if (reduceMotion) ExitTransition.None else fadeOut(RemMotion.fastEffects()),
        modifier = modifier
    ) {
        Box(
            modifier = Modifier
                .size(10.dp)
                .background(ring, CircleShape)
                .padding(2.dp)
                .background(colors.openDot, CircleShape)
        )
    }
}
