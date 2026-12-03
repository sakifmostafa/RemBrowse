package com.rembrowser.rembrowse.terminal

import java.io.IOException
import java.util.concurrent.Executors
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The pings that keep a quiet SSH session alive, and when a silent server counts as gone. */
class SshKeepaliveTest {

    // Pings run when the test says, as if each had a thread of its own
    private val waitingPings = ArrayDeque<Runnable>()
    private var pings = 0
    private var pingFails = false
    private var dead = 0
    private val timer = Executors.newSingleThreadScheduledExecutor()

    private val keepalive = SshKeepalive(
        intervalMillis = 30_000L,
        maxUnanswered = 3,
        ping = {
            pings++
            if (pingFails) throw IOException("Your server is alive - but buggy.")
        },
        onDead = { dead++ },
        timer = timer,
        pinger = { waitingPings.addLast(it) }
    )

    @After
    fun tearDown() {
        keepalive.stop()
        timer.shutdownNow()
    }

    private fun answer() = waitingPings.removeFirst().run()

    @Test
    fun aPingGoesOutEachInterval_onceTheLastOneIsAnswered() {
        keepalive.tick()
        assertEquals(1, waitingPings.size)
        assertTrue(keepalive.isWaiting)
        answer()
        assertEquals(1, pings)
        assertFalse(keepalive.isWaiting)

        keepalive.tick()
        answer()
        keepalive.tick()
        answer()
        assertEquals(3, pings)
        assertEquals(0, dead)
    }

    @Test
    fun anUnansweredPing_isNotSentAgain_andThreeMissedIntervalsMeanTheServerIsGone() {
        keepalive.tick()
        keepalive.tick()
        keepalive.tick()
        assertEquals("One ping out at a time", 1, waitingPings.size)
        assertEquals(0, dead)
        keepalive.tick()
        assertEquals(1, dead)

        // Once: nothing more happens, whatever comes after
        keepalive.tick()
        answer()
        keepalive.tick()
        assertEquals(1, dead)
        assertTrue(waitingPings.isEmpty())
    }

    @Test
    fun anAnswerInTime_startsTheCountAgain() {
        keepalive.tick()
        keepalive.tick()
        keepalive.tick()
        answer()
        keepalive.tick()
        keepalive.tick()
        keepalive.tick()
        assertEquals(0, dead)
        keepalive.tick()
        assertEquals(1, dead)
    }

    @Test
    fun aPingThatFails_stillCountsAsAnAnswer() {
        // sshlib throws when a server answers the request with success: it is there all the same
        pingFails = true
        repeat(10) {
            keepalive.tick()
            answer()
        }
        assertEquals(10, pings)
        assertEquals(0, dead)
    }

    @Test
    fun stopped_nothingMoreIsSent() {
        keepalive.stop()
        keepalive.tick()
        assertTrue(waitingPings.isEmpty())
        assertEquals(0, dead)
    }

    @Test
    fun start_pingsOnItsOwnTimer() {
        val answered = java.util.concurrent.CountDownLatch(3)
        val running = SshKeepalive(
            intervalMillis = 20L,
            maxUnanswered = 3,
            ping = { answered.countDown() },
            onDead = { dead++ }
        )
        running.start()
        try {
            assertTrue("Three pings within 2 seconds", answered.await(2, java.util.concurrent.TimeUnit.SECONDS))
        } finally {
            running.stop()
        }
        assertEquals(0, dead)
    }

    @Test
    fun theDefaults_areEvery30SecondsAndThreeMisses() {
        assertEquals(30_000L, SshKeepalive.INTERVAL_MILLIS)
        assertEquals(3, SshKeepalive.MAX_UNANSWERED)
    }
}
