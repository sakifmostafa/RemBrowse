package com.rembrowser.rembrowse.ui

import android.os.SystemClock
import android.view.KeyEvent
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composer
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.CompositionTracer
import androidx.compose.runtime.InternalComposeTracingApi
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotFocused
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollAction
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDialog
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
import com.rembrowser.rembrowse.model.BrowserSettings
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.TabMedia
import com.rembrowser.rembrowse.model.Workspace
import com.rembrowser.rembrowse.model.asLine
import com.rembrowser.rembrowse.model.assertWorkspacesHold
import com.rembrowser.rembrowse.model.tabsOf
import com.rembrowser.rembrowse.model.workspace
import com.rembrowser.rembrowse.model.workspacesFrom
import com.rembrowser.rembrowse.ui.components.LocalSiteIconsEnabled
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import com.rembrowser.rembrowse.viewmodel.DownloadsViewModel
import com.rembrowser.rembrowse.viewmodel.ExtensionsViewModel
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.cancel
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Workspaces on screen: the button and the menus of the rail and of a phone's tab switcher, the
 * dialogs, and what a search says of tabs elsewhere. The rules themselves are in WorkspacesTest.
 *
 * A state is written as there: `>a! w:b | c *d` is a workspace in front with the tab a in its pane
 * and b in the group w, and another with c and the private tab d. They are called Work, Home and
 * Reading here, in this order, and have the ids 1, 2 and 3.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
class WorkspacesUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val chrome = BrowserChromeState()
    private lateinit var engine: FakeBrowserEngine
    private lateinit var browserVm: BrowserViewModel

    /** The size the screen is given, or the whole window when null. */
    private val windowSize = mutableStateOf<DpSize?>(null)

    /** The ids the view model gives next, before it makes up its own. */
    private val nextIds = ArrayDeque<String>()
    private var madeUpIds = 0

    @After
    fun tearDown() {
        uiScope.cancel()
    }

    private val known = listOf(Workspace("1", "Work", "work"), Workspace("2", "Home", "home"), Workspace("3", "Reading", "book"))

    private fun launch(line: String = ">a b | c d", collapsed: String = "", railExpanded: Boolean = false, workspaces: List<Workspace> = known) {
        val written = workspacesFrom(line, collapsed)
        // Private tabs are never restored, so they are opened here instead
        val (private, saved) = written.tabs.partition { it.isPrivate }
        engine = FakeBrowserEngine()
        browserVm = BrowserViewModel(
            engine,
            FakeBrowserStateRepository(
                PersistedBrowserState(
                    tabs = saved.map { if (it.id.startsWith("new")) it else it.copy(url = "https://${it.id}.example/", title = "Page ${it.id}") },
                    paneTabIds = written.paneTabIds,
                    layout = written.layout,
                    tabGroups = written.tabGroups,
                    settings = BrowserSettings(tabRailExpanded = railExpanded),
                    workspaces = written.workspaces.map { there -> workspaces.first { it.id == there.id } },
                    workspaceId = written.workspaceId,
                    otherPanes = written.otherPanes
                )
            ),
            idGenerator = { nextIds.removeFirstOrNull() ?: "made${madeUpIds++}" }
        )
        private.forEach { tab ->
            browserVm.goToWorkspace(tab.workspaceId)
            val shown = state.activeTabId!!
            nextIds += tab.id
            browserVm.openNewTab("https://${tab.id}.example/", isPrivate = true)
            browserVm.selectTab(shown)
        }
        browserVm.goToWorkspace(written.workspaceId)
        val extVm = ExtensionsViewModel(FakeExtensionManager(), FakeAmoApiClient(), uiScope)
        val downloadsVm = DownloadsViewModel(
            storage = FakeDownloadStorage(),
            history = FakeDownloadHistoryStore(emptyList()),
            scope = uiScope,
            ioDispatcher = Dispatchers.Unconfined
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
                RemBrowseTheme {
                    Box(windowSize.value?.let { Modifier.size(it) } ?: Modifier) {
                        RemBrowseScreen(
                            browserViewModel = browserVm,
                            extensionsViewModel = extVm,
                            downloadsViewModel = downloadsVm,
                            chrome = chrome,
                            versionName = "test",
                            onPickLocalXpi = {},
                            paneViewport = { tab, modifier -> Box(modifier) { Text("Viewport:${tab.id}") } },
                            extensionPopupContent = { Box(it) }
                        )
                    }
                }
            }
        }
        composeRule.waitForIdle()
    }

    private val state get() = browserVm.uiState.value

    private fun assertLine(expected: String, message: String = "") {
        assertEquals(message, expected, state.asLine())
        assertWorkspacesHold(state, message)
    }

    private fun node(tag: String) = composeRule.onNodeWithTag(tag)
    private fun unmerged(tag: String) = composeRule.onNodeWithTag(tag, useUnmergedTree = true)
    private fun tabNode(id: String) = node("tab_bar_item_$id")
    private fun bounds(tag: String) = node(tag).fetchSemanticsNode().boundsInRoot

    private fun click(tag: String) {
        node(tag).performClick()
        composeRule.waitForIdle()
    }

    private fun SemanticsNodeInteraction.rightClick() {
        performMouseInput {
            moveTo(center)
            press(MouseButton.Secondary)
            release(MouseButton.Secondary)
        }
        composeRule.waitForIdle()
    }

    private fun assertState(node: SemanticsNodeInteraction, expected: String) {
        node.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, expected))
    }

    /** As Android's Back does: the key goes to the window in front, which an open menu is. */
    private fun back() {
        composeRule.runOnUiThread {
            val now = SystemClock.uptimeMillis()
            val menu = WindowInspector.getGlobalWindowViews().last()
            for (action in listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP)) {
                menu.dispatchKeyEvent(KeyEvent(now, now, action, KeyEvent.KEYCODE_BACK, 0))
            }
        }
        composeRule.waitForIdle()
    }

    private fun play(tabId: String) {
        val inFront = state.workspaceId
        browserVm.goToWorkspace(state.tabs.first { it.id == tabId }.workspaceId)
        // Its page is loaded when it is shown
        val shown = state.activeTabId!!
        browserVm.selectTab(tabId)
        engine.sessions.getValue(tabId).simulateMedia(TabMedia(playing = true))
        browserVm.selectTab(shown)
        browserVm.goToWorkspace(inFront)
        composeRule.waitForIdle()
    }

    // --- one is not worth a button ---

    @Test
    fun withOnlyOne_thereIsNothingButTheWaysToMakeASecond() {
        launch(">a w:b")
        node("workspace_button").assertDoesNotExist()

        tabNode("a").rightClick()
        node("menu_new_workspace").assertTextEquals("Move to new workspace…")
        node("menu_to_workspace").assertDoesNotExist()
        back()
        node("rail_group_w").rightClick()
        node("group_menu_rename").assertIsDisplayed()
        node("menu_new_workspace").assertDoesNotExist()
        node("menu_to_workspace").assertDoesNotExist()
        back()

        composeRule.runOnUiThread { chrome.showTabSwitcher = true }
        composeRule.waitForIdle()
        node("switcher_workspace_button").assertDoesNotExist()
        composeRule.onNodeWithText("2 open tabs").assertIsDisplayed()
    }

    // --- the button and its menu ---

    @Test
    fun theButton_saysWhichIsInFront_andItsMenuListsThemAll() {
        launch(">a b | c | d e *f", railExpanded = true)
        node("workspace_button").assertIsDisplayed().assertContentDescriptionEquals("Work, workspace")
        unmerged("workspace_title").assertTextEquals("Work")
        assertTrue("At the top, above the tab switcher", bounds("workspace_button").bottom <= bounds("tab_switcher_button").top)
        assertTrue("Tall enough for a finger", node("workspace_button").fetchSemanticsNode().touchBoundsInRoot.height >= 48f)

        click("workspace_button")
        node("workspace_menu_1").assertIsSelected().assertContentDescriptionEquals("Work, 2 tabs")
        node("workspace_menu_2").assertIsNotSelected().assertContentDescriptionEquals("Home, 1 tab")
        node("workspace_menu_3").assertIsNotSelected().assertContentDescriptionEquals("Reading, 3 tabs, private tabs open")
        listOf("new", "rename", "icon", "delete").forEach { node("workspace_menu_$it").assertIsDisplayed().assertIsEnabled() }
    }

    @Test
    fun onTheNarrowRail_theButtonIsAnIcon_andARightClickOpensItsMenuToo() {
        launch()
        node("workspace_button").assertIsDisplayed().assertContentDescriptionEquals("Work, workspace")
        node("workspace_button").rightClick()
        node("workspace_menu_2").assertIsDisplayed()
    }

    @Test
    fun choosingAnother_showsItsTabsAndItsPage() {
        launch(">a w:b | c d!")
        click("workspace_button")
        click("workspace_menu_2")
        assertLine("a! w:b | >c d!")
        node("workspace_menu_2").assertDoesNotExist()
        node("workspace_button").assertContentDescriptionEquals("Home, workspace")
        tabNode("c").assertIsDisplayed()
        tabNode("d").assertIsDisplayed()
        tabNode("a").assertDoesNotExist()
        node("rail_group_w").assertDoesNotExist()
        composeRule.onNodeWithText("Viewport:d").assertIsDisplayed()

        click("workspace_button")
        click("workspace_menu_2")
        assertLine("a! w:b | >c d!", "The one in front stays there")
    }

    /** Material's row gave the tick what the text left of the width: nothing, as this text fills it. */
    @Test
    fun theOneInFront_isTicked_besideTheCount_whateverItsName() {
        launch(">a b | c", workspaces = listOf(Workspace("1", "Everything there is to read this winter"), Workspace("2", "Home")))
        click("workspace_button")
        val row = bounds("workspace_menu_1")
        val tick = unmerged("menu_tick").assertIsDisplayed().fetchSemanticsNode()
        assertEquals("Whole", 18 * composeRule.density.density, tick.boundsInRoot.width, 1f)
        assertTrue(tick.boundsInRoot.right < row.right)
        val count = composeRule.onNodeWithText("2", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertTrue("$count beside ${tick.boundsInRoot}", count.right < tick.boundsInRoot.left)
        val otherCount = composeRule.onNodeWithText("1", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        assertEquals("The counts stand in one line", count.right, otherCount.right, 1f)
    }

    private fun many(count: Int, inFront: Int) = (1..count).joinToString(" | ") { (if (it == inFront) ">" else "") + "t$it" }

    private fun numbered(count: Int) = (1..count).map { Workspace("$it", "Number $it") }

    @Test
    @Config(qualifiers = "w1280dp-h800dp-land-mdpi-keysexposed-qwerty")
    fun amongMany_theMenuOpensAtTheOneInFront_andTheKeyboardStartsThere() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        launch(many(30, inFront = 22), workspaces = numbered(30))
        click("workspace_button")
        node("workspace_menu_22").assertIsDisplayed().assertIsSelected().assertIsFocused()
        node("workspace_menu_1").assertIsNotDisplayed()
        node("workspace_menu_22").performKeyInput { pressKey(Key.DirectionDown) }
        composeRule.waitForIdle()
        node("workspace_menu_23").assertIsFocused()
        back()

        // The first ones are in sight from the top
        browserVm.goToWorkspace("3")
        composeRule.waitForIdle()
        click("workspace_button")
        node("workspace_menu_1").assertIsDisplayed()
        node("workspace_menu_3").assertIsDisplayed().assertIsFocused()
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun onAPhone_amongMany_theMenuOpensAtTheOneInFront() {
        launch(many(30, inFront = 30), workspaces = numbered(30))
        openSwitcher()
        click("switcher_workspace_button")
        node("workspace_menu_30").assertIsDisplayed()
        node("workspace_menu_1").assertIsNotDisplayed()
    }

    @Test
    fun soundElsewhere_isOnTheButtonAndOnItsRow_andSoundHereOnItsRowOnly() {
        launch(">a b | c d | e")
        play("a")
        node("workspace_button").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.StateDescription))
        unmerged("workspace_button_sound").assertDoesNotExist()

        play("d")
        assertState(node("workspace_button"), "Playing sound in Home")
        unmerged("workspace_button_sound").assertIsDisplayed()
        play("e")
        assertState(node("workspace_button"), "Playing sound in Home, Reading")
        click("workspace_button")
        node("workspace_menu_1").assertContentDescriptionEquals("Work, 2 tabs, playing sound")
        node("workspace_menu_2").assertContentDescriptionEquals("Home, 2 tabs, playing sound")
    }

    /** How often each of [names] was composed while [act] ran, by the marks the compiler leaves for tracing. */
    @OptIn(InternalComposeTracingApi::class)
    private fun composedDuring(vararg names: String, act: () -> Unit): Map<String, Int> {
        val times = names.associateWithTo(LinkedHashMap()) { 0 }
        var isCounting = true
        Composer.setTracer(object : CompositionTracer {
            override fun traceEventStart(key: Int, dirty1: Int, dirty2: Int, info: String) {
                times.computeIfPresent(info.substringBefore(" (").substringAfterLast('.')) { _, before -> before + 1 }
            }
            override fun traceEventEnd() = Unit
            override fun isTraceInProgress() = isCounting
        })
        composeRule.runOnUiThread(act)
        composeRule.waitForIdle()
        isCounting = false
        return times
    }

    /** Each tile and card has the workspaces in its menu, and which of them play changes with every sound. */
    @Test
    fun soundThatStartsOrStops_drawsNoOtherTileAgain() {
        launch(">a! b w:c w:d | e f")
        play("b")
        play("e")
        for (inSwitcher in listOf(false, true)) {
            if (inSwitcher) openSwitcher()
            val tiles = if (inSwitcher) arrayOf("TabCard", "SwitcherGroupHeading") else arrayOf("RailTabItem", "RailGroupHeading")
            for (playing in listOf(false, true)) {
                val media = TabMedia(playing = true).takeIf { playing }
                val here = composedDuring(*tiles) { engine.sessions.getValue("b").simulateMedia(media) }
                assertEquals("b plays: $playing", mapOf(tiles[0] to 1, tiles[1] to 0), here)
                val elsewhere = composedDuring(*tiles) { engine.sessions.getValue("e").simulateMedia(media) }
                assertEquals("e plays: $playing", mapOf(tiles[0] to 0, tiles[1] to 0), elsewhere)
            }
        }
        // The menu is as of now all the same
        composeRule.runOnUiThread { chrome.showTabSwitcher = false }
        composeRule.waitForIdle()
        browserVm.renameWorkspace("2", "Garden")
        composeRule.waitForIdle()
        tabNode("a").rightClick()
        click("menu_to_workspace")
        node("menu_workspace_2").assertContentDescriptionEquals("Garden, 2 tabs, playing sound")
    }

    @Test
    fun onAShortWindow_theButtonScrollsWithTheTabs() {
        launch()
        node("workspace_button").assert(!hasAnyAncestor(hasTestTag("tab_rail_list")))
        windowSize.value = DpSize(740.dp, 360.dp)
        composeRule.waitForIdle()
        node("workspace_button").assertIsDisplayed().assert(hasAnyAncestor(hasTestTag("tab_rail_list")))
        assertTrue(bounds("workspace_button").bottom <= bounds("tab_switcher_button").top)
    }

    /** The expanded rail over the page of a narrower window. */
    @Test
    fun theRailOverThePage_staysOpen_toChooseATabThere() {
        launch()
        windowSize.value = DpSize(700.dp, 800.dp)
        composeRule.waitForIdle()
        click("tab_rail_toggle")
        assertTrue(chrome.tabRailOverlayOpen)
        click("workspace_button")
        click("workspace_menu_2")
        assertTrue(chrome.tabRailOverlayOpen)
        click("tab_bar_item_d")
        assertLine("a! b | >c d!")
        assertFalse(chrome.tabRailOverlayOpen)
    }

    private fun type(address: String) {
        click("omnibox_input")
        node("omnibox_input").performTextReplacement(address)
        composeRule.waitForIdle()
    }

    private fun typed() = node("omnibox_input").fetchSemanticsNode().config[SemanticsProperties.EditableText].text

    /** It was for the tab in front before, and Enter would send this one there. A tab moved elsewhere leaves that one in front. */
    @Test
    fun anAddressHalfTyped_staysBehind_whenAnotherWorkspaceComesInFront() {
        launch(">a b | c")
        type("exam")
        composeRule.runOnUiThread { browserVm.createWorkspace("One", "home", tabId = "b") }
        composeRule.waitForIdle()
        assertEquals("exam", typed())

        composeRule.runOnUiThread { browserVm.goToWorkspace("2") }
        composeRule.waitForIdle()
        node("omnibox_input").assertIsNotFocused()
        assertTrue(typed(), "c.example" in typed())

        type("exam")
        composeRule.runOnUiThread { browserVm.createWorkspace("Two", "home") }
        composeRule.waitForIdle()
        assertEquals("", typed())
    }

    /** Closing, the rail gives the keyboard back, and what was being typed: that was for the tab in front before. */
    @Test
    fun theRailOverThePage_leavesAHalfTypedAddress_behind() {
        launch()
        windowSize.value = DpSize(700.dp, 800.dp)
        composeRule.waitForIdle()
        type("exam")
        click("tab_rail_toggle")
        composeRule.runOnUiThread { chrome.closeTabRailOverlay() }
        composeRule.waitForIdle()
        assertEquals("exam", typed())

        click("tab_rail_toggle")
        click("workspace_button")
        click("workspace_menu_2")
        composeRule.runOnUiThread { chrome.closeTabRailOverlay() }
        composeRule.waitForIdle()
        node("omnibox_input").assertIsNotFocused()
        assertTrue(typed(), "c.example" in typed())
    }

    /** A notification, or an extension, can bring it in front at any time. */
    @Test
    fun aDrag_isCalledOff_whenAnotherWorkspaceComesInFront() {
        launch(">a! b w:c w:d | e! f")
        fun pickUp(tag: String) {
            val at = bounds(tag)
            node(tag).performMouseInput {
                moveTo(center)
                press()
                moveBy(Offset(0f, 12f))
                moveTo(Offset(center.x, bounds("tab_bar_item_a").top + 4f - at.top))
            }
            composeRule.waitForIdle()
            assertNotNull(tag, chrome.tabDrag.railTarget)
        }
        for (tag in listOf("tab_bar_item_b", "rail_group_w")) {
            pickUp(tag)
            browserVm.goToWorkspace("2")
            composeRule.waitForIdle()
            assertNull(tag, chrome.tabDrag.dragged)
            unmerged("tab_drag_ghost").assertDoesNotExist()
            tabNode("f").performMouseInput { release() }
            composeRule.waitForIdle()
            assertLine("a! b w:c w:d | >e! f", tag)
            browserVm.goToWorkspace("1")
            composeRule.waitForIdle()
        }
    }

    /** The list as it was left, whatever was scrolled in another one meanwhile. */
    @Test
    fun theRailsList_goesOnWhereItWasLeft() {
        fun many(name: String) = (1..30).joinToString(" ") { "$name$it" + if (it == 15) "!" else "" }
        launch(">${many("a")} | ${many("c")}")
        node("tab_rail_list").performMouseInput { scroll(180f) }
        composeRule.waitForIdle()
        val at = bounds("tab_bar_item_a15")
        node("tab_bar_item_a15").assertIsDisplayed()

        browserVm.goToWorkspace("2")
        composeRule.waitForIdle()
        node("tab_bar_item_c15").assertIsDisplayed()
        node("tab_rail_list").performMouseInput { scroll(-90f) }
        composeRule.waitForIdle()
        val there = bounds("tab_bar_item_c15")

        browserVm.goToWorkspace("1")
        composeRule.waitForIdle()
        assertEquals(at, bounds("tab_bar_item_a15"))
        browserVm.goToWorkspace("2")
        composeRule.waitForIdle()
        assertEquals(there, bounds("tab_bar_item_c15"))
    }

    /** The room kept under the list when a group folds is that list's own. */
    @Test
    fun theRoomLeftByAFoldedGroup_staysBehind() {
        val group = (1..30).joinToString(" ") { "w:b$it" }
        launch(">a $group z! | " + (1..30).joinToString(" ") { "c$it" + if (it == 30) "!" else "" })
        click("rail_group_w")
        browserVm.goToWorkspace("2")
        composeRule.waitForIdle()
        assertEquals("The last tab ends the list", bounds("tab_rail_list").bottom, bounds("tab_bar_item_c30").bottom, 8f)
        node("tab_rail_list").performMouseInput { scroll(2000f) }
        composeRule.waitForIdle()
        assertEquals("With nothing under it", bounds("tab_rail_list").bottom, bounds("tab_bar_item_c30").bottom, 8f)
    }

    // --- the dialogs ---

    @Test
    fun aNewOne_needsAName_takesTheIconChosen_andIsInFrontWithAStartPage() {
        launch()
        click("workspace_button")
        click("workspace_menu_new")
        node("workspace_dialog_confirm").assertIsNotEnabled()
        node("workspace_icon_workspace").assertIsSelected()
        node("workspace_name_field").performTextInput("   ")
        node("workspace_dialog_confirm").assertIsNotEnabled()
        node("workspace_name_field").performTextReplacement("Travel")
        click("workspace_icon_travel")
        click("workspace_dialog_confirm")

        node("workspace_dialog").assertDoesNotExist()
        assertEquals("Travel" to "travel", state.workspace.name to state.workspace.iconKey)
        assertTrue(state.tabsOf().single().isNewTabPage)
        assertEquals(3, state.workspaces.size)
        node("workspace_button").assertContentDescriptionEquals("Travel, workspace")
    }

    @Test
    fun enter_makesIt_onceItHasAName() {
        launch()
        click("workspace_button")
        click("workspace_menu_new")
        node("workspace_name_field").performKeyInput { pressKey(Key.Enter) }
        composeRule.waitForIdle()
        node("workspace_dialog").assertIsDisplayed()
        assertFalse("Its release goes to the dialog, which is still there", chrome.swallowNextEnterUp)
        node("workspace_name_field").performTextInput("Travel")
        node("workspace_name_field").performKeyInput { pressKey(Key.Enter) }
        composeRule.waitForIdle()
        node("workspace_dialog").assertDoesNotExist()
        assertEquals("Travel", state.workspace.name)
        assertTrue(chrome.swallowNextEnterUp)
    }

    @Test
    fun renaming_startsWithTheOldNameSelected_andTakesNoBlankOne() {
        launch()
        click("workspace_button")
        click("workspace_menu_rename")
        node("workspace_icon_picker").assertDoesNotExist()
        node("workspace_name_field").assertTextContains("Work").performTextInput(" ")
        node("workspace_dialog_confirm").assertIsNotEnabled()
        node("workspace_name_field").performTextInput("Office")
        click("workspace_dialog_confirm")
        assertEquals(listOf("Office", "Home"), state.workspaces.map { it.name })
    }

    @Test
    fun changingTheIcon_startsWithItsOwn() {
        launch()
        click("workspace_button")
        click("workspace_menu_icon")
        node("workspace_name_field").assertDoesNotExist()
        node("workspace_icon_work").assertIsSelected()
        click("workspace_icon_code")
        click("workspace_dialog_confirm")
        assertEquals(listOf(Workspace("1", "Work", "code"), known[1]), state.workspaces)
    }

    @Test
    fun deletingOneWithPagesOpen_asks_andSaysWhatBecomesOfThem() {
        launch(">a b *p | c")
        click("workspace_button")
        click("workspace_menu_delete")
        composeRule.onNodeWithText("Delete “Work”?").assertIsDisplayed()
        composeRule.onNodeWithText(
            "Its 3 tabs close. Reopen closed tab brings back 2 of them, one by one. Private tabs don't come back."
        ).assertIsDisplayed()
        composeRule.onNodeWithText("Cancel").performClick()
        composeRule.waitForIdle()
        assertLine(">a! b *p | c!")

        click("workspace_button")
        click("workspace_menu_delete")
        click("delete_workspace_confirm")
        node("delete_workspace_dialog").assertDoesNotExist()
        assertLine(">c!")
        node("workspace_button").assertDoesNotExist()
        composeRule.onNodeWithText("Viewport:c").assertIsDisplayed()
    }

    @Test
    fun deletingOneWithNothingOpen_doesNotAsk() {
        launch(">new1 | c")
        click("workspace_button")
        click("workspace_menu_delete")
        node("delete_workspace_dialog").assertDoesNotExist()
        assertLine(">c!")
    }

    @Test
    fun aSpaceHeldInAName_goesOnTyping() {
        launch()
        click("workspace_button")
        click("workspace_menu_rename")
        node("workspace_name_field").performTextInput("My")
        node("workspace_name_field").performKeyInput {
            keyDown(Key.Spacebar)
            advanceEventTime(1200)
            keyUp(Key.Spacebar)
        }
        composeRule.waitForIdle()
        node("workspace_name_field").assertTextContains("My   ", substring = true)
    }

    /** From a link in another app or a notification: the page would come up behind the question. */
    @Test
    fun aPageFromOutside_putsAnOpenQuestionAway() {
        launch(">a w:b | c")
        fun fromTheButton(command: String): () -> Unit = {
            click("workspace_button")
            click("workspace_menu_$command")
        }
        val questions = listOf(
            fromTheButton("new"), fromTheButton("rename"), fromTheButton("icon"), fromTheButton("delete"),
            {
                node("rail_group_w").rightClick()
                click("group_menu_rename")
            }
        )
        questions.forEachIndexed { index, ask ->
            ask()
            composeRule.onNode(isDialog()).assertExists("Question $index")
            composeRule.runOnUiThread {
                browserVm.selectTab("c")
                chrome.makeWayForPage()
            }
            composeRule.waitForIdle()
            composeRule.onNode(isDialog()).assertDoesNotExist()
            composeRule.onNodeWithText("Viewport:c").assertIsDisplayed()
            browserVm.goToWorkspace("1")
            composeRule.waitForIdle()
        }
        assertLine(">a! w:b | c!", "None of them was answered")
    }

    /** On its side, a phone with large text shows the name and the first icons, which end at a whole row. */
    @Test
    @Config(qualifiers = "w740dp-h360dp-land-xhdpi", fontScale = 1.5f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun onALowWindow_aLineShowsThatTheDialogGoesOn() {
        launch()
        openSwitcher()
        click("switcher_workspace_button")
        click("workspace_menu_new")
        val part = composeRule.onNode(hasScrollAction() and hasAnyAncestor(hasTestTag("workspace_dialog")) and hasAnyDescendant(hasTestTag("workspace_icon_picker")))
        // Whether there is one along the top and one along the bottom of what is in sight, as drawn
        fun linesAt(): Pair<Boolean, Boolean> {
            composeRule.waitForIdle()
            val node = part.fetchSemanticsNode()
            val screen = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
            val left = node.positionOnScreen.x.toInt() + 2
            val top = node.positionOnScreen.y.toInt()
            // Two pixels wide at this density; the third is the dialog's own colour
            fun isLine(edge: Int, inside: Int) = screen.getPixel(left, edge) != screen.getPixel(left, inside)
            val bottom = top + node.size.height - 1
            return isLine(top, top + 4) to isLine(bottom, bottom - 4)
        }
        assertEquals("More below only", false to true, linesAt())
        node("workspace_icon_book").performScrollTo()
        part.performScrollToNode(hasTestTag("workspace_icon_picker"))
        assertEquals("More above only", true to false, linesAt())
    }

    @Test
    fun aDialog_goesWithWhatItIsAbout() {
        launch(">a b | c")
        tabNode("b").rightClick()
        click("menu_to_workspace")
        click("menu_new_workspace")
        node("workspace_dialog").assertIsDisplayed()
        // A page can close its own tab
        composeRule.runOnUiThread { browserVm.closeTab("b") }
        composeRule.waitForIdle()
        node("workspace_dialog").assertDoesNotExist()
        assertEquals(2, state.workspaces.size)
    }

    // --- moving there ---

    @Test
    fun aTabsMenu_movesItToAnother_andTheViewStays() {
        launch(">a b | c d")
        tabNode("b").rightClick()
        click("menu_to_workspace")
        node("menu_workspaces_back").assertContentDescriptionEquals("Move to workspace, back to the menu")
        node("menu_workspace_1").assertDoesNotExist()
        node("menu_workspace_2").assertContentDescriptionEquals("Home, 2 tabs")
        node("tab_bar_close_b").assertDoesNotExist()

        click("menu_workspaces_back")
        node("tab_bar_close_b").assertIsDisplayed()
        click("menu_to_workspace")
        click("menu_workspace_2")
        assertLine(">a! | c! d b")
        tabNode("b").assertDoesNotExist()
        node("workspace_button").assertContentDescriptionEquals("Work, workspace")
    }

    @Test
    fun aHeadingsMenu_movesTheWholeGroup() {
        launch(">a w:b w:c | d")
        node("rail_group_w").rightClick()
        click("menu_to_workspace")
        node("group_menu_rename").assertDoesNotExist()
        click("menu_workspace_2")
        assertLine(">a! | d! w:b w:c")
    }

    @Test
    fun aTabOrAGroup_canGoIntoANewOne_whichStaysBehind() {
        launch(">a b w:c")
        tabNode("b").rightClick()
        click("menu_new_workspace")
        node("workspace_name_field").performTextInput("Travel")
        click("workspace_dialog_confirm")
        assertLine(">a! w:c | b!")
        node("workspace_button").assertContentDescriptionEquals("Work, workspace")

        node("rail_group_w").rightClick()
        click("menu_to_workspace")
        click("menu_new_workspace")
        node("workspace_name_field").performTextInput("Reading")
        click("workspace_dialog_confirm")
        assertLine(">a! | b! | w:c!")
        assertEquals(listOf("Work", "Travel", "Reading"), state.workspaces.map { it.name })
    }

    // --- the empty part ---

    /** A place on the rail under its last tile. */
    private fun underTheTiles() = Offset(bounds("tab_rail").center.x, (bounds("new_tab_button").bottom + bounds("tab_rail").bottom) / 2)

    private fun window() = composeRule.onNode(isRoot() and hasAnyDescendant(hasTestTag("browser_pane_0")))

    @Test
    fun aRightClickOnTheRailsEmptyPart_opensItsMenuThere_andOneOnATabOnlyTheTabs() {
        launch(">a b")
        val at = underTheTiles()
        window().performMouseInput {
            moveTo(at)
            press(MouseButton.Secondary)
            release(MouseButton.Secondary)
        }
        composeRule.waitForIdle()
        node("empty_part_menu").assertIsDisplayed()
        node("empty_menu_reopen").assertIsNotEnabled()
        val menu = node("empty_menu_new_tab").fetchSemanticsNode().positionOnScreen
        assertEquals("At the pointer", at.x, menu.x, 12f)
        click("menu_new_workspace")
        node("empty_part_menu").assertDoesNotExist()
        node("workspace_name_field").performTextInput("Home")
        click("workspace_dialog_confirm")
        assertEquals(2, state.workspaces.size)
        assertEquals("Home", state.workspace.name)

        browserVm.goToWorkspace("1")
        composeRule.waitForIdle()
        tabNode("b").rightClick()
        node("menu_to_workspace").assertIsDisplayed()
        node("empty_part_menu").assertDoesNotExist()
    }

    @Test
    fun theEmptyPartsMenu_opensATab_andReopensTheLastClosed() {
        launch(">a b")
        browserVm.closeTab("b")
        fun open() {
            window().performTouchInput { longClick(underTheTiles()) }
            composeRule.waitForIdle()
        }
        open()
        node("empty_menu_reopen").assertIsEnabled()
        click("empty_menu_reopen")
        assertEquals(listOf("https://a.example/", "https://b.example/"), state.tabs.map { it.url })
        open()
        click("empty_menu_new_tab")
        assertEquals(3, state.tabs.size)
        assertTrue(state.activeTab!!.isNewTabPage)
    }

    @Test
    fun aMouseButtonHeldThere_opensNothing_norDoesAFingerThatScrolls() {
        launch(">a b")
        val at = underTheTiles()
        window().performMouseInput {
            moveTo(at)
            press()
            advanceEventTime(1500)
            moveBy(Offset(0f, 1f))
            release()
        }
        composeRule.waitForIdle()
        node("empty_part_menu").assertDoesNotExist()
        window().performTouchInput {
            down(at)
            moveBy(Offset(0f, -60f))
            advanceEventTime(1500)
            up()
        }
        composeRule.waitForIdle()
        node("empty_part_menu").assertDoesNotExist()
    }

    // --- the tab switcher ---

    private fun openSwitcher() {
        composeRule.runOnUiThread { chrome.showTabSwitcher = true }
        composeRule.waitForIdle()
    }

    private fun card(id: String) = node("switcher_tab_$id")

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun onAPhone_theSwitchersHeaderHasTheButton_whichChangesWhatItShows() {
        launch(">a b | c")
        openSwitcher()
        node("switcher_workspace_button").assertIsDisplayed().assertContentDescriptionEquals("Work, workspace")
        assertTrue(node("switcher_workspace_button").fetchSemanticsNode().touchBoundsInRoot.height >= 48 * 2f)
        composeRule.onNodeWithText("2 open tabs").assertIsDisplayed()
        click("switcher_workspace_button")
        node("workspace_menu_1").assertIsSelected()
        click("workspace_menu_2")

        assertLine("a! b | >c!")
        assertTrue("Open still, to choose a tab", chrome.showTabSwitcher)
        composeRule.onNodeWithText("1 open tab").assertIsDisplayed()
        card("c").assertIsDisplayed()
        card("a").assertDoesNotExist()
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun onAPhone_aLongName_leavesRoomForTheCount() {
        launch(workspaces = listOf(known[0].copy(name = "Everything about the house and the garden"), known[1]))
        openSwitcher()
        val button = bounds("switcher_workspace_button")
        val count = composeRule.onNodeWithText("2 open tabs").assertIsDisplayed().fetchSemanticsNode()
        assertTrue("$button beside ${count.boundsInRoot}", button.right < count.boundsInRoot.left && count.boundsInRoot.right <= 360 * 2f)
        assertEquals("On one line, not cut", count.size.width.toFloat(), count.boundsInRoot.width, 1f)
    }

    /** What is said of the tabs beside the button, of the three ways to say it, and the button itself. */
    private fun header(): Pair<Float, Rect> {
        val count = composeRule.onNodeWithText("2 open tabs").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        return count.fetchSemanticsNode().size.width.toFloat() to bounds("switcher_workspace_button")
    }

    /** With large text on a phone the count gets shorter before the name does. */
    @Test
    @Config(qualifiers = "w800dp-h740dp-land-xhdpi", fontScale = 1.5f)
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun onAPhoneWithLargeText_theCountGivesWay_notTheName() {
        // First with all the room it likes
        launch(workspaces = listOf(known[0].copy(name = "Reading list"), known[1]))
        openSwitcher()
        val (fullCount, fullButton) = header()

        windowSize.value = DpSize(360.dp, 740.dp)
        composeRule.waitForIdle()
        val (count, button) = header()
        assertEquals("The whole name", fullButton.width, button.width, 1f)
        assertTrue("$count, of $fullCount", count < fullCount * 0.8f)

        browserVm.renameWorkspace("1", "Everything about the house and the garden")
        composeRule.waitForIdle()
        val (number, cut) = header()
        assertTrue("Only the number: $number after $count", number < count / 2)
        assertTrue(cut.width > button.width)
    }

    private fun deleteDownToOneInTheSwitcher(press: (String) -> Unit) {
        launch(">a | c")
        openSwitcher()
        press("switcher_workspace_button")
        press("workspace_menu_delete")
        press("delete_workspace_confirm")
        assertLine(">c!")
        assertTrue(chrome.showTabSwitcher)
        node("switcher_workspace_button").assertDoesNotExist()
    }

    /** The button that had the keyboard is gone then, and Android would give it to the first one of the window behind. */
    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi-keysexposed-qwerty")
    fun deletingDownToOne_inTheSwitcher_leavesTheKeyboardInItsSearch() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        deleteDownToOneInTheSwitcher { tag ->
            node(tag).performSemanticsAction(SemanticsActions.RequestFocus)
            composeRule.waitForIdle()
            node(tag).assertIsFocused().performKeyInput { pressKey(Key.Enter) }
            composeRule.waitForIdle()
        }
        node("switcher_search").assertIsFocused()
    }

    /** And so when a card had it: Ctrl+W on it, or another workspace. */
    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi-keysexposed-qwerty")
    fun inTheSwitcher_aCardThatGoes_leavesTheKeyboardInTheSearch() {
        InstrumentationRegistry.getInstrumentation().setInTouchMode(false)
        launch(">a! b c")
        openSwitcher()
        card("b").performSemanticsAction(SemanticsActions.RequestFocus)
        composeRule.waitForIdle()
        card("b").assertIsFocused()

        composeRule.runOnUiThread { browserVm.closeTab("b") }
        composeRule.waitForIdle()
        node("switcher_search").assertIsFocused()
    }

    /** There, a field with the focus brings up the on-screen keyboard. */
    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun deletingDownToOne_onAPhone_bringsUpNoKeyboard() {
        deleteDownToOneInTheSwitcher(::click)
        node("switcher_search").assertIsNotFocused()
    }

    private fun find(text: String) {
        node("switcher_search").performTextInput(text)
        composeRule.waitForIdle()
    }

    private fun reach(tag: String): SemanticsNodeInteraction {
        composeRule.onNode(hasScrollToIndexAction() and hasAnyAncestor(hasTestTag("tab_switcher"))).performScrollToNode(hasTestTag(tag))
        return node(tag)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun onAPhone_aSearchFindsTheTabsOfAll_thoseInFrontFirst_andSaysWhereTheOthersAre() {
        launch("a b | >c")
        openSwitcher()
        find("page")
        val inFront = bounds("switcher_tab_c")
        assertTrue(inFront.top < bounds("switcher_tab_a").top)
        card("c").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
        unmerged("switcher_tab_workspace_a").assertIsDisplayed().assertContentDescriptionEquals("In Work")
        unmerged("switcher_tab_workspace_c").assertDoesNotExist()

        reach("switcher_tab_b").performClick()
        composeRule.waitForIdle()
        assertLine(">a b! | c!")
        assertFalse(chrome.showTabSwitcher)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun onAPhone_theMenuOfACardFoundElsewhere_isAboutItsOwnWorkspace() {
        launch(">a w:b | c x:d")
        openSwitcher()
        find("page c")
        card("c").performTouchInput { longClick() }
        composeRule.waitForIdle()
        click("tab_menu_to_group")
        node("tab_menu_group_x").assertContentDescriptionEquals("Group x, 1 tab")
        node("tab_menu_group_w").assertDoesNotExist()
        click("tab_menu_groups_back")
        click("menu_to_workspace")
        node("menu_workspace_2").assertDoesNotExist()
        click("menu_workspace_1")
        assertLine(">a! w:b c | x:d!")
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun onAPhone_aFingerRestingBetweenTheCards_offersANewWorkspace() {
        launch(">a")
        openSwitcher()
        val under = Offset(bounds("switcher_tab_a").center.x, bounds("switcher_tab_a").bottom + 100f)
        composeRule.onNode(isRoot() and hasAnyDescendant(hasTestTag("tab_switcher"))).performTouchInput { longClick(under) }
        composeRule.waitForIdle()
        click("menu_new_workspace")
        node("workspace_name_field").performTextInput("Reading")
        click("workspace_dialog_confirm")
        assertEquals("Reading", state.workspace.name)
        assertFalse("Shown as a new tab is", chrome.showTabSwitcher)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun onAPhone_theCardsAreWhereTheyWereLeft() {
        fun many(name: String) = (1..20).joinToString(" ") { "$name$it" }
        launch(">${many("a")} | ${many("c")}")
        openSwitcher()
        reach("switcher_tab_a9")
        val at = bounds("switcher_tab_a9")
        browserVm.goToWorkspace("2")
        composeRule.waitForIdle()
        card("c1").assertIsDisplayed()
        browserVm.goToWorkspace("1")
        composeRule.waitForIdle()
        assertEquals(at, bounds("switcher_tab_a9"))
    }

    /** However many come before it, and with the one before it in sight as well as the next. */
    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun onAPhone_theSwitcherOpensAtTheTabInFront_inEachWorkspace_andAgainAfterASearch() {
        fun many(name: String, inFront: Int) = (1..40).joinToString(" ") { "$name$it" + if (it == inFront) "!" else "" }
        launch(">${many("a", 21)} | ${many("c", 31)}")
        openSwitcher()
        for (id in listOf("a20", "a21", "a22")) card(id).assertIsDisplayed()
        card("a1").assertDoesNotExist()

        find("page")
        card("a1").assertIsDisplayed()
        node("switcher_search").performTextClearance()
        composeRule.waitForIdle()
        card("a21").assertIsDisplayed()

        browserVm.goToWorkspace("2")
        composeRule.waitForIdle()
        card("c31").assertIsDisplayed()
    }

    /** Also when it finds the same tabs as before that letter. */
    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun onAPhone_withEachLetterTyped_theSwitcherShowsWhatItFindsFromTheTop() {
        launch(">" + (1..20).joinToString(" ") { "a$it" })
        openSwitcher()
        find("pag")
        reach("switcher_tab_a12")
        find("e")
        node("switcher_search").assertTextEquals("page")
        card("a1").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun onAPhone_withNoMoreTabsThanFit_theSwitcherShowsThemFromTheTop() {
        launch(">a! b")
        openSwitcher()
        val at = bounds("switcher_tab_a")
        composeRule.runOnUiThread {
            chrome.showTabSwitcher = false
            browserVm.selectTab("b")
        }
        composeRule.waitForIdle()
        openSwitcher()
        assertEquals(at, bounds("switcher_tab_a"))
        card("b").assertIsDisplayed()
    }

    /** What a search found is one list for all of them: it starts at its top, and isn't where the tabs go on from. */
    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun onAPhone_changingTheWorkspaceInASearch_showsWhatItFoundFromTheTop() {
        fun many(name: String) = (1..20).joinToString(" ") { "$name$it" }
        launch(">${many("a")} | ${many("c")}")
        openSwitcher()
        reach("switcher_tab_a9")
        val at = bounds("switcher_tab_a9")
        browserVm.goToWorkspace("2")
        composeRule.waitForIdle()
        find("page")
        reach("switcher_tab_c12")
        browserVm.goToWorkspace("1")
        composeRule.waitForIdle()
        card("a1").assertIsDisplayed()
        browserVm.goToWorkspace("2")
        composeRule.waitForIdle()
        card("c1").assertIsDisplayed()

        node("switcher_search").performTextReplacement("")
        composeRule.waitForIdle()
        browserVm.goToWorkspace("1")
        composeRule.waitForIdle()
        assertEquals(at, bounds("switcher_tab_a9"))
    }

    // --- searching from the keyboard ---

    @Test
    fun thePalette_andGoToAddress_sayWhereATabIs_andGoThere() {
        launch(">a | c")
        for (goToAddress in listOf(false, true)) {
            browserVm.goToWorkspace("1")
            composeRule.runOnUiThread { if (goToAddress) chrome.toggleGoToAddress() else chrome.showCommandPalette = true }
            composeRule.waitForIdle()
            node(if (goToAddress) "go_to_address_input" else "command_palette_input").performTextReplacement("page c")
            composeRule.waitForIdle()
            node("palette_tab-c").assertTextEquals("Switch to Page c", "in Home")
            click("palette_tab-c")
            assertLine("a! | >c!")
        }
    }

    @Test
    fun thePalettesCommands_reachTheOthers() {
        launch(">a b | c")
        fun run(typed: String, command: String) {
            composeRule.runOnUiThread { chrome.showCommandPalette = true }
            composeRule.waitForIdle()
            node("command_palette_input").performTextInput(typed)
            composeRule.waitForIdle()
            click("palette_$command")
        }
        run("next work", "workspace_next")
        assertLine("a! b | >c!")
        run("go to work", "workspace_go_1")
        assertLine(">a! b | c!")
        run("move tab to work", "workspace_move_tab_2")
        assertLine(">b! | c! a")
        run("delete work", "workspace_delete")
        node("delete_workspace_dialog").assertIsDisplayed()
    }
}
