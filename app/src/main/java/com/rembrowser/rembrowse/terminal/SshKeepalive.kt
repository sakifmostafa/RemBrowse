package com.rembrowser.rembrowse.terminal

import java.util.concurrent.Executor
import java.util.concurrent.Executors
import java.util.concurrent.ScheduledExecutorService
import java.util.concurrent.TimeUnit

/**
 * Keeps a quiet connection alive, as OpenSSH's ServerAliveInterval does: every [intervalMillis]
 * the server is asked for an answer ([ping], which blocks until it comes). Traffic both ways
 * stops a router's NAT, a firewall or the server's own idle limit from dropping a session
 * nobody is typing in, and an answer that never comes shows a connection that died without a
 * word (the network changed, the server went away). After [maxUnanswered] intervals with a ping
 * still waiting, [onDead] is called, once.
 *
 * Any end of a ping counts as an answer, a failure too: a server that answers the request the
 * wrong way is still there, and a connection that broke is reported by its reading thread.
 *
 * Pings run only while the device is awake (no wake lock or alarm, for the battery): a long deep
 * sleep can still let a router or server drop a session. Time asleep is never taken for a silent
 * server either, since the intervals stop counting too.
 */
internal class SshKeepalive(
    private val intervalMillis: Long,
    private val maxUnanswered: Int,
    private val ping: () -> Unit,
    private val onDead: () -> Unit,
    private val timer: ScheduledExecutorService = Executors.newSingleThreadScheduledExecutor { runnable ->
        Thread(runnable, "ssh-keepalive").apply { isDaemon = true }
    },
    // A ping can wait a long time, so each runs on a thread of its own, away from the timer
    private val pinger: Executor = Executor { runnable -> Thread(runnable, "ssh-keepalive-ping").apply { isDaemon = true }.start() }
) {
    private var stopped = false
    private var waiting = false
    private var unanswered = 0

    /** Whether a ping is out and not answered yet. */
    val isWaiting: Boolean
        @Synchronized get() = waiting

    fun start() {
        if (intervalMillis <= 0) return
        runCatching { timer.scheduleWithFixedDelay(::tick, intervalMillis, intervalMillis, TimeUnit.MILLISECONDS) }
    }

    /** One interval has passed: a ping goes out, or the one still out counts as unanswered. */
    internal fun tick() {
        var sendPing = false
        var dead = false
        synchronized(this) {
            if (stopped) return
            if (!waiting) {
                waiting = true
                unanswered = 0
                sendPing = true
            } else if (++unanswered >= maxUnanswered) {
                stopLocked()
                dead = true
            }
        }
        if (dead) onDead()
        if (sendPing) {
            pinger.execute {
                runCatching(ping)
                synchronized(this) { waiting = false }
            }
        }
    }

    fun stop() {
        synchronized(this) { stopLocked() }
    }

    private fun stopLocked() {
        if (stopped) return
        stopped = true
        timer.shutdownNow()
    }

    companion object {
        /** Every 30 seconds: well inside the shortest NAT and firewall idle limits in common use. */
        const val INTERVAL_MILLIS = 30_000L

        /** Three intervals (90 seconds awake) without an answer, as OpenSSH's ServerAliveCountMax. */
        const val MAX_UNANSWERED = 3
    }
}
