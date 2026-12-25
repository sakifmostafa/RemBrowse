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
    val workspaceName: String = Workspace.FIRST.name
) {
    /** What a list shows: the title, or the site (or the terminal's host) when it had none. */
    val displayTitle: String
        get() = BrowserTab(id = id, url = url, title = title).displayTitle
}

/**
 * These closed tabs, the last closed first, without [reopened]. The places of those closed after it
 * were counted without it: the ones behind it are one further on now. So a group closed by mistake
 * comes back in its order also when its tabs are chosen from the list the other way round.
 */
fun List<ClosedTab>.without(reopened: ClosedTab): List<ClosedTab> {
    val at = indexOfFirst { it.id == reopened.id }
    if (at < 0) return this
    return take(at).map { later ->
        val isInSameGroup = reopened.group != null && later.group?.id == reopened.group.id
        val isInSameWorkspace = later.workspaceId == reopened.workspaceId
        later.copy(
            index = if (isInSameWorkspace && later.index >= reopened.index) later.index + 1 else later.index,
            groupIndex = if (isInSameGroup && later.groupIndex >= reopened.groupIndex) later.groupIndex + 1 else later.groupIndex
        )
    } + drop(at + 1)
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
