package com.rembrowser.rembrowse.ui

import android.net.Uri
import android.view.View
import android.view.WindowManager
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.data.FakePasswordKey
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
import com.rembrowser.rembrowse.fakes.InMemoryPasswordSettingsStore
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.ImportCounts
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.model.LoginWithPassword
import com.rembrowser.rembrowse.model.PermissionAnswer
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.SettingsSection
import com.rembrowser.rembrowse.model.SiteOrigins
import com.rembrowser.rembrowse.model.SitePermissionKind
import com.rembrowser.rembrowse.ui.components.LocalSiteIconsEnabled
import com.rembrowser.rembrowse.ui.components.PasswordFilePicker
import com.rembrowser.rembrowse.ui.components.PasswordSettingsSection
import com.rembrowser.rembrowse.ui.components.SavedPasswordDialogs
import com.rembrowser.rembrowse.ui.components.importText
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import com.rembrowser.rembrowse.viewmodel.DownloadsViewModel
import com.rembrowser.rembrowse.viewmodel.ExtensionsViewModel
import com.rembrowser.rembrowse.viewmodel.FakePasswordClipboard
import com.rembrowser.rembrowse.viewmodel.FakeScreenLock
import com.rembrowser.rembrowse.viewmodel.PasswordsViewModel
import com.rembrowser.rembrowse.viewmodel.SavedPasswordsViewModel
import java.io.ByteArrayInputStream
import java.security.ProviderException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowDialog

/** Settings → Passwords on a phone, alone and wired to the browser. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h720dp-port-xhdpi")
@GraphicsMode(GraphicsMode.Mode.NATIVE)
class PasswordSettingsUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val folder = TemporaryFolder()

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val key = FakePasswordKey()
    private val store by lazy { PasswordStore(folder.root, key) }
    private val pages = FakePagePasswords()
    private val lock = FakeScreenLock()
    private val clipboard = FakePasswordClipboard()
    private val picks = mutableListOf<String>()

    private val passwords by lazy {
        PasswordsViewModel(pages, store, InMemoryPasswordSettingsStore(), uiScope, Dispatchers.Unconfined)
            .apply { setAutofillApp(false) }
    }
    private val saved by lazy {
        SavedPasswordsViewModel(
            store, lock, clipboard, PasswordFiles(composeRule.activity.contentResolver), uiScope, Dispatchers.Unconfined
        )
    }

    private val shop = "https://shop.example"

    @After
    fun tearDown() = uiScope.cancel()

    private fun save(origin: String = shop, username: String = "alice", password: String = "hunter2") =
        store.save(LoginWithPassword(origin, username, password)).value()

    /** The section as each of [places] panes shows it, and its dialogs. */
    private fun show(places: Int = 1, isSynced: Boolean = false) {
        val picker = PasswordFilePicker(import = { picks += "import" }, export = { picks += "export" })
        composeRule.setContent {
            RemBrowseTheme {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    repeat(places) { PasswordSettingsSection(passwords, saved, picker, isSynced) }
                }
                SavedPasswordDialogs(saved, isSynced)
            }
        }
    }

    private fun tap(tag: String) = composeRule.onNodeWithTag(tag).performClick()

    private fun answerLock(isOpen: Boolean = true) {
        composeRule.runOnUiThread { lock.answer(isOpen) }
        composeRule.waitForIdle()
    }

    private fun says(text: String) = composeRule.onNodeWithText(text, substring = true).assertIsDisplayed()

    /** All that a screen reader, or Android's autofill, could get out of what is on screen. */
    private fun everythingSaid(): String = composeRule.onAllNodes(SemanticsMatcher("Anything") { true }, useUnmergedTree = true)
        .fetchSemanticsNodes().joinToString("\n") { node -> node.config.joinToString { (key, value) -> "${key.name}: $value" } }

    // The list

    private fun rows() = composeRule.onAllNodes(SemanticsMatcher("A login in the list") {
        it.config.getOrNull(SemanticsProperties.TestTag).orEmpty().matches(Regex("password_login_\\d+"))
    })

    @Test
    fun theList_isSearchedBySiteAndUsername() {
        save()
        save("http://192.168.1.20:8080", "admin")
        save("https://xn--zrich-kva.example", "")
        // As the engine does when it shows the page; until then it is listed in ASCII
        SiteOrigins.rememberDisplayForm("https://zürich.example/")
        show()
        rows().assertCountEquals(3)
        composeRule.onNodeWithText("zürich.example").performScrollTo().assertIsDisplayed()
        composeRule.onNodeWithText("No username").assertIsDisplayed()

        fun search(text: String, vararg found: String) {
            composeRule.onNodeWithTag("password_search").performTextReplacement(text)
            rows().assertCountEquals(found.size)
            found.forEach { composeRule.onNodeWithText(it).performScrollTo().assertIsDisplayed() }
        }
        search("ALI", "alice")
        search(" http://192 ", "http://192.168.1.20:8080")
        search("ZÜR", "zürich.example")
        search("nobody")
        says("No password matches “nobody”.")
    }

    @Test
    fun aLongList_comesFiftyAtATime() {
        val logins = List(120) { LoginWithPassword("https://site$it.example", "alice", "pw") }
        store.importLogins(logins, isTrial = false).value()
        show()
        rows().assertCountEquals(50)
        composeRule.onNodeWithText("Show more (70 left)").performScrollTo().performClick()
        rows().assertCountEquals(100)
        composeRule.onNodeWithText("Show more (20 left)").performScrollTo().performClick()
        rows().assertCountEquals(120)
        composeRule.onNodeWithTag("password_show_more").assertDoesNotExist()
    }

    @Test
    fun aSiteNeverAskedFor_canBeAskedForAgain() {
        store.setNever("https://bank.example", true).value()
        show()
        says("None yet.")
        composeRule.onNodeWithContentDescription("Ask again for bank.example").performClick()
        assertFalse(store.list().value().neverSites.contains("https://bank.example"))
        composeRule.onNodeWithText("Never asked for").assertDoesNotExist()
    }

    // One login

    @Test
    fun aPassword_isHidden_untilTheScreenLockIsOpened() {
        save()
        show()
        tap("password_login_0")
        composeRule.onNodeWithTag("password_dialog").assertIsDisplayed()
        composeRule.onNodeWithContentDescription("Password, hidden").assertIsDisplayed()
        assertFalse("hunter2" in everythingSaid())

        tap("password_show")
        assertFalse("hunter2" in everythingSaid())
        answerLock(isOpen = false)
        assertFalse("hunter2" in everythingSaid())
        tap("password_show")
        answerLock()
        says("hunter2")

        composeRule.onNodeWithContentDescription("Hide password").performClick()
        assertFalse("hunter2" in everythingSaid())
        composeRule.onNodeWithContentDescription("Show password").assertIsDisplayed()
    }

    @Test
    fun copying_takesTheLock_andSaysThatItLeaves() {
        save()
        show()
        tap("password_login_0")
        tap("password_copy")
        assertTrue(clipboard.copied.isEmpty())
        answerLock()
        assertEquals(listOf("hunter2"), clipboard.copied)
        composeRule.onNodeWithTag("password_dialog_message").assertTextContains("Copied. It leaves the clipboard after a minute.")
        assertFalse("hunter2" in everythingSaid())
    }

    @Test
    fun editing_neverHandsWhatIsTypedToAnyoneElse() {
        save()
        save(username = "bob")
        show()
        tap("password_login_0")
        tap("password_edit")
        answerLock()
        composeRule.onNodeWithTag("password_edit_dialog").assertIsDisplayed()
        assertFalse("The dialog doesn't have the saved one", "hunter2" in everythingSaid())

        composeRule.onNodeWithTag("password_edit_username").performTextReplacement("bob")
        composeRule.onNodeWithTag("password_edit_password").performTextInput("correct horse")
        assertFalse("correct horse" in everythingSaid())
        listOf("username", "password").forEach { field ->
            val config = composeRule.onNodeWithTag("password_edit_$field").fetchSemanticsNode().config
            assertEquals("", config.getOrNull(SemanticsProperties.InputText)?.text)
            assertEquals("What Compose gives to autofill", "", config.getOrNull(SemanticsProperties.FillableData)?.textValue?.toString())
            assertEquals(true, config.getOrNull(SemanticsProperties.IsSensitiveData))
        }
        tap("password_edit_save")
        composeRule.onNodeWithTag("password_edit_message").assertTextContains("Another password for this site has that username already.")
        assertFalse("correct horse" in everythingSaid())

        composeRule.onNodeWithTag("password_edit_username").performTextReplacement("alice2")
        composeRule.onNodeWithContentDescription("Show what you type").performClick()
        composeRule.onNodeWithTag("password_edit_password").assertTextContains("correct horse")
        tap("password_edit_save")
        composeRule.onNodeWithTag("password_edit_dialog").assertDoesNotExist()
        composeRule.onNodeWithTag("password_dialog_message").assertTextContains("Changes saved.")
        val changed = store.loginsFor(shop).value().single { it.username == "alice2" }
        assertEquals("correct horse", store.withPassword(changed.id).value()!!.password)
    }

    @Test
    fun anEmptyPasswordField_keepsThePassword() {
        save()
        show()
        tap("password_login_0")
        tap("password_edit")
        answerLock()
        says("Leave it empty to keep the one you have")
        composeRule.onNodeWithTag("password_edit_username").performTextReplacement("alice@example.com")
        tap("password_edit_save")
        val login = store.loginsFor(shop).value().single()
        assertEquals("alice@example.com", login.username)
        assertEquals("hunter2", store.withPassword(login.id).value()!!.password)
    }

    @Test
    fun deleting_asksFirst() {
        save()
        show()
        tap("password_login_0")
        tap("password_delete")
        tap("password_delete_dialog_cancel")
        assertEquals(1, store.list().value().logins.size)
        tap("password_delete")
        tap("password_delete_dialog_confirm")
        assertTrue(store.list().value().logins.isEmpty())
        composeRule.onNodeWithTag("password_dialog").assertDoesNotExist()
        says("None yet.")
    }

    @Test
    fun theDialogsWithAPassword_stayOutOfScreenshots_andOfAutofill() {
        fun newestWindow() = ShadowDialog.getLatestDialog().window!!
        fun isSecret() = newestWindow().attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0
        save()
        show()
        assertFalse(composeRule.activity.window.attributes.flags and WindowManager.LayoutParams.FLAG_SECURE != 0)
        tap("password_login_0")
        composeRule.waitForIdle()
        assertTrue(isSecret())
        tap("password_edit")
        answerLock()
        assertTrue(isSecret())
        assertEquals(View.IMPORTANT_FOR_AUTOFILL_NO_EXCLUDE_DESCENDANTS, newestWindow().decorView.importantForAutofill)
    }

    @Test
    fun withoutAScreenLock_itSaysThatOneIsNeeded() {
        lock.isSet = false
        save()
        show()
        tap("password_login_0")
        tap("password_show")
        composeRule.onNodeWithText("Set up a screen lock first").assertIsDisplayed()
        composeRule.onNodeWithText("OK").performClick()
        composeRule.onNodeWithText("Set up a screen lock first").assertDoesNotExist()
        assertTrue(lock.asked.isEmpty())
    }

    @Test
    fun inTwoPanes_oneDialogOpens_andOneClosingLeavesTheOther() {
        save()
        show(places = 2)
        composeRule.onAllNodesWithTag("password_login_0").assertCountEquals(2)[1].performScrollTo().performClick()
        composeRule.onAllNodesWithTag("password_dialog").assertCountEquals(1)
    }

    // Files

    @Test
    fun anExport_warnsBeforeAFileIsChosen() {
        show()
        tap("password_files")
        composeRule.onNodeWithTag("password_export").assertIsNotEnabled()
        composeRule.runOnUiThread { save() }
        composeRule.onNodeWithTag("password_export").assertIsEnabled().performClick()
        says("Anyone who can open it can read them")
        assertTrue(picks.isEmpty())
        tap("password_export_warning_confirm")
        assertEquals(listOf("export"), picks)
        composeRule.onNodeWithTag("password_export_warning").assertDoesNotExist()
    }

    @Test
    fun withoutAScreenLock_noFileIsChosenForNothing() {
        lock.isSet = false
        save()
        show()
        tap("password_files")
        tap("password_export")
        composeRule.onNodeWithTag("password_needs_screen_lock").assertIsDisplayed()
        composeRule.onNodeWithTag("password_export_warning").assertDoesNotExist()
    }

    @Test
    fun anImport_showsWhatWouldChange_beforeItDoes() {
        save()
        show()
        tap("password_files")
        tap("password_import")
        assertEquals(listOf("import"), picks)
        val file = Uri.parse("content://files/passwords.csv")
        fun choose() {
            val csv = "url,username,password\n$shop,alice,changed\nhttps://new.example,bob,secret\nftp://old.example,x,y\n"
            shadowOf(composeRule.activity.contentResolver).registerInputStream(file, ByteArrayInputStream(csv.toByteArray()))
            composeRule.runOnUiThread { saved.readImport(file) }
        }
        choose()
        listOf("New: 1.", "Changed: 1.", "RemBrowse can't tell which of the two is newer.", "Left out: 1.", "Anyone who can open the file").forEach(::says)
        assertFalse("secret" in everythingSaid())
        tap("password_import_dialog_cancel")
        assertEquals(1, store.list().value().logins.size)

        choose()
        tap("password_import_dialog_confirm")
        composeRule.onNodeWithTag("password_message")
            .assertTextContains("Added 1, changed 1. 1 left out. Now delete the file: anyone can read it.")
        assertEquals(2, store.list().value().logins.size)
    }

    @Test
    fun anImport_saysWhetherASavedPasswordMayBeNewer() {
        fun text(changed: Int, undated: Int) = importText(ImportCounts(added = 3, changed = changed, undated = undated))
        val replaces = "Changed: 2. The file's password takes the place of the saved one."
        assertTrue("$replaces\n" in text(changed = 2, undated = 0))
        assertTrue("$replaces RemBrowse can't tell which of the two is newer.\n" in text(changed = 2, undated = 2))
        assertTrue("$replaces For 1 of them, RemBrowse can't tell which of the two is newer.\n" in text(changed = 2, undated = 1))

        val goes = "What is new or changed also goes to the devices you sync your passwords with."
        assertTrue(goes in importText(ImportCounts(added = 1), isSynced = true))
        assertTrue(goes in importText(ImportCounts(changed = 1), isSynced = true))
        assertFalse(goes in importText(ImportCounts(unchanged = 1, leftOut = 1), isSynced = true))
        assertFalse(goes in importText(ImportCounts(added = 1)))
    }

    // When they can't be opened

    @Test
    fun notNow_offersToTryAgain() {
        save()
        key.failure = ProviderException("busy")
        show()
        says("Your passwords can't be opened just now.")
        key.failure = null
        tap("password_retry")
        composeRule.onNodeWithTag("password_login_0").performScrollTo().assertIsDisplayed()
    }

    @Test
    fun neverAgain_startsAgainOnlyOnceTheUserHasSaidSo() {
        save()
        key.delete()
        show()
        says("Your saved passwords can't be opened any more.")
        tap("password_start_again")
        tap("password_start_again_dialog_cancel")
        says("Your saved passwords can't be opened any more.")
        tap("password_start_again")
        tap("password_start_again_dialog_confirm")
        says("None yet.")
        assertTrue(store.list().value().logins.isEmpty())
    }

    @Test
    fun whileTheyAreSynced_deletingGoesEverywhere_andStartingAgainBringsThemBack() {
        save()
        show(isSynced = true)
        tap("password_login_0")
        tap("password_delete")
        says("It is also deleted on the devices you sync your passwords with.")
        tap("password_delete_dialog_confirm")
        says("None yet.")

        key.delete()
        composeRule.runOnUiThread { saved.retry() }
        composeRule.waitForIdle()
        says("Those you sync come back once you start again.")
        tap("password_start_again")
        says("The passwords you sync then come back")
        tap("password_start_again_dialog_confirm")
        says("None yet.")
    }

    // With an autofill app

    @Test
    fun withAnAutofillApp_theUserSaysWhoseTurnItIs() {
        passwords.setAutofillApp(true)
        show()
        composeRule.onNodeWithTag("password_offer_to_save").assertIsNotEnabled()
        says("so RemBrowse leaves signing in to it")
        composeRule.onNodeWithTag("password_instead_of_app").assertIsOff().performClick().assertIsOn()
        assertTrue(pages.isOn)
        says("so it fills in no addresses or cards there either")
        composeRule.onNodeWithTag("password_offer_to_save").assertIsEnabled().assertIsOn().performClick().assertIsOff()
        assertFalse(passwords.uiState.value.settings.offerToSave)

        // Gone from the device, but the switch is still on
        composeRule.runOnUiThread { passwords.setAutofillApp(false) }
        composeRule.onNodeWithTag("password_instead_of_app").performClick().assertDoesNotExist()
    }

    // Wired to the browser

    private val engine = FakeBrowserEngine()
    private val chrome = BrowserChromeState()
    private val browser by lazy {
        val tabs = listOf(BrowserTab(id = "a", url = "$shop/"), BrowserTab(id = "b", url = "https://news.example/"))
        BrowserViewModel(
            engine,
            FakeBrowserStateRepository(
                PersistedBrowserState(layoutMode = LayoutMode.SPLIT_1X2, tabs = tabs, paneTabIds = listOf("a", "b"))
            )
        )
    }

    private fun launchScreen() {
        val extensions = ExtensionsViewModel(FakeExtensionManager(), FakeAmoApiClient(), uiScope)
        val downloads = DownloadsViewModel(
            FakeDownloadStorage(), FakeDownloadHistoryStore(), uiScope, ioDispatcher = Dispatchers.Unconfined
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
                RemBrowseTheme {
                    RemBrowseScreen(
                        browserViewModel = browser,
                        extensionsViewModel = extensions,
                        downloadsViewModel = downloads,
                        chrome = chrome,
                        versionName = "test",
                        onPickLocalXpi = {},
                        paneViewport = { _, modifier -> Box(modifier) },
                        extensionPopupContent = { Box(it) },
                        passwordsViewModel = passwords,
                        savedPasswordsViewModel = saved
                    )
                }
            }
        }
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun thePalette_opensTheSection() {
        save()
        launchScreen()
        composeRule.runOnUiThread { chrome.showCommandPalette = true }
        composeRule.onNodeWithTag("command_palette_input").performTextInput("passw")
        tap("palette_passwords")
        assertEquals(SettingsSection.PASSWORDS.url, browser.uiState.value.activeTab?.url)
        composeRule.onNodeWithTag("password_settings").assertIsDisplayed()
        tap("password_login_0")
        composeRule.onNodeWithTag("password_dialog").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun aQuestion_isAskedInItsOwnPane_andAfterThePagesOwn() {
        launchScreen()
        composeRule.runOnUiThread {
            pages.onSignedIn("a", LoginWithPassword(shop, "alice", "hunter2"), false)
            engine.simulatePermissionRequest("a", shop, setOf(SitePermissionKind.LOCATION))
        }
        composeRule.onNodeWithTag("password_offer").assertDoesNotExist()
        composeRule.runOnUiThread { browser.answerPermission(browser.permissionRequests.value.single().id, PermissionAnswer.DISMISS) }
        composeRule.onNodeWithTag("password_offer").assertIsDisplayed()
        val question = composeRule.onNodeWithTag("password_offer").fetchSemanticsNode().boundsInRoot
        assertTrue("In the pane at the left: $question", question.right < 640)
        assertFalse("hunter2" in everythingSaid())
        composeRule.onAllNodes(hasTestTag("password_offer")).assertCountEquals(1)
        assertNull("Read only for its section", saved.uiState.value.list)
    }
}
