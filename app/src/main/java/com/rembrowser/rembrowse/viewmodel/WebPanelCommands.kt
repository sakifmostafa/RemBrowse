package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.data.WebPanelStore
import com.rembrowser.rembrowse.engine.BrowserEngine
import com.rembrowser.rembrowse.model.BrowserUiState
import com.rembrowser.rembrowse.model.HomeScreenPage
import com.rembrowser.rembrowse.model.PanelLinks
import com.rembrowser.rembrowse.model.WebPanel
import com.rembrowser.rembrowse.model.WebPanels
import com.rembrowser.rembrowse.model.activePageId
import com.rembrowser.rembrowse.model.withPage
import com.rembrowser.rembrowse.util.UrlResolver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update

/** What RemBrowse says about the web panels, over the bottom of the window for a moment. */
sealed interface WebPanelNotice {
    /** The panel called [name] is gone, and can be had back ([WebPanelCommands.undoRemoval]). */
    data class Removed(val name: String) : WebPanelNotice

    /** There are as many as there can be. */
    data object NoRoom : WebPanelNotice

    /** The developer tools were asked for in a panel. They stand below a tab's page only. */
    data object NoDevTools : WebPanelNotice
}

/**
 * What can be done with the web panels ([WebPanels]): show and hide them, add, change and remove
 * them. A part of [BrowserViewModel], which it has open what goes among the tabs.
 *
 * None of it is there for a page to ask for. What a page does itself, open a window or follow a link
 * out of its panel, comes in as [open] and never reaches a panel.
 */
class WebPanelCommands internal constructor(
    private val state: MutableStateFlow<BrowserUiState>,
    private val engine: BrowserEngine,
    private val store: WebPanelStore,
    private val browser: BrowserViewModel,
    /** Tells the engine which pages are on screen now. */
    private val sync: () -> Unit,
    /** Closes a page, and lets go of what is kept of it by its id. */
    private val letGoOf: (pageId: String) -> Unit
) {
    private val _notice = MutableStateFlow<WebPanelNotice?>(null)
    val notice: StateFlow<WebPanelNotice?> = _notice.asStateFlow()

    /** The panel removed last and where its icon was, until it is back or the notice about it is gone. */
    private var removed: IndexedValue<WebPanel>? = null

    /**
     * The tabs that took the place of the panel whose page opened them, with that panel: it comes back
     * when such a tab has done its work ([comeBack]).
     */
    private val openedInPlaceOf = mutableMapOf<String, String>()

    /** Whether the panel on show lies over the pages, as on a phone. The window says so, which knows its size. */
    var isOverPages = false

    /** False once a newer window has taken over what is saved. */
    private var saves = true

    /** The panels saved, none of them open yet. */
    internal fun load() = state.update { it.copy(panels = WebPanels(all = store.load())) }

    internal fun flush() = store.flush()

    internal fun handOver() {
        saves = false
    }

    /** Whether the page [id] is a panel's. A tab's never becomes one, nor the other way round. */
    fun isPanel(id: String): Boolean = state.value.panels[id] != null

    /** Shows the panel [id] in the place of any other; its page loads the first time. False when there is no such panel. */
    fun show(id: String): Boolean {
        if (!isPanel(id)) return false
        change { it.showing(id) }
        return true
    }

    /** Puts the panel away. Its page goes on as that of a tab behind does. */
    fun hide() {
        if (state.value.panels.shownId != null) change { it.hiding() }
    }

    /** The icon of panel [id] was clicked. */
    fun toggle(id: String) {
        if (isInSight && state.value.panels.shownId == id) hide() else show(id)
    }

    /** "Show or hide web panel": the one shown last. False when there is none. */
    fun toggleLast(): Boolean {
        if (!isInSight) return state.value.panels.next?.let { show(it.id) } == true
        hide()
        return true
    }

    /** Whether a panel is on show and not under a page that fills the window. */
    private val isInSight: Boolean
        get() = state.value.run { panels.shown != null && (fullscreenTabId == null || fullscreenTabId == panels.shownId) }

    /** The user is in the panel now, or in a pane or the toolbar ([WebPanels.isActive]). */
    fun setActive(active: Boolean) {
        val panels = state.value.panels
        if (panels.isActive != active && (panels.shown != null || !active)) change { it.copy(isActive = active) }
    }

    /**
     * Makes a panel of the page in the tab [tabId], which stays open, and shows it. Null when that
     * can't be: see [WebPanels.canHold] and [add].
     */
    fun addPageOf(tabId: String): String? {
        val tab = state.value.tabs.firstOrNull { it.id == tabId }?.takeIf(WebPanels::canHold) ?: return null
        val page = browser.pageForHomeScreen(tabId) ?: return null
        return add(page.url, WebPanels.nameFor(browser.titleToKeep(tab), page.url))
    }

    /**
     * Makes a panel of the web address the user typed, called [name] or else after its site, and shows
     * it. Null when [text] is no web address, or see [add].
     */
    fun addTyped(text: String, name: String): String? {
        val address = addressIn(text) ?: return null
        return add(address, HomeScreenPage.nameFrom(name) ?: WebPanels.nameFor("", address))
    }

    /** The web address in what the user typed, or null: a panel is never a search. */
    fun addressIn(text: String): String? = UrlResolver.homePageAddress(text)?.let(HomeScreenPage::addressIn)

    /** Shows the panel at [address], a new one if there is none yet; null when there is no room for one. */
    private fun add(address: String, name: String): String? {
        val panels = state.value.panels
        panels.at(address)?.let { return it.id.also(::show) }
        if (!panels.hasRoom) {
            _notice.value = WebPanelNotice.NoRoom
            return null
        }
        val panel = WebPanel.of(address, name)
        change { it.adding(panel).showing(panel.id) }
        save()
        return panel.id
    }

    /** Removes the panel [id], page and all. */
    fun remove(id: String) {
        val panels = state.value.panels
        val panel = panels[id] ?: return
        removed = IndexedValue(panels.all.indexOf(panel), panel)
        letGoOf(id)
        state.update { it.copy(pendingPrompts = it.pendingPrompts.filterNot { prompt -> prompt.tabId == id }) }
        change { it.removing(id) }
        save()
        _notice.value = WebPanelNotice.Removed(panel.name)
    }

    /** The panel removed last is back in its place, as it was set up. Its page loads anew when it is shown. */
    fun undoRemoval() {
        val (index, panel) = removed ?: return
        dismissNotice()
        change { it.adding(panel, index) }
        save()
    }

    fun dismissNotice() {
        removed = null
        _notice.value = null
    }

    /** The developer tools were asked for in a panel: says how to get them. */
    fun explainDevTools() {
        _notice.value = WebPanelNotice.NoDevTools
    }

    /** Makes the panel [id] [width] dp wide, as while its edge is dragged. [saveWidth] when that is done. */
    fun setWidth(id: String, width: Int) = state.update { current ->
        current.copy(
            panels = current.panels.changing(id) { it.copy(width = width.coerceIn(WebPanel.MIN_WIDTH, WebPanel.MAX_WIDTH)) }
        )
    }

    fun saveWidth() = save()

    /** Asks the site of panel [id] for its desktop or its phone version, now and from then on. */
    fun setDesktopMode(id: String, enabled: Boolean) {
        change { it.changing(id) { panel -> panel.copy(desktopMode = enabled) } }
        engine.getSession(id)?.setDesktopMode(enabled)
        state.update { current -> current.withPage(id) { it.copy(desktopMode = enabled) } }
        save()
    }

    /** Opens the page the panel [id] is at in a tab, in front. The panel stays, unless it is in the way. */
    fun openAsTab(id: String) {
        val panels = state.value.panels
        val panel = panels[id] ?: return
        browser.openNewTab(url = panels.pages[id]?.url?.takeIf(UrlResolver::isWebUrl) ?: panel.address)
    }

    /**
     * Shows the panel [id] at its own address again. Its site may have ended elsewhere without a way
     * back, as after signing out, and loading that page again leads nowhere.
     */
    fun goToStart(id: String) {
        val panel = state.value.panels[id] ?: return
        engine.getSession(id)?.loadUrl(panel.address)
        show(id)
    }

    /**
     * Opens [url], to which a page in panel [panelId] leads, in an ordinary tab: in front, or behind.
     * In front only while the user is in the panel. A page can do this seconds after it was clicked,
     * and what is typed elsewhere by then would go on in the new tab.
     *
     * The tab knows that a page opened it, so it may close itself and Back closes it, but its opener is
     * the tab it is put in front of: that is what is there again then.
     */
    internal fun open(url: String, panelId: String, inForeground: Boolean, isPrivate: Boolean = false) {
        val before = state.value
        val comesInFront = inForeground && before.activePageId == panelId
        val tabId = if (comesInFront) {
            browser.openNewTab(url, openedByPage = true, isPrivate = isPrivate)
        } else {
            browser.openTabInBackground(url, panelId, isPrivate)
        }
        val opener = before.activeTabId.takeIf { comesInFront }
        state.update { current -> current.withPage(tabId) { it.copy(openedByPage = true, openerTabId = opener) } }
        if (before.panels.shownId == panelId && state.value.panels.shownId == null) openedInPlaceOf[tabId] = panelId
    }

    /** Whether a link to [url] leaves the panel whose page [pageId] is, if it is one's ([PanelLinks]). */
    internal fun leavesByLink(pageId: String, url: String): Boolean {
        val panels = state.value.panels
        val panel = panels[pageId] ?: return false
        return PanelLinks.leaves(url, panels.pages[pageId]?.url, panel.address)
    }

    /**
     * The panels as they are once the window shows [next]. A panel over the pages gives way to the
     * tab the user goes to, and one beside them leaves the keys to it. It isn't so when the tab in
     * front has only closed, or is [closingTabId], which is about to: what comes to the front by
     * itself takes nothing from the user.
     */
    internal fun with(next: BrowserUiState, closingTabId: String? = null): WebPanels {
        val panels = next.panels
        val before = state.value.activeTabId
        return when {
            next.activeTabId == before || before == closingTabId || next.tabs.none { it.id == before } -> panels
            isOverPages -> panels.hiding()
            else -> panels.copy(isActive = false)
        }
    }

    /** The panel whose place the tab [tabId] took, if it did. Known until the tab closes. */
    internal fun placeTakenBy(tabId: String): String? = openedInPlaceOf[tabId]

    /**
     * The tab that had taken the place of panel [id] has closed itself, or Back closed it, while it was
     * in front: the panel is there again. A sign-in in a window of its own ends where it began. Not
     * where the user has gone to another panel since, or is typing an address: it would lie over that.
     */
    internal fun comeBack(id: String) {
        val now = state.value
        if (now.panels[id] == null || now.panels.shown != null || now.isAddressBarFocused) return
        change { it.showing(id) }
    }

    /** The user goes to a page: the panel is out of its way then, or only leaves it the keys. */
    internal fun giveWay() {
        if (isOverPages) hide() else setActive(false)
    }

    /** The panes are arranged anew. Nobody would see that under a panel that lies over them, nor what they type there. */
    internal fun letSeePanes() {
        if (isOverPages) hide()
    }

    /** A link on the page [pageId] opens beside it. Nobody would see that under a panel that lies over the pages. */
    internal fun letSeeBeside(pageId: String) {
        if (isOverPages && state.value.panels.shownId == pageId) hide()
    }

    /** Only the tabs [tabIds] are left. */
    internal fun forgetTabsOtherThan(tabIds: Set<String>) {
        openedInPlaceOf.keys.retainAll(tabIds)
    }

    private fun change(change: (WebPanels) -> WebPanels) {
        state.update { it.copy(panels = change(it.panels)) }
        sync()
    }

    private fun save() {
        if (saves) store.save(state.value.panels.all)
    }
}
