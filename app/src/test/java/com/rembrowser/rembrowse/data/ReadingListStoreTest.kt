package com.rembrowser.rembrowse.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.model.ReadingListContent
import com.rembrowser.rembrowse.model.ReadingListEntry
import com.rembrowser.rembrowse.model.ReadingListRemoval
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
            ReadingListEntry("a", "https://one.example/", "One", addedAtMillis = 1_000, changedAtMillis = 5_000, read = true, keptAtMillis = 9),
            ReadingListEntry("b", "https://two.example/", "", addedAtMillis = 2_000)
        )
        val content = ReadingListContent(entries, listOf(ReadingListRemoval("c", 7_000)))
        store().save(content)
        assertEquals(content, store().load())
        store().save(content.copy(syncRound = "r"))
        assertEquals("r", store().load().syncRound)
    }

    @Test
    fun aListNotWrittenYet_isLoadedAllTheSame() {
        val held = store(run = false)
        val entries = listOf(ReadingListEntry("a", "https://one.example/", "One", 1_000))
        held.save(ReadingListContent(entries))
        assertEquals(entries, held.load().entries)
    }

    @Test
    fun oddEntries_areLeftOut_andTheRestKept() {
        assertEquals(ReadingListContent(), store().load())
        prefs.edit().putString(
            "entries",
            """[{"url":"https://no-id.example/"},{"id":"x"},7,{"id":"a","url":"https://one.example/","addedAt":3,"later":"?"},
               {"id":"a","url":"https://twice.example/"}]"""
        ).commit()
        assertEquals(listOf(ReadingListEntry("a", "https://one.example/", "", 3)), store().load().entries)
        prefs.edit().putString("entries", "not json").commit()
        assertTrue(store().load().entries.isEmpty())
    }

    @Test
    fun removals_areReadApartFromTheEntries_andHoldOnlyTheIdAndTheTime() {
        val entries = listOf(ReadingListEntry("a", "https://one.example/", "One", 1_000))
        store().save(ReadingListContent(entries, listOf(ReadingListRemoval("gone", 5))))
        assertEquals("""[{"id":"gone","at":5}]""", prefs.getString("removals", null))

        prefs.edit().putString("removals", """[{"at":3},7,{"id":"x","at":9,"later":"?"},{"id":"x","at":1}]""").commit()
        assertEquals(listOf(ReadingListRemoval("x", 9)), store().load().removals)
        prefs.edit().putString("removals", "not json").commit()
        assertEquals("The list itself is untouched", ReadingListContent(entries), store().load())
        prefs.edit().remove("removals").commit()
        assertEquals("A list from before there were any", ReadingListContent(entries), store().load())
    }
}
