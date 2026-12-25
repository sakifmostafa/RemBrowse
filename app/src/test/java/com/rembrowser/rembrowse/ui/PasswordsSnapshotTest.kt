package com.rembrowser.rembrowse.ui

import android.graphics.Bitmap
import android.net.Uri
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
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
import com.rembrowser.rembrowse.model.BrowserSettings
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.model.LoginWithPassword
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.SettingsSection
import com.rembrowser.rembrowse.model.ThemeMode
import com.rembrowser.rembrowse.ui.components.LocalSiteIconsEnabled
import com.rembrowser.rembrowse.ui.components.PermissionActionDelayMillis
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import com.rembrowser.rembrowse.viewmodel.DownloadsViewModel
import com.rembrowser.rembrowse.viewmodel.ExtensionsViewModel
import com.rembrowser.rembrowse.viewmodel.FakePasswordClipboard
import com.rembrowser.rembrowse.viewmodel.FakeScreenLock
import com.rembrowser.rembrowse.viewmodel.PasswordsViewModel
import com.rembrowser.rembrowse.viewmodel.SavedPasswordsViewModel
import java.io.ByteArrayInputStream
import java.io.File
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assume.assumeTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Renders saved passwords on a page and in Settings to PNG files, for design review, like
 * [UiSnapshotTest]. Skipped unless a target directory is given:
 * `./gradlew testDebugUnitTest -Prembrowse.screenshots=build/ui-screenshots`
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h720dp-port-xhdpi")
class PasswordsSnapshotTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    @get:Rule
    val folder = TemporaryFolder()

    private val outputDir: File? = System.getProperty("rembrowse.screenshots")?.let(::File)
    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine = FakeBrowserEngine()
    private val pages = FakePagePasswords()
    private val lock = FakeScreenLock()
    private val store by lazy { PasswordStore(folder.root, FakePasswordKey()) }
    private val saved by lazy {
        SavedPasswordsViewModel(
            store, lock, FakePasswordClipboard(), PasswordFiles(composeRule.activity.contentResolver), uiScope, Dispatchers.Unconfined
        )
    }
    private lateinit var browser: BrowserViewModel
    private lateinit var passwords: PasswordsViewModel

    @Before
    fun setUp() {
        assumeTrue("Pass -Prembrowse.screenshots=<dir> to render snapshots", outputDir != null)
        outputDir!!.mkdirs()
    }

    @After
    fun tearDown() = uiScope.cancel()

    private val shop = "https://shop.example.com"

    private fun save(origin: String, username: String, password: String = "Tr0ub4dor&3") =
        store.save(LoginWithPassword(origin, username, password)).value()

    private fun launch(dark: Boolean, layout: LayoutMode = LayoutMode.SINGLE_1X1, address: String = "$shop/login", app: Boolean = false) {
        val settings = BrowserSettings(themeMode = if (dark) ThemeMode.DARK else ThemeMode.LIGHT)
        val tabs = listOf(
            BrowserTab(id = "shop", url = address, title = "Sign in"),
            BrowserTab(id = "mail", url = "https://mail.example.org/", title = "Mail")
        )
        browser = BrowserViewModel(
            engine,
            FakeBrowserStateRepository(
                PersistedBrowserState(
                    layoutMode = layout, tabs = tabs, paneTabIds = listOf("shop", "mail").take(layout.paneCount), settings = settings
                )
            )
        )
        passwords = PasswordsViewModel(pages, store, InMemoryPasswordSettingsStore(), uiScope, Dispatchers.Unconfined)
            .apply { setAutofillApp(app) }
        val extensions = ExtensionsViewModel(FakeExtensionManager(), FakeAmoApiClient(), uiScope)
        val downloads = DownloadsViewModel(
            FakeDownloadStorage(), FakeDownloadHistoryStore(), uiScope, ioDispatcher = Dispatchers.Unconfined
        )
        engine.sessions.values.forEach { it.simulateSecurityChange(address.startsWith("https")) }
        composeRule.setContent {
            CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
                RemBrowseTheme(darkTheme = dark, accent = settings.accent) {
                    RemBrowseScreen(
                        browserViewModel = browser,
                        extensionsViewModel = extensions,
                        downloadsViewModel = downloads,
                        versionName = "0.17.1",
                        onPickLocalXpi = {},
                        paneViewport = { tab, modifier -> SignInPage(tab, modifier) },
                        extensionPopupContent = {},
                        passwordsViewModel = passwords,
                        savedPasswordsViewModel = saved
                    )
                }
            }
        }
    }

    private fun onUi(action: () -> Unit) {
        composeRule.runOnUiThread(action)
        composeRule.waitForIdle()
    }

    /** Lets what waits half a second wake up (see [SitePermissionsSnapshotTest]). */
    private fun waitOutActionDelay() {
        composeRule.waitForIdle()
        InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        composeRule.mainClock.advanceTimeBy(PermissionActionDelayMillis + 300)
    }

    private fun picture(name: String) {
        composeRule.waitForIdle()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(outputDir, "passwords-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun tap(tag: String) {
        composeRule.onNodeWithTag(tag).performClick()
        composeRule.waitForIdle()
    }

    private fun suggest(origin: String, marked: Boolean = false) {
        listOf("alice@example.com", "bob", "").forEach { save(origin, it) }
        onUi {
            pages.enter(origin, "shop")
            if (marked) passwords.mark(1)
        }
        waitOutActionDelay()
    }

    private fun signIn(username: String, password: String = "a new one") {
        onUi { pages.onSignedIn("shop", LoginWithPassword(shop, username, password), false) }
        waitOutActionDelay()
    }

    @Test
    fun suggestionsPhone() {
        launch(dark = true)
        suggest(shop, marked = true)
        picture("01-suggestions-phone-dark")
    }

    @Test
    fun suggestionsInsecurePhone() {
        launch(dark = false, address = "http://192.168.1.20/login")
        suggest("http://192.168.1.20")
        picture("02-suggestions-insecure-phone-light")
    }

    @Test
    @Config(qualifiers = "w360dp-h360dp-xhdpi")
    fun suggestionsLargeTextAboveAKeyboard() {
        RuntimeEnvironment.setFontScale(2f)
        launch(dark = true, address = "http://192.168.1.20/login")
        suggest("http://192.168.1.20")
        picture("03-suggestions-insecure-large-text")
    }

    @Test
    fun offerPhone() {
        launch(dark = true)
        signIn("alice@example.com")
        picture("04-offer-phone-dark")
    }

    @Test
    fun offerWhichPhone() {
        launch(dark = false)
        save(shop, "alice@example.com")
        save(shop, "bob")
        signIn("")
        tap("password_offer_account_1")
        waitOutActionDelay()
        picture("05-offer-which-phone-light")
    }

    @Test
    fun offerWhichLargeText() {
        RuntimeEnvironment.setFontScale(2f)
        launch(dark = true)
        save(shop, "alice@example.com")
        save(shop, "bob")
        signIn("")
        picture("06-offer-which-large-text")
    }

    @Test
    fun offerWithTheOtherAccountsPassword() {
        launch(dark = false)
        save(shop, "alice@example.com")
        save(shop, "bob", password = "a new one")
        signIn("alice@example.com")
        picture("21-offer-both-accounts-phone-light")
    }

    @Test
    fun offerOfWhatMayBeACode() {
        launch(dark = true)
        signIn("alice@example.com", password = "123456")
        picture("22-offer-code-phone-dark")
    }

    @Test
    fun offerWithANumberSince_largeText() {
        RuntimeEnvironment.setFontScale(2f)
        launch(dark = false)
        signIn("")
        signIn("", password = "123456")
        picture("23-offer-before-number-large-text")
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun onALaptop() {
        launch(dark = true, layout = LayoutMode.SPLIT_1X2)
        signIn("carol")
        suggest(shop, marked = true)
        picture("07-split-laptop-dark")
    }

    private fun seed() {
        save(shop, "alice@example.com")
        save(shop, "bob")
        save("http://192.168.1.20:8080", "admin")
        save("https://accounts.a-very-long-name-for-a-company.example.co.uk", "someone.with.a.long.name@example.co.uk")
        save("https://mail.example.org", "")
        store.setNever("https://bank.example.com", true).value()
    }

    @Test
    @Config(qualifiers = "w360dp-h1200dp-port-xhdpi")
    fun settingsPhoneDark() {
        seed()
        launch(dark = true, app = true)
        onUi { browser.openSettings(SettingsSection.PASSWORDS) }
        picture("08-settings-phone-dark")
    }

    @Test
    @Config(qualifiers = "w1280dp-h900dp-land-mdpi")
    fun settingsLaptopLight() {
        seed()
        launch(dark = false)
        onUi { browser.openSettings(SettingsSection.PASSWORDS) }
        picture("09-settings-laptop-light")
        tap("password_files")
        picture("10-settings-laptop-light-menu")
    }

    @Test
    fun loginDialogs() {
        seed()
        launch(dark = true)
        onUi { browser.openSettings(SettingsSection.PASSWORDS) }
        onUi { saved.open(saved.uiState.value.list!!.logins.first { it.username.startsWith("someone") }) }
        picture("11-login-phone-dark")
        onUi {
            saved.show()
            lock.answer()
        }
        picture("12-login-shown-phone-dark")
        tap("password_delete")
        picture("13-delete-phone-dark")
    }

    @Test
    fun editDialog() {
        seed()
        launch(dark = false)
        onUi { browser.openSettings(SettingsSection.PASSWORDS) }
        onUi {
            saved.open(saved.uiState.value.list!!.logins.first { it.username == "bob" })
            saved.startEditing()
            lock.answer()
        }
        composeRule.onNodeWithTag("password_edit_username").performTextReplacement("alice@example.com")
        composeRule.onNodeWithTag("password_edit_password").performTextInput("correct horse")
        tap("password_edit_save")
        picture("14-edit-phone-light-error")
    }

    @Test
    fun loginLargeText() {
        RuntimeEnvironment.setFontScale(2f)
        seed()
        launch(dark = true)
        onUi { browser.openSettings(SettingsSection.PASSWORDS) }
        picture("15-settings-large-text")
        onUi { saved.open(saved.uiState.value.list!!.logins.first { it.username == "bob" }) }
        picture("16-login-large-text")
        onUi {
            saved.startEditing()
            lock.answer()
        }
        picture("17-edit-large-text")
    }

    @Test
    fun files() {
        seed()
        launch(dark = false)
        onUi { browser.openSettings(SettingsSection.PASSWORDS) }
        val file = Uri.parse("content://files/passwords.csv")
        val csv = "url,username,password\n$shop,bob,changed\nhttps://new.example,x,y\nandroid://app,x,y\nhttps://mail.example.org,,Tr0ub4dor&3\n"
        shadowOf(composeRule.activity.contentResolver).registerInputStream(file, ByteArrayInputStream(csv.toByteArray()))
        onUi { saved.readImport(file) }
        picture("18-import-phone-light")
        onUi { saved.confirmImport() }
        picture("19-imported-phone-light")
        tap("password_files")
        tap("password_export")
        picture("20-export-phone-light")
    }
}

/** Stand-in for a page with a sign-in form. */
@Composable
private fun SignInPage(tab: BrowserTab, modifier: Modifier) {
    Column(modifier = modifier.background(Color(0xFFF7F5F2)).padding(24.dp)) {
        Text(text = tab.displayTitle, color = Color(0xFF1B1B1F), fontSize = 24.sp, fontWeight = FontWeight.SemiBold)
        repeat(2) {
            Box(
                Modifier
                    .padding(top = 16.dp)
                    .fillMaxWidth()
                    .height(44.dp)
                    .border(1.dp, Color(0xFF8A8D96), RoundedCornerShape(4.dp))
            )
        }
    }
}
