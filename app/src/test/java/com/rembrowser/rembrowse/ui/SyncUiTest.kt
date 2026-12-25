package com.rembrowser.rembrowse.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rembrowser.rembrowse.data.InMemorySecretStore
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
import com.rembrowser.rembrowse.fakes.FakeReadingListStore
import com.rembrowser.rembrowse.fakes.FakeSyncServer
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.SettingsSection
import com.rembrowser.rembrowse.sync.DeviceDocument
import com.rembrowser.rembrowse.sync.HistorySync
import com.rembrowser.rembrowse.sync.InMemorySyncStore
import com.rembrowser.rembrowse.sync.ReadingListSync
import com.rembrowser.rembrowse.sync.SentPage
import com.rembrowser.rembrowse.sync.SyncConfig
import com.rembrowser.rembrowse.sync.SyncException
import com.rembrowser.rembrowse.sync.SyncKeys
import com.rembrowser.rembrowse.sync.SyncRoom
import com.rembrowser.rembrowse.sync.SyncedPage
import com.rembrowser.rembrowse.ui.components.LocalSiteIconsEnabled
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import com.rembrowser.rembrowse.viewmodel.DownloadsViewModel
import com.rembrowser.rembrowse.viewmodel.ExtensionsViewModel
import com.rembrowser.rembrowse.viewmodel.ReadingListViewModel
import com.rembrowser.rembrowse.viewmodel.SyncViewModel
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.json.JSONObject
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Settings → Sync and sending pages, with the pictures of it when `-Prembrowse.screenshots` asks for them. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h720dp-port-xhdpi")
class SyncUiTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val server = FakeSyncServer()
    private val secret = ByteArray(32) { 7 }
    private val engine = FakeBrowserEngine()
    private lateinit var browser: BrowserViewModel
    private lateinit var sync: SyncViewModel
    private val readingList = ReadingListViewModel(FakeReadingListStore())

    @After
    fun tearDown() = uiScope.cancel()

    private fun launch(on: Boolean, dark: Boolean = false) {
        browser = BrowserViewModel(
            engine,
            FakeBrowserStateRepository(PersistedBrowserState(
                tabs = listOf(BrowserTab(id = "t", url = "https://en.wikipedia.org/wiki/Tide", title = "Tide")), paneTabIds = listOf("t")
            ))
        )
        val room = SyncRoom(secret)
        if (on) {
            val phone = DeviceDocument("Pixel 9", isPhone = true, at = System.currentTimeMillis() - 60_000, tabs = List(7) {
                SyncedPage("https://site$it.example/page", listOf("Tide tables for the coming week, with charts and times", "News")[it % 2] + " $it")
            })
            server.docs["${room.name}/aaaaaaaaaaaaaaaa-device"] = 50L to room.seal("aaaaaaaaaaaaaaaa-device", phone.toJson().toString())
        }
        sync = SyncViewModel(
            browser,
            InMemorySyncStore(if (on) SyncConfig("https://sync.example.com", "bbbbbbbbbbbbbbbb", "Googlebook") else null),
            InMemorySecretStore().apply { put("sync", SyncKeys(FakeSyncServer.KEY, secret).encode()) },
            { _, key -> server.at(key) }, uiScope, isPhone = false, defaultDeviceName = "Googlebook", worker = Dispatchers.Unconfined,
            kinds = listOf(
                ReadingListSync(readingList.content, readingList::applySynced, worker = Dispatchers.Unconfined),
                HistorySync(browser, worker = Dispatchers.Unconfined)
            )
        )
        composeRule.runOnUiThread { sync.setWindowShown(true) }
        composeRule.setContent {
            CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
                RemBrowseTheme(darkTheme = dark) {
                    RemBrowseScreen(
                        browserViewModel = browser,
                        extensionsViewModel = ExtensionsViewModel(FakeExtensionManager(), FakeAmoApiClient(), uiScope),
                        downloadsViewModel = DownloadsViewModel(
                            storage = FakeDownloadStorage(), history = FakeDownloadHistoryStore(), scope = uiScope, ioDispatcher = Dispatchers.Unconfined
                        ),
                        versionName = "0.17.0",
                        onPickLocalXpi = {},
                        syncViewModel = sync,
                        paneViewport = { tab, modifier ->
                            Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerLowest)) { Text(tab.displayTitle) }
                        },
                        extensionPopupContent = { Box(it) }
                    )
                }
            }
        }
        settle()
    }

    private fun settle(seconds: Long = 5) {
        composeRule.waitForIdle()
        ShadowLooper.idleMainLooper(seconds, TimeUnit.SECONDS)
        composeRule.waitForIdle()
    }

    private fun openSettings() {
        composeRule.runOnUiThread { browser.openSettings(SettingsSection.SYNC) }
        settle(1)
    }

    private fun picture(name: String) {
        val dir = System.getProperty("rembrowse.screenshots")?.let(::File) ?: return
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(dir.apply { mkdirs() }, "sync-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun syncIsTurnedOnWithAnAddressAndAKey() {
        launch(on = false)
        openSettings()
        composeRule.onNodeWithTag("sync_turn_on").assertIsNotEnabled()
        composeRule.onNodeWithTag("sync_address").performScrollTo().performTextInput("sync.example.com")
        composeRule.onNodeWithTag("sync_key").performScrollTo().performTextInput("wrong")
        picture("setup")
        composeRule.onNodeWithTag("sync_turn_on").performScrollTo().assertIsEnabled().performClick()
        settle()
        composeRule.onNodeWithText("The sync server didn't accept the key.").performScrollTo()
        picture("setup-error")
        composeRule.runOnUiThread { sync.setUp("sync.example.com", FakeSyncServer.KEY, "Laptop") }
        settle()
        composeRule.onNodeWithText("This device: Laptop").assertExists()
        assertEquals(2, server.docs.size)
    }

    @Test
    fun aDeviceIsAddedWithACode() {
        launch(on = false, dark = true)
        openSettings()
        composeRule.onNodeWithTag("sync_start_add").performScrollTo().performClick()
        composeRule.onNodeWithTag("sync_code").performScrollTo().assertExists()
        picture("join-dark")
        composeRule.onNodeWithTag("sync_http_warning").assertDoesNotExist()
        composeRule.onNodeWithTag("sync_address").performScrollTo().performTextInput("192.168.1.5:8475")
        composeRule.onNodeWithTag("sync_http_warning").performScrollTo()
        picture("http-dark")
    }

    @Test
    fun theOtherDevicesPagesAreListedAndOpen() {
        launch(on = true)
        openSettings()
        picture("on")
        composeRule.onNodeWithText("Pixel 9").performScrollTo()
        assertEquals(5, composeRule.onAllNodesWithTag("sync_tab").fetchSemanticsNodes().size)
        composeRule.onNodeWithTag("sync_show_all").performScrollTo().performClick()
        settle(1)
        assertEquals(7, composeRule.onAllNodesWithTag("sync_tab").fetchSemanticsNodes().size)
        picture("devices")
        composeRule.onNodeWithText("News 1").performScrollTo().performClick()
        settle(1)
        assertTrue(browser.uiState.value.activeTab!!.url == "https://site1.example/page")
    }

    @Test
    fun beforeASyncedHistoryIsCleared_itSaysWhereElseItGoes() {
        launch(on = true)
        composeRule.runOnUiThread { engine.sessions.getValue("t").simulatePageLoad("https://example.com/", "Example") }
        fun question(ends: String) {
            composeRule.runOnUiThread { browser.openSettings(SettingsSection.HISTORY) }
            settle(1)
            composeRule.onNodeWithTag("history_clear").performClick()
            composeRule.onNodeWithText("The 1 page in your history will be removed$ends This can't be undone.").assertExists()
        }
        question(ends = ".")
        composeRule.onNodeWithText("Cancel").performClick()

        openSettings()
        composeRule.onNodeWithTag("sync_history").performScrollTo().assertIsOff().performClick()
        settle()
        question(ends = ", here and on the devices you sync it with.")
        picture("clear-history")
        composeRule.onNodeWithText("Clear").performClick()
        settle(1)
        assertTrue(browser.history.value.isEmpty())
        assertTrue(browser.historyRemovals.marks.value.clearedAt > 0)
    }

    @Test
    fun eachKindIsTurnedOnByItself_andSaysWhatIsWrongWithIt() {
        readingList.add("https://en.wikipedia.org/wiki/Tide", "Tide")
        launch(on = true)
        openSettings()
        val row = composeRule.onNodeWithTag("sync_readinglist")
        row.performScrollTo().assertIsOff()
        composeRule.onNodeWithTag("sync_bookmarks").assertIsOn()
        assertTrue(server.docs.keys.none { it.endsWith("-readinglist") })
        picture("kinds")

        row.performClick()
        settle()
        row.assertIsOn()
        assertTrue(server.docs.keys.any { it.endsWith("/bbbbbbbbbbbbbbbb-readinglist") })

        server.refuses = { if (it.endsWith("-readinglist")) SyncException("There is more to sync than the server takes.") else null }
        composeRule.runOnUiThread { readingList.add("https://example.com/", "Example") }
        settle()
        composeRule.onNodeWithText("Not synced: There is more to sync than the server takes.").assertExists()
        picture("kinds-problem")

        row.performClick()
        settle()
        row.assertIsOff()
        assertTrue(server.docs.keys.none { it.endsWith("-readinglist") })
        assertEquals(2, readingList.entries.value.size)
    }

    @Test
    fun aCodeIsShownForAnotherDevice() {
        launch(on = true)
        openSettings()
        composeRule.onNodeWithTag("sync_add_device").performScrollTo().performClick()
        settle(1)
        composeRule.onNodeWithTag("sync_pairing_code").assertExists()
        assertEquals(1, server.pairs.size)
        composeRule.onNodeWithText("Done").performClick()
        settle(1)
        composeRule.onNodeWithTag("sync_pairing_code").assertDoesNotExist()
        assertTrue(server.pairs.isEmpty())
    }

    @Test
    fun thePageInFrontIsSentFromTheMoreMenu() {
        launch(on = true)
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_page_tools").performScrollTo().performClick()
        composeRule.onNodeWithTag("menu_send_to_device").performScrollTo()
        picture("menu")
        composeRule.onNodeWithTag("menu_send_to_device").performClick()
        settle(1)
        composeRule.onNodeWithTag("send_to_aaaaaaaaaaaaaaaa").performClick()
        settle()
        val sent = server.docs.entries.first { "bbbb" in it.key && it.key.endsWith("-device") }
        val json = JSONObject(SyncRoom(secret).open("bbbbbbbbbbbbbbbb-device", sent.value.second)!!)
        assertEquals("https://en.wikipedia.org/wiki/Tide", DeviceDocument.fromJson(json).sent.single().page.url)
    }

    @Test
    fun aPageThatArrivesIsShownFromItsNotice() {
        launch(on = true)
        val room = SyncRoom(secret)
        val phone = DeviceDocument("Pixel 9", isPhone = true, at = 1, sent = listOf(
            SentPage("s1", "bbbbbbbbbbbbbbbb", SyncedPage("https://sent.example/", "Sent page"), System.currentTimeMillis())
        ))
        server.docs["${room.name}/aaaaaaaaaaaaaaaa-device"] = 900L to room.seal("aaaaaaaaaaaaaaaa-device", phone.toJson().toString())
        composeRule.runOnUiThread { sync.syncNow() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("From Pixel 9: Sent page").assertExists()
        assertEquals("https://en.wikipedia.org/wiki/Tide", browser.uiState.value.activeTab!!.url)
        picture("notice")
        composeRule.onNodeWithTag("sync_notice_show").performClick()
        composeRule.waitForIdle()
        assertEquals("https://sent.example/", browser.uiState.value.activeTab!!.url)
        composeRule.onNodeWithTag("sync_notice").assertDoesNotExist()
    }

    @Test
    fun withoutOtherDevicesTheMenuIsAsBefore() {
        launch(on = false)
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_other_devices").assertDoesNotExist()
        composeRule.onNodeWithTag("menu_page_tools").performScrollTo().performClick()
        composeRule.onNodeWithTag("menu_send_to_device").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun onALaptop() {
        launch(on = true, dark = true)
        openSettings()
        composeRule.onNodeWithTag("sync_now").assertExists()
        picture("laptop-dark")
    }
}
