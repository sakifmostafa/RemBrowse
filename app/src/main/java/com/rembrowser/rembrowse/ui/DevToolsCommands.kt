package com.rembrowser.rembrowse.ui

import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.Notes
import androidx.compose.material.icons.outlined.AdsClick
import androidx.compose.material.icons.outlined.Code
import androidx.compose.material.icons.outlined.NetworkCheck
import com.rembrowser.rembrowse.engine.DevTool
import com.rembrowser.rembrowse.engine.DevToolsTask
import com.rembrowser.rembrowse.ui.components.PaletteCommand
import com.rembrowser.rembrowse.ui.components.PaneDevToolsActions
import com.rembrowser.rembrowse.util.BrowserShortcut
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

    /** False under the tab switcher and a fullscreen page: tools open there are shown, not closed unseen. */
    private val arePanesInSight: Boolean
        get() = !chrome.showTabSwitcher && browser.uiState.value.fullscreenTabId == null

    /** Opens the tools of the page in front, or closes them. */
    fun toggle() {
        val tabId = browser.uiState.value.activeTabId ?: return
        if (tools.isOpen(tabId) && arePanesInSight) close(tabId) else show(tabId)
    }

    /** Has an element of the page in front chosen for the tools, or no more. */
    fun pickElement() {
        val tabId = browser.uiState.value.activeTabId ?: return
        if (tools.isPicking(tabId) && arePanesInSight) stopPicking(tabId) else show(tabId, DevToolsTask.PickElement)
    }

    /** Ends that in whichever pane it goes on. False when it is in none that is in sight: Esc is for what lies over them then. */
    fun stopPicking(): Boolean =
        arePanesInSight && browser.uiState.value.paneTabIds.filter(tools::isPicking).onEach(::stopPicking).isNotEmpty()

    override fun stopPicking(tabId: String) = tools.stopPicking(tabId)

    fun showConsole() = showTool(DevTool.CONSOLE)
    fun showNetworkRequests() = showTool(DevTool.NETWORK)

    private fun showTool(tool: DevTool) {
        browser.uiState.value.activeTabId?.let { show(it, DevToolsTask.Show(tool)) }
    }

    /** The tab of a notice, with its tools. */
    fun goTo(tabId: String) {
        chrome.showTabSwitcher = false
        browser.exitFullscreen()
        browser.selectTab(tabId)
        giveKeyboardTo(tabId, devTools = true)
    }

    /** Shows the element of [tabId]'s page that was right-clicked or long-pressed last. */
    fun inspectPressedElement(tabId: String) = show(tabId, DevToolsTask.InspectPressedElement)

    private fun show(tabId: String, task: DevToolsTask = DevToolsTask.Show()) {
        if (!tools.show(tabId, task)) return
        chrome.showTabSwitcher = false
        // The page would lie over them
        browser.exitFullscreen()
        giveKeyboardTo(tabId, devTools = true)
    }

    override fun close(tabId: String) {
        tools.close(tabId)
        giveKeyboardTo(tabId, devTools = false)
    }

    /**
     * The system's Back, with the tools of the page in front open. It ends picking, or closes what is
     * open in them, or else the tools if it [closesThem] at all, or else it is for the page ([onPage]).
     */
    fun goBack(closesThem: Boolean, onPage: () -> Unit) {
        val tabId = browser.uiState.value.activeTabId ?: return
        if (tools.isPicking(tabId)) return stopPicking(tabId)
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

    /** To the tools of [tabId], or to its page. In a pane behind, that is for when it comes to the front. */
    private fun giveKeyboardTo(tabId: String, devTools: Boolean) {
        chrome.contentFocus.prefer(tabId, devTools)
        if (browser.uiState.value.activeTabId != tabId) return
        // The tab rail over the page would give it back to what had it before
        chrome.closeTabRailOverlay(giveFocusBack = false)
        chrome.contentFocus.request(forDevTools = devTools)
    }

    override fun isOpen(tabId: String) = tools.isOpen(tabId)
    override fun resize(isBeside: Boolean, share: Float) = tools.resize(isBeside, share)
    override fun keepSize() = tools.keepSize()
    override fun resetSize(isBeside: Boolean) = tools.resetSize(isBeside)
}

/**
 * The developer tools in the command palette. They are there on every page, so that whoever looks
 * for them finds them, and say so where they don't work. Only their own names put them above the web
 * search: "css", "java" and "error" are words that people search for.
 */
internal fun devToolsCommands(devTools: DevToolsCommands): List<PaletteCommand> = listOf(
    PaletteCommand(
        "dev_tools", "Developer tools", Icons.Outlined.Code, BrowserShortcut.DEV_TOOLS,
        keywords = listOf("devtools", "inspector", "debugger", "f12"),
        promotedBy = listOf("developer tools", "devtools"), action = devTools::toggle
    ),
    PaletteCommand(
        "pick_element", "Pick an element to inspect", Icons.Outlined.AdsClick, BrowserShortcut.PICK_ELEMENT,
        promotedBy = listOf("pick an element", "inspect element"), action = devTools::pickElement
    ),
    PaletteCommand(
        "page_console", "Page console", Icons.AutoMirrored.Outlined.Notes, BrowserShortcut.PAGE_CONSOLE,
        promotedBy = listOf("page console"), action = devTools::showConsole
    ),
    PaletteCommand(
        "network_requests", "Network requests", Icons.Outlined.NetworkCheck,
        promotedBy = listOf("network requests"), action = devTools::showNetworkRequests
    )
)
