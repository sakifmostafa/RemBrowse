package com.rembrowser.rembrowse.ui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.BrowserUiState
import com.rembrowser.rembrowse.model.HistoryEntry
import com.rembrowser.rembrowse.model.PaneNode
import com.rembrowser.rembrowse.model.SplitOrientation
import com.rembrowser.rembrowse.model.SplitRatios
import com.rembrowser.rembrowse.model.forPanes
import com.rembrowser.rembrowse.model.forTabRail
import com.rembrowser.rembrowse.model.forToolbar
import com.rembrowser.rembrowse.ui.components.buildPaletteResults
import com.rembrowser.rembrowse.ui.components.filterHistory
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotSame
import org.junit.Assert.assertSame
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/**
 * The rail, the panes and the toolbar are each handed only their part of the state, so that a change
 * they don't show leaves them the instance they had and Compose skips them.
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class RecompositionTest {

    @get:Rule
    val composeRule = createComposeRule()

    /** What one part was last given, and how often it was drawn. */
    private class Drawn {
        var times = 0
        lateinit var state: BrowserUiState
    }

    private val state = mutableStateOf(
        BrowserUiState(
            layout = PaneNode.Split(SplitOrientation.ROW, 0.5f, PaneNode.Leaf("a"), PaneNode.Leaf("b")),
            tabs = listOf(
                BrowserTab(id = "a", url = "https://a.example/", title = "A"),
                BrowserTab(id = "b", url = "https://b.example/", title = "B")
            )
        )
    )
    private val rail = Drawn()
    private val panes = Drawn()
    private val toolbar = Drawn()

    @Composable
    private fun Part(part: BrowserUiState, drawn: Drawn) {
        SideEffect {
            drawn.times++
            drawn.state = part
        }
    }

    private fun show() {
        composeRule.setContent {
            val whole by state
            val railState by state.rememberPart(BrowserUiState::forTabRail)
            val panesState by state.rememberPart(BrowserUiState::forPanes)
            val toolbarState by state.rememberPart(BrowserUiState::forToolbar)
            // Read here, so this scope runs again on every change, as the screen does
            whole.addressBarInput
            whole.layout
            whole.tabs
            Part(railState, rail)
            Part(panesState, panes)
            Part(toolbarState, toolbar)
        }
        composeRule.waitForIdle()
    }

    private fun BrowserUiState.withTab(id: String, edit: (BrowserTab) -> BrowserTab) =
        copy(tabs = tabs.map { if (it.id == id) edit(it) else it })

    private fun change(edit: (BrowserUiState) -> BrowserUiState) {
        composeRule.runOnIdle { state.value = edit(state.value) }
        composeRule.waitForIdle()
    }

    @Test
    fun typingInTheAddressBar_leavesTheRailAndThePanesAlone() {
        show()
        val railBefore = rail.state
        val panesBefore = panes.state

        change { it.copy(addressBarInput = "r", isAddressBarFocused = true) }

        assertSame(railBefore, rail.state)
        assertSame(panesBefore, panes.state)
        assertEquals(1, rail.times)
        assertEquals(1, panes.times)
        assertEquals("r", toolbar.state.addressBarInput)
        assertEquals(2, toolbar.times)
    }

    @Test
    fun draggingADivider_reachesThePanesAndNotTheRailOrTheToolbar() {
        show()
        val railBefore = rail.state
        val panesBefore = panes.state
        val toolbarBefore = toolbar.state

        change { it.copy(layout = it.layout.updateRatio("") { 0.7f }, splitRatios = SplitRatios(horizontal = 0.7f)) }

        assertSame(railBefore, rail.state)
        assertSame(toolbarBefore, toolbar.state)
        assertEquals(1, rail.times)
        assertEquals(1, toolbar.times)
        assertNotSame(panesBefore, panes.state)
        assertEquals(0.7f, (panes.state.layout as PaneNode.Split).ratio, 0f)
    }

    @Test
    fun howFarAPageHasLoaded_reachesItsPane_andNotTheRailOrTheToolbar() {
        show()
        change { it.withTab("a") { tab -> tab.copy(isLoading = true, progress = 10) } }
        // That it is loading, both of them show
        assertEquals(listOf(2, 2, 2), listOf(rail.times, panes.times, toolbar.times))

        change { it.withTab("a") { tab -> tab.copy(progress = 40) } }
        change { it.withTab("a") { tab -> tab.copy(progress = 80) } }

        assertEquals(80, panes.state.tabs.first { it.id == "a" }.progress)
        assertEquals(4, panes.times)
        assertEquals(2, rail.times)
        assertEquals(2, toolbar.times)
    }

    @Test
    fun aTabInNoPane_leavesThePanesAlone_whateverItDoes() {
        state.value = state.value.copy(tabs = state.value.tabs + BrowserTab(id = "hidden", url = "https://c.example/"))
        show()

        change { it.withTab("hidden") { tab -> tab.copy(isLoading = true, progress = 40, title = "C") } }

        assertEquals(1, panes.times)
        assertEquals("C", rail.state.tabs.last().title)
    }

    @Test
    fun aTabsNewTitle_reachesTheRail() {
        show()

        change { it.withTab("b") { tab -> tab.copy(title = "New title") } }

        assertEquals("New title", rail.state.tabs[1].title)
        assertEquals(2, rail.times)
    }

    @Test
    fun historyRowsInThePalette_areTheFirstOfTheWholeFilteredList() {
        val history = List(1_000) { index ->
            HistoryEntry(
                url = "https://site$index.example/",
                title = if (index % 7 == 0) "Weather report $index" else "Page $index",
                visitedAtMillis = 1_000_000L - index
            )
        }
        // Open in a tab, so the palette offers the tab rather than the history entry
        val tabs = listOf(BrowserTab(id = "t", url = history[7].url, title = "Open"))

        for (query in listOf("weather", "report 9", "site99", "nothing like this")) {
            val rows = buildPaletteResults(query, emptyList(), tabs, {}, {}, history = history)
                .map { it.id }
                .filter { it.startsWith("history-") }
            val expected = filterHistory(history, query)
                .filter { entry -> tabs.none { it.url == entry.url } }
                .take(5)
                .map { "history-${it.url}" }

            assertEquals(query, expected, rows)
        }
    }
}
