package com.rembrowser.rembrowse.data

import android.app.Application
import android.content.Context
import android.content.ContextWrapper
import android.content.SharedPreferences
import android.util.Log
import androidx.core.content.edit
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.model.ClosedTab
import com.rembrowser.rembrowse.model.DeclaredSiteIcon
import com.rembrowser.rembrowse.model.DownloadItem
import com.rembrowser.rembrowse.model.HistoryEntry
import com.rembrowser.rembrowse.model.HistoryMarks
import com.rembrowser.rembrowse.model.ReadingListContent
import com.rembrowser.rembrowse.model.ReadingListEntry
import com.rembrowser.rembrowse.model.ReadingListRemoval
import com.rembrowser.rembrowse.model.SitePermissionKind
import com.rembrowser.rembrowse.model.SitePermissionState
import com.rembrowser.rembrowse.sync.SharedPrefsSyncStore
import com.rembrowser.rembrowse.sync.SyncConfig
import com.rembrowser.rembrowse.sync.SyncRound
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.shadows.ShadowLog

/** What is saved can end up cut short. Then it is ignored, and Android's log doesn't get to hear what was in it. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], application = Application::class)
class UnreadableStoresTest {

    /** Remembers the files the stores keep things in. */
    private val context = object : ContextWrapper(ApplicationProvider.getApplicationContext()) {
        val files = mutableSetOf<SharedPreferences>()

        override fun getApplicationContext(): Context = this

        override fun getSharedPreferences(name: String, mode: Int): SharedPreferences =
            super.getSharedPreferences(name, mode).also { files += it }
    }

    private val address = "https://secret.example/"

    /** What [save] saves is cut short by a character, and [load] finds nothing in it. */
    private fun check(what: String, save: () -> Unit, load: () -> Any) {
        context.files.clear()
        save()
        val cut = context.files.sumOf { file ->
            val texts = file.all.filterValues { it is String && "secret" in it }
            file.edit(commit = true) { texts.forEach { (key, text) -> putString(key, (text as String).dropLast(1)) } }
            texts.size
        }
        assertEquals("$what: saved once", 1, cut)
        ShadowLog.clear()

        val found = load()
        assertTrue("$what: $found", found is Collection<*> && found.isEmpty() || found is Map<*, *> && found.isEmpty())
        assertTrue("$what: it is noted", ShadowLog.getLogs().any { it.type == Log.WARN })
        val log = ShadowLog.getLogs().joinToString("\n") { "${it.msg} ${it.throwable?.stackTraceToString().orEmpty()}" }
        assertFalse("$what: $log", "secret" in log)
    }

    @Test
    fun whatCantBeRead_isIgnored_andKeptOutOfTheLog() {
        check(
            "history",
            { SharedPrefsBrowsingHistoryStore(context) { it.run() }.save(listOf(HistoryEntry(address, "A secret", 1))) },
            { SharedPrefsBrowsingHistoryStore(context) { it.run() }.load() }
        )
        check(
            "what was removed from the history",
            {
                val store = SharedPrefsBrowsingHistoryStore(context) { it.run() }
                store.save(emptyList())
                store.saveMarks(HistoryMarks(removed = mapOf("secret" to 1L)))
            },
            { SharedPrefsBrowsingHistoryStore(context) { it.run() }.loadMarks().removed }
        )
        check(
            "closed tabs",
            { SharedPrefsClosedTabStore(context, WriteQueue { it.run() }).save(listOf(ClosedTab("a", address, "A secret", 0, desktopMode = false))) },
            { SharedPrefsClosedTabStore(context, WriteQueue { it.run() }).load() }
        )
        val entry = ReadingListEntry("a", address, "A secret", addedAtMillis = 1)
        check(
            "reading list",
            { SharedPrefsReadingListStore(context) { it.run() }.save(ReadingListContent(listOf(entry))) },
            { SharedPrefsReadingListStore(context) { it.run() }.load().entries }
        )
        check(
            "what was removed from the reading list",
            { SharedPrefsReadingListStore(context) { it.run() }.save(ReadingListContent(removals = listOf(ReadingListRemoval("secret", 1)))) },
            { SharedPrefsReadingListStore(context) { it.run() }.load().removals }
        )
        check(
            "downloads",
            { SharedPrefsDownloadHistoryStore(context).save(listOf(DownloadItem("a", "secret.zip", address, "application/zip"))) },
            { SharedPrefsDownloadHistoryStore(context).load() }
        )
        check(
            "site permissions",
            { SharedPrefsSitePermissionStore(context).set("https://secret.example", SitePermissionKind.CAMERA, SitePermissionState.ALLOW) },
            { SharedPrefsSitePermissionStore(context).entries() }
        )
        check(
            "site icons",
            { SharedPrefsDeclaredSiteIconStore(context) { it.run() }.save(mapOf("secret.example" to listOf(DeclaredSiteIcon(address)))) },
            { SharedPrefsDeclaredSiteIconStore(context) { it.run() }.load() }
        )
        check(
            "a terminal's commands",
            { SharedPrefsTerminalStore(context).saveCommandHistory(listOf("open secret")) },
            { SharedPrefsTerminalStore(context).loadCommandHistory() }
        )
        val config = SyncConfig("https://sync.example", "a", "Phone", rounds = mapOf("secret" to SyncRound("1")))
        check(
            "what is synced",
            { SharedPrefsSyncStore(context) { it.run() }.saveConfig(config) },
            { SharedPrefsSyncStore(context) { it.run() }.loadConfig()!!.rounds }
        )
    }
}
