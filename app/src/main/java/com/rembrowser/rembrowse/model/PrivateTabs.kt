package com.rembrowser.rembrowse.model

import kotlin.math.abs

/**
 * Whether any private tab is open. When the last one closes, what it left behind goes. Until then
 * the rail and the tab switcher may show its title, so Android keeps no picture of the window.
 */
val BrowserUiState.hasPrivateTabs: Boolean
    get() = tabs.any { it.isPrivate }

/** Whether a private tab is on screen, in any pane. */
val BrowserUiState.showsPrivateTab: Boolean
    get() = tabs.any { it.isPrivate && layout.contains(it.id) }

/**
 * This state as it may be saved: without its private tabs. A pane that held one gets the tab it
 * would get if the private one were closed ([standInFor]), so the arrangement of panes survives.
 * With no such tab left the pane gets a start page, which takes the private tab's own id: every
 * save then says the same, and nothing about the private tab is in it. The groups of private tabs
 * go with them, names and all.
 */
fun BrowserUiState.withoutPrivateTabs(): BrowserUiState {
    if (!hasPrivateTabs) return this
    var newLayout = layout
    val startPages = mutableMapOf<String, BrowserTab>()
    for (tab in tabs) {
        if (!tab.isPrivate || !newLayout.contains(tab.id)) continue
        val standIn = standInFor(tab.id, onScreen = newLayout.tabIds) { !it.isPrivate }
        if (standIn != null) {
            newLayout = newLayout.replaceTab(tab.id, standIn.id)
        } else {
            startPages[tab.id] = BrowserTab(id = tab.id, desktopMode = settings.desktopSiteByDefault)
        }
    }
    val kept = GroupedTabs(tabs.mapNotNull { if (it.isPrivate) startPages[it.id] else it }, tabGroups)
    return copy(layout = newLayout).withGroupedTabs(TabGroups.tidied(kept))
}

/**
 * The tab that takes the place of [tabId] in its pane, as the list below says, but rather not one
 * out of sight in a collapsed group: whoever collapsed it isn't using it now.
 */
internal fun BrowserUiState.standInFor(
    tabId: String,
    onScreen: List<String> = paneTabIds,
    allowed: (BrowserTab) -> Boolean = { true }
): BrowserTab? {
    val collapsed = tabGroups.filter { it.isCollapsed }.mapTo(HashSet()) { it.id }
    return tabs.standInFor(tabId, onScreen) { allowed(it) && it.groupId !in collapsed }
        ?: tabs.standInFor(tabId, onScreen, allowed)
}

/**
 * The tab that takes the place of [tabId] in its pane: the nearest one not [onScreen] that is
 * [allowed], the one just after it before the one just before it. Null when there is none.
 */
internal fun List<BrowserTab>.standInFor(
    tabId: String,
    onScreen: List<String>,
    allowed: (BrowserTab) -> Boolean = { true }
): BrowserTab? {
    val index = indexOfFirst { it.id == tabId }
    return withIndex()
        .filter { (_, tab) -> tab.id != tabId && tab.id !in onScreen && allowed(tab) }
        .minByOrNull { (at, _) -> abs(at - index) * 2 - if (at > index) 1 else 0 }
        ?.value
}
