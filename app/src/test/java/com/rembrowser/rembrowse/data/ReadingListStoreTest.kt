package com.rembrowser.rembrowse.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.model.ReadingListEntry
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The reading list survives a restart in real SharedPreferences. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ReadingListStoreTest {

    private val prefs = ApplicationProvider.getApplicationContext<Application>()
        .getSharedPreferences("rembrowse_reading_list", Context.MODE_PRIVATE)

    @Before
    fun clear() {
        prefs.edit().clear().commit()
    }

    private fun store(run: Boolean = true) =
        SharedPrefsReadingListStore(ApplicationProvider.getApplicationContext(), writer = { if (run) it.run() })

    @Test
    fun everyPartOfAnEntry_loadsBack() {
        val entries = listOf(
            ReadingListEntry("a", "https://one.example/", "One", addedAtMillis = 1_000, changedAtMillis = 5_000, read = true),
            ReadingListEntry("b", "https://two.example/", "", addedAtMillis = 2_000)
        )
        store().save(entries)
        assertEquals(entries, store().load())
    }

    @Test
    fun aListNotWrittenYet_isLoadedAllTheSame() {
        val held = store(run = false)
        val entries = listOf(ReadingListEntry("a", "https://one.example/", "One", 1_000))
        held.save(entries)
        assertEquals(entries, held.load())
    }

    @Test
    fun oddEntries_areLeftOut_andTheRestKept() {
        assertTrue(store().load().isEmpty())
        prefs.edit().putString(
            "entries",
            """[{"url":"https://no-id.example/"},{"id":"x"},7,{"id":"a","url":"https://one.example/","addedAt":3,"later":"?"},
               {"id":"a","url":"https://twice.example/"}]"""
        ).commit()
        assertEquals(listOf(ReadingListEntry("a", "https://one.example/", "", 3)), store().load())
        prefs.edit().putString("entries", "not json").commit()
        assertTrue(store().load().isEmpty())
    }
}
