package com.rembrowser.rembrowse.viewmodel

import android.os.SystemClock
import android.util.Log
import com.rembrowser.rembrowse.data.SecretStore
import com.rembrowser.rembrowse.model.BrowserUiState
import com.rembrowser.rembrowse.model.SettingsSection
import com.rembrowser.rembrowse.sync.BookmarkRecords
import com.rembrowser.rembrowse.sync.BookmarkShelfContent
import com.rembrowser.rembrowse.sync.DeviceDocument
import com.rembrowser.rembrowse.sync.KindsPlace
import com.rembrowser.rembrowse.sync.PairingCode
import com.rembrowser.rembrowse.sync.SentDocuments
import com.rembrowser.rembrowse.sync.SentPage
import com.rembrowser.rembrowse.sync.SyncAddress
import com.rembrowser.rembrowse.sync.SyncConfig
import com.rembrowser.rembrowse.sync.SyncCrypto
import com.rembrowser.rembrowse.sync.SyncDocs
import com.rembrowser.rembrowse.sync.SyncException
import com.rembrowser.rembrowse.sync.SyncKeys
import com.rembrowser.rembrowse.sync.SyncMemory
import com.rembrowser.rembrowse.sync.SyncRoom
import com.rembrowser.rembrowse.sync.SyncRound
import com.rembrowser.rembrowse.sync.SyncServer
import com.rembrowser.rembrowse.sync.SyncStore
import com.rembrowser.rembrowse.sync.SyncedKind
import com.rembrowser.rembrowse.sync.SyncedKinds
import com.rembrowser.rembrowse.sync.SyncedPage
import com.rembrowser.rembrowse.sync.asSyncedPages
import com.rembrowser.rembrowse.sync.syncedPage
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.distinctUntilChanged
import kotlinx.coroutines.flow.map
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import org.json.JSONObject

private const val TAG = "Sync"

/** Another of the user's devices, as Settings and the More menu show it. */
data class SyncedDevice(
    val id: String,
    val name: String,
    val isPhone: Boolean,
    val lastSeenMillis: Long,
    val tabs: List<SyncedPage>
)

data class SyncUiState(
    /** The server's address while sync is on, or null. */
    val address: String? = null,
    val deviceName: String = "",
    val syncBookmarks: Boolean = true,
    val shareTabs: Boolean = true,
    /** The names of the [SyncedKind]s that are on, and what keeps some of them from being synced. */
    val kinds: Set<String> = emptySet(),
    val problems: Map<String, String> = emptyMap(),
    val devices: List<SyncedDevice> = emptyList(),
    val lastSyncedMillis: Long? = null,
    /** Something the user asked for is being done: turning sync on, making a code. */
    val isBusy: Boolean = false,
    /** What went wrong with that, or with syncing. */
    val error: String? = null,
    /** The code to type on a new device, while it can be used and seen. */
    val pairingCode: String? = null,
    /** There is a code that can be used, but it takes the screen lock to see it. */
    val isCodeHidden: Boolean = false,
    /** The user wanted something that needs a screen lock, and this device has none. */
    val needsScreenLock: Boolean = false,
    val question: SyncQuestion? = null
) {
    val isOn: Boolean get() = address != null
}

/**
 * What the user is asked before a device's documents are deleted. Of [kinds] this device doesn't
 * have all that they say: they may be the only copy, as of what was on a phone that broke.
 */
sealed interface SyncQuestion {
    val kinds: Set<String>

    /** With [isUnsure] there may be more: the server couldn't be asked what it has. */
    data class TurnOff(override val kinds: Set<String>, val isUnsure: Boolean = false) : SyncQuestion
    data class Remove(val device: SyncedDevice, override val kinds: Set<String>) : SyncQuestion
}

/** A few words on a page sent or arrived. [tabId] is the tab a page that arrived was opened in. */
data class SyncNotice(val message: String, val isError: Boolean = false, val tabId: String? = null, val serial: Long = 0)

/** What syncing needs of the browser. */
interface SyncedBrowser {
    val uiState: StateFlow<BrowserUiState>
    fun applySyncedBookmarks(content: BookmarkShelfContent)

    /** Opens [url] in the background and returns the tab's id. */
    fun openSentPage(url: String): String

    /** Writes now what the two above changed, if it isn't written yet. Not for the main thread. */
    fun flushSaved()
}

/**
 * Keeps this device's bookmarks the same as the user's other devices', shows the pages open on
 * them, and sends pages to them, through a server of the user's own (deploy/sync-server). All
 * that leaves the device is encrypted with a secret only the devices have.
 *
 * Each device writes only its own documents and reads the others'. It does so while its window is
 * shown: it waits at the server for news, and sends its own changes a moment after they are made.
 * Main thread only, but for encrypting and the network.
 */
class SyncViewModel(
    private val browser: SyncedBrowser,
    private val store: SyncStore,
    private val secrets: SecretStore,
    private val serverAt: (address: String, key: String?) -> SyncServer,
    private val scope: CoroutineScope,
    private val isPhone: Boolean,
    private val defaultDeviceName: String,
    private val clock: () -> Long = System::currentTimeMillis,
    private val newId: () -> String = SyncCrypto::newId,
    private val worker: CoroutineDispatcher = Dispatchers.IO,
    /** What else can be kept the same, each when the user turns it on. */
    private val kinds: List<SyncedKind> = emptyList(),
    /** What a [SyncedKind.isSecret] asks for. */
    private val lock: ScreenLock? = null,
    private val elapsedMillis: () -> Long = SystemClock::elapsedRealtime,
    /** Whether the connection is a metered one, as mobile data is. */
    isMetered: () -> Boolean = { false }
) {
    private val _uiState = MutableStateFlow(SyncUiState(deviceName = defaultDeviceName))
    val uiState: StateFlow<SyncUiState> = _uiState.asStateFlow()

    private val _notice = MutableStateFlow<SyncNotice?>(null)
    val notice: StateFlow<SyncNotice?> = _notice.asStateFlow()
    private var noticeSerial = 0L

    /** While sync is on: where and as whom. */
    private class Session(
        val config: SyncConfig, val server: SyncServer, val room: SyncRoom, val keys: SyncKeys,
        val documents: SentDocuments = SentDocuments(server, room.name)
    ) {
        val place = KindsPlace(server, room, config.deviceId, documents)
    }

    private var session: Session? = null
    private var memory = SyncMemory()
    private var isShown = false
    private var running: Job? = null

    /** The other devices' documents as they were last read, by document name. */
    private val deviceDocs = mutableMapOf<String, DeviceDocument>()
    private val bookmarkDocs = mutableMapOf<String, BookmarkRecords>()
    private var since = 0L

    /** The names of the documents on the server, as far as known. */
    private val serverDocs = mutableSetOf<String>()

    /** What this device's documents said when they were last sent, to send only news. */
    private val sentTexts = mutableMapOf<String, String>()
    private val sending = Mutex()
    private val changed = Channel<Unit>(Channel.CONFLATED)
    private val kindDocs = SyncedKinds(kinds, clock, worker, isMetered, ::sendIn)
    private val secretKinds = kinds.filter { it.isSecret }.mapTo(HashSet()) { it.name }

    /** This device's document without its tabs as last sent, and when tabs last were. */
    private var sentWithoutTabs: String? = null
    private var tabsSentAt = 0L
    private var tabsLater: Job? = null
    private val saving = Mutex()

    /** A newer window has taken over: this one syncs and saves no more. */
    private var isOver = false

    /** Of what syncs, so that nothing under way changes what the newer window has loaded. */
    private val untilOver = CoroutineScope(scope.coroutineContext + SupervisorJob(scope.coroutineContext[Job]))

    /** A code the server has for a new device. With [isLocked] it took the screen lock to see it. */
    private class Offer(val code: String, val isLocked: Boolean, val madeAt: Long, val withdraw: suspend () -> Unit)

    private var offer: Offer? = null
    private var pairingJob: Job? = null

    /**
     * When the screen lock was opened to see a code. Null again as soon as the window or the page
     * with the code is gone, as somebody else may be the one who comes back to it.
     */
    private var unlockedAt: Long? = null

    /** In the window is only a video, and the user is in another app. */
    private var isWindowSmall = false

    private val loading: Job = scope.launch {
        val config = withContext(worker) { store.loadConfig() }
        if (config == null) {
            if (!isOver) kindDocs.turnTo(emptyMap(), room = null)
            return@launch
        }
        val loaded = withContext(worker) { store.loadMemory() to secrets.get(SECRET)?.let(SyncKeys::decode) }
        if (session != null || isOver) return@launch
        // Not kept up while bookmarks aren't synced
        memory = if (config.syncBookmarks) loaded.first else loaded.first.copy(records = null)
        kindDocs.sentAt = memory.sentAt
        // Without any bookmarks though the records have some, the browser's saved state was lost:
        // they weren't deleted, and are put back
        memory.records?.takeIf { it.hasBookmarks && here().bookmarks.isEmpty() }?.let { records ->
            showOnShelf(records.joinedBy(here(), clock()))
            save()
        }
        show(config)
        val keys = loaded.second
        if (keys == null) {
            // Nothing is synced. Settings would say that what is deleted goes from the other devices too, and
            // that passwords that are lost come back
            kindDocs.turnTo(emptyMap(), room = null)
            _uiState.update {
                it.copy(kinds = emptySet(), error = "This device's sync key couldn't be read. Turn sync off, then add the device again.")
            }
        } else {
            session = sessionOf(config, keys)
            kindDocs.turnTo(config.rounds, session?.room)
            noteBookmarks()
            runWhileShown()
        }
    }

    init {
        scope.launch {
            browser.uiState.map { it.bookmarks to it.bookmarkFolders }.distinctUntilChanged().collect {
                noteBookmarks()
                changed.trySend(Unit)
            }
        }
        scope.launch {
            browser.uiState.map { it.tabs.asSyncedPages() }.distinctUntilChanged().collect { changed.trySend(Unit) }
        }
        for (kind in kinds) scope.launch { kind.changes.collect { changed.trySend(Unit) } }
        scope.launch {
            browser.uiState.map { it.showsSyncSettings() }.distinctUntilChanged().collect { if (!it) hideCode() }
        }
    }

    fun setWindowShown(shown: Boolean) {
        if (isShown == shown) return
        isShown = shown
        if (shown) {
            backToCode()
            runWhileShown()
        } else {
            hideCode()
            running?.cancel()
            running = null
            // The last changes, while Android still lets the app run
            val current = session ?: return
            untilOver.launch { trying { send(current) } }
        }
    }

    /**
     * A newer window is about to load what is saved, with a sync of its own: this one stops for
     * good. What it had not saved of its memory the newer one finds out again.
     */
    fun handOver() {
        isOver = true
        session = null
        running?.cancel()
        running = null
        untilOver.cancel()
        store.flush()
    }

    private fun runWhileShown() {
        val current = session ?: return
        if (!isShown || running?.isActive == true) return
        running = untilOver.launch {
            launch { receiveForGood(current) }
            launch {
                for (change in changed) {
                    delay(SEND_DELAY_MS)
                    trying { send(current) }
                }
            }
        }
    }

    private suspend fun receiveForGood(current: Session) {
        var wait = 0
        var pause = FIRST_PAUSE_MS
        while (true) {
            val works = trying {
                receive(current, wait)
                send(current)
            }
            if (works) {
                wait = WAIT_SECONDS
                pause = FIRST_PAUSE_MS
                // A server that answers at once each time isn't asked without end
                delay(MIN_ROUND_MS)
            } else {
                delay(pause)
                wait = 0
                pause = (pause * 2).coerceAtMost(MAX_PAUSE_MS)
            }
        }
    }

    /** Runs [work] and shows how it went. Returns whether it did. */
    private suspend fun trying(work: suspend () -> Unit): Boolean = try {
        work()
        _uiState.update { it.copy(lastSyncedMillis = clock(), error = if (it.isBusy) it.error else null, problems = kindDocs.problems) }
        true
    } catch (e: SyncException) {
        _uiState.update { if (it.isOn) it.copy(error = e.message, problems = kindDocs.problems) else it }
        false
    }

    /** Has all that the server has by now brought together with what is here. Throws if it can't be asked. */
    private suspend fun hearNews(current: Session) {
        // The answer to a request that is waiting could come after this one's, and be older
        running?.cancel()
        running = null
        try {
            receive(current, waitSeconds = 0)
        } finally {
            runWhileShown()
        }
    }

    private class News(val devices: Map<String, DeviceDocument>, val bookmarks: Map<String, BookmarkRecords>)

    private suspend fun receive(current: Session, waitSeconds: Int) {
        val from = since
        val changes = current.server.changes(current.room.name, from, serverDocs.size, waitSeconds)
        val own = current.config.deviceId
        val news = withContext(worker) {
            val devices = mutableMapOf<String, DeviceDocument>()
            val bookmarks = mutableMapOf<String, BookmarkRecords>()
            for ((id, sealed) in changes.docs) {
                if (SyncDocs.deviceOf(id) == own || SyncDocs.kindOf(id) !in OPENED_HERE) continue
                // Not the server's own making, or it wouldn't open
                val json = current.room.open(id, sealed)?.let { runCatching { JSONObject(it) }.getOrNull() }
                if (json == null || json.optInt("v") > DeviceDocument.VERSION) {
                    Log.w(TAG, "A document of another device can't be read")
                    continue
                }
                when (SyncDocs.kindOf(id)) {
                    SyncDocs.DEVICE -> devices[id] = DeviceDocument.fromJson(json)
                    SyncDocs.BOOKMARKS -> bookmarks[id] = BookmarkRecords.fromJson(json)
                }
            }
            News(devices, bookmarks)
        }
        if (session !== current) return
        since = changes.seq
        serverDocs.clear()
        serverDocs += changes.ids
        deviceDocs += news.devices
        bookmarkDocs += news.bookmarks
        deviceDocs.keys.retainAll(changes.ids)
        bookmarkDocs.keys.retainAll(changes.ids)
        // Gone from the server (set up anew, say): they are sent again
        sentTexts.keys.retainAll(changes.ids)
        current.documents.take(changes)
        kindDocs.take(changes, isAll = from == 0L, own)
        if (current.config.syncBookmarks) bringTogether()
        forgetFetchedPages()
        openSentPages(own)
        showDevices()
        kindDocs.bringTogether(current.place)
    }

    private fun here() = browser.uiState.value.let { BookmarkShelfContent(it.bookmarks, it.bookmarkFolders) }

    private fun noteBookmarks() {
        if (session?.config?.syncBookmarks != true) return
        val records = memory.records ?: return
        val noted = records.noting(here(), clock())
        if (noted !== records) remember(memory.copy(records = noted))
    }

    private fun bringTogether() {
        val now = clock()
        val here = here()
        val others = bookmarkDocs.values.fold(BookmarkRecords(), BookmarkRecords::mergedWith)
        val own = memory.records
        val together = when {
            own == null -> others.joinedBy(here, now)
            // The saved state couldn't be read at this start: its bookmarks weren't deleted
            else -> own.noting(here, now).mergedWith(others)
        }.withoutOldDeletions(now, bookmarkDocs.values)
        showOnShelf(together)
        if (together != own) save()
    }

    private fun showOnShelf(records: BookmarkRecords) {
        // Set before the browser changes, which is noted at once (see noteBookmarks)
        memory = memory.copy(records = records)
        val here = here()
        val shown = records.shownOn(here) { newId() }
        if (shown != here) browser.applySyncedBookmarks(shown)
    }

    /** Pages sent from here that their device has opened need not be kept for it. */
    private fun forgetFetchedPages() {
        val waiting = memory.sent.filterNot { sent ->
            deviceDocs[SyncDocs.name(sent.to, SyncDocs.DEVICE)]?.opened?.contains(sent.id) == true
        }
        if (waiting.size != memory.sent.size) remember(memory.copy(sent = waiting))
    }

    private fun openSentPages(own: String) {
        val arrived = deviceDocs.flatMap { (_, device) -> device.sent.filter { it.to == own }.map { device to it } }
            // An old one can only come from an old copy of the document
            .filter { (_, sent) -> sent.id !in memory.opened && sent.at > clock() - KEEP_SENT_MS }
            .sortedBy { (_, sent) -> sent.at }
            // The rest with the next answer: they all start loading at once
            .take(MAX_OPENED_AT_ONCE)
        if (arrived.isEmpty()) return
        val tabIds = arrived.map { (_, sent) -> browser.openSentPage(sent.page.url) }
        remember(memory.copy(opened = (memory.opened + arrived.map { it.second.id }).takeLast(MAX_OPENED)))
        val (device, sent) = arrived.last()
        if (arrived.size == 1) {
            say("From ${device.name}: ${sent.page.title.ifBlank { sent.page.url }}", tabId = tabIds.single())
        } else {
            say("${arrived.size} pages from your other devices")
        }
    }

    private fun say(message: String, isError: Boolean = false, tabId: String? = null) {
        // Numbered, so that the same words said again are a new notice
        _notice.value = SyncNotice(message, isError, tabId, ++noticeSerial)
    }

    fun dismissNotice() {
        _notice.value = null
    }

    private fun showDevices() {
        val devices = deviceDocs.map { (id, doc) -> SyncedDevice(SyncDocs.deviceOf(id), doc.name, doc.isPhone, doc.at, doc.tabs) }
            .sortedByDescending { it.lastSeenMillis }
        _uiState.update { it.copy(devices = devices) }
    }

    /** Sends what is new in this device's documents. */
    private suspend fun send(current: Session) = sending.withLock {
        if (session !== current) return@withLock
        val config = current.config
        noteBookmarks()
        val device = DeviceDocument(
            name = config.deviceName,
            isPhone = isPhone,
            at = 0,
            tabs = if (config.shareTabs) browser.uiState.value.tabs.asSyncedPages() else emptyList(),
            sent = memory.sent,
            opened = memory.opened
        )
        val texts = mutableMapOf(SyncDocs.name(config.deviceId, SyncDocs.DEVICE) to device.toJson().toString())
        val records = memory.records
        val bookmarksDoc = SyncDocs.name(config.deviceId, SyncDocs.BOOKMARKS)
        if (config.syncBookmarks && records != null) {
            texts[bookmarksDoc] = withContext(worker) { records.toJson().put("v", DeviceDocument.VERSION).toString() }
        } else if (bookmarksDoc in sentTexts || bookmarksDoc in serverDocs) {
            current.server.delete(current.room.name, bookmarksDoc)
            sentTexts -= bookmarksDoc
            serverDocs -= bookmarksDoc
        }
        var refused: SyncException? = null
        for ((id, text) in texts) {
            if (current.documents.isReplaced(id)) sentTexts -= id
            // Compared without the time, which alone is no news
            if (sentTexts[id] == text) continue
            val withoutTabs = if (id == bookmarksDoc) null else device.copy(tabs = emptyList()).toJson().toString()
            if (withoutTabs != null) {
                if (withoutTabs == sentWithoutTabs && waitWithTabs()) continue
                sentWithoutTabs = null
            }
            val sealed = withContext(worker) {
                current.room.seal(id, if (id == bookmarksDoc) text else device.copy(at = clock()).toJson().toString())
            }
            // Until it is known to have arrived, what the server has is not known
            sentTexts -= id
            try {
                current.documents.put(id, sealed)
            } catch (e: SyncException) {
                if (e.isTransient) throw e
                // What the server has against this one keeps none of the others here
                refused = e
                continue
            }
            if (session === current) {
                sentTexts[id] = text
                serverDocs += id
                if (withoutTabs != null) {
                    sentWithoutTabs = withoutTabs
                    tabsSentAt = clock()
                }
            }
        }
        if (session !== current) return@withLock
        try {
            kindDocs.send(current.place, serverDocs, isShown)
        } finally {
            if (session === current && kindDocs.sentAt != memory.sentAt) remember(memory.copy(sentAt = kindDocs.sentAt))
        }
        refused?.let { throw it }
    }

    /**
     * Whether tabs, the only thing that changed, can wait a while: each document sent wakes the
     * other devices, and some pages change their title every second.
     */
    private fun waitWithTabs(): Boolean {
        val left = tabsSentAt + TABS_GAP_MS - clock()
        if (!isShown || left !in 1..TABS_GAP_MS) return false
        if (tabsLater?.isActive != true) tabsLater = sendIn(left)
        return true
    }

    private fun sendIn(millis: Long): Job = untilOver.launch {
        delay(millis)
        changed.trySend(Unit)
    }

    private fun remember(new: SyncMemory) {
        memory = new
        save()
    }

    /**
     * Saves the memory, always after the browser's own state it speaks of: were RemBrowse ended
     * between the two, a bookmark in the records but not in the browser would look deleted here,
     * and be deleted on every device. The other way round it is only noted again.
     */
    private fun save() {
        scope.launch {
            saving.withLock {
                val now = memory
                withContext(worker) { browser.flushSaved() }
                if (!isOver) store.saveMemory(now)
            }
        }
    }

    private fun show(config: SyncConfig) = _uiState.update {
        it.copy(
            address = config.address,
            deviceName = config.deviceName,
            syncBookmarks = config.syncBookmarks,
            shareTabs = config.shareTabs,
            kinds = config.rounds.keys,
            problems = kindDocs.problems
        )
    }

    private fun sessionOf(config: SyncConfig, keys: SyncKeys) =
        Session(config, serverAt(config.address, keys.serverKey), SyncRoom(keys.secret), keys)

    /** Something the user asked for: one at a time, with what went wrong shown. */
    private fun doing(work: suspend () -> Unit) {
        if (_uiState.value.isBusy) return
        _uiState.update { it.copy(isBusy = true, error = null) }
        scope.launch {
            try {
                loading.join()
                work()
                _uiState.update { it.copy(isBusy = false) }
            } catch (e: SyncException) {
                _uiState.update { it.copy(isBusy = false, error = e.message) }
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                // Its text may quote the server's address, or what was in a code
                Log.w(TAG, "Sync failed: ${e.javaClass.name}")
                _uiState.update { it.copy(isBusy = false, error = "That didn't work on this device.") }
            }
        }
    }

    private fun addressOf(typed: String): String = SyncAddress.normalize(typed) ?: throw SyncException(
        "Type the server's address, such as sync.example.com. Only a server in your own network can do without https."
    )

    /** Turns sync on for the first device: [serverKey] is the server's SYNC_KEY. */
    fun setUp(typedAddress: String, serverKey: String, deviceName: String) = doing {
        val address = addressOf(typedAddress)
        val key = serverKey.trim()
        if (key.isEmpty() || key.any { it !in ' '..'~' }) throw SyncException("Type the server's key.")
        val keys = SyncKeys(key, SyncCrypto.newSecret())
        turnOn(address, keys, deviceName)
    }

    /** Adds this device to the others with a [code] one of them shows. */
    fun join(typedAddress: String, code: String, deviceName: String) = doing {
        val address = addressOf(typedAddress)
        val pairing = withContext(worker) { PairingCode.of(code) }
            ?: throw SyncException("That isn't a whole code. It has 12 letters and numbers.")
        val sealed = serverAt(address, null).takePairing(pairing.slot)
            ?: throw SyncException("The server doesn't know that code. Codes work once, for ten minutes.")
        val keys = pairing.open(sealed)?.let(SyncKeys::decode) ?: throw SyncException("That code doesn't fit.")
        turnOn(address, keys, deviceName)
    }

    private suspend fun turnOn(address: String, keys: SyncKeys, deviceName: String) {
        if (session != null) return
        val name = deviceName.trim().take(DeviceDocument.MAX_NAME).ifEmpty { defaultDeviceName }
        val new = sessionOf(SyncConfig(address, newId(), name), keys)
        // The key and the server are tried before anything is kept
        new.server.changes(new.room.name, 0, 0, 0)
        if (isOver) return
        withContext(worker) {
            // First, so that records of an earlier sync are never taken for this one's
            store.saveMemory(SyncMemory())
            store.flush()
            secrets.put(SECRET, keys.encode())
            store.saveConfig(new.config)
        }
        startOver()
        remember(SyncMemory())
        session = new
        show(new.config)
        runWhileShown()
    }

    private fun startOver() {
        running?.cancel()
        running = null
        deviceDocs.clear()
        bookmarkDocs.clear()
        sentTexts.clear()
        since = 0
        serverDocs.clear()
        sentWithoutTabs = null
        kindDocs.turnTo(emptyMap(), room = null)
    }

    /**
     * The documents a device may have on the server, in the order they are to be deleted: it is
     * listed on the others, to be removed there, until all the rest is gone.
     */
    private fun docsOf(deviceId: String): Collection<String> {
        val kinds = listOf(SyncDocs.BOOKMARKS) + kinds.map { it.name } + SyncDocs.DEVICE
        // And those of a later version
        val others = serverDocs.filter { SyncDocs.deviceOf(it) == deviceId && SyncDocs.kindOf(it) !in kinds }
        return others + kinds.map { SyncDocs.name(deviceId, it) }
    }

    private suspend fun deleteAll(docs: Collection<String>, from: Session) =
        docs.forEach { from.server.delete(from.room.name, it) }

    /** Asks whether to turn sync off. */
    fun askToTurnOff() = doing {
        val current = session
        // Right after a start it isn't known yet what the server has of this device
        val isUnsure = current != null && since == 0L && !canHearNews(current)
        val lost = current?.let {
            val own = it.config.deviceId
            val mayBeThere = if (isUnsure) it.config.rounds.keys.map { kind -> SyncDocs.name(own, kind) } else emptyList()
            kindDocs.notAllHere(own, isOwn = true, serverDocs + mayBeThere)
        }
        _uiState.update { if (it.isOn) it.copy(question = SyncQuestion.TurnOff(lost.orEmpty(), isUnsure)) else it }
    }

    private suspend fun canHearNews(current: Session): Boolean = try {
        withTimeoutOrNull(ASK_MS) { hearNews(current) } != null
    } catch (_: SyncException) {
        false
    }

    /** Removes a device that is no longer used, but asks first if this one doesn't have all that it synced. */
    fun askToRemove(deviceId: String) = doing {
        val current = session ?: return@doing
        // What it sent last may not have been heard here yet
        hearNews(current)
        val device = _uiState.value.devices.firstOrNull { it.id == deviceId }
        if (device == null || session !== current) return@doing
        val bookmarks = SyncDocs.name(deviceId, SyncDocs.BOOKMARKS)
        val hasBookmarks = current.config.syncBookmarks && memory.records != null && bookmarks in bookmarkDocs
        val lost = kindDocs.notAllHere(deviceId, isOwn = false, serverDocs.toSet()) +
            if (bookmarks in serverDocs && !hasBookmarks) setOf(SyncDocs.BOOKMARKS) else emptySet()
        if (lost.isEmpty()) remove(deviceId, current)
        else _uiState.update { it.copy(question = SyncQuestion.Remove(device, lost)) }
    }

    fun answer(isYes: Boolean) {
        val question = _uiState.value.question ?: return
        _uiState.update { it.copy(question = null) }
        if (isYes) when (question) {
            is SyncQuestion.TurnOff -> turnOff()
            is SyncQuestion.Remove -> removeDevice(question.device.id)
        }
    }

    /** Turns sync off here and takes this device's documents off the server. What it has stays. */
    fun turnOff() = doing {
        val old = session
        val config = old?.config
        val docs = old?.let { docsOf(it.config.deviceId) }.orEmpty()
        closePairing()
        session = null
        startOver()
        memory = SyncMemory()
        save()
        withContext(worker) {
            store.saveConfig(null)
            secrets.remove(SECRET)
        }
        _uiState.value = SyncUiState(isBusy = true, deviceName = config?.deviceName ?: defaultDeviceName)
        if (old != null) {
            try {
                // After a send under way, which would put them back
                sending.withLock { deleteAll(docs, old) }
            } catch (_: SyncException) {
                throw SyncException("Sync is off. The server couldn't be reached, so your other devices still list this one: remove it there.")
            }
        }
    }

    /** Takes a device that is no longer used off the server. One that still syncs comes back. */
    fun removeDevice(deviceId: String) = doing { session?.let { remove(deviceId, it) } }

    private suspend fun remove(deviceId: String, current: Session) {
        deleteAll(docsOf(deviceId), current)
        deviceDocs.keys.removeAll { SyncDocs.deviceOf(it) == deviceId }
        showDevices()
    }

    fun setSyncBookmarks(on: Boolean) = change { it.copy(syncBookmarks = on) }

    fun setShareTabs(on: Boolean) = change { it.copy(shareTabs = on) }

    /** Turns the [SyncedKind] of that [name] on or off on this device. */
    fun setSynced(name: String, on: Boolean) {
        if (!on || name !in secretKinds) return turn(name, on)
        // Without one, whoever holds the device could do it
        if (lock?.isSet != true) return _uiState.update { it.copy(needsScreenLock = true) }
        unlocked("Sync your passwords") {
            // It may have been shown while there was no screen lock, and whoever has it would get them now
            closePairing()
            turn(name, true)
        }
    }

    /**
     * Does [action] once the screen lock is open. Android's question names the server: whoever holds
     * the device can turn sync off and join it to devices of their own without the lock, and the
     * user should see where their passwords would go.
     */
    private fun unlocked(title: String, action: () -> Unit) {
        val asked = session ?: return
        lock?.ask(title, detail = "Sync server: ${asked.config.address.substringAfter("://")}") { isOpen ->
            // Not for another room than the one that was named
            if (isOpen && session?.room === asked.room) action()
        }
    }

    private fun turn(name: String, on: Boolean) = change { config ->
        when {
            on == name in config.rounds -> config
            on -> config.copy(rounds = config.rounds + (name to SyncRound(newId())))
            else -> config.copy(rounds = config.rounds - name)
        }
    }

    private fun change(edit: (SyncConfig) -> SyncConfig) {
        val old = session ?: return
        val config = edit(old.config)
        // Bookmarks deleted here meanwhile are not to be deleted elsewhere when it is turned on again
        if (config.syncBookmarks != old.config.syncBookmarks) remember(memory.copy(records = null))
        running?.cancel()
        running = null
        sentWithoutTabs = null
        session = Session(config, old.server, old.room, old.keys, old.documents)
        if (kindDocs.turnTo(config.rounds, old.room)) since = 0
        store.saveConfig(config)
        show(config)
        runWhileShown()
    }

    fun syncNow() {
        if (session == null) return
        // Nor is the user to wait for what is only sent so often
        kindDocs.sentAt = emptyMap()
        running?.cancel()
        running = null
        runWhileShown()
    }

    /** Sends [url] to the device [deviceId], which opens it in a tab when RemBrowse is next in front there. */
    fun sendPage(deviceId: String, url: String, title: String) {
        val current = session ?: return
        val page = syncedPage(url, title) ?: return
        val device = _uiState.value.devices.firstOrNull { it.id == deviceId } ?: return
        val now = clock()
        val kept = memory.sent.filter { it.at > now - KEEP_SENT_MS }
        if (kept.size >= MAX_SENT) {
            say("Not sent: $MAX_SENT pages are still waiting to be opened on your other devices.", isError = true)
            return
        }
        remember(memory.copy(sent = kept + SentPage(newId(), deviceId, page, now)))
        untilOver.launch {
            val works = trying { send(current) }
            if (works) say("Sent to ${device.name}")
            else say("Not sent yet. It goes to ${device.name} once the sync server answers.", isError = true)
        }
    }

    fun dismissScreenLockNote() = _uiState.update { it.copy(needsScreenLock = false) }

    /**
     * Shows a code for a new device, which gets all that is synced. So it takes the screen lock, and
     * not only while there are passwords in it: whoever has this device in hand could remove the ones
     * that sync them, add their own, and get the passwords as soon as one of those is back.
     */
    fun showPairingCode() {
        if (lock?.isSet == true) return unlockedForCode { doing { offerPairing(isLocked = true) } }
        doing {
            val current = session ?: return@doing
            // Any device's will do, and one may have turned them on just now
            val docs = current.server.changes(current.room.name, since, serverDocs.size, 0).ids
            val isSecret = secretKinds.any { it in current.config.rounds } || docs.any { SyncDocs.kindOf(it) in secretKinds }
            if (isSecret) _uiState.update { it.copy(needsScreenLock = true) } else offerPairing(isLocked = false)
        }
    }

    /** Shows the code that is hidden ([SyncUiState.isCodeHidden]). */
    fun showHiddenCode() {
        // Taken off since the code was made
        if (lock?.isSet != true) return _uiState.update { it.copy(needsScreenLock = true) }
        unlockedForCode(::showOffer)
    }

    private fun unlockedForCode(show: () -> Unit) = unlocked("Add a device") {
        // Another page may be in its place by now, one from another app say
        unlockedAt = elapsedMillis().takeIf { !isWindowSmall && browser.uiState.value.showsSyncSettings() }
        show()
    }

    /** Has the server keep a code for a new device, and shows it for as long. */
    private suspend fun offerPairing(isLocked: Boolean) {
        val current = session ?: return
        closePairing()
        val code = PairingCode.make()
        val pairing = withContext(worker) { PairingCode.of(code)!! }
        current.server.offerPairing(pairing.slot, pairing.seal(current.keys.encode()))
        if (session !== current) return
        offer = Offer(code, isLocked, elapsedMillis()) { current.server.withdrawPairing(pairing.slot) }
        showOffer()
        pairingJob = scope.launch {
            delay(PAIRING_MS)
            closePairing()
        }
    }

    /** The code is no longer needed. */
    fun closePairing() {
        val old = offer ?: return
        offer = null
        showOffer()
        // Should it not reach the server, that forgets the code by itself after ten minutes
        scope.launch {
            try {
                old.withdraw()
            } catch (_: SyncException) {
            }
        }
        pairingJob?.cancel()
        pairingJob = null
    }

    /** Shows whether there is a code, and the code itself to whoever may see it. */
    private fun showOffer() {
        val offer = offer
        val isSeen = offer != null && (!offer.isLocked || isShown && unlockedAt != null)
        _uiState.update {
            it.copy(pairingCode = offer?.code?.takeIf { isSeen }, isCodeHidden = offer != null && !isSeen && !isWindowSmall)
        }
    }

    /**
     * Whoever comes back has to open the screen lock again to see the code. It can be used as before:
     * a screen may go dark while the user types it on the other device.
     */
    private fun hideCode() {
        unlockedAt = null
        showOffer()
    }

    /** The window is back on the screen. */
    private fun backToCode() {
        val now = elapsedMillis()
        // Where Android's lock covered the window, it was opened a moment ago; otherwise the user has been somewhere else since
        if (unlockedAt?.let { now - it > BACK_FROM_LOCK_MS } == true) unlockedAt = null
        // [pairingJob] doesn't get on while the device sleeps
        if (offer?.let { now - it.madeAt >= PAIRING_MS } == true) closePairing() else showOffer()
    }

    /** The window shrinks to a video, or is back from that. */
    fun setWindowSmall(small: Boolean) {
        isWindowSmall = small
        if (small) hideCode() else showOffer()
    }

    /** Whether a pane has Settings → Sync, where the code is. */
    private fun BrowserUiState.showsSyncSettings(): Boolean =
        paneTabIds.any { id -> tabs.any { it.id == id && it.isSettingsPage && SettingsSection.fromUrl(it.url) == SettingsSection.SYNC } }

    private companion object {
        /** The kinds of documents read in here; the others are the [SyncedKind]s'. */
        val OPENED_HERE = setOf(SyncDocs.DEVICE, SyncDocs.BOOKMARKS)
        const val SECRET = "sync"
        const val SEND_DELAY_MS = 3_000L
        const val TABS_GAP_MS = 15_000L
        const val WAIT_SECONDS = 45
        const val MIN_ROUND_MS = 1_000L
        const val FIRST_PAUSE_MS = 5_000L
        const val MAX_PAUSE_MS = 5 * 60_000L

        /** How long a question to the user waits for the server. */
        const val ASK_MS = 5_000L
        const val PAIRING_MS = 10 * 60_000L
        const val BACK_FROM_LOCK_MS = 3_000L
        const val MAX_SENT = 50
        const val MAX_OPENED = 500
        const val MAX_OPENED_AT_ONCE = 10
        const val KEEP_SENT_MS = 30L * 24 * 60 * 60 * 1000
    }
}
