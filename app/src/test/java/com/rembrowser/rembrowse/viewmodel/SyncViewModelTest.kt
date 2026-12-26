package com.rembrowser.rembrowse.viewmodel

import com.rembrowser.rembrowse.data.InMemorySecretStore
import com.rembrowser.rembrowse.fakes.FakeSyncServer
import com.rembrowser.rembrowse.fakes.SyncedDevices
import com.rembrowser.rembrowse.model.BookmarkItem
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.BrowserUiState
import com.rembrowser.rembrowse.sync.BookmarkShelfContent
import com.rembrowser.rembrowse.sync.HttpSyncServer
import com.rembrowser.rembrowse.sync.InMemorySyncStore
import com.rembrowser.rembrowse.sync.KindDocument
import com.rembrowser.rembrowse.sync.SyncException
import com.rembrowser.rembrowse.sync.SyncKeys
import com.rembrowser.rembrowse.sync.SyncMemory
import com.rembrowser.rembrowse.sync.SyncRoom
import com.rembrowser.rembrowse.sync.SyncRound
import com.rembrowser.rembrowse.sync.SyncServer
import com.rembrowser.rembrowse.sync.SyncStore
import com.rembrowser.rembrowse.sync.SyncedKind
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent
import kotlinx.coroutines.test.runTest
import okhttp3.OkHttpClient
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner
import org.robolectric.shadows.ShadowLog

private class FakeBrowser : SyncedBrowser {
    override val uiState = MutableStateFlow(BrowserUiState())
    val opened = mutableListOf<String>()
    override fun applySyncedBookmarks(content: BookmarkShelfContent) =
        uiState.update { it.copy(bookmarks = content.bookmarks, bookmarkFolders = content.folders) }
    override fun openSentPage(url: String): String { opened += url; return "tab-$url" }

    /** What a start after the process ended would find. */
    var saved = emptySet<String>()
    override fun flushSaved() { saved = names }

    fun add(name: String) = uiState.update { it.copy(bookmarks = listOf(BookmarkItem("id-$name", name, url(name), 1)) + it.bookmarks) }
    fun remove(name: String) = uiState.update { it.copy(bookmarks = it.bookmarks.filter { b -> b.url != url(name) }) }
    fun open(vararg urls: String) = uiState.update { it.copy(tabs = urls.map { url -> BrowserTab(id = url, url = url, title = "T") }) }
    val names get() = uiState.value.bookmarks.map { it.title }.toSet()
    private fun url(name: String) = "https://$name.example/"
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(RobolectricTestRunner::class)
class SyncViewModelTest {
    private val server = FakeSyncServer()

    private inner class Device(
        private val scope: CoroutineScope,
        private val test: TestScope,
        private val name: String,
        serverAt: (String, String?) -> SyncServer = { _, key -> server.at(key) }
    ) {
        val browser = FakeBrowser()
        val store = InMemorySyncStore()
        val secrets = InMemorySecretStore()
        val notices get() = listOfNotNull(sync.notice.value?.message)
        private val make = {
            SyncViewModel(
                browser, store, secrets, serverAt, scope, isPhone = false, defaultDeviceName = name,
                clock = { 1_000_000 + test.testScheduler.currentTime },
                worker = StandardTestDispatcher(test.testScheduler)
            )
        }
        var sync = make()
        val state get() = sync.uiState.value

        fun restart() { sync.setWindowShown(false); sync = make(); sync.setWindowShown(true) }
    }

    private fun TestScope.device(name: String) = Device(backgroundScope, this, name).also { it.sync.setWindowShown(true) }

    private fun TestScope.settle(ms: Long = 15_000) { advanceTimeBy(ms); runCurrent() }

    private fun TestScope.pair(first: Device, second: Device) {
        first.sync.showPairingCode()
        settle(100)
        second.sync.join("sync.example.com", first.state.pairingCode!!, "")
        settle()
    }

    private fun TestScope.twoDevices(prepare: (Device, Device) -> Unit = { _, _ -> }): Pair<Device, Device> {
        val a = device("Laptop")
        val b = device("Phone")
        prepare(a, b)
        a.sync.setUp("sync.example.com", FakeSyncServer.KEY, "")
        settle()
        assertNull(a.state.error)
        pair(a, b)
        assertNull(b.state.error)
        return a to b
    }

    @Test
    fun aRequestGivenUpThatArrivesAfterTheNextOneCostsNoBookmark() = runTest {
        val (a, b) = twoDevices()
        for ((first, second) in listOf("one" to "two", "three" to "four", "five" to "six")) {
            b.sync.setWindowShown(false)
            server.holdsUp = { it.endsWith("-bookmarks") }
            a.browser.add(first)
            settle(5_000)
            server.holdsUp = { false }
            a.browser.add(second)
            // The first request is given up after a while, or now
            if (first == "three") a.sync.setWindowShown(false)
            if (first == "five") a.sync.setShareTabs(false)
            settle(60_000)
            server.letIn()
            a.sync.setWindowShown(true)
            settle(60_000)
            b.sync.setWindowShown(true)
            settle(60_000)
            assertEquals(a.browser.names, b.browser.names)
        }
        assertEquals(setOf("one", "two", "three", "four", "five", "six"), b.browser.names)
        val puts = server.puts
        settle(10 * 60_000)
        assertEquals("Once is enough", puts, server.puts)
    }

    @Test
    fun twoDevicesShareTheirBookmarksAndEveryLaterChange() = runTest {
        val (a, b) = twoDevices { a, b -> a.browser.add("one"); b.browser.add("two") }
        assertEquals(setOf("one", "two"), a.browser.names)
        assertEquals(setOf("one", "two"), b.browser.names)
        b.browser.remove("one")
        a.browser.add("three")
        settle()
        assertEquals(setOf("two", "three"), a.browser.names)
        assertEquals(setOf("two", "three"), b.browser.names)
        assertEquals(listOf("Phone"), a.state.devices.map { it.name })
        // And nothing goes back and forth afterwards
        val puts = server.puts
        settle(300_000)
        assertEquals(puts, server.puts)
    }

    @Test
    fun whatTheServerHoldsSaysNothing() = runTest {
        val (a, _) = twoDevices { a, _ -> a.browser.add("one"); a.browser.open("https://secret.example/page") }
        assertTrue(a.state.isOn)
        server.docs.values.forEach { (_, bytes) ->
            assertFalse("example" in bytes.toString(Charsets.ISO_8859_1))
        }
    }

    @Test
    fun aDeviceThatWasAwayCatchesUpAndItsOwnChangesCount() = runTest {
        val (a, b) = twoDevices { a, _ -> a.browser.add("one"); a.browser.add("two") }
        b.sync.setWindowShown(false)
        settle()
        a.browser.remove("one")
        b.browser.add("three")
        settle()
        assertEquals(setOf("two"), a.browser.names)
        b.restart()
        settle()
        assertEquals(setOf("two", "three"), b.browser.names)
        assertEquals(setOf("two", "three"), a.browser.names)
    }

    @Test
    fun bookmarksThatCouldNotBeReadAtTheStartAreNotDeletedElsewhere() = runTest {
        val (a, b) = twoDevices { a, _ -> a.browser.add("one"); a.browser.add("two") }
        b.sync.setWindowShown(false)
        settle()
        // RemBrowse starts again there, its saved state lost
        val emptied = FakeBrowser()
        val again = SyncViewModel(emptied, b.store, b.secrets, { _, key -> server.at(key) }, backgroundScope, false, "Phone",
            worker = StandardTestDispatcher(testScheduler), clock = { 5_000_000 })
        again.setWindowShown(true)
        settle()
        assertEquals(setOf("one", "two"), a.browser.names)
        assertEquals(setOf("one", "two"), emptied.names)
    }

    @Test
    fun aBookmarkAddedBeforeTheServerIsReachedDoesNotHideThatTheOthersWereLost() = runTest {
        val (a, b) = twoDevices { a, _ -> a.browser.add("one"); a.browser.add("two") }
        b.sync.handOver()
        server.isDown = true
        val emptied = FakeBrowser()
        SyncViewModel(emptied, b.store, b.secrets, { _, key -> server.at(key) }, backgroundScope, false, "Phone",
            worker = StandardTestDispatcher(testScheduler), clock = { 5_000_000 }).setWindowShown(true)
        settle()
        emptied.add("three")
        settle()
        server.isDown = false
        settle(600_000)
        assertEquals(setOf("one", "two", "three"), a.browser.names)
        assertEquals(setOf("one", "two", "three"), emptied.names)
    }

    @Test
    fun lostBookmarksAreBackBeforeTheServerIsReachedAndAfterAnotherStart() = runTest {
        val (a, b) = twoDevices { a, _ -> a.browser.add("one"); a.browser.add("two") }
        b.sync.handOver()
        server.isDown = true
        val emptied = FakeBrowser()
        fun start() = SyncViewModel(emptied, b.store, b.secrets, { _, key -> server.at(key) }, backgroundScope, false, "Phone",
            worker = StandardTestDispatcher(testScheduler), clock = { 5_000_000 + testScheduler.currentTime }).also { it.setWindowShown(true) }
        val first = start()
        settle()
        assertEquals(setOf("one", "two"), emptied.names)
        emptied.add("three")
        settle()
        first.handOver()
        start()
        server.isDown = false
        settle(600_000)
        assertEquals(setOf("one", "two", "three"), a.browser.names)
        assertEquals(setOf("one", "two", "three"), emptied.names)
    }

    @Test
    fun aTitleThatTicksIsNotSentEverySecond() = runTest {
        val (a, b) = twoDevices()
        val before = server.puts
        repeat(120) { second ->
            a.browser.uiState.update { it.copy(tabs = listOf(BrowserTab(id = "t", url = "https://a.example/", title = "$second"))) }
            settle(1000)
        }
        assertTrue("${server.puts - before}", server.puts - before in 5..12)
        settle(30_000)
        assertEquals("119", b.state.devices.single().tabs.single().title)
    }

    @Test
    fun theLastBookmarkDeletedBeforeTheServerIsReachedStaysDeleted() = runTest {
        val (a, b) = twoDevices { a, _ -> a.browser.add("one") }
        server.isDown = true
        b.restart()
        settle()
        b.browser.remove("one")
        settle()
        server.isDown = false
        settle(600_000)
        assertEquals(emptySet<String>(), a.browser.names)
        assertEquals(emptySet<String>(), b.browser.names)
    }

    @Test
    fun theRecordsNeverSaveABookmarkTheBrowserHasNotSaved() = runTest {
        val browser = FakeBrowser()
        val kept = InMemorySyncStore()
        var saves = 0
        val store = object : SyncStore by kept {
            override fun saveMemory(memory: SyncMemory) {
                saves++
                val live = memory.records?.bookmarks.orEmpty().values.filter { !it.deleted }.map { it.title }
                assertTrue("$live, saved ${browser.saved}", browser.saved.containsAll(live))
                kept.saveMemory(memory)
            }
        }
        val a = device("Laptop")
        a.browser.add("one")
        a.sync.setUp("sync.example.com", FakeSyncServer.KEY, "")
        settle()
        val b = SyncViewModel(browser, store, InMemorySecretStore(), { _, key -> server.at(key) }, backgroundScope, true, "Phone",
            worker = StandardTestDispatcher(testScheduler))
        b.setWindowShown(true)
        a.sync.showPairingCode()
        settle(100)
        b.join("sync.example.com", a.state.pairingCode!!, "")
        settle()
        a.browser.add("two")
        settle()
        assertEquals(setOf("one", "two"), browser.names)
        assertTrue(saves >= 2)
    }

    @Test
    fun aWindowThatHandedOverSyncsAndSavesNoMore() = runTest {
        val (a, b) = twoDevices { a, _ -> a.browser.add("one") }
        b.sync.handOver()
        val memory = b.store.loadMemory()
        val puts = server.puts
        b.browser.remove("one")
        b.sync.setWindowShown(false)
        settle()
        assertEquals(puts, server.puts)
        assertEquals(memory, b.store.loadMemory())
        assertEquals(setOf("one"), a.browser.names)
    }

    @Test
    fun tabsSharedForAMomentAreTakenBack() = runTest {
        val (a, b) = twoDevices { a, _ -> a.browser.open("https://a.example/") }
        a.sync.setShareTabs(false)
        settle()
        // The answer to sending them is still on its way when it is turned off again
        server.putDelay = 2000
        a.sync.setShareTabs(true)
        settle(1000)
        a.sync.setShareTabs(false)
        settle(1000)
        server.putDelay = 0
        settle(30_000)
        assertTrue(b.state.devices.single().tabs.isEmpty())
    }

    @Test
    fun aPageThatArrivedIsNoLongerKeptByItsSender() = runTest {
        val (a, _) = twoDevices()
        a.sync.sendPage(a.state.devices.single().id, "https://sent.example/", "Sent")
        settle(60_000)
        assertTrue(a.store.loadMemory().sent.isEmpty())
    }

    @Test
    fun openPagesAreShownOnTheOtherDeviceUnlessTurnedOff() = runTest {
        val (a, b) = twoDevices { a, _ -> a.browser.open("https://a.example/", "rem://settings/about", "file:///x", "https://u:p@b.example/") }
        assertEquals(listOf("https://a.example/"), b.state.devices.single().tabs.map { it.url })
        a.sync.setShareTabs(false)
        settle(30_000)
        assertTrue(b.state.devices.single().tabs.isEmpty())
        assertTrue(a.state.isOn && !a.state.shareTabs)
    }

    @Test
    fun aPageSentOpensOnceOnThatDeviceOnly() = runTest {
        val (a, b) = twoDevices()
        val c = device("Tablet")
        pair(a, c)
        b.sync.setWindowShown(false)
        a.sync.sendPage(a.state.devices.first { it.name == "Phone" }.id, "https://sent.example/", "Sent")
        settle()
        assertEquals(listOf("Sent to Phone"), a.notices)
        b.restart()
        settle()
        assertEquals(listOf("https://sent.example/"), b.browser.opened)
        assertEquals(listOf("From Laptop: Sent"), b.notices)
        assertEquals("tab-https://sent.example/", b.sync.notice.value?.tabId)
        b.restart()
        settle()
        assertEquals(1, b.browser.opened.size)
        assertTrue(c.browser.opened.isEmpty())
    }

    @Test
    fun bookmarksChangedWhileTheyWereNotSyncedAreNotDeletedAnywhere() = runTest {
        val (a, b) = twoDevices { a, _ -> a.browser.add("one"); a.browser.add("two") }
        b.sync.setSyncBookmarks(false)
        settle()
        b.browser.remove("one")
        a.browser.add("three")
        settle()
        assertEquals(setOf("two"), b.browser.names)
        assertEquals(setOf("one", "two", "three"), a.browser.names)
        b.sync.setSyncBookmarks(true)
        settle()
        assertEquals(setOf("one", "two", "three"), a.browser.names)
        assertEquals(setOf("one", "two", "three"), b.browser.names)
    }

    @Test
    fun aServerThatIsAwayIsTriedAgainAndOneSetUpAnewIsFilledAgain() = runTest {
        val (a, b) = twoDevices { a, _ -> a.browser.add("one") }
        server.isDown = true
        a.browser.add("two")
        settle(60_000)
        assertNotNull(a.state.error)
        server.docs.clear()
        server.isDown = false
        settle(600_000)
        assertNull(a.state.error)
        assertEquals(setOf("one", "two"), b.browser.names)
        assertEquals(4, server.docs.size)
    }

    @Test
    fun aWrongKeyAnAddressOrACodeKeepsSyncOff() = runTest {
        val a = device("Laptop")
        a.sync.setUp("sync.example.com", "wrong", "")
        settle()
        assertEquals("The sync server didn't accept the key.", a.state.error)
        a.sync.setUp("http://sync.example.com", FakeSyncServer.KEY, "")
        settle()
        assertTrue("https" in a.state.error!!)
        a.sync.join("sync.example.com", "ABC", "")
        settle()
        assertTrue("whole code" in a.state.error!!)
        a.sync.join("sync.example.com", "ABCD-ABCD-ABCD", "")
        settle()
        assertTrue("doesn't know that code" in a.state.error!!)
        assertFalse(a.state.isOn || a.state.isBusy)
        assertNull(a.store.loadConfig())
        assertNull(a.secrets.get("sync"))
    }

    @Test
    fun aCodeGoesWhenClosedAndByItself() = runTest {
        val a = device("Laptop")
        a.sync.setUp("sync.example.com", FakeSyncServer.KEY, "")
        settle()
        a.sync.showPairingCode()
        settle(1000)
        assertEquals(1, server.pairs.size)
        a.sync.closePairing()
        settle(1000)
        assertNull(a.state.pairingCode)
        assertTrue(server.pairs.isEmpty())
        a.sync.showPairingCode()
        settle(11 * 60_000)
        assertNull(a.state.pairingCode)
        assertTrue(server.pairs.isEmpty())
    }

    @Test
    fun turningItOffKeepsTheBookmarksAndTakesTheDeviceOffTheServer() = runTest {
        val (a, b) = twoDevices { a, _ -> a.browser.add("one") }
        b.sync.turnOff()
        settle()
        assertFalse(b.state.isOn)
        assertEquals(setOf("one"), b.browser.names)
        assertEquals(setOf("one"), a.browser.names)
        assertTrue(a.state.devices.isEmpty())
        assertEquals(2, server.docs.size)
        assertNull(b.secrets.get("sync"))
        b.restart()
        settle()
        assertFalse(b.state.isOn)
    }

    @Test
    fun aKeyThatCannotBeReadSaysSoInsteadOfTurningSyncOff() = runTest {
        val (_, b) = twoDevices()
        b.secrets.remove("sync")
        b.restart()
        settle()
        assertTrue(b.state.isOn)
        assertNotNull(b.state.error)
        b.sync.turnOff()
        settle()
        assertFalse(b.state.isOn)
    }

    @Test
    fun whatGoesWrongIsLoggedWithoutWhatItSays() = runTest {
        val a = Device(backgroundScope, this, "Laptop", serverAt = { address, _ -> error("No way to $address") })
        ShadowLog.clear()
        a.sync.setUp("sync.example.com", FakeSyncServer.KEY, "")
        settle()
        assertEquals("That didn't work on this device.", a.state.error)
        val logged = ShadowLog.getLogs().map { "${it.msg} ${it.throwable}" }
        assertTrue("$logged", logged.any { "Sync failed" in it && "IllegalStateException" in it })
        assertTrue("$logged", logged.none { "sync.example.com" in it })
    }

    /** Of any size. */
    private class Note(override val name: String = "note") : SyncedKind {
        val text = MutableStateFlow(byteArrayOf(1))
        override val changes = text
        override val revision get() = text.value
        override suspend fun bringTogether(documents: List<KindDocument>, round: SyncRound) = Unit
        override suspend fun document(round: SyncRound) = text.value.copyOf()
        override suspend fun hasAllItSent() = true
    }

    @Test
    fun aRequestThatArrivesLateCostsNothing_whenAnotherKindIsTurnedOnBeforeTheNextAnswerEither() = runTest {
        // At once, or after the newer document was sent again in vain
        for (isTriedAgain in listOf(false, true)) {
            val note = Note()
            val other = Note("other")
            val room = SyncedDevices(this)
            val device = room.Device("Phone") { listOf(note, other) }
            room.join(device)
            device.turn(note.name)
            room.server.holdsUp = { it.endsWith("-note") }
            note.text.value = byteArrayOf(2)
            room.settle(5_000)
            room.server.holdsUp = { false }
            note.text.value = byteArrayOf(3)
            room.settle(60_000)
            device.sync.setWindowShown(false)
            room.server.letIn()

            device.sync.setWindowShown(true)
            if (isTriedAgain) {
                room.server.refuses = { if (it.endsWith("-note")) SyncException("no answer", isTransient = true) else null }
                room.settle(1_000)
                assertEquals("no answer", device.state.error)
                room.server.refuses = { null }
            }
            // The server is asked for all there is, and has the older one
            device.turn(other.name)
            val keys = SyncKeys.decode(device.secrets.get("sync")!!)!!
            val onServer = SyncRoom(keys.secret).openKind("${device.id}-note", device.sealed("note")!!)
            assertArrayEquals("tried again: $isTriedAgain", byteArrayOf(3), onServer)

            val puts = room.server.puts
            room.settle(10 * 60_000)
            assertEquals("Once is enough", puts, room.server.puts)
            device.sync.setWindowShown(false)
        }
    }

    @Test
    fun whatIsTooLargeIsNoProblemAnyMoreOnceItSaysAgainWhatTheServerHas() = runTest {
        val note = Note()
        val room = SyncedDevices(this)
        val device = room.Device("Laptop") { listOf(note) }
        room.join(device)
        device.turn(note.name)
        val puts = room.server.puts
        note.text.value = ByteArray(3 * 1024 * 1024)
        room.settle(10 * 60_000)
        assertEquals(mapOf(note.name to "There is more to sync than the server takes."), device.state.problems)
        note.text.value = byteArrayOf(1)
        room.settle()
        assertTrue(device.state.problems.isEmpty())
        assertEquals("None of it went", puts, room.server.puts)
    }

    /** Against the real server: SYNC_TEST_SERVER=http://127.0.0.1:8475 SYNC_TEST_KEY=…, skipped without. */
    @Test
    fun theRealServer() {
        val address = System.getenv("SYNC_TEST_SERVER")
        assumeTrue(address != null)
        kotlinx.coroutines.runBlocking {
            val server = HttpSyncServer(address!!, System.getenv("SYNC_TEST_KEY"), OkHttpClient())
            val room = com.rembrowser.rembrowse.sync.SyncRoom(com.rembrowser.rembrowse.sync.SyncCrypto.newSecret())
            val doc = "0123456789abcdef-device"
            assertTrue(server.changes(room.name, 0, 0, 0).ids.isEmpty())
            server.put(room.name, doc, room.seal(doc, "hello"))
            val changes = server.changes(room.name, 0, 0, 5)
            assertEquals("hello", room.open(doc, changes.docs.getValue(doc)))
            assertTrue(server.changes(room.name, changes.seq, 1, 1).docs.isEmpty())
            server.delete(room.name, doc)
            assertTrue(server.changes(room.name, changes.seq, 1, 5).ids.isEmpty())
            server.offerPairing("a".repeat(32), byteArrayOf(1, 2))
            val open = HttpSyncServer(address, null, OkHttpClient())
            assertEquals(2, open.takePairing("a".repeat(32))!!.size)
            assertNull(open.takePairing("a".repeat(32)))
            val refused = runCatching { HttpSyncServer(address, "nope", OkHttpClient()).changes(room.name, 0, 0, 0) }
            assertEquals("The sync server didn't accept the key.", refused.exceptionOrNull()?.message)
        }
    }
}
