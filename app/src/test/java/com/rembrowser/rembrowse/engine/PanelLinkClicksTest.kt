package com.rembrowser.rembrowse.engine

import com.rembrowser.rembrowse.engine.PanelLinkClicks.Load
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** A link the user clicked, told from a site that goes somewhere by itself, in whichever order the two are heard of. */
class PanelLinkClicksTest {

    private val news = "https://news.example/story?id=1"
    private val signIn = "https://login.example/authorize?state=1"

    private var now = 10_000L
    private val timers = mutableListOf<Pair<Long, () -> Unit>>()
    private val links = PanelLinkClicks(
        after = { millis, block ->
            val timer = now + millis to block
            timers += timer
            val stop: () -> Unit = { timers -= timer }
            stop
        },
        clock = { now }
    )
    private val answers = mutableListOf<Load>()

    private fun ask(url: String, gesture: Boolean = true) = links.ask(url, gesture) { answers += it }

    private fun pass(millis: Long) {
        now += millis
        timers.filter { it.first <= now }.forEach { timers -= it; it.second() }
    }

    @Test
    fun aClickedLink_isKnownAtOnce_whenTheHelperWasFirst() {
        links.clicked(news)
        ask(news)
        assertEquals(listOf(Load.LINK), answers)
        assertTrue(timers.isEmpty())
    }

    @Test
    fun aClickedLink_isWaitedFor_whenTheEngineWasFirst() {
        ask(news)
        pass(100)
        assertTrue(answers.isEmpty())
        links.clicked(news)
        assertEquals(listOf(Load.LINK), answers)
        pass(1000)
        assertEquals("Answered once", listOf(Load.LINK), answers)
    }

    @Test
    fun aButtonsSignIn_goesOn_afterTheShortWait() {
        ask(signIn)
        pass(PanelLinkClicks.MAX_WAIT_MS - 1)
        assertTrue(answers.isEmpty())
        pass(1)
        assertEquals(listOf(Load.OWN), answers)
        links.clicked(news)
        assertEquals("Too late to be about it", listOf(Load.OWN), answers)
    }

    @Test
    fun whatASiteDoesWithoutTheUser_doesntWait() {
        ask(signIn, gesture = false)
        assertEquals(listOf(Load.OWN), answers)
        assertTrue(timers.isEmpty())
    }

    @Test
    fun aSignInRightAfterAPageCame_isNotTheClickBeforeIt() {
        // A link to a sign-in, which stays, whose page sends the user back at once
        links.clicked(signIn)
        links.forget()
        ask("https://third.example/callback", gesture = false)
        ask("https://third.example/next")
        pass(PanelLinkClicks.MAX_WAIT_MS)
        assertEquals(listOf(Load.OWN, Load.OWN), answers)
    }

    @Test
    fun aLinkThePageRewrote_isStillTheLink_forAMoment() {
        links.clicked(news)
        ask("https://out.example/to?news")
        assertEquals(listOf(Load.LINK), answers)
    }

    @Test
    fun aButtonAfterALinkThePageKept_isNotTheLink() {
        // The picture it leads to opened within the page; then the user signs in
        links.clicked("https://files.example/picture.png")
        pass(PanelLinkClicks.ANY_ADDRESS_MS)
        ask(signIn)
        pass(PanelLinkClicks.MAX_WAIT_MS)
        assertEquals(listOf(Load.OWN), answers)
    }

    @Test
    fun aLinkThePageAskedAboutFirst_isStillTheLink() {
        links.clicked(news)
        pass(8_000)
        ask("http://news.example/story")
        assertEquals("Without the scheme and what tracking was taken off", listOf(Load.LINK), answers)
        pass(PanelLinkClicks.REMEMBERED_MS)
        ask(news)
        pass(PanelLinkClicks.MAX_WAIT_MS)
        assertEquals(listOf(Load.LINK, Load.OWN), answers)
    }

    @Test
    fun aDoubleClick_andAPageThatFollowsItsLinkAsWell_openItOnce() {
        links.clicked(news)
        ask(news)
        pass(200)
        links.clicked(news)
        ask(news)
        ask(news, gesture = false)
        assertEquals(listOf(Load.LINK, Load.OVER, Load.OVER), answers)
        pass(PanelLinkClicks.AGAIN_MS)
        links.clicked(news)
        ask(news)
        assertEquals("Clicked again", Load.LINK, answers.last())
    }

    @Test
    fun oneClick_opensOneTab_whateverThePageDoesAfterIt() {
        // Its word first, or the engine's question, or a double click
        val clicks = listOf(
            { links.clicked(news); ask(news) },
            { ask(news); links.clicked(news) },
            { links.clicked(news); ask(news); links.clicked(news); ask(news) }
        )
        for (click in clicks) {
            answers.clear()
            click()
            repeat(40) {
                pass(PanelLinkClicks.AGAIN_MS)
                ask("https://news.example/story?again=$it", gesture = it % 2 == 0)
            }
            pass(PanelLinkClicks.REMEMBERED_MS)
            assertEquals(answers.toString(), 1, answers.count { it == Load.LINK })
        }
    }

    /** A button's handler that goes somewhere, on a link that is followed as well. */
    @Test
    fun whatElseThatClickStarts_doesntTakeThePanelThere() {
        links.clicked(news)
        ask("https://count.example/?to=news")
        ask(news)
        pass(PanelLinkClicks.MAX_WAIT_MS)
        assertEquals(listOf(Load.LINK, Load.OVER), answers)
        ask(signIn)
        links.clicked(signIn)
        assertEquals("Another link, however soon", Load.LINK, answers.last())
    }

    @Test
    fun aLoadThatAnotherOneOvertakes_isOver() {
        ask(signIn)
        ask(news)
        assertEquals(listOf(Load.OVER), answers)
        links.clicked(news)
        assertEquals(listOf(Load.OVER, Load.LINK), answers)
        assertTrue(timers.isEmpty())
    }

    @Test
    fun whatIsNoAddress_isNeverTheSameAsAnother() {
        links.clicked("nonsense")
        pass(PanelLinkClicks.ANY_ADDRESS_MS)
        ask("also nonsense")
        pass(PanelLinkClicks.MAX_WAIT_MS)
        assertEquals(listOf(Load.OWN), answers)
    }
}
