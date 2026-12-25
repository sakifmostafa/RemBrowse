package com.rembrowser.rembrowse.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Chat
import androidx.compose.material.icons.automirrored.outlined.MenuBook
import androidx.compose.material.icons.outlined.AccountBalance
import androidx.compose.material.icons.outlined.Add
import androidx.compose.material.icons.outlined.Category
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.Edit
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.Flight
import androidx.compose.material.icons.outlined.Home
import androidx.compose.material.icons.outlined.MusicNote
import androidx.compose.material.icons.outlined.Newspaper
import androidx.compose.material.icons.outlined.OndemandVideo
import androidx.compose.material.icons.outlined.PersonOutline
import androidx.compose.material.icons.outlined.School
import androidx.compose.material.icons.outlined.ShoppingCart
import androidx.compose.material.icons.outlined.SportsEsports
import androidx.compose.material.icons.outlined.StarOutline
import androidx.compose.material.icons.outlined.WorkOutline
import androidx.compose.material.icons.outlined.Workspaces
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.areAnyPressed
import androidx.compose.ui.input.pointer.isSecondaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.DpOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.round
import androidx.compose.ui.window.DialogProperties
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.BrowserUiState
import com.rembrowser.rembrowse.model.MAX_CLOSED_TABS
import com.rembrowser.rembrowse.model.TabGroups
import com.rembrowser.rembrowse.model.TabSound
import com.rembrowser.rembrowse.model.Workspace
import com.rembrowser.rembrowse.model.WorkspaceIcons
import com.rembrowser.rembrowse.model.WorkspaceRow
import com.rembrowser.rembrowse.model.Workspaces
import com.rembrowser.rembrowse.model.canBeReopened
import com.rembrowser.rembrowse.model.groupedTabs
import com.rembrowser.rembrowse.model.holdsPage
import com.rembrowser.rembrowse.ui.theme.RemDimens
import com.rembrowser.rembrowse.ui.theme.RemMotion
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first

/** Stands for making a workspace, and for those of no other sign. */
internal val WorkspaceIcon: ImageVector = Icons.Outlined.Workspaces

/** The pictures of [WorkspaceIcons.keys], in the same order: from the same set as the folders'. */
internal val WorkspacePictures: List<FolderIcon> = listOf(
    FolderIcon(WorkspaceIcons.DEFAULT, "Workspace", WorkspaceIcon),
    FolderIcon("work", "Work", Icons.Outlined.WorkOutline),
    FolderIcon("home", "Home", Icons.Outlined.Home),
    FolderIcon("book", "Book", Icons.AutoMirrored.Outlined.MenuBook),
    FolderIcon("person", "Person", Icons.Outlined.PersonOutline),
    FolderIcon("school", "School", Icons.Outlined.School),
    FolderIcon("code", "Code", Icons.Outlined.Code),
    FolderIcon("chat", "Chat", Icons.AutoMirrored.Outlined.Chat),
    FolderIcon("news", "News", Icons.Outlined.Newspaper),
    FolderIcon("shopping", "Shopping", Icons.Outlined.ShoppingCart),
    FolderIcon("finance", "Finance", Icons.Outlined.AccountBalance),
    FolderIcon("travel", "Travel", Icons.Outlined.Flight),
    FolderIcon("video", "Video", Icons.Outlined.OndemandVideo),
    FolderIcon("music", "Music", Icons.Outlined.MusicNote),
    FolderIcon("games", "Games", Icons.Outlined.SportsEsports),
    FolderIcon("star", "Star", Icons.Outlined.StarOutline)
)

/** The picture for [key]; the default one for a key this version doesn't know. */
internal fun workspacePicture(key: String): FolderIcon {
    val resolved = WorkspaceIcons.resolve(key)
    return WorkspacePictures.firstOrNull { it.key == resolved } ?: WorkspacePictures.first()
}

/** What is moved to another workspace. */
sealed interface WorkspaceMove {
    data class Tab(val tabId: String) : WorkspaceMove
    data class Group(val groupId: String) : WorkspaceMove
}

/**
 * What the workspaces' menus do. RemBrowseScreen's do it; by default nothing happens, as in the
 * pictures of the rail alone.
 */
@Stable
interface WorkspaceActions {
    fun goTo(workspaceId: String) {}

    /** To the next one ([delta] 1) or the one before ([delta] -1). */
    fun step(delta: Int) {}

    /**
     * Shows the dialog that makes or renames a workspace, changes its icon or asks before it goes;
     * one with nothing open goes at once.
     */
    fun edit(edit: WorkspaceEdit) {}

    /** Without asking. */
    fun delete(workspaceId: String) {}

    /** The view stays where it is. */
    fun move(what: WorkspaceMove, workspaceId: String) {}

    companion object None : WorkspaceActions
}

/** What a dialog about workspaces ([WorkspaceDialog]) is open for. */
sealed interface WorkspaceEdit {
    /** A new one: empty and then in front, or for what is [moving] into it. */
    data class New(val moving: WorkspaceMove? = null) : WorkspaceEdit
    data class Rename(val workspaceId: String) : WorkspaceEdit
    data class ChangeIcon(val workspaceId: String) : WorkspaceEdit

    /** Asked about only when it has pages open. */
    data class Delete(val workspaceId: String) : WorkspaceEdit
}

// --- the button and its menu ---

/** What a workspace's line in the menu is called to a screen reader: what its signs say too. */
internal fun workspaceLabel(row: WorkspaceRow): String = listOfNotNull(
    row.workspace.name,
    tabCountLabel(row.tabCount),
    "private tabs open".takeIf { row.hasPrivateTabs },
    "playing sound".takeIf { row.isPlaying }
).joinToString()

/** Said after the button's name: where else sound comes from. Null while it is quiet there. */
private fun heardElsewhere(rows: List<WorkspaceRow>): String? =
    rows.filter { it.isPlaying && !it.isCurrent }
        .takeIf { it.isNotEmpty() }
        ?.joinToString(prefix = "Playing sound in ") { it.workspace.name }

/**
 * The workspace in front, as a button at the top of the rail that opens the workspaces' menu
 * ([WorkspaceMenu]). There only with a second one: whoever has made none sees nothing of them.
 */
@Composable
internal fun RailWorkspaceButton(rows: List<WorkspaceRow>, showTitle: Boolean, actions: WorkspaceActions) {
    val current = rows.firstOrNull { it.isCurrent }?.workspace ?: return
    val heard = heardElsewhere(rows)
    var showMenu by remember { mutableStateOf(false) }
    Box {
        RailTile(
            label = "${current.name}, workspace",
            selected = false,
            highlighted = showMenu,
            role = Role.Button,
            onClick = { showMenu = true },
            onOpenMenu = { showMenu = true },
            title = current.name,
            showTitle = showTitle,
            titleTag = "workspace_title",
            stateDescription = heard,
            titleEnd = { MenuChevron() },
            modifier = Modifier.testTag("workspace_button")
        ) {
            Icon(
                imageVector = workspacePicture(current.iconKey).vector,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(RemDimens.IconSize)
            )
            if (heard != null) {
                TabSoundBadge(TabSound.PLAYING, Modifier.align(Alignment.TopEnd).testTag("workspace_button_sound"))
            }
        }
        WorkspaceMenu(rows, expanded = showMenu, onDismiss = { showMenu = false }, actions = actions)
    }
}

/** The same in the tab switcher's header, in the look of its search field. */
@Composable
internal fun SwitcherWorkspaceButton(rows: List<WorkspaceRow>, actions: WorkspaceActions, modifier: Modifier = Modifier) {
    val current = rows.firstOrNull { it.isCurrent }?.workspace ?: return
    val heard = heardElsewhere(rows)
    val colors = MaterialTheme.colorScheme
    var showMenu by remember { mutableStateOf(false) }
    Box(modifier = modifier) {
        Row(
            modifier = Modifier
                .minimumInteractiveComponentSize()
                .height(RemDimens.ControlSize)
                .keyboardFocusRing(CircleShape)
                .clip(CircleShape)
                .background(colors.surface)
                .border(1.dp, colors.outlineVariant, CircleShape)
                .clickable(interactionSource = null, indication = ringOutsideRipple(), role = Role.Button) { showMenu = true }
                .testTag("switcher_workspace_button")
                .clearAndSetSemantics {
                    contentDescription = "${current.name}, workspace"
                    if (heard != null) stateDescription = heard
                }
                .padding(start = 14.dp, end = 10.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Icon(workspacePicture(current.iconKey).vector, contentDescription = null, tint = colors.onSurfaceVariant, modifier = Modifier.size(18.dp))
            Text(
                text = current.name,
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f, fill = false)
            )
            if (heard != null) TabSoundIcon(TabSound.PLAYING)
            MenuChevron()
        }
        WorkspaceMenu(rows, expanded = showMenu, onDismiss = { showMenu = false }, actions = actions)
    }
}

/**
 * That button and, beside it, how many tabs are open in the workspace. Its name comes first: where
 * both don't fit, on a phone with large text, the count gets shorter, down to the number, before the
 * name does. A screen reader hears it in full ([countLabel]).
 */
@Composable
internal fun SwitcherWorkspaceHeader(rows: List<WorkspaceRow>, actions: WorkspaceActions, countLabel: String, count: Int) {
    Layout(
        content = {
            SwitcherWorkspaceButton(rows, actions)
            Spacer(
                Modifier.semantics {
                    heading()
                    text = AnnotatedString(countLabel)
                }
            )
            for (shown in listOf(countLabel, tabCountLabel(count), "$count")) {
                Text(
                    text = shown,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    modifier = Modifier.clearAndSetSemantics {}
                )
            }
        }
    ) { parts, constraints ->
        val gap = 12.dp.roundToPx()
        val upTo = constraints.copy(minWidth = 0, minHeight = 0)
        val counts = parts.drop(2).map { it.measure(upTo) }
        val besideName = constraints.maxWidth - gap - parts[0].maxIntrinsicWidth(constraints.maxHeight)
        val shown = counts.firstOrNull { it.width <= besideName } ?: counts.last()
        val button = parts[0].measure(upTo.copy(maxWidth = (constraints.maxWidth - gap - shown.width).coerceAtLeast(0)))
        val heard = parts[1].measure(Constraints.fixed(shown.width, shown.height))
        val height = maxOf(button.height, shown.height)
        layout(button.width + gap + shown.width, height) {
            button.placeRelative(0, (height - button.height) / 2)
            for (part in listOf(shown, heard)) part.placeRelative(button.width + gap, (height - shown.height) / 2)
        }
    }
}

/** At the end of a button that opens a menu. */
@Composable
private fun MenuChevron() {
    Icon(Icons.Outlined.ExpandMore, contentDescription = null, tint = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.size(18.dp))
}

/** The workspaces to go to, the one in front ticked, and what can be done with that one. */
@Composable
internal fun WorkspaceMenu(rows: List<WorkspaceRow>, expanded: Boolean, onDismiss: () -> Unit, actions: WorkspaceActions) {
    val current = rows.firstOrNull { it.isCurrent }?.workspace ?: return
    fun run(action: () -> Unit): () -> Unit = {
        onDismiss()
        action()
    }
    val scroll = rememberScrollState()
    RemDropdownMenu(expanded = expanded, onDismissRequest = onDismiss, scrollState = scroll) {
        rows.forEach { row ->
            RemSelectableMenuItem(
                text = { WorkspaceRowText(row) },
                selected = row.isCurrent,
                onClick = run { actions.goTo(row.workspace.id) },
                leadingIcon = { WorkspaceSign(row) },
                // As wide as the tick, so that the counts stand in one line
                trailingIcon = { Spacer(Modifier.size(18.dp)) },
                modifier = (if (row.isCurrent) Modifier.menuOpensHere(scroll) else Modifier).testTag("workspace_menu_${row.workspace.id}")
            )
        }
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        RemMenuItem(
            text = { Text("New workspace…") },
            leadingIcon = { MenuRowIcon(Icons.Outlined.Add) },
            onClick = run { actions.edit(WorkspaceEdit.New()) },
            modifier = Modifier.testTag("workspace_menu_new")
        )
        // These are about the one that is ticked
        RemMenuItem(
            text = { Text("Rename") },
            leadingIcon = { MenuRowIcon(Icons.Outlined.Edit) },
            onClick = run { actions.edit(WorkspaceEdit.Rename(current.id)) },
            modifier = Modifier.testTag("workspace_menu_rename")
        )
        RemMenuItem(
            text = { Text("Change icon") },
            leadingIcon = { MenuRowIcon(Icons.Outlined.Category) },
            onClick = run { actions.edit(WorkspaceEdit.ChangeIcon(current.id)) },
            modifier = Modifier.testTag("workspace_menu_icon")
        )
        RemMenuItem(
            text = { Text("Delete workspace") },
            leadingIcon = { MenuRowIcon(Icons.Outlined.DeleteOutline) },
            onClick = run { actions.edit(WorkspaceEdit.Delete(current.id)) },
            modifier = Modifier.testTag("workspace_menu_delete")
        )
    }
}

/**
 * On the ticked row of a menu that [scroll] scrolls: the menu opens with it in sight, however many
 * there are, and with the keyboard's focus on it, which would else begin at the top.
 */
@Composable
private fun Modifier.menuOpensHere(scroll: ScrollState): Modifier {
    val focus = remember { FocusRequester() }
    var place by remember { mutableStateOf<IntRange?>(null) }
    LaunchedEffect(Unit) {
        val row = snapshotFlow { place }.filterNotNull().first()
        scroll.scrollTo(if (row.last <= scroll.viewportSize) 0 else (row.first + row.last - scroll.viewportSize) / 2)
        // What has the focus is brought into sight: from where it is then, not from where it was
        withFrameNanos { }
        runCatching { focus.requestFocus() }
    }
    return onPlaced {
        val top = it.positionInParent().y.roundToInt()
        place = top..top + it.size.height
    }.focusRequester(focus)
}

/** A workspace's name with how many tabs it has, and the sign of sound in it; read as [workspaceLabel]. */
@Composable
private fun WorkspaceRowText(row: WorkspaceRow) {
    CountedMenuText(row.workspace.name, row.tabCount, label = workspaceLabel(row)) {
        if (row.isPlaying) TabSoundIcon(TabSound.PLAYING)
    }
}

/** A workspace's icon at the start of a menu's row, with the private sign while private tabs are open in it. */
@Composable
private fun WorkspaceSign(row: WorkspaceRow) {
    val icon = @Composable { MenuRowIcon(workspacePicture(row.workspace.iconKey).vector) }
    if (row.hasPrivateTabs) {
        Box {
            icon()
            PrivateBadge(Modifier.align(Alignment.BottomEnd).offset(x = 4.dp, y = 4.dp))
        }
    } else {
        icon()
    }
}

// --- moving there ---

/**
 * The row of a tab's or a group's menu that moves it to another workspace: one of [others], which
 * [WorkspaceChoices] shows in place of the menu's rows, or a new one at once when there is no other.
 */
@Composable
internal fun MoveToWorkspaceItem(
    what: WorkspaceMove,
    others: List<WorkspaceRow>,
    menu: MenuChoiceState,
    actions: WorkspaceActions,
    onDismiss: () -> Unit
) {
    if (others.isEmpty()) {
        NewWorkspaceMenuItem(what, text = "Move to new workspace…", actions = actions, onDismiss = onDismiss)
    } else {
        ChoicesMenuItem(MOVE_TO_WORKSPACE, menu, Modifier.testTag("menu_to_workspace"))
    }
}

/** In place of a menu's rows: a way back to them, a new workspace, and the [others] there are. */
@Composable
internal fun WorkspaceChoices(
    what: WorkspaceMove,
    others: List<WorkspaceRow>,
    menu: MenuChoiceState,
    actions: WorkspaceActions,
    onDismiss: () -> Unit
) {
    BackToMenuItem(MOVE_TO_WORKSPACE, menu, Modifier.testTag("menu_workspaces_back"))
    HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
    NewWorkspaceMenuItem(what, text = "New workspace…", icon = Icons.Outlined.Add, actions = actions, onDismiss = onDismiss)
    others.forEach { row ->
        RemMenuItem(
            text = { WorkspaceRowText(row) },
            leadingIcon = { WorkspaceSign(row) },
            onClick = {
                onDismiss()
                actions.move(what, row.workspace.id)
            },
            modifier = Modifier.testTag("menu_workspace_${row.workspace.id}")
        )
    }
}

private const val MOVE_TO_WORKSPACE = "Move to workspace"

@Composable
private fun NewWorkspaceMenuItem(
    moving: WorkspaceMove?,
    text: String,
    actions: WorkspaceActions,
    onDismiss: () -> Unit,
    icon: ImageVector? = null
) {
    RemMenuItem(
        text = { Text(text) },
        leadingIcon = icon?.let { { MenuRowIcon(it) } },
        onClick = {
            onDismiss()
            actions.edit(WorkspaceEdit.New(moving))
        },
        modifier = Modifier.testTag("menu_new_workspace")
    )
}

/** On the card of a tab that a search found in another workspace: which one. */
@Composable
internal fun WorkspaceMark(workspace: Workspace, color: Color, modifier: Modifier = Modifier) {
    Row(
        modifier = modifier.clearAndSetSemantics { contentDescription = "In ${workspace.name}" },
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(4.dp)
    ) {
        Icon(workspacePicture(workspace.iconKey).vector, contentDescription = null, tint = color, modifier = Modifier.size(16.dp))
        Text(workspace.name, style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

// --- the menu of what is empty ---

/** Where the menu of an area's empty part is open. */
@Stable
internal class EmptyPartMenuState {
    var isOpen by mutableStateOf(false)
        private set

    /** Kept while it closes, or it would leave for the corner. */
    var at by mutableStateOf(Offset.Zero)
        private set

    fun open(position: Offset) {
        at = position
        isOpen = true
    }

    fun close() {
        isOpen = false
    }
}

/**
 * Opens [menu] where a right-click, or a finger resting, met nothing in this area: what is in it
 * takes its own presses, and this hears of them after it, on their way out (the Main pass). A mouse
 * button held down stays a click, as in [touchLongPress].
 */
@Composable
internal fun Modifier.emptyPartMenu(menu: EmptyPartMenuState): Modifier {
    val haptics = LocalHapticFeedback.current
    return this
        .pointerInput(menu, "right-click") {
            awaitPointerEventScope {
                while (true) {
                    val event = awaitPointerEvent()
                    val press = event.changes.firstOrNull() ?: continue
                    if (event.type == PointerEventType.Press && event.buttons.isSecondaryPressed && !press.isConsumed) {
                        press.consume()
                        menu.open(press.position)
                    }
                }
            }
        }
        .pointerInput(menu, "long press") {
            awaitEachGesture {
                val down = awaitFirstDown()
                val onScreen = down.type == PointerType.Touch || down.type == PointerType.Stylus
                if (!onScreen || currentEvent.buttons.areAnyPressed) return@awaitEachGesture
                if (!restsAfter(down, PointerEventPass.Main)) return@awaitEachGesture
                haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                menu.open(down.position)
                // The rest of the touch scrolls nothing under the menu
                do {
                    val event = awaitPointerEvent(PointerEventPass.Initial)
                    event.changes.forEach { it.consume() }
                } while (event.changes.any { it.pressed })
            }
        }
}

/** The menu opened by [emptyPartMenu], in a box that starts where that area does. */
@Composable
internal fun EmptyPartMenu(
    menu: EmptyPartMenuState,
    onNewTab: () -> Unit,
    /** Null while there is none to reopen. */
    onReopenClosedTab: (() -> Unit)?,
    workspaceActions: WorkspaceActions
) {
    // A point to hang the menu from, as the page's menu has
    Box(
        modifier = Modifier
            .offset { menu.at.round() }
            .size(0.dp)
    ) {
        RemDropdownMenu(
            expanded = menu.isOpen,
            onDismissRequest = menu::close,
            offset = DpOffset.Zero,
            modifier = Modifier.testTag("empty_part_menu")
        ) {
            RemMenuItem(
                text = { Text("New tab") },
                trailingIcon = { ShortcutHint("Ctrl+T") },
                onClick = {
                    menu.close()
                    onNewTab()
                },
                modifier = Modifier.testTag("empty_menu_new_tab")
            )
            RemMenuItem(
                text = { Text("Reopen closed tab") },
                trailingIcon = { ShortcutHint("Alt+Shift+T") },
                enabled = onReopenClosedTab != null,
                onClick = {
                    menu.close()
                    onReopenClosedTab?.invoke()
                },
                modifier = Modifier.testTag("empty_menu_reopen")
            )
            HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
            NewWorkspaceMenuItem(null, text = "New workspace…", actions = workspaceActions, onDismiss = menu::close)
        }
    }
}

// --- one after another in front ---

/**
 * Where a list of tabs stands in each workspace, so that coming back to one finds it as it was
 * left. One list shows them all, one after another: what it shows beside them (the pinned sites, a
 * focused button) stays while they change.
 */
internal class WorkspacePlaces(private var shown: String) {
    private val left = HashMap<String, IntArray>()

    /**
     * Where the list goes on from when another workspace than before is shown now, else null: its
     * first line in sight, and how far that is scrolled. Called before the new lines are laid out,
     * when that is still the old one's [index], scrolled by [offset]. What a [search] found is the
     * same for all of them but its order: it is shown from the top, and has no place to come back to.
     */
    fun goOnFrom(workspaceId: String, index: Int, offset: Int, search: Boolean = false): IntArray? {
        if (workspaceId == shown) return null
        if (!search) left[shown] = intArrayOf(index, offset)
        shown = workspaceId
        return left[workspaceId]?.takeUnless { search } ?: intArrayOf(0, 0)
    }
}

/**
 * Fades in the tabs that a change of workspace brings: what is around them doesn't change, and
 * neither the first tabs shown nor any with Android's animations off fade. Goes on what holds them.
 */
@Composable
internal fun rememberWorkspaceFade(workspaceId: String): Modifier {
    val reduceMotion = rememberReduceMotion()
    val last = remember { arrayOf(workspaceId) }
    val alpha = remember(workspaceId) {
        Animatable(if (reduceMotion || last[0] == workspaceId) 1f else 0f).also { last[0] = workspaceId }
    }
    val spec = RemMotion.defaultEffects<Float>()
    LaunchedEffect(alpha) { alpha.animateTo(1f, spec) }
    // Only while it lasts, so that nobody pays for a layer that does nothing
    val fading by remember(alpha) { derivedStateOf { alpha.value < 1f } }
    return if (fading) Modifier.graphicsLayer { this.alpha = alpha.value } else Modifier
}

// --- the dialogs ---

/**
 * The dialog for [edit]: a new workspace (a name and an icon), another name, another icon, or the
 * question before one with pages open is deleted. It goes away by itself when what it is about has:
 * a page can close its own tab.
 *
 * @param onEnterTaken Enter was taken here: its release must not reach the page once the dialog is gone.
 */
@Composable
internal fun WorkspaceDialog(
    edit: WorkspaceEdit,
    state: BrowserUiState,
    onCreate: (name: String, iconKey: String, moving: WorkspaceMove?) -> Unit,
    onRename: (workspaceId: String, name: String) -> Unit,
    onSetIcon: (workspaceId: String, iconKey: String) -> Unit,
    onDelete: (workspaceId: String) -> Unit,
    onDismiss: () -> Unit,
    onEnterTaken: () -> Unit = {}
) {
    fun find(workspaceId: String) = state.workspaces.firstOrNull { it.id == workspaceId }
    val subject = when (edit) {
        is WorkspaceEdit.New -> null
        is WorkspaceEdit.Rename -> find(edit.workspaceId)
        is WorkspaceEdit.ChangeIcon -> find(edit.workspaceId)
        is WorkspaceEdit.Delete -> find(edit.workspaceId)
    }
    val isThere = when (val moving = (edit as? WorkspaceEdit.New)?.moving) {
        null -> edit is WorkspaceEdit.New || subject != null
        is WorkspaceMove.Tab -> state.tabs.any { it.id == moving.tabId }
        is WorkspaceMove.Group -> state.groupedTabs.group(moving.groupId) != null
    }
    if (!isThere) {
        LaunchedEffect(edit) { onDismiss() }
        return
    }
    if (edit is WorkspaceEdit.Delete && subject != null) {
        DeleteWorkspaceDialog(
            workspace = subject,
            tabs = state.tabs.filter { it.workspaceId == subject.id },
            onConfirm = {
                onDismiss()
                onDelete(subject.id)
            },
            onDismiss = onDismiss
        )
        return
    }

    // The old name all selected: typing replaces it, an arrow key keeps it
    var name by remember(edit) {
        val old = subject?.name.orEmpty()
        mutableStateOf(TextFieldValue(old, TextRange(0, old.length)))
    }
    var iconKey by remember(edit) {
        mutableStateOf(subject?.let { WorkspaceIcons.resolve(it.iconKey) } ?: WorkspaceIcons.next(state.workspaces))
    }
    val showsName = edit !is WorkspaceEdit.ChangeIcon
    val showsIcons = edit !is WorkspaceEdit.Rename
    val valid = !showsName || Workspaces.name(name.text) != null
    val confirm = {
        if (valid) {
            onDismiss()
            when (edit) {
                is WorkspaceEdit.New -> onCreate(name.text, iconKey, edit.moving)
                is WorkspaceEdit.Rename -> onRename(edit.workspaceId, name.text)
                is WorkspaceEdit.ChangeIcon -> onSetIcon(edit.workspaceId, iconKey)
                is WorkspaceEdit.Delete -> Unit
            }
        }
    }
    val nameFocus = remember { FocusRequester() }
    if (showsName) LaunchedEffect(edit) { runCatching { nameFocus.requestFocus() } }
    AlertDialog(
        onDismissRequest = onDismiss,
        // As the groups' dialog, and for the same reasons (TabGroupEditor)
        properties = DialogProperties(usePlatformDefaultWidth = false),
        title = {
            Text(
                text = when (edit) {
                    is WorkspaceEdit.New -> "New workspace"
                    is WorkspaceEdit.Rename -> "Rename workspace"
                    else -> "Change icon"
                },
                style = MaterialTheme.typography.titleMedium
            )
        },
        text = {
            TouchpadAsMouseInDialog()
            // Scrolls where the on-screen keyboard, or a phone lying on its side, leaves little room
            val scroll = rememberScrollState()
            Column(modifier = Modifier.linesWhereCut(scroll).verticalScroll(scroll), verticalArrangement = Arrangement.spacedBy(16.dp)) {
                if (showsName) {
                    DialogNameField(
                        value = name,
                        onValueChange = { name = it.copy(text = it.text.take(TabGroups.MAX_NAME)) },
                        onConfirm = confirm,
                        focusRequester = nameFocus,
                        // Without a name the dialog stays, and gets the release itself
                        onEnterTaken = { if (valid) onEnterTaken() },
                        modifier = Modifier.testTag("workspace_name_field")
                    )
                }
                if (showsIcons) {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        Text(
                            text = "Icon",
                            style = MaterialTheme.typography.labelLarge,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        FolderIconPicker(selected = iconKey, onSelect = { iconKey = it }, icons = WorkspacePictures, testTag = "workspace_icon")
                    }
                }
            }
        },
        confirmButton = {
            PrimaryDialogButton(
                label = when (edit) {
                    is WorkspaceEdit.New -> "Create"
                    is WorkspaceEdit.Rename -> "Rename"
                    else -> "Save"
                },
                enabled = valid,
                onClick = confirm,
                modifier = Modifier.testTag("workspace_dialog_confirm")
            )
        },
        dismissButton = { TextButton(onClick = onDismiss) { Text("Cancel") } },
        modifier = Modifier
            .ignoresKeyPressedBefore()
            .padding(horizontal = 24.dp)
            .testTag("workspace_dialog")
    )
}

/** A line along the edge of what [scroll] scrolls where there is more behind it. Often nothing else tells of that. */
@Composable
private fun Modifier.linesWhereCut(scroll: ScrollState): Modifier {
    val color = MaterialTheme.colorScheme.outline
    return drawWithContent {
        drawContent()
        val width = 1.dp.toPx()
        fun lineAt(y: Float) = drawLine(color, Offset(0f, y), Offset(size.width, y), width)
        if (scroll.canScrollBackward) lineAt(width / 2)
        if (scroll.canScrollForward) lineAt(size.height - width / 2)
    }
}

/** What becomes of the pages open in [tabs] when their workspace is deleted: how many come back, and which don't. */
internal fun deletedTabsText(tabs: List<BrowserTab>): String {
    val pages = tabs.filter { it.holdsPage }
    val kept = pages.count { it.canBeReopened }
    val closing = if (pages.size == 1) "Its tab closes" else "Its ${pages.size} tabs close"
    val back = when {
        kept == 0 -> return "$closing for good."
        kept > MAX_CLOSED_TABS -> "back the first $MAX_CLOSED_TABS, one by one"
        kept < pages.size -> if (kept == 1) "back 1 of them" else "back $kept of them, one by one"
        else -> if (kept == 1) "it back" else "them back, one by one"
    }
    val privateGone = if (pages.any { it.isPrivate }) " Private tabs don't come back." else ""
    return "$closing. Reopen closed tab brings $back.$privateGone"
}

/**
 * Asks before a workspace with pages open goes, and says how to get them back. With a keyboard,
 * Enter means Cancel at first: where the buttons stand one above the other, Compose would begin with
 * the one that deletes.
 */
@Composable
private fun DeleteWorkspaceDialog(workspace: Workspace, tabs: List<BrowserTab>, onConfirm: () -> Unit, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = {
            Text(
                text = "Delete “${workspace.name}”?",
                style = MaterialTheme.typography.titleMedium,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        },
        text = {
            TouchpadAsMouseInDialog()
            Text(
                text = deletedTabsText(tabs),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        },
        confirmButton = {
            TextButton(
                onClick = onConfirm,
                colors = ButtonDefaults.textButtonColors(contentColor = MaterialTheme.colorScheme.error),
                modifier = Modifier.testTag("delete_workspace_confirm")
            ) { Text("Delete workspace") }
        },
        dismissButton = {
            // Asked for in the dialog's own window: until that is there, it counts as used by touch,
            // where a button takes no focus
            val cancelFocus = remember { FocusRequester() }
            LaunchedEffect(Unit) { runCatching { cancelFocus.requestFocus() } }
            TextButton(onClick = onDismiss, modifier = Modifier.focusRequester(cancelFocus).testTag("delete_workspace_cancel")) { Text("Cancel") }
        },
        modifier = Modifier
            .ignoresKeyPressedBefore()
            .testTag("delete_workspace_dialog")
    )
}
