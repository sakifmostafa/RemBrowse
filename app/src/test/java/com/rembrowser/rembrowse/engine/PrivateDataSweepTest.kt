package com.rembrowser.rembrowse.engine

import org.junit.Assert.assertEquals
import org.junit.Test

/** What private pages stored is deleted once more after the last private session closed. */
class PrivateDataSweepTest {
    private var open = 0

    /** What became of the blank sessions: "opened", then "closed". */
    private val blank = mutableListOf<String>()
    private var engineMadeIt: () -> Unit = {}

    private val waiting = mutableMapOf<() -> Unit, Long>()
    private val sweep = PrivateDataSweep(
        after = { millis, block ->
            waiting[block] = millis
            { waiting -= block }
        },
        isPrivateSessionOpen = { open > 0 },
        openBlank = { onOpen ->
            blank += "opened"
            engineMadeIt = onOpen
            { blank += "closed" }
        }
    )

    private fun close() {
        open--
        sweep.sessionClosed()
    }

    private fun pass(millis: Long) {
        val due = waiting.filterValues { it <= millis }.keys
        waiting -= due
        due.forEach { it() }
    }

    private fun passTheDelay() = pass(PrivateDataSweep.DELAY_MILLIS)

    @Test
    fun afterTheLastPrivateSession_once() {
        open = 2
        close()
        close()
        passTheDelay()
        assertEquals("Closed too soon, it wouldn't count", listOf("opened"), blank)
        engineMadeIt()
        assertEquals(listOf("opened", "closed"), blank)

        pass(PrivateDataSweep.LONGEST_MILLIS)
        assertEquals("Its own session doesn't count, and closes once", listOf("opened", "closed"), blank)
    }

    @Test
    fun aBlankSessionTheEngineNeverMakes_isClosedAllTheSame() {
        open = 1
        close()
        passTheDelay()
        pass(PrivateDataSweep.LONGEST_MILLIS)
        assertEquals(listOf("opened", "closed"), blank)
    }

    @Test
    fun withAPrivateSessionStillOpen_notYet() {
        open = 2
        close()
        passTheDelay()
        assertEquals(emptyList<String>(), blank)
        close()
        passTheDelay()
        assertEquals(listOf("opened"), blank)
    }

    @Test
    fun withOneOpenedMeanwhile_onlyAfterThatOne() {
        open = 1
        close()
        open = 1
        passTheDelay()
        assertEquals("It would end nothing", emptyList<String>(), blank)
        close()
        passTheDelay()
        assertEquals(listOf("opened"), blank)
    }
}
