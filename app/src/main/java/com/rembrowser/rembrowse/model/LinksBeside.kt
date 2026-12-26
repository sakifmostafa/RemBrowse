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
 */
fun BrowserUiState.besidePlaceOf(tabId: String): BesidePlace? {
    val pane = paneIndexOf(tabId)
    val tab = tabForPane(pane) ?: return null
    val others = (1 until paneCount).mapNotNull { tabForPane((pane + it) % paneCount) }
    val beside = others.firstOrNull { !it.isInternalPage } ?: others.firstOrNull() ?: return BesidePlace.NewPane
    val canGoThere = !beside.isInternalPage && beside.isPrivate == tab.isPrivate
    return if (canGoThere) BesidePlace.InTab(beside.id) else BesidePlace.InsteadOf(beside.id)
}
