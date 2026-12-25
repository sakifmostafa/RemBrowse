package com.rembrowser.rembrowse.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.snap
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.ExpandMore
import androidx.compose.material.icons.outlined.MoreVert
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.onPlaced
import androidx.compose.ui.layout.positionInParent
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.TabGroups
import com.rembrowser.rembrowse.model.TabRow
import com.rembrowser.rembrowse.model.WorkspaceRow
import com.rembrowser.rembrowse.ui.theme.RemMotion

/** What the tab switcher's grid is made of: the list's lines, and the end of a group. */
internal sealed interface SwitcherCell {
    val key: String

    data class Row(val row: TabRow) : SwitcherCell {
        override val key: String
            get() = row.key
    }

    /** Between the last tab of the group [groupId] and a loose tab. */
    data class GroupEnd(val groupId: String) : SwitcherCell {
        override val key: String
            get() = "end:$groupId"
    }
}

/** [rows] as cells, with the end of each group marked that has a loose tab after it. */
internal fun switcherCells(rows: List<TabRow>): List<SwitcherCell> = buildList {
    var group: String? = null
    for (row in rows) {
        val next = when (row) {
            is TabRow.Heading -> row.group.id
            is TabRow.Tab -> row.group?.id
        }
        if (group != null && next == null) add(SwitcherCell.GroupEnd(group))
        add(SwitcherCell.Row(row))
        group = next
    }
}

/**
 * Keeps the tab switcher where somebody is looking while a tab goes elsewhere: by itself its [grid]
 * follows the first cell in sight to wherever that is moved.
 */
internal class SwitcherPlace(private val grid: LazyGridState, private var tabs: List<BrowserTab>) {
    /** The cell a screen reader's Move up or Move down is moving. It stays in its place on the screen, and the others pass it. */
    var stepped: String? = null

    /** Called when other tabs, or [cells] of them, are shown, before the grid lays them out. */
    fun show(cells: List<SwitcherCell>, tabsNow: List<BrowserTab>) {
        if (tabsNow === tabs) return
        val moved = TabGroups.regrouped(tabs, tabsNow)
        tabs = tabsNow
        val inSight = grid.layoutInfo.visibleItemsInfo
        val staying = when {
            stepped != null -> inSight.filter { it.key == stepped }
            moved != null && inSight.firstOrNull()?.key == moved -> inSight.drop(1)
            else -> return
        }
        stepped = null
        for (cell in staying) {
            val index = cells.indexOfFirst { it.key == cell.key }
            // As far below the upper edge as it was
            if (index >= 0) return grid.requestScrollToItem(index, -cell.offset.y)
        }
    }
}

/**
 * The heading of a group's section in the tab switcher, across the grid: a tap folds or unfolds
 * the group, and its menu, the same as on the rail, has a button of its own besides the long press
 * and the right-click, which nothing on a phone would tell of.
 */
@Composable
internal fun SwitcherGroupHeading(
    row: TabRow.Heading,
    actions: TabGroupActions,
    /** One place down (1) or up (-1), with its tabs, for a screen reader. */
    onStep: (delta: Int) -> Unit,
    /** All of them, read when its menu offers those it can go to. */
    workspaces: () -> List<WorkspaceRow>,
    workspaceActions: WorkspaceActions,
    modifier: Modifier = Modifier
) {
    val group = row.group
    val colors = MaterialTheme.colorScheme
    val shape = MaterialTheme.shapes.medium
    var showMenu by remember { mutableStateOf(false) }
    val chevronTurn by animateFloatAsState(
        targetValue = if (group.isCollapsed) 0f else 180f,
        animationSpec = if (rememberReduceMotion()) snap() else RemMotion.defaultSpatial(),
        label = "groupChevron"
    )
    val step by rememberUpdatedState(onStep)
    val moves = remember { moveActions { step(it) } }
    Row(modifier = modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        Row(
            modifier = Modifier
                .weight(1f)
                .keyboardFocusRing(shape)
                .clip(shape)
                .contextMenuTrigger { showMenu = true }
                .touchLongPress("More options") { showMenu = true }
                .clickable(interactionSource = null, indication = ringOutsideRipple(), role = Role.Button) {
                    actions.setCollapsed(group.id, !group.isCollapsed)
                }
                .semantics {
                    heading()
                    contentDescription = groupLabel(group, row.tabCount, row.isPrivate)
                    stateDescription = if (group.isCollapsed) "Collapsed" else "Expanded"
                    customActions = moves
                }
                .testTag("switcher_group_${group.id}")
                .heightIn(min = 48.dp)
                .padding(horizontal = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            TabGroupChip(group, size = 32.dp)
            // The number of tabs goes below a name that has no room beside it
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(12.dp),
                itemVerticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.weight(1f, fill = false)
            ) {
                Text(
                    text = groupTitle(group, row.isPrivate),
                    style = MaterialTheme.typography.titleSmall,
                    color = colors.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    text = tabCountLabel(row.tabCount),
                    style = MaterialTheme.typography.labelLarge,
                    color = colors.onSurfaceVariant,
                    maxLines = 1
                )
            }
            Icon(
                imageVector = Icons.Outlined.ExpandMore,
                contentDescription = null,
                tint = colors.onSurfaceVariant,
                modifier = Modifier
                    .size(20.dp)
                    .graphicsLayer { rotationZ = chevronTurn }
            )
        }
        Box {
            RemIconButton(
                icon = Icons.Outlined.MoreVert,
                label = "Options for ${group.displayName}",
                onClick = { showMenu = true },
                modifier = Modifier.testTag("switcher_group_menu_${group.id}")
            )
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
}

/** Between two rows and two columns of the grid, and from its sides to its cards. */
internal val SwitcherGap = 12.dp
internal val SwitcherSidePadding = 4.dp

/**
 * The line in a group's colour beside its cards, as on the rail: at the start of each row of them,
 * and over the gap to the row above, so that it is one line from the heading down.
 */
@Composable
internal fun Modifier.switcherGroupLine(color: Color?): Modifier {
    if (color == null) return this
    // Not between two columns, where it would part the group's own cards
    var firstInRow by remember { mutableStateOf(false) }
    val density = LocalDensity.current
    val rtl = LocalLayoutDirection.current == LayoutDirection.Rtl
    return this
        .onPlaced { card ->
            val left = card.positionInParent().x
            val fromStart = if (rtl) (card.parentLayoutCoordinates?.size?.width ?: 0) - left - card.size.width else left
            firstInRow = fromStart < with(density) { SwitcherSidePadding.toPx() + 1f }
        }
        .drawBehind {
            if (!firstInRow) return@drawBehind
            val width = 3.dp.toPx()
            val outside = SwitcherSidePadding.toPx() + width
            // Over the end of the line above, whose round corners would leave a notch between the two
            val above = SwitcherGap.toPx() + width
            drawRoundRect(
                color = color,
                topLeft = Offset(if (rtl) size.width + outside - width else -outside, -above),
                size = Size(width, size.height + above),
                cornerRadius = CornerRadius(width / 2)
            )
        }
}
