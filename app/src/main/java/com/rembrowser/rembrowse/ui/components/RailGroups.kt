package com.rembrowser.rembrowse.ui.components

import androidx.compose.animation.core.AnimationSpec
import androidx.compose.animation.core.animate
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.scrollBy
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.LazyListState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.key.KeyEvent
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventType
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.rembrowser.rembrowse.model.GroupedTabs
import com.rembrowser.rembrowse.model.TabGroup
import com.rembrowser.rembrowse.model.TabRow
import com.rembrowser.rembrowse.model.WorkspaceRow
import com.rembrowser.rembrowse.ui.theme.RemMotion
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.collectLatest
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.mapLatest
import kotlinx.coroutines.launch

/** What a line of the rail or the switcher is known by: a tab's id, or a heading's key ([groupRowKey]). */
internal val TabRow.key: String
    get() = when (this) {
        is TabRow.Heading -> groupRowKey(group.id)
        is TabRow.Tab -> tab.id
    }

internal fun groupRowKey(groupId: String): String = "group:$groupId"

/** Where the rail and its list of tabs are in the window, noted as they are laid out, for what is dragged over them. */
internal class RailPlacement {
    var rail: LayoutCoordinates? = null
    var list: LayoutCoordinates? = null

    /** Whether the root position [position] is over the rail, or no further than [slack] beside it. */
    fun isOver(position: Offset, slack: Float): Boolean {
        val rail = rail?.takeIf { it.isAttached } ?: return false
        return position.x - rail.positionInRoot().x in -slack..rail.size.width + slack
    }

    /** How far down the list the root position [position] is; above its upper end less than 0. */
    fun inList(position: Offset): Float? = list?.takeIf { it.isAttached }?.let { position.y - it.positionInRoot().y }
}

/**
 * How far beside the rail drawn over the page what is dragged still counts as over it: a hand
 * moving a tab up or down the rail that slips off its edge doesn't close the rail.
 */
private val FloatingRailSlack = 24.dp

/** Tells [dragState] what is under the pointer on the rail, whose list shows [rows] of [content]. */
@Composable
internal fun RailDropTarget(
    dragState: TabDragState,
    placement: RailPlacement,
    listState: LazyListState,
    rows: List<TabRow>,
    content: GroupedTabs,
    /** The expanded rail is open over the page. */
    floatingOpen: Boolean
) {
    val rowsByKey by rememberUpdatedState(remember(rows) { rows.associateBy { it.key } })
    val shown by rememberUpdatedState(content)
    val slack by rememberUpdatedState(with(LocalDensity.current) { if (floatingOpen) FloatingRailSlack.toPx() else 0f })
    DisposableEffect(dragState, placement, listState) {
        val zone = RailDropZone(
            contains = { placement.isOver(it, slack) },
            dropAt = { position, dragged ->
                val list = listState.layoutInfo
                val lines = list.visibleItemsInfo.mapNotNull { item ->
                    // Of a line cut off at an end of the list, only what shows
                    val top = item.offset.coerceAtLeast(list.viewportStartOffset)
                    val bottom = (item.offset + item.size).coerceAtMost(list.viewportEndOffset)
                    rowsByKey[item.key]?.let { RailLine(it, top.toFloat(), bottom.toFloat()) }
                }
                placement.inList(position)?.let { railDropAt(it, lines, shown, dragged) }
            }
        )
        dragState.railZone = zone
        onDispose { if (dragState.railZone === zone) dragState.railZone = null }
    }
}

/** How long the room of a folded group stays after a finger or a key: enough to see it and press again. */
internal const val ROOM_KEPT_MILLIS = 1_500L

/**
 * Room kept free under the last line of the rail's list. A list that is scrolled and gets shorter
 * pulls its lines down to fill the rail: with a group folded near its end that takes the heading
 * just clicked along, and a second click in the same place would open a tab. So the group's lines
 * leave their room behind for as long as that click is likely: while the mouse rests on the rail,
 * and otherwise for [ROOM_KEPT_MILLIS] or until something else is done.
 *
 * It is on its way out from the start ([keepUnder]), and only held up by what is sure to end
 * ([keptFor]). Waiting for a sign to give it back would leave it behind: a finger and a key never
 * say that they are done, nor does a mouse that leaves by the window's edge or for a menu.
 */
@Stable
internal class KeptRoom(
    private val list: LazyListState,
    private val density: Density,
    private val scope: CoroutineScope,
    /** How the lines come down into it; without one, at once. */
    private val glide: () -> AnimationSpec<Float>?
) : PaddingValues {
    private var height by mutableFloatStateOf(0f)
    private var givingBack: Job? = null

    private var mouseRests by mutableStateOf(false)
    private var isPressed by mutableStateOf(false)
    private var isOver by mutableStateOf(false)

    /** The menus open over the list. Their lines may not move, or they would move along. */
    val menus = OpenMenus()

    /** How much longer it stays if nothing more happens; null for as long as it is needed. */
    private val keptFor: Long?
        get() = when {
            mouseRests || isPressed || menus.areOpen || list.isScrollInProgress -> null
            isOver -> 0L
            else -> ROOM_KEPT_MILLIS
        }

    /** What a pointer does on the rail, which is [width] wide. */
    fun onPointer(event: PointerEvent, width: Int) {
        val change = event.changes.firstOrNull() ?: return
        isPressed = event.changes.any { it.pressed }
        when (event.type) {
            PointerEventType.Press -> mouseRests = !isFingerPress(change.type, event.buttons)
            // Hovering events follow if it is still here. After a press the system took away it may not be
            PointerEventType.Release -> mouseRests = false
            // Unpressed, so it hovers, which no finger does
            PointerEventType.Enter, PointerEventType.Move, PointerEventType.Scroll -> if (!change.pressed) mouseRests = true
            PointerEventType.Exit -> {
                mouseRests = false
                // Out to the page. By the window's edge, for a menu and while the wheel turns, it
                // may be back at once
                if (change.position.x !in 0f..width.toFloat()) isOver = true
            }
        }
    }

    /** A key went down in the rail: the mouse isn't what is used now, wherever it rests. */
    fun onKeyDown(event: KeyEvent) {
        mouseRests = false
        if (!event.isPress()) isOver = true
    }

    /** Another tab was chosen, opened or closed. The mouse may still go on where it is. */
    fun onSomethingElse() {
        isOver = true
    }

    /** How much of it the list shows. */
    private fun inSight(): Float {
        val info = list.layoutInfo
        val last = info.visibleItemsInfo.lastOrNull()?.takeIf { it.index == info.totalItemsCount - 1 } ?: return 0f
        return (info.viewportEndOffset - last.offset - last.size).coerceAtLeast(0).toFloat()
    }

    /**
     * What it takes for the heading [key] to stay where it is now that a click folded or unfolded
     * its group and [linesBelow] lines are under it, [pitch] apart. Called with the new lines and
     * before they are laid out: any earlier, a pointer event in between would lay out the old ones
     * with it.
     */
    fun keepUnder(key: String, linesBelow: Int, pitch: Dp) {
        val heading = list.layoutInfo.visibleItemsInfo.firstOrNull { it.key == key } ?: return
        val room = list.layoutInfo.viewportEndOffset - heading.offset - heading.size - linesBelow * with(density) { pitch.toPx() }
        givingBack?.cancel()
        // At its start the list stays where it is, however short it gets
        height = room.coerceIn(0f, if (list.canScrollBackward) Float.MAX_VALUE else height)
        isOver = false
        givingBack = if (height > 0f) scope.launch { giveBack() } else null
    }

    /** Once it is no longer needed, the lines come down into it. */
    @OptIn(ExperimentalCoroutinesApi::class)
    private suspend fun giveBack() {
        snapshotFlow { keptFor }.mapLatest { if (it == null) awaitCancellation() else delay(it) }.first()
        // Only ever less of it: under a list that no longer fills the rail there is more in sight
        // than was kept, and a spring goes a little past its end
        animate(minOf(height, inSight()), 0f, animationSpec = glide() ?: snap()) { value, _ ->
            height = value.coerceIn(0f, height)
        }
    }

    /** At once: the lines it was kept for aren't shown any more. */
    fun drop() {
        givingBack?.cancel()
        height = 0f
    }

    /** What of it was scrolled out of sight is gone: there is nothing to scroll back to. */
    suspend fun shrinkWhenScrolled() {
        snapshotFlow { if (list.isScrollInProgress) inSight() else height }.collect { height = minOf(height, it) }
    }

    override fun calculateBottomPadding(): Dp = with(density) { height.toDp() }
    override fun calculateTopPadding(): Dp = 0.dp
    override fun calculateLeftPadding(layoutDirection: LayoutDirection): Dp = 0.dp
    override fun calculateRightPadding(layoutDirection: LayoutDirection): Dp = 0.dp
}

/** The list of the rail's lines, over the [room] kept under them. */
@Composable
internal fun RailLines(state: LazyListState, room: KeptRoom, modifier: Modifier = Modifier, content: LazyListScope.() -> Unit) {
    CompositionLocalProvider(LocalOpenMenus provides room.menus) {
        LazyColumn(
            state = state,
            contentPadding = room,
            modifier = modifier,
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(RailRowGap),
            content = content
        )
    }
}

/**
 * The heading of a group on the rail: a click opens or closes the group, a right-click or a long
 * press opens its menu, and it can be dragged, with all its tabs, to another place.
 *
 * On the collapsed rail it is a tile in the group's colour with its letter, over how many tabs it
 * has and which way it is folded; on the expanded one a chip with the letter, and the rest beside
 * it. While a tab dragged along the rail would land in the group, the sign turns solid ([lit]).
 */
@Composable
internal fun RailGroupHeading(
    row: TabRow.Heading,
    showTitle: Boolean,
    lit: Boolean,
    reduceMotion: Boolean,
    actions: TabGroupActions,
    /** A click on it folds (true) or unfolds the group. */
    onSetCollapsed: (Boolean) -> Unit,
    /** One place down (1) or up (-1), with its tabs: a screen reader's way to drag it. */
    onStep: (delta: Int) -> Unit,
    dragState: TabDragState?,
    onDrop: (TabDrop) -> Unit,
    /** All of them, read when its menu offers those it can go to. */
    workspaces: () -> List<WorkspaceRow>,
    workspaceActions: WorkspaceActions,
    modifier: Modifier = Modifier,
    /** How the row comes in with another workspace. */
    fade: Modifier = Modifier
) {
    val group = row.group
    val dragged = DraggedItem.Group(group.id)
    var showMenu by remember { mutableStateOf(false) }
    val step by rememberUpdatedState(onStep)
    val moves = remember { moveActions { step(it) } }
    val chevronTurn by animateFloatAsState(
        targetValue = if (group.isCollapsed) 0f else 180f,
        animationSpec = if (reduceMotion) snap() else RemMotion.defaultSpatial(),
        label = "groupChevron"
    )
    val chevron = @Composable { color: Color, size: Dp ->
        Icon(
            imageVector = Icons.Outlined.ExpandMore,
            contentDescription = null,
            tint = color,
            modifier = Modifier
                .size(size)
                .graphicsLayer { rotationZ = chevronTurn }
        )
    }
    Box(modifier = fade) {
        RailTile(
            label = groupLabel(group, row.tabCount, row.isPrivate),
            tooltip = "${groupTitle(group, row.isPrivate)}, ${tabCountLabel(row.tabCount)}",
            selected = false,
            highlighted = lit || dragState?.dragged == dragged,
            role = Role.Button,
            onClick = { onSetCollapsed(!group.isCollapsed) },
            onOpenMenu = { showMenu = true },
            title = groupTitle(group, row.isPrivate),
            showTitle = showTitle,
            titleTag = "rail_group_title_${group.id}",
            stateDescription = if (group.isCollapsed) "Collapsed" else "Expanded",
            accessibilityActions = moves,
            titleEnd = {
                val color = MaterialTheme.colorScheme.onSurfaceVariant
                Text("${row.tabCount}", style = MaterialTheme.typography.labelMedium, color = color, maxLines = 1)
                chevron(color, 18.dp)
            },
            modifier = modifier
                .semantics { heading() }
                .testTag("rail_group_${group.id}")
                .then(
                    if (dragState != null) {
                        // A long press opened the menu before the finger moved on
                        Modifier.tabDragSource(dragged, dragState, onDragStart = { showMenu = false }, onDrop = onDrop)
                    } else {
                        Modifier
                    }
                )
        ) {
            if (showTitle) {
                TabGroupChip(group, size = 28.dp, lit = lit)
                if (row.isPrivate) PrivateBadge(Modifier.align(Alignment.BottomEnd).padding(2.dp))
            } else {
                TallGroupChip(group, row.tabCount, row.isPrivate, lit) { chevron(it, 14.dp) }
            }
        }
        TabGroupMenu(
            group = group,
            isPrivate = row.isPrivate,
            expanded = showMenu,
            onDismiss = { showMenu = false },
            actions = actions,
            workspaces = workspaces,
            workspaceActions = workspaceActions
        )
    }
}

/** A heading on the collapsed rail: all of its tile in the group's colour, with the letter over the count. */
@Composable
private fun BoxScope.TallGroupChip(
    group: TabGroup,
    tabCount: Int,
    isPrivate: Boolean,
    lit: Boolean,
    chevron: @Composable (Color) -> Unit
) {
    val tones = tabGroupTones(group.colorKey, MaterialTheme.colorScheme)
    val shape = MaterialTheme.shapes.medium
    val content = if (lit) tones.onLine else tones.onContainer
    Column(
        modifier = Modifier
            .fillMaxSize()
            .background(if (lit) tones.line else tones.container, shape)
            .border(1.dp, tones.line, shape),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        TabGroupGlyph(group, content, MaterialTheme.typography.labelLarge.copy(lineHeight = 18.sp))
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = "$tabCount",
                style = glyphStyle(MaterialTheme.typography.labelSmall.copy(lineHeight = 14.sp)),
                color = content,
                maxLines = 1
            )
            chevron(content)
        }
    }
    if (isPrivate) PrivateBadge(Modifier.align(Alignment.TopEnd).padding(1.dp))
}

/** The line beside a group's tabs runs between the active tab's bar (3dp) and the tiles (8dp in). */
private val GroupLineInset = 4.dp
private val GroupLineWidth = 2.dp

/**
 * The line in a group's colour beside each of its tabs, up to the row above, so that together they
 * are one line from the heading down. Nothing without a [color], for a tab in no group.
 */
internal fun Modifier.tabGroupLine(color: Color?): Modifier = if (color == null) this else drawBehind {
    val width = GroupLineWidth.toPx()
    val inset = GroupLineInset.toPx()
    val above = RailRowGap.toPx() + 1.dp.toPx()
    drawRoundRect(
        color = color,
        topLeft = Offset(if (layoutDirection == LayoutDirection.Rtl) size.width - inset - width else inset, -above),
        size = Size(width, size.height + above),
        cornerRadius = CornerRadius(width / 2)
    )
}

/**
 * Draws over the rail's list the place where what is dragged along it would go ([RailDrop.lineY]).
 * In a group the line is in its colour ([groupColor]) and grows out of the line beside its tabs;
 * outside one it is the accent's, with a dot at its start: shape as well as colour tells them apart.
 */
internal fun Modifier.railDropLine(dragState: TabDragState?, looseColor: Color, groupColor: (groupId: String) -> Color): Modifier {
    if (dragState == null) return this
    return drawWithContent {
        drawContent()
        val drop = dragState.railTarget ?: return@drawWithContent
        val y = drop.lineY ?: return@drawWithContent
        val groupId = drop.slot.groupId
        val color = if (groupId != null) groupColor(groupId) else looseColor
        val rtl = layoutDirection == LayoutDirection.Rtl
        fun x(fromStart: Float) = if (rtl) size.width - fromStart else fromStart
        val start = (if (groupId != null) GroupLineInset else RailTileInset).toPx()
        val stroke = 3.dp.toPx()
        drawLine(color, Offset(x(start), y), Offset(x(size.width - RailTileInset.toPx()), y), stroke)
        if (groupId == null) drawCircle(color, radius = 4.dp.toPx(), center = Offset(x(start), y))
    }
}

/** How near its ends the list starts to scroll under what is dragged, and how fast at most, in dp a second. */
private val DragScrollReach = 40.dp
private val DragScrollSpeed = 600.dp

/** Held near an end this long first, so that picking up the last tab in sight doesn't run off with the list. */
private const val DragScrollDelayMillis = 250L

/**
 * Scrolls the rail's list while what is dragged is held near its upper or lower end, the faster
 * the nearer, until there is no more to scroll. [pointerY] is where the pointer is in the list, or
 * null while nothing is dragged over the rail.
 */
@Composable
internal fun ScrollDuringDrag(state: LazyListState, pointerY: () -> Float?) {
    val density = LocalDensity.current
    val reach = with(density) { DragScrollReach.toPx() }
    val fastest = with(density) { DragScrollSpeed.toPx() }
    val latestY by rememberUpdatedState(pointerY)
    LaunchedEffect(state, reach, fastest) {
        // Pixels a second; 0 for none
        fun speed(): Float {
            val y = latestY() ?: return 0f
            val height = state.layoutInfo.viewportSize.height.toFloat()
            // On a list hardly taller than that, its middle third stays still
            val edge = minOf(reach, height / 3)
            if (edge <= 0f) return 0f
            return when {
                y < edge && state.canScrollBackward -> -fastest * ((edge - y) / edge).coerceAtMost(1f)
                y > height - edge && state.canScrollForward -> fastest * ((y - height + edge) / edge).coerceAtMost(1f)
                else -> 0f
            }
        }
        snapshotFlow { speed() != 0f }.collectLatest { atAnEnd ->
            if (!atAnEnd) return@collectLatest
            delay(DragScrollDelayMillis)
            var before = withFrameNanos { it }
            while (true) {
                val now = withFrameNanos { it }
                val moved = state.scrollBy(speed() * (now - before) / 1_000_000_000f)
                before = now
                if (moved == 0f && speed() == 0f) break
            }
        }
    }
}
