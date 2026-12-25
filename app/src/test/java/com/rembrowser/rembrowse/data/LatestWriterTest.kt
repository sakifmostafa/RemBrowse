package com.rembrowser.rembrowse.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.concurrent.CountDownLatch
import java.util.concurrent.Executor
import java.util.concurrent.TimeUnit
import kotlin.concurrent.thread

/** Only the newest value is written, and never after a newer one; those of writers that share a queue one after the other. */
class LatestWriterTest {

    private val tasks = mutableListOf<Runnable>()
    private val written = mutableListOf<String>()
    private val writer = LatestWriter<String>(Executor { tasks.add(it) }) { written.add(it) }

    @Test
    fun severalSubmitsBeforeTheExecutorRuns_writeOnlyTheNewest() {
        writer.submit("one")
        writer.submit("two")
        writer.submit("three")

        assertEquals(1, tasks.size)
        tasks.single().run()
        assertEquals(listOf("three"), written)
    }

    @Test
    fun aSubmitAfterAWrite_schedulesAnother() {
        writer.submit("one")
        tasks[0].run()
        writer.submit("two")

        assertEquals(2, tasks.size)
        tasks[1].run()
        assertEquals(listOf("one", "two"), written)
    }

    @Test
    fun flush_writesAtOnce_andTheLaterTaskWritesNothing() {
        writer.submit("one")
        writer.flush()
        assertEquals(listOf("one"), written)

        tasks.single().run()
        assertEquals(listOf("one"), written)
    }

    @Test
    fun flush_waitsForAWriteUnderWayOnAnotherThread() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val slow = LatestWriter<String>(Executor { tasks.add(it) }) {
            if (it == "old") {
                started.countDown()
                release.await(10, TimeUnit.SECONDS)
            }
            synchronized(written) { written.add(it) }
        }
        slow.submit("old")
        val background = thread { tasks.single().run() }
        assertTrue(started.await(10, TimeUnit.SECONDS))

        // Submitting does not wait for the write under way
        slow.submit("new")
        val flushing = thread { slow.flush() }
        flushing.join(200)
        assertTrue("flush() returned during the write", flushing.isAlive)

        release.countDown()
        flushing.join(10_000)
        background.join(10_000)
        assertFalse(flushing.isAlive)
        assertEquals(listOf("old", "new"), written)
    }

    @Test
    fun aValueReplacedWhileItWaitsForAWriteUnderWay_isNeverWritten() {
        val started = CountDownLatch(1)
        val release = CountDownLatch(1)
        val slow = LatestWriter<String>(Executor { tasks.add(it) }) {
            if (it == "one") {
                started.countDown()
                release.await(10, TimeUnit.SECONDS)
            }
            synchronized(written) { written.add(it) }
        }
        slow.submit("one")
        val first = thread { slow.flush() }
        assertTrue(started.await(10, TimeUnit.SECONDS))

        slow.submit("two")
        val second = thread { slow.flush() }
        // Waiting for the first write; had it taken "two" already, it might write it after "three"
        val giveUp = System.nanoTime() + TimeUnit.SECONDS.toNanos(10)
        while (second.state != Thread.State.BLOCKED && System.nanoTime() < giveUp) Thread.sleep(1)
        slow.submit("three")

        release.countDown()
        first.join(10_000)
        second.join(10_000)
        assertEquals(listOf("one", "three"), written)
    }

    private val queue = WriteQueue { tasks.add(it) }
    private val first = LatestWriter<String>(queue) { written.add("first $it") }
    private val second = LatestWriter<String>(queue) { written.add("second $it") }

    @Test
    fun aNewerValue_doesNotTakeTheTurnOfAnOlderOne_pastThatOfAnotherWriter() {
        first.submit("1")
        second.submit("1")
        tasks.removeAt(0).run()
        // On its own, the second writer would write its 2 in the place of its 1
        first.submit("2")
        second.submit("2")
        while (tasks.isNotEmpty()) tasks.removeAt(0).run()
        assertEquals(listOf("first 1", "second 1", "first 2", "second 2"), written)
    }

    @Test
    fun ofValuesSubmittedInARow_onlyTheNewestIsWritten_inASharedQueueToo() {
        first.submit("1")
        first.submit("2")
        second.submit("1")
        second.submit("2")
        first.submit("3")
        assertEquals(3, tasks.size)
        tasks[0].run()
        assertEquals("One write a turn", listOf("first 2"), written)

        second.flush()
        assertEquals("What was submitted before the call", listOf("first 2", "second 2", "first 3"), written)
        tasks.forEach { it.run() }
        assertEquals(3, written.size)
    }
}
