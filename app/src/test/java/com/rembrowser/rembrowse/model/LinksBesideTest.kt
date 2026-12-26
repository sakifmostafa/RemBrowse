package com.rembrowser.rembrowse.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

/** Which pane is the one beside. See [asLine] for how a state is written here. */
class LinksBesideTest {

    /** The state that [line] describes, where the tabs `settings` and `terminal` show those. */
    private fun state(line: String) = workspacesFrom(line).let { state ->
        state.copy(
            tabs = state.tabs.map {
                when (it.id) {
                    "settings" -> it.copy(url = SettingsSection.TABS.url)
                    "terminal" -> it.copy(url = TerminalUrls.BASE)
                    "start" -> it
                    else -> it.copy(url = "https://${it.id}.example/")
                }
            }
        )
    }

    private fun besideOf(tabId: String, line: String) = state(line).besidePlaceOf(tabId)

    @Test
    fun itIsTheNextPane_goingRoundAtTheEnd() {
        val four = ">a! b! c! d! e"
        assertEquals(listOf("b", "c", "d", "a").map(BesidePlace::InTab), listOf("a", "b", "c", "d").map { besideOf(it, four) })
        assertEquals("Of two, always the other", listOf("b", "a").map(BesidePlace::InTab), listOf("a", "b").map { besideOf(it, ">a! b!") })
        assertEquals("A start page is there to be filled", BesidePlace.InTab("start"), besideOf("a", ">a! start! c!"))
    }

    @Test
    fun theOrderIsThatOfThePanes_notOfTheTabs() {
        val state = state(">a! b! c!")
        assertEquals(BesidePlace.InTab("c"), state.copy(layout = state.layout.swapTabs("b", "c")).besidePlaceOf("a"))
    }

    @Test
    fun aPageShownAlone_getsANewPane() {
        assertEquals(BesidePlace.NewPane, besideOf("a", ">a! b c"))
        assertEquals("Those of another workspace aren't beside it", BesidePlace.NewPane, besideOf("a", ">a! | b! c!"))
    }

    @Test
    fun settingsAndTerminals_arePassedOver() {
        assertEquals(BesidePlace.InTab("c"), besideOf("a", ">a! terminal! c!"))
        assertEquals(BesidePlace.InTab("b"), besideOf("d", ">b! d! settings! terminal!"))
    }

    @Test
    fun withNothingElseBeside_aNewTabTakesThePlaceOfTheNext() {
        assertEquals(BesidePlace.InsteadOf("terminal"), besideOf("a", ">a! terminal!"))
        assertEquals(BesidePlace.InsteadOf("settings"), besideOf("a", ">terminal! a! settings!"))
    }

    @Test
    fun privateAndOrdinaryPages_neverTakeEachOthersTab() {
        assertEquals(BesidePlace.InsteadOf("b"), besideOf("a", ">*a! b!"))
        assertEquals(BesidePlace.InsteadOf("b"), besideOf("a", ">a! *b!"))
        assertEquals(BesidePlace.InTab("b"), besideOf("a", ">*a! *b!"))
        assertEquals("Still the next one, not one further on", BesidePlace.InsteadOf("b"), besideOf("a", ">*a! b! *c!"))
        assertEquals("Not in the pane of Settings either way", BesidePlace.InsteadOf("settings"), besideOf("a", ">*a! settings!"))
    }

    @Test
    fun aTabOutOfSight_hasNothingBesideIt() {
        assertNull(besideOf("c", ">a! b! c"))
        assertNull(besideOf("c", ">a! b! | c!"))
        assertNull(besideOf("gone", ">a! b!"))
    }
}
