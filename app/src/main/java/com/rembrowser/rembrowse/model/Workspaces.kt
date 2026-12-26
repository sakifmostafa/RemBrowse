package com.rembrowser.rembrowse.model

/**
 * A separate set of tabs, with groups and a split of its own. One is in front: the rail and the tab
 * switcher show its tabs, the panes its pages. Which tabs it holds is said by each tab
 * ([BrowserTab.workspaceId]), so a tab is in exactly one; a group is in that of its tabs. What
 * always holds between them is kept by [Workspaces].
 *
 * @param name never blank ([Workspaces.name]).
 * @param iconKey one of [WorkspaceIcons.keys]. Kept as saved even when this version doesn't know
 *   it, as a folder's icon is, and drawn as the default then ([WorkspaceIcons.resolve]).
 */
data class Workspace(
    val id: String,
    val name: String,
    val iconKey: String = WorkspaceIcons.DEFAULT
) {
    companion object {
        const val FIRST_ID = "main"

        /**
         * The one everybody has. It shows nowhere until there is a second one, and as long as it is
         * the only one, and as it was made, nothing about workspaces is saved.
         */
        val FIRST = Workspace(FIRST_ID, "Main")
    }
}

/** The icons a workspace can have, by the stable key that is saved. The pictures are the UI's (WorkspaceUi). */
object WorkspaceIcons {
    const val DEFAULT = "workspace"

    /** Every key, in the order the picker shows them and new workspaces take them. */
    val keys: List<String> = listOf(
        DEFAULT,
        "work",
        "home",
        "book",
        "person",
        "school",
        "code",
        "chat",
        "news",
        "shopping",
        "finance",
        "travel",
        "video",
        "music",
        "games",
        "star"
    )

    /** [key] when it is one of [keys], otherwise the default. */
    fun resolve(key: String?): String = key?.takeIf { it in keys } ?: DEFAULT

    /**
     * The icon a new workspace beside [workspaces] starts with: the first of those used least. On
     * the narrow rail the icon alone says which workspace is in front.
     */
    fun next(workspaces: List<Workspace>): String {
        val used = workspaces.groupingBy { resolve(it.iconKey) }.eachCount()
        return keys.minBy { used[it] ?: 0 }
    }
}

/** The panes of a workspace, kept while another one is in front. */
data class WorkspacePanes(val layout: PaneNode, val activePaneIndex: Int = 0)

/** A workspace as its menu shows it. */
data class WorkspaceRow(
    val workspace: Workspace,
    val tabCount: Int,
    val isCurrent: Boolean = false,
    /** One of its tabs makes sound. */
    val isPlaying: Boolean = false,
    /** Private tabs are open in it. What they left behind only goes with the last one anywhere. */
    val hasPrivateTabs: Boolean = false
)

/** The workspace in front. */
val BrowserUiState.workspace: Workspace
    get() = workspaces.firstOrNull { it.id == workspaceId } ?: workspaces.first()

/** The tabs of the workspace [workspaceId], in their order. */
fun BrowserUiState.tabsOf(workspaceId: String = this.workspaceId): List<BrowserTab> =
    tabs.filter { it.workspaceId == workspaceId }

/** The tabs of the workspace [workspaceId] with their groups, for the rules of [TabGroups], which know one list of tabs. */
fun BrowserUiState.contentOf(workspaceId: String = this.workspaceId): GroupedTabs {
    val own = tabsOf(workspaceId)
    val groupIds = own.mapNotNullTo(HashSet()) { it.groupId }
    return GroupedTabs(own, tabGroups.filter { it.id in groupIds })
}

/** The panes of the workspace [workspaceId]: those on screen, or as it was left. Null when there is no such workspace. */
fun BrowserUiState.panesOf(workspaceId: String): WorkspacePanes? =
    if (workspaceId == this.workspaceId) WorkspacePanes(layout, activePaneIndex) else otherPanes[workspaceId]

fun BrowserUiState.withPanes(workspaceId: String, panes: WorkspacePanes): BrowserUiState =
    if (workspaceId == this.workspaceId) {
        copy(layout = panes.layout, activePaneIndex = panes.activePaneIndex)
    } else {
        copy(otherPanes = otherPanes + (workspaceId to panes))
    }

/** With the tabs and groups of the workspace [workspaceId] changed by one of the rules of [TabGroups]. */
fun BrowserUiState.changingTabs(workspaceId: String, change: (GroupedTabs) -> GroupedTabs): BrowserUiState {
    val contents = workspaces.map { contentOf(it.id).let { own -> if (it.id == workspaceId) change(own) else own } }
    return copy(tabs = contents.flatMap { it.tabs }, tabGroups = contents.flatMap { it.groups })
}

/** What the workspaces that aren't in front are called, by id: said beside a tab found in one of them. */
val BrowserUiState.otherWorkspaceNames: Map<String, String>
    get() = workspaces.filterNot { it.id == workspaceId }.associate { it.id to it.name }

/** The lines of the workspaces' menu, in their order. */
val BrowserUiState.workspaceRows: List<WorkspaceRow>
    get() = workspaces.map { workspace ->
        val own = tabsOf(workspace.id)
        WorkspaceRow(
            workspace = workspace,
            tabCount = own.size,
            isCurrent = workspace.id == workspaceId,
            isPlaying = own.any { tabSounds[it.id] == TabSound.PLAYING },
            hasPrivateTabs = own.any { it.isPrivate }
        )
    }

/**
 * The rules of workspaces. Pure, as those of [TabGroups], which go on ruling the tabs within each.
 *
 * What always holds, for every function here that is given a state for which it holds:
 * - there is at least one workspace, no two have the same id, and one that is there is in front;
 * - a tab is in one of them, and the tabs of each stand next to each other, in the order of the
 *   workspaces;
 * - the tabs of a group are in one workspace;
 * - every workspace has panes, the one in front in [BrowserUiState.layout] and the others in
 *   [BrowserUiState.otherPanes], which show only its own tabs; so it has at least one tab;
 * - no tab is ever lost.
 */
object Workspaces {
    /** What a workspace is called whose saved name can't be read. */
    private const val UNNAMED = "Workspace"

    /** A workspace's name as typed, trimmed and cut as a group's is; null for a blank one, which it can't have. */
    fun name(input: String): String? = TabGroups.groupName(input).ifEmpty { null }

    /** With the workspace [workspaceId] in front, as it was left; the one in front until now is kept as it is. */
    fun goTo(state: BrowserUiState, workspaceId: String): BrowserUiState {
        val panes = state.otherPanes[workspaceId] ?: return state
        return state.copy(
            layout = panes.layout,
            activePaneIndex = panes.activePaneIndex,
            workspaceId = workspaceId,
            otherPanes = state.otherPanes - workspaceId + (state.workspaceId to WorkspacePanes(state.layout, state.activePaneIndex))
        )
    }

    /** The workspace after the one in front ([delta] 1) or before it (-1), going round at either end. */
    fun next(state: BrowserUiState, delta: Int): String {
        val index = state.workspaces.indexOfFirst { it.id == state.workspaceId }
        return state.workspaces[Math.floorMod(index + delta, state.workspaces.size)].id
    }

    /** With the new [workspace] after the others, not in front, holding only the tab [startPage]. */
    fun create(state: BrowserUiState, workspace: Workspace, startPage: BrowserTab): BrowserUiState =
        state.copy(workspaces = state.workspaces + workspace)
            .withPanes(workspace.id, WorkspacePanes(PaneNode.Leaf(startPage.id)))
            .changingTabs(workspace.id) { GroupedTabs(listOf(startPage.copy(workspaceId = workspace.id, groupId = null))) }

    /** With the workspace [workspaceId] renamed or given another icon by [change]. */
    fun change(state: BrowserUiState, workspaceId: String, change: (Workspace) -> Workspace): BrowserUiState =
        state.copy(workspaces = state.workspaces.map { if (it.id == workspaceId) change(it).copy(id = workspaceId) else it })

    /**
     * Without the workspace [workspaceId] and all its tabs. Was it in front, the one after it is
     * now, or the one before the last. The only one stays.
     */
    fun delete(state: BrowserUiState, workspaceId: String): BrowserUiState {
        val index = state.workspaces.indexOfFirst { it.id == workspaceId }
        if (index < 0 || state.workspaces.size < 2) return state
        val neighbour = state.workspaces.getOrNull(index + 1) ?: state.workspaces[index - 1]
        val there = if (workspaceId == state.workspaceId) goTo(state, neighbour.id) else state
        return there.changingTabs(workspaceId) { GroupedTabs(emptyList()) }.copy(
            workspaces = there.workspaces.filterNot { it.id == workspaceId },
            otherPanes = there.otherPanes - workspaceId
        )
    }

    /**
     * Without the tab [tabId]. A pane that showed it, in whichever workspace, shows another tab of
     * that workspace ([standInFor]), or without one a [startPage].
     */
    fun close(state: BrowserUiState, tabId: String, startPage: (workspaceId: String) -> BrowserTab): BrowserUiState {
        val tab = state.groupedTabs.tab(tabId) ?: return state
        return state.fillingPanesOf(listOf(tab), startPage).changingTabs(tab.workspaceId) { TabGroups.close(it, tabId) }
    }

    /**
     * With the page that opened the tab [tabId] in front of it, which is about to close, as when a
     * popup window closes: in its pane, or with the focus if that was there and the page is on screen
     * beside it. The pane made for a link beside that page goes then, or has its tab back
     * ([BrowserTab.besidePlace]), also when that page is gone. So too in a workspace that isn't in
     * front: it is found that way later.
     */
    fun returnToOpener(state: BrowserUiState, tabId: String): BrowserUiState {
        val tab = state.groupedTabs.tab(tabId) ?: return state
        val panes = state.panesOf(tab.workspaceId)?.takeIf { it.layout.contains(tabId) } ?: return state
        val opener = state.openerOf(tab)?.id
        val focused = panes.layout.tabIds.getOrNull(panes.activePaneIndex)
        val layout = when {
            opener != null && !panes.layout.contains(opener) -> panes.layout.replaceTab(tabId, opener)
            tab.besidePlace != null -> state.givingBack(tab, tab.besidePlace, panes.layout)
            else -> panes.layout
        }
        val focus = layout.tabIds.indexOf(if (focused == tabId) opener else focused)
        val returned = WorkspacePanes(layout, if (focus >= 0) focus else panes.activePaneIndex.coerceAtMost(layout.paneCount - 1))
        return if (returned == panes) state else state.withPanes(tab.workspaceId, returned)
    }

    /** [layout] as it was before [tab] got its [place] there. Its pane stays if it is the only one. */
    private fun BrowserUiState.givingBack(tab: BrowserTab, place: BesidePlace, layout: PaneNode): PaneNode {
        val before = (place as? BesidePlace.InsteadOf)?.tabId
            ?.takeIf { id -> !layout.contains(id) && groupedTabs.tab(id)?.workspaceId == tab.workspaceId }
        return if (before != null) layout.replaceTab(tab.id, before) else layout.remove(tab.id) ?: layout
    }

    /**
     * With the tab [tabId] in the workspace [workspaceId] instead of its own: at the end, in no
     * group. A pane that showed it is filled as if it had closed; nothing else on screen changes, in
     * either workspace.
     */
    fun moveTab(
        state: BrowserUiState,
        tabId: String,
        workspaceId: String,
        startPage: (workspaceId: String) -> BrowserTab
    ): BrowserUiState = state.moving(state.tabs.filter { it.id == tabId }, null, workspaceId, startPage)

    /** With the whole group [groupId] in the workspace [workspaceId], as [moveTab] moves a tab. */
    fun moveGroup(
        state: BrowserUiState,
        groupId: String,
        workspaceId: String,
        startPage: (workspaceId: String) -> BrowserTab
    ): BrowserUiState {
        val content = state.groupedTabs
        return state.moving(content.tabsIn(groupId), content.group(groupId), workspaceId, startPage)
    }

    private fun BrowserUiState.moving(
        moved: List<BrowserTab>,
        group: TabGroup?,
        workspaceId: String,
        startPage: (workspaceId: String) -> BrowserTab
    ): BrowserUiState {
        val from = moved.firstOrNull()?.workspaceId ?: return this
        if (from == workspaceId || workspaces.none { it.id == workspaceId }) return this
        val movedIds = moved.mapTo(HashSet()) { it.id }
        return fillingPanesOf(moved, startPage)
            .changingTabs(from) { rest -> TabGroups.tidied(rest.copy(tabs = rest.tabs.filterNot { it.id in movedIds })) }
            .changingTabs(workspaceId) { there ->
                val arriving = moved.map { it.copy(workspaceId = workspaceId, groupId = group?.id) }
                TabGroups.tidied(GroupedTabs(there.tabs + arriving, there.groups + listOfNotNull(group)))
            }
    }

    /**
     * With every pane that shows one of [leaving], which are about to go, showing the tab that suits
     * it best of those that stay in its workspace, or without one a [startPage] at the end. Every
     * other pane keeps its tab, so the layout doesn't reshuffle.
     */
    private fun BrowserUiState.fillingPanesOf(
        leaving: List<BrowserTab>,
        startPage: (workspaceId: String) -> BrowserTab
    ): BrowserUiState = leaving.fold(this) { state, tab ->
        val panes = state.panesOf(tab.workspaceId)?.takeIf { it.layout.contains(tab.id) } ?: return@fold state
        val standIn = state.standInFor(tab.id, panes.layout.tabIds) { other -> leaving.none { it.id == other.id } }
        val next = standIn ?: startPage(tab.workspaceId)
        val filled = if (standIn == null) state.changingTabs(tab.workspaceId) { TabGroups.open(it, next) } else state
        filled.withPanes(tab.workspaceId, panes.copy(layout = panes.layout.replaceTab(tab.id, next.id)))
    }

    /**
     * Where a closed tab goes when it is opened again: to its group, if that is still there in any
     * workspace; else to its own workspace, or one of the same name made since. Null when that is
     * gone too.
     */
    fun homeOf(state: BrowserUiState, closed: ClosedTab): String? =
        closed.group?.let { group -> state.tabs.firstOrNull { it.groupId == group.id }?.workspaceId }
            ?: state.workspaces.firstOrNull { it.id == closed.workspaceId }?.id
            ?: state.workspaces.firstOrNull { it.name.equals(closed.workspaceName, ignoreCase = true) }?.id

    /**
     * [saved] with the rules above put right where they are broken; its panes are looked at when they
     * are shown. A tab whose workspace isn't there goes to the one in front, so none is lost: neither
     * those of a version without workspaces, nor any of a damaged state. A group is where the first
     * of its tabs is, and any that is elsewhere is loose.
     */
    fun tidied(saved: PersistedBrowserState): PersistedBrowserState {
        val workspaces = saved.workspaces
            .distinctBy { it.id }
            .map { it.copy(name = name(it.name) ?: UNNAMED) }
            .ifEmpty { listOf(Workspace.FIRST) }
        val ids = workspaces.map { it.id }
        val current = saved.workspaceId.takeIf { it in ids } ?: ids.first()
        val homes = HashMap<String, String>()
        val tabs = saved.tabs.map { tab ->
            val workspaceId = tab.workspaceId.takeIf { it in ids } ?: current
            val home = tab.groupId?.let { homes.getOrPut(it) { workspaceId } }
            tab.copy(workspaceId = workspaceId, groupId = tab.groupId.takeIf { home == workspaceId })
        }
        val contents = ids.map { id -> TabGroups.tidied(GroupedTabs(tabs.filter { it.workspaceId == id }, saved.tabGroups)) }
        return saved.copy(
            tabs = contents.flatMap { it.tabs },
            tabGroups = contents.flatMap { it.groups },
            workspaces = workspaces,
            workspaceId = current,
            otherPanes = saved.otherPanes.filterKeys { it in ids && it != current }
        )
    }
}
