package com.rembrowser.rembrowse.engine

import com.rembrowser.rembrowse.engine.NetworkStatusSyncRules.Companion.MAX_NUDGES
import com.rembrowser.rembrowse.engine.NetworkStatusSyncRules.Companion.MIN_GAP_MS
import com.rembrowser.rembrowse.engine.NetworkStatusSyncRules.Companion.WINDOW_MS
import com.rembrowser.rembrowse.engine.NetworkStatusSyncRules.EngineStatus
import com.rembrowser.rembrowse.engine.NetworkStatusSyncRules.Outcome
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.mozilla.gecko.util.NetworkUtils

/** When the engine is handed a network update to bring it back online, and when it is left alone. */
class NetworkStatusSyncRulesTest {

    private var time = 1_000_000L
    private var androidConnected = true
    private val logged = mutableListOf<String>()

    /**
     * GeckoView's listener as far as the rules can see it: an update makes it read Android's
     * state and remember what it sent.
     */
    private inner class FakeEngine : NetworkStatusSyncRules.Engine {
        var status: EngineStatus? = EngineStatus.UP
        var updates = 0

        override fun lastSentStatus() = status

        override fun takeUpdate() {
            updates++
            status = if (androidConnected) EngineStatus.UP else EngineStatus.DOWN
        }
    }

    private val engine = FakeEngine()
    private val rules = NetworkStatusSyncRules(engine, { androidConnected }, { time }, log = { logged += it })

    private fun look(reason: String = "test", appOnScreen: Boolean = true) = rules.look(reason, appOnScreen)

    @Test
    fun `capability changes never ask for a look and never reach the engine`() {
        engine.status = EngineStatus.UP
        repeat(1_000) { assertFalse(rules.onSuspendedChanged(nowSuspended = false)) }

        assertEquals(1_000L, rules.ignoredEvents)
        assertEquals(0, engine.updates)
        assertTrue(logged.isEmpty())
    }

    @Test
    fun `capability changes ask for nothing even while the engine is down`() {
        engine.status = EngineStatus.DOWN
        repeat(1_000) { assertFalse(rules.onSuspendedChanged(nowSuspended = false)) }
        assertEquals(0, engine.updates)
    }

    @Test
    fun `a suspended network becoming usable asks for one look`() {
        assertFalse(rules.onSuspendedChanged(nowSuspended = true))
        assertTrue(rules.onSuspendedChanged(nowSuspended = false))
        assertFalse(rules.onSuspendedChanged(nowSuspended = false))
    }

    @Test
    fun `an unblock after the engine read the network as down nudges once`() {
        // Blocked when the app came to the screen: GeckoView read "not connected" and said so
        assertFalse(rules.onBlockedChanged(nowBlocked = true))
        androidConnected = false
        engine.status = EngineStatus.DOWN
        assertEquals(Outcome.Left, look("app on screen"))

        androidConnected = true
        assertTrue(rules.onBlockedChanged(nowBlocked = false))
        assertEquals(Outcome.Nudged, look("network unblocked"))

        assertEquals(1, engine.updates)
        assertEquals(EngineStatus.UP, engine.status)
        assertEquals(1, logged.size)
        assertTrue(logged.single(), logged.single().startsWith("nudge 1 (network unblocked)"))
        // Nothing more to correct
        assertEquals(Outcome.Left, look("network unblocked"))
        assertEquals(1, engine.updates)
    }

    @Test
    fun `every report of not blocked asks for a look, a block starting doesn't`() {
        // Including the first report and one whose block was never reported (a frozen app can
        // miss it): the look itself changes nothing unless the engine is wrongly offline
        assertTrue(rules.onBlockedChanged(nowBlocked = false))
        assertFalse(rules.onBlockedChanged(nowBlocked = true))
        assertTrue(rules.onBlockedChanged(nowBlocked = false))
        assertTrue(rules.onBlockedChanged(nowBlocked = false))
        rules.onNetworkLost()
        assertEquals(2L, rules.ignoredEvents)
    }

    @Test
    fun `a new default network asks for a look`() {
        assertTrue(rules.onNetworkAvailable())
    }

    @Test
    fun `coming to the screen nudges only when the engine is down and Android is connected`() {
        engine.status = EngineStatus.UP
        androidConnected = true
        assertEquals(Outcome.Left, look("app on screen"))

        engine.status = EngineStatus.DOWN
        androidConnected = false
        assertEquals(Outcome.Left, look("app on screen"))
        assertEquals(0, engine.updates)

        androidConnected = true
        assertEquals(Outcome.Nudged, look("app on screen"))
        assertEquals(1, engine.updates)
    }

    @Test
    fun `no nudge while the engine already has the network up`() {
        engine.status = EngineStatus.UP
        repeat(50) {
            time += MIN_GAP_MS
            assertEquals(Outcome.Left, look())
        }
        assertEquals(0, engine.updates)
        assertTrue(logged.isEmpty())
    }

    @Test
    fun `no nudge before the engine was told anything, or when it can't be read`() {
        engine.status = EngineStatus.UNKNOWN
        assertEquals(Outcome.Left, look())
        engine.status = null
        assertEquals(Outcome.Left, look())
        assertEquals(0, engine.updates)
    }

    @Test
    fun `no nudge while the app is off screen`() {
        engine.status = EngineStatus.DOWN
        assertEquals(Outcome.Left, look(appOnScreen = false))
        assertEquals(0, engine.updates)
    }

    @Test
    fun `the engine is never handed an update that would say down`() {
        androidConnected = false
        for (status in listOf(EngineStatus.UP, EngineStatus.DOWN, EngineStatus.UNKNOWN, null)) {
            engine.status = status
            assertEquals(Outcome.Left, look())
        }
        assertEquals(0, engine.updates)
    }

    @Test
    fun `a second nudge waits for the gap`() {
        engine.status = EngineStatus.DOWN
        assertEquals(Outcome.Nudged, look())

        // GeckoView's own listener reads "down" again straight away
        engine.status = EngineStatus.DOWN
        time += 3_000
        assertEquals(Outcome.TooSoon(MIN_GAP_MS - 3_000), look())
        assertEquals(1, engine.updates)

        time += MIN_GAP_MS - 3_000
        assertEquals(Outcome.Nudged, look())
        assertEquals(2, engine.updates)
    }

    @Test
    fun `a network that keeps flapping gets a fixed number of nudges`() {
        val start = time
        // The engine is told "down" again after every correction, for most of the window
        var nudged = 0
        while (time - start < WINDOW_MS - MIN_GAP_MS) {
            engine.status = EngineStatus.DOWN
            if (look() == Outcome.Nudged) nudged++
            time += 1_000
        }
        assertEquals(MAX_NUDGES, nudged)
        assertEquals(MAX_NUDGES, engine.updates)
        engine.status = EngineStatus.DOWN
        assertEquals(Outcome.Capped, look())
        // One line per nudge and one for the limit, however often it was hit
        assertEquals(MAX_NUDGES + 1, logged.size)

        // Once the oldest correction is a window old there is room for one more, and the limit
        // is reported again the next time it is hit
        time = start + WINDOW_MS
        assertEquals(Outcome.Nudged, look())
        assertEquals(MAX_NUDGES + 1, engine.updates)
        engine.status = EngineStatus.DOWN
        time += 1_000
        assertEquals(Outcome.Capped, look())
        assertEquals(MAX_NUDGES + 3, logged.size)
    }

    @Test
    fun `GeckoView still has the field the last sent status is read from`() {
        val field = GeckoLastSentStatus.field
        assertNotNull("GeckoNetworkManager.${GeckoLastSentStatus.FIELD} is gone: see GeckoLastSentStatus", field)
        assertEquals(NetworkUtils.NetworkStatus::class.java, field!!.type)
    }
}
