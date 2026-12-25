package com.rembrowser.rembrowse.ui

import androidx.compose.ui.test.assertIsEnabled
import android.graphics.Bitmap
import android.text.InputType
import android.view.inputmethod.EditorInfo
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOff
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.hasContentDescription
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
import com.rembrowser.rembrowse.model.InstalledExtension
import com.rembrowser.rembrowse.model.SettingsSection
import com.rembrowser.rembrowse.ui.components.LocalSiteIconsEnabled
import com.rembrowser.rembrowse.ui.components.PrivateTyping
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import com.rembrowser.rembrowse.viewmodel.DownloadsViewModel
import com.rembrowser.rembrowse.viewmodel.ExtensionsViewModel
import java.io.File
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

/**
 * Private tabs and reopening closed ones, on a phone-sized window and a laptop's. With
 * `-Prembrowse.screenshots=<dir>` the screens are saved there too, as in [UiSnapshotTest].
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = PHONE)
class PrivateAndClosedTabsUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val engine = FakeBrowserEngine()
    private val browserVm = BrowserViewModel(engine, FakeBrowserStateRepository())
    private val extensionManager = FakeExtensionManager()
    private val extVm = ExtensionsViewModel(extensionManager, FakeAmoApiClient(), uiScope)
    private val downloadsVm = DownloadsViewModel(
        storage = FakeDownloadStorage(),
        history = FakeDownloadHistoryStore(),
        scope = uiScope,
        ioDispatcher = Dispatchers.Unconfined
    )
    private val outputDir: File? = System.getProperty("rembrowse.screenshots")?.let(::File)

    @After
    fun tearDown() {
        uiScope.cancel()
    }

    private fun launch(dark: Boolean = true) {
        composeRule.setContent {
            CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
                RemBrowseTheme(darkTheme = dark) {
                    RemBrowseScreen(
                        browserViewModel = browserVm,
                        extensionsViewModel = extVm,
                        downloadsViewModel = downloadsVm,
                        onPickLocalXpi = {},
                        paneViewport = { tab, modifier -> Box(modifier) { Text(tab.url) } },
                        extensionPopupContent = { Box(it) }
                    )
                }
            }
        }
    }

    private fun save(name: String) {
        val dir = outputDir ?: return
        dir.mkdirs()
        composeRule.waitForIdle()
        val bitmap = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        File(dir, "tabs-$name.png").outputStream().use { bitmap.compress(Bitmap.CompressFormat.PNG, 100, it) }
    }

    private fun openPage(url: String, title: String, isPrivate: Boolean = false): String {
        val id = browserVm.openNewTab(url, isPrivate = isPrivate)
        engine.sessions.getValue(id).simulatePageLoad(url, title)
        engine.sessions.getValue(id).simulateSecurityChange(true)
        return id
    }

    @Test
    fun phone_moreMenu_opensAPrivateTab_whichSaysWhatPrivateMeans() {
        launch()
        composeRule.onNodeWithTag("more_button").performClick()
        save("phone-more-menu")
        composeRule.onNodeWithTag("menu_new_private_tab").performClick()

        assertTrue(browserVm.uiState.value.activeTab!!.isPrivate)
        composeRule.onNodeWithTag("private_tab_page").assertIsDisplayed()
        composeRule.onNodeWithText("can still see what you do", substring = true).assertIsDisplayed()
        composeRule.onNode(hasTestTag("private_mark") and hasContentDescription("Private tab")).assertIsDisplayed()
        save("phone-start-page")
    }

    @Test
    fun phone_theAddressBarAndTheSwitcher_saySoOnAPage() {
        val id = openPage("https://secret.example/a/long/address", "Secret page", isPrivate = true)
        browserVm.closeTab(browserVm.uiState.value.tabs.first().id)
        launch(dark = false)
        composeRule.onNode(hasTestTag("private_mark") and hasContentDescription("Private tab")).assertIsDisplayed()
        save("phone-page-light")

        composeRule.onNodeWithTag("omnibox_input").performClick()
        composeRule.onNode(hasTestTag("private_mark") and hasContentDescription("Private tab")).assertIsDisplayed()
        save("phone-typing-light")

        composeRule.onNodeWithTag("tab_switcher_button").performClick()
        save("phone-switcher-light")
        composeRule.onNode(hasTestTag("switcher_tab_$id") and hasText("Private")).assertIsDisplayed()
    }

    @Test
    fun phone_aLongSite_hasNearlyTheRoomOfAnOrdinaryTab_andShowsItsEnd() = checkLongSite("100")

    @Test
    @Config(sdk = [34], qualifiers = PHONE, fontScale = 1.5f)
    fun phone_aLongSite_at150_hasNearlyTheRoomOfAnOrdinaryTab_andShowsItsEnd() = checkLongSite("150")

    private fun checkLongSite(font: String) {
        openPage("https://$LONG_SITE.com/", "Open")
        launch(dark = false)
        val ordinary = composeRule.onNodeWithTag("omnibox_input").getUnclippedBoundsInRoot()
        save("phone-long-site-$font-ordinary")
        val id = openPage("https://$LONG_SITE.com/", "Secret", isPrivate = true)
        composeRule.waitForIdle()
        val inPrivate = composeRule.onNodeWithTag("omnibox_input").getUnclippedBoundsInRoot()
        save("phone-long-site-$font-private")
        // The sign's own 16dp, and no more
        assertTrue("$ordinary, private $inPrivate", inPrivate.right - inPrivate.left >= ordinary.right - ordinary.left - 17.dp)

        // Two sites that differ only at their ends look different there: the ends are on screen
        val com = endOfAddress()
        assertTrue("the picture is steady", com.sameAs(endOfAddress()))
        composeRule.runOnUiThread { engine.sessions.getValue(id).simulatePageLoad("https://$LONG_SITE.org/", "Secret") }
        assertFalse(com.sameAs(endOfAddress()))
        // Nor was any of the end cut when the field got narrower: a fresh look at the site is the same
        composeRule.runOnUiThread { engine.sessions.getValue(id).simulatePageLoad("https://$LONG_SITE.com/", "Secret") }
        assertTrue(com.sameAs(endOfAddress()))
    }

    /** What the last 24dp of the address bar's text field show. */
    private fun endOfAddress(): Bitmap {
        composeRule.waitForIdle()
        val bounds = composeRule.onNodeWithTag("omnibox_input").getUnclippedBoundsInRoot()
        val screen = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        return with(composeRule.density) {
            val width = 24.dp.roundToPx()
            Bitmap.createBitmap(
                screen, bounds.right.roundToPx() - width, bounds.top.roundToPx(), width, (bounds.bottom - bounds.top).roundToPx()
            )
        }
    }

    @Test
    @Config(sdk = [34], qualifiers = LAPTOP)
    fun laptop_theRail_namesAPrivateTab() {
        openPage("https://open.example/", "Open page")
        val id = openPage("https://secret.example/", "Secret page", isPrivate = true)
        browserVm.openNewTab(isPrivate = true)
        launch()
        composeRule.onNode(hasTestTag("tab_bar_item_$id") and hasContentDescription("Secret page, private")).assertIsDisplayed()
        save("laptop-rail")
        composeRule.onNode(hasText("Private") and hasAnyAncestor(hasTestTag("address_pill"))).assertIsDisplayed()
        composeRule.runOnUiThread { browserVm.setTabRailExpanded(true) }
        composeRule.onNodeWithText("Private · Secret page").assertIsDisplayed()
        save("laptop-rail-expanded")
    }

    @Test
    fun phone_moreMenu_reopensTheClosedTab_andIsOffWithNoneLeft() {
        val id = openPage("https://one.example/", "One")
        browserVm.closeTab(id)
        launch()
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_reopen_closed_tab").performScrollTo().performClick()
        assertEquals("https://one.example/", browserVm.uiState.value.activeTab!!.url)

        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_reopen_closed_tab").performScrollTo().assertIsNotEnabled()
    }

    @Test
    fun phone_history_listsTheTabsClosedLast_andOpensOneAgain() {
        val ids = (1..7).map { openPage("https://site$it.example/", "Site $it") }
        ids.forEach(browserVm::closeTab)
        browserVm.openSettings(SettingsSection.HISTORY)
        launch()
        composeRule.onNodeWithText("Recently closed").assertIsDisplayed()
        composeRule.onNodeWithTag("closed_tab_${ids[6]}").assertHeightIsAtLeast(48.dp)
        composeRule.onNodeWithTag("closed_tab_${ids[1]}").assertDoesNotExist()
        save("phone-history")

        composeRule.onNodeWithTag("closed_tab_${ids[5]}").performClick()
        assertEquals("https://site6.example/", browserVm.uiState.value.activeTab!!.url)
    }

    @Test
    fun phone_history_withOnlyClosedTabs_canStillBeCleared() {
        browserVm.closeTab(openPage("https://one.example/", "One"))
        browserVm.removeHistoryEntry("https://other.example/")
        browserVm.openSettings(SettingsSection.HISTORY)
        launch()
        composeRule.onNodeWithTag("history_clear").performClick()
        composeRule.onNodeWithText("recently closed tabs", substring = true).assertIsDisplayed()
        composeRule.onNodeWithText("Clear").performClick()
        composeRule.onNodeWithText("Recently closed").assertDoesNotExist()
        assertTrue(browserVm.closedTabs.value.isEmpty())
    }

    @Test
    fun phone_anExtension_canBeLetIntoPrivateTabs() {
        extensionManager.installedExtensions.value = listOf(
            InstalledExtension("notes@example.com", "Notes", "1.0", "Keeps notes", enabled = true),
            InstalledExtension("no@example.com", "Not in private", "1.0", "", enabled = true, canWorkInPrivateTabs = false)
        )
        browserVm.openSettings(SettingsSection.EXTENSIONS)
        launch()
        val name = composeRule.onNodeWithText("Notes").performScrollTo().getUnclippedBoundsInRoot()
        val row = composeRule.onNodeWithTag("extension_private_notes@example.com").getUnclippedBoundsInRoot()
        assertTrue("the row is under the extension's name, not over it", row.top >= name.bottom)
        composeRule.onNodeWithTag("extension_private_no@example.com").assertDoesNotExist()
        composeRule.onNodeWithTag("extension_private_notes@example.com").performScrollTo().assertIsOff().performClick()
        composeRule.onNodeWithTag("extension_private_notes@example.com").assertIsOn()
        assertTrue(extensionManager.installedExtensions.value.first().worksInPrivateTabs)
        save("phone-extensions")
    }

    @Test
    fun theKeyboard_isAskedNotToLearn_onlyInAPrivateTab() {
        val isPrivate = mutableStateOf(false)
        val text = mutableStateOf("")
        lateinit var view: android.view.View
        composeRule.setContent {
            view = LocalView.current
            PrivateTyping(isPrivate.value) {
                BasicTextField(text.value, { text.value = it }, Modifier.testTag("field"))
            }
        }
        fun asksNotToLearn(): Boolean {
            composeRule.waitForIdle()
            val info = EditorInfo()
            composeRule.runOnUiThread { view.onCreateInputConnection(info) }
            assertTrue("a text field has the keyboard", info.inputType != InputType.TYPE_NULL)
            return info.imeOptions and EditorInfo.IME_FLAG_NO_PERSONALIZED_LEARNING != 0
        }
        composeRule.onNodeWithTag("field").performClick()
        assertFalse(asksNotToLearn())
        composeRule.runOnUiThread { isPrivate.value = true }
        assertTrue(asksNotToLearn())
        composeRule.onNodeWithTag("field").performTextInput("still typed")
        assertEquals("still typed", text.value)
    }

    private fun keepNotesOut() {
        extensionManager.installedExtensions.value = listOf(
            InstalledExtension("notes@example.com", "Notes", "1.0", "", enabled = true, hasBrowserAction = true, isKeptFromPage = true),
            InstalledExtension("vpn@example.com", "VPN", "1.0", "", enabled = true, hasBrowserAction = true, worksInPrivateTabs = true)
        )
        openPage("https://secret.example/", "Secret page", isPrivate = true)
    }

    @Test
    fun phone_anExtensionKeptOutOfPrivateTabs_isOffInTheMenu_andSaysWhy() {
        keepNotesOut()
        launch()
        composeRule.onNodeWithTag("more_button").performClick()
        composeRule.onNodeWithTag("menu_extension_vpn@example.com").performScrollTo().assertIsEnabled()
        composeRule.onNodeWithTag("menu_extension_notes@example.com").performScrollTo().assertIsNotEnabled()
        composeRule.onNodeWithText("Doesn't work in private tabs").assertIsDisplayed()
        save("phone-extension-off")
    }

    @Test
    @Config(sdk = [34], qualifiers = LAPTOP)
    fun laptop_anExtensionKeptOutOfPrivateTabs_opensItsMenuInstead_whichSaysWhy() {
        keepNotesOut()
        launch()
        composeRule.onNodeWithTag("rail_extension_notes@example.com").performClick()
        assertTrue(extensionManager.triggeredActionIds.isEmpty())
        composeRule.onNodeWithTag("menu_extension_notes@example.com").assertIsNotEnabled()
        composeRule.onNodeWithText("Doesn't work in private tabs").assertIsDisplayed()
        composeRule.onNodeWithText("Manage extensions").assertIsDisplayed()
        save("laptop-extension-off")
    }
}

private const val LONG_SITE = "a-rather-long-name.accounts.example"
private const val PHONE = "w360dp-h640dp-port-xhdpi"
private const val LAPTOP = "w1280dp-h800dp-land-xhdpi"
