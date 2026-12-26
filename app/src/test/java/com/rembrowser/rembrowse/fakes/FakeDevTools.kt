package com.rembrowser.rembrowse.fakes

import com.rembrowser.rembrowse.engine.DevTools
import com.rembrowser.rembrowse.engine.DevToolsState
import com.rembrowser.rembrowse.engine.DevToolsTask
import com.rembrowser.rembrowse.util.UrlResolver
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/** Developer tools without any tools: they note what they are asked for, and a test says what comes of it. */
class FakeDevTools(
    /** The page of a tab, as the engine has it. */
    private val pageOf: (tabId: String) -> FakeSessionHandle?
) : DevTools {

    private val _open = MutableStateFlow<Map<String, DevToolsState>>(emptyMap())
    override val open: StateFlow<Map<String, DevToolsState>> = _open.asStateFlow()

    /** What the tools of which tab were opened for, or asked for later. */
    val tasks = mutableListOf<Pair<String, DevToolsTask>>()

    /** False for tools that are still loading until [report] says otherwise. */
    var areReadyAtOnce = true

    /** The tabs whose tools have a menu or a panel open. */
    val popups = mutableSetOf<String>()

    /** Backs not answered yet, with [answersLater]. */
    val unanswered = mutableListOf<() -> Unit>()
    var answersLater = false

    var seen = emptySet<String>()
        private set
    var isDark = false
        private set

    /** The tools of [tabId] say how they are. */
    fun report(tabId: String, change: DevToolsState.() -> DevToolsState) {
        _open.value += tabId to _open.value.getValue(tabId).change()
    }

    override fun canInspect(tabId: String): Boolean =
        pageOf(tabId)?.let { !it.isOnErrorPage && UrlResolver.isWebUrl(it.committedUrl) } == true

    override fun show(tabId: String, task: DevToolsTask): Boolean {
        val open = _open.value[tabId]?.takeUnless { it.hasFailed }
        if (open == null && !canInspect(tabId)) return false
        tasks += tabId to task
        val state = open ?: DevToolsState(isReady = areReadyAtOnce)
        _open.value += tabId to state.copy(isPicking = task == DevToolsTask.PickElement)
        return true
    }

    override fun stopPicking(tabId: String) = report(tabId) { copy(isPicking = false) }

    override fun closePopup(tabId: String, onAnswer: (hadOne: Boolean) -> Unit) {
        val answer = { onAnswer(popups.remove(tabId)) }
        if (answersLater) unanswered += answer else answer()
    }

    override fun setSeen(tabIds: Set<String>) {
        seen = tabIds
    }

    override fun setDark(dark: Boolean) {
        isDark = dark
    }

    override fun close(tabId: String) {
        _open.value -= tabId
        popups -= tabId
    }
}
