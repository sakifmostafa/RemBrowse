package com.rembrowser.rembrowse.fakes

import com.rembrowser.rembrowse.data.InMemorySecretStore
import com.rembrowser.rembrowse.model.BookmarkItem
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.BrowserUiState
import com.rembrowser.rembrowse.model.PaneNode
import com.rembrowser.rembrowse.model.SettingsSection
import com.rembrowser.rembrowse.model.SplitOrientation
import com.rembrowser.rembrowse.sync.BookmarkShelfContent
import com.rembrowser.rembrowse.sync.InMemorySyncStore
import com.rembrowser.rembrowse.sync.SyncedKind
import com.rembrowser.rembrowse.viewmodel.FakeScreenLock
import com.rembrowser.rembrowse.viewmodel.ScreenLock
import com.rembrowser.rembrowse.viewmodel.SyncViewModel
import com.rembrowser.rembrowse.viewmodel.SyncedBrowser
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceTimeBy
import kotlinx.coroutines.test.runCurrent

/** As much of a browser as sync needs: bookmarks, and Settings → Sync on screen. */
class FakeSyncedBrowser : SyncedBrowser {
    override val uiState = MutableStateFlow(BrowserUiState().showing(SettingsSection.SYNC.url))

    /** Has a pane for each of these addresses. */
    fun show(vararg urls: String) = uiState.update { it.showing(*urls) }

    private fun BrowserUiState.showing(vararg urls: String): BrowserUiState {
        val shown = urls.mapIndexed { pane, url -> BrowserTab(id = "pane-$pane", url = url, title = "T") }
        val panes = shown.map<BrowserTab, PaneNode> { PaneNode.Leaf(it.id) }
        return copy(tabs = shown, layout = panes.reduce { left, right -> PaneNode.Split(SplitOrientation.ROW, 0.5f, left, right) })
    }

    override fun applySyncedBookmarks(content: BookmarkShelfContent) =
        uiState.update { it.copy(bookmarks = content.bookmarks, bookmarkFolders = content.folders) }
    override fun openSentPage(url: String) = "tab-$url"
    override fun flushSaved() = Unit

    fun bookmark(name: String) =
        uiState.update { it.copy(bookmarks = it.bookmarks + BookmarkItem("id-$name", name, "https://$name.example/", 1)) }
    val bookmarks get() = uiState.value.bookmarks.map { it.title }.toSet()
}

/** A person's devices around one server, for tests of what each can turn on beside the bookmarks. */
@OptIn(ExperimentalCoroutinesApi::class)
class SyncedDevices(private val test: TestScope) {
    val server = FakeSyncServer()
    private val all = mutableListOf<Device>()

    /** [kinds] is asked at each start, and is to load anew what the device has saved. */
    inner class Device(
        val name: String,
        private val clockAhead: Long = 0,
        private val lock: ScreenLock? = null,
        private val kinds: Device.() -> List<SyncedKind> = { emptyList() }
    ) {
        val browser = FakeSyncedBrowser()
        val store = InMemorySyncStore()
        val secrets = InMemorySecretStore()
        val worker: CoroutineDispatcher = StandardTestDispatcher(test.testScheduler)

        /** It is on mobile data. */
        var isMetered = false

        /** For how long the device was asleep, which no delay notices. */
        var slept = 0L
        private fun elapsed() = test.testScheduler.currentTime + slept
        fun now() = START + elapsed() + clockAhead

        var sync = start()
            private set
        val state get() = sync.uiState.value
        val id get() = store.loadConfig()!!.deviceId

        private fun start() = SyncViewModel(
            browser, store, secrets, { _, key -> server.at(key) }, test.backgroundScope, isPhone = false, defaultDeviceName = name,
            clock = ::now, worker = worker, kinds = kinds(), lock = lock, elapsedMillis = ::elapsed, isMetered = { isMetered }
        )

        /** Another window, or another start of RemBrowse. */
        fun restart(isShown: Boolean = true) {
            sync.setWindowShown(false)
            test.runCurrent()
            sync.handOver()
            sync = start()
            if (isShown) sync.setWindowShown(true)
        }

        fun turn(kind: String, on: Boolean = true) {
            sync.setSynced(kind, on)
            settle()
        }

        /** What of [kind] this device has on the server, as it lies there. */
        fun sealed(kind: String): ByteArray? = server.docs.entries.firstOrNull { it.key.endsWith("/$id-$kind") }?.value?.second

        /** Turns sync on, with the device that has it already or as the first. */
        internal fun join() {
            sync.setWindowShown(true)
            val first = all.firstOrNull { it.state.isOn }
            if (first == null) {
                sync.setUp("sync.example.com", FakeSyncServer.KEY, "")
            } else {
                first.sync.showPairingCode()
                (first.lock as? FakeScreenLock)?.takeIf { it.isSet }?.answer()
                settle(100)
                sync.join("sync.example.com", checkNotNull(first.state.pairingCode) { "${first.state.error}" }, "")
            }
            settle()
            check(state.isOn) { "${state.error}" }
            all += this
        }
    }

    /** Has these sync with each other, and with those that do already. */
    fun <T : Device> join(vararg devices: T) = devices.forEach { it.join() }

    fun settle(millis: Long = 15_000) {
        test.advanceTimeBy(millis)
        test.runCurrent()
    }

    /** The names of the documents of [kind] on the server. */
    fun docs(kind: String) = server.docs.keys.map { it.substringAfter('/') }.filter { it.substringAfter('-') == kind }

    companion object {
        /** In November 2023, so that what is a year old is in the past. */
        const val START = 1_700_000_000_000L
    }
}
