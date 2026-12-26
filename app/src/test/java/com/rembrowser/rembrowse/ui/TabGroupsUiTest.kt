package com.rembrowser.rembrowse.ui

import android.os.SystemClock
import android.view.KeyEvent
import android.view.View
import android.view.WindowManager
import android.view.inspector.WindowInspector
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.MouseButton
import androidx.compose.ui.test.MouseInjectionScope
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.SemanticsNodeInteraction
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextEquals
import androidx.compose.ui.test.click
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.isDisplayed
import androidx.compose.ui.test.isFocused
import androidx.compose.ui.test.isRoot
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.longClick
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performMouseInput
import androidx.compose.ui.test.performScrollToNode
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextClearance
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.compose.ui.unit.width
import androidx.test.ext.junit.runners.AndroidJUnit4
import androidx.test.platform.app.InstrumentationRegistry
import com.rembrowser.rembrowse.BrowserKeys
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
import com.rembrowser.rembrowse.model.BrowserSettings
import com.rembrowser.rembrowse.model.BrowserTab
import com.rembrowser.rembrowse.model.LayoutMode
import com.rembrowser.rembrowse.model.PersistedBrowserState
import com.rembrowser.rembrowse.model.TabGroup
import com.rembrowser.rembrowse.model.TabGroupColors
import com.rembrowser.rembrowse.model.TabSlot
import com.rembrowser.rembrowse.ui.components.LocalSiteIconsEnabled
import com.rembrowser.rembrowse.ui.components.ROOM_KEPT_MILLIS
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import com.rembrowser.rembrowse.ui.theme.RemDimens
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
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * Tab groups on screen: their headings on the rail, collapsed and expanded, with a mouse, a finger
 * and the keyboard; dragging tabs and groups along it; the menus and the dialog; and the sections
 * of a phone's tab switcher. The rules themselves are in TabGroupsTest and RailDropTest.
 *
 * The list is written as there: `a w:b w:c *d` is the loose tab a, b and c in the group w, and the
 * private tab d.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
class TabGroupsUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val chrome = BrowserChromeState()
    private lateinit var browserVm: BrowserViewModel
    private var inputModes: InputModeManager? = null

    /** The size the screen is given, or the whole window when null. */
    private val windowSize = mutableStateOf<DpSize?>(null)

    /** The ids the view model gives next, before it makes up its own. */
    private val nextIds = ArrayDeque<String>()
    private var madeUpIds = 0

    @After
    fun tearDown() {
        uiScope.cancel()
    }

    private val names = mapOf("w" to "Work", "t" to "Travel", "p" to "Presents")

    /** The screen with the tabs of [line], the group names in [names] and the tabs [panes] on screen. */
    private fun launch(
        line: String = "a w:b w:c d",
        collapsed: String = "",
        panes: List<String> = listOf("a"),
        railExpanded: Boolean = false
    ) {
        val tabs = line.split(' ').map { word ->
            val id = word.substringAfter(':').removePrefix("*")
            BrowserTab(
                id = id,
                url = "https://$id.example/",
                title = "Page $id",
                isPrivate = '*' in word,
                groupId = word.substringBefore(':', "").ifEmpty { null }
            )
        }
        // Private tabs are never restored, so they are opened here instead
        val (private, saved) = tabs.partition { it.isPrivate }
        val groups = saved.mapNotNull { it.groupId }.distinct()
        browserVm = BrowserViewModel(
            FakeBrowserEngine(),
            FakeBrowserStateRepository(
                PersistedBrowserState(
                    layoutMode = if (panes.size > 1) LayoutMode.SPLIT_1X2 else LayoutMode.SINGLE_1X1,
                    tabs = saved,
                    paneTabIds = panes,
                    settings = BrowserSettings(tabRailExpanded = railExpanded),
                    tabGroups = groups.map { TabGroup(it, names[it].orEmpty(), "blue", isCollapsed = it in collapsed.split(' ')) }
                )
            ),
            idGenerator = { nextIds.removeFirstOrNull() ?: "new${madeUpIds++}" }
        )
        private.forEach { tab ->
            nextIds += tab.id
            browserVm.openNewTab(tab.url, isPrivate = true)
            val group = tab.groupId ?: return@forEach
            nextIds += group
            browserVm.createTabGroup(tab.id, names.getValue(group), "purple")
        }
        if (private.isNotEmpty()) browserVm.selectTab(panes.first())
        val extVm = ExtensionsViewModel(FakeExtensionManager(), FakeAmoApiClient(), uiScope)
        val downloadsVm = DownloadsViewModel(
            storage = FakeDownloadStorage(),
            history = FakeDownloadHistoryStore(emptyList()),
            scope = uiScope,
            ioDispatcher = Dispatchers.Unconfined
        )
        composeRule.setContent {
            inputModes = LocalInputModeManager.current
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

    private fun node(tag: String) = composeRule.onNodeWithTag(tag)
    private fun tabNode(id: String) = node("tab_bar_item_$id")
    private fun heading(id: String) = node("rail_group_$id")
    private val state get() = browserVm.uiState.value

    /** The tabs as [launch] is given them. */
    private fun line() = state.tabs.joinToString(" ") { tab ->
        (tab.groupId?.let { "$it:" } ?: "") + (if (tab.isPrivate) "*" else "") + tab.id
    }

    private fun assertState(node: SemanticsNodeInteraction, expected: String) {
        node.assert(SemanticsMatcher.expectValue(SemanticsProperties.StateDescription, expected))
    }

    private fun SemanticsNodeInteraction.rightClick() {
        performMouseInput {
            moveTo(center)
            press(MouseButton.Secondary)
            release(MouseButton.Secondary)
        }
        composeRule.waitForIdle()
    }

    private fun click(tag: String) {
        node(tag).performClick()
        composeRule.waitForIdle()
    }

    private fun bounds(tag: String) = node(tag).fetchSemanticsNode().boundsInRoot

    /** Picks up [from] with the mouse and holds it over [over], [down] of its height from its top. */
    private fun dragWithMouse(from: String, over: String, down: Float) {
        node(from).performMouseInput {
            moveTo(center)
            press()
            moveBy(Offset(0f, 12f))
        }
        val at = bounds(from)
        val to = bounds(over)
        node(from).performMouseInput { moveTo(Offset(to.center.x - at.left, to.top + to.height * down - at.top)) }
        composeRule.waitForIdle()
    }

    private fun drop(from: String) {
        node(from).performMouseInput { release() }
        composeRule.waitForIdle()
    }

    /** The same with a finger, which rests on [from] first. */
    private fun dragWithFinger(from: String, over: String, down: Float) {
        node(from).performTouchInput {
            down(center)
            advanceEventTime(viewConfiguration.longPressTimeoutMillis + 200)
            move()
        }
        composeRule.waitForIdle()
        val at = bounds(from)
        val to = bounds(over)
        node(from).performTouchInput {
            moveBy(Offset(0f, viewConfiguration.touchSlop + 4f))
            moveTo(Offset(to.center.x - at.left, to.top + to.height * down - at.top))
        }
        composeRule.waitForIdle()
    }

    private fun lift(from: String) {
        node(from).performTouchInput { up() }
        composeRule.waitForIdle()
    }

    // --- headings on the rail ---

    @Test
    fun aHeading_namesItsGroup_itsTabs_andWhetherItIsExpanded_onTheNarrowRailToo() {
        launch()
        heading("w").assertIsDisplayed().assertContentDescriptionEquals("Work, group, 2 tabs")
        heading("w").assert(SemanticsMatcher.keyIsDefined(SemanticsProperties.Heading))
        assertState(heading("w"), "Expanded")
        tabNode("b").assertContentDescriptionEquals("Page b, in Work")
        tabNode("a").assertContentDescriptionEquals("Page a")
        assertEquals("As tall as a tab", bounds("tab_bar_item_b").height, bounds("rail_group_w").height)
        assertTrue("Tall enough for a finger", heading("w").fetchSemanticsNode().touchBoundsInRoot.height >= 48f)
    }

    @Test
    fun onTheExpandedRail_theNameAndTheNumberOfTabsAreWrittenOut() {
        launch(railExpanded = true)
        composeRule.onNodeWithTag("rail_group_title_w", useUnmergedTree = true).assertIsDisplayed().assertTextEquals("Work")
        assertEquals("As wide as a tab", bounds("tab_bar_item_b").width, bounds("rail_group_w").width)
    }

    @Test
    fun aClickOnAHeading_hidesTheTabsThatAreNotOnScreen_andShowsThemAgain() {
        launch("a w:b w:c w:e d", panes = listOf("a", "c"))
        click("rail_group_w")
        assertState(heading("w"), "Collapsed")
        heading("w").assertContentDescriptionEquals("Work, group, 3 tabs")
        tabNode("b").assertDoesNotExist()
        tabNode("e").assertDoesNotExist()
        tabNode("c").assertIsDisplayed()
        tabNode("d").assertIsDisplayed()

        click("rail_group_w")
        assertState(heading("w"), "Expanded")
        tabNode("b").assertIsDisplayed()
        tabNode("e").assertIsDisplayed()
        assertEquals("a w:b w:c w:e d", line())
    }

    /** The mouse, by places in the window, whatever is there by now. A tooltip is a window of its own. */
    private fun mouse(block: MouseInjectionScope.() -> Unit) {
        composeRule.onNode(isRoot() and hasAnyDescendant(hasTestTag("browser_pane_0"))).performMouseInput(block)
        composeRule.waitForIdle()
    }

    private fun clickAt(at: Offset) = mouse {
        moveTo(at)
        press()
        release()
    }

    /** Whether the whole of the line [tag] is in sight; one that was scrolled away may still be found, where it last was. */
    private fun inSight(tag: String): Boolean {
        if (composeRule.onAllNodesWithTag(tag).fetchSemanticsNodes().isEmpty() || !node(tag).isDisplayed()) return false
        val list = bounds("tab_rail_list")
        val line = bounds(tag)
        return line.height >= RemDimens.ControlSize.value && line.top >= list.top && line.bottom <= list.bottom
    }

    @Test
    fun aHeadingClicked_staysUnderThePointer_howeverLongTheListGets() {
        // Folded they fit, with the active tab last; unfolded they don't
        launch("w:b1 w:b2 w:b3 w:b4 w:b5 w:b6 a c d e f g h i", collapsed = "w", panes = listOf("i"), railExpanded = true)
        assertTrue(inSight("tab_bar_item_i"))
        val at = bounds("rail_group_w")
        clickAt(at.center)
        assertState(heading("w"), "Expanded")
        assertFalse("The list is longer than the rail now", inSight("tab_bar_item_i"))
        assertEquals(at, bounds("rail_group_w"))

        clickAt(at.center)
        assertState(heading("w"), "Collapsed")
        assertEquals("No other tab was clicked", "i", state.activeTabId)
    }

    @Test
    fun aHeadingClickedAtTheEndOfAScrolledList_staysUnderThePointer_untilThatIsGone() {
        launch((1..40).joinToString(" ") { if (it > 30) "w:t$it" else "t$it" }, panes = listOf("t1"))
        node("tab_rail_list").performScrollToNode(hasTestTag("tab_bar_item_t40"))
        val at = bounds("rail_group_w")
        clickAt(at.center)
        assertState(heading("w"), "Collapsed")
        assertEquals("Its tabs left their room behind", at, bounds("rail_group_w"))
        clickAt(at.center)
        assertState(heading("w"), "Expanded")
        assertEquals(at, bounds("rail_group_w"))
        assertEquals("No tab was clicked", "t1", state.activeTabId)

        // The pointer leaves for the page
        clickAt(at.center)
        mouse { moveTo(Offset(800f, 400f)) }
        assertRoomIsGone("At once")
        assertTrue(inSight("tab_bar_item_t30"))
    }

    @Test
    fun twoGroupsFoldedAndUnfoldedInTurn_eachStayUnderThePointer() {
        fun group(i: Int) = if (i > 35) "x:" else if (i > 30) "w:" else ""
        launch((1..40).joinToString(" ") { "${group(it)}t$it" }, panes = listOf("t1"))
        node("tab_rail_list").performScrollToNode(hasTestTag("tab_bar_item_t40"))
        for ((tag, name) in listOf("rail_group_w" to "Collapsed", "rail_group_x" to "Collapsed", "rail_group_x" to "Expanded", "rail_group_w" to "Expanded")) {
            val at = bounds(tag)
            clickAt(at.center)
            assertState(node(tag), name)
            assertEquals("$tag $name", at, bounds(tag))
        }
        assertEquals("t1", state.activeTabId)
    }

    @Test
    fun theRoomLeftByAFoldedGroup_isGone_onceItIsScrolledOutOfSight() {
        launch((1..40).joinToString(" ") { if (it > 30) "w:t$it" else "t$it" }, panes = listOf("t1"))
        node("tab_rail_list").performScrollToNode(hasTestTag("tab_bar_item_t40"))
        val at = bounds("rail_group_w")
        clickAt(at.center)
        assertEquals(at, bounds("rail_group_w"))
        // The pointer stays over the rail all the while
        node("tab_rail_list").performMouseInput {
            moveTo(center)
            repeat(20) { scroll(-3f) }
        }
        composeRule.waitForIdle()
        assertFalse(inSight("rail_group_w"))
        node("tab_rail_list").performMouseInput { repeat(40) { scroll(3f) } }
        composeRule.waitForIdle()
        assertRoomIsGone("Back at the end there is no room below")
    }

    /** Forty tabs, the last ten of them the group w, and the list at its end. Where the heading is then. */
    private fun launchAtTheEndOfALongList(): Rect {
        launch((1..40).joinToString(" ") { if (it > 30) "w:t$it" else "t$it" }, panes = listOf("t1"))
        return toTheEndOfTheList()
    }

    private fun toTheEndOfTheList(): Rect {
        node("tab_rail_list").performScrollToNode(hasTestTag("tab_bar_item_t40"))
        composeRule.waitForIdle()
        return bounds("rail_group_w")
    }

    /** The folded group's heading, the last line there is, is at the end of the list. */
    private fun assertRoomIsGone(message: String) {
        assertEquals(message, bounds("tab_rail_list").bottom, bounds("rail_group_w").bottom, 5f)
    }

    private fun after(millis: Long) {
        composeRule.mainClock.advanceTimeBy(millis)
        composeRule.waitForIdle()
    }

    private fun tap(tag: String) {
        node(tag).performTouchInput { click(center) }
        composeRule.waitForIdle()
    }

    private fun press(tag: String, key: Key) {
        composeRule.runOnIdle { inputModes!!.requestInputMode(InputMode.Keyboard) }
        node(tag).requestFocus()
        node(tag).performKeyInput { pressKey(key) }
        composeRule.waitForIdle()
    }

    @Test
    fun aHeadingPressedWithoutAMouse_staysWhereItIs_forASecondPress_andNoLonger() {
        launchAtTheEndOfALongList()
        val ways = mapOf(
            "a finger" to { tap("rail_group_w") },
            "Enter" to { press("rail_group_w", Key.Enter) },
            "a screen reader" to {
                heading("w").performSemanticsAction(SemanticsActions.OnClick)
                composeRule.waitForIdle()
            }
        )
        for ((way, press) in ways) {
            val at = toTheEndOfTheList()
            press()
            assertState(heading("w"), "Collapsed")
            after(300)
            assertEquals(way, at, bounds("rail_group_w"))
            press()
            assertState(heading("w"), "Expanded")
            assertEquals("$way, a second time", at, bounds("rail_group_w"))

            press()
            after(ROOM_KEPT_MILLIS)
            assertRoomIsGone(way)
            press()
            assertState(heading("w"), "Expanded")
        }
    }

    @Test
    fun theRoomOfAGroupFoldedWithoutAMouse_goesWithTheNextThingDone() {
        launchAtTheEndOfALongList()
        val next = mapOf(
            "another tab chosen" to { tap("tab_bar_item_t30") },
            "another key" to { press("rail_group_w", Key.DirectionUp) },
            "a tab closed" to { composeRule.runOnUiThread { browserVm.closeTab("t2") } }
        )
        for ((what, something) in next) {
            val at = toTheEndOfTheList()
            tap("rail_group_w")
            assertEquals(at, bounds("rail_group_w"))
            something()
            composeRule.waitForIdle()
            assertRoomIsGone(what)
            tap("rail_group_w")
            assertState(heading("w"), "Expanded")
        }
    }

    @Test
    fun theRoomOfAFoldedGroup_isKeptWhileTheMouseRestsOnTheRail_andGoesWhenItLeftByTheWindowsEdge() {
        val at = launchAtTheEndOfALongList()
        clickAt(at.center)
        after(60_000)
        assertEquals("The mouse still rests there", at, bounds("rail_group_w"))

        val leaveByTheTop = { mouse { moveTo(Offset(24f, 2f)); exit(Offset(24f, 0f)) } }
        leaveByTheTop()
        after(300)
        assertEquals("It may be back at once", at, bounds("rail_group_w"))
        mouse { enter(Offset(24f, 2f)); moveTo(Offset(24f, 60f)) }
        after(60_000)
        assertEquals("And here it is", at, bounds("rail_group_w"))

        leaveByTheTop()
        after(ROOM_KEPT_MILLIS)
        assertRoomIsGone("The mouse stayed away")
    }

    /** The mouse is next heard of over the page: it never said that it left the rail. */
    @Test
    fun theRoomOfAFoldedGroup_goesAfterAPressTheSystemTookAway() {
        val at = launchAtTheEndOfALongList()
        clickAt(at.center)
        assertEquals(at, bounds("rail_group_w"))
        mouse {
            press()
            cancel()
        }
        mouse { moveTo(Offset(800f, 400f)) }
        after(ROOM_KEPT_MILLIS)
        assertRoomIsGone("The mouse is over the page")
    }

    @Test
    fun theRoomOfAFoldedGroup_isKeptWhileALinesMenuIsOpen_andGoesAfterThat() {
        launchAtTheEndOfALongList()
        for ((line, row) in listOf("rail_group_w" to "group_menu_rename", "tab_bar_item_t30" to "tab_bar_close_t30")) {
            val at = toTheEndOfTheList()
            clickAt(at.center)
            node(line).rightClick()
            // The mouse goes to the menu, which is a window of its own
            mouse { exit(at.center) }
            after(60_000)
            node(row).assertIsDisplayed()
            assertEquals("The menu of $line stays with its line", at, bounds("rail_group_w"))

            keyToTheWindowInFront(KeyEvent.ACTION_DOWN, code = KeyEvent.KEYCODE_ESCAPE)
            keyToTheWindowInFront(KeyEvent.ACTION_UP, code = KeyEvent.KEYCODE_ESCAPE)
            node(row).assertDoesNotExist()
            after(ROOM_KEPT_MILLIS)
            assertRoomIsGone("After the menu of $line")
            clickAt(bounds("rail_group_w").center)
            assertState(heading("w"), "Expanded")
        }
    }

    @Test
    fun theNewTabButton_onlyMovesUp_whenTheRoomGoesFromAListThatNoLongerFillsTheRail() {
        launch("t1 t2 t3 t4 t5 " + (6..15).joinToString(" ") { "w:t$it" }, panes = listOf("t1"))
        node("tab_rail_list").performScrollToNode(hasTestTag("tab_bar_item_t15"))
        clickAt(bounds("rail_group_w").center)
        composeRule.runOnUiThread { listOf("t2", "t3", "t4", "t5").forEach(browserVm::closeTab) }
        composeRule.waitForIdle()
        val tops = mutableListOf(bounds("new_tab_button").top)

        composeRule.mainClock.autoAdvance = false
        composeRule.onNode(isRoot() and hasAnyDescendant(hasTestTag("browser_pane_0"))).performMouseInput { moveTo(Offset(820f, 420f)) }
        repeat(90) {
            composeRule.mainClock.advanceTimeByFrame()
            tops += bounds("new_tab_button").top
        }
        composeRule.mainClock.autoAdvance = true
        assertEquals("Up, and never down", tops.sortedDescending(), tops)
        assertRoomIsGone("All the way")
        assertTrue("$tops", tops.last() < tops.first() - 100)
    }

    @Test
    fun aGroupWithoutAName_isCalledByItsColour_andOneOfPrivateTabsSaysSo() {
        launch("a x:b p:*c")
        heading("x").assertContentDescriptionEquals("Blue group, 1 tab")
        heading("p").assertContentDescriptionEquals("Presents, private group, 1 tab")
        tabNode("c").assertContentDescriptionEquals("c.example, private, in Presents")
    }

    // --- menus ---

    @Test
    fun theHeadingsMenu_renamesTheGroup() {
        launch()
        heading("w").rightClick()
        click("group_menu_rename")
        node("group_name_field").assertTextEquals("Name", "Work", includeEditableText = true)
        node("group_name_field").performTextReplacement("  Office ")
        click("group_editor_confirm")
        node("group_editor").assertDoesNotExist()
        heading("w").assertContentDescriptionEquals("Office, group, 2 tabs")
    }

    @Test
    fun renaming_startsWithTheOldNameSelected_soTypingReplacesIt_andAnArrowKeyKeepsIt() {
        launch()
        fun rename(keys: List<Key>) {
            heading("w").rightClick()
            click("group_menu_rename")
            for (key in keys) node("group_name_field").performKeyInput { pressKey(key) }
            composeRule.waitForIdle()
        }
        rename(listOf(Key.O, Key.K, Key.Enter))
        node("group_editor").assertDoesNotExist()
        assertEquals("ok", state.tabGroups.single().name)
        rename(listOf(Key.DirectionRight, Key.S, Key.Enter))
        assertEquals("oks", state.tabGroups.single().name)
        rename(listOf(Key.Enter))
        assertEquals("oks", state.tabGroups.single().name)
    }

    /** Not a tooltip's window. */
    private fun View.takesKeys() = (layoutParams as WindowManager.LayoutParams).flags and WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE == 0

    /** A key as Android sends it: to the window in front, which an open menu is. */
    private fun keyToTheWindowInFront(action: Int, repeat: Int = 0, code: Int = KeyEvent.KEYCODE_ENTER) {
        composeRule.runOnUiThread {
            val now = SystemClock.uptimeMillis()
            WindowInspector.getGlobalWindowViews().last { it.takesKeys() }
                .dispatchKeyEvent(KeyEvent(now, now, action, code, repeat))
        }
        composeRule.waitForIdle()
    }

    @Test
    fun holdingEnter_opensTheMenu_andLettingGoOfItChoosesNothing() {
        // Where a tab's row has a close button of its own
        launch(railExpanded = true)
        composeRule.runOnIdle { inputModes!!.requestInputMode(InputMode.Keyboard) }
        for ((line, firstRow) in listOf("rail_group_w" to "group_menu_new_tab", "tab_bar_item_d" to "tab_bar_close_d")) {
            node(line).requestFocus()
            // With its repeats, which begin about when the menu opens
            node(line).performKeyInput { keyDown(Key.Enter); advanceEventTime(1200) }
            composeRule.waitForIdle()
            node(firstRow).assertIsFocused()

            // The menu is the window in front now, with the key still down
            keyToTheWindowInFront(KeyEvent.ACTION_DOWN, repeat = 8)
            keyToTheWindowInFront(KeyEvent.ACTION_DOWN, repeat = 9)
            keyToTheWindowInFront(KeyEvent.ACTION_UP)
            node(line).performKeyInput { keyUp(Key.Enter) }
            composeRule.waitForIdle()
            node(firstRow).assertIsDisplayed()
            assertEquals("a w:b w:c d", line())

            // Pressed anew it chooses
            keyToTheWindowInFront(KeyEvent.ACTION_DOWN)
            keyToTheWindowInFront(KeyEvent.ACTION_UP)
            node(firstRow).assertDoesNotExist()
            if (firstRow == "group_menu_new_tab") {
                assertEquals("a w:b w:c w:new0 d", line())
                composeRule.runOnUiThread { browserVm.closeTab("new0") }
                composeRule.waitForIdle()
            }
        }
        assertEquals("a w:b w:c", line())
    }

    @Test
    fun theHeadingsMenu_changesTheColour_eachOfWhichHasAName() {
        launch()
        heading("w").rightClick()
        click("group_menu_colour")
        node("group_colour_blue").assertIsSelected().assertContentDescriptionEquals("Blue")
        click("group_colour_teal")
        node("group_colour_teal").assertIsSelected()
        composeRule.onNodeWithText("Colour: teal").assertIsDisplayed()
        assertEquals("Only once it is saved", "blue", state.tabGroups.single().colorKey)
        click("group_editor_confirm")
        assertEquals("teal", state.tabGroups.single().colorKey)
        assertEquals("Work", state.tabGroups.single().name)
    }

    @Test
    fun theHeadingsMenu_opensATabInTheGroup_andUngroupsIt() {
        launch(collapsed = "w")
        heading("w").rightClick()
        click("group_menu_new_tab")
        val opened = state.activeTabId!!
        assertEquals("a w:b w:c w:$opened d", line())
        assertTrue(state.activeTab!!.isNewTabPage)
        assertState(heading("w"), "Expanded")

        heading("w").rightClick()
        click("group_menu_ungroup")
        heading("w").assertDoesNotExist()
        assertEquals("a b c $opened d", line())
        tabNode("b").assertContentDescriptionEquals("Page b")
    }

    @Test
    fun theHeadingsMenu_closesTheGroupsTabs_andReopenClosedTabBringsThemBack() {
        launch("a w:b w:c d", panes = listOf("c"))
        heading("w").rightClick()
        click("group_menu_close")
        heading("w").assertDoesNotExist()
        assertEquals("a d", line())

        tabNode("a").rightClick()
        click("tab_bar_reopen_a")
        assertEquals("The one on screen comes back first", "https://c.example/", state.activeTab?.url)
        heading("w").assertIsDisplayed()
        assertEquals("The group is back with it", TabGroup("w", "Work", "blue"), state.tabGroups.single())
        tabNode("a").rightClick()
        click("tab_bar_reopen_a")
        assertEquals(listOf("a", "b", "c", "d").map { "https://$it.example/" }, state.tabs.map { it.url })
        assertEquals(listOf(null, "w", "w", null), state.tabs.map { it.groupId })
    }

    @Test
    fun aTabsMenu_putsItInAGroup_inAnother_andInNone() {
        launch("a w:b t:c d")
        tabNode("d").rightClick()
        click("tab_menu_to_group")
        node("tab_bar_close_d").assertDoesNotExist()
        node("tab_menu_group_w").assertContentDescriptionEquals("Work, 1 tab")
        click("tab_menu_group_w")
        assertEquals("a w:b w:d t:c", line())
        node("tab_menu_groups_back").assertDoesNotExist()

        // The one it is in isn't offered
        tabNode("d").rightClick()
        click("tab_menu_to_group")
        node("tab_menu_groups_back").assertContentDescriptionEquals("Move to group, back to the menu")
        node("tab_menu_group_w").assertDoesNotExist()
        click("tab_menu_group_t")
        assertEquals("a w:b t:c t:d", line())

        tabNode("c").rightClick()
        click("tab_menu_remove_from_group")
        assertEquals("a w:b c t:d", line())
    }

    @Test
    fun aTabsMenu_opensAtItsStartAgain_andTheWayBackLeadsToIt() {
        launch()
        tabNode("a").rightClick()
        click("tab_menu_to_group")
        click("tab_menu_groups_back")
        node("tab_bar_close_a").assertIsDisplayed()
        click("tab_menu_to_group")
        click("tab_menu_group_w")
        tabNode("a").rightClick()
        node("tab_bar_close_a").assertIsDisplayed()
        node("tab_menu_groups_back").assertDoesNotExist()
    }

    @Test
    fun withNoGroupYet_aTabsMenuMakesOne_namedInTheDialog() {
        launch("a b c")
        tabNode("b").rightClick()
        node("tab_menu_to_group").assertDoesNotExist()
        node("tab_menu_remove_from_group").assertDoesNotExist()
        click("tab_menu_new_group")
        node("group_name_field").assertIsFocused().performTextInput("Reading")
        assertNull("Not before it is confirmed", state.tabs[1].groupId)
        click("group_editor_confirm")

        val group = state.tabGroups.single()
        assertEquals("Reading", group.name)
        assertEquals(listOf(null, group.id, null), state.tabs.map { it.groupId })
        heading(group.id).assertContentDescriptionEquals("Reading, group, 1 tab")
    }

    @Test
    fun theDialog_makesAGroupWithoutAName_onEnter_andKeepsThatEnterFromThePage() {
        launch("a b")
        tabNode("b").rightClick()
        click("tab_menu_new_group")
        node("group_name_field").performKeyInput { pressKey(Key.Enter) }
        composeRule.waitForIdle()
        node("group_editor").assertDoesNotExist()
        assertEquals("Blue group", state.tabGroups.single().displayName)
        assertTrue("Its release is not the page's", chrome.swallowNextEnterUp)
    }

    @Test
    fun theDialog_goesWithTheTabItIsAbout() {
        launch("a b")
        tabNode("b").rightClick()
        click("tab_menu_new_group")
        node("group_editor").assertIsDisplayed()
        // The page closed itself
        composeRule.runOnUiThread { browserVm.closeTab("b") }
        composeRule.waitForIdle()
        node("group_editor").assertDoesNotExist()
        assertEquals(emptyList<TabGroup>(), state.tabGroups)
    }

    @Test
    fun aPrivateTab_isOfferedOnlyGroupsOfPrivateTabs_andTheOthersNeverThose() {
        launch("a w:b p:*c *e")
        tabNode("e").rightClick()
        click("tab_menu_to_group")
        node("tab_menu_group_p").assertIsDisplayed()
        node("tab_menu_group_w").assertDoesNotExist()
        click("tab_menu_group_p")
        assertEquals("a w:b p:*c p:*e", line())

        tabNode("a").rightClick()
        click("tab_menu_to_group")
        node("tab_menu_group_w").assertIsDisplayed()
        node("tab_menu_group_p").assertDoesNotExist()
    }

    // --- dragging along the rail ---

    @Test
    fun aTabDraggedWithTheMouse_goesIntoAGroup_changesPlacesInIt_andLeavesIt() {
        launch()
        dragWithMouse("tab_bar_item_d", over = "tab_bar_item_b", down = 0.8f)
        composeRule.onNodeWithTag("tab_drag_ghost", useUnmergedTree = true).assertIsDisplayed()
        assertEquals("Nothing moves before it is let go", "a w:b w:c d", line())
        drop("tab_bar_item_d")
        assertEquals("a w:b w:d w:c", line())
        assertEquals("A drag is no click", "a", state.activeTabId)

        dragWithMouse("tab_bar_item_c", over = "tab_bar_item_b", down = 0.2f)
        drop("tab_bar_item_c")
        assertEquals("a w:c w:b w:d", line())

        dragWithMouse("tab_bar_item_c", over = "tab_bar_item_a", down = 0.2f)
        drop("tab_bar_item_c")
        assertEquals("c a w:b w:d", line())

        // Below the list, over the New tab button
        dragWithMouse("tab_bar_item_b", over = "new_tab_button", down = 0.5f)
        drop("tab_bar_item_b")
        assertEquals("c a w:d b", line())
        composeRule.onNodeWithTag("tab_drag_ghost", useUnmergedTree = true).assertDoesNotExist()
    }

    @Test
    fun letGoWhereNoLineShows_aTabStaysWhereItIs() {
        launch()
        for (button in listOf("tab_rail_toggle", "tab_switcher_button")) {
            dragWithMouse("tab_bar_item_b", over = button, down = 0.5f)
            assertNull(button, chrome.tabDrag.railTarget)
            drop("tab_bar_item_b")
            assertEquals(button, "a w:b w:c d", line())
        }
        // On the empty part of the rail, below the last tab: the line is under that tab
        dragWithMouse("tab_bar_item_b", over = "tab_rail", down = 0.7f)
        assertEquals(TabSlot(), chrome.tabDrag.railTarget?.slot)
        assertEquals(bounds("tab_bar_item_d").bottom, bounds("tab_rail_list").top + chrome.tabDrag.railTarget!!.lineY!!, 5f)
        drop("tab_bar_item_b")
        assertEquals("a w:c d b", line())
        assertEquals("a", state.activeTabId)
    }

    @Test
    fun belowALongList_aTabGoesToTheEnd_onlyOnceTheEndIsInSight() {
        launch(manyTabs, panes = listOf("t1"))
        dragWithMouse("tab_bar_item_t2", over = "new_tab_button", down = 0.5f)
        assertNull(chrome.tabDrag.railTarget)
        drop("tab_bar_item_t2")
        assertEquals(manyTabs, line())

        dragWithMouse("tab_bar_item_t2", over = "new_tab_button", down = 0.5f)
        composeRule.mainClock.advanceTimeBy(10_000)
        composeRule.waitForIdle()
        assertEquals(TabSlot(), chrome.tabDrag.railTarget?.slot)
        drop("tab_bar_item_t2")
        assertEquals("t2", state.tabs.last().id)
    }

    @Test
    fun aDragTakenAway_changesNothing() {
        launch("a w:b w:c d e")
        fun assertNothingChanged(what: String) {
            composeRule.waitForIdle()
            composeRule.onNodeWithTag("tab_drag_ghost", useUnmergedTree = true).assertDoesNotExist()
            assertEquals(what, "a w:b w:c d e", line())
            assertEquals(what, listOf("a"), state.paneTabIds)
        }
        // By the system
        dragWithFinger("tab_bar_item_d", over = "tab_bar_item_b", down = 0.2f)
        tabNode("d").performTouchInput { cancel() }
        assertNothingChanged("With a finger")
        for (over in listOf("tab_bar_item_b", "browser_pane_0")) {
            dragWithMouse("tab_bar_item_e", over = over, down = 0.2f)
            tabNode("e").performMouseInput { cancel() }
            assertNothingChanged("With the mouse, over $over")
        }
        dragWithMouse("rail_group_w", over = "tab_bar_item_e", down = 0.9f)
        heading("w").performMouseInput { cancel() }
        assertNothingChanged("A group")

        // With the rail itself, the window made too narrow for it
        dragWithMouse("tab_bar_item_e", over = "tab_bar_item_b", down = 0.2f)
        composeRule.runOnUiThread { windowSize.value = DpSize(400.dp, 800.dp) }
        composeRule.waitForIdle()
        node("tab_rail").assertDoesNotExist()
        assertNothingChanged("With the rail")
        mouse { release() }
        assertNothingChanged("Let go after that")
    }

    @Test
    fun esc_endsADrag_andLettingGoDoesNothingThen() {
        launch()
        val keys = BrowserKeys(browserVm, chrome)
        fun pressEsc(): List<Boolean> = listOf(KeyEvent.ACTION_DOWN, KeyEvent.ACTION_UP).map { action ->
            val event = KeyEvent(action, KeyEvent.KEYCODE_ESCAPE)
            composeRule.runOnIdle { keys.beforeIme(event, null) || keys.dispatch(event, null) }
        }
        dragWithMouse("tab_bar_item_d", over = "tab_bar_item_b", down = 0.2f)
        assertEquals("No page sees it", listOf(true, true), pressEsc())
        composeRule.onNodeWithTag("tab_drag_ghost", useUnmergedTree = true).assertDoesNotExist()
        // Still held, over other places too
        tabNode("d").performMouseInput { moveBy(Offset(0f, -60f)) }
        composeRule.onNodeWithTag("tab_drag_ghost", useUnmergedTree = true).assertDoesNotExist()
        drop("tab_bar_item_d")
        assertEquals("a w:b w:c d", line())
        assertEquals("Nor is it a click", "a", state.activeTabId)
        assertEquals("With nothing in the air it is anybody's", listOf(false, false), pressEsc())

        dragWithMouse("tab_bar_item_d", over = "tab_bar_item_b", down = 0.2f)
        drop("tab_bar_item_d")
        assertEquals("The next drag is as any other", "a w:d w:b w:c", line())
    }

    @Test
    fun aTabDraggedOntoACollapsedGroup_goesIntoIt_andStaysHidden() {
        launch(collapsed = "w")
        dragWithMouse("tab_bar_item_d", over = "rail_group_w", down = 0.5f)
        drop("tab_bar_item_d")
        assertEquals("a w:b w:c w:d", line())
        assertState(heading("w"), "Collapsed")
        heading("w").assertContentDescriptionEquals("Work, group, 3 tabs")
        tabNode("d").assertDoesNotExist()
    }

    @Test
    fun aGroupDraggedByItsHeading_takesItsTabsAlong_andIsNotFolded() {
        launch("a w:b w:c d t:e")
        dragWithMouse("rail_group_w", over = "tab_bar_item_e", down = 0.9f)
        composeRule.onNodeWithTag("tab_drag_ghost", useUnmergedTree = true).assertIsDisplayed()
        drop("rail_group_w")
        assertEquals("a d t:e w:b w:c", line())
        assertState(heading("w"), "Expanded")

        dragWithMouse("rail_group_t", over = "tab_bar_item_a", down = 0.1f)
        drop("rail_group_t")
        assertEquals("t:e a d w:b w:c", line())
    }

    @Test
    fun aGroupDroppedOnThePage_staysWhereItIs() {
        launch()
        dragWithMouse("rail_group_w", over = "browser_pane_0", down = 0.5f)
        drop("rail_group_w")
        assertEquals("a w:b w:c d", line())
        assertEquals(listOf("a"), state.paneTabIds)
    }

    @Test
    fun aGroupedTab_stillDropsOntoAPane_andStaysInItsGroup() {
        launch()
        dragWithMouse("tab_bar_item_b", over = "browser_pane_0", down = 0.5f)
        drop("tab_bar_item_b")
        assertEquals("a w:b w:c d", line())
        assertEquals(listOf("b"), state.paneTabIds)
    }

    @Test
    fun aPrivateTab_draggedOverAGroupOfOthers_passesItAsAWhole() {
        launch("a w:b w:c *e")
        dragWithMouse("tab_bar_item_e", over = "tab_bar_item_b", down = 0.4f)
        drop("tab_bar_item_e")
        assertEquals("a *e w:b w:c", line())
    }

    @Test
    fun aFinger_restsOnATabFirst_andThenDragsIt_theMenuGone() {
        launch()
        dragWithFinger("tab_bar_item_d", over = "tab_bar_item_b", down = 0.2f)
        node("tab_bar_close_d").assertDoesNotExist()
        lift("tab_bar_item_d")
        assertEquals("a w:d w:b w:c", line())

        dragWithFinger("rail_group_w", over = "tab_bar_item_a", down = 0.2f)
        node("group_menu_rename").assertDoesNotExist()
        lift("rail_group_w")
        assertEquals("w:d w:b w:c a", line())
    }

    @Test
    fun aFinger_heldOnAHeading_opensItsMenu_andDoesNotFoldTheGroup() {
        launch()
        heading("w").performTouchInput { longClick() }
        composeRule.waitForIdle()
        node("group_menu_rename").assertIsDisplayed()
        assertState(heading("w"), "Expanded")
    }

    private val manyTabs = (1..40).joinToString(" ") { "t$it" }

    @Test
    fun afterADrop_theListStaysAsItIs_withItsFirstTabGoneElsewhere() {
        launch(manyTabs, panes = listOf("t1"))
        val places = (2..8).associateWith { bounds("tab_bar_item_t$it").top }
        dragWithMouse("tab_bar_item_t1", over = "tab_bar_item_t8", down = 0.9f)
        drop("tab_bar_item_t1")
        assertEquals("t2", state.tabs.first().id)
        assertEquals("t1", state.tabs[7].id)
        // One place up each, into the room the first one left: the list didn't follow it down
        for ((n, top) in places) assertEquals("t$n", top - 50f, bounds("tab_bar_item_t$n").top)
    }

    @Test
    fun heldNearTheListsEnd_theListScrollsUnderTheTab_whichCanThenBeLetGoThere() {
        launch(manyTabs, panes = listOf("t1"))
        tabNode("t40").assertDoesNotExist()
        tabNode("t1").performMouseInput {
            moveTo(center)
            press()
            moveBy(Offset(0f, 12f))
        }
        val at = bounds("tab_bar_item_t1")
        val list = bounds("tab_rail_list")
        tabNode("t1").performMouseInput { moveTo(Offset(20f, list.bottom - 4f - at.top)) }
        composeRule.mainClock.advanceTimeBy(10_000)
        composeRule.waitForIdle()
        tabNode("t40").assertIsDisplayed()
        tabNode("t1").performMouseInput { release() }
        composeRule.waitForIdle()
        assertEquals("t1", state.tabs.last().id)
    }

    // --- the rail over the page ---

    @Test
    @Config(qualifiers = "w800dp-h600dp-land-mdpi")
    fun overThePage_theRailStaysOpenWhileATabIsMovedAlongIt_andClosesOnceItLeavesIt() {
        launch()
        click("tab_rail_toggle")
        assertTrue(chrome.tabRailOverlayOpen)
        dragWithMouse("tab_bar_item_d", over = "tab_bar_item_b", down = 0.2f)
        assertTrue("On its way to another place on the rail", chrome.tabRailOverlayOpen)
        drop("tab_bar_item_d")
        assertEquals("a w:d w:b w:c", line())
        assertTrue(chrome.tabRailOverlayOpen)

        // A slip off the edge is no way out of it, yet
        tabNode("d").performMouseInput {
            moveTo(center)
            press()
            moveTo(Offset(RemDimens.RailExpandedWidth.toPx() + 10f, centerY + 20f))
        }
        composeRule.waitForIdle()
        assertTrue(chrome.tabRailOverlayOpen)
        tabNode("d").performMouseInput { moveTo(Offset(500f, centerY)) }
        composeRule.waitForIdle()
        assertFalse(chrome.tabRailOverlayOpen)
        tabNode("d").performMouseInput { release() }
    }

    @Test
    @Config(qualifiers = "w800dp-h600dp-land-mdpi")
    fun overThePage_aGroupDraggedOffTheRail_leavesItOpen() {
        launch()
        click("tab_rail_toggle")
        dragWithMouse("rail_group_w", over = "tab_bar_item_d", down = 0.9f)
        heading("w").performMouseInput { moveTo(Offset(500f, 300f)) }
        composeRule.waitForIdle()
        assertTrue("There is nothing to drop it on there", chrome.tabRailOverlayOpen)
        heading("w").performMouseInput { release() }
        composeRule.waitForIdle()
        assertEquals("a w:b w:c d", line())
    }

    // --- the keyboard ---

    private fun pressOnTheFocused(key: Key) {
        composeRule.onNode(isFocused()).performKeyInput { pressKey(key) }
        composeRule.waitForIdle()
    }

    @Test
    fun fromTheKeyboard_aHeadingIsReachedAndFolded_andItsMenuRowsAreInOrder() {
        launch()
        composeRule.runOnIdle { inputModes!!.requestInputMode(InputMode.Keyboard) }
        tabNode("a").requestFocus()
        pressOnTheFocused(Key.Tab)
        heading("w").assertIsFocused()
        pressOnTheFocused(Key.Enter)
        assertState(heading("w"), "Collapsed")
        heading("w").assertIsFocused()
        pressOnTheFocused(Key.Tab)
        tabNode("d").assertIsFocused()
    }

    @Test
    fun aTabFoldedAwayWithTheFocusOnIt_leavesItToTheHeading() {
        launch()
        composeRule.runOnIdle { inputModes!!.requestInputMode(InputMode.Keyboard) }
        tabNode("c").requestFocus()
        composeRule.runOnUiThread { browserVm.setTabGroupCollapsed("w", true) }
        composeRule.waitForIdle()
        tabNode("c").assertDoesNotExist()
        heading("w").assertIsFocused()

        composeRule.runOnUiThread { browserVm.closeTabGroup("w") }
        composeRule.waitForIdle()
        tabNode("d").assertIsFocused()
    }

    @Test
    fun theGroupsInATabsMenu_haveTheFocus_andTheWayBackGivesItBack() {
        launch()
        composeRule.runOnIdle { inputModes!!.requestInputMode(InputMode.Keyboard) }
        tabNode("d").rightClick()
        click("tab_menu_to_group")
        node("tab_menu_groups_back").assertIsFocused()
        click("tab_menu_groups_back")
        node("tab_menu_to_group").assertIsFocused()
    }

    /** Chooses [label] among the actions a screen reader has for [node]. */
    private fun act(node: SemanticsNodeInteraction, label: String) {
        val actions = node.fetchSemanticsNode().config[SemanticsActions.CustomActions]
        composeRule.runOnUiThread { assertTrue(label, actions.single { it.label == label }.action()) }
        composeRule.waitForIdle()
    }

    @Test
    fun aScreenReader_movesTabsAndGroups_withoutADrag() {
        launch()
        act(tabNode("d"), "Move up")
        assertEquals("Into the open group above it", "a w:b w:c w:d", line())
        act(tabNode("d"), "Move up")
        assertEquals("a w:b w:d w:c", line())
        act(heading("w"), "Move up")
        assertEquals("w:b w:d w:c a", line())
        act(tabNode("b"), "Close tab")
        assertEquals("w:d w:c a", line())
    }

    @Test
    fun aTabMovedWithoutADrag_staysInSight() {
        launch(manyTabs, panes = listOf("t1"))
        val tall = bounds("tab_bar_item_t1").height
        // All of it; a tile scrolled away may still be found, with the bounds it had
        fun isInSight(n: Int) = tabNode("t$n").isDisplayed() && bounds("tab_bar_item_t$n").height >= tall
        val last = (1..40).last(::isInSight)
        assertTrue("$last", last in 5..35)

        // By a screen reader, a tab other than the active one
        act(tabNode("t$last"), "Move down")
        assertEquals("t$last", state.tabs[last].id)
        assertTrue(isInSight(last))

        // From the end of the list there is no way down, which must not count as a move later on
        node("tab_rail_list").performScrollToNode(hasTestTag("tab_bar_item_t40"))
        act(tabNode("t40"), "Move down")
        assertEquals("t40", state.tabs.last().id)

        // From the palette, the active tab
        composeRule.runOnUiThread { browserVm.selectTab("t5") }
        composeRule.waitForIdle()
        composeRule.runOnUiThread { browserVm.stepTab("t5", -1) }
        composeRule.waitForIdle()
        assertEquals("t5", state.tabs[3].id)
        assertTrue(isInSight(5))
    }

    /** Puts the tab [id] into the group w by its menu. */
    private fun addToWork(id: String) {
        tabNode(id).rightClick()
        click("tab_menu_to_group")
        click("tab_menu_group_w")
    }

    @Test
    fun aTabPutIntoAGroup_orTakenOut_isWhatStaysInSight_notTheActiveOne() {
        launch((1..60).joinToString(" ") { if (it in 28..30) "w:t$it" else "t$it" }, panes = listOf("t1"), railExpanded = true)
        node("tab_rail_list").performScrollToNode(hasTestTag("tab_bar_item_t45"))
        composeRule.waitForIdle()
        addToWork("t43")
        assertEquals("w", state.tabs[30].groupId)
        assertEquals("t43", state.tabs[30].id)
        assertTrue("Further up, after t30", inSight("tab_bar_item_t43"))
        assertFalse(inSight("tab_bar_item_t1"))

        // One that is the first in sight, and then the group's last: it stays where it is
        node("tab_rail_list").performScrollToNode(hasTestTag("tab_bar_item_t43"))
        val top = bounds("tab_bar_item_t43").top
        tabNode("t43").rightClick()
        click("tab_menu_remove_from_group")
        assertNull(state.tabs[30].groupId)
        assertEquals(top, bounds("tab_bar_item_t43").top)
        assertTrue(inSight("tab_bar_item_t43"))

        // Into a new group of its own, whose heading comes above it
        tabNode("t43").rightClick()
        click("tab_menu_to_group")
        click("tab_menu_new_group")
        click("group_editor_confirm")
        assertTrue(inSight("tab_bar_item_t43"))
    }

    @Test
    fun aTabPutIntoAFoldedGroup_isOutOfSightThere_andTheListStaysAsItIs() {
        launch((1..60).joinToString(" ") { if (it in 28..30) "w:t$it" else "t$it" }, collapsed = "w", panes = listOf("t1"))
        node("tab_rail_list").performScrollToNode(hasTestTag("tab_bar_item_t45"))
        composeRule.waitForIdle()
        val top = bounds("tab_bar_item_t42").top
        addToWork("t43")
        tabNode("t43").assertDoesNotExist()
        assertEquals(top, bounds("tab_bar_item_t42").top)
        assertEquals("Closed up", top + 50f, bounds("tab_bar_item_t44").top)
    }

    // --- the palette ---

    @Test
    fun theCommandPalette_makesFillsAndFoldsGroups() {
        launch("a w:b w:c d", panes = listOf("d"))
        fun run(typed: String, command: String) {
            composeRule.runOnUiThread { chrome.showCommandPalette = true }
            node("command_palette_input").performTextInput(typed)
            composeRule.onNodeWithTag("palette_$command").performClick()
            composeRule.waitForIdle()
        }
        run("tab to group", "group_add_w")
        assertEquals("a w:b w:c w:d", line())
        run("collapse", "group_fold_w")
        assertTrue(state.tabGroups.single().isCollapsed)
        run("remove", "group_remove")
        assertEquals("a w:b w:c d", line())
        run("move tab", "tab_move_up")
        assertEquals("Past the collapsed group as a whole", "a d w:b w:c", line())
        run("new group", "group_new")
        node("group_editor").assertIsDisplayed()
    }

    @Test
    fun newGroup_andEnter_makesOne_inThePalette_andInGoToAddress() {
        launch()
        composeRule.runOnUiThread { chrome.showCommandPalette = true }
        composeRule.waitForIdle()
        node("command_palette_input").performTextInput("new group")
        node("command_palette_input").performKeyInput { pressKey(Key.Enter) }
        composeRule.waitForIdle()
        node("group_editor").assertIsDisplayed()
        click("group_editor_confirm")
        assertNotNull(state.tabs.first().groupId)

        composeRule.runOnUiThread { chrome.toggleGoToAddress() }
        composeRule.waitForIdle()
        node("go_to_address_input").performTextClearance()
        node("go_to_address_input").performTextInput("new group")
        node("go_to_address_input").performKeyInput { pressKey(Key.Enter) }
        composeRule.waitForIdle()
        node("group_editor").assertIsDisplayed()
        assertEquals("No search", "https://a.example/", state.activeTab?.url)
    }

    @Test
    fun addOrMove_andEnter_searches_andOnlyGroupMakesAGroup() {
        launch("a w:b w:c d")
        fun goTo(typed: String) {
            composeRule.runOnUiThread { chrome.toggleGoToAddress() }
            composeRule.waitForIdle()
            node("go_to_address_input").performTextClearance()
            node("go_to_address_input").performTextInput(typed)
            node("go_to_address_input").performKeyInput { pressKey(Key.Enter) }
            composeRule.waitForIdle()
        }
        goTo("add")
        node("group_editor").assertDoesNotExist()
        assertTrue(state.activeTab!!.url, state.activeTab!!.url.endsWith("=add"))
        composeRule.runOnUiThread { browserVm.selectTab("b") }
        goTo("move")
        node("group_editor").assertDoesNotExist()
        assertTrue(state.activeTab!!.url, state.activeTab!!.url.endsWith("=move"))
        goTo("group")
        node("group_editor").assertIsDisplayed()
    }

    // --- a phone's tab switcher ---

    private fun openSwitcher() {
        composeRule.runOnUiThread { chrome.showTabSwitcher = true }
        composeRule.waitForIdle()
    }

    private fun card(id: String) = node("switcher_tab_$id")

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun onAPhone_holdingEnterOnACard_showsTheTab_ratherThanClosingIt() {
        launch()
        openSwitcher()
        composeRule.runOnIdle { inputModes!!.requestInputMode(InputMode.Keyboard) }
        reach("switcher_tab_d").requestFocus()
        card("d").performKeyInput { keyDown(Key.Enter); advanceEventTime(1200); keyUp(Key.Enter) }
        composeRule.waitForIdle()
        assertEquals("a w:b w:c d", line())
        assertEquals("d", state.activeTabId)
    }

    /** The node tagged [tag] in the switcher, which scrolls to it. */
    private fun reach(tag: String): SemanticsNodeInteraction {
        composeRule.onNode(hasScrollToIndexAction() and hasAnyAncestor(hasTestTag("tab_switcher")))
            .performScrollToNode(hasTestTag(tag))
        return node(tag)
    }

    /** Each row of cards draws its own part of it. */
    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun onAPhone_theLineBesideAGroup_isWholeBetweenTwoOfItsCards() {
        launch("w:b w:c d", panes = listOf("b"))
        openSwitcher()
        val (first, second) = listOf("b", "c").map { card(it).fetchSemanticsNode() }
        val screen = InstrumentationRegistry.getInstrumentation().uiAutomation.takeScreenshot()
        // 3 dp wide, and 4 dp from the cards: the outermost of its pixels
        val x = first.positionOnScreen.x.toInt() - 14
        val top = first.positionOnScreen.y.toInt()
        val line = screen.getPixel(x, top + first.size.height / 2)
        assertNotEquals("There is a line", screen.getPixel(x - 4, top + first.size.height / 2), line)
        val between = top..second.positionOnScreen.y.toInt() + 40
        assertEquals("Where it is broken", emptyList<Int>(), between.filter { screen.getPixel(x, it) != line })
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun onAPhone_theSwitcherShowsAGroupAsASection_thatFolds() {
        launch()
        openSwitcher()
        reach("switcher_group_w").assertIsDisplayed().assertContentDescriptionEquals("Work, group, 2 tabs")
        assertState(node("switcher_group_w"), "Expanded")
        val heading = node("switcher_group_w").getUnclippedBoundsInRoot()
        val menu = node("switcher_group_menu_w").getUnclippedBoundsInRoot()
        assertTrue("A finger's height", heading.height >= 48.dp && menu.height >= 40.dp)
        assertTrue("Side by side within the screen", heading.left >= 0.dp && heading.right <= menu.left && menu.right <= 360.dp)
        reach("switcher_tab_b").assertIsDisplayed()

        reach("switcher_group_w").performClick()
        composeRule.waitForIdle()
        assertState(node("switcher_group_w"), "Collapsed")
        card("b").assertDoesNotExist()
        reach("switcher_tab_d").assertIsDisplayed()
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun onAPhone_theHeadingsMenuIsTheRails_behindAButtonOrALongPress() {
        launch()
        openSwitcher()
        reach("switcher_group_w").performTouchInput { longClick() }
        composeRule.waitForIdle()
        node("group_menu_rename").assertIsDisplayed()
        assertState(node("switcher_group_w"), "Expanded")
        click("group_menu_rename")
        node("group_name_field").performTextReplacement("Office")
        click("group_editor_confirm")
        reach("switcher_group_w").assertContentDescriptionEquals("Office, group, 2 tabs")

        click("switcher_group_menu_w")
        click("group_menu_new_tab")
        node("tab_switcher").assertDoesNotExist()
        assertEquals("w", state.activeTab?.groupId)
        assertEquals(3, state.tabs.count { it.groupId == "w" })
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun onAPhone_theColoursStandInOneRow_eachWideEnoughForAFinger() {
        launch()
        openSwitcher()
        reach("switcher_group_w")
        click("switcher_group_menu_w")
        click("group_menu_colour")
        val cells = TabGroupColors.keys.map { node("group_colour_$it").getUnclippedBoundsInRoot() }
        assertEquals("One row", 1, cells.map { it.top }.distinct().size)
        cells.forEach { assertTrue("$it", it.width >= 44.dp && it.height >= 48.dp) }
        val dialog = node("group_editor").getUnclippedBoundsInRoot()
        assertTrue("$dialog", dialog.left >= 16.dp && dialog.right <= 344.dp && cells.last().right <= dialog.right)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun onAPhone_aCardsMenuPutsItInAGroupAndTakesItOut() {
        launch()
        openSwitcher()
        reach("switcher_tab_d").performTouchInput { longClick() }
        composeRule.waitForIdle()
        click("tab_menu_to_group")
        click("tab_menu_group_w")
        assertEquals("a w:b w:c w:d", line())
        reach("switcher_tab_b").performTouchInput { longClick() }
        composeRule.waitForIdle()
        click("tab_menu_remove_from_group")
        assertEquals("a b w:c w:d", line())
    }

    /** The first card of the switcher that is in sight, by the number in its id. */
    private fun firstCard(): Int = (1..40).first { composeRule.onAllNodesWithTag("switcher_tab_t$it").fetchSemanticsNodes().isNotEmpty() && card("t$it").isDisplayed() }

    private fun top(id: String) = card(id).getUnclippedBoundsInRoot().top

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun onAPhone_theFirstCardInSightPutIntoAGroupFarAway_leavesTheSwitcherWhereItIs() {
        launch((1..40).joinToString(" ") { if (it < 3) "w:t$it" else "t$it" })
        openSwitcher()
        reach("switcher_tab_t20")
        composeRule.waitForIdle()
        val first = firstCard()
        assertTrue("$first", first in 10..20)
        val next = "t${first + 1}"
        val before = top(next)
        // By its menu; the card may be cut off at the top
        card("t$first").performSemanticsAction(SemanticsActions.OnLongClick)
        composeRule.waitForIdle()
        click("tab_menu_to_group")
        click("tab_menu_group_w")
        assertEquals("t$first", state.tabs[2].id)
        assertEquals("w", state.tabs[2].groupId)
        assertEquals("The one after it hasn't moved", before, top(next))
        assertTrue(card(next).isDisplayed())
        assertEquals("The one before it took its place", first - 1, firstCard())
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun onAPhone_aScreenReaderHearsACardsGroup_andMovesItWithoutADrag() {
        launch("a w:b w:c d p:*e")
        openSwitcher()
        reach("switcher_tab_b").assertContentDescriptionEquals("Page b, in Work")
        reach("switcher_tab_e").assertContentDescriptionEquals("e.example, in Presents")
        reach("switcher_tab_d").assert(SemanticsMatcher.keyNotDefined(SemanticsProperties.ContentDescription))
        val before = top("d")
        act(card("d"), "Move up")
        assertEquals("a w:b w:c w:d p:*e", line())
        assertEquals("It stays under the finger, and the others pass it", before, top("d"))
        card("d").assertContentDescriptionEquals("Page d, in Work")
        act(card("d"), "Move up")
        assertEquals("a w:b w:d w:c p:*e", line())
        assertEquals(before, top("d"))

        val heading = reach("switcher_group_w").getUnclippedBoundsInRoot().top
        act(node("switcher_group_w"), "Move up")
        assertEquals("w:b w:d w:c a p:*e", line())
        assertTrue(node("switcher_group_w").isDisplayed())
        assertTrue("$heading", node("switcher_group_w").getUnclippedBoundsInRoot().top <= heading)
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun onAPhone_aCardASearchFound_saysItsGroup_butHasNoNeighboursToPass() {
        launch()
        openSwitcher()
        node("switcher_search").performTextInput("page")
        composeRule.waitForIdle()
        reach("switcher_tab_b").assertContentDescriptionEquals("In Work")
        card("b").assert(SemanticsMatcher.keyNotDefined(SemanticsActions.CustomActions))
    }

    @Test
    @Config(qualifiers = "w360dp-h740dp-port-xhdpi")
    fun onAPhone_aSearchFindsTabsOfFoldedGroups_andSaysWhichGroup() {
        launch(collapsed = "w")
        openSwitcher()
        card("c").assertDoesNotExist()
        node("switcher_search").performTextInput("page c")
        composeRule.waitForIdle()
        card("c").assertIsDisplayed()
        node("switcher_group_w").assertDoesNotExist()
        composeRule.onNodeWithTag("switcher_tab_group_c", useUnmergedTree = true).assertIsDisplayed()
            .assertContentDescriptionEquals("In Work")
        assertFalse(
            "The chip's letter isn't read as well",
            card("c").fetchSemanticsNode().config[SemanticsProperties.Text].any { it.text == "W" }
        )
        card("c").performClick()
        composeRule.waitForIdle()
        assertEquals("c", state.activeTabId)
        assertFalse("Shown, so its group is open", state.tabGroups.single().isCollapsed)
    }
}
