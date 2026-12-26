package com.rembrowser.rembrowse.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerType
import androidx.compose.ui.input.pointer.isPrimaryPressed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.LocalPinnableContainer
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.PaneDropTarget
import com.rembrowser.rembrowse.model.TabGroup
import com.rembrowser.rembrowse.model.TabSlot
import kotlin.math.roundToInt

/** What is dragged from the rail: a tab, or a group with all its tabs. */
sealed interface DraggedItem {
    data class Tab(val tabId: String) : DraggedItem
    data class Group(val groupId: String) : DraggedItem
}

/** Where what was dragged was let go. */
sealed interface TabDrop {
    /** On a pane, which shows the tab or splits for it. Tabs only. */
    data class OnPane(val target: PaneDropTarget) : TabDrop

    /** On the rail, at a place among the tabs. */
    data class OnRail(val slot: TabSlot) : TabDrop

    /** On the web panels' icons: its page becomes one. Tabs only. */
    data object OnPanels : TabDrop
}

/** The rail's side of a drag: whether a root position is over it, and what letting go there would do. */
internal class RailDropZone(
    val contains: (position: Offset) -> Boolean,
    val dropAt: (position: Offset, dragged: DraggedItem) -> RailDrop?
)

/** The web panels' icons at the foot of the rail: which root positions are level with them, and whose pages they take. */
internal class PanelDropZone(val contains: (position: Offset) -> Boolean, val takes: (tabId: String) -> Boolean)

/**
 * A tab or a group being dragged from the rail, onto the panes (a tab) or to another place among
 * the tabs. The rail's tiles feed it the pointer; the pane grid and the rail each tell it what
 * lies under the pointer, and draw the landing spot.
 */
@Stable
class TabDragState {
    /** What is in the air, or null when nothing is being dragged. */
    var dragged by mutableStateOf<DraggedItem?>(null)
        private set

    val draggedTabId: String?
        get() = (dragged as? DraggedItem.Tab)?.tabId

    /** Where the pointer is, in the coordinates of the Compose root. */
    var position by mutableStateOf(Offset.Zero)
        private set

    /** Set by the pane grid: what dropping a given tab at a root position would do. */
    internal var hitTest by mutableStateOf<((position: Offset, tabId: String) -> PaneDropTarget?)?>(null)

    /** Set by the rail. */
    internal var railZone by mutableStateOf<RailDropZone?>(null)

    /** Set by the web panels' icons. */
    internal var panelZone by mutableStateOf<PanelDropZone?>(null)

    /** Whether a tab is over those icons, which are no place among the tabs. */
    internal val isOverPanels: Boolean
        get() = draggedTabId != null && isOverRail && panelZone?.contains(position) == true

    /** Whether its page would become a web panel if it were let go now. */
    internal val becomesPanel: Boolean
        get() = isOverPanels && draggedTabId?.let { panelZone?.takes(it) } == true

    /** Whether something is being dragged and still over the rail, which may lie over a pane. */
    val isOverRail: Boolean
        get() = dragged != null && railZone?.contains(position) == true

    /** The pane the dragged tab would land on if it were let go now. */
    val target: PaneDropTarget?
        get() {
            val tabId = draggedTabId ?: return null
            return if (isOverRail) null else hitTest?.invoke(position, tabId)
        }

    /** Where among the tabs it would land; null where letting go would change nothing. */
    internal val railTarget: RailDrop?
        get() {
            val item = dragged ?: return null
            return if (isOverRail && !isOverPanels) railZone?.dropAt(position, item) else null
        }

    fun start(item: DraggedItem, position: Offset) {
        dragged = item
        this.position = position
    }

    fun moveTo(position: Offset) {
        this.position = position
    }

    /** Ends the drag and returns where it was dropped, if something comes of it there. */
    fun finish(): TabDrop? {
        val dropped = TabDrop.OnPanels.takeIf { becomesPanel }
            ?: railTarget?.let { TabDrop.OnRail(it.slot) }
            ?: target?.let { TabDrop.OnPane(it) }
        dragged = null
        return dropped
    }

    fun cancel() {
        dragged = null
    }
}

/**
 * Makes a rail tile the start of a tab drag, without taking its click or its menu away.
 *
 * With a mouse, pressing and moving starts the drag. With a finger the tile sits in a list that
 * scrolls, so a drag only starts once the finger has rested for a long press: the tile's menu
 * opens as always, and moving on from there picks the tab up ([onDragStart] closes the menu).
 * Until a drag starts nothing is consumed, so taps, long presses and scrolling work as before.
 * While it is in the air the tile stays in the list, however far the list scrolls under it: the
 * gesture is the tile's, and would end with it.
 */
fun Modifier.tabDragSource(
    item: DraggedItem,
    dragState: TabDragState,
    onDragStart: () -> Unit,
    onDrop: (TabDrop) -> Unit
): Modifier = composed {
    var coordinates by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val latestOnDragStart by rememberUpdatedState(onDragStart)
    val latestOnDrop by rememberUpdatedState(onDrop)
    val haptics = LocalHapticFeedback.current
    val listItem = LocalPinnableContainer.current
    if (dragState.dragged == item) {
        DisposableEffect(listItem) {
            val pinned = listItem?.pin()
            onDispose { pinned?.release() }
        }
    }

    onGloballyPositioned { coordinates = it }
        .pointerInput(item, dragState) {
            awaitEachGesture {
                // The Initial pass comes before the tile's own click handling, so a drag can
                // take the gesture over by consuming it.
                val down = awaitFirstDown(requireUnconsumed = false, pass = PointerEventPass.Initial)
                val isMouse = down.type == PointerType.Mouse
                // Only the primary button drags; a touchpad's right click comes as a finger
                val buttons = currentEvent.buttons
                if (!buttons.isPrimaryPressed && (isMouse || buttons.hasOtherThanPrimary())) return@awaitEachGesture
                // Haptics only for a finger on the screen
                val byFinger = isFingerPress(down.type, buttons)

                fun toRoot(local: Offset): Offset =
                    coordinates?.takeIf { it.isAttached }?.localToRoot(local) ?: local

                var dragging = false
                try {
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Initial)
                        val change = event.changes.firstOrNull { it.id == down.id } ?: break
                        if (!change.pressed) {
                            // A gesture taken away, by the system or because the tile left the
                            // screen, ends in a release that is consumed already (Compose's
                            // SuspendingPointerInputFilter.kt, onCancelPointerInput): no drop
                            if (dragging && !change.isConsumed) {
                                change.consume()
                                dragging = false
                                dragState.moveTo(toRoot(change.position))
                                dragState.finish()?.let { target ->
                                    if (byFinger) haptics.performHapticFeedback(HapticFeedbackType.Confirm)
                                    latestOnDrop(target)
                                }
                            }
                            break
                        }
                        if (!dragging && (change.position - down.position).getDistance() > viewConfiguration.touchSlop) {
                            val heldMillis = change.uptimeMillis - down.uptimeMillis
                            // A finger that moves straight away is scrolling the rail
                            if (!isMouse && heldMillis < viewConfiguration.longPressTimeoutMillis) break
                            dragging = true
                            dragState.start(item, toRoot(change.position))
                            // The long press already buzzed (the tile's menu); this marks the lift-off
                            if (byFinger) haptics.performHapticFeedback(HapticFeedbackType.GestureThresholdActivate)
                            latestOnDragStart()
                        }
                        if (dragging) {
                            dragState.moveTo(toRoot(change.position))
                            change.consume()
                        }
                    }
                } finally {
                    // The gesture was taken away (or the tile left the screen) mid-drag
                    if (dragging && dragState.dragged == item) dragState.cancel()
                }
            }
        }
}

/** A small label that follows the pointer during a drag, naming the tab or the group in the air. */
@Composable
fun BoxScope.TabDragGhost(dragState: TabDragState, tabs: List<BrowserTab>, groups: List<TabGroup> = emptyList()) {
    val dragged = dragState.dragged ?: return
    val tab = tabs.firstOrNull { it.id == dragState.draggedTabId }
    val group = groups.firstOrNull { it.id == (dragged as? DraggedItem.Group)?.groupId }
    if (tab == null && group == null) return
    val groupTabs = tabs.filter { group != null && it.groupId == group.id }
    val colors = MaterialTheme.colorScheme
    var origin by remember { mutableStateOf(Offset.Zero) }
    Box(
        modifier = Modifier
            .matchParentSize()
            .onGloballyPositioned { origin = it.positionInRoot() }
            // Decoration only: the rail tile already says what is being dragged
            .clearAndSetSemantics { }
    ) {
        Row(
            modifier = Modifier
                .offset {
                    val nudge = 14.dp.roundToPx()
                    IntOffset(
                        (dragState.position.x - origin.x).roundToInt() + nudge,
                        (dragState.position.y - origin.y).roundToInt() + nudge
                    )
                }
                .shadow(6.dp, MaterialTheme.shapes.medium)
                .clip(MaterialTheme.shapes.medium)
                .background(colors.surface)
                .border(1.dp, colors.primary, MaterialTheme.shapes.medium)
                .padding(horizontal = 10.dp, vertical = 6.dp)
                .testTag("tab_drag_ghost"),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            if (tab != null) TabIcon(tab = tab) else if (group != null) TabGroupChip(group)
            Text(
                text = if (tab != null) tabTitle(tab) else group?.let { groupTitle(it, isPrivate = groupTabs.any(BrowserTab::isPrivate)) }.orEmpty(),
                style = MaterialTheme.typography.labelLarge,
                color = colors.onSurface,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.widthIn(max = 180.dp)
            )
            if (group != null) {
                Text(
                    text = tabCountLabel(groupTabs.size),
                    style = MaterialTheme.typography.labelMedium,
                    color = colors.onSurfaceVariant,
                    maxLines = 1
                )
            }
        }
    }
}
