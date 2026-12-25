package com.rembrowser.rembrowse.data

import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Writes values that replace one another, such as a whole list saved again after each change:
 * only the newest value not yet written is held, and the [queue] writes it when its turn comes.
 */
internal class LatestWriter<T : Any>(
    private val queue: WriteQueue,
    private val write: (T) -> Unit
) {
    constructor(executor: Executor, write: (T) -> Unit) : this(WriteQueue(executor), write)

    /** Never waits for a write under way, so it is safe to call on the main thread. */
    fun submit(value: T) = queue.add(this) { write(value) }

    /**
     * Writes the pending value on the calling thread, and first what the queue has before it. On
     * return, everything submitted before the call has been written: a write under way on another
     * thread is waited for.
     */
    fun flush() = queue.writeAll()

    companion object {
        /** How long [delayedExecutor] holds a task back: a page's visit and title arrive apart. */
        private const val DELAY_MILLIS = 2_000L

        /** One thread for everything written this way: each write takes a few milliseconds. */
        private val thread by lazy {
            Executors.newSingleThreadScheduledExecutor { task ->
                Thread(task, "latest-writer").apply { isDaemon = true }
            }
        }

        /** Runs each task on the background thread, as soon as it is free. */
        internal fun backgroundExecutor() = Executor { task -> thread.execute(task) }

        /** Runs each task on the background thread after a delay, so changes close together are written once. */
        internal fun delayedExecutor() =
            Executor { task -> thread.schedule(task, DELAY_MILLIS, TimeUnit.MILLISECONDS) }
    }
}

/**
 * What a [LatestWriter] has yet to write, or several of them, one after the other as it was
 * submitted. A value takes the place of an older one of its writer only while that is the last in
 * the queue. So, whenever the app dies, the files together say what was so at some moment. If each
 * writer had only its own newest value, the open tabs could be written without a tab just closed
 * before the closed tabs with it.
 *
 * Writers that share a queue commit what they write. Android writes what is only applied later, and
 * of each file only the newest: in another order again.
 */
class WriteQueue(private val executor: Executor) {
    private class Write(val writer: Any, val run: () -> Unit)

    private val waiting = ArrayDeque<Write>()
    private val writing = Any()

    internal fun add(writer: Any, write: () -> Unit) {
        val replaces = synchronized(waiting) {
            val replaces = waiting.lastOrNull()?.writer === writer
            if (replaces) waiting.removeLast()
            waiting.addLast(Write(writer, write))
            replaces
        }
        // The one it replaces has a task on its way, which will take this one instead
        if (!replaces) executor.execute { writeNext() }
    }

    internal fun writeAll() {
        while (writeNext()) Unit
    }

    /** Takes it under the same lock as it is written, so an older value is never written after a newer one. */
    private fun writeNext(): Boolean = synchronized(writing) {
        val next = synchronized(waiting) { waiting.removeFirstOrNull() } ?: return false
        next.run()
        true
    }

    companion object {
        /** For the open tabs and the closed ones: one that is closed or reopened goes from one file to the other. */
        internal val forTabs by lazy { WriteQueue(LatestWriter.backgroundExecutor()) }
    }
}
