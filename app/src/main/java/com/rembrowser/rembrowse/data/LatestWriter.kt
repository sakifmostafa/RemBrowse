package com.rembrowser.rembrowse.data

import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicReference

/**
 * Writes values that replace one another, such as a whole list saved again after each change:
 * only the newest value not yet written is held, and [executor] writes it.
 */
internal class LatestWriter<T : Any>(
    private val executor: Executor,
    private val write: (T) -> Unit
) {
    private val pending = AtomicReference<T?>(null)
    private val writing = Any()

    /** Never waits for a write under way, so it is safe to call on the main thread. */
    fun submit(value: T) {
        // A value already pending has a task on its way, which will take this one instead
        if (pending.getAndSet(value) == null) executor.execute { flush() }
    }

    /**
     * Writes the pending value on the calling thread. On return, everything submitted before the
     * call has been written: a write under way on another thread is waited for. The value is
     * taken under the same lock as the write, so an older one is never written after a newer one.
     */
    fun flush() {
        synchronized(writing) {
            pending.getAndSet(null)?.let(write)
        }
    }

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
