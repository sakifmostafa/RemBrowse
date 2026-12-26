package com.rembrowser.rembrowse.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.model.HistoryEntry
import com.rembrowser.rembrowse.model.HistoryMarks
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** The browsing history survives a restart in real SharedPreferences. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class BrowsingHistoryStoreTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun clear() {
        context.getSharedPreferences("rembrowse_history", Context.MODE_PRIVATE).edit().clear().commit()
    }

    // Writes on the calling thread, so the saved list is there when save() returns
    private fun store() = SharedPrefsBrowsingHistoryStore(context, writer = { it.run() })

    @Test
    fun savedHistory_loadsBackInOrder() {
        val entries = listOf(
            HistoryEntry("https://two.example/", "Two", 2_000L, titleChanges = 3),
            HistoryEntry("https://one.example/", "", 1_000L)
        )
        store().save(entries)

        assertEquals(entries, store().load())
    }

    @Test
    fun aHistoryAnEarlierVersionSaved_loads() {
        context.getSharedPreferences("rembrowse_history", Context.MODE_PRIVATE).edit()
            .putString("entries", """[{"url":"https://one.example/","title":"One","visitedAt":1000}]""").commit()
        assertEquals(listOf(HistoryEntry("https://one.example/", "One", 1_000L)), store().load())
    }

    @Test
    fun loadRightAfterASave_returnsIt_beforeTheExecutorHasRun() {
        val held = SharedPrefsBrowsingHistoryStore(context, writer = { })
        val entries = listOf(HistoryEntry("https://one.example/", "One", 1_000L))

        held.save(entries)

        assertEquals(entries, held.load())
    }

    @Test
    fun nothingSaved_orUnreadable_loadsEmpty() {
        assertTrue(store().load().isEmpty())
        context.getSharedPreferences("rembrowse_history", Context.MODE_PRIVATE).edit()
            .putString("entries", "not json").putString("marks", "nor this").commit()
        assertTrue(store().load().isEmpty())
        assertEquals(HistoryMarks(), store().loadMarks())
    }

    @Test
    fun whatWasTakenOut_loadsBack_andIsThereBeforeTheListWithoutIt() {
        val marks = HistoryMarks(clearedAt = 5, removed = mapOf("b1" to 7L, "a2" to 9L), syncRound = "round")
        val held = SharedPrefsBrowsingHistoryStore(context, writer = { })
        held.save(listOf(HistoryEntry("https://one.example/", "One", 1_000L)))
        held.saveMarks(marks)
        assertEquals(marks, store().loadMarks())
        assertEquals("The list is as an older version left it, or reads it", emptyList<HistoryEntry>(), store().load())
        held.flush()
        assertEquals(1, store().load().size)
        assertEquals(marks, store().loadMarks())
        store().saveMarks(HistoryMarks())
        assertEquals(HistoryMarks(), store().loadMarks())
    }
}
