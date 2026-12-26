package com.rembrowser.rembrowse.ui

import android.graphics.Bitmap
import android.graphics.Insets
import android.view.View
import android.view.WindowInsets
import androidx.activity.ComponentActivity
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertWidthIsAtLeast
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasClickAction
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.width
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
import com.rembrowser.rembrowse.model.BrowserSettings
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.PageLanguage
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.ReaderState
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

private const val LAPTOP = "w1280dp-h800dp-land-mdpi"
private const val PHONE = "w360dp-h640dp-port-xhdpi"

/**
 * "Open links beside" turned on and off, on a laptop and on a phone, and where its links then show;
 * with pictures of it when `-Prembrowse.screenshots` asks for them.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = LAPTOP)
class LinksBesideUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine = FakeBrowserEngine()
    private val translator = FakePageTranslator()
    private val chrome = BrowserChromeState()
    private lateinit var browser: BrowserViewModel
    private lateinit var composeView: View
    private lateinit var inputModes: InputModeManager

    private val feed = BrowserTab(id = "feed", url = "https://feed.example.com/today", title = "Today")

    @After
    fun tearDown() = uiScope.cancel()

    private fun launch(tab: BrowserTab = feed, dark: Boolean = false, settings: BrowserSettings = BrowserSettings()) {
        browser = BrowserViewModel(
            engine,
            FakeBrowserStateRepository(PersistedBrowserState(tabs = listOf(tab), paneTabIds = listOf(tab.id), settings = settings))
        )
        composeRule.setContent {
            composeView = LocalView.current
            inputModes = LocalInputModeManager.current
            CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
                RemBrowseTheme(darkTheme = dark) {
                    RemBrowseScreen(
                        browserViewModel = browser,
                        extensionsViewModel = ExtensionsViewModel(FakeExtensionManager(), FakeAmoApiClient(), uiScope),
                        downloadsViewModel = DownloadsViewModel(FakeDownloadStorage(), FakeDownloadHistoryStore(), uiScope, Dispatchers.Unconfined),
                        chrome = chrome,
                        versionName = "test",
                        onPickLocalXpi = {},
                        translationViewModel = TranslationViewModel(
                            translator, InMemoryTranslationStore(), listOf("en-GB"), { NetworkKind.UNMETERED }, uiScope
                        ),
                        paneViewport = { page, modifier ->
                            Box(modifier.background(MaterialTheme.colorScheme.surfaceContainerLowest)) {
                                Text(page.displayTitle, Modifier.padding(16.dp), color = MaterialTheme.colorScheme.onSurface)
                            }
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

    private fun run(action: () -> Unit) {
        composeRule.runOnUiThread(action)
        settle()
    }

    private fun picture(name: String) {
        val dir = System.getProperty("rembrowse.screenshots")?.let(::File) ?: return
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(dir.apply { mkdirs() }, "links-beside-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun node(tag: String) = composeRule.onNodeWithTag(tag)
    private fun bounds(tag: String) = node(tag).assertIsDisplayed().getUnclippedBoundsInRoot()

    private val isOn get() = browser.uiState.value.activeTab!!.opensLinksBeside

    private fun click(url: String) = run { engine.sessions.getValue(feed.id).simulateLinkClick(url) }

    private fun openSplitMenu(phone: Boolean) {
        if (phone) node("more_button").performClick()
        node("split_button").performClick()
        settle()
    }

    private fun theSplitMenu_turnsItOn_andTheAddressBarSaysSoAndEndsIt(phone: Boolean) {
        launch()
        node("links_beside_button").assertDoesNotExist()
        openSplitMenu(phone)
        node("split_links_beside").assertIsNotSelected().assertHeightIsAtLeast(44.dp).performClick()
        settle()
        node("split_links_beside").assertDoesNotExist()
        assertEquals("From now on the engine hands its clicks over", setOf(feed.id), engine.tabsWithLinksBeside)

        openSplitMenu(phone)
        node("split_links_beside").assertIsDisplayed().assertIsSelected().performClick()
        settle()
        assertFalse("The row turns it off as well", isOn)
        node("links_beside_button").assertDoesNotExist()

        run { browser.toggleLinksBeside() }
        node("links_beside_button").assertWidthIsAtLeast(48.dp).assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithContentDescription("Stop opening links beside").assertIsDisplayed().performClick()
        settle()
        assertFalse(isOn)
        assertEquals(emptySet<String>(), engine.tabsWithLinksBeside)
        node("links_beside_button").assertDoesNotExist()
    }

    @Test
    fun onALaptop_theSplitMenuTurnsItOn_andTheAddressBarEndsIt() =
        theSplitMenu_turnsItOn_andTheAddressBarSaysSoAndEndsIt(phone = false)

    @Test
    @Config(sdk = [34], qualifiers = PHONE)
    fun onAPhone_theSplitMenuTurnsItOn_andTheAddressBarEndsIt() =
        theSplitMenu_turnsItOn_andTheAddressBarSaysSoAndEndsIt(phone = true)

    @OptIn(ExperimentalTestApi::class)
    @Test
    fun theKeyboard_endsItInTheAddressBar() {
        launch(feed.copy(opensLinksBeside = true))
        composeRule.runOnIdle { inputModes.requestInputMode(InputMode.Keyboard) }
        val button = composeRule.onNode(hasContentDescription("Stop opening links beside") and hasClickAction())
        button.requestFocus().assertIsFocused().performKeyInput { pressKey(Key.Enter) }
        settle()
        assertFalse(isOn)
    }

    @Test
    fun aClickedLink_showsOnTheRight_andEveryNextOneThereToo() {
        launch(feed.copy(opensLinksBeside = true))
        click("https://one.example/")
        val (list, page) = bounds("browser_pane_0") to bounds("browser_pane_1")
        assertTrue("$page is right of $list", page.left >= list.right && page.top == list.top)
        click("https://two.example/")
        node("browser_pane_2").assertDoesNotExist()
        assertEquals(listOf("https://feed.example.com/today", "https://two.example/"), browser.uiState.value.run { paneTabIds.map { id -> tabs.first { it.id == id }.url } })
        assertEquals("The list keeps the focus, and the button with it", 0, browser.uiState.value.activePaneIndex)
        node("links_beside_button").assertIsDisplayed()
        picture("laptop")

        openSplitMenu(phone = false)
        picture("laptop-menu")
        node("split_close_pane").assertIsDisplayed()
    }

    @Test
    @Config(sdk = [34], qualifiers = PHONE)
    fun onAPhoneHeldUpright_itShowsBelow_alsoWhileTheKeyboardIsUp() {
        launch(feed.copy(opensLinksBeside = true), dark = true)
        // What is left of the screen is wider than it is high
        run {
            composeView.dispatchApplyWindowInsets(
                WindowInsets.Builder().setInsets(WindowInsets.Type.ime(), Insets.of(0, 0, 0, 660)).setVisible(WindowInsets.Type.ime(), true).build()
            )
        }
        assertTrue("The keyboard is up", bounds("browser_pane_0").run { bottom - top < right - left })
        click("https://one.example/")
        run { composeView.dispatchApplyWindowInsets(WindowInsets.Builder().build()) }
        val (list, page) = bounds("browser_pane_0") to bounds("browser_pane_1")
        assertTrue("$page is below $list", page.top >= list.bottom && page.left == list.left)
        picture("phone")
        openSplitMenu(phone = true)
        picture("phone-menu")
    }

    /** The system's own Back, which leaves RemBrowse where there is nothing to go back to. */
    private fun back() = run { composeRule.activity.onBackPressedDispatcher.onBackPressed() }

    @Test
    @Config(sdk = [34], qualifiers = PHONE)
    fun onAPhone_backOnTheLinksPage_closesItsPane_andStaysInRemBrowse() {
        launch(feed.copy(opensLinksBeside = true))
        click("https://one.example/")
        run {
            engine.sessions.getValue(browser.uiState.value.paneTabIds[1]).simulatePageLoad("https://one.example/", "One", canGoBack = false)
            browser.focusPane(1)
        }
        back()
        assertFalse(composeRule.activity.isFinishing)
        node("browser_pane_0").assertIsDisplayed()
        node("browser_pane_1").assertDoesNotExist()
        assertEquals(listOf(feed.id), browser.uiState.value.tabs.map { it.id })
        back()
        assertTrue("On the list, which has nothing before it", composeRule.activity.isFinishing)
    }

    @Test
    @Config(sdk = [34], qualifiers = "w640dp-h360dp-land-xhdpi")
    fun onAPhoneHeldSideways_itShowsOnTheRight() {
        launch(feed.copy(opensLinksBeside = true))
        click("https://one.example/")
        assertTrue(bounds("browser_pane_1").left >= bounds("browser_pane_0").right)
    }

    @Test
    @Config(sdk = [34], qualifiers = PHONE)
    fun onAPhone_itHasTheOnePlaceBesideTheAddress() {
        fun reader(state: ReaderState) = run { engine.sessions.getValue(feed.id).simulateReader(state) }
        launch(feed.copy(opensLinksBeside = true))
        run { translator.say(feed.id, PageLanguage(language = "de", isSupported = true, isForeign = true)) }
        for (state in listOf(ReaderState.AVAILABLE, ReaderState.OPEN)) {
            reader(state)
            node("links_beside_button").assertIsDisplayed()
            node("translate_button").assertDoesNotExist()
            composeRule.onNodeWithContentDescription("Reader view").assertDoesNotExist()
            node("reader_button").assertDoesNotExist()
        }
        // An open reader has its own controls over the page
        node("reader_close").assertIsDisplayed()
        assertTrue("The site has room: ${bounds("omnibox_input")}", bounds("omnibox_input").width >= 96.dp)
        node("links_beside_button").performClick()
        settle()
        node("reader_button").assertIsDisplayed()
    }

    private fun launchOnAnArticleToTranslate() {
        launch(feed.copy(opensLinksBeside = true), settings = BrowserSettings(showHomeButton = true))
        run {
            engine.sessions.getValue(feed.id).simulateReader(ReaderState.AVAILABLE)
            translator.say(feed.id, PageLanguage(language = "de", isSupported = true, isForeign = true))
        }
    }

    @Test
    fun onALaptop_itSharesTheAddressBarWithTheOtherButtons() {
        launchOnAnArticleToTranslate()
        val inOrder = listOf("omnibox_input", "translate_button", "links_beside_button", "reader_button", "bookmark_button").map(::bounds)
        for ((one, next) in inOrder.zipWithNext()) assertTrue("$one is left of $next", one.right <= next.left)
        picture("laptop-all-buttons")
    }

    @Test
    @Config(sdk = [34], qualifiers = "w600dp-h800dp-port-mdpi")
    fun inAWindowJustWideEnoughForTheRail_theSiteStaysReadable() {
        launchOnAnArticleToTranslate()
        node("links_beside_button").assertIsDisplayed()
        node("translate_button").assertDoesNotExist()
        node("reader_button").assertDoesNotExist()
        assertTrue("The site has room: ${bounds("omnibox_input")}", bounds("omnibox_input").width >= 96.dp)
        picture("narrow-laptop")
        node("links_beside_button").performClick()
        settle()
        node("translate_button").assertIsDisplayed()
        node("reader_button").assertIsDisplayed()
    }

    @Test
    fun whileAnAddressIsTyped_theButtonIsOutOfTheWay() {
        launch(feed.copy(opensLinksBeside = true))
        node("omnibox_input").performClick()
        settle()
        node("links_beside_button").assertDoesNotExist()
    }

    @Test
    fun thePalette_ticksItWhileItIsOn() {
        launch()
        fun open(typed: String) {
            run { chrome.showCommandPalette = true }
            node("command_palette_input").performTextReplacement(typed)
            settle()
        }
        open("beside")
        node("palette_links_beside").assertIsOff().performClick()
        settle()
        node("command_palette").assertDoesNotExist()
        assertTrue(isOn)
        open("links beside")
        node("palette_links_beside").assertIsOn()
        composeRule.onNodeWithTag("palette_tick", useUnmergedTree = true).assertIsDisplayed()
        picture("palette")
        val (command, search) = bounds("palette_links_beside") to bounds("palette_go")
        assertTrue("Enter runs it when its name is typed", command.top < search.top)
        for (word in listOf("links", "beside", "open links")) {
            node("command_palette_input").performTextReplacement(word)
            settle()
            assertTrue("\"$word\" and Enter is a search", bounds("palette_go").top < bounds("palette_links_beside").top)
        }
    }

    @Test
    fun onSettings_thereIsNothingToTurnOn() {
        launch(BrowserTab(id = "settings", url = "rem://settings", title = "Settings", opensLinksBeside = true))
        node("links_beside_button").assertDoesNotExist()
        openSplitMenu(phone = false)
        node("split_links_beside").assertIsNotEnabled().assertIsNotSelected()
        run { chrome.showCommandPalette = true }
        node("command_palette_input").performTextInput("links beside")
        settle()
        node("palette_links_beside").assertDoesNotExist()
    }

    @Test
    fun aLinksMenu_opensItBeside_withoutTurningAnythingOn() {
        launch()
        run { engine.sessions.getValue(feed.id).simulateContextMenu(linkUrl = "https://one.example/") }
        composeRule.onNodeWithText("Open link beside").performClick()
        settle()
        bounds("browser_pane_1")
        assertEquals("https://one.example/", browser.uiState.value.tabForPane(1)?.url)
        assertFalse(isOn)
        assertEquals(emptySet<String>(), engine.tabsWithLinksBeside)
    }

    @Test
    @Config(sdk = [34], qualifiers = PHONE, fontScale = 2f)
    fun withVeryLargeText_theRowIsAllThere() {
        launch(feed.copy(opensLinksBeside = true))
        openSplitMenu(phone = true)
        node("split_links_beside").assertIsSelected()
        val tick = composeRule.onNodeWithTag("menu_tick", useUnmergedTree = true).getUnclippedBoundsInRoot()
        assertTrue("The tick is as large as ever: $tick", tick.width >= 17.5.dp)
        picture("phone-menu-200")
    }
}
