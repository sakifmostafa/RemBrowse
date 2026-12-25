package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.data.DevToolsSizeStore
import com.rembrowser.rembrowse.data.NoDevToolsSizes
import com.rembrowser.rembrowse.engine.DevTools
import com.rembrowser.rembrowse.engine.DevToolsState
import com.rembrowser.rembrowse.engine.DevToolsTask
import com.rembrowser.rembrowse.model.DevToolsShares
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Something about the developer tools, over the bottom of the window for a moment. */
data class DevToolsNotice(
    val message: String,
    /** Tells it from one before it that said the same. */
    val serial: Int,
    /** The tab it is about, to go to; null when there is nothing to see. */
    val tabId: String? = null
)

/**
 * The developer tools of the tabs' pages: whose are open, and how much of its pane they have. What is
 * in them is the engine's ([DevTools]), and nothing of it is kept here. Main thread only.
 */
class DevToolsViewModel(
    private val tools: DevTools,
    private val sizes: DevToolsSizeStore = NoDevToolsSizes,
    /** On a phone the page's menu offers "Inspect element" only while the tools are open. */
    private val isPhone: Boolean = false
) {
    val open: StateFlow<Map<String, DevToolsState>> = tools.open

    private val _shares = MutableStateFlow(sizes.load())
    val shares: StateFlow<DevToolsShares> = _shares.asStateFlow()

    private val _notice = MutableStateFlow<DevToolsNotice?>(null)
    val notice: StateFlow<DevToolsNotice?> = _notice.asStateFlow()
    private var notices = 0

    /** The tab whose tools haven't answered a Back yet. */
    private var backAskedOf: String? = null

    fun isOpen(tabId: String): Boolean = tabId in tools.open.value

    /** Whether the next click or tap on [tabId]'s page chooses something for the tools. */
    fun isPicking(tabId: String): Boolean = tools.open.value[tabId]?.isPicking == true

    fun stopPicking(tabId: String) = tools.stopPicking(tabId)

    /** Whether [tabId] shows a page the tools can look into. */
    fun canInspect(tabId: String): Boolean = tools.canInspect(tabId)

    /** Whether the menu of [tabId]'s page is to have "Inspect element" in it. */
    fun isInPageMenu(tabId: String): Boolean = !isPhone || isOpen(tabId)

    /**
     * Opens [tabId]'s tools to do [task], or has those that are open do it. With no page for them
     * there it is false, and a notice says why.
     */
    fun show(tabId: String, task: DevToolsTask = DevToolsTask.Show()): Boolean {
        // The open tools stay with a page they can't look into, but there is nothing to choose in it
        val shown = (task != DevToolsTask.PickElement || tools.canInspect(tabId)) && tools.show(tabId, task)
        _notice.value = if (shown) null else DevToolsNotice("The developer tools work on web pages.", ++notices)
        return shown
    }

    /** A script has stopped in [tabId], called [title], whose tools nobody sees: the page would only seem to hang. */
    fun onStoppedUnseen(tabId: String, title: String) {
        if (isOpen(tabId)) _notice.value = DevToolsNotice("The debugger has stopped a script in “$title”.", ++notices, tabId)
    }

    fun close(tabId: String) = tools.close(tabId)

    fun dismissNotice() {
        _notice.value = null
    }

    fun setDark(dark: Boolean) = tools.setDark(dark)

    /**
     * The system's Back, which puts away a menu or panel open in [tabId]'s tools. [onNothingOpen]
     * is for when there is none, and for a second Back before they have answered the first.
     */
    fun goBack(tabId: String, onNothingOpen: () -> Unit) {
        if (backAskedOf == tabId) {
            backAskedOf = null
            onNothingOpen()
            return
        }
        backAskedOf = tabId
        tools.closePopup(tabId) { hadOne ->
            if (backAskedOf != tabId) return@closePopup
            backAskedOf = null
            if (!hadOne) onNothingOpen()
        }
    }

    /** While the divider is dragged: [share] is the tools' part, beside the page or below it. */
    fun resize(isBeside: Boolean, share: Float) {
        _shares.value = _shares.value.with(isBeside, share)
    }

    /** Saves the size once per drag instead of on every pointer move. */
    fun keepSize() = sizes.save(_shares.value)

    fun resetSize(isBeside: Boolean) {
        resize(isBeside, DevToolsShares().of(isBeside))
        keepSize()
    }
}
