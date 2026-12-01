package com.rembrowser.rembrowse.ui

import androidx.compose.ui.unit.dp
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.HistoryEntry
import com.rembrowser.rembrowse.ui.components.addressBarSuggestions
import com.rembrowser.rembrowse.ui.components.addressSuggestionRowLimit
import com.rembrowser.rembrowse.ui.components.addressSuggestionsWidth
import com.rembrowser.rembrowse.ui.components.addressSuggestionsX
import com.rembrowser.rembrowse.ui.components.moveSuggestionHighlight
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class AddressBarSuggestionsTest {

    private val tabs = listOf(
        BrowserTab(id = "t1"),
        BrowserTab(id = "t2", url = "https://github.com/mozilla", title = "Mozilla on GitHub"),
        BrowserTab(id = "t3", url = "https://www.youtube.com/", title = "YouTube")
    )
    private val history = listOf(
        HistoryEntry("https://github.com/mozilla", "Mozilla on GitHub", 3),
        HistoryEntry("https://github.com/explore", "Explore GitHub", 2),
        HistoryEntry("https://news.example.com/", "News", 1)
    )

    private fun rows(
        text: String,
        activeTabId: String? = "t1",
        limit: Int = 8,
        onNavigate: (String) -> Unit = {},
        onSelectTab: (String) -> Unit = {}
    ) = addressBarSuggestions(text, tabs, activeTabId, history, onNavigate, onSelectTab, limit)

    @Test
    fun blankText_offersNothing() {
        assertTrue(rows("").isEmpty())
        assertTrue(rows("   ").isEmpty())
    }

    @Test
    fun typedText_offersToOpenItFirstThenOpenTabsThenHistoryNotAlreadyOpen() {
        var navigated: String? = null
        var selected: String? = null
        val found = rows("github", onNavigate = { navigated = it }, onSelectTab = { selected = it })

        assertEquals(listOf("go", "tab-t2", "history-https://github.com/explore"), found.map { it.id })
        found[1].action()
        assertEquals("t2", selected)
        found[2].action()
        assertEquals("https://github.com/explore", navigated)
    }

    @Test
    fun commandsAndHostsAreNeverOffered() {
        // "settings" would name the Open settings command in the palette; here it is just a search
        val found = rows("settings")
        assertEquals(listOf("go"), found.map { it.id })
        assertEquals("Search the web for “settings”", found.single().label)
    }

    @Test
    fun theTabOnScreenIsNotOfferedAsATabToSwitchTo() {
        val found = rows("youtube", activeTabId = "t3")
        assertTrue(found.none { it.id == "tab-t3" })
    }

    @Test
    fun rowsStopAtTheLimit_keepingTheOpenRow() {
        val found = rows("github", limit = 2)
        assertEquals(listOf("go", "tab-t2"), found.map { it.id })
    }

    @Test
    fun highlight_downFromNoneGoesToTheFirstRowAndPastTheLastBackToNone() {
        assertEquals(0, moveSuggestionHighlight(null, 3, down = true))
        assertEquals(1, moveSuggestionHighlight(0, 3, down = true))
        assertEquals(2, moveSuggestionHighlight(1, 3, down = true))
        assertNull(moveSuggestionHighlight(2, 3, down = true))
    }

    @Test
    fun highlight_upFromNoneGoesToTheLastRowAndPastTheFirstBackToNone() {
        assertEquals(2, moveSuggestionHighlight(null, 3, down = false))
        assertEquals(1, moveSuggestionHighlight(2, 3, down = false))
        assertNull(moveSuggestionHighlight(0, 3, down = false))
    }

    @Test
    fun highlight_withoutRowsOrFromARowThatIsGone() {
        assertNull(moveSuggestionHighlight(null, 0, down = true))
        assertNull(moveSuggestionHighlight(1, 0, down = false))
        // The list got shorter under a highlight: start again from the matching end
        assertEquals(0, moveSuggestionHighlight(5, 2, down = true))
    }

    @Test
    fun rowLimit_followsTheRoomBelowTheBar() {
        assertEquals(8, addressSuggestionRowLimit(compact = false, roomBelow = 900.dp))
        assertEquals(5, addressSuggestionRowLimit(compact = true, roomBelow = 900.dp))
        // A phone held sideways with its keyboard up: room for three rows
        assertEquals(3, addressSuggestionRowLimit(compact = false, roomBelow = 180.dp))
        assertEquals(2, addressSuggestionRowLimit(compact = true, roomBelow = 20.dp))
    }

    @Test
    fun width_atLeastTheBarAndAtMostTheWindowLessItsGutters() {
        // A phone 360dp wide with a narrow bar: the window's width less 8dp each side
        assertEquals(344.dp, addressSuggestionsWidth(barWidth = 200.dp, windowWidth = 360.dp))
        // A tablet's narrow bar is widened to 480dp
        assertEquals(480.dp, addressSuggestionsWidth(barWidth = 300.dp, windowWidth = 1200.dp))
        // A wide bar sets the width
        assertEquals(900.dp, addressSuggestionsWidth(barWidth = 900.dp, windowWidth = 1200.dp))
    }

    @Test
    fun x_staysUnderTheBarButInsideTheWindow() {
        assertEquals(100, addressSuggestionsX(anchorLeft = 100, popupWidth = 500, windowWidth = 1200, gutter = 16))
        // Too far right to fit: moved left until it does
        assertEquals(684, addressSuggestionsX(anchorLeft = 900, popupWidth = 500, windowWidth = 1200, gutter = 16))
        // A phone: the list spans the window less its gutters
        assertEquals(16, addressSuggestionsX(anchorLeft = 120, popupWidth = 688, windowWidth = 720, gutter = 16))
        assertEquals(16, addressSuggestionsX(anchorLeft = 0, popupWidth = 300, windowWidth = 720, gutter = 16))
    }
}
