package com.rembrowser.rembrowse.ui

import android.Manifest
import android.content.Intent
import android.provider.Settings
import androidx.compose.foundation.layout.Column
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsOn
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.assertTouchHeightIsEqualTo
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.fakes.InterfaceBrowser
import com.rembrowser.rembrowse.fakes.InterfaceWindow
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.ExtensionPopupState
import com.rembrowser.rembrowse.model.GroupedTabs
import com.rembrowser.rembrowse.model.HomePage
import com.rembrowser.rembrowse.model.InterfaceSize
import com.rembrowser.rembrowse.model.SettingsSection
import com.rembrowser.rembrowse.model.SitePermissionEntry
import com.rembrowser.rembrowse.model.SitePermissionKind
import com.rembrowser.rembrowse.model.SitePermissionState
import com.rembrowser.rembrowse.model.SshHost
import com.rembrowser.rembrowse.model.TabGroup
import com.rembrowser.rembrowse.model.TabGroupColors
import com.rembrowser.rembrowse.model.TerminalTarget
import com.rembrowser.rembrowse.ui.components.SitePermissionActions
import com.rembrowser.rembrowse.ui.components.SitePermissionsSection
import com.rembrowser.rembrowse.ui.components.TabGroupEdit
import com.rembrowser.rembrowse.ui.components.TabGroupEditor
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** "Interface size" on RemBrowse's own screen: choosing it, what stays, and what it leaves alone. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
class InterfaceSizeUiTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private val app = InterfaceBrowser()

    @After
    fun tearDown() = app.close()

    private fun node(tag: String) = composeRule.onNodeWithTag(tag)
    private fun size(percent: Int) = node("interface_size_$percent")
    private val SemanticsNodeInteraction.top get() = fetchSemanticsNode().positionInRoot.y
    private val SemanticsNodeInteraction.width get() = fetchSemanticsNode().size.width
    private val SemanticsNodeInteraction.height get() = fetchSemanticsNode().size.height

    /** How large the interface is drawn, in percent, by its toolbar. */
    private val shown get() = (node("toolbar").fetchSemanticsNode().layoutInfo.density.density / app.window.realDensity * 100).toInt()

    private fun choose(percent: Int) {
        composeRule.runOnUiThread { app.browser.setInterfaceSize(percent) }
        composeRule.waitForIdle()
    }

    @Test
    fun chosenInSettings_itShowsAtOnce_andTheButtonsStayWhereTheyAre() {
        app.browser.openSettings(SettingsSection.APPEARANCE)
        app.show()
        size(100).performScrollTo().assertIsOn()
        val top = node("setting_interface_size").top
        fun press(percent: Int) {
            size(percent).performClick()
            composeRule.waitForIdle()
            assertEquals(percent, shown)
            size(percent).assertIsOn().assertIsDisplayed()
        }
        for (percent in listOf(110, 125, 150, 125, 100)) {
            press(percent)
            assertEquals("At $percent", top, node("setting_interface_size").top, 1f)
        }
        // At 80% there is too little above them to scroll by
        press(80)
        press(100)
        assertEquals(100, app.browser.uiState.value.settings.interfaceSize)
        node("interface_size_notice").assertDoesNotExist()
    }

    @Test
    fun aPageBesideTheSettings_isNeitherLoadedNorMadeAgain() {
        app.browser.navigatePane(0, "https://example.com/")
        app.browser.splitCurrentTab(currentOnLeft = true)
        app.browser.focusPane(1)
        app.browser.openSettings(SettingsSection.APPEARANCE)
        app.show()
        val (tab, page) = app.pages.single()
        val session = app.engine.sessions.getValue(tab)
        val loads = session.loadedUrls.toList()
        val room = page.width + node("tab_rail").width
        for (percent in InterfaceSize.STEPS) {
            choose(percent)
            assertEquals(percent, shown)
            assertEquals("One view all along", 1, app.pages.size)
            assertTrue(page.isAttachedToWindow)
            assertEquals("Its density is the screen's", 1f, page.resources.displayMetrics.density, 0f)
            // It has the pane to itself, which the larger rail and gaps take their part of
            assertTrue("$percent: ${page.width} of $room px", page.width in room / 2..room)
        }
        assertEquals(session, app.engine.sessions.getValue(tab))
        assertEquals(loads, session.loadedUrls)
        assertEquals(0, session.reloadCount)
    }

    @Test
    @Config(qualifiers = "w1024dp-h768dp-land-mdpi")
    fun typedText_isKept_inTheAddressBarAndInSettings() {
        app.browser.openSettings(SettingsSection.TABS)
        app.browser.setShowHomeButton(true)
        app.browser.setHomePage(HomePage.CUSTOM)
        app.show()
        node("home_page_field").performScrollTo().performTextInput("half typed")
        node("omnibox_input").performClick().performTextInput("and this")
        fun besideTheSections() = node("home_page_field").fetchSemanticsNode().positionInRoot.x > 200 * shown / 100
        // 683 dp are left at 150%, where the sections no longer fit beside the settings
        for (percent in listOf(125, 150, 80)) {
            choose(percent)
            assertEquals("$percent", percent != 150, besideTheSections())
            node("home_page_field").assertTextContains("half typed")
            node("omnibox_input").assertTextContains("and this")
        }
    }

    @Test
    fun aPage_keepsTheKeyboard_whenTheSizeChanges() {
        app.browser.navigatePane(0, "https://example.com/")
        app.show()
        val page = app.pages.single().second
        composeRule.runOnIdle { assertTrue(page.isFocused) }
        for (percent in listOf(125, 150, 80)) {
            choose(percent)
            composeRule.runOnIdle { assertTrue("At $percent%", page.isFocused) }
        }
    }

    /** What RemBrowseScreen sets on the window's Compose view reaches it here too, inside a layout and with a context of its own. */
    @Test
    fun aMouseClickBesideTheAddressBar_leavesItTheKeyboard_atEverySize() {
        app.browser.navigatePane(0, "https://example.com/")
        app.show()
        node("omnibox_input").performClick().performTextInput("half typed")
        for (percent in listOf(100, 150, 80)) {
            choose(percent)
            // In its corner, where the rail has nothing to press
            node("tab_rail").performMouseInput { click(Offset(1f, bottom - 2f)) }
            node("omnibox_input").assertIsFocused().assertTextContains("half typed")
        }
    }

    /** Chooses sizes with the keyboard, which stays on them, and gives the height of the buttons at each. */
    private fun chooseWithTheKeyboard(vararg percents: Int): List<Int> {
        app.browser.openSettings(SettingsSection.APPEARANCE)
        app.show()
        composeRule.runOnUiThread { app.inputModes.requestInputMode(InputMode.Keyboard) }
        return percents.map { percent ->
            size(percent).performScrollTo().requestFocus()
            val top = node("setting_interface_size").top
            size(percent).performKeyInput { pressKey(Key.Enter) }
            composeRule.waitForIdle()
            assertEquals(percent, shown)
            size(percent).assertIsOn().assertIsFocused().assertIsDisplayed()
            val height = node("setting_interface_size").height
            // Where they were, or as low as all of them are in sight
            // (at 80% there is too little above them to scroll by)
            val expected = minOf(top, app.window.view.height - height.toFloat())
            if (percent != 80) assertEquals("At $percent", expected, node("setting_interface_size").top, 1f)
            height * 100 / percent
        }
    }

    /** At 150% the settings have their other form, with the sections above the page. */
    @Test
    @Config(qualifiers = "w1024dp-h768dp-land-mdpi")
    fun theKeyboard_staysOnTheSizeChosenWithIt() {
        chooseWithTheKeyboard(150, 80, 150, 100)
    }

    /** The buttons for the sizes are then made anew. */
    @Test
    @Config(qualifiers = "w480dp-h800dp-port-mdpi")
    fun theKeyboard_staysOnTheSize_whenTheSizesNeedASecondLine() {
        val (twoLines, oneLine) = chooseWithTheKeyboard(150, 80, 150, 100)
        assertTrue("$twoLines dp, and $oneLine dp", twoLines > oneLine * 1.5f)
    }

    @Test
    @Config(qualifiers = "w700dp-h900dp-port-mdpi")
    fun aWindowThatBecomesPhoneSized_keepsItsPageAndWhatIsTyped() {
        app.browser.navigatePane(0, "https://example.com/")
        app.show()
        node("tab_rail").assertExists()
        node("omnibox_input").performClick().performTextInput("typed")
        choose(150)
        node("tab_rail").assertDoesNotExist()
        node("omnibox_input").assertTextContains("typed")
        choose(100)
        node("tab_rail").assertExists()
        node("omnibox_input").assertTextContains("typed")
        assertEquals(1, app.pages.size)
        assertTrue(app.pages.single().second.isAttachedToWindow)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    fun onAPhone_theSizesThatDoNotFitAreOff_andTheSettingSaysSo() {
        app.browser.openSettings(SettingsSection.APPEARANCE)
        app.show()
        node("interface_size_notice").performScrollTo().assertTextEquals("Sizes above 110% don't fit in this window.")
        size(125).assertIsNotEnabled()
        size(150).assertIsNotEnabled()
        size(110).assertIsEnabled().performClick()
        composeRule.waitForIdle()
        assertEquals(110, shown)
        size(100).assertIsDisplayed().performClick()
        composeRule.waitForIdle()
        assertEquals(100, shown)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    fun aSizeChosenInALargerWindow_isUsedAsFarAsItFits_and100IsOnePressAway() {
        app.browser.setInterfaceSize(150)
        app.browser.openSettings(SettingsSection.APPEARANCE)
        app.show()
        assertEquals(110, shown)
        node("interface_size_notice").performScrollTo()
            .assertTextEquals("150% doesn't fit in this window, so 110% is used here.")
        size(150).assertIsOn()
        size(100).performScrollTo().assertIsEnabled().performClick()
        composeRule.waitForIdle()
        assertEquals(100, shown)
        assertEquals(100, app.browser.uiState.value.settings.interfaceSize)
    }

    @Test
    fun inAnyWindow_theWayBackIsInReach() {
        app.browser.setInterfaceSize(150)
        app.browser.openSettings(SettingsSection.APPEARANCE)
        app.show()
        for ((width, height) in listOf(1280 to 480, 480 to 480, 640 to 360, 320 to 320, 220 to 220)) {
            RuntimeEnvironment.setQualifiers("w${width}dp-h${height}dp")
            composeRule.runOnUiThread {
                app.window.change {
                    screenWidthDp = width
                    screenHeightDp = height
                    smallestScreenWidthDp = minOf(width, height)
                }
                app.browser.setInterfaceSize(150)
            }
            composeRule.waitForIdle()
            size(100).performScrollTo().assertIsDisplayed().performClick()
            composeRule.waitForIdle()
            assertEquals("$width x $height", 100, app.browser.uiState.value.settings.interfaceSize)
        }
    }

    @Test
    fun thePalette_goesUpAndDownAndBack() {
        app.show()
        fun run(id: String) {
            composeRule.runOnUiThread { app.chrome.showCommandPalette = true }
            composeRule.waitForIdle()
            node("command_palette_input").performTextInput("interface")
            node("palette_$id").performClick()
            composeRule.waitForIdle()
        }
        run("interface_larger")
        assertEquals(110, shown)
        run("interface_larger")
        assertEquals(125, shown)
        run("interface_smaller")
        assertEquals(110, shown)
        run("interface_standard")
        assertEquals(100, shown)
    }

    @Test
    fun alongTheRail_aTabGoesWhereTheLineShows_atEverySize() {
        app.show()
        val browser = app.browser
        lateinit var ids: List<String>
        composeRule.runOnUiThread {
            ids = listOf("a", "b", "c").map { browser.openNewTab("https://$it.example.com/") }
            browser.addTabToGroup(ids[1], browser.createTabGroup(ids[0], "Work", "blue")!!)
        }
        fun bounds(tag: String) = node(tag).fetchSemanticsNode().boundsInRoot
        val (first, second, dragged) = ids.map { "tab_bar_item_$it" }
        for (percent in listOf(80, 100, 150)) {
            choose(percent)
            node(dragged).performMouseInput {
                moveTo(center)
                press()
                moveBy(Offset(0f, 30f))
            }
            val at = bounds(dragged)
            val over = bounds(first)
            node(dragged).performMouseInput { moveTo(Offset(over.center.x - at.left, over.top + over.height * 0.8f - at.top)) }
            composeRule.waitForIdle()
            val line = bounds("tab_rail_list").top + app.chrome.tabDrag.railTarget!!.lineY!!
            assertTrue("At $percent% between the two: $line", line > over.bottom - 1 && line < bounds(second).top + 1)
            node(dragged).performMouseInput { release() }
            composeRule.waitForIdle()
            assertEquals("At $percent%", listOf(ids[0], ids[2], ids[1]), browser.uiState.value.tabs.filter { it.groupId != null }.map { it.id })
            composeRule.runOnUiThread { browser.removeTabFromGroup(ids[2]) }
        }
    }

    @Test
    fun aGroupsHeadingClicked_staysUnderThePointer_atEverySize() {
        app.show()
        val browser = app.browser
        lateinit var heading: String
        lateinit var last: String
        composeRule.runOnUiThread {
            val tabs = (1..30).map { browser.openNewTab("https://$it.example.com/") }
            val group = browser.createTabGroup(tabs[25], "Work", "blue")!!
            tabs.drop(26).forEach { browser.addTabToGroup(it, group) }
            browser.selectTab(tabs[0])
            heading = "rail_group_$group"
            last = "tab_bar_item_${tabs.last()}"
        }
        for (percent in listOf(80, 100, 125, 150)) {
            choose(percent)
            node("tab_rail_list").performScrollToNode(hasTestTag(last))
            val at = node(heading).assertIsDisplayed().fetchSemanticsNode().boundsInRoot
            repeat(2) {
                node(heading).performMouseInput { click() }
                composeRule.waitForIdle()
                assertEquals("At $percent%", at, node(heading).fetchSemanticsNode().boundsInRoot)
            }
        }
    }

    /** In a window with room for the menu below the pointer at every size. */
    @Test
    @Config(qualifiers = "w1280dp-h1200dp-land-mdpi")
    fun theMenuOfTheRailsEmptyPart_opensWhereItWasClicked_atEverySize() {
        app.show()
        for (percent in InterfaceSize.STEPS) {
            choose(percent)
            val rail = node("tab_rail").fetchSemanticsNode().boundsInRoot
            val at = Offset(rail.center.x, node("new_tab_button").fetchSemanticsNode().boundsInRoot.bottom + 40f)
            assertTrue("At $percent% there is an empty part", at.y < rail.bottom)
            composeRule.onNode(isRoot() and hasAnyDescendant(hasTestTag("tab_rail"))).performMouseInput {
                moveTo(at)
                press(MouseButton.Secondary)
                release(MouseButton.Secondary)
            }
            composeRule.waitForIdle()
            val first = node("empty_menu_new_tab").fetchSemanticsNode().positionOnScreen
            // The first row starts a little inside the menu, which hangs from the pointer
            assertEquals("At $percent%", at.x, first.x, 12f * percent / 100)
            assertEquals("At $percent%", at.y, first.y, 12f * percent / 100)
            node("empty_menu_new_tab").performClick()
            composeRule.waitForIdle()
            node("empty_part_menu").assertDoesNotExist()
        }
    }

    /** The narrowest the switcher's header gets: the workspace's name and how many tabs it has are there in full. */
    @Test
    @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun onAnEnlargedPhone_theWorkspacesNameIsReadInFull_besideItsTabs() {
        app.browser.setInterfaceSize(110)
        app.show()
        composeRule.runOnUiThread {
            app.browser.createWorkspace("Reading list", "book")
            app.browser.openNewTab("https://a.example.com/")
            app.chrome.showTabSwitcher = true
        }
        composeRule.waitForIdle()
        val drawn = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText("Reading list", useUnmergedTree = true).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(drawn) }
        assertTrue("The name is cut off", drawn.single().run { size.width >= multiParagraph.maxIntrinsicWidth })
        val count = composeRule.onNodeWithText("2 open tabs").assertIsDisplayed().getUnclippedBoundsInRoot()
        val button = node("switcher_workspace_button").getUnclippedBoundsInRoot()
        assertTrue("$button beside $count", button.right <= count.left)
        node("switcher_workspace_button").assertTouchHeightIsEqualTo(48.dp)
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    fun onAnEnlargedPhone_everyGroupColourIsAFingerWide() {
        val groups = GroupedTabs(listOf(BrowserTab(id = "t", groupId = "g")), listOf(TabGroup("g", "Work", "blue")))
        val window = InterfaceWindow(110) {
            RemBrowseTheme { TabGroupEditor(TabGroupEdit.Recolour("g"), groups, { _, _, _ -> }, { _, _ -> }, { _, _ -> }, {}) }
        }
        val dialog = node("group_editor").getUnclippedBoundsInRoot()
        for (colour in TabGroupColors.keys) {
            val cell = node("group_colour_$colour").assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$colour: $cell", cell.width >= 44.dp && cell.height >= 48.dp && cell.right <= dialog.right)
        }
        window.close()
    }

    @Test
    @Config(qualifiers = "w360dp-h640dp-port-xhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun onAnEnlargedPhone_withLargeText_aGroupsHeadingIsReadInFull() {
        RuntimeEnvironment.setFontScale(2f)
        app.browser.setInterfaceSize(110)
        app.show()
        composeRule.runOnUiThread {
            app.browser.createTabGroup(app.browser.uiState.value.tabs.single().id, "", "rose")
            app.chrome.showTabSwitcher = true
        }
        for (text in listOf("Rose group", "1 tab")) {
            val drawn = mutableListOf<TextLayoutResult>()
            composeRule.onNodeWithText(text, useUnmergedTree = true).assertIsDisplayed()
                .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(drawn) }
            assertTrue("\"$text\" is cut off", drawn.single().run { size.width >= multiParagraph.maxIntrinsicWidth })
        }
    }

    @Test
    fun aTerminalsText_keepsItsSize_andItsBarScales() {
        val target = TerminalTarget.SavedHost(
            app.terminal.saveHost(SshHost(id = "", label = "Home", hostname = "home.example", username = "me"), password = "secret").id
        )
        app.browser.openTerminal(target)
        app.show()
        val terminal = app.terminalView
        val text = terminal.textSizePx
        val bar = node("terminal_header").height
        choose(150)
        assertEquals(text, terminal.textSizePx, 0f)
        assertEquals(1f, terminal.resources.displayMetrics.density, 0f)
        assertEquals(bar * 1.5f, node("terminal_header").height.toFloat(), 1f)
    }

    /** What the interface is made with is not the activity itself, and would start them as a task of their own. */
    @Test
    fun androidsNotificationSettings_openInTheSameTask_soThatBackReturns() {
        val android = shadowOf(RuntimeEnvironment.getApplication())
        android.denyPermissions(Manifest.permission.POST_NOTIFICATIONS)
        val window = InterfaceWindow(100) {
            RemBrowseTheme {
                Column {
                    SitePermissionsSection(
                        listOf(SitePermissionEntry("https://example.com", "example.com", SitePermissionKind.NOTIFICATIONS, SitePermissionState.ALLOW)),
                        SitePermissionActions()
                    )
                }
            }
        }
        node("site_permissions_open_notification_settings").performClick()
        val settings = android.nextStartedActivity
        assertEquals(Settings.ACTION_APP_NOTIFICATION_SETTINGS, settings.action)
        assertEquals(0, settings.flags and Intent.FLAG_ACTIVITY_NEW_TASK)
        window.close()
    }

    @Test
    fun anExtensionsPopup_keepsTheSizeItsPageAskedFor_inALargerFrame() {
        app.show()
        fun page(): Pair<Int, Int> {
            composeRule.mainClock.advanceTimeBy(1_000)
            return node("extension_popup_page").let { it.width to it.height }
        }
        app.extensions.activePopup.value =
            ExtensionPopupState("a@example", "Example", "popup-a", contentWidth = 300, contentHeight = 200)
        assertEquals(300 to 200, page())
        for (percent in listOf(80, 125, 150)) {
            choose(percent)
            val (width, height) = page()
            assertEquals("$percent", 300f, width.toFloat(), 1f)
            assertEquals("$percent", 200f, height.toFloat(), 1f)
        }
    }

    @Test
    fun aPagesMenu_opensWhereThePageWasClicked() {
        app.browser.navigatePane(0, "https://example.com/")
        app.show()
        val (tab, page) = app.pages.single()
        for (percent in InterfaceSize.STEPS) {
            choose(percent)
            // A picture's menu, which has room below at every size
            composeRule.runOnUiThread { app.engine.sessions.getValue(tab).simulateContextMenu(mediaUrl = "https://example.com/a.png") }
            composeRule.waitForIdle()
            val (left, top) = IntArray(2).also(page::getLocationOnScreen)
            val menu = node("page_context_menu").fetchSemanticsNode().positionOnScreen
            // At 120 x 80 of the page's pixels; the list starts a little below the top of its menu
            assertEquals("$percent", left + 120f, menu.x, 2f)
            assertEquals("$percent", top + 80f, menu.y, 12f * percent / 100)
            composeRule.runOnUiThread { app.browser.dismissPageMenu() }
            composeRule.waitForIdle()
        }
    }

    @Test
    fun pagesHiddenUnderAFullscreenOne_keepTheirPixels() {
        app.browser.navigatePane(0, "https://example.com/")
        app.browser.splitCurrentTab(currentOnLeft = true)
        app.browser.navigatePane(1, "https://example.org/")
        app.show()
        val (tab, _) = app.pages.first { (id, _) -> app.engine.sessions.getValue(id).loadedUrls.last().contains("example.com") }
        val hidden = app.pages.first { (id, _) -> id != tab }.second
        val size = hidden.width to hidden.height
        composeRule.runOnUiThread { app.engine.sessions.getValue(tab).simulateFullScreen(true) }
        composeRule.waitForIdle()
        for (percent in listOf(125, 80, 150)) {
            choose(percent)
            assertEquals("$percent", size, hidden.width to hidden.height)
        }
    }
}
