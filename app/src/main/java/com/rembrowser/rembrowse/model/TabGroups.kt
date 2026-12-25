package com.rembrowser.rembrowse.model

import java.text.BreakIterator

/**
 * Tabs that belong together, under one heading on the rail and in the tab switcher. Which tabs a
 * group holds is said by each tab ([BrowserTab.groupId]), so a tab is in one group at most. What
 * always holds between tabs and groups is kept by [TabGroups].
 *
 * Whether it is a group of private tabs is no field of its own: it is what its tabs are
 * ([GroupedTabs.isPrivate]), so the two can't disagree.
 *
 * @param name may be empty: the group is then called by its colour ([displayName]).
 * @param colorKey one of [TabGroupColors.keys]. Kept as saved even when this version doesn't know
 *   it, as a folder's icon is, and drawn in grey then ([TabGroupColors.resolve]).
 * @param isCollapsed only its heading shows, with those of its tabs that are on screen in a pane.
 */
data class TabGroup(
    val id: String,
    val name: String = "",
    val colorKey: String = TabGroupColors.DEFAULT,
    val isCollapsed: Boolean = false
) {
    /** What its heading and the menus call it: its name, or "Blue group" without one. Never blank. */
    val displayName: String
        get() = name.ifBlank { "${TabGroupColors.label(colorKey)} group" }

    /** The same within a sentence: "group \u201cWork\u201d", or "blue group". */
    val phrase: String
        get() = if (name.isBlank()) "${TabGroupColors.label(colorKey).lowercase()} group" else "group \u201c$name\u201d"

    /** The first character of its name, for the narrow rail; null for a group without a name. */
    val initial: String?
        get() {
            val text = name.trim()
            if (text.isEmpty()) return null
            // One character as the eye counts them: an emoji can be several in the string
            val characters = BreakIterator.getCharacterInstance().apply { setText(text) }
            return text.substring(0, characters.next()).uppercase()
        }
}

/**
 * The colours a group can have, by the stable key that is saved: never an ordinal, so the list can
 * be reordered and grown. The colours themselves are the theme's (TabGroupTones), and no group is
 * told by its colour alone.
 */
object TabGroupColors {
    const val DEFAULT = "grey"

    private val labels = linkedMapOf(
        "blue" to "Blue",
        "rose" to "Rose",
        "green" to "Green",
        "purple" to "Purple",
        "teal" to "Teal",
        DEFAULT to "Grey"
    )

    /** Every key, in the order the picker shows them and new groups take them. */
    val keys: List<String> = labels.keys.toList()

    /** [key] when it is one of [keys], otherwise grey. */
    fun resolve(key: String?): String = key?.takeIf { it in keys } ?: DEFAULT

    /** The colour's name, for the picker and for a group without a name of its own. */
    fun label(key: String?): String = labels.getValue(resolve(key))

    /** The colour a new group beside [groups] starts with: the first of those used least. */
    fun next(groups: List<TabGroup>): String {
        val used = groups.groupingBy { resolve(it.colorKey) }.eachCount()
        return keys.minBy { used[it] ?: 0 }
    }
}

/** The tabs and their groups together, as the rules of [TabGroups] take and return them. */
data class GroupedTabs(val tabs: List<BrowserTab>, val groups: List<TabGroup> = emptyList()) {
    fun tab(tabId: String?): BrowserTab? = tabs.firstOrNull { it.id == tabId }

    fun group(groupId: String?): TabGroup? = groups.firstOrNull { it.id == groupId }

    fun groupOf(tabId: String?): TabGroup? = group(tab(tabId)?.groupId)

    fun tabsIn(groupId: String): List<BrowserTab> = tabs.filter { it.groupId == groupId }

    /** Whether [groupId] is a group of private tabs, of which nothing may leave the window. */
    fun isPrivate(groupId: String): Boolean = tabs.any { it.groupId == groupId && it.isPrivate }
}

val BrowserUiState.groupedTabs: GroupedTabs
    get() = GroupedTabs(tabs, tabGroups)

fun BrowserUiState.withGroupedTabs(content: GroupedTabs): BrowserUiState =
    copy(tabs = content.tabs, tabGroups = content.groups)

/**
 * A place among the tabs, as a drop on the rail names it: before the tab [beforeTabId], or at the
 * end when there is none; in the group [groupId], or in no group.
 */
data class TabSlot(val groupId: String? = null, val beforeTabId: String? = null)

/** One line of the list of tabs, as the rail and the tab switcher show it. */
sealed interface TabRow {
    /** The heading of [group], which holds [tabCount] tabs whether they show or not. */
    data class Heading(val group: TabGroup, val tabCount: Int, val isPrivate: Boolean) : TabRow

    /** A tab, in [group] or in none. */
    data class Tab(val tab: BrowserTab, val group: TabGroup? = null) : TabRow
}

/**
 * The rules of tab groups. Pure, so what happens to the order of tabs is tested without a screen.
 *
 * What always holds, for every function here that is given tabs for which it holds:
 * - a tab names a group that exists, or none;
 * - the tabs of a group stand next to each other;
 * - a group holds private tabs or ordinary ones, never both;
 * - a group has at least one tab;
 * - no tab is ever lost.
 */
object TabGroups {
    /** Long enough for any sensible name; the headings cut it short with an ellipsis anyway. */
    const val MAX_NAME = 40

    /** A group's name as typed, trimmed. Unlike a folder's it may be empty, and is when nobody could see it. */
    fun groupName(input: String): String {
        val name = input.trim().take(MAX_NAME)
        // Not half of a character that takes two
        val whole = (if (name.lastOrNull()?.isHighSurrogate() == true) name.dropLast(1) else name).trim()
        return if (whole.codePoints().anyMatch(::canBeSeen)) whole else ""
    }

    /** Not a space of whatever width, a character that only steers those around it, or one of the letters drawn as nothing. */
    private fun canBeSeen(codePoint: Int): Boolean = when (Character.getType(codePoint).toByte()) {
        Character.SPACE_SEPARATOR, Character.LINE_SEPARATOR, Character.PARAGRAPH_SEPARATOR,
        Character.CONTROL, Character.FORMAT, Character.NON_SPACING_MARK, Character.ENCLOSING_MARK -> false
        else -> codePoint !in BLANK_LETTERS
    }

    /** The fillers of Hangul and Braille's cell without a dot. */
    private val BLANK_LETTERS = setOf(0x115F, 0x1160, 0x2800, 0x3164, 0xFFA0)

    /**
     * [content] with the rules above put right where they are broken. A group's tabs come together
     * where the first of them is, so a loose tab put between two of them ends up after the group;
     * a tab that can't stay in its group is loose. The groups come in the order they are shown.
     *
     * Saved tabs go through it when they are loaded, and every change below ends with it: each only
     * says where a tab goes.
     */
    fun tidied(content: GroupedTabs): GroupedTabs {
        val groups = content.groups.distinctBy { it.id }.associateBy { it.id }
        val members = LinkedHashMap<String, MutableList<BrowserTab>>()
        val tabs = content.tabs.map { tab ->
            val group = groups[tab.groupId] ?: return@map if (tab.groupId == null) tab else tab.copy(groupId = null)
            val mates = members.getOrPut(group.id) { mutableListOf() }
            if (mates.isNotEmpty() && mates.first().isPrivate != tab.isPrivate) {
                tab.copy(groupId = null)
            } else {
                tab.also { mates += it }
            }
        }
        val shown = HashSet<String>()
        val together = tabs.flatMap { tab ->
            when {
                tab.groupId == null -> listOf(tab)
                shown.add(tab.groupId) -> members.getValue(tab.groupId)
                else -> emptyList()
            }
        }
        return GroupedTabs(together, members.keys.map(groups::getValue))
    }

    /**
     * With the new [tab]. One a page opened in the tab [openerTabId] goes into that tab's group,
     * unless one of the two is private and the other isn't: right after that tab when it is shown
     * at once. In the background ([BrowserTab.openedFromTabId]) several may be opened one after
     * another, and they stand in that order: at the group's end without [afterTabId], else right
     * after the opener and those opened from it before.
     *
     * Any other tab stands in no group: right after [afterTabId], or after that tab's group, or at
     * the end without one.
     */
    fun open(
        content: GroupedTabs,
        tab: BrowserTab,
        afterTabId: String? = null,
        openerTabId: String? = null
    ): GroupedTabs {
        val opener = content.tab(openerTabId)
        val groupId = opener?.takeIf { it.isPrivate == tab.isPrivate }?.groupId
        val after = when {
            groupId == null -> content.tabs.indexOfFirst { it.id == afterTabId }
            tab.openedFromTabId == null -> content.tabs.indexOf(opener)
            afterTabId == null -> content.tabs.lastIndex
            else -> content.lastOpenedFrom(opener)
        }
        return content.placing(tab, if (after < 0) content.tabs.size else after + 1, groupId)
    }

    /**
     * Where the last of the tabs opened from [opener] is, or [opener] itself without any: those of
     * its group that follow it without a gap, with the ones opened from them in turn.
     */
    private fun GroupedTabs.lastOpenedFrom(opener: BrowserTab): Int {
        val index = tabs.indexOf(opener)
        val family = hashSetOf<String?>(opener.id)
        return index + tabs.drop(index + 1)
            .takeWhile { it.groupId == opener.groupId && (it.openedFromTabId ?: it.openerTabId) in family && family.add(it.id) }
            .size
    }

    /** Without the tab [tabId]; its group goes with the last of its tabs. */
    fun close(content: GroupedTabs, tabId: String): GroupedTabs =
        tidied(content.copy(tabs = content.tabs.filterNot { it.id == tabId }))

    /**
     * With [tab], closed before, open again. When it was in a [group] that is still there, it goes
     * back to its place among the group's tabs, [groupIndex], wherever the group stands by now; the
     * group's name and colour stay as they are. When the group is gone it comes back with the tab,
     * expanded, at [index] in the list; so the next tab closed with it finds it there. A tab that
     * was in none goes back to [index].
     */
    fun reopen(content: GroupedTabs, tab: BrowserTab, index: Int, group: TabGroup? = null, groupIndex: Int = 0): GroupedTabs {
        if (group == null) return content.placing(tab, index, null)
        val first = content.tabs.indexOfFirst { it.groupId == group.id }
        if (first >= 0) return content.placing(tab, first + groupIndex.coerceIn(0, content.tabs.size), group.id)
        return content.copy(groups = content.groups + group.copy(isCollapsed = false)).placing(tab, index, group.id)
    }

    /**
     * With the tab [tabId] moved to [slot]. Nothing happens when it can't go there: into a group
     * that is gone, or a private tab among ordinary ones.
     */
    fun move(content: GroupedTabs, tabId: String, slot: TabSlot): GroupedTabs {
        val from = content.tabs.indexOfFirst { it.id == tabId }
        if (from < 0) return content
        val tab = content.tabs[from]
        if (slot.groupId != null && !canHold(content, slot.groupId, tab)) return content
        val rest = content.copy(tabs = content.tabs - tab)
        val before = when {
            slot.beforeTabId == tabId -> from
            // Within a group of which it is the only tab there is nowhere else to go
            slot.groupId != null && rest.tabsIn(slot.groupId).isEmpty() -> from
            else -> rest.tabs.indexOfFirst { it.id == slot.beforeTabId }
        }
        return rest.placing(tab, if (before < 0) rest.tabs.size else before, slot.groupId)
    }

    /**
     * With the group [groupId] and all its tabs moved before the tab [beforeTabId], or before the
     * group that tab is in; at the end without one.
     */
    fun moveGroup(content: GroupedTabs, groupId: String, beforeTabId: String?): GroupedTabs {
        val (moved, rest) = content.tabs.partition { it.groupId == groupId }
        val target = content.tab(beforeTabId)
        if (moved.isEmpty() || target?.groupId == groupId) return content
        val before = when {
            target == null -> rest.size
            target.groupId == null -> rest.indexOf(target)
            else -> rest.indexOfFirst { it.groupId == target.groupId }
        }
        return tidied(content.copy(tabs = rest.take(before) + moved + rest.drop(before)))
    }

    /**
     * With the tab [tabId] one step further down the list ([delta] 1) or up (-1), as it looks on
     * the rail: past the next tab; at its group's end out of the group; from beside an open group
     * into it. A collapsed group, or one it can't be in, is passed as a whole. In a collapsed group
     * the tabs that aren't [onScreen] are no steps: it would look as if nothing happened.
     */
    fun step(content: GroupedTabs, tabId: String, delta: Int, onScreen: Collection<String> = emptyList()): GroupedTabs {
        val index = content.tabs.indexOfFirst { it.id == tabId }
        val tab = content.tabs.getOrNull(index) ?: return content
        val ahead = if (delta > 0) content.tabs.drop(index + 1) else content.tabs.take(index).asReversed()
        val next = ahead.firstOrNull { tab.groupId == null || it.groupId != tab.groupId || !isHidden(content, it.id, onScreen) }
        val nextGroup = content.group(next?.groupId)
        return when {
            tab.groupId != null && next?.groupId != tab.groupId ->
                if (delta > 0) remove(content, tabId) else move(content, tabId, TabSlot(beforeTabId = content.tabsIn(tab.groupId).first().id))
            next == null -> content
            nextGroup == null || nextGroup.id == tab.groupId -> {
                val rest = content.tabs - tab
                val at = rest.indexOf(next) + if (delta > 0) 1 else 0
                tidied(content.copy(tabs = rest.take(at) + tab + rest.drop(at)))
            }
            !nextGroup.isCollapsed && canHold(content, nextGroup.id, tab) ->
                tidied(content.copy(tabs = content.tabs.map { if (it.id == tabId) it.copy(groupId = nextGroup.id) else it }))
            else -> moveGroup(content, nextGroup.id, beforeTabId = if (delta > 0) tabId else content.tabs.getOrNull(index + 1)?.id)
        }
    }

    /** With the group [groupId] past the tab or the group next to it: the one below ([delta] 1) or above (-1). */
    fun stepGroup(content: GroupedTabs, groupId: String, delta: Int): GroupedTabs {
        val first = content.tabs.indexOfFirst { it.groupId == groupId }
        val last = content.tabs.indexOfLast { it.groupId == groupId }
        if (first < 0) return content
        if (delta < 0) {
            return content.tabs.getOrNull(first - 1)?.let { moveGroup(content, groupId, it.id) } ?: content
        }
        val next = content.tabs.getOrNull(last + 1) ?: return content
        val afterNext = content.tabs.drop(last + 1).firstOrNull { it.id != next.id && (next.groupId == null || it.groupId != next.groupId) }
        return moveGroup(content, groupId, afterNext?.id)
    }

    /**
     * With the new [group] holding the tab [tabId] alone: where it is, or after the group it was
     * in the middle of.
     */
    fun create(content: GroupedTabs, group: TabGroup, tabId: String): GroupedTabs = tidied(
        GroupedTabs(content.tabs.map { if (it.id == tabId) it.copy(groupId = group.id) else it }, content.groups + group)
    )

    /** With the tab [tabId] as the last one of the group [groupId]; unchanged when it can't be in it. */
    fun add(content: GroupedTabs, tabId: String, groupId: String): GroupedTabs =
        if (content.tab(tabId)?.groupId == groupId) content else move(content, tabId, TabSlot(groupId = groupId))

    /** With the tab [tabId] in no group: where it is at either end of its group, else after it. */
    fun remove(content: GroupedTabs, tabId: String): GroupedTabs =
        tidied(content.copy(tabs = content.tabs.map { if (it.id == tabId) it.copy(groupId = null) else it }))

    /** Without the group [groupId]; its tabs stay where they are, loose. */
    fun ungroup(content: GroupedTabs, groupId: String): GroupedTabs =
        tidied(content.copy(groups = content.groups.filterNot { it.id == groupId }))

    /** With the group [groupId] renamed, recoloured, collapsed or expanded by [change]. */
    fun change(content: GroupedTabs, groupId: String, change: (TabGroup) -> TabGroup): GroupedTabs =
        content.copy(groups = content.groups.map { if (it.id == groupId) change(it).copy(id = groupId) else it })

    /**
     * The one tab that is in another group in [after] than in [before], or in one or in none now:
     * the tab somebody just moved into a group or out of it. Null without one, and with several,
     * as after a group was ungrouped.
     */
    fun regrouped(before: List<BrowserTab>, after: List<BrowserTab>): String? {
        if (before === after) return null
        val groups = before.associate { it.id to it.groupId }
        return after.filter { it.id in groups && groups[it.id] != it.groupId }.singleOrNull()?.id
    }

    /** Whether [tab] may be in the group [groupId]: it is there, and its tabs are private if [tab] is, and not if it isn't. */
    fun canHold(content: GroupedTabs, groupId: String, tab: BrowserTab): Boolean =
        content.group(groupId) != null && content.tabsIn(groupId).all { it.isPrivate == tab.isPrivate }

    /** The groups [tab] can be put in: not the one it is in, and none of the other kind (see [canHold]). */
    fun choicesFor(content: GroupedTabs, tab: BrowserTab): List<TabGroup> =
        content.groups.filter { it.id != tab.groupId && canHold(content, it.id, tab) }

    /**
     * With [tab], which isn't among the tabs, at [index] in the group [groupId]; as near to that
     * index as the group's own tabs are, and loose when it can't be in that group.
     */
    private fun GroupedTabs.placing(tab: BrowserTab, index: Int, groupId: String?): GroupedTabs {
        val held = groupId?.takeIf { canHold(this, it, tab) }
        val first = if (held == null) -1 else tabs.indexOfFirst { it.groupId == held }
        val at = if (first < 0) index.coerceIn(0, tabs.size) else index.coerceIn(first, tabs.indexOfLast { it.groupId == held } + 1)
        return tidied(copy(tabs = tabs.toMutableList().apply { add(at, tab.copy(groupId = held)) }))
    }

    /** Whether the tab [tabId] is out of sight: in a collapsed group, and not [onScreen] in a pane. */
    fun isHidden(content: GroupedTabs, tabId: String, onScreen: Collection<String>): Boolean =
        tabId !in onScreen && content.groupOf(tabId)?.isCollapsed == true

    /**
     * The lines the rail shows: every loose tab, and each group's heading with its tabs below, or
     * for a collapsed group only those of them that are [onScreen] in a pane.
     */
    fun rows(content: GroupedTabs, onScreen: Collection<String>): List<TabRow> {
        if (content.groups.isEmpty()) return content.tabs.map { TabRow.Tab(it) }
        val rows = mutableListOf<TabRow>()
        var heading: String? = null
        for (tab in content.tabs) {
            val group = content.group(tab.groupId)
            if (group != null && group.id != heading) {
                rows += TabRow.Heading(group, content.tabsIn(group.id).size, tab.isPrivate)
            }
            heading = group?.id
            if (group?.isCollapsed != true || tab.id in onScreen) rows += TabRow.Tab(tab, group)
        }
        return rows
    }
}
