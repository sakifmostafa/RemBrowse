package com.rembrowser.rembrowse.model

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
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

    /** With the focus on the tab [focusOn], or on that of the first pane. */
    private fun besideOf(tabId: String, line: String, focusOn: String? = null) = state(line).let {
        it.copy(activePaneIndex = it.paneTabIds.indexOf(focusOn).coerceAtLeast(0)).besidePlaceOf(tabId)
    }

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

    /** What is typed goes on in it: the click came late. */
    @Test
    fun theTabWithTheFocus_isNeverReplaced() {
        for (inUse in listOf("terminal", "settings", "*b")) {
            val id = inUse.removePrefix("*")
            assertEquals("$inUse gets a new pane beside it", BesidePlace.NewPane, besideOf("a", ">a! $inUse!", focusOn = id))
            assertEquals("Without the focus it is replaced", BesidePlace.InsteadOf(id), besideOf("a", ">a! $inUse!", focusOn = "a"))
        }
        assertEquals("The next one is, however full it is", BesidePlace.InsteadOf("terminal"), besideOf("a", ">a! terminal! settings! *b!", focusOn = "b"))
        assertEquals(BesidePlace.InsteadOf("terminal"), besideOf("a", ">a! terminal! settings!", focusOn = "settings"))
        assertEquals("An ordinary one, from a private page", BesidePlace.NewPane, besideOf("a", ">*a! b!", focusOn = "b"))
        assertEquals("A page the link can go to is where it goes", BesidePlace.InTab("c"), besideOf("a", ">a! terminal! c!", focusOn = "terminal"))
        assertEquals("Past one of the other kind too", BesidePlace.InTab("c"), besideOf("a", ">a! *b! c!", focusOn = "b"))
        assertEquals("That one goes to the link also with the focus", BesidePlace.InTab("b"), besideOf("a", ">a! b!", focusOn = "b"))
    }

    /** Four panes are the most there can be, so nothing may ask for a fifth. */
    @Test
    fun aNewPane_isOnlyAskedForWhereThereIsRoom() {
        val kinds = listOf("terminal", "settings", "b", "*b")
        fun lines(count: Int): List<List<String>> =
            if (count == 0) listOf(emptyList()) else lines(count - 1).flatMap { line -> kinds.map { line + it } }
        for (count in 0..3) for (others in lines(count)) for (own in listOf("a", "*a")) for (focus in 0..count) {
            val tabs = listOf(own) + others
            val written = workspacesFrom(tabs.indices.joinToString(" ", ">") { (if ('*' in tabs[it]) "*" else "") + "t$it!" })
            val state = written.copy(
                activePaneIndex = focus,
                tabs = written.tabs.mapIndexed { index, tab ->
                    when (tabs[index]) {
                        "terminal" -> tab.copy(url = TerminalUrls.BASE)
                        "settings" -> tab.copy(url = SettingsSection.TABS.url)
                        else -> tab.copy(url = "https://${tab.id}.example/")
                    }
                }
            )
            val where = "$tabs with the focus on $focus"
            when (val place = state.besidePlaceOf("t0")) {
                BesidePlace.NewPane -> assertTrue(where, count <= 1)
                is BesidePlace.InTab -> assertTrue(where, state.tabs.first { it.id == place.tabId }.run { !isInternalPage && isPrivate == ('*' in own) })
                is BesidePlace.InsteadOf -> assertTrue(where, place.tabId != state.activeTabId && place.tabId != "t0")
                null -> fail(where)
            }
        }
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
