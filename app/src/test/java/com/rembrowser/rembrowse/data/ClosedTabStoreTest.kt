package com.rembrowser.rembrowse.data

import android.app.Application
import android.content.Context
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.model.ClosedTab
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Closed tabs survive a restart in real SharedPreferences. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34])
class ClosedTabStoreTest {

    private val context = ApplicationProvider.getApplicationContext<Application>()

    @Before
    fun clear() {
        context.getSharedPreferences("rembrowse_closed_tabs_v1", Context.MODE_PRIVATE).edit().clear().commit()
    }

    // Writes on the calling thread, so the saved list is there when save() returns
    private fun store() = SharedPrefsClosedTabStore(context, writer = { it.run() })

    @Test
    fun savedTabs_loadsBackInOrder() {
        val tabs = listOf(
            ClosedTab("2", "https://two.example/", "Two", 3, desktopMode = false),
            ClosedTab("1", "https://one.example/", "", 0, desktopMode = true)
        )
        store().save(tabs)

        assertEquals(tabs, store().load())
    }

    @Test
    fun theGroupOfAClosedTab_isKept_andMissingFromOlderData() {
        val grouped = ClosedTab("2", "https://two.example/", "Two", 3, desktopMode = true, groupId = "g")
        val loose = ClosedTab("1", "https://one.example/", "One", 0, desktopMode = true)
        store().save(listOf(grouped, loose))
        assertEquals(listOf(grouped, loose), store().load())

        context.getSharedPreferences("rembrowse_closed_tabs_v1", Context.MODE_PRIVATE).edit()
            .putString("tabs", """[{"id":"1","url":"https://one.example/","title":"One","index":0,"desktop":true}]""").commit()
        assertEquals(listOf(loose), store().load())
    }

    @Test
    fun loadRightAfterASave_returnsIt_beforeTheExecutorHasRun() {
        val held = SharedPrefsClosedTabStore(context, writer = { })
        val tabs = listOf(ClosedTab("1", "https://one.example/", "One", 0, desktopMode = true))

        held.save(tabs)

        assertEquals(tabs, held.load())
    }

    @Test
    fun nothingSaved_orUnreadable_loadsEmpty() {
        assertTrue(store().load().isEmpty())
        context.getSharedPreferences("rembrowse_closed_tabs_v1", Context.MODE_PRIVATE).edit()
            .putString("tabs", "not json").commit()
        assertTrue(store().load().isEmpty())
    }
}
