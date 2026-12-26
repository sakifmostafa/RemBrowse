package com.rembrowser.rembrowse.ui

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

    fun openAsTab() = placingKeyboard { panels.openAsTab() }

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
