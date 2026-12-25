package com.rembrowser.rembrowse.engine

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.model.ArchivedAdBlocker
import com.rembrowser.rembrowse.model.DefaultAdBlocker
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** An extension whose restart was cut short is switched on again, and no other. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ExtensionRestartsTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()

    // What each run of the app starts with: the notes on disk
    private fun nextRun() = ExtensionRestarts(SharedPrefsExtensionRestartStore(context))

    private fun ExtensionRestarts.repairsOff(id: String) = needsRepair(id, isOn = false, isOffByUser = true)

    @Test
    fun oneLeftOffByAnInterruptedRestart_isRepaired_untilThatWorked() {
        nextRun().begins("notes", isOn = true)

        val second = nextRun()
        assertTrue(second.repairsOff("notes"))
        assertFalse("once per run", second.repairsOff("notes"))

        // The repair failed, or the process died again: the note is still there
        val third = nextRun()
        assertTrue(third.repairsOff("notes"))
        third.settled("notes")
        assertFalse(nextRun().repairsOff("notes"))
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
        assertEquals(emptySet<String>(), SharedPrefsExtensionRestartStore(context).load())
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
