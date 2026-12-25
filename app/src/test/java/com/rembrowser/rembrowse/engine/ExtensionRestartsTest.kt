package com.rembrowser.rembrowse.engine

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.model.ArchivedAdBlocker
import com.rembrowser.rembrowse.model.DefaultAdBlocker
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.launch
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** An extension whose restart was cut short is switched on again, and no other. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ExtensionRestartsTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()

    // What each run of the app starts with: the notes on disk
    private fun nextRun() = ExtensionRestarts(SharedPrefsExtensionRestartStore(context))

    private fun ExtensionRestarts.repairsOff(id: String) = needsRepair(id, isOn = false, isOffByUser = true)

    @Test
    fun oneLeftOffByAnInterruptedRestart_isRepaired() {
        nextRun().begins("notes", isOn = true)

        val second = nextRun()
        assertTrue(second.repairsOff("notes"))
        assertFalse("once per run", second.repairsOff("notes"))
        second.settled("notes")
        assertFalse("It worked", nextRun().repairsOff("notes"))
    }

    @Test
    fun aRepairThatFails_isTriedOnceMore_andThenNoLonger() {
        nextRun().begins("notes", isOn = true)
        assertTrue(nextRun().repairsOff("notes"))
        // Nothing settled it: the repair failed, or the app ended during it
        assertTrue(nextRun().repairsOff("notes"))
        assertFalse("Were it what ends the app, no start would ever succeed", nextRun().repairsOff("notes"))
    }

    @Test
    fun aRestartThatSucceeded_leavesNoNote_andOneThatFailedDoes() {
        val first = nextRun()
        first.begins("done", isOn = true)(true)
        first.begins("failed", isOn = true)(false)
        assertEquals(setOf("failed"), SharedPrefsExtensionRestartStore(context).load().keys)
    }

    @Test
    fun whatTheUserDoesNext_waitsForTheRestartUnderway_whicheverWindowAskedForIt() = runTest {
        val restarts = nextRun()
        val ended = restarts.begins("notes", isOn = true)
        restarts.begins("other", isOn = true)(true)
        val next = launch { restarts.awaitEnd("notes") }
        runCurrent()
        assertFalse(next.isCompleted)
        ended(true)
        runCurrent()
        assertTrue(next.isCompleted)

        // Neither one that is done nor one never restarted keeps anybody waiting
        restarts.awaitEnd("notes")
        restarts.awaitEnd("other")
        restarts.awaitEnd("never")
        assertEquals(0L, testScheduler.currentTime)
    }

    @Test
    fun aRestartTheEngineNeverAnswersFor_isNotWaitedForForever() = runTest {
        val restarts = nextRun()
        restarts.begins("notes", isOn = true)
        restarts.awaitEnd("notes")
        assertEquals(ExtensionRestarts.LONGEST_RESTART_MILLIS, testScheduler.currentTime)
    }

    @Test
    fun oneTheUserSwitchedOff_staysOff() {
        val first = nextRun()
        // Off when its access changed: Gecko doesn't restart it
        first.begins("off before", isOn = false)
        // Switched off after a restart that failed, whose note had stayed
        first.begins("off after", isOn = true)
        first.settled("off after")

        val second = nextRun()
        assertFalse(second.repairsOff("off before"))
        assertFalse(second.repairsOff("off after"))
        assertFalse(second.repairsOff("never restarted"))
    }

    @Test
    fun oneSwitchedOffAtTheNextStart_beforeTheRepair_staysOff() {
        nextRun().begins("notes", isOn = true)
        val second = nextRun()
        second.settled("notes")
        assertFalse(second.repairsOff("notes"))
        assertFalse(nextRun().repairsOff("notes"))
    }

    @Test
    fun oneThatIsOnAfterAll_orOffForAnotherReason_isLeftAlone_andItsNoteGoes() {
        nextRun().run { begins("on", isOn = true); begins("blocked", isOn = true) }
        val second = nextRun()
        assertFalse(second.needsRepair("on", isOn = true, isOffByUser = false))
        assertFalse(second.needsRepair("blocked", isOn = false, isOffByUser = false))
        assertEquals(emptyMap<String, Boolean>(), SharedPrefsExtensionRestartStore(context).load())
    }

    @Test
    fun aRestartInThisRun_isNotTakenForAnInterruptedOne() {
        val run = nextRun()
        run.begins("notes", isOn = true)
        assertFalse(run.repairsOff("notes"))
    }

    @Test
    fun bothOfTheBrowsersOwnBlockers_workInPrivateTabs_andOtherBlockersWait() {
        assertTrue(ExtensionPrivateAccess.byDefault(DefaultAdBlocker.ID, emptyList()))
        assertTrue(ExtensionPrivateAccess.byDefault(ArchivedAdBlocker.ID, emptyList()))
        assertFalse(ExtensionPrivateAccess.byDefault("blocker@example.com", listOf("webRequest")))
    }

    @Test
    fun aButtonIsOff_onlyOnAPrivatePage_forAnExtensionKeptOut() {
        assertTrue(ExtensionPrivateAccess.isKeptFromPage(isActivePagePrivate = true, worksInPrivateTabs = false))
        assertFalse(ExtensionPrivateAccess.isKeptFromPage(isActivePagePrivate = true, worksInPrivateTabs = true))
        assertFalse(ExtensionPrivateAccess.isKeptFromPage(isActivePagePrivate = false, worksInPrivateTabs = false))
    }
}
