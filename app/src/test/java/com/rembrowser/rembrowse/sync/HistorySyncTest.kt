package com.rembrowser.rembrowse.sync

import com.rembrowser.rembrowse.data.BrowsingHistoryStore
import com.rembrowser.rembrowse.data.ClosedTabStore
import com.rembrowser.rembrowse.data.SiteIconCache
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.SyncedDevices
import com.rembrowser.rembrowse.model.ClosedTab
import com.rembrowser.rembrowse.model.HistoryEntry
import com.rembrowser.rembrowse.model.HistoryMarks
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import com.rembrowser.rembrowse.viewmodel.MAX_HISTORY_ENTRIES
import kotlin.random.Random
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RobolectricTestRunner

/** The browsing history on several devices: visits, removals and clearing, and that they always agree in the end. */
@RunWith(RobolectricTestRunner::class)
class HistorySyncTest {
    private companion object {
        const val KIND = SyncDocs.HISTORY
        const val MINUTE = 60_000L
        const val YEAR = 365L * 24 * 60 * MINUTE
        val ROUND = SyncRound("r")
        fun address(name: String) = "https://$name.example/"
    }

    /** What stays on a device between two starts. */
    private class Saved : BrowsingHistoryStore {
        var entries = emptyList<HistoryEntry>()
        var marks = HistoryMarks()
        override fun load() = entries
        override fun save(entries: List<HistoryEntry>) { this.entries = entries }
        override fun loadMarks() = marks
        override fun saveMarks(marks: HistoryMarks) { this.marks = marks }
    }

    /** A device with the browser as the app has it, loaded anew at each start. */
    private class Visitor(devices: SyncedDevices, name: String, clockAhead: Long = 0) {
        val saved = Saved()
        private var closed = emptyList<ClosedTab>()
        private val closedTabs = object : ClosedTabStore {
            override fun load() = closed
            override fun save(tabs: List<ClosedTab>) { closed = tabs }
        }
        var iconClears = 0
        private lateinit var engine: FakeBrowserEngine
        lateinit var browser: BrowserViewModel
        val device = devices.Device(name, clockAhead) {
            engine = FakeBrowserEngine()
            val opened = BrowserViewModel(
                engine, FakeBrowserStateRepository(), historyStore = saved, clock = ::now,
                siteIcons = SiteIconCache { iconClears++ }, closedTabStore = closedTabs
            )
            this@Visitor.browser = opened
            listOf(HistorySync(opened, ::now, worker))
        }

        fun visit(name: String, title: String = name) =
            engine.sessions.getValue(browser.uiState.value.activeTabId!!).simulatePageLoad(address(name), title)

        /** Visits in a tab of its own, which is closed again. */
        fun visitAndClose(name: String) {
            val tab = browser.openNewTab(address(name))
            engine.sessions.getValue(tab).simulatePageLoad(address(name), name)
            browser.closeTab(tab)
        }

        fun visitPrivately(name: String) {
            val tab = browser.openNewTab(address(name), isPrivate = true)
            engine.sessions.getValue(tab).simulatePageLoad(address(name), name)
            browser.closeTab(tab)
        }

        fun remove(name: String) = browser.removeHistoryEntry(address(name))
        val pages get() = browser.history.value.map { it.title }
        val closedPages get() = browser.closedTabs.value.map { it.title }

        /** What this device's document says, as the other devices read it. */
        fun document(): String {
            val keys = SyncKeys.decode(device.secrets.get("sync")!!)!!
            return SyncCrypto.unzip(SyncRoom(keys.secret).openKind("${device.id}-$KIND", device.sealed(KIND)!!)!!)!!
        }
    }

    private fun TestScope.devices(vararg names: String): Pair<SyncedDevices, List<Visitor>> {
        val devices = SyncedDevices(this)
        return devices to names.map { Visitor(devices, it) }
    }

    /** Long enough for a change to have reached all devices, and what they make of it. */
    private fun SyncedDevices.settleAll() = settle(6 * MINUTE)

    @Test
    fun visitsAreListedOnEveryDeviceThatHasItTurnedOn_newestFirst() = runTest {
        val (room, visitors) = devices("Laptop", "Phone")
        val (a, b) = visitors
        a.visit("one")
        room.settle(1_000)
        b.visit("two")
        room.settle(1_000)
        a.visit("three")
        room.join(a.device, b.device)
        room.settleAll()
        assertTrue("Nothing new is sent by itself", room.docs(KIND).isEmpty())

        a.device.turn(KIND)
        assertEquals(listOf("two"), b.pages)
        b.device.turn(KIND)
        room.settleAll()
        visitors.forEach { assertEquals(listOf("three", "two", "one"), it.pages) }

        // Visited again on the other one, it is there once, with the last visit
        b.visit("one", "One")
        room.settleAll()
        visitors.forEach { assertEquals(listOf("One", "three", "two"), it.pages) }
        assertEquals(a.browser.history.value, a.saved.entries)

        val puts = room.server.puts
        room.settle(20 * MINUTE)
        assertEquals("Nothing goes back and forth", puts, room.server.puts)
        room.server.docs.values.forEach { (_, bytes) -> assertFalse("example" in bytes.toString(Charsets.ISO_8859_1)) }
    }

    @Test
    fun aPrivateTabsPagesGoNowhere() = runTest {
        val (room, visitors) = devices("Laptop", "Phone")
        val (a, b) = visitors
        room.join(a.device, b.device)
        visitors.forEach { it.device.turn(KIND) }
        a.visitPrivately("secret")
        a.visit("one")
        a.device.sync.setWindowShown(false)
        room.settleAll()
        assertEquals(listOf("one"), b.pages)
        assertTrue("one.example" in a.document())
        assertFalse("secret" in a.document())
    }

    @Test
    fun theDocumentGoesEveryTwoMinutesAtMost_andWhenTheWindowIsHidden() = runTest {
        val (room, visitors) = devices("Laptop")
        val a = visitors.single()
        room.join(a.device)
        a.device.turn(KIND)
        var sent = a.device.sealed(KIND)
        var times = 0
        fun look() {
            if (!sent.contentEquals(a.device.sealed(KIND))) times++
            sent = a.device.sealed(KIND)
        }
        repeat(60) {
            a.visit("page$it")
            room.settle(10_000)
            look()
        }
        assertTrue("$times times in ten minutes", times in 4..5)

        a.visit("last")
        val before = times
        a.device.sync.setWindowShown(false)
        room.settle(1_000)
        look()
        assertEquals(before + 1, times)
        assertTrue("last.example" in a.document())
    }

    @Test
    fun aPageRemovedOnOneDeviceIsGoneFromAll_andNothingSaysWhichItWas() = runTest {
        val (room, visitors) = devices("Laptop", "Phone")
        val (a, b) = visitors
        room.join(a.device, b.device)
        visitors.forEach { it.device.turn(KIND) }
        a.visit("one")
        b.visitAndClose("two")
        b.visitAndClose("three")
        room.settleAll()
        assertEquals(listOf("three", "two"), b.closedPages)

        a.remove("two")
        room.settleAll()
        visitors.forEach { assertEquals(setOf("one", "three"), it.pages.toSet()) }
        assertEquals("The tab closed on it goes, too", listOf("three"), b.closedPages)
        visitors.forEach {
            assertFalse("two" in it.document())
            assertEquals(1, it.saved.marks.removed.size)
            assertFalse("two" in it.saved.marks.toString())
        }

        // Visited again, it is a page like any other
        b.visit("two")
        room.settleAll()
        visitors.forEach { assertEquals("two", it.pages.first()) }
    }

    @Test
    fun aHistoryClearedOnOneDeviceIsClearedOnAll_whateverTheirClocksSay() = runTest {
        for (ahead in listOf(-10 * MINUTE, 0, 10 * MINUTE)) {
            val room = SyncedDevices(this)
            val a = Visitor(room, "Laptop", ahead)
            val b = Visitor(room, "Phone")
            room.join(a.device, b.device)
            listOf(a, b).forEach { it.device.turn(KIND) }
            a.visit("one")
            b.visitAndClose("two")
            room.settleAll()
            assertEquals(1, b.closedPages.size)
            val clears = b.iconClears

            a.browser.clearHistory()
            a.visit("three")
            room.settle(2 * MINUTE + 10_000)
            assertEquals(listOf("three"), a.pages)
            assertEquals(listOf("three"), b.pages)
            assertTrue(b.closedPages.isEmpty())
            assertEquals("The icons say where the user had been, too", clears + 1, b.iconClears)
            assertTrue("One time mark is all there is", a.saved.marks.removed.isEmpty())

            // By the other one's clock it may not have been cleared yet
            b.visit("four")
            room.settle(1_000)
            b.visit("three", "Three")
            assertEquals(listOf("Three", "four"), b.pages)
            room.settleAll()
            listOf(a, b).forEach { assertEquals(listOf("Three", "four"), it.pages) }
            listOf(a, b).forEach { it.device.sync.setWindowShown(false) }
        }
    }

    @Test
    fun whatIsTakenOutWhileTheServerIsAwayOrRightAfterAStartCounts() = runTest {
        val (room, visitors) = devices("Laptop", "Phone")
        val (a, b) = visitors
        room.join(a.device, b.device)
        visitors.forEach { it.device.turn(KIND) }
        listOf("one", "two", "three", "four").forEach { a.visit(it); room.settle(1_000) }
        room.settleAll()
        assertEquals(4, b.pages.size)

        room.server.isDown = true
        b.remove("one")
        b.device.restart()
        // Not even known yet that the history is synced
        b.remove("two")
        room.settle(MINUTE)
        assertEquals(2, b.saved.marks.removed.size)
        b.device.restart()
        room.server.isDown = false
        room.settle(15 * MINUTE)
        visitors.forEach { assertEquals(listOf("four", "three"), it.pages) }

        b.device.restart()
        b.browser.clearHistory()
        room.settleAll()
        visitors.forEach { assertTrue(it.pages.isEmpty()) }
    }

    @Test
    fun turnedOff_theListStaysAndNothingIsNoted() = runTest {
        val (room, visitors) = devices("Laptop", "Phone")
        val (a, b) = visitors
        listOf("one", "two", "three").forEach { a.visit(it); room.settle(1_000) }
        a.remove("one")
        assertEquals("Not synced yet", HistoryMarks(), a.saved.marks)
        room.join(a.device, b.device)
        visitors.forEach { it.device.turn(KIND) }
        a.remove("two")
        room.settleAll()
        assertEquals(listOf("three"), b.pages)

        val marks = b.saved.marks
        assertEquals(1, marks.removed.size)
        b.device.turn(KIND, false)
        assertEquals(listOf("${a.device.id}-$KIND"), room.docs(KIND))
        assertEquals(listOf("three"), b.pages)
        b.remove("three")
        b.browser.clearHistory()
        b.visit("four")
        assertEquals(marks, b.saved.marks)
        // Nor in the moment after a start, when it isn't known yet
        b.device.restart()
        b.remove("four")
        b.browser.clearHistory()
        b.visit("four")
        room.settleAll()
        assertEquals(marks, b.saved.marks)
        assertEquals(listOf("three"), a.pages)

        // What was taken out on this one alone comes back from the other
        b.device.turn(KIND)
        room.settleAll()
        visitors.forEach { assertEquals(listOf("four", "three"), it.pages) }
    }

    @Test
    fun whatTheOthersHaveNotHeardOfIsNotBackAfterItWasTurnedOffAndOn() = runTest {
        for (isCleared in listOf(false, true)) {
            val (room, visitors) = devices("Laptop", "Phone")
            val (a, b) = visitors
            room.join(a.device, b.device)
            visitors.forEach { it.device.turn(KIND) }
            listOf("one", "two").forEach { a.visit(it); room.settle(1_000) }
            room.settleAll()
            b.device.sync.setWindowShown(false)
            if (isCleared) a.browser.clearHistory() else a.remove("one")
            room.settleAll()
            a.device.turn(KIND, false)
            a.device.restart()
            room.settleAll()
            a.device.turn(KIND)
            b.device.sync.setWindowShown(true)
            room.settleAll()
            visitors.forEach { assertEquals(if (isCleared) emptyList() else listOf("two"), it.pages) }
            visitors.forEach { it.device.sync.setWindowShown(false) }
        }
    }

    @Test
    fun marksOfAHistoryThatIsNoLongerSyncedGoAfterAYear() {
        val removals = HistoryRemovals(HistoryMarks(7, removed("a" to 100, "b" to 200), "r")) {}
        removals.syncedWith(null, now = YEAR + 100)
        assertEquals(2, removals.marks.value.removed.size)
        removals.syncedWith(null, now = YEAR + 101)
        assertEquals(HistoryMarks(7, removed("b" to 200), "r"), removals.marks.value)
    }

    @Test
    fun whatWasTakenOutElsewhereGoesFromADeviceThatJoinsLater() = runTest {
        val (room, visitors) = devices("Laptop", "Phone")
        val (a, b) = visitors
        b.visit("old")
        room.settle(1_000)
        room.join(a.device, b.device)
        a.device.turn(KIND)
        a.browser.clearHistory()
        room.settle(1_000)
        b.visit("new")
        b.device.turn(KIND)
        room.settleAll()
        visitors.forEach { assertEquals(listOf("new"), it.pages) }
    }

    @Test
    fun aHistoryThatIsLostComesBack() = runTest {
        val (room, visitors) = devices("Laptop")
        val a = visitors.single()
        room.join(a.device)
        a.device.turn(KIND)
        a.visit("one")
        a.visit("two")
        a.remove("two")
        room.settleAll()
        a.saved.entries = emptyList()
        a.saved.marks = HistoryMarks()
        a.device.restart()
        room.settleAll()
        assertEquals(listOf("one"), a.pages)
        assertEquals(1, a.saved.marks.removed.size)
    }

    @Test
    fun addressesOnlyThisDeviceCanUseStayHere() = runTest {
        val (room, visitors) = devices("Laptop", "Phone")
        val (a, b) = visitors
        room.join(a.device, b.device)
        visitors.forEach { it.device.turn(KIND) }
        a.visit("user:pass@one")
        a.visit("long.example/" + "x".repeat(2_100) + "?")
        a.visit("two")
        room.settleAll()
        assertEquals(listOf("two"), b.pages)
        assertEquals(3, a.pages.size)
        assertFalse("pass" in a.document())
        // Clearing it elsewhere is meant for all of them
        b.browser.clearHistory()
        room.settleAll()
        assertTrue(a.pages.isEmpty())
    }

    // The merging itself, without a server

    /** A device's history as [HistorySync] sees it. */
    private class Kept(entries: List<HistoryEntry> = emptyList(), marks: HistoryMarks = HistoryMarks()) : SyncedHistory {
        override val history = MutableStateFlow(entries)
        override val historyRemovals = HistoryRemovals(marks) {}
        var gone: (String) -> Boolean = { false }
        var applied = 0
        override fun applySyncedHistory(entries: List<HistoryEntry>, isCleared: Boolean, isGone: (url: String) -> Boolean) {
            applied++
            history.value = entries
            gone = isGone
        }
        val marks get() = historyRemovals.marks.value
    }

    private val room = SyncRoom(ByteArray(32) { 5 })
    private fun entry(name: String, at: Long, title: String = name) = HistoryEntry(address(name), title, at)
    private fun removed(vararg pages: Pair<String, Long>) = pages.associate { (name, at) -> room.markOf(address(name)) to at }

    private fun kindOf(kept: Kept, now: Long) =
        HistorySync(kept, { now }, Dispatchers.Unconfined).also { it.syncedWith(room) }

    private fun document(kept: Kept) = runBlocking { kindOf(kept, 0).document(ROUND)!! }.let { bytes -> KindDocument(false) { bytes.copyOf() } }

    private fun Kept.with(vararg others: Kept, now: Long = 0) = apply {
        runBlocking { kindOf(this@with, now).bringTogether(others.map(::document), ROUND) }
    }

    private fun synced(vararg entries: HistoryEntry, clearedAt: Long = 0, removed: Map<String, Long> = emptyMap()) =
        Kept(entries.toList(), HistoryMarks(clearedAt, removed, ROUND.id))

    @Test
    fun theLastVisitCounts_andWhatWasTakenOutUntilThen() {
        val here = synced(entry("a", 10), entry("b", 20), entry("c", 30))
        assertEquals(listOf(entry("a", 40), entry("c", 30), entry("b", 20)), here.with(synced(entry("a", 40), entry("b", 5))).history.value)
        assertEquals(listOf(entry("a", 40)), here.with(synced(clearedAt = 30)).history.value)
        assertTrue(here.gone(address("anything")))
        assertFalse(here.gone(address("a")))

        val one = synced(entry("a", 10), entry("b", 20))
        assertEquals(listOf(entry("b", 20)), one.with(synced(removed = removed("a" to 10, "b" to 19, "c" to 99))).history.value)
        assertTrue(one.gone(address("a")) && one.gone(address("c")))
        assertFalse(one.gone(address("b")) || one.gone(address("d")))
        assertEquals("A document that says nothing removes nothing", listOf(entry("b", 20)), one.with(synced()).history.value)
        // Clearing makes the pages' marks needless, but for those after it
        assertEquals(removed("c" to 99), one.with(synced(clearedAt = 50)).marks.removed)
    }

    @Test
    fun aVisitSentBeforeItsTitleArrivedDoesNotTakeItAway() {
        val here = synced(entry("a", 10, "Title"))
        assertEquals(listOf(entry("a", 10, "Title")), here.with(synced(entry("a", 10, ""))).history.value)
        assertEquals(listOf(entry("a", 10, "Title")), synced(entry("a", 10, "")).with(here).history.value)
    }

    @Test
    fun theNewestThousandOfAllDevicesAreKept() {
        val a = synced(*Array(800) { entry("a$it", 2L * it + 1) })
        val b = synced(*Array(800) { entry("b$it", 2L * it + 2) })
        a.with(b)
        assertEquals(MAX_HISTORY_ENTRIES, a.history.value.size)
        assertEquals((1600L downTo 601L).toList(), a.history.value.map { it.visitedAtMillis })
        assertEquals(a.history.value, b.with(a).history.value)
        assertNotNull(document(a).open())
    }

    @Test
    fun aRemovalIsKeptForAYear_andLongerWhileADeviceStillHasThePage() {
        val here = synced(entry("a", 1), removed = removed("b" to 100))
        assertEquals(removed("b" to 100), here.with(now = YEAR + 100).marks.removed)
        assertEquals(removed("b" to 100), here.with(synced(entry("b", 50)), now = 2 * YEAR).marks.removed)
        assertTrue(here.with(synced(entry("b", 101)), now = 2 * YEAR).marks.removed.isEmpty())
        assertEquals("A clearing always counts", 7L, synced(clearedAt = 7).with(now = 5 * YEAR).marks.clearedAt)
    }

    @Test
    fun aDocumentThatCannotBeReadIsLeftAlone() {
        val here = synced(entry("a", 10))
        val others = listOf("{}", """{"v":9,"clearedAt":99}""", """{"v":1,"entries":[3,{}],"removed":7}""").map { SyncCrypto.zip(it) }
        for (bytes in listOf(null, byteArrayOf(1, 2)) + others) {
            runBlocking { kindOf(here, 0).bringTogether(listOf(KindDocument(false) { bytes }), ROUND) }
            assertEquals(listOf(entry("a", 10)), here.history.value)
        }
    }

    /**
     * Three devices, each with the browser as the app has it: they visit and take out, hear from each
     * other in any order and also of older documents, are away for a while, and turn it off for a
     * while; half of the times with clocks that are minutes apart.
     */
    @Test
    fun devicesAlwaysAgreeInTheEnd() = runBlocking {
        repeat(150) { seed ->
            val random = Random(seed)
            var time = SyncedDevices.START
            // How far one clock may be ahead of another
            val apart = if (seed % 2 == 0) 0 else 20 * MINUTE
            val ahead = List(3) { if (apart == 0L) 0 else random.nextLong(-apart / 2, apart / 2) }
            val rounds = Array(3) { SyncRound("round-$it") }
            val isOn = BooleanArray(3) { true }
            val engines = List(3) { FakeBrowserEngine() }
            val browsers = List(3) { d ->
                BrowserViewModel(engines[d], FakeBrowserStateRepository(), historyStore = Saved(), clock = { time + ahead[d] })
            }
            val kinds = List(3) { d -> HistorySync(browsers[d], { time + ahead[d] }, Dispatchers.Unconfined).also { it.syncedWith(room) } }
            // Every document there ever was, and those the server has
            val sent = List(3) { mutableListOf<ByteArray>() }
            val onServer = arrayOfNulls<ByteArray>(3)
            // By the clock on the wall: when a page was last visited, and last taken out on a device that had the history synced
            val visited = mutableMapOf<String, Long>()
            val gone = mutableMapOf<String, Long>()

            fun visit(d: Int, name: String, title: String) {
                engines[d].sessions.getValue(browsers[d].uiState.value.activeTabId!!).simulatePageLoad(address(name), title)
                visited[address(name)] = time
                assertEquals("What was just opened is there, seed $seed", address(name), browsers[d].history.value.first().url)
            }

            suspend fun send(d: Int) { if (isOn[d]) kinds[d].document(rounds[d])?.let { sent[d] += it; onServer[d] = it } }
            suspend fun hear(d: Int, from: Iterable<Int>, last: Boolean) = kinds[d].bringTogether(
                from.filter { it != d }.mapNotNull { other ->
                    (if (last) onServer[other] else sent[other].randomOrNull(random))?.let { KindDocument(false) { it.copyOf() } }
                }, rounds[d]
            )

            fun turn(d: Int, on: Boolean) {
                isOn[d] = on
                kinds[d].syncedWith(if (on) room else null)
                onServer[d] = null
                if (on) rounds[d] = SyncRound("round-$d-$time")
            }

            repeat(60) {
                time += random.nextLong(1, 2 * MINUTE)
                val d = random.nextInt(3)
                val browser = browsers[d]
                when (random.nextInt(14)) {
                    0, 1, 2, 3 -> visit(d, "p${random.nextInt(10)}", "t${random.nextInt(3)}")
                    4, 5 -> browser.history.value.randomOrNull(random)?.let {
                        browser.removeHistoryEntry(it.url)
                        if (isOn[d]) gone[it.url] = time
                    }
                    6 -> if (random.nextInt(3) == 0) {
                        browser.clearHistory()
                        if (isOn[d]) visited.keys.forEach { gone[it] = time }
                    }
                    7, 8 -> send(d)
                    9, 10, 11, 12 -> if (isOn[d]) hear(d, (0..2).shuffled(random).take(1 + random.nextInt(2)), last = random.nextBoolean())
                    else -> if (random.nextBoolean()) turn(d, !isOn[d])
                }
            }
            for (d in 0..2) if (!isOn[d]) turn(d, true)
            // Each page's last visit counts, unless one of them has it noted that it was taken out since
            val marks = browsers.map { it.historyRemovals.marks.value }
            val expected = browsers.flatMap { it.history.value }.groupBy { it.url }.mapValues { (_, entries) -> entries.maxOf { it.visitedAtMillis } }
                .filter { (url, at) -> at > marks.maxOf { maxOf(it.clearedAt, it.removed[room.markOf(url)] ?: 0) } }
            repeat(4) { for (d in listOf(0, 1, 2).shuffled(random)) { hear(d, 0..2, last = true); send(d) } }

            fun state(d: Int) = browsers[d].history.value to browsers[d].historyRemovals.marks.value.copy(syncRound = null)
            assertEquals("seed $seed", state(0), state(1))
            assertEquals("seed $seed", state(1), state(2))
            assertEquals("seed $seed", expected, browsers[0].history.value.associate { it.url to it.visitedAtMillis })
            // By another clock, and a moment later than what it follows
            for ((url, at) in gone) if (at > visited.getValue(url) + apart + (if (apart > 0) 1_000 else 0)) {
                assertFalse("It was taken out, seed $seed", url in expected)
            }
            val before = browsers.map { it.history.value }
            for (d in 0..2) hear(d, 0..2, last = true)
            browsers.forEachIndexed { d, browser -> assertTrue("It is over, seed $seed", browser.history.value === before[d]) }

            // A visit made after all that is on all of them, whatever the clocks say
            val name = "p${random.nextInt(10)}"
            visit(0, name, "last")
            send(0)
            for (d in 1..2) {
                hear(d, 0..0, last = true)
                assertEquals("seed $seed", "last", browsers[d].history.value.single { it.url == address(name) }.title)
            }
        }
    }
}
