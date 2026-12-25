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
 * The tab that takes the place of [tabId] in its pane: of those not [onScreen] that are [allowed],
 * the ones that suit it best ([GroupedTabs.reluctanceToShow]), and of these the nearest, the one
 * just after it before the one just before it. Null when there is none.
 */
internal fun BrowserUiState.standInFor(
    tabId: String,
    onScreen: List<String> = paneTabIds,
    allowed: (BrowserTab) -> Boolean = { true }
): BrowserTab? {
    val content = groupedTabs
    val index = tabs.indexOfFirst { it.id == tabId }
    val isPrivate = tabs.getOrNull(index)?.isPrivate == true
    return tabs.withIndex()
        .filter { (_, tab) -> tab.id != tabId && tab.id !in onScreen && allowed(tab) }
        .minWithOrNull(
            compareBy(
                { (_, tab) -> content.reluctanceToShow(tab, besidePrivate = isPrivate) },
                { (at, _) -> abs(at - index) * 2 - if (at > index) 1 else 0 }
            )
        )
        ?.value
}

/**
 * How little [tab] suits a pane that nobody chose a tab for; the lowest goes first. A private page
 * doesn't come on screen by itself while an ordinary one can, unless it is in place of a private
 * page or beside one ([besidePrivate]). Of either kind, one out of sight in a collapsed group comes
 * after the others: whoever collapsed the group isn't using it now.
 */
internal fun GroupedTabs.reluctanceToShow(tab: BrowserTab, besidePrivate: Boolean): Int =
    (if (tab.isPrivate && !besidePrivate) 2 else 0) + (if (group(tab.groupId)?.isCollapsed == true) 1 else 0)
