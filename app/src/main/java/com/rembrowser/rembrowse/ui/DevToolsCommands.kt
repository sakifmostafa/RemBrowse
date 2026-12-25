package com.rembrowser.rembrowse.ui

import com.rembrowser.rembrowse.engine.DevToolsTask
import com.rembrowser.rembrowse.ui.components.PaneDevToolsActions
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import com.rembrowser.rembrowse.viewmodel.DevToolsViewModel

/**
 * The developer tools as the keys, the menus and the panes work them: [tools] does it, and the
 * keyboard goes where it is wanted next.
 */
class DevToolsCommands(
    private val browser: BrowserViewModel,
    private val tools: DevToolsViewModel,
    private val chrome: BrowserChromeState
) : PaneDevToolsActions {

    /** Opens the tools of the page in front, or closes them. */
    fun toggle() {
        val tabId = browser.uiState.value.activeTabId ?: return
        if (tools.isOpen(tabId)) close(tabId) else show(tabId)
    }

    /** Shows the element of [tabId]'s page that was right-clicked or long-pressed last. */
    fun inspectPressedElement(tabId: String) = show(tabId, DevToolsTask.InspectPressedElement)

    private fun show(tabId: String, task: DevToolsTask = DevToolsTask.Show()) {
        if (!tools.show(tabId, task)) return
        chrome.showTabSwitcher = false
        // The page would lie over them
        browser.exitFullscreen()
        chrome.contentFocus.prefer(tabId, devTools = true)
        giveKeyboardTo(tabId)
    }

    override fun close(tabId: String) {
        tools.close(tabId)
        chrome.contentFocus.prefer(tabId, devTools = false)
        giveKeyboardTo(tabId)
    }

    /**
     * The system's Back, with the tools of the page in front open. It closes what is open in them, or
     * else the tools if it [closesThem] at all, or else it is for the page ([onPage]).
     */
    fun goBack(closesThem: Boolean, onPage: () -> Unit) {
        val tabId = browser.uiState.value.activeTabId ?: return
        // With the page in use nothing is open in the tools, and Back needn't wait for their answer
        if (!closesThem && !chrome.contentFocus.isInDevTools(tabId)) return onPage()
        tools.goBack(tabId) {
            when {
                !closesThem -> onPage()
                tools.isOpen(tabId) -> close(tabId)
            }
        }
    }

    override fun tryAgain(tabId: String) = show(tabId)

    /** In a pane behind it changes only what gets the keyboard once that comes to the front. */
    private fun giveKeyboardTo(tabId: String) {
        if (browser.uiState.value.activeTabId == tabId) chrome.focusContent()
    }

    override fun isOpen(tabId: String) = tools.isOpen(tabId)
    override fun resize(isBeside: Boolean, share: Float) = tools.resize(isBeside, share)
    override fun keepSize() = tools.keepSize()
    override fun resetSize(isBeside: Boolean) = tools.resetSize(isBeside)
}
