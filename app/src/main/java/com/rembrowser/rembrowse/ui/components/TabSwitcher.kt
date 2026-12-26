package com.rembrowser.rembrowse.ui.components

import android.content.res.Configuration
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Close
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.withFrameNanos
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.input.key.KeyEventType
import androidx.compose.ui.input.key.key
import androidx.compose.ui.input.key.onPreviewKeyEvent
import androidx.compose.ui.input.key.type
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.BrowserUiState
import com.rembrowser.rembrowse.model.GroupedTabs
import com.rembrowser.rembrowse.model.TabGroup
import com.rembrowser.rembrowse.model.TabGroups
import com.rembrowser.rembrowse.model.TabRow
import com.rembrowser.rembrowse.model.TabSound
import com.rembrowser.rembrowse.model.Workspace
import com.rembrowser.rembrowse.model.WorkspaceRow
import com.rembrowser.rembrowse.model.contentOf
import com.rembrowser.rembrowse.model.groupedTabs
import com.rembrowser.rembrowse.ui.hideSoftKeyboard
import com.rembrowser.rembrowse.ui.theme.RemDimens
import com.rembrowser.rembrowse.util.BrowserShortcut

/**
 * Grid overview of the open tabs with search. Covers the content area; the toolbar and rail
 * stay in place so the user keeps their bearings. Each group is a section under its heading, as on
 * the rail, with what stands in no group apart from it; a search shows every tab it finds, those
 * of collapsed groups too, each with its group's chip. It shows the workspace in front, with a
 * button for the others when there are any; a search finds the tabs of all of them, and says of
 * those elsewhere in which one they are. It opens with the tab in front in sight, however many come
 * before it, and what a search finds is shown from the top.
 */
@Composable
fun TabSwitcher(
    uiState: BrowserUiState,
    framed: Boolean,
    onSelectTab: (String) -> Unit,
    onCloseTab: (String) -> Unit,
    onNewTab: () -> Unit,
    onDismiss: () -> Unit,
    modifier: Modifier = Modifier,
    /** "Close other tabs" in a card's menu. */
    onCloseOtherTabs: (String) -> Unit = {},
    /** "Mute tab" and "Unmute tab", in the menu of a tab with sound. */
    onSetTabMuted: (tabId: String, muted: Boolean) -> Unit = { _, _ -> },
    /** "Reopen closed tab" in a card's menu; null while there is none to reopen. */
    onReopenClosedTab: (() -> Unit)? = null,
    onSearchFocusChange: (Boolean) -> Unit = {},
    /** Raised to put the keyboard back in the search field (after the screenshot overlay took it). */
    searchFocusRequests: Int = 0,
    groupActions: TabGroupActions = TabGroupActions.None,
    workspaces: List<WorkspaceRow> = emptyList(),
    workspaceActions: WorkspaceActions = WorkspaceActions.None,
    /** The web panels, where the window has no rail for their icons. */
    webPanels: WebPanelsMenu? = null
) {
    val colors = MaterialTheme.colorScheme
    var query by remember { mutableStateOf("") }
    DisposableEffect(Unit) {
        onDispose { onSearchFocusChange(false) }
    }
    // Those of the workspace in front
    val content = remember(uiState.tabs, uiState.tabGroups, uiState.workspaceId) { uiState.contentOf() }
    val tabs = remember(uiState.tabs, uiState.workspaceId, query) {
        val needle = query.trim()
        if (needle.isEmpty()) {
            content.tabs
        } else {
            uiState.tabs
                .filter { it.displayTitle.contains(needle, ignoreCase = true) || it.url.contains(needle, ignoreCase = true) }
                .sortedBy { it.workspaceId != uiState.workspaceId }
        }
    }
    val groupedTabs = uiState.groupedTabs
    // For the menus, which read them when they open: a card handed them would be drawn anew with every
    // change of any tab
    val latestState by rememberUpdatedState(uiState)
    val latestWorkspaces by rememberUpdatedState(workspaces)
    val searching = query.isNotBlank()
    val cells = remember(tabs, groupedTabs, searching, uiState.paneTabIds) {
        if (searching) {
            tabs.map { SwitcherCell.Row(TabRow.Tab(it, groupedTabs.group(it.groupId))) }
        } else {
            switcherCells(TabGroups.rows(content, uiState.paneTabIds))
        }
    }
    val fade = Modifier.workspaceFade(uiState.workspaceId)
    val emptyPartMenu = remember { EmptyPartMenuState() }
    val searchFocus = remember { FocusRequester() }
    val hasKeyboard = LocalConfiguration.current.keyboard == Configuration.KEYBOARD_QWERTY
    val view = LocalView.current
    LaunchedEffect(Unit) {
        // With a hardware keyboard, typing should filter straight away. On touch devices
        // focusing would raise the on-screen keyboard over the grid, so the user opts in. One that
        // is up already goes: it covers half the grid, and types into the page behind.
        if (hasKeyboard) runCatching { searchFocus.requestFocus() } else view.hideSoftKeyboard()
    }
    // Only requests made while the switcher is open: an older one must not raise the on-screen keyboard
    val requestsAtOpen = remember { searchFocusRequests }
    LaunchedEffect(searchFocusRequests) {
        if (searchFocusRequests != requestsAtOpen) {
            withFrameNanos { }
            runCatching { searchFocus.requestFocus() }
        }
    }

    val shape = if (framed) RoundedCornerShape(RemDimens.PaneRadius) else RoundedCornerShape(0.dp)
    Surface(
        modifier = modifier
            .fillMaxSize()
            .testTag("tab_switcher"),
        shape = shape,
        color = colors.surfaceContainerLowest,
        contentColor = colors.onSurface,
        border = if (framed) BorderStroke(1.dp, colors.outlineVariant) else null
    ) {
        Column(modifier = Modifier.padding(horizontal = 16.dp)) {
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                TabSearchField(
                    query = query,
                    onQueryChange = { query = it },
                    // The first one shown
                    onSubmit = { cells.firstNotNullOfOrNull { ((it as? SwitcherCell.Row)?.row as? TabRow.Tab)?.tab?.id }?.let(onSelectTab) },
                    onEscape = onDismiss,
                    onFocusChange = onSearchFocusChange,
                    focusRequester = searchFocus,
                    modifier = Modifier.weight(1f)
                )
                Spacer(modifier = Modifier.width(12.dp))
                Button(
                    onClick = onNewTab,
                    contentPadding = PaddingValues(start = 12.dp, end = 16.dp),
                    modifier = Modifier.testTag("switcher_new_tab")
                ) {
                    Icon(Icons.Outlined.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                    Spacer(modifier = Modifier.width(6.dp))
                    Text("New tab")
                }
                RemIconButton(
                    icon = Icons.Outlined.Close,
                    label = "Close tab switcher",
                    onClick = onDismiss,
                    modifier = Modifier.testTag("switcher_close")
                )
            }

            val panelsMenu = webPanels?.takeIf { it.panels().all.isNotEmpty() }
            Row(
                modifier = Modifier.padding(bottom = if (workspaces.size > 1 || panelsMenu != null) 4.dp else 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Row(modifier = Modifier.weight(1f), verticalAlignment = Alignment.CenterVertically) {
                    val nothingFound = searching && tabs.isEmpty()
                    if (workspaces.size > 1 && !nothingFound) {
                        SwitcherWorkspaceHeader(workspaces, workspaceActions, openTabsLabel(content.tabs.size), content.tabs.size)
                        return@Row
                    }
                    if (workspaces.size > 1) {
                        SwitcherWorkspaceButton(workspaces, workspaceActions, Modifier.weight(1f, fill = false))
                        Spacer(modifier = Modifier.width(12.dp))
                    }
                    Text(
                        text = if (nothingFound) "No open tabs match “${query.trim()}”" else openTabsLabel(content.tabs.size),
                        style = MaterialTheme.typography.labelLarge,
                        color = colors.onSurfaceVariant,
                        // What was typed can be long, and so can a workspace's name beside it
                        modifier = Modifier.weight(1f, fill = false).semantics { heading() }
                    )
                }
                if (panelsMenu != null) SwitcherPanelsButton(panelsMenu)
            }

            // Here the room for the cards is known before they are laid out, and where to begin with it
            BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
                val activeCell = if (searching) -1 else cells.indexOfFirst { it.key == uiState.activeTabId }
                val start = if (activeCell < 0) intArrayOf(0, 0) else LocalDensity.current.startAt(activeCell, constraints)
                val gridState = rememberLazyGridState(start[0], start[1])
                val searchedFor = remember { arrayOf(query) }
                val place = remember(uiState.workspaceId) { SwitcherPlace(gridState, content.tabs) }
                val places = remember { WorkspacePlaces(uiState.workspaceId) }
                SideEffect {
                    val goesOnFrom = places.goOnFrom(
                        uiState.workspaceId, gridState.firstVisibleItemIndex, gridState.firstVisibleItemScrollOffset, searching, start
                    )
                    val otherSearch = searchedFor[0] != query
                    searchedFor[0] = query
                    (goesOnFrom ?: start.takeIf { otherSearch })?.let { (index, offset) -> gridState.requestScrollToItem(index, offset) }
                    place.show(cells, content.tabs)
                }
                LazyVerticalGrid(
                    columns = SwitcherColumns,
                    state = gridState,
                    horizontalArrangement = Arrangement.spacedBy(SwitcherGap),
                    verticalArrangement = Arrangement.spacedBy(SwitcherGap),
                    // Room for a card's keyboard focus ring, which the grid would otherwise cut
                    contentPadding = PaddingValues(start = SwitcherSidePadding, top = 4.dp, end = SwitcherSidePadding, bottom = 16.dp),
                    modifier = Modifier
                        .fillMaxSize()
                        .emptyPartMenu(emptyPartMenu)
                        .then(fade)
                ) {
                    items(
                        items = cells,
                        key = { it.key },
                        span = { GridItemSpan(if (it is SwitcherCell.Row && it.row is TabRow.Tab) 1 else maxLineSpan) },
                        contentType = { (it as? SwitcherCell.Row)?.row?.let { row -> row is TabRow.Tab } }
                    ) { cell ->
                        val row = (cell as? SwitcherCell.Row)?.row
                        if (row is TabRow.Heading) {
                            SwitcherGroupHeading(
                                row = row,
                                actions = groupActions,
                                onStep = { delta ->
                                    place.stepped = row.key
                                    groupActions.stepGroup(row.group.id, delta)
                                },
                                workspaces = { latestWorkspaces },
                                workspaceActions = workspaceActions
                            )
                        }
                        // Where a group ends, so that no loose tab stands beside its last one
                        if (row == null) HorizontalDivider(color = colors.outlineVariant)
                        val (tab, group) = row as? TabRow.Tab ?: return@items
                        TabCard(
                            tab = tab,
                            group = group,
                            showGroup = searching,
                            // Its own workspace's, which a tab found by a search need not share
                            content = { latestState.contentOf(tab.workspaceId) },
                            groupActions = groupActions,
                            onStep = { delta ->
                                place.stepped = tab.id
                                groupActions.stepTab(tab.id, delta)
                            },
                            isActive = tab.id == uiState.activeTabId,
                            onSelect = { onSelectTab(tab.id) },
                            onClose = { onCloseTab(tab.id) },
                            onCloseOthers = { onCloseOtherTabs(tab.id) },
                            sound = uiState.tabSounds[tab.id],
                            onSetMuted = { muted -> onSetTabMuted(tab.id, muted) },
                            onReopenClosed = onReopenClosedTab,
                            elsewhere = if (tab.workspaceId == uiState.workspaceId) null else uiState.workspaces.firstOrNull { it.id == tab.workspaceId },
                            workspaces = { latestWorkspaces },
                            workspaceActions = workspaceActions
                        )
                    }
                }
                EmptyPartMenu(emptyPartMenu, onNewTab = onNewTab, onReopenClosedTab = onReopenClosedTab, workspaceActions = workspaceActions)
            }
        }
    }
}

private val SwitcherColumns = GridCells.Adaptive(minSize = 200.dp)

/** A card is a tile so much wider than it is high, with the row of its title under it. */
private const val CardRatio = 1.6f
private val CardTitleHeight = 48.dp

/**
 * Where the grid begins, its first cell and how far that is scrolled, for the tab in front to be in
 * sight, the cell [index]: a third down the [room] for the cards, so that some of those before it are
 * in sight, too, but no further down than all of it is. Where a card is higher than that room, its
 * lower end is in sight, which has the title.
 */
private fun Density.startAt(index: Int, room: Constraints): IntArray {
    val width = with(SwitcherColumns) {
        calculateCrossAxisCellSizes(room.maxWidth - (SwitcherSidePadding * 2).roundToPx(), SwitcherGap.roundToPx()).first()
    }
    // With its focus ring, 4 dp above and below
    val card = width / CardRatio + (CardTitleHeight + 8.dp).toPx()
    return intArrayOf(index, -minOf(room.maxHeight / 3f, room.maxHeight - card).toInt())
}

private fun openTabsLabel(count: Int): String = if (count == 1) "1 open tab" else "$count open tabs"

@Composable
private fun TabSearchField(
    query: String,
    onQueryChange: (String) -> Unit,
    onSubmit: () -> Unit,
    onEscape: () -> Unit,
    onFocusChange: (Boolean) -> Unit,
    focusRequester: FocusRequester,
    modifier: Modifier = Modifier
) {
    val colors = MaterialTheme.colorScheme
    Row(
        modifier = modifier
            .height(RemDimens.ControlSize)
            .clip(CircleShape)
            .background(colors.surface)
            .border(1.dp, colors.outlineVariant, CircleShape)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = Icons.Outlined.Search,
            contentDescription = null,
            tint = colors.onSurfaceVariant,
            modifier = Modifier.size(18.dp)
        )
        Spacer(modifier = Modifier.width(10.dp))
        // The TextFieldState BasicTextField replaces this one; moving to it is a change of its own
        @Suppress("DEPRECATION")
        BasicTextField(
            value = query,
            onValueChange = onQueryChange,
            singleLine = true,
            textStyle = MaterialTheme.typography.bodyMedium.copy(color = colors.onSurface),
            cursorBrush = SolidColor(colors.primary),
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Go),
            keyboardActions = KeyboardActions(onGo = { onSubmit() }),
            modifier = Modifier
                .weight(1f)
                .focusRequester(focusRequester)
                .onFocusChanged { onFocusChange(it.isFocused) }
                .testTag("switcher_search")
                .semantics { contentDescription = "Search tabs" }
                .onPreviewKeyEvent { event ->
                    if (event.type == KeyEventType.KeyDown && event.key == Key.Escape) {
                        onEscape()
                        true
                    } else {
                        false
                    }
                },
            decorationBox = { innerTextField ->
                Box(contentAlignment = Alignment.CenterStart) {
                    if (query.isEmpty()) {
                        Text(
                            text = "Search tabs",
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.onSurfaceVariant,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis
                        )
                    }
                    innerTextField()
                }
            }
        )
    }
}

/**
 * A tab in the switcher. A click shows it; a right-click or a long press opens its menu (Close
 * tab, Close other tabs, Reopen closed tab, as on the rail) and a middle click closes it.
 */
@Composable
private fun TabCard(
    tab: BrowserTab,
    /** The group it is in, whose line runs beside it. */
    group: TabGroup?,
    /** Whether the card itself shows its group, among those a search found, with no heading above it to. */
    showGroup: Boolean,
    /** The tabs and groups of its workspace, read when its menu offers the groups it can go to. */
    content: () -> GroupedTabs,
    groupActions: TabGroupActions,
    /** One place down (1) or up (-1), for a screen reader. */
    onStep: (delta: Int) -> Unit,
    isActive: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onCloseOthers: () -> Unit,
    sound: TabSound?,
    onSetMuted: (Boolean) -> Unit,
    onReopenClosed: (() -> Unit)?,
    /** Its workspace, for a tab that a search found in another one than that in front. */
    elsewhere: Workspace?,
    /** All of them, read when its menu offers those it can go to. */
    workspaces: () -> List<WorkspaceRow>,
    workspaceActions: WorkspaceActions
) {
    var showMenu by remember { mutableStateOf(false) }
    val step by rememberUpdatedState(onStep)
    val moves = remember { moveActions { step(it) } }
    Box(modifier = Modifier.switcherGroupLine(group?.takeUnless { showGroup }?.let { tabGroupTones(it.colorKey, MaterialTheme.colorScheme).line })) {
        TabCardContent(
            tab = tab,
            group = group,
            showGroup = showGroup,
            // What a search found stands apart from its neighbours in the list
            accessibilityActions = if (showGroup) emptyList() else moves,
            isActive = isActive,
            onSelect = onSelect,
            onClose = onClose,
            onOpenMenu = { showMenu = true },
            sound = sound,
            elsewhere = elsewhere
        )
        RemDropdownMenu(expanded = showMenu, onDismissRequest = { showMenu = false }) {
            val moving = WorkspaceMove.Tab(tab.id)
            val otherWorkspaces = workspaces().filterNot { it.workspace.id == tab.workspaceId }
            val workspaceMenu = remember { MenuChoiceState() }
            if (workspaceMenu.choosing) {
                WorkspaceChoices(moving, otherWorkspaces, workspaceMenu, workspaceActions, onDismiss = { showMenu = false })
                return@RemDropdownMenu
            }
            val groupMenu = remember { MenuChoiceState() }
            val groupedTabs = content()
            val groupChoices = TabGroups.choicesFor(groupedTabs, tab)
            if (groupMenu.choosing) {
                TabGroupChoices(
                    tab = tab,
                    choices = groupChoices,
                    tabCount = { groupedTabs.tabsIn(it).size },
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
                    testTag = "switcher_menu_mute_${tab.id}"
                )
            }
            RemMenuItem(
                text = { Text("Close tab") },
                trailingIcon = { ShortcutHint(BrowserShortcut.CLOSE_TAB) },
                onClick = {
                    showMenu = false
                    onClose()
                },
                modifier = Modifier.testTag("switcher_menu_close_${tab.id}")
            )
            RemMenuItem(
                text = { Text("Close other tabs") },
                onClick = {
                    showMenu = false
                    onCloseOthers()
                },
                modifier = Modifier.testTag("switcher_menu_close_others_${tab.id}")
            )
            RemMenuItem(
                text = { Text("Reopen closed tab") },
                trailingIcon = { ShortcutHint(BrowserShortcut.REOPEN_CLOSED_TAB) },
                enabled = onReopenClosed != null,
                onClick = {
                    showMenu = false
                    onReopenClosed?.invoke()
                },
                modifier = Modifier.testTag("switcher_menu_reopen_${tab.id}")
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            TabGroupMenuItems(tab, groupChoices, groupMenu, groupActions, onDismiss = { showMenu = false })
            MoveToWorkspaceItem(moving, otherWorkspaces, workspaceMenu, workspaceActions, onDismiss = { showMenu = false })
        }
    }
}

@Composable
private fun TabCardContent(
    tab: BrowserTab,
    group: TabGroup?,
    /** Whether it has its group's chip. */
    showGroup: Boolean,
    accessibilityActions: List<CustomAccessibilityAction>,
    isActive: Boolean,
    onSelect: () -> Unit,
    onClose: () -> Unit,
    onOpenMenu: () -> Unit,
    sound: TabSound?,
    elsewhere: Workspace?
) {
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    Column(
        modifier = Modifier
            // Outside its border, which is the accent on the active tab (see keyboardFocusRing)
            .keyboardFocusRing(shape)
            .clip(shape)
            .background(colors.surface)
            .border(
                width = if (isActive) 1.5.dp else 1.dp,
                color = if (isActive) colors.primary else colors.outlineVariant,
                shape = shape
            )
            .contextMenuTrigger(onOpenMenu)
            .middleClickTrigger(onClose)
            .touchLongPress("More options", onOpenMenu)
            .clickable(interactionSource = null, indication = ringOutsideRipple(), role = Role.Tab, onClick = onSelect)
            .semantics {
                selected = isActive
                if (accessibilityActions.isNotEmpty()) customActions = accessibilityActions
            }
            .testTag("switcher_tab_${tab.id}")
    ) {
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(CardRatio)
                .background(if (isActive) colors.primaryContainer else colors.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            val onCard = if (isActive) colors.onPrimaryContainer else colors.onSurfaceVariant
            // The card says it is private in words, so its icon needs no sign as well
            CompositionLocalProvider(LocalSiteIconsEnabled provides (LocalSiteIconsEnabled.current && !tab.isPrivate)) {
                if (tab.isPrivate && tab.isNewTabPage) {
                    TabIcon(tab = tab, size = 36.dp, tint = onCard)
                } else {
                    SiteIcon(
                        url = tab.url,
                        title = tab.displayTitle,
                        size = 36.dp,
                        isNewTab = tab.isNewTabPage,
                        tint = onCard
                    )
                }
            }
            if (tab.isPrivate) {
                PrivateMark(modifier = Modifier.align(Alignment.TopStart).padding(12.dp), color = onCard)
            }
            if (group != null && showGroup) {
                TabGroupChip(
                    group = group,
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(8.dp)
                        .testTag("switcher_tab_group_${tab.id}")
                        // In words, and without the letter on the chip
                        .clearAndSetSemantics { contentDescription = "In ${group.displayName}" }
                )
            }
            if (elsewhere != null) {
                WorkspaceMark(
                    workspace = elsewhere,
                    color = onCard,
                    modifier = Modifier
                        .align(Alignment.BottomStart)
                        .padding(12.dp)
                        .testTag("switcher_tab_workspace_${tab.id}")
                )
            }
        }
        Row(
            modifier = Modifier.heightIn(min = CardTitleHeight).padding(start = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (sound != null) {
                TabSoundIcon(sound, Modifier.testTag("switcher_sound_${tab.id}"))
                Spacer(modifier = Modifier.width(6.dp))
            }
            Text(
                text = tab.displayTitle,
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    // The group's line and heading are for the eye. Said here and not of the whole
                    // card, whose title would then be read a second time
                    .then(
                        if (group != null && !showGroup) {
                            Modifier.semantics { contentDescription = "${tab.displayTitle}, in ${group.displayName}" }
                        } else {
                            Modifier
                        }
                    )
            )
            RemIconButton(
                icon = Icons.Outlined.Close,
                label = "Close ${tab.displayTitle}",
                onClick = onClose,
                size = 32.dp,
                iconSize = 16.dp,
                modifier = Modifier.testTag("switcher_close_${tab.id}")
            )
        }
    }
}
