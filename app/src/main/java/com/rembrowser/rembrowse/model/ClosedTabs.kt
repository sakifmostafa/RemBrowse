package com.rembrowser.rembrowse.model

/** The most closed tabs remembered; the oldest drop off. Enough for a large group closed by mistake. */
const val MAX_CLOSED_TABS = 100

/** A tab that was closed and can be opened again. */
data class ClosedTab(
    /** The id the tab had. A tab opened again gets a new one. */
    val id: String,
    val url: String,
    val title: String,
    /** Where it was among the tabs of its workspace, to go back there. */
    val index: Int,
    val desktopMode: Boolean,
    /** Whether it may be kept on the device: closed while the browsing history was on. */
    val isSaved: Boolean = true,
    /** The group it was in, as it was then: to go back into, or to bring back when it is gone. */
    val group: TabGroup? = null,
    /** Where it was among that group's tabs. */
    val groupIndex: Int = 0,
    /** The workspace it was in, and what that was called: to go back into it, or one made again since ([Workspaces.homeOf]). */
    val workspaceId: String = Workspace.FIRST_ID,
    val workspaceName: String = Workspace.FIRST.name,
    val opensLinksBeside: Boolean = false
) {
    /** What a list shows: the title, or the site (or the terminal's host) when it had none. */
    val displayTitle: String
        get() = BrowserTab(id = id, url = url, title = title).displayTitle
}

/** A closed tab [tab] on its way back, with its places as they are now, and the [others] still closed. */
data class Reopening(val tab: ClosedTab, val others: List<ClosedTab>)

/**
 * Takes [closed] off these closed tabs, the last closed first. The places of a tab are counted when
 * it is closed: those closed before it are gone by then, those closed after it still there. So its
 * own have moved up by each of the later ones that stood before it, and those that stood behind it
 * are one further on with it back. A group closed by mistake then comes back in its order, and to
 * its place, in whatever order its tabs are chosen from the list.
 */
fun List<ClosedTab>.reopening(closed: ClosedTab): Reopening {
    val at = indexOfFirst { it.id == closed.id }
    if (at < 0) return Reopening(closed, this)
    var index = closed.index
    var groupIndex = closed.groupIndex
    // From the one closed next to the one closed last
    val later = take(at).asReversed().map { tab ->
        val isInSameWorkspace = tab.workspaceId == closed.workspaceId
        val isInSameGroup = closed.group != null && tab.group?.id == closed.group.id
        val isBehind = tab.index >= index
        val isBehindInGroup = tab.groupIndex >= groupIndex
        if (isInSameWorkspace && !isBehind) index--
        if (isInSameGroup && !isBehindInGroup) groupIndex--
        tab.copy(
            index = if (isInSameWorkspace && isBehind) tab.index + 1 else tab.index,
            groupIndex = if (isInSameGroup && isBehindInGroup) tab.groupIndex + 1 else tab.groupIndex
        )
    }
    return Reopening(closed.copy(index = index, groupIndex = groupIndex), later.asReversed() + drop(at + 1))
}

/**
 * Whether this tab is worth opening again once closed: a page from the web or an extension, or a
 * terminal on a host (which connects again). Not a private tab, a start page, Settings or a
 * terminal still showing its list of hosts, which are as quick to open anew. Nor a page made on
 * the spot (`data:`, `blob:`): its address is the whole page, or means nothing once it is gone.
 */
val BrowserTab.canBeReopened: Boolean
    get() = !isPrivate && holdsPage && UNKEPT_SCHEMES.none { url.startsWith(it, ignoreCase = true) }

/** Whether a page or a terminal on a host is open in it: more than a start page, Settings or a terminal's list of hosts. */
val BrowserTab.holdsPage: Boolean
    get() = if (isTerminal) TerminalUrls.parse(url).let { it != null && it != TerminalTarget.Picker } else isWebPage && url.isNotBlank()

private val UNKEPT_SCHEMES = listOf("about:", "data:", "blob:")
