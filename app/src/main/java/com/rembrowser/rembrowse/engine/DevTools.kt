package com.rembrowser.rembrowse.engine

import kotlinx.coroutines.flow.StateFlow

/**
 * Firefox's developer tools for the pages of the browser's tabs. Each tab can have its own open,
 * for as long as its page's window is there. Main thread only.
 */
interface DevTools {

    /** The tabs whose tools are open, by id, and what those are doing. Those that failed stay until they are closed. */
    val open: StateFlow<Map<String, DevToolsState>>

    /**
     * Whether [tabId] shows a page from the web, or has its first one on the way: the tools look into
     * no other. By what the engine has in the tab, not by the address the app shows for it.
     */
    fun canInspect(tabId: String): Boolean

    /**
     * Opens the tools for [tabId]'s page to do [task]; the ones already open do it at once. A page
     * that was put to sleep is loaded for them. False, with nothing done, where [canInspect] is.
     */
    fun show(tabId: String, task: DevToolsTask = DevToolsTask.Show()): Boolean

    /** Gives a click or tap on the page back to the page, after [DevToolsTask.PickElement]. */
    fun stopPicking(tabId: String)

    /** Closes the menu or panel that is open in [tabId]'s tools. [onAnswer] hears, maybe later, whether there was one. */
    fun closePopup(tabId: String, onAnswer: (hadOne: Boolean) -> Unit)

    /** The tabs whose tools somebody can see. Those of the others go on, but draw nothing and rest. */
    fun setSeen(tabIds: Set<String>)

    /** Shows the tools in the dark or the light look, those that are open too. */
    fun setDark(dark: Boolean)

    /** Closes [tabId]'s tools and lets go of its page: a script they had stopped runs on. */
    fun close(tabId: String)
}

data class DevToolsState(
    /** False while the tools are still loading, which takes a moment the first time, or wait for a page they can show. */
    val isReady: Boolean = false,
    /** The next click or tap on the page chooses an element or a colour, and doesn't reach the page. */
    val isPicking: Boolean = false,
    /** With [isPicking]: it is a colour, not an element. */
    val isPickingColour: Boolean = false,
    /** The page isn't one from the web, so the tools have nothing to show until the tab is on one again. */
    val isPageOutOfReach: Boolean = false,
    /** The tools didn't open. [DevTools.show] tries again. */
    val hasFailed: Boolean = false
) {
    /**
     * Whether the next click or tap on the page chooses something. Not on one the tools can't look
     * into, though they go on picking once the tab is on a page from the web again.
     */
    val picksInPage: Boolean get() = isPicking && !isPageOutOfReach
}

/** What to open the tools for. */
sealed interface DevToolsTask {
    /** To show [tool], or the one used last. */
    data class Show(val tool: DevTool? = null) : DevToolsTask

    /** To show the element that was right-clicked or long-pressed last in the page. */
    data object InspectPressedElement : DevToolsTask

    /** To show the element the user clicks or taps next in the page. */
    data object PickElement : DevToolsTask
}

/** The tools, by the names they have in Firefox's code. */
enum class DevTool(internal val id: String) {
    INSPECTOR("inspector"),
    CONSOLE("webconsole"),
    DEBUGGER("jsdebugger"),
    NETWORK("netmonitor"),
    STYLE_EDITOR("styleeditor"),
    STORAGE("storage"),
    ACCESSIBILITY("accessibility"),
    APPLICATION("application")
}
