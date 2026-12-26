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
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rembrowser.rembrowse.data.FakePasswordKey
import com.rembrowser.rembrowse.data.InMemorySecretStore
import com.rembrowser.rembrowse.data.PasswordFiles
import com.rembrowser.rembrowse.data.PasswordStore
import com.rembrowser.rembrowse.data.value
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
import com.rembrowser.rembrowse.fakes.FakePagePasswords
import com.rembrowser.rembrowse.fakes.FakeReadingListStore
import com.rembrowser.rembrowse.fakes.FakeSyncServer
import com.rembrowser.rembrowse.fakes.InMemoryPasswordSettingsStore
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.LoginWithPassword
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.SettingsSection
import com.rembrowser.rembrowse.sync.DeviceDocument
import com.rembrowser.rembrowse.sync.HistorySync
import com.rembrowser.rembrowse.sync.InMemorySyncStore
import com.rembrowser.rembrowse.sync.PasswordSync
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
import com.rembrowser.rembrowse.viewmodel.FakePasswordClipboard
import com.rembrowser.rembrowse.viewmodel.FakeScreenLock
import com.rembrowser.rembrowse.viewmodel.PasswordsViewModel
import com.rembrowser.rembrowse.viewmodel.ReadingListViewModel
import com.rembrowser.rembrowse.viewmodel.SavedPasswordsViewModel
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
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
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

    @get:Rule
    val folder = TemporaryFolder()

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val server = FakeSyncServer()
    private val secret = ByteArray(32) { 7 }
    private val engine = FakeBrowserEngine()
    private lateinit var browser: BrowserViewModel
    private lateinit var sync: SyncViewModel
    private val readingList = ReadingListViewModel(FakeReadingListStore())
    private val passwords by lazy { PasswordStore(folder.root, FakePasswordKey()) }
    private val lock = FakeScreenLock()
    private val chrome = BrowserChromeState()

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
                ReadingListSync(readingList, worker = Dispatchers.Unconfined),
                HistorySync(browser, worker = Dispatchers.Unconfined),
                PasswordSync(passwords, worker = Dispatchers.Unconfined)
            ),
            lock = lock
        )
        val savedPasswords = SavedPasswordsViewModel(
            passwords, lock, FakePasswordClipboard(), PasswordFiles(composeRule.activity.contentResolver), uiScope, Dispatchers.Unconfined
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
                        passwordsViewModel = PasswordsViewModel(
                            FakePagePasswords(), passwords, InMemoryPasswordSettingsStore(), uiScope, Dispatchers.Unconfined
                        ),
                        savedPasswordsViewModel = savedPasswords,
                        chrome = chrome,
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
    fun passwordsTakeTheScreenLock_andSettingsSaysWhereTheyAre() {
        passwords.save(LoginWithPassword("https://shop.example", "alice", "hunter2")).value()
        launch(on = true)
        fun answerLock(isOpen: Boolean) {
            composeRule.runOnUiThread { lock.answer(isOpen) }
            settle()
        }
        openSettings()
        val row = composeRule.onNodeWithTag("sync_passwords")
        lock.isSet = false
        row.performScrollTo().assertIsOff().performClick()
        composeRule.onNodeWithText("Set up a screen lock first").assertExists()
        picture("passwords-no-lock")
        composeRule.onNodeWithText("OK").performClick()
        composeRule.onNodeWithText("Set up a screen lock first").assertDoesNotExist()

        lock.isSet = true
        row.performClick()
        answerLock(isOpen = false)
        row.assertIsOff()
        assertTrue(server.docs.keys.none { it.endsWith("-passwords") })
        row.performClick()
        answerLock(isOpen = true)
        row.assertIsOn()
        assertTrue(server.docs.keys.any { it.endsWith("/bbbbbbbbbbbbbbbb-passwords") })
        picture("passwords")

        composeRule.onNodeWithTag("sync_add_device").performScrollTo().performClick()
        settle(1)
        composeRule.onNodeWithTag("sync_pairing_code").assertDoesNotExist()
        answerLock(isOpen = true)
        composeRule.onNodeWithTag("sync_pairing_code").assertExists()
        composeRule.onNodeWithText("your passwords too", substring = true).assertExists()
        picture("passwords-code")
        composeRule.onNodeWithText("Done").performClick()

        composeRule.runOnUiThread { browser.openSettings(SettingsSection.PASSWORDS) }
        settle(1)
        composeRule.onNodeWithText("here and on the devices you sync them with", substring = true).performScrollTo()
        picture("passwords-settings")
        composeRule.onNodeWithTag("password_login_0").performScrollTo().performClick()
        composeRule.onNodeWithTag("password_delete").performClick()
        composeRule.onNodeWithText("It is also deleted on the devices you sync your passwords with.", substring = true).assertExists()
        picture("passwords-delete")
    }

    @Test
    fun beforeWhatMayBeTheOnlyCopyIsDeleted_itAsks() {
        launch(on = true)
        val phones = "${SyncRoom(secret).name}/aaaaaaaaaaaaaaaa"
        openSettings()
        composeRule.onNodeWithTag("sync_turn_off").performScrollTo().performClick()
        settle(1)
        composeRule.onNodeWithText("This device stops syncing and its data is deleted from the server. What you have on it stays.").assertExists()
        picture("turn-off")
        composeRule.onNodeWithTag("sync_question_cancel").performClick()
        settle(1)
        composeRule.onNodeWithText("This device: Googlebook").assertExists()

        // The phone syncs what this device doesn't
        server.docs["$phones-passwords"] = 901L to byteArrayOf(1)
        server.docs["$phones-readinglist"] = 902L to byteArrayOf(1)
        composeRule.runOnUiThread { sync.syncNow() }
        settle()
        fun remove() {
            composeRule.onNodeWithContentDescription("Remove Pixel 9").performScrollTo().performClick()
            settle(1)
        }
        remove()
        composeRule.onNodeWithText("Remove Pixel 9?").assertExists()
        composeRule.onNodeWithText("everything Pixel 9 has synced: reading list, passwords.", substring = true).assertExists()
        picture("remove")
        composeRule.onNodeWithTag("sync_question_cancel").performClick()
        settle()
        assertEquals(3, server.docs.keys.count { it.startsWith(phones) })
        remove()
        composeRule.onNodeWithTag("sync_question_confirm").performClick()
        settle()
        assertTrue(server.docs.keys.none { it.startsWith(phones) })
        composeRule.onNodeWithTag("sync_question").assertDoesNotExist()
        composeRule.onNodeWithText("Pixel 9").assertDoesNotExist()
    }

    @Test
    fun withoutTheServer_turningOffSaysThatItCannotTell() {
        server.isDown = true
        launch(on = true)
        openSettings()
        composeRule.onNodeWithTag("sync_turn_off").performScrollTo().performClick()
        settle(1)
        composeRule.onNodeWithText("RemBrowse can't reach the server to see whether it has anything", substring = true).assertExists()
        picture("turn-off-unsure")
        composeRule.onNodeWithTag("sync_question_confirm").performClick()
        settle()
        composeRule.onNodeWithText("Sync is off. The server couldn't be reached", substring = true).assertExists()
    }

    @Test
    fun aCodeIsShownForAnotherDevice() {
        launch(on = true)
        openSettings()
        composeRule.onNodeWithTag("sync_add_device").performScrollTo().performClick()
        settle(1)
        composeRule.onNodeWithTag("sync_pairing_code").assertDoesNotExist()
        composeRule.runOnUiThread { lock.answer(true) }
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
        sendAPageFromThePhone()
        assertEquals("https://en.wikipedia.org/wiki/Tide", browser.uiState.value.activeTab!!.url)
        picture("notice")
        composeRule.runOnUiThread {
            chrome.showTabSwitcher = true
            chrome.pageToSend = SyncedPage("https://en.wikipedia.org/wiki/Tide", "Tide")
        }
        composeRule.onNodeWithTag("tab_switcher").assertExists()
        composeRule.onNodeWithTag("sync_notice_show").performClick()
        composeRule.waitForIdle()
        assertEquals("https://sent.example/", browser.uiState.value.activeTab!!.url)
        composeRule.onNodeWithTag("sync_notice").assertDoesNotExist()
        composeRule.onNodeWithTag("tab_switcher").assertDoesNotExist()
        assertNull("Nor is anything open that would lie over it", chrome.pageToSend)
    }

    private fun sendAPageFromThePhone() {
        val room = SyncRoom(secret)
        val phone = DeviceDocument("Pixel 9", isPhone = true, at = 1, sent = listOf(
            SentPage("s1", "bbbbbbbbbbbbbbbb", SyncedPage("https://sent.example/", "Sent page"), System.currentTimeMillis())
        ))
        server.docs["${room.name}/aaaaaaaaaaaaaaaa-device"] = 900L to room.seal("aaaaaaaaaaaaaaaa-device", phone.toJson().toString())
        composeRule.runOnUiThread { sync.syncNow() }
        composeRule.waitForIdle()
        composeRule.onNodeWithText("From Pixel 9: Sent page").assertExists()
    }

    /** There is nothing to make way for then. */
    @Test
    fun theNoticeOfAPageClosedSince_leavesWhatIsOpenAsItIs() {
        launch(on = true)
        sendAPageFromThePhone()
        composeRule.runOnUiThread {
            browser.closeTab(browser.uiState.value.tabs.single { it.url == "https://sent.example/" }.id)
            chrome.showTabSwitcher = true
        }
        composeRule.onNodeWithTag("sync_notice_show").performClick()
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("sync_notice").assertDoesNotExist()
        composeRule.onNodeWithTag("tab_switcher").assertExists()
        assertEquals("https://en.wikipedia.org/wiki/Tide", browser.uiState.value.activeTab!!.url)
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
