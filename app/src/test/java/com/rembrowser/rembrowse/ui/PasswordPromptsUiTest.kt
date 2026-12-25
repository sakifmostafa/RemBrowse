package com.rembrowser.rembrowse.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.focusable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertContentDescriptionEquals
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertHeightIsAtLeast
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsNotSelected
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyAncestor
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.DpSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.engine.LoginField
import com.rembrowser.rembrowse.model.SaveOffer
import com.rembrowser.rembrowse.model.SavedLogin
import com.rembrowser.rembrowse.ui.components.PagePasswordActions
import com.rembrowser.rembrowse.ui.components.PasswordOfferOverlay
import com.rembrowser.rembrowse.ui.components.PasswordSuggestionsOverlay
import com.rembrowser.rembrowse.ui.components.PermissionActionDelayMillis
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import com.rembrowser.rembrowse.viewmodel.LoginOffer
import com.rembrowser.rembrowse.viewmodel.LoginSuggestions
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** The saved passwords suggested over a page, and the question whether to save one, on a phone. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h720dp-port-mdpi")
class PasswordPromptsUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    private val shop = "https://shop.example"
    private val names = listOf("alice", "bob", "")

    private fun logins(names: List<String> = this.names, origin: String = shop) =
        names.mapIndexed { index, name -> SavedLogin("id-$index", origin, name, changedMillis = 0) }

    private fun suggestions(names: List<String> = this.names, origin: String = shop, marked: Int = -1) =
        LoginSuggestions(LoginField("a", origin), logins(names, origin), marked)

    private fun offer(what: SaveOffer = SaveOffer.Save, username: String = "alice", id: Int = 1, failures: Int = 0) =
        LoginOffer(id, "a", shop, username, what, failures = failures)

    /** What was chosen or answered, in order. */
    private val done = mutableListOf<String>()
    private var focusReturns = 0
    private val actions = PagePasswordActions(
        onChoose = { done += "choose ${it.username}" },
        onCloseSuggestions = { done += "close" },
        onSave = { offer, replaced -> done += "save ${offer.id} in the place of ${replaced?.username}" },
        onNeverSave = { done += "never ${it.id}" },
        onNotNow = { done += "not now ${it.id}" }
    )

    private var suggested by mutableStateOf<LoginSuggestions?>(null)
    private var asked by mutableStateOf<LoginOffer?>(null)

    /** A pane with a page that can have the focus. */
    @Composable
    private fun Pane(size: DpSize, fontScale: Float) {
        CompositionLocalProvider(LocalDensity provides Density(LocalDensity.current.density, fontScale)) {
            RemBrowseTheme {
                Box(Modifier.size(size).testTag("pane"), contentAlignment = Alignment.TopStart) {
                    Box(Modifier.size(100.dp).testTag("page").focusable())
                    PasswordOfferOverlay(asked, findBarOpen = false, actions, onReturnFocus = { focusReturns++ })
                    PasswordSuggestionsOverlay(suggested, actions)
                }
            }
        }
    }

    private fun show(size: DpSize = DpSize(360.dp, 640.dp), fontScale: Float = 1f) =
        composeRule.setContent { Pane(size, fontScale) }

    /** As a frame on screen: the half second only starts once something has been drawn (see PermissionPromptUiTest). */
    private fun drawFrame() = composeRule.runOnUiThread {
        val root = composeRule.activity.window.decorView
        root.viewTreeObserver.dispatchOnPreDraw()
        val bitmap = Bitmap.createBitmap(root.width.coerceAtLeast(1), root.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
        val canvas = Canvas(bitmap)
        root.draw(canvas)
        canvas.setBitmap(null)
        bitmap.recycle()
    }

    private fun runFrames(millis: Long) {
        val start = composeRule.mainClock.currentTime
        while (composeRule.mainClock.currentTime - start < millis) {
            composeRule.mainClock.advanceTimeByFrame()
            drawFrame()
        }
    }

    /** Lets the animation and the half second pass. */
    private fun waitUntilReady() {
        composeRule.mainClock.autoAdvance = false
        runFrames(PermissionActionDelayMillis + 700)
    }

    private fun tap(tag: String) = composeRule.onNodeWithTag(tag).performClick()

    // Suggestions

    @Test
    fun theBar_namesWhatIsSaved() {
        suggested = suggestions()
        show()
        composeRule.onNodeWithText("Use a saved password").assertIsDisplayed()
        composeRule.onNodeWithText("alice").assertIsDisplayed()
        composeRule.onNodeWithText("bob").assertIsDisplayed()
        composeRule.onNodeWithText("No username").assertIsDisplayed()
        composeRule.onNodeWithTag("password_suggestions_insecure").assertDoesNotExist()
        composeRule.onNodeWithTag("password_suggestion_0").assertHeightIsAtLeast(48.dp)
        tap("password_suggestions_close")
        assertEquals(listOf("close"), done)
    }

    @Test
    fun overHttp_theBarWarns() {
        suggested = suggestions(origin = "http://shop.example")
        show()
        composeRule.onNodeWithText("This page isn't secure. Others on the network could read the password.").assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aTapMeantForThePage_choosesNothing() {
        composeRule.mainClock.autoAdvance = false
        show()
        runFrames(100)
        suggested = suggestions()
        runFrames(300)
        tap("password_suggestion_1")
        assertTrue("Chosen right as it came up", done.isEmpty())
        runFrames(PermissionActionDelayMillis + 500)
        tap("password_suggestion_1")
        assertEquals(listOf("choose bob"), done)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun thePage_keepsTheFocus_whateverIsDoneWithTheBar() {
        suggested = suggestions()
        show()
        composeRule.onNodeWithTag("page").requestFocus()
        waitUntilReady()
        val inBar = composeRule.onAllNodes(
            hasAnyAncestor(hasTestTag("password_suggestions")) and SemanticsMatcher.keyIsDefined(SemanticsActions.RequestFocus)
        ).fetchSemanticsNodes()
        // As a screen reader or Android's keyboard navigation would
        composeRule.runOnUiThread { inBar.forEach { it.config[SemanticsActions.RequestFocus].action?.invoke() } }
        composeRule.onNodeWithTag("page").assertIsFocused()
        composeRule.onNodeWithTag("page").performKeyInput { pressKey(Key.Tab) }
        composeRule.onNodeWithTag("page").assertIsFocused()
        tap("password_suggestion_0")
        composeRule.onNodeWithTag("page").assertIsFocused()
        assertEquals(listOf("choose alice"), done)
    }

    @Test
    fun theMarkedOne_isSelected_andAScreenReaderHearsWhichItIs() {
        suggested = suggestions()
        show()
        composeRule.onNodeWithTag("password_suggestion_1").assertIsNotSelected()
        suggested = suggestions(marked = 1)
        composeRule.onNodeWithTag("password_suggestion_1").assertIsSelected()
        composeRule.onNodeWithTag("password_suggestion_0").assertIsNotSelected()
        composeRule.onNodeWithTag("password_suggestions_title").assertContentDescriptionEquals("bob, 2 of 3. Enter to use it.")
    }

    @Test
    fun manyLogins_leaveThePageInView_andTheMarkedOneIsScrolledTo() {
        val many = List(20) { "user$it" }
        suggested = suggestions(many)
        show()
        val bar = composeRule.onNodeWithTag("password_suggestions").getUnclippedBoundsInRoot()
        assertTrue("${bar.height} of 640.dp", bar.height < 250.dp)
        suggested = suggested!!.copy(marked = 19)
        composeRule.onNodeWithTag("password_suggestion_19").assertIsDisplayed()
        composeRule.onNodeWithTag("password_suggestions_title").assertIsDisplayed()
    }

    @Test
    fun aboveAKeyboard_withVeryLargeText_everythingCanBeReached() {
        suggested = suggestions(origin = "http://shop.example")
        show(DpSize(360.dp, 260.dp), fontScale = 2f)
        composeRule.onNodeWithTag("password_suggestions_title").assertIsDisplayed()
        composeRule.onNodeWithTag("password_suggestions_close").assertIsDisplayed()
        composeRule.onNodeWithTag("password_suggestions_insecure").assertIsDisplayed()
        composeRule.onNodeWithTag("password_suggestion_2").performScrollTo().assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aboveTheKeyboardOfAPhoneHeldSideways_thereIsALoginToChoose() {
        composeRule.mainClock.autoAdvance = false
        suggested = suggestions()
        show(DpSize(580.dp, 90.dp))
        runFrames(300)
        composeRule.onNodeWithTag("password_suggestions_title").assertIsDisplayed().assertContentDescriptionEquals("Use a saved password")
        composeRule.onNodeWithTag("password_suggestions_close").assertIsDisplayed()
        val first = composeRule.onNodeWithTag("password_suggestion_0").getUnclippedBoundsInRoot()
        assertTrue("$first", first.height >= 48.dp && first.bottom <= 90.dp)
        tap("password_suggestion_0")
        assertTrue("It waits here, too", done.isEmpty())
        runFrames(PermissionActionDelayMillis + 500)
        tap("password_suggestion_0")
        assertEquals(listOf("choose alice"), done)

        suggested = suggestions(marked = 2)
        runFrames(500)
        composeRule.onNodeWithTag("password_suggestion_2").assertIsDisplayed()
        composeRule.onNodeWithTag("password_suggestions_title").assertContentDescriptionEquals("No username, 3 of 3. Enter to use it.")
    }

    // The offer to save

    @Test
    fun theCard_asksAboutWhatWouldBeSaved() {
        asked = offer()
        show()
        fun shows(vararg texts: String) = texts.forEach { composeRule.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed() }
        shows("shop.example", "Save your password?", "alice", "Save", "Not now", "Never for this site")

        asked = offer(SaveOffer.Update(logins().first()), id = 2)
        shows("Update your saved password?", "alice", "Update")

        asked = offer(SaveOffer.Update(logins().last()), id = 3)
        shows("Add this username to your saved password?", "alice", "Update")

        asked = offer(username = "", id = 4)
        shows("Save your password?", "The page gave no username. You can add it in Settings, Passwords.")

        asked = offer(id = 5).copy(origin = "http://192.168.1.20:8080")
        shows("http://192.168.1.20:8080")

        asked = offer(id = 6, failures = 1)
        shows("It couldn't be saved just now. Try again.", "Save")

        asked = offer(id = 7).copy(isBeforeNumber = true)
        shows("alice", "This is about the password, not the number you entered after it.", "Save")
    }

    @Test
    fun whereACodeWouldDoHarm_theCardRemindsOfIt() {
        val (alice, bob, unnamed) = logins()
        fun note(what: SaveOffer, isShortNumber: Boolean = false, username: String = "alice", isBeforeNumber: Boolean = false): String? {
            asked = offer(what, username, id = (asked?.id ?: 0) + 1).copy(isShortNumber = isShortNumber, isBeforeNumber = isBeforeNumber)
            return composeRule.onAllNodesWithText("a code you were sent", substring = true, useUnmergedTree = true)
                .fetchSemanticsNodes().singleOrNull()?.config?.get(SemanticsProperties.Text)?.single()?.text
        }
        asked = offer()
        show()
        val replacing = "If this is a code you were sent, choose Not now: it won't work again."
        assertEquals("There is no password to lose", null, note(SaveOffer.Save))
        assertEquals(replacing, note(SaveOffer.Update(alice)))
        assertEquals(replacing, note(SaveOffer.Which(listOf(alice, bob)), username = ""))
        assertEquals("Codes mostly come without one", replacing, note(SaveOffer.Save, username = ""))
        assertEquals("The code came after it", null, note(SaveOffer.Update(alice), isBeforeNumber = true))
        assertEquals("This is a short number. If it's a code you were sent, choose Not now: it won't work again.", note(SaveOffer.Save, isShortNumber = true))
        for (saved in listOf(SaveOffer.Update(unnamed), SaveOffer.Update(alice, sameAs = bob))) {
            assertEquals("It is a password saved already", null, note(saved, isShortNumber = true))
        }
    }

    @Test
    fun withThePasswordOfAnotherAccount_theCardSaysWhatWouldBeLost() {
        val (alice, bob, unnamed) = logins()
        asked = offer(SaveOffer.Update(alice, sameAs = bob))
        show()
        fun shows(vararg texts: String) = texts.forEach { composeRule.onNodeWithText(it, useUnmergedTree = true).assertIsDisplayed() }
        shows("Same password for both accounts?", "It's the one saved for bob.", "Updating replaces the one saved for alice.", "Update")
        asked = offer(SaveOffer.Update(alice, sameAs = unnamed), id = 2)
        shows("It's the one saved without a username.", "Updating replaces the one saved for alice.")
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun tappingFast_getsNothingThrough() {
        composeRule.mainClock.autoAdvance = false
        suggested = suggestions()
        show()
        fun tapFast(tag: String) = repeat(10) {
            runFrames(300)
            tap(tag)
        }
        tapFast("password_suggestion_1")
        assertTrue("As a page can have the user do", done.isEmpty())
        runFrames(PermissionActionDelayMillis + 300)
        tap("password_suggestion_1")
        assertEquals(listOf("choose bob"), done)

        suggested = null
        asked = offer()
        tapFast("password_offer_save")
        assertEquals(1, done.size)
        runFrames(PermissionActionDelayMillis + 300)
        tap("password_offer_save")
        assertEquals("save 1 in the place of null", done.last())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aPressThatBeganTooEarly_countsForNothing_howeverLongItIsHeld() {
        composeRule.mainClock.autoAdvance = false
        suggested = suggestions()
        show()
        fun hold(tag: String, after: Long, meanwhile: () -> Unit = {}) {
            runFrames(after)
            composeRule.onNodeWithTag(tag).performTouchInput { down(Offset(centerX, height - 2f)) }
            meanwhile()
            runFrames(PermissionActionDelayMillis + 700)
            composeRule.onNodeWithTag(tag).performTouchInput { up() }
        }
        hold("password_suggestion_1", after = 200)
        assertTrue("As a page can have the user do", done.isEmpty())
        hold("password_suggestion_1", after = PermissionActionDelayMillis + 300)
        assertEquals("Begun in time, it may take as long as it likes", listOf("choose bob"), done)
        hold("password_suggestion_1", after = PermissionActionDelayMillis + 300) { suggested = suggestions() }
        assertEquals("The page brought up another list during the press", 1, done.size)

        suggested = null
        asked = offer()
        hold("password_offer_save", after = 200)
        assertEquals(1, done.size)
        // One line more, and the button is lower down, but still under the finger
        hold("password_offer_save", after = PermissionActionDelayMillis + 300) { asked = offer(username = "alice\nand more") }
        assertEquals("The answers moved during the press", 1, done.size)

        // Without a finger, as a screen reader does it
        runFrames(PermissionActionDelayMillis + 300)
        composeRule.onNodeWithTag("password_offer_save").performSemanticsAction(SemanticsActions.OnClick)
        assertEquals("save 1 in the place of null", done.last())
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun eachAnswer_waitsHalfASecond_andIsGivenOnce() {
        composeRule.mainClock.autoAdvance = false
        show()
        val answers = listOf(
            "password_offer_save" to "save 1 in the place of null",
            "password_offer_not_now" to "not now 2",
            "password_offer_never" to "never 3"
        )
        answers.forEachIndexed { index, (tag, expected) ->
            asked = offer(id = index + 1)
            runFrames(300)
            tap(tag)
            assertEquals("Too early", index, done.size)
            runFrames(PermissionActionDelayMillis + 500)
            tap(tag)
            assertEquals(expected, done.last())
        }
        assertEquals("The focus was never in the card", 0, focusReturns)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun withSeveralAccounts_theUserSaysWhichOneItIs() {
        asked = offer(SaveOffer.Which(logins(listOf("alice", "bob"))), username = "")
        show()
        waitUntilReady()
        composeRule.onNodeWithText("Which account is this password for?", useUnmergedTree = true).assertIsDisplayed()
        repeat(3) { composeRule.onNodeWithTag("password_offer_account_$it").assertIsNotSelected().assertHeightIsAtLeast(48.dp) }
        composeRule.onNodeWithTag("password_offer_save").assertIsNotEnabled()

        tap("password_offer_account_1")
        runFrames(100)
        composeRule.onNodeWithTag("password_offer_account_1").assertIsSelected()
        composeRule.onNodeWithTag("password_offer_save").assertIsEnabled()
        tap("password_offer_save")
        composeRule.onNodeWithText("Another account").performClick()
        runFrames(100)
        composeRule.onNodeWithTag("password_offer_account_1").assertIsNotSelected()
        tap("password_offer_save")
        assertEquals(listOf("save 1 in the place of bob", "save 1 in the place of null"), done)

        // The next question starts with nothing chosen, and there is one login without a username at most
        asked = offer(SaveOffer.Which(logins(listOf("alice", ""))), username = "", id = 2)
        runFrames(100)
        composeRule.onNodeWithTag("password_offer_save").assertIsNotEnabled()
        composeRule.onNodeWithTag("password_offer_account_2").assertDoesNotExist()
    }

    @Test
    fun escapeInTheCard_isNotNow_andThePageGetsTheFocusBack() {
        asked = offer()
        show()
        composeRule.onNodeWithTag("password_offer_save").requestFocus()
        composeRule.onNodeWithTag("password_offer_save").performKeyInput { pressKey(Key.Escape) }
        assertEquals(listOf("not now 1"), done)
        assertEquals(1, focusReturns)
    }

    @Test
    fun withLittleRoom_andVeryLargeText_theAnswersStayInView() {
        asked = offer(SaveOffer.Which(logins(List(12) { "someone.with.a.long.name$it@example.com" })), username = "")
        show(DpSize(360.dp, 420.dp), fontScale = 2f)
        listOf("save", "not_now", "never").forEach { answer ->
            val button = composeRule.onNodeWithTag("password_offer_$answer").assertIsDisplayed().getUnclippedBoundsInRoot()
            assertTrue("$answer ends at ${button.bottom}", button.bottom <= 410.dp && button.right <= 350.dp)
        }
        composeRule.onNodeWithTag("password_offer_account_12").performScrollTo().assertIsDisplayed()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun whereTheAnswersScrollAlong_theyWaitAnewOnceInSight_andThenStayThere() {
        composeRule.mainClock.autoAdvance = false
        asked = offer()
        show(DpSize(580.dp, 90.dp))
        waitUntilReady()
        val answer = composeRule.onNodeWithTag("password_offer_save")
        answer.assertIsNotDisplayed()
        // A finger brings them in sight, bit by bit
        fun inSight() = answer.fetchSemanticsNode().let { it.boundsInRoot.height >= it.size.height - 1 }
        repeat(8) {
            if (inSight()) return@repeat
            composeRule.onNodeWithTag("password_offer").performTouchInput { swipeUp() }
            runFrames(300)
        }
        assertTrue(inSight())
        tap("password_offer_save")
        assertTrue("The tap was on its way as the answer came under it", done.isEmpty())
        runFrames(PermissionActionDelayMillis + 300)
        tap("password_offer_save")
        assertEquals(listOf("save 1 in the place of null"), done)
    }

    @Test
    fun answered_theCardGoes() {
        asked = offer()
        show()
        asked = null
        composeRule.waitForIdle()
        composeRule.onAllNodes(hasTestTag("password_offer")).assertCountEquals(0)
    }
}
