package com.rembrowser.rembrowse.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasScrollToIndexAction
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createEmptyComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.fakes.InterfaceBrowser
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The tab switcher where there is little room: in low and narrow windows, in a larger interface and with large text. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w360dp-h740dp-port-xhdpi")
class TabSwitcherRoomUiTest {

    @get:Rule
    val composeRule = createEmptyComposeRule()

    private fun node(tag: String) = composeRule.onNodeWithTag(tag, useUnmergedTree = true)

    /** Opens the switcher in a window of that size, over the tabs that [prepare] opened, and has a [look] at it. */
    private fun inTheSwitcher(
        window: String,
        percent: Int = 100,
        fontScale: Float = 1f,
        prepare: BrowserViewModel.() -> Unit = {},
        look: InterfaceBrowser.() -> Unit
    ) {
        RuntimeEnvironment.setQualifiers(window)
        RuntimeEnvironment.setFontScale(fontScale)
        val app = InterfaceBrowser(percent)
        try {
            app.browser.prepare()
            app.show()
            composeRule.waitForIdle()
            composeRule.runOnUiThread { app.chrome.showTabSwitcher = true }
            composeRule.waitForIdle()
            app.look()
        } finally {
            app.close()
        }
    }

    /** Forty tabs in the workspace in front, with one in their middle on screen. */
    private fun BrowserViewModel.openMany() {
        repeat(40) { openNewTab("https://t$it.example.com/") }
        selectTab(uiState.value.let { now -> now.tabs.filter { it.workspaceId == now.workspaceId }[20].id })
    }

    /**
     * What is wrong with where the card of the tab in front stands: it should be a third down the
     * cards' part of the window, but no further than all of it is in sight; and where that part is
     * lower than a card, the lower end of the card, with its title and its close button.
     */
    private fun InterfaceBrowser.placeOfTheCardInFront(): String? {
        val room = composeRule.onNode(hasScrollToIndexAction() and hasAnyAncestor(hasTestTag("tab_switcher"))).getUnclippedBoundsInRoot()
        val card = node("switcher_tab_${browser.uiState.value.activeTabId}").getUnclippedBoundsInRoot()
        val wanted = minOf(room.height / 3, room.height - card.height)
        val top = card.top - room.top
        // The keyboard's ring around it has its room, too
        val right = top in wanted - 5.dp..wanted + 5.dp && card.bottom <= room.bottom
        return if (right) null else "$top down instead of $wanted, ${card.height} high in ${room.height}"
    }

    @Test
    fun itOpensWithAllOfTheCardInFrontInSight_orItsTitleWhereThatIsAllThatFits() {
        val windows = listOf(
            "w1280dp-h800dp-land-mdpi", "w1280dp-h480dp-land-mdpi", "w800dp-h360dp-land-xhdpi", "w640dp-h360dp-land-xhdpi",
            "w360dp-h740dp-port-xhdpi", "w360dp-h640dp-port-xhdpi", "w360dp-h380dp-port-xhdpi"
        )
        val wrong = mutableListOf<String>()
        for (window in windows) for (percent in listOf(80, 100, 150)) for (another in listOf(false, true)) {
            inTheSwitcher(window, percent, prepare = {
                if (another) createWorkspace("Reading list", "book")
                openMany()
            }) {
                placeOfTheCardInFront()?.let { wrong += "$window at $percent%${if (another) ", with two workspaces" else ""}: $it" }
            }
        }
        assertEquals("", wrong.joinToString("\n"))
    }

    @Test
    fun inALowWindow_itShowsTheCardInFront_afterASearchToo_andInAnotherWorkspace() {
        inTheSwitcher("w800dp-h360dp-land-xhdpi", prepare = {
            openMany()
            createWorkspace("Reading list", "book")
            openMany()
        }) {
            node("switcher_search").performTextInput("example")
            composeRule.waitForIdle()
            node("switcher_search").performTextReplacement("")
            composeRule.waitForIdle()
            assertEquals("After a search", null, placeOfTheCardInFront())
            composeRule.runOnUiThread { browser.goToWorkspace(browser.uiState.value.workspaces.first().id) }
            composeRule.waitForIdle()
            assertEquals("In the other workspace", null, placeOfTheCardInFront())
        }
    }

    private fun lines(ofText: String): TextLayoutResult {
        val drawn = mutableListOf<TextLayoutResult>()
        composeRule.onNodeWithText(ofText, useUnmergedTree = true).assertIsDisplayed()
            .performSemanticsAction(SemanticsActions.GetTextLayoutResult) { it(drawn) }
        return drawn.single()
    }

    /** What it says before anything is typed ends in an ellipsis there, and what is typed scrolls. */
    @Test
    fun itsSearch_keepsToOneLine_whereThereIsNoRoomForTheWords() {
        val typed = "a search of more words than there is room for"
        // 320 dp are left of the first window
        for ((percent, fontScale) in listOf(150 to 1f, 100 to 1.6f, 100 to 2f, 150 to 2f)) {
            inTheSwitcher("w400dp-h800dp-port-xhdpi", percent, fontScale) {
                val hint = lines("Search tabs")
                assertEquals("At $percent%, text at $fontScale", 1, hint.lineCount)
                assertTrue("At $percent%, text at $fontScale: ${hint.size}", hint.isLineEllipsized(0) || hint.size.width >= hint.multiParagraph.maxIntrinsicWidth)
                node("switcher_search").performTextInput(typed)
                composeRule.waitForIdle()
                assertEquals(1, lines(typed).lineCount)
                assertTrue("Within the field", node("switcher_search").getUnclippedBoundsInRoot().height <= 40.dp)
            }
        }
    }
}
