package com.rembrowser.rembrowse.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.LibraryAdd
import com.rembrowser.rembrowse.model.BrowserUiState
import com.rembrowser.rembrowse.model.WebPanels
import com.rembrowser.rembrowse.model.activePageId
import com.rembrowser.rembrowse.ui.components.PaletteCommand
import com.rembrowser.rembrowse.ui.components.WebPanelsIcon
import com.rembrowser.rembrowse.util.BrowserShortcut
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel

/**
 * The web panels as the keys, the tab rail, the menus and the panel's own bar work them:
 * [BrowserViewModel.webPanels] does it, and the keyboard goes where it is wanted next.
 */
class WebPanelControls(private val browser: BrowserViewModel, private val chrome: BrowserChromeState) {
    private val panels = browser.webPanels

    /** The icon of panel [id]: there, or gone again. */
    fun toggle(id: String) = placingKeyboard { panels.toggle(id) }

    fun show(id: String) = placingKeyboard { panels.show(id) }

    /** "Show or hide web panel": the one shown last. Without any, it asks for the first. */
    fun toggleLast() = placingKeyboard { if (!panels.toggleLast()) chrome.showAddPanel = true }

    fun hide() = placingKeyboard { panels.hide() }

    fun remove(id: String) = placingKeyboard { panels.remove(id) }

    /** The page of the tab [tabId] as a panel. */
    fun addPageOf(tabId: String) = placingKeyboard { panels.addPageOf(tabId) }

    /** False when [address] is no web address: the dialog stays open then. */
    fun addTyped(address: String, name: String): Boolean {
        if (panels.addressIn(address) == null) return false
        placingKeyboard { panels.addTyped(address, name) }
        return true
    }

    /** The user goes on in the tab, wherever this was chosen. */
    fun openAsTab(id: String) {
        panels.openAsTab(id)
        chrome.showTabSwitcher = false
        chrome.closeTabRailOverlay(giveFocusBack = false)
        chrome.focusContent()
    }

    fun goToStart(id: String) = placingKeyboard { panels.goToStart(id) }

    /**
     * Find in page as its keys and the palette have it: for the page the user is in, the panel's or the
     * tab's. The toolbar's menu means the tab's, wherever the user is.
     */
    fun findInPage() {
        chrome.showTabSwitcher = false
        browser.openFindInPage(browser.uiState.value.activePageId)
    }

    /** Print, in the same way. */
    fun printPage() {
        chrome.showTabSwitcher = false
        val state = browser.uiState.value
        browser.printPage(if (state.panels.isActive) WebPanels.PANE else state.activePaneIndex)
    }

    /** The user goes on in the panel that [change] shows, or in the page if they were in the one it takes away. */
    private fun placingKeyboard(change: () -> Unit) {
        val before = browser.uiState.value.panels
        change()
        val now = browser.uiState.value.panels
        if (now.isActive && now != before) {
            chrome.showTabSwitcher = false
            chrome.closeTabRailOverlay(giveFocusBack = false)
        }
        if (now.isActive || before.isActive) chrome.focusContent()
    }
}

/**
 * The web panels in the command palette. What the user called one puts it above the web search, and
 * "show" alone, a word like any other, doesn't.
 */
internal fun webPanelCommands(state: BrowserUiState, panels: WebPanelControls): List<PaletteCommand> = buildList {
    val current = state.panels
    current.all.filterNot { it.id == current.shownId }.forEach { panel ->
        val name = panel.name.lowercase().split(NOT_OF_A_WORD).filter { it.isNotEmpty() }.joinToString(" ")
        add(
            PaletteCommand(
                "web_panel_${panel.id}", "Show ${panel.name}", WebPanelsIcon,
                shortcut = BrowserShortcut.TOGGLE_WEB_PANEL.takeIf { current.shown == null && panel == current.next },
                promotedBy = listOf(name, "show $name")
            ) {
                panels.show(panel.id)
            }
        )
    }
    if (current.shown != null) {
        add(
            PaletteCommand(
                "hide_web_panel", "Hide panel", WebPanelsIcon, BrowserShortcut.TOGGLE_WEB_PANEL,
                promotedBy = listOf("hide panel"), action = panels::hide
            )
        )
    }
    state.activeTab?.takeIf { WebPanels.canHold(it) && current.at(it.url) == null }?.let { tab ->
        add(
            PaletteCommand("add_web_panel", "Add to web panels", Icons.Outlined.LibraryAdd, promotable = false) {
                panels.addPageOf(tab.id)
            }
        )
    }
}

private val NOT_OF_A_WORD = Regex("[^\\p{L}\\p{N}]+")
