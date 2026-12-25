package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.fakes.FakeReadingListStore
import com.rembrowser.rembrowse.model.ReadingListNotice.Kind
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** Saving pages to read later: their order, saving twice, and removing with undo. */
class ReadingListViewModelTest {

    private val store = FakeReadingListStore()
    private var now = 0L
    private var ids = 0
    private fun viewModel() = ReadingListViewModel(store, idGenerator = { "id${++ids}" }, clock = { ++now })
    private val list = viewModel()

    private val titles get() = list.entries.value.map { it.title }
    private fun id(title: String) = list.entries.value.first { it.title == title }.id

    private fun addThree() = listOf("a", "b", "c").forEach { list.add("https://$it.example/", it) }

    @Test
    fun unreadPagesComeFirst_theNewestAtTheTop() {
        addThree()
        assertEquals(listOf("c", "b", "a"), titles)
        list.setRead(id("c"), true)
        list.setRead(id("a"), true)
        assertEquals(listOf("b", "a", "c"), titles)
        assertEquals("The same after a restart", titles, viewModel().entries.value.map { it.title })
    }

    @Test
    fun everyChange_isDated_andTheIdStays() {
        list.add("https://a.example/", " a ")
        val added = list.entries.value.single()
        assertEquals("a", added.title)
        assertEquals(added.addedAtMillis, added.changedAtMillis)
        list.setRead(added.id, true)
        val read = list.entries.value.single()
        assertEquals(added.copy(read = true, changedAtMillis = read.changedAtMillis), read)
        assertTrue(read.changedAtMillis > added.changedAtMillis)
        list.setRead(added.id, true)
        assertEquals("Nothing changed, so nothing is dated", read, list.entries.value.single())
    }

    @Test
    fun aPageSavedTwice_isThereOnce_andUnreadAgainIfItWasRead() {
        addThree()
        list.add("https://a.example/", "a")
        assertEquals(Kind.ALREADY_THERE, list.notice.value?.kind)
        assertEquals(listOf("c", "b", "a"), titles)

        val id = id("a")
        list.setRead(id, true)
        list.add("https://a.example/", null)
        assertEquals(Kind.ADDED, list.notice.value?.kind)
        assertEquals(listOf("a", "c", "b"), titles)
        assertEquals(id, id("a"))
    }

    @Test
    fun aRemovedPage_comesBackWhereItWas() {
        addThree()
        val before = id("b")
        list.remove(before)
        assertEquals(listOf("c", "a"), titles)
        assertEquals(Kind.REMOVED, list.notice.value?.kind)
        list.undoRemove()
        assertEquals(listOf("c", "b", "a"), titles)
        assertEquals(before, id("b"))
        assertNull(list.notice.value)
        assertEquals(titles, store.saved.map { it.title })
    }

    @Test
    fun undo_isGoneWithItsNote_andNeverMakesASecondEntry() {
        addThree()
        list.remove(id("b"))
        list.dismissNotice()
        list.undoRemove()
        assertEquals(listOf("c", "a"), titles)

        list.remove(id("a"))
        list.add("https://a.example/", "a")
        list.undoRemove()
        assertEquals(listOf("a", "c"), titles)
    }
}
