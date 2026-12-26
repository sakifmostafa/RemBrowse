package com.rembrowser.rembrowse.ui

import android.graphics.Bitmap
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rembrowser.rembrowse.data.InMemoryTranslationStore
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
import com.rembrowser.rembrowse.fakes.FakePageTranslator
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.LanguagePair
import com.rembrowser.rembrowse.model.PageLanguage
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.ReaderState
import com.rembrowser.rembrowse.model.SettingsSection
import com.rembrowser.rembrowse.model.TranslationSettings
import com.rembrowser.rembrowse.ui.components.LocalSiteIconsEnabled
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import com.rembrowser.rembrowse.viewmodel.DownloadsViewModel
import com.rembrowser.rembrowse.viewmodel.ExtensionsViewModel
import com.rembrowser.rembrowse.viewmodel.NetworkKind
import com.rembrowser.rembrowse.viewmodel.TranslationViewModel
import java.io.File
import java.util.concurrent.TimeUnit
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

/** Translating pages, with the pictures of it when `-Prembrowse.screenshots` asks for them. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h720dp-port-xhdpi")
class TranslationUiTest {
    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine = FakeBrowserEngine()
    private val translator = FakePageTranslator()
    private val store = InMemoryTranslationStore()
    private var network = NetworkKind.UNMETERED
    private lateinit var browser: BrowserViewModel
    private lateinit var translation: TranslationViewModel

    private val german = PageLanguage(language = "de", isSupported = true, isForeign = true)
    private val pair = LanguagePair("de", "en")

    @After
    fun tearDown() = uiScope.cancel()

    private fun launch(dark: Boolean = false, url: String = "https://www.example.de/seite") {
        translator.sizes[pair] = 23L * 1024 * 1024
        browser = BrowserViewModel(
            engine,
            FakeBrowserStateRepository(PersistedBrowserState(
                tabs = listOf(BrowserTab(id = "t", url = url, title = "Die Gezeiten")), paneTabIds = listOf("t")
            ))
        )
        translation = TranslationViewModel(translator, store, listOf("en-GB"), { network }, uiScope)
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
                        translationViewModel = translation,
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

    private fun settle() {
        composeRule.waitForIdle()
        ShadowLooper.idleMainLooper(1, TimeUnit.SECONDS)
        composeRule.waitForIdle()
    }

    private fun say(page: PageLanguage?) {
        composeRule.runOnUiThread { translator.say("t", page) }
        settle()
    }

    private fun picture(name: String) {
        val dir = System.getProperty("rembrowse.screenshots")?.let(::File) ?: return
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(dir.apply { mkdirs() }, "translate-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    @Test
    fun aPageIsTranslatedFromTheAddressBar_andShownAsItWas() {
        launch()
        composeRule.onNodeWithTag("translate_button").assertDoesNotExist()
        say(german)
        composeRule.onNodeWithTag("translate_dialog").assertDoesNotExist()
        composeRule.onNodeWithTag("translate_button").assertHeightIsAtLeast(48.dp).assertWidthIsAtLeast(48.dp)
        composeRule.onNodeWithContentDescription("Translate this page").assertExists()
        picture("offer")

        composeRule.onNodeWithTag("translate_button").performClick()
        settle()
        composeRule.onNodeWithTag("translate_from", useUnmergedTree = false).assertTextContains("German")
        composeRule.onNodeWithTag("translate_to").assertTextContains("English")
        composeRule.onNodeWithTag("translate_status", useUnmergedTree = true)
            .assertTextEquals("Downloads about 23 MB first. The files stay on this device.")
        composeRule.onNodeWithTag("translate_never_language").performScrollTo().assertIsDisplayed()
        picture("dialog")
        composeRule.onNodeWithTag("translate_start").performScrollTo().performClick()
        settle()
        assertEquals(listOf("t" to pair), translator.translations)
        composeRule.onNodeWithText("Downloading the languages. This can take a while.").assertExists()
        composeRule.onNodeWithTag("translate_from").assertIsNotEnabled()
        picture("downloading")

        say(german.copy(requested = pair, hasVisibleChange = true, isEngineReady = true))
        composeRule.onNodeWithTag("translate_dialog").assertDoesNotExist()
        composeRule.onNodeWithContentDescription("This page is translated").performClick()
        settle()
        composeRule.onNodeWithTag("translate_start").assertIsNotEnabled()
        picture("translated")
        composeRule.onNodeWithTag("translate_original").performClick()
        settle()
        assertEquals(listOf("t"), translator.originals)
        composeRule.onNodeWithTag("translate_dialog").assertDoesNotExist()
    }

    @Test
    fun onAPhone_anOpenReaderHasTheOnePlaceBesideTheAddress() {
        fun reader(state: ReaderState) {
            composeRule.runOnUiThread { engine.sessions.getValue("t").simulateReader(state) }
            settle()
        }
        launch()
        reader(ReaderState.AVAILABLE)
        composeRule.onNodeWithTag("reader_button").assertIsDisplayed()
        say(german)
        composeRule.onNodeWithTag("translate_button").assertIsDisplayed()
        composeRule.onNodeWithTag("reader_button").assertDoesNotExist()
        reader(ReaderState.OPEN)
        composeRule.onNodeWithTag("translate_button").assertDoesNotExist()
        composeRule.onNodeWithTag("reader_button").assertIsDisplayed().performClick()
        assertEquals(listOf("t"), engine.readersClosed)
    }

    @Test
    fun aLanguageIsChosenFromTheList() {
        launch()
        say(german)
        composeRule.onNodeWithTag("translate_button").performClick()
        settle()
        composeRule.onNodeWithTag("translate_to").performClick()
        settle()
        picture("languages")
        composeRule.onNodeWithTag("translate_to_fr").performClick()
        settle()
        composeRule.onNodeWithTag("translate_to").assertTextContains("French")
        composeRule.onNodeWithTag("translate_status", useUnmergedTree = true).assertTextEquals("These languages are already on this device.")
    }

    @Test
    fun anotherPageInFront_closesTheDialogAboutTheOneBefore() {
        launch()
        say(german)
        composeRule.onNodeWithTag("translate_button").performClick()
        settle()
        composeRule.onNodeWithTag("translate_start").assertIsEnabled()

        // A link tapped in another app
        composeRule.runOnUiThread { browser.openNewTab(url = "https://example.com/post") }
        settle()
        composeRule.onNodeWithTag("translate_start").assertDoesNotExist()

        composeRule.runOnUiThread { browser.selectTab("t") }
        settle()
        composeRule.onNodeWithTag("translate_start").assertDoesNotExist()
        assertEquals("Nothing was translated", emptyList<Any>(), translator.translations)
    }

    @Test
    fun aMeteredConnectionIsAskedAbout_andAFailureSaid() {
        network = NetworkKind.METERED
        launch(dark = true)
        say(german)
        composeRule.onNodeWithTag("translate_button").performClick()
        settle()
        composeRule.onNodeWithTag("translate_start").performClick()
        settle()
        composeRule.onNodeWithText("You may be charged for data on this connection. Download about 23 MB now?").assertExists()
        picture("metered-dark")
        composeRule.onNodeWithTag("translate_download").performClick()
        settle()
        say(german.copy(hasFailed = true))
        composeRule.onNodeWithText("The languages couldn't be downloaded. Try again.").assertExists()
        composeRule.onNodeWithTag("translate_start").assertIsEnabled()
        picture("failed-dark")
    }

    @Test
    fun neverForThisSiteTakesTheButtonAway_andTheMenuStaysThere() {
        launch()
        say(german)
        composeRule.onNodeWithTag("translate_button").performClick()
        settle()
        composeRule.onNodeWithTag("translate_never_site").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("Close").performClick()
        settle()
        assertEquals(setOf("www.example.de"), store.load().neverSites)
        composeRule.onNodeWithTag("translate_button").assertDoesNotExist()
        composeRule.onNodeWithTag("more_button").performClick()
        settle()
        composeRule.onNodeWithTag("menu_page_tools").performScrollTo().performClick()
        settle()
        composeRule.onNodeWithTag("menu_translate").performScrollTo().assertIsEnabled().performClick()
        settle()
        composeRule.onNodeWithTag("translate_dialog").assertExists()
    }

    @Test
    fun theMenuSaysWhyAPageCantBeTranslated() {
        launch(url = BrowserTab.NEW_TAB_URL)
        composeRule.onNodeWithTag("more_button").performClick()
        settle()
        composeRule.onNodeWithTag("menu_page_tools").performScrollTo().performClick()
        settle()
        composeRule.onNodeWithTag("menu_translate").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText("Only for web pages", useUnmergedTree = true).assertExists()
        picture("menu")
    }

    @Test
    fun settingsListWhatIsDownloadedAndNeverOffered() {
        store.save(TranslationSettings(neverLanguages = setOf("fr"), neverSites = setOf("www.a-rather-long-name-for-a-site.example.de")))
        translator.downloaded += mapOf("de" to 47L * 1024 * 1024, "zh-Hans" to 31L * 1024 * 1024)
        launch()
        composeRule.runOnUiThread { browser.openSettings(SettingsSection.TRANSLATION) }
        settle()
        composeRule.onNodeWithText("47.0 MB").assertExists()
        picture("settings")
        composeRule.onNodeWithContentDescription("Remove German").performScrollTo().performClick()
        settle()
        assertEquals(setOf("zh-Hans"), translator.downloaded.keys)
        composeRule.onNodeWithContentDescription("Offer French again").performScrollTo().performClick()
        composeRule.onNodeWithContentDescription("Offer on www.a-rather-long-name-for-a-site.example.de again").performScrollTo().performClick()
        settle()
        assertEquals(TranslationSettings(), store.load())
        composeRule.onNodeWithTag("translation_offer").performSemanticsAction(SemanticsActions.OnClick)
        settle()
        assertEquals(false, store.load().offer)
    }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi")
    fun onALaptop() {
        launch(dark = true)
        say(german.copy(requested = pair, hasVisibleChange = true))
        composeRule.onNodeWithTag("translate_button").assertHeightIsAtLeast(40.dp).performClick()
        settle()
        picture("laptop-dark")
    }

    @Test
    fun aPageWithNothingToTranslateSaysSo() {
        launch()
        say(german)
        composeRule.onNodeWithTag("translate_button").performClick()
        settle()
        composeRule.onNodeWithTag("translate_start").performClick()
        say(german.copy(requested = pair, isEngineReady = true))
        composeRule.onNodeWithText("Translating…").assertExists()
        ShadowLooper.idleMainLooper(TranslationViewModel.QUIET_MILLIS, TimeUnit.MILLISECONDS)
        settle()
        composeRule.onNodeWithText("There seems to be nothing to translate on this page.").assertExists()
        composeRule.onNodeWithTag("translate_stop").assertDoesNotExist()
        picture("nothing")
    }

    @Test
    fun aPrivatePageOffersNoNeverChoices() {
        launch()
        say(german)
        composeRule.runOnUiThread { translation.openDialog(browser.uiState.value.activeTab!!, isPrivate = true) }
        settle()
        composeRule.onNodeWithTag("translate_start").assertIsEnabled()
        composeRule.onNodeWithTag("translate_never_site").assertDoesNotExist()
        composeRule.onNodeWithTag("translate_never_language").assertDoesNotExist()
    }

    @Test
    fun turnedOff_settingsSayWhatListingContacts() {
        store.save(TranslationSettings(offer = false))
        launch()
        composeRule.runOnUiThread { browser.openSettings(SettingsSection.TRANSLATION) }
        settle()
        assertEquals(0, translator.listCalls)
        picture("settings-off")
        composeRule.onNodeWithTag("translation_list").performScrollTo().performClick()
        settle()
        composeRule.onNodeWithText("None yet.").assertExists()
    }
}
