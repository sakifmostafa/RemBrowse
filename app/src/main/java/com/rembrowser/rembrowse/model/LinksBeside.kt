package com.rembrowser.rembrowse.model

/** Where a link opens that goes beside its page ([besidePlaceOf]). */
sealed interface BesidePlace {
    /** In the tab [tabId], which is in another pane. */
    data class InTab(val tabId: String) : BesidePlace

    /** In a new tab, in the pane of the tab [tabId]: that one stays open, out of sight. */
    data class InsteadOf(val tabId: String) : BesidePlace

    /** In a new tab, in a pane made for it, as there is no other. */
    data object NewPane : BesidePlace
}

/**
 * Where links on the page of the tab [tabId] open beside it; null while it isn't on screen. That is
 * the next pane in their order, going round at the end, that shows a page or a start page. Settings
 * and terminals are passed over: only with nothing else beside does a new tab take the place of
 * one. So it does, too, where the tab there is private and this one isn't, or the other way round: a
 * session can't change its kind, and neither kind may learn where the other goes.
 *
 * No new tab takes the place of the one with the focus: a busy page hands a click over late, when a
 * terminal may be typed into, and the rest of a password would go to the link's page. With no other
 * to take, it gets a pane of its own, for which there is always room: of two others, one hasn't the
 * focus.
 *
 * A web panel has all the panes beside it. The one with the focus keeps its page there, too.
 */
fun BrowserUiState.besidePlaceOf(tabId: String): BesidePlace? {
    val pane = if (panels[tabId] != null) activePaneIndex else paneIndexOf(tabId)
    val tab = page(tabId)?.takeIf { pane >= 0 } ?: return null
    val others = (1 until paneCount).mapNotNull { tabForPane((pane + it) % paneCount) }
    for (beside in others.sortedBy { it.isInternalPage }) {
        if (!beside.isInternalPage && beside.isPrivate == tab.isPrivate) return BesidePlace.InTab(beside.id)
        if (beside.id != activeTabId) return BesidePlace.InsteadOf(beside.id)
    }
    return BesidePlace.NewPane
}

/**
 * Without the places ([BrowserTab.besidePlace]) of tabs that have left the screen: what the user has
 * put in such a pane since is there to stay. One that comes back by itself when a tab on screen closes
 * ([Workspaces.returnToOpener]) hasn't left: a window that its page opened is over it, say.
 */
fun BrowserUiState.withoutPlacesLeft(): BrowserUiState {
    // Ends, as each of these was opened after the one it is over
    fun BrowserTab.isThere(): Boolean = panesOf(workspaceId)?.layout?.contains(id) == true || tabs.any {
        it.workspaceId == workspaceId && (it.openerTabId == id || it.besidePlace == BesidePlace.InsteadOf(id)) && it.isThere()
    }
    val left = tabs.filter { it.besidePlace != null && !it.isThere() }
    return if (left.isEmpty()) this else copy(tabs = tabs.map { if (it in left) it.copy(besidePlace = null) else it })
}
