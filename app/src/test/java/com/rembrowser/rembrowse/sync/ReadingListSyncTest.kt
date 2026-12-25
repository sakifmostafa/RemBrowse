package com.rembrowser.rembrowse.sync

import com.rembrowser.rembrowse.fakes.FakeReadingListStore
import com.rembrowser.rembrowse.fakes.SyncedDevices
import com.rembrowser.rembrowse.model.ReadingListContent
import com.rembrowser.rembrowse.model.ReadingListEntry
import com.rembrowser.rembrowse.model.ReadingListRemoval
import com.rembrowser.rembrowse.viewmodel.ReadingListViewModel
import kotlin.coroutines.CoroutineContext
import kotlin.random.Random
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Runnable
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The reading list on several devices: what each of them changes, and that they always agree in the end. */
@RunWith(RobolectricTestRunner::class)
class ReadingListSyncTest {
    private companion object {
        const val KIND = SyncDocs.READING_LIST
        const val YEAR = 365L * 24 * 60 * 60 * 1000
        val ROUND = SyncRound("r")
    }

    private fun address(name: String) = "https://$name.example/"

    /** A device with its reading list as the app has it, loaded anew at each start. */
    private class Reader(devices: SyncedDevices, name: String, worker: CoroutineDispatcher? = null) {
        val saved = FakeReadingListStore()
        lateinit var list: ReadingListViewModel
        val device = devices.Device(name) {
            val opened = ReadingListViewModel(saved, clock = ::now)
            list = opened
            listOf(ReadingListSync(opened, ::now, worker ?: this.worker))
        }

        fun add(name: String) = list.add("https://$name.example/", name)
        fun remove(name: String) = list.remove(list.entries.value.first { it.title == name }.id)
        val titles get() = list.entries.value.map { it.title }.toSet()
    }

    private fun TestScope.devices(vararg names: String): Pair<SyncedDevices, List<Reader>> {
        val devices = SyncedDevices(this)
        return devices to names.map { Reader(devices, it) }
    }

    @Test
    fun itIsSyncedOnlyBetweenDevicesThatHaveItTurnedOn() = runTest {
        val (room, readers) = devices("Laptop", "Phone")
        val (a, b) = readers
        a.add("one")
        b.add("two")
        room.join(a.device, b.device)
        room.settle(60_000)
        assertTrue("Nothing new is sent by itself", room.docs(KIND).isEmpty())
        assertEquals(setOf("one"), a.titles)

        a.device.turn(KIND)
        assertEquals(1, room.docs(KIND).size)
        assertEquals(setOf("two"), b.titles)
        b.device.turn(KIND)
        assertEquals(setOf("one", "two"), a.titles)
        assertEquals(setOf("one", "two"), b.titles)

        a.remove("two")
        b.list.setRead(b.list.entries.value.first { it.title == "one" }.id, true)
        b.add("three")
        room.settle()
        assertEquals(setOf("one", "three"), a.titles)
        assertEquals(setOf("one", "three"), b.titles)
        assertTrue(a.list.entries.value.first { it.title == "one" }.read)
        assertEquals("What is shown is saved", a.list.content.value, a.saved.saved)

        val puts = room.server.puts
        room.settle(300_000)
        assertEquals("Nothing goes back and forth", puts, room.server.puts)
        room.server.docs.values.forEach { (_, bytes) -> assertFalse("example" in bytes.toString(Charsets.ISO_8859_1)) }
    }

    @Test
    fun itIsStillOnAfterARestart_andWhatWasRemovedStaysSo() = runTest {
        val (room, readers) = devices("Laptop", "Phone")
        val (a, b) = readers
        a.add("one")
        a.add("two")
        room.join(a.device, b.device)
        readers.forEach { it.device.turn(KIND) }
        room.server.isDown = true
        b.remove("one")
        b.device.restart()
        room.settle()
        assertTrue(KIND in b.device.state.kinds)
        room.server.isDown = false
        room.settle(600_000)
        assertEquals(setOf("two"), a.titles)
        assertEquals(setOf("two"), b.titles)
    }

    @Test
    fun turnedOff_theDocumentGoesAndTheListStays_andOnAgainNothingIsRemovedAnywhere() = runTest {
        val (room, readers) = devices("Laptop", "Phone")
        val (a, b) = readers
        listOf("one", "two", "three").forEach(a::add)
        room.join(a.device, b.device)
        readers.forEach { it.device.turn(KIND) }
        b.device.turn(KIND, false)
        assertEquals(listOf("${a.device.id}-$KIND"), room.docs(KIND))
        assertEquals(setOf("one", "two", "three"), b.titles)

        // Changed apart from each other
        b.remove("one")
        a.remove("two")
        a.add("four")
        room.settle()
        assertEquals(setOf("two", "three"), b.titles)
        b.device.turn(KIND)
        assertEquals(setOf("one", "two", "three", "four"), b.titles)
        assertEquals(setOf("one", "two", "three", "four"), a.titles)

        // And from then on it counts again
        b.remove("one")
        room.settle()
        assertEquals(setOf("two", "three", "four"), a.titles)
    }

    @Test
    fun whatIsRemovedOnceItIsOnCounts_alsoBeforeTheServerCanBeReached() = runTest {
        val (room, readers) = devices("Laptop", "Phone")
        val (a, b) = readers
        listOf("one", "two", "three").forEach(a::add)
        room.join(a.device, b.device)
        readers.forEach { it.device.turn(KIND) }
        b.device.turn(KIND, false)
        b.remove("one")
        room.server.isDown = true
        b.device.turn(KIND)
        b.remove("two")
        room.server.isDown = false
        room.settle(600_000)
        readers.forEach { assertEquals(setOf("one", "three"), it.titles) }
    }

    @Test
    fun aRemovalTheOthersHaveNotHeardOfIsNotUndoneByTurningItOffAndOn() = runTest {
        val (room, readers) = devices("Laptop", "Phone")
        val (a, b) = readers
        listOf("one", "two", "three").forEach(a::add)
        room.join(a.device, b.device)
        readers.forEach { it.device.turn(KIND) }
        b.device.sync.setWindowShown(false)
        a.remove("one")
        room.settle()
        a.device.turn(KIND, false)
        a.device.restart()
        room.settle()
        a.device.turn(KIND)
        b.device.sync.setWindowShown(true)
        room.settle()
        readers.forEach { assertEquals(setOf("two", "three"), it.titles) }

        // What is removed while it is off is that device's own business, and says nothing about the others
        b.device.sync.setWindowShown(false)
        a.remove("two")
        room.settle()
        a.device.turn(KIND, false)
        a.remove("three")
        a.device.turn(KIND)
        b.device.sync.setWindowShown(true)
        room.settle()
        readers.forEach { assertEquals(setOf("three"), it.titles) }
    }

    @Test
    fun whatADeviceHasWhenItIsTurnedOnThereIsKept_alsoFromARemovalHeardOfLater() = runTest {
        val (room, readers) = devices("Laptop", "Tablet", "Phone")
        val (a, b, c) = readers
        listOf("one", "two").forEach(a::add)
        room.join(a.device, b.device, c.device)
        readers.forEach { it.device.turn(KIND) }
        b.device.turn(KIND, false)
        c.device.sync.setWindowShown(false)
        a.remove("one")
        room.settle()
        a.device.turn(KIND, false)
        b.device.turn(KIND)
        c.device.sync.setWindowShown(true)
        room.settle()
        // Only the phone can say by now that the tablet still had it, and has marked it as read
        c.list.setRead(c.list.entries.value.first { it.title == "one" }.id, true)
        b.device.sync.setWindowShown(false)
        room.settle()
        c.device.sync.removeDevice(b.device.id)
        room.settle()
        a.device.turn(KIND)
        listOf(a, c).forEach { reader ->
            assertEquals(setOf("one", "two"), reader.titles)
            assertEquals(listOf("one"), reader.list.entries.value.filter { it.read }.map { it.title })
        }
        // One made after that counts
        a.remove("one")
        b.device.sync.setWindowShown(true)
        room.settle()
        readers.forEach { assertEquals(setOf("two"), it.titles) }
    }

    @Test
    fun itsOwnDocumentFromBeforeItWasTurnedOffBringsNothingBack() = runTest {
        val (room, readers) = devices("Laptop")
        val a = readers.single()
        a.add("one")
        a.add("two")
        room.join(a.device)
        a.device.turn(KIND)
        // Its own document stays on the server: it couldn't be deleted
        room.server.isDown = true
        a.device.turn(KIND, false)
        a.remove("one")
        a.device.turn(KIND)
        room.server.isDown = false
        room.settle(600_000)
        assertEquals(setOf("two"), a.titles)
    }

    @Test
    fun aPageSavedOnTwoDevicesIsThereOnce_theSameOneOnBoth() = runTest {
        val (room, readers) = devices("Laptop", "Phone", "Tablet")
        val (a, b, c) = readers
        a.add("same")
        room.settle(1_000)
        b.add("same")
        b.add("other")
        room.settle(1_000)
        c.add("same")
        room.join(a.device, b.device, c.device)
        val last = c.list.entries.value.single().id
        readers.forEach { it.device.turn(KIND) }
        room.settle()
        readers.forEach { reader ->
            assertEquals(setOf("same", "other"), reader.titles)
            assertEquals(last, reader.list.entries.value.single { it.title == "same" }.id)
        }
        // The others' ids don't bring it back
        a.remove("same")
        room.settle()
        readers.forEach { assertEquals(setOf("other"), it.titles) }
    }

    @Test
    fun ofAPageSavedOnTwoDevices_theOtherEntryIsThereIfTheNewestTurnsOutToBeGone() = runTest {
        val (room, readers) = devices("Laptop", "Phone")
        val (a, b) = readers
        a.add("same")
        room.settle(1_000)
        b.add("same")
        room.join(a.device, b.device)
        b.device.turn(KIND)
        // The phone can't say that it was removed there before the laptop joins with its own
        room.server.isDown = true
        b.remove("same")
        b.device.sync.setWindowShown(false)
        room.settle()
        room.server.isDown = false
        a.device.turn(KIND)
        assertEquals(1, a.list.entries.value.size)
        b.device.sync.setWindowShown(true)
        room.settle(60_000)
        readers.forEach { assertEquals(setOf("same"), it.titles) }
    }

    @Test
    fun aListThatIsLostComesBackFromTheOtherDevicesAndFromWhatThisOneSentLast() = runTest {
        val (room, readers) = devices("Laptop")
        val a = readers.single()
        a.add("one")
        room.join(a.device)
        a.device.turn(KIND)
        a.saved.saved = ReadingListContent()
        a.device.restart(isShown = false)
        a.add("two")
        a.device.sync.setWindowShown(true)
        room.settle()
        assertEquals(setOf("one", "two"), a.titles)

        // Turned off before it was back, what this one sent stays on the server
        a.device.sync.setWindowShown(false)
        a.saved.saved = ReadingListContent()
        a.device.restart(isShown = false)
        room.settle()
        a.device.turn(KIND, false)
        a.device.sync.setWindowShown(true)
        room.settle()
        assertTrue(a.titles.isEmpty())
        assertNotNull(a.device.sealed(KIND))
        a.device.turn(KIND)
        assertEquals(setOf("one", "two"), a.titles)
        a.device.turn(KIND, false)
        assertNull(a.device.sealed(KIND))
    }

    @Test
    fun anOlderDeviceInTheRoomIsNotDisturbed_andOneItRemovedNoLongerCounts() = runTest {
        val (room, readers) = devices("Laptop", "Phone", "Tablet")
        val (a, b, c) = readers
        // 0.17.0 has none of the kinds
        val old = room.Device("Old")
        a.add("one")
        b.add("two")
        room.join(a.device, old, b.device)
        a.device.turn(KIND)
        b.device.turn(KIND)
        old.browser.bookmark("mark")
        room.settle()
        assertEquals(setOf("mark"), a.device.browser.bookmarks)
        assertNull(old.state.error)
        assertEquals(2, old.state.devices.size)

        // The phone is lost, and removed on the old one: it deletes only the documents it knows
        b.device.sync.setWindowShown(false)
        room.settle()
        b.add("three")
        val lost = b.device.id
        a.remove("two")
        room.settle()
        room.server.docs.keys.removeAll { it.endsWith("/$lost-device") || it.endsWith("/$lost-bookmarks") }
        assertEquals(setOf("${a.device.id}-$KIND", "$lost-$KIND"), room.docs(KIND).toSet())
        room.join(c.device)
        c.device.turn(KIND)
        assertEquals("Only what the laptop says", setOf("one"), c.titles)
        assertEquals(setOf("one"), a.titles)

        // Should it turn up after all, what it says counts
        b.device.sync.setWindowShown(true)
        room.settle()
        assertEquals(setOf("one", "three"), c.titles)
    }

    @Test
    fun aDeviceRemovedOrTurnedOffTakesAllItsDocumentsWithIt() = runTest {
        val (room, readers) = devices("Laptop", "Phone", "Tablet")
        val (a, b, c) = readers
        room.join(a.device, b.device, c.device)
        readers.forEach { it.device.turn(KIND) }
        b.device.sync.setWindowShown(false)
        // And what a later version may have there
        val name = room.server.docs.keys.first().substringBefore('/')
        room.server.docs["$name/${b.device.id}-notes"] = ++room.server.seq to byteArrayOf(1)
        room.settle()
        a.device.sync.removeDevice(b.device.id)
        room.settle()
        assertTrue(room.server.docs.keys.none { b.device.id in it })

        val gone = c.device.id
        c.add("kept")
        c.device.sync.turnOff()
        room.settle()
        assertTrue(room.server.docs.keys.none { gone in it })
        assertEquals(setOf("kept"), c.titles)
        assertTrue(c.device.state.kinds.isEmpty())
        // On again, with the same devices, it is off until it is turned on
        room.join(c.device)
        room.settle()
        assertTrue(c.device.state.kinds.isEmpty())
        assertEquals(1, room.docs(KIND).size)
    }

    @Test
    fun aServerSetUpAnewIsFilledAgain() = runTest {
        val (room, readers) = devices("Laptop", "Phone")
        val (a, b) = readers
        a.add("one")
        room.join(a.device, b.device)
        readers.forEach { it.device.turn(KIND) }
        room.server.docs.clear()
        b.remove("one")
        b.add("two")
        room.settle(120_000)
        assertEquals(2, room.docs(KIND).size)
        assertEquals(setOf("two"), a.titles)
    }

    @Test
    fun aListTooLargeForTheServerSaysSo_andKeepsNothingElseFromBeingSynced() = runTest {
        val (room, readers) = devices("Laptop", "Phone")
        val (a, b) = readers
        room.join(a.device, b.device)
        readers.forEach { it.device.turn(KIND) }
        val random = Random(1)
        val long = List(400) { "https://a.example/" + List(15_000) { ('a'..'z').random(random) }.joinToString("") }
        long.forEach { a.list.add(it, "long") }
        val puts = room.server.puts
        room.settle(120_000)
        assertEquals(setOf(KIND), a.device.state.problems.keys)
        assertNull(a.device.state.error)
        assertEquals("It isn't tried again and again", puts, room.server.puts)
        a.device.browser.bookmark("mark")
        b.add("two")
        room.settle()
        assertEquals(setOf("mark"), b.device.browser.bookmarks)
        assertTrue("two" in a.titles)

        a.list.entries.value.filter { it.title == "long" }.drop(3).forEach { a.list.remove(it.id) }
        room.settle()
        assertTrue(a.device.state.problems.isEmpty())
        assertEquals(4, b.list.entries.value.size)
    }

    @Test
    fun aServerThatIsFullIsTriedAgainLater() = runTest {
        val (room, readers) = devices("Laptop")
        val a = readers.single()
        room.join(a.device)
        room.server.refuses = { if (it.endsWith("-$KIND")) SyncException("The sync server is full.") else null }
        a.add("one")
        a.device.turn(KIND)
        assertEquals(mapOf(KIND to "The sync server is full."), a.device.state.problems)
        room.server.refuses = { null }
        room.settle(6 * 60_000)
        assertTrue(a.device.state.problems.isEmpty())
        assertNotNull(a.device.sealed(KIND))
    }

    /** Does nothing until it is told to. */
    private class Held : CoroutineDispatcher() {
        private val waiting = ArrayDeque<Runnable>()
        var isHeld = false
            set(value) {
                field = value
                while (!value && waiting.isNotEmpty()) waiting.removeFirst().run()
            }
        val isWaiting get() = waiting.isNotEmpty()
        override fun dispatch(context: CoroutineContext, block: Runnable) { if (isHeld) waiting += block else block.run() }
    }

    @Test
    fun aWindowThatHandedOverChangesTheListNoMore() = runTest {
        val room = SyncedDevices(this)
        val held = Held()
        val a = Reader(room, "Laptop")
        val b = Reader(room, "Phone", held)
        room.join(a.device, b.device)
        listOf(a, b).forEach { it.device.turn(KIND) }
        held.isHeld = true
        a.add("one")
        room.settle()
        assertTrue("It has heard of it", held.isWaiting)

        val old = b.list
        b.device.sync.handOver()
        val saved = b.saved.saved
        held.isHeld = false
        room.settle()
        assertEquals(saved, b.saved.saved)
        assertTrue(old.entries.value.isEmpty())
        // The newer one hears of it itself
        b.device.restart()
        room.settle()
        assertEquals(setOf("one"), b.titles)
    }

    @Test
    fun whatIsChangedWhileItIsBroughtTogetherCounts() = runTest {
        val room = SyncedDevices(this)
        val held = Held()
        val a = Reader(room, "Laptop")
        val b = Reader(room, "Phone", held)
        a.add("one")
        a.add("two")
        room.join(a.device, b.device)
        listOf(a, b).forEach { it.device.turn(KIND) }
        held.isHeld = true
        a.add("three")
        room.settle()
        assertTrue(held.isWaiting)
        b.remove("one")
        b.add("four")
        held.isHeld = false
        room.settle()
        listOf(a, b).forEach { assertEquals(setOf("two", "three", "four"), it.titles) }
    }

    @Test
    fun whatOtherDevicesCannotOpenStaysHere() = runTest {
        val (room, readers) = devices("Laptop", "Phone")
        val (a, b) = readers
        a.list.add("file:///sdcard/a.pdf", "file")
        a.list.add("https://user:pass@example.com/", "with a password")
        a.list.add(address("x"), "x".repeat(1000))
        room.join(a.device, b.device)
        readers.forEach { it.device.turn(KIND) }
        room.settle()
        assertEquals(listOf("x".repeat(300)), b.list.entries.value.map { it.title })
        assertEquals(setOf("file", "with a password", "x".repeat(300)), a.titles)
    }

    /** Documents from elsewhere, told apart from what this device has. */
    private fun document(content: ReadingListContent) = runBlocking {
        val list = ReadingListViewModel(FakeReadingListStore(content.copy(syncRound = "r")), clock = { 0 })
        val bytes = ReadingListSync(list, { 0 }, Dispatchers.Unconfined).document(ROUND)!!
        KindDocument(isOwn = false) { bytes.copyOf() }
    }

    private fun entry(id: String, at: Long, name: String = id) = ReadingListEntry(id, address(name), name, at)

    private fun together(here: ReadingListContent, vararg others: ReadingListContent, now: Long = 0): ReadingListContent {
        val list = ReadingListViewModel(FakeReadingListStore(here), clock = { now })
        runBlocking {
            ReadingListSync(list, { now }, Dispatchers.Unconfined).bringTogether(others.map(::document), ROUND)
        }
        return list.content.value
    }

    @Test
    fun aRemovalIsKeptForAYear_andLongerWhileADeviceStillHasThePage() {
        val here = ReadingListContent(listOf(entry("a", 1)), listOf(ReadingListRemoval("b", 100)), "r")
        val old = ReadingListContent(listOf(entry("b", 50)))
        assertEquals(here, together(here, now = YEAR + 100))
        assertEquals(emptyList<ReadingListRemoval>(), together(here, now = YEAR + 101).removals)
        // Not used for more than a year, and it still has the page
        assertEquals(here, together(here, old, now = 2 * YEAR))
        assertEquals(listOf(ReadingListRemoval("b", 100)), together(old.copy(syncRound = "r"), here).removals)
    }

    @Test
    fun theNewestChangeCounts_andTheRemovalIfTheyAreOfOneTime() {
        val page = entry("a", 10)
        val read = page.copy(read = true, changedAtMillis = 20)
        fun gone(at: Long) = ReadingListContent(removals = listOf(ReadingListRemoval("a", at)), syncRound = "r")
        fun has(entry: ReadingListEntry) = ReadingListContent(listOf(entry), syncRound = "r")
        assertEquals(listOf(read), together(has(page), has(read)).entries)
        assertEquals(listOf(read), together(has(read), has(page)).entries)
        assertEquals(listOf(read), together(gone(15), has(read)).entries)
        assertTrue(together(gone(15), has(read)).removals.isEmpty())
        assertTrue(together(has(page), gone(15)).entries.isEmpty())
        assertTrue(together(has(page), gone(10)).entries.isEmpty())
        // What a document doesn't mention was not removed
        assertEquals(listOf(page), together(has(page), ReadingListContent()).entries)
    }

    @Test
    fun aDeviceThatJoinsHasAllItHad_alsoWhatWasRemovedElsewhereBefore() {
        val mine = ReadingListContent(listOf(entry("a", 10), entry("b", 10)), syncRound = "earlier")
        val others = ReadingListContent(listOf(entry("c", 1)), listOf(ReadingListRemoval("a", 50)))
        val joined = together(mine, others)
        assertEquals(setOf("a", "b", "c"), joined.entries.map { it.id }.toSet())
        assertEquals("None of it is any newer", listOf(1L, 10L, 10L), joined.entries.map { it.changedAtMillis }.sorted())
        // On the others too
        assertEquals(setOf("a", "b", "c"), together(others.copy(syncRound = "r"), joined).entries.map { it.id }.toSet())
        // But what it removed itself, when it was on before, is removed: for a year
        val removed = mine.copy(removals = listOf(ReadingListRemoval("c", 5)))
        assertEquals(setOf("a", "b"), together(removed, others, now = YEAR + 5).entries.map { it.id }.toSet())
        assertEquals(setOf("a", "b", "c"), together(removed, others, now = YEAR + 6).entries.map { it.id }.toSet())
        // And from then on what the others remove is
        assertEquals(setOf("b", "c"), together(joined, others.copy(removals = listOf(ReadingListRemoval("a", 60)))).entries.map { it.id }.toSet())
    }

    @Test
    fun aDocumentThatCannotBeReadOrIsOfALaterVersionIsLeftAlone() {
        val here = ReadingListContent(listOf(entry("a", 10)), syncRound = "r")
        fun with(document: ByteArray?): ReadingListContent {
            val list = ReadingListViewModel(FakeReadingListStore(here), clock = { 0 })
            runBlocking {
                ReadingListSync(list, { 0 }, Dispatchers.Unconfined)
                    .bringTogether(listOf(KindDocument(isOwn = false) { document }), ROUND)
            }
            return list.content.value
        }
        assertEquals(here, with(null))
        assertEquals(here, with(byteArrayOf(1, 2, 3)))
        assertEquals(here, with(SyncCrypto.zip("[]")))
        assertEquals(here, with(SyncCrypto.zip("""{"v":2,"removals":[{"id":"a","at":99}]}""")))
        assertEquals(here, with(SyncCrypto.zip("""{"v":1,"entries":[7,{"id":"x"},{"id":"y","url":"javascript:alert(1)"}],"removals":[{}]}""")))
        assertTrue(with(SyncCrypto.zip("""{"v":1,"removals":[{"id":"a","at":99}],"later":1}""")).entries.isEmpty())
    }

    /** What was done to an entry on any device, by the clock on the wall. */
    private class Told(val url: String) {
        var changedAt = 0L

        /** When it was last removed on a device that had the list synced. */
        var removedAt = 0L

        /** When a device that had it last joined, with which it is back. */
        var backAt = 0L

        /** When each device that has it since last changed it, or joined with it. */
        val sureOf = mutableMapOf<Int, Long>()
        override fun toString() = "$url changed at $changedAt, removed at $removedAt, back at $backAt, sure of it $sureOf"
    }

    /**
     * Three devices that change their lists, hear from each other in any order and also of older
     * documents, are away for a while, and turn it off for a while; half of the times with clocks that
     * are minutes apart. What they end up with depends only on what was done to each entry and when.
     */
    @Test
    fun devicesAlwaysAgreeInTheEnd() = runBlocking {
        repeat(400) { seed ->
            val random = Random(seed)
            var time = SyncedDevices.START
            // How far one clock may be ahead of another
            val apart = if (seed % 2 == 0) 0 else 20 * 60_000L
            val ahead = List(3) { if (apart == 0L) 0 else random.nextLong(-apart / 2, apart / 2) }
            val rounds = Array(3) { SyncRound("round-$it") }
            val isOn = BooleanArray(3) { true }
            val isJoining = BooleanArray(3) { true }
            var ids = 0
            val lists = List(3) { d -> ReadingListViewModel(FakeReadingListStore(), idGenerator = { "id${++ids}" }, clock = { time + ahead[d] }) }
            val kinds = List(3) { d -> ReadingListSync(lists[d], { time + ahead[d] }, Dispatchers.Unconfined) }
            // Every document there ever was, and those the server has
            val sent = List(3) { mutableListOf<ByteArray>() }
            val onServer = arrayOfNulls<ByteArray>(3)
            val told = mutableMapOf<String, Told>()
            // Whether the user sees them or not
            fun idsOn(d: Int) = lists[d].content.value.entries.map { it.id }.toSet()

            suspend fun send(d: Int) { if (isOn[d]) kinds[d].document(rounds[d])?.let { sent[d] += it; onServer[d] = it } }
            suspend fun hear(d: Int, from: Iterable<Int>, last: Boolean) {
                val had = idsOn(d)
                kinds[d].bringTogether(
                    from.filter { it != d }.mapNotNull { other ->
                        (if (last) onServer[other] else sent[other].randomOrNull(random))?.let { KindDocument(false) { it.copyOf() } }
                    }, rounds[d]
                )
                if (!isJoining[d]) return
                isJoining[d] = false
                for (id in had) told.getValue(id).run { backAt = time; sureOf[d] = time }
                assertTrue("One that joins loses none, seed $seed", idsOn(d).containsAll(had))
            }

            fun turn(d: Int, on: Boolean) {
                isOn[d] = on
                kinds[d].syncedWith(if (on) Marker { it } else null)
                onServer[d] = null
                if (on) rounds[d] = SyncRound("round-$d-$time")
                isJoining[d] = on
            }

            fun changed(d: Int, id: String, url: String) = told.getOrPut(id) { Told(url) }.run { changedAt = time; sureOf[d] = time }

            repeat(60) {
                time += random.nextLong(1, 120_000)
                val d = random.nextInt(3)
                val list = lists[d]
                val entry = list.entries.value.randomOrNull(random)
                when (random.nextInt(12)) {
                    0, 1, 2 -> {
                        val url = address("p${random.nextInt(10)}")
                        val before = list.entries.value
                        list.add(url, "t${random.nextInt(3)}")
                        if (list.entries.value != before) changed(d, list.entries.value.single { it.url == url }.id, url)
                    }
                    3 -> if (entry != null) {
                        list.setRead(entry.id, !entry.read)
                        changed(d, entry.id, entry.url)
                    }
                    4, 5 -> if (entry != null) {
                        val had = idsOn(d)
                        list.remove(entry.id)
                        for (id in had - idsOn(d)) told.getValue(id).run {
                            sureOf -= d
                            if (isOn[d]) removedAt = time
                        }
                        if (random.nextInt(4) == 0) {
                            time++
                            list.undoRemove()
                            changed(d, entry.id, entry.url)
                        }
                    }
                    6, 7 -> send(d)
                    8, 9, 10 -> if (isOn[d]) hear(d, (0..2).shuffled(random).take(1 + random.nextInt(2)), last = random.nextBoolean())
                    else -> if (random.nextBoolean()) turn(d, !isOn[d])
                }
            }
            val left = (0..2).flatMapTo(HashSet(), ::idsOn)
            time++
            for (d in 0..2) if (!isOn[d]) turn(d, true)
            repeat(4) { for (d in listOf(0, 1, 2).shuffled(random)) { hear(d, 0..2, last = true); send(d) } }

            fun state(d: Int) = lists[d].content.value.let { it.entries.toSet() to it.removals.toSet() }
            assertEquals("seed $seed", state(0), state(1))
            assertEquals("seed $seed", state(1), state(2))
            for ((id, it) in told) {
                val isRemoved = it.removedAt > maxOf(it.changedAt, it.backAt) + apart
                if (isRemoved) assertFalse("It was removed, seed $seed: $it", id in idsOn(0))
                // Where it was removed while that was off, it was for that device alone
                val isThere = it.removedAt == 0L && id in left || it.sureOf.values.any { at -> at > it.removedAt + apart }
                if (isThere) assertTrue("Lost, seed $seed: $it", id in idsOn(0))
            }
            val pages = lists[0].entries.value.map { it.url }
            assertEquals("Each page once, seed $seed", pages.toSet().size, pages.size)
            assertEquals("seed $seed", idsOn(0).map { told.getValue(it).url }.toSet(), pages.toSet())
            val before = lists.map { it.content.value }
            for (d in 0..2) hear(d, 0..2, last = true)
            lists.forEachIndexed { d, list -> assertTrue("It is over, seed $seed", list.content.value === before[d]) }
        }
    }

    @Test
    fun theDocumentsNameIsOneTheServerTakes() {
        assertTrue(Regex("[a-f0-9]{16}-[a-z]{1,12}").matches(SyncDocs.name(SyncCrypto.newId(), KIND)))
        assertEquals(1, JSONObject(SyncCrypto.unzip(runBlocking { document(ReadingListContent()).open()!! })!!).getInt("v"))
    }
}
