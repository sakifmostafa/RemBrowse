package com.rembrowser.rembrowse.ui.components

import com.rembrowser.rembrowse.model.GroupedTabs
import com.rembrowser.rembrowse.model.TabGroups
import com.rembrowser.rembrowse.model.TabRow
import com.rembrowser.rembrowse.model.TabSlot

/** A line of the rail's list, of which the part from [top] to [bottom] is in sight. */
internal data class RailLine(val row: TabRow, val top: Float, val bottom: Float) {
    val middle: Float
        get() = (top + bottom) / 2
}

/**
 * What letting go on the rail would do: put what is dragged at [slot]. A tab would be in the
 * slot's group there, or in none; a group goes in front of the slot's tab, or to the end.
 *
 * @param lineY where to draw the line that marks the place; null on the heading of a collapsed
 *   group, which is lit instead: the tab goes to its end, out of sight.
 */
internal data class RailDrop(val slot: TabSlot, val lineY: Float?)

/**
 * The part of a line that counts as its edge: at a heading's upper and lower one is the place
 * beside the group, not in it, and so far outside the lines the pointer is still at the nearest.
 */
private const val EDGE = 0.25f

/**
 * What letting go of [dragged] at the height [y] would do, with [lines] in sight of the list the
 * rail shows of [content]; null where it would change nothing. Pure, so the places are tested
 * without a screen.
 *
 * - A tab goes before or after the tab under it, by the half the pointer is on, and into its group.
 * - On a heading it goes into the group: first in an open one, last in a collapsed one. At the
 *   heading's upper edge it goes in front of the group, and at a collapsed one's lower edge behind it.
 * - Below the last tab it goes to the end, in no group: the way out of a group that is last.
 * - Anywhere else outside the lines in sight, where no line would show what happens, nothing does:
 *   over the buttons and the pinned sites above them, or below them while more tabs follow.
 * - A group, and a tab that can't be in the group under it (a private one among others), goes
 *   before or after the group as a whole.
 */
internal fun railDropAt(y: Float, lines: List<RailLine>, content: GroupedTabs, dragged: DraggedItem): RailDrop? {
    if (lines.isEmpty()) return null
    val at = lines.indexOfLast { it.top <= y }.coerceAtLeast(0)
    val line = lines[at]
    val groupId = line.row.groupId
    val places = RailPlaces(lines, content)
    val tab = (dragged as? DraggedItem.Tab)?.let { content.tab(it.tabId) }
    val reach = lines.maxOf { it.bottom - it.top } * EDGE
    val drop = when {
        y > line.bottom && at == lines.lastIndex && places.nothingAfter(at) -> RailDrop(TabSlot(), places.edgeBelow(at))
        y < line.top - reach || y > line.bottom + reach -> return null
        tab == null || groupId == null || !TabGroups.canHold(content, groupId, tab) -> places.beside(at, y)
        line.row is TabRow.Tab -> places.within(groupId, line.row.tab.id, at, after = y > line.middle)
        else -> places.onHeading((line.row as TabRow.Heading).group.isCollapsed, groupId, at, y)
    }
    val changed = when (dragged) {
        is DraggedItem.Tab -> TabGroups.move(content, dragged.tabId, drop.slot)
        is DraggedItem.Group -> TabGroups.moveGroup(content, dragged.groupId, drop.slot.beforeTabId)
    }
    return drop.takeIf { changed.tabs != content.tabs }
}

/** The group a line belongs to, as its heading or one of its tabs. */
private val TabRow.groupId: String?
    get() = when (this) {
        is TabRow.Heading -> group.id
        is TabRow.Tab -> group?.id
    }

/** The places between [lines], and the tabs of [content] they stand for. */
private class RailPlaces(private val lines: List<RailLine>, private val content: GroupedTabs) {

    fun edgeAbove(at: Int): Float =
        if (at == 0) lines[0].top else (lines[at - 1].bottom + lines[at].top) / 2

    fun edgeBelow(at: Int): Float =
        if (at == lines.lastIndex) lines[at].bottom else edgeAbove(at + 1)

    /** Whether no tab comes after the line [at], in sight or not. */
    fun nothingAfter(at: Int): Boolean = tabAfter(at) == null

    /** Before or after the loose tab of the line [at], or its group as a whole, in no group. */
    fun beside(at: Int, y: Float): RailDrop {
        val (first, last) = block(at)
        return if (y > (lines[first].top + lines[last].bottom) / 2) behind(at) else inFrontOf(at)
    }

    /** Before the tab [tabId] of the group [groupId], on the line [at], or [after] it. */
    fun within(groupId: String, tabId: String, at: Int, after: Boolean): RailDrop {
        if (!after) return RailDrop(TabSlot(groupId, tabId), edgeAbove(at))
        val mates = content.tabsIn(groupId)
        val next = mates.getOrNull(mates.indexOfFirst { it.id == tabId } + 1)
        return RailDrop(TabSlot(groupId, next?.id), edgeBelow(at))
    }

    /** On the heading of the group [groupId], on the line [at]: into the group, or beside it at the heading's edges. */
    fun onHeading(collapsed: Boolean, groupId: String, at: Int, y: Float): RailDrop {
        val line = lines[at]
        val edge = (line.bottom - line.top) * EDGE
        return when {
            y < line.top + edge -> inFrontOf(at)
            !collapsed -> RailDrop(TabSlot(groupId, content.tabsIn(groupId).firstOrNull()?.id), edgeBelow(at))
            // Not with a tab of the group in sight below the heading: that edge is inside the group
            y > line.bottom - edge && block(at).second == at -> behind(at)
            else -> RailDrop(TabSlot(groupId), lineY = null)
        }
    }

    private fun inFrontOf(at: Int): RailDrop = RailDrop(TabSlot(beforeTabId = firstTab(at)), edgeAbove(block(at).first))

    private fun behind(at: Int): RailDrop = RailDrop(TabSlot(beforeTabId = tabAfter(at)), edgeBelow(block(at).second))

    /** The first and the last line in sight of the group the line [at] belongs to; itself for a loose tab. */
    private fun block(at: Int): Pair<Int, Int> {
        val groupId = lines[at].row.groupId ?: return at to at
        return lines.indexOfFirst { it.row.groupId == groupId } to lines.indexOfLast { it.row.groupId == groupId }
    }

    private fun firstTab(at: Int): String? = when (val groupId = lines[at].row.groupId) {
        null -> (lines[at].row as TabRow.Tab).tab.id
        else -> content.tabsIn(groupId).firstOrNull()?.id
    }

    private fun tabAfter(at: Int): String? {
        val groupId = lines[at].row.groupId
        val last = if (groupId != null) {
            content.tabs.indexOfLast { it.groupId == groupId }
        } else {
            content.tabs.indexOfFirst { it.id == firstTab(at) }
        }
        return content.tabs.getOrNull(last + 1)?.id
    }
}
