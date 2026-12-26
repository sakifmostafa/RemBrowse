package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.fakes.FakeReadingListStore
import com.rembrowser.rembrowse.model.ReadingListContent
import com.rembrowser.rembrowse.model.ReadingListNotice.Kind
import com.rembrowser.rembrowse.model.ReadingListRemoval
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
        assertEquals(titles, store.saved.entries.map { it.title })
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

    @Test
    fun aRemoval_leavesTheIdAndTheTime_untilItIsUndone() {
        addThree()
        val gone = id("b")
        list.remove(gone)
        val removal = store.saved.removals.single()
        assertEquals(gone, removal.id)
        assertTrue(removal.removedAtMillis > 2)

        list.undoRemove()
        assertTrue(store.saved.removals.isEmpty())
        val back = list.entries.value.first { it.id == gone }
        assertTrue("Coming back is the later change", back.changedAtMillis > removal.removedAtMillis)

        // Saved again later it is a new entry, and the old one stays removed
        list.remove(gone)
        list.add("https://b.example/", "b")
        assertEquals(listOf(gone), store.saved.removals.map { it.id })
        assertTrue(id("b") != gone)
    }

    @Test
    fun aRemoval_countsAsLaterThanTheEntry_evenWithTheClockSetBack() {
        now = 1_000
        list.add("https://a.example/", "a")
        now = 10
        list.setRead(id("a"), true)
        val changed = list.entries.value.single().changedAtMillis
        assertTrue(changed > 1_001)
        list.remove(id("a"))
        assertTrue(store.saved.removals.single().removedAtMillis > changed)
    }

    @Test
    fun removals_areForgottenAfterAYear() {
        addThree()
        list.remove(id("a"))
        now += ReadingListContent.KEEP_REMOVALS_MS / 2
        list.remove(id("b"))
        assertEquals(2, store.saved.removals.size)
        now += ReadingListContent.KEEP_REMOVALS_MS / 2 + 10
        val later = viewModel()
        later.setRead(later.entries.value.single().id, true)
        assertEquals(listOf("id2"), store.saved.removals.map { it.id })
    }

    @Test
    fun removals_areLeftToTheOtherDevicesNews_whileTheListIsSynced() {
        addThree()
        list.applySynced(list.content.value.copy(syncRound = "r"))
        list.remove(id("a"))
        now += ReadingListContent.KEEP_REMOVALS_MS + 10
        val later = viewModel()
        later.setRead(later.entries.value.first().id, true)
        assertEquals(listOf("id1"), store.saved.removals.map { it.id })
    }

    @Test
    fun whileTheListIsNotSynced_aRemovalIsNoted_forNobody() {
        addThree()
        list.remove(id("a"))
        list.setSynced(false)
        list.remove(id("b"))
        assertEquals("What was removed before still counts", listOf("id1"), store.saved.removals.map { it.id })
        list.undoRemove()
        assertEquals(listOf("c", "b"), titles)
        list.setSynced(true)
        list.remove(id("c"))
        assertEquals(listOf("id1", "id3"), store.saved.removals.map { it.id })
    }

    @Test
    fun aPageSavedOnTwoDevices_isShownOnce_andRemovedAsOne() {
        addThree()
        val other = list.entries.value.first { it.id == id("a") }.copy(id = "other", title = "later", addedAtMillis = 50, changedAtMillis = 50)
        list.applySynced(list.content.value.with(other))
        assertEquals(listOf("later", "c", "b"), titles)
        assertEquals("The other one is kept", 4, store.saved.entries.size)
        assertEquals("The same after a restart", titles, viewModel().entries.value.map { it.title })
        list.remove("other")
        assertEquals(listOf("c", "b"), titles)
        assertEquals(setOf("id1", "other"), store.saved.removals.map { it.id }.toSet())
        list.undoRemove()
        assertEquals(setOf("later", "c", "b"), store.saved.entries.map { it.title }.toSet())
    }

    @Test
    fun aPageKeptByADeviceWhoseClockIsAhead_canStillBeRemoved() {
        addThree()
        val entry = list.entries.value.first { it.id == id("a") }.copy(keptAtMillis = 9_000)
        list.applySynced(list.content.value.with(entry))
        list.remove(entry.id)
        assertEquals(listOf(ReadingListRemoval(entry.id, 9_001)), store.saved.removals)
        list.undoRemove()
        assertEquals(entry.copy(changedAtMillis = 9_002), list.entries.value.first { it.id == entry.id })
    }

    @Test
    fun aPageRemovedElsewhere_canStillBeBroughtBackHere() {
        addThree()
        val gone = id("b")
        list.remove(gone)
        // Another device had removed it a little later
        val removals = listOf(ReadingListRemoval(gone, 500))
        list.applySynced(list.content.value.copy(removals = removals, syncRound = "r"))
        list.undoRemove()
        assertTrue(list.entries.value.first { it.id == gone }.changedAtMillis > 500)
        assertTrue(store.saved.removals.isEmpty())
    }
}
