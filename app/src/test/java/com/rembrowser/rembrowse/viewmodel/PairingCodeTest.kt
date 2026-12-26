package com.rembrowser.rembrowse.viewmodel

import android.app.Application
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.fakes.FakeSyncServer
import com.rembrowser.rembrowse.fakes.SyncedDevices
import com.rembrowser.rembrowse.model.SettingsSection
import kotlin.random.Random
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

private const val MINUTE = 60_000L
private const val PAGE = "https://news.example/"

/**
 * Who sees the code for a new device: only whoever opened the screen lock for it, for as long as
 * they are there. For the user, who may come back, it works all the same.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class PairingCodeTest {
    private val lock = FakeScreenLock()
    private val settings = SettingsSection.SYNC.url

    /** A device that syncs, with Settings → Sync on screen. */
    private inner class Laptop(private val test: TestScope) {
        val room = SyncedDevices(test)
        val device = room.Device("Laptop", lock = lock).also { room.join(it) }
        val sync get() = device.sync
        val code get() = device.state.pairingCode
        val isHidden get() = device.state.isCodeHidden

        /** Chooses Add a device, and opens the screen lock if there is one. */
        fun addDevice(): String {
            sync.showPairingCode()
            if (lock.isSet) lock.answer()
            room.settle(100)
            assertFalse(isHidden)
            return code!!
        }

        fun showAgain(isOpen: Boolean = true) {
            sync.showHiddenCode()
            lock.answer(isOpen)
            room.settle(100)
        }

        fun open(vararg urls: String) {
            device.browser.show(*urls)
            test.runCurrent()
        }

        fun leaveAndComeBack(millis: Long = 100) {
            sync.setWindowShown(false)
            room.settle(millis)
            sync.setWindowShown(true)
        }

        fun assertHidden() {
            assertNull(code)
            assertTrue("The user is told that there is one", isHidden)
            assertEquals("It still works", 1, room.server.pairs.size)
        }

        fun assertGone() {
            room.settle(100)
            assertNull(code)
            assertFalse(isHidden)
            assertTrue(room.server.pairs.isEmpty())
        }
    }

    private fun onLaptop(check: Laptop.() -> Unit) = runTest { Laptop(this).check() }

    @Test
    fun onceTheWindowWasGone_itTakesTheScreenLockAgain() = onLaptop {
        val shown = addDevice()
        sync.setWindowShown(false)
        assertHidden()
        room.settle(5 * MINUTE)
        sync.setWindowShown(true)
        assertHidden()
        assertEquals("Only asked when the user wants to see it", 1, lock.asked.size)

        showAgain(isOpen = false)
        assertHidden()
        showAgain()
        assertEquals(shown, code)
        assertFalse(isHidden)
        val phone = room.Device("Phone")
        phone.sync.join("sync.example.com", shown, "")
        room.settle()
        assertTrue("${phone.state.error}", phone.state.isOn)
    }

    @Test
    fun onceItsPageWasOutOfSight_itTakesTheScreenLockAgain() = onLaptop {
        val shown = addDevice()
        // A link from another app, say, or another part of Settings
        for (elsewhere in listOf(PAGE, SettingsSection.PASSWORDS.url)) {
            open(elsewhere)
            open(settings)
            assertHidden()
            showAgain()
            assertEquals(shown, code)
        }
        sync.showHiddenCode()
        open(PAGE)
        lock.answer()
        open(settings)
        assertHidden()
    }

    @Test
    fun ofTwoPanesWithSettings_oneIsEnough() = onLaptop {
        open(settings, settings)
        val shown = addDevice()
        open(PAGE, settings)
        assertEquals(shown, code)
        open(PAGE, PAGE)
        open(settings, PAGE)
        assertHidden()
    }

    @Test
    fun aCodeThatComesLate_isHiddenFromWhoeverIsThereByThen() = onLaptop {
        room.server.pairingDelay = 40_000
        fun ask() {
            sync.showPairingCode()
            lock.answer()
            room.settle(5_000)
            assertNull(code)
            assertFalse("There is none yet", isHidden)
        }
        ask()
        room.settle(40_000)
        assertNotNull(code)

        val ways = listOf<() -> Unit>(
            { leaveAndComeBack() },
            { leaveAndComeBack(millis = MINUTE) },
            { open(PAGE); open(settings) },
            { sync.setWindowSmall(true); sync.setWindowSmall(false) }
        )
        for (leave in ways) {
            sync.closePairing()
            ask()
            leave()
            room.settle(MINUTE)
            assertHidden()
            showAgain()
            assertNotNull(code)
        }
    }

    @Test
    fun whereAndroidsLockCoversTheWindow_theCodeIsThereWhenTheWindowIsBack() = onLaptop {
        sync.showPairingCode()
        sync.setWindowShown(false)
        room.settle(20_000)
        lock.answer()
        room.settle(500)
        assertNull("Not to be seen behind Android's window", code)
        sync.setWindowShown(true)
        assertNotNull(code)

        // This time the user goes somewhere else from there
        leaveAndComeBack()
        sync.showHiddenCode()
        sync.setWindowShown(false)
        lock.answer()
        room.settle(5_000)
        sync.setWindowShown(true)
        assertHidden()
    }

    @Test
    fun withoutAScreenLock_theCodeStaysOnShow() = onLaptop {
        lock.isSet = false
        val shown = addDevice()
        fun assertShown() = assertEquals(shown to false, code to isHidden)
        sync.setWindowShown(false)
        assertShown()
        room.settle(5 * MINUTE)
        sync.setWindowShown(true)
        open(PAGE)
        open(settings)
        assertShown()
        assertTrue(lock.asked.isEmpty())
        room.settle(5 * MINUTE)
        assertGone()
    }

    @Test
    fun ifTheScreenLockWasTakenOffSince_theCodeStaysHidden() = onLaptop {
        addDevice()
        leaveAndComeBack()
        lock.isSet = false
        sync.showHiddenCode()
        room.settle(100)
        assertHidden()
        assertTrue("The user is told why", device.state.needsScreenLock)
    }

    @Test
    fun aHiddenCodeGoes_withDone_andAfterTenMinutes() = onLaptop {
        addDevice()
        leaveAndComeBack()
        sync.closePairing()
        assertGone()

        addDevice()
        leaveAndComeBack(millis = 9 * MINUTE)
        assertHidden()
        room.settle(MINUTE)
        assertGone()

        addDevice()
        sync.setWindowShown(false)
        room.settle(10 * MINUTE)
        assertGone()
        sync.setWindowShown(true)
        assertGone()

        // Nothing notices the time that the device sleeps
        addDevice()
        sync.setWindowShown(false)
        device.slept += 9 * MINUTE
        sync.setWindowShown(true)
        assertHidden()
        sync.setWindowShown(false)
        device.slept += MINUTE
        sync.setWindowShown(true)
        assertGone()
    }

    @Test
    fun aWindowAsSmallAsAVideo_showsNothingOfIt() = onLaptop {
        addDevice()
        sync.setWindowSmall(true)
        assertNull(code)
        assertFalse("It would cover the video", isHidden)
        sync.setWindowSmall(false)
        assertHidden()
        // The lock opened by somebody who is in another app by then
        sync.showHiddenCode()
        sync.setWindowSmall(true)
        lock.answer()
        assertNull(code)
        sync.setWindowSmall(false)
        assertHidden()
    }

    @Test
    fun theLocksQuestionNamesTheServer_andCountsForNoOther() = onLaptop {
        sync.showPairingCode()
        assertEquals("Sync server: sync.example.com", lock.detail)
        sync.turnOff()
        room.settle()
        sync.setUp("https://other.example:8443/sync", FakeSyncServer.KEY, "")
        room.settle()
        lock.answer()
        assertGone()
        sync.showPairingCode()
        assertEquals("Sync server: other.example:8443/sync", lock.detail)
        // Another room on the same server is another place, too
        sync.turnOff()
        room.settle()
        sync.setUp("https://other.example:8443/sync", FakeSyncServer.KEY, "")
        room.settle()
        lock.answer()
        assertGone()
    }

    /** Whatever the user, somebody else and a slow server do, in any order. */
    @Test
    fun itIsOnlySeen_whileWhoeverOpenedTheLockIsThere() {
        var seen = 0
        var hidden = 0
        for (seed in 1..60) runTest {
            val random = Random(seed)
            Laptop(this).run {
                var isThere = true // The window
                var isOpen = true // Settings → Sync
                var isAsked = false
                var openedAt: Long? = null // By whoever is there, or was before Android's own window came up
                repeat(120) {
                    when (random.nextInt(11)) {
                        0 -> if (isThere) sync.showPairingCode().also { isAsked = true }
                        1 -> if (isThere && isHidden) sync.showHiddenCode().also { isAsked = true }
                        2, 3 -> if (isAsked) {
                            isAsked = false
                            val opens = random.nextInt(4) > 0
                            if (opens) openedAt = device.now().takeIf { isOpen }
                            lock.answer(opens)
                        }
                        4 -> {
                            isThere = false
                            openedAt = null
                            sync.setWindowShown(false)
                        }
                        5, 6 -> if (!isThere) {
                            isThere = true
                            if (openedAt?.let { device.now() - it > 3_000 } == true) openedAt = null
                            sync.setWindowShown(true)
                        }
                        7 -> {
                            isOpen = random.nextBoolean()
                            if (!isOpen) openedAt = null
                            open(if (isOpen) settings else PAGE)
                        }
                        8 -> if (random.nextInt(3) == 0) sync.closePairing()
                        9 -> room.server.pairingDelay = random.nextLong(8_000)
                        10 -> if (random.nextInt(5) == 0) device.slept += random.nextLong(5 * MINUTE)
                    }
                    room.settle(listOf(0L, 200L, 2_000L, 10_000L, 2 * MINUTE).random(random))
                    val state = "Seed $seed, step $it"
                    if (code != null) assertTrue(state, isThere && isOpen && openedAt != null)
                    assertFalse(state, code != null && isHidden)
                    if (code != null) seen++
                    if (isHidden) hidden++
                    if (!device.state.isBusy) assertEquals(state, room.server.pairs.isNotEmpty(), code != null || isHidden)
                }
            }
        }
        assertTrue("$seen, $hidden", seen > 200 && hidden > 200)
    }
}
