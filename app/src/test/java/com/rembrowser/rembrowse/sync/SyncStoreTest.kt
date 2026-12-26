package com.rembrowser.rembrowse.sync

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** What this device's part in syncing looks like after a restart, in real SharedPreferences. */
@RunWith(RobolectricTestRunner::class)
class SyncStoreTest {
    private val context = ApplicationProvider.getApplicationContext<Application>()
    private val prefs = context.getSharedPreferences("sync", Context.MODE_PRIVATE)
    private val config = SyncConfig("https://sync.example.com", "bbbbbbbbbbbbbbbb", "Laptop", syncBookmarks = false)

    @Before
    fun clear() {
        prefs.edit().clear().commit()
    }

    private fun store() = SharedPrefsSyncStore(context, writer = { it.run() })

    @Test
    fun whatIsTurnedOnIsStillOn() {
        val on = config.copy(rounds = mapOf("readinglist" to SyncRound("aaaa"), "later" to SyncRound("bbbb")))
        store().saveConfig(on)
        assertEquals(on, store().loadConfig())
        store().saveConfig(on.copy(rounds = on.rounds - "readinglist"))
        assertEquals(mapOf("later" to SyncRound("bbbb")), store().loadConfig()?.rounds)
    }

    @Test
    fun whenDocumentsWereSentIsKept_andAnEarlierVersionsMemoryLoadsWithoutIt() {
        val memory = SyncMemory(opened = listOf("page"), sentAt = mapOf("aaaa" to 5L))
        store().saveMemory(memory)
        assertEquals(memory, store().loadMemory())
        prefs.edit().putString("memory", """{"sent":[],"opened":["page"]}""").commit()
        assertEquals(memory.copy(sentAt = emptyMap()), store().loadMemory())
    }

    @Test
    fun whatAnEarlierVersionSavedHasNothingNewTurnedOn() {
        prefs.edit().putString("address", config.address).putString("deviceId", config.deviceId)
            .putString("deviceName", config.deviceName).putBoolean("syncBookmarks", false).putBoolean("shareTabs", true).commit()
        assertEquals(config, store().loadConfig())
        prefs.edit().putString("kinds", "not json").commit()
        assertEquals(config, store().loadConfig())
    }

    @Test
    fun whatWasOnWithOtherDevicesIsNotOnWithTheNextOnes() {
        val on = config.copy(rounds = mapOf("readinglist" to SyncRound("aaaa")))
        store().saveConfig(on)
        store().saveConfig(null)
        assertNull(store().loadConfig())
        assertFalse(prefs.contains("kinds"))

        // An earlier version turns sync off and on again, and leaves what it doesn't know
        store().saveConfig(on)
        prefs.edit().putString("deviceId", "cccccccccccccccc").commit()
        assertEquals(emptyMap<String, SyncRound>(), store().loadConfig()?.rounds)
    }
}
