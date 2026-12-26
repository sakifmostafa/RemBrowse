package com.rembrowser.rembrowse.ui

import android.graphics.Bitmap
import android.graphics.Canvas
import androidx.activity.ComponentActivity
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Devices
import androidx.compose.material.icons.outlined.Router
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.test.swipeUp
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.PopupProperties
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.engine.LoginField
import com.rembrowser.rembrowse.fakes.FakeAmoApiClient
import com.rembrowser.rembrowse.fakes.FakeBrowserEngine
import com.rembrowser.rembrowse.fakes.FakeBrowserStateRepository
import com.rembrowser.rembrowse.fakes.FakeDownloadHistoryStore
import com.rembrowser.rembrowse.fakes.FakeDownloadStorage
import com.rembrowser.rembrowse.fakes.FakeExtensionManager
import com.rembrowser.rembrowse.model.PermissionAnswer
import com.rembrowser.rembrowse.model.PermissionRequest
import com.rembrowser.rembrowse.model.SavedLogin
import com.rembrowser.rembrowse.model.SitePermissionKind
import com.rembrowser.rembrowse.model.SitePermissionKind.CAMERA
import com.rembrowser.rembrowse.model.SitePermissionKind.LOCAL_DEVICE
import com.rembrowser.rembrowse.model.SitePermissionKind.LOCAL_NETWORK
import com.rembrowser.rembrowse.model.SitePermissionKind.LOCATION
import com.rembrowser.rembrowse.model.SitePermissionKind.MICROPHONE
import com.rembrowser.rembrowse.model.SitePermissionKind.NOTIFICATIONS
import com.rembrowser.rembrowse.model.SitePermissionKind.PROTECTED_CONTENT
import com.rembrowser.rembrowse.model.SitePermissionKind.STORAGE_ACCESS
import com.rembrowser.rembrowse.ui.components.AddressBarSuggestionsPopup
import com.rembrowser.rembrowse.ui.components.LocalSiteIconsEnabled
import com.rembrowser.rembrowse.ui.components.NoticeSnackbar
import com.rembrowser.rembrowse.ui.components.PagePasswordActions
import com.rembrowser.rembrowse.ui.components.PaletteCommand
import com.rembrowser.rembrowse.ui.components.PasswordSuggestionsOverlay
import com.rembrowser.rembrowse.ui.components.PermissionActionDelayMillis
import com.rembrowser.rembrowse.ui.components.PermissionPromptCard
import com.rembrowser.rembrowse.ui.components.PermissionPromptOverlay
import com.rembrowser.rembrowse.ui.components.RemDropdownMenu
import com.rembrowser.rembrowse.ui.components.permissionAskText
import com.rembrowser.rembrowse.ui.components.permissionIcon
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import com.rembrowser.rembrowse.viewmodel.BrowserViewModel
import com.rembrowser.rembrowse.viewmodel.DownloadsViewModel
import com.rembrowser.rembrowse.viewmodel.ExtensionsViewModel
import com.rembrowser.rembrowse.viewmodel.LoginSuggestions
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
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.util.ReflectionHelpers

/** The permission card: what it says, which answers it gives, and the half second it ignores taps. */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w1280dp-h800dp-land-mdpi")
class PermissionPromptUiTest {

    @get:Rule
    val composeRule = createAndroidComposeRule<ComponentActivity>()

    /**
     * Draws the window once, as a frame on screen would. Robolectric never draws a window by
     * itself, and the card's answers only start their half second once they have been drawn.
     * Tests that call it run with native graphics, where the card's icons can be drawn.
     */
    private fun drawFrame() {
        composeRule.runOnUiThread {
            val root = composeRule.activity.window.decorView
            // As the window does each frame: the pre-draw listeners, then the drawing
            root.viewTreeObserver.dispatchOnPreDraw()
            val bitmap = Bitmap.createBitmap(root.width.coerceAtLeast(1), root.height.coerceAtLeast(1), Bitmap.Config.ARGB_8888)
            val canvas = Canvas(bitmap)
            root.draw(canvas)
            // Kept by the canvas, all the windows drawn in a test stay in memory: gigabytes
            canvas.setBitmap(null)
            bitmap.recycle()
        }
    }

    /** Lets [millis] pass with the window drawn every frame, as a screen would. */
    private fun runFrames(millis: Long) {
        val start = composeRule.mainClock.currentTime
        while (composeRule.mainClock.currentTime - start < millis) {
            composeRule.mainClock.advanceTimeByFrame()
            drawFrame()
        }
    }

    private val uiScope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)

    @After
    fun tearDown() {
        uiScope.cancel()
    }

    private fun request(
        kinds: Set<SitePermissionKind> = setOf(CAMERA),
        id: String = "r1",
        host: String = "web.example.org",
        embeddedHost: String? = null,
        offersAllowOnce: Boolean = kinds.all { it.offersAllowOnce }
    ) = PermissionRequest(
        id = id,
        tabId = "tab-1",
        origin = "https://$host",
        displayHost = host,
        kinds = kinds,
        embeddedHost = embeddedHost,
        offersAllowOnce = offersAllowOnce
    )

    private val answers = mutableListOf<Pair<String, PermissionAnswer>>()
    private var focusReturns = 0

    private var inputModes: InputModeManager? = null

    private fun showCard(request: PermissionRequest) {
        composeRule.setContent {
            inputModes = LocalInputModeManager.current
            RemBrowseTheme {
                PermissionPromptCard(
                    request = request,
                    onAnswer = { id, answer -> answers += id to answer },
                    onReturnFocus = { focusReturns++ }
                )
            }
        }
    }

    // --- the words ---

    @Test
    fun theCardNamesTheSiteAndWhatItWants() {
        showCard(request(setOf(CAMERA, MICROPHONE), host = "meet.example.org"))
        composeRule.onNodeWithText("meet.example.org wants to").assertIsDisplayed()
        composeRule.onNodeWithText("Use your camera and microphone").assertIsDisplayed()
    }

    @Test
    fun theAskTextForEachKind() {
        val expected = mapOf(
            setOf(CAMERA) to "Use your camera",
            setOf(MICROPHONE) to "Use your microphone",
            setOf(CAMERA, MICROPHONE) to "Use your camera and microphone",
            setOf(LOCATION) to "Know your location",
            setOf(NOTIFICATIONS) to "Show notifications",
            setOf(PROTECTED_CONTENT) to "Play protected content (DRM)",
            setOf(LOCAL_NETWORK) to "Connect to devices on your local network",
            setOf(LOCAL_DEVICE) to "Connect to apps and services on this device",
            setOf(CAMERA, LOCATION) to "Use your camera and know your location",
            setOf(MICROPHONE, LOCATION, NOTIFICATIONS) to "Use your microphone, know your location and show notifications"
        )
        expected.forEach { (kinds, text) ->
            assertEquals("text for $kinds", text, permissionAskText(kinds, null).text)
        }
    }

    @Test
    fun storageAccessNamesTheEmbeddedHostOrFallsBackToAGenericWords() {
        assertEquals(
            "Let comments.example.com use its cookies on this site",
            permissionAskText(setOf(STORAGE_ACCESS), "comments.example.com").text
        )
        assertEquals(
            "Let an embedded site use its cookies on this site",
            permissionAskText(setOf(STORAGE_ACCESS), null).text
        )
    }

    @Test
    fun theCardShowsTheEmbeddedHostForStorageAccess() {
        showCard(request(setOf(STORAGE_ACCESS), host = "news.example.org", embeddedHost = "comments.example.com"))
        composeRule.onNodeWithText("news.example.org wants to").assertIsDisplayed()
        composeRule.onNodeWithText("Let comments.example.com use its cookies on this site").assertIsDisplayed()
    }

    @Test
    fun theCardAsksAboutTheLocalNetworkWithAllThreeAnswers() {
        showCard(request(setOf(LOCAL_NETWORK), host = "example.com"))
        composeRule.onNodeWithText("example.com wants to").assertIsDisplayed()
        composeRule.onNodeWithText("Connect to devices on your local network").assertIsDisplayed()
        composeRule.onNodeWithTag("permission_block").assertIsDisplayed()
        composeRule.onNodeWithTag("permission_allow_once").assertIsDisplayed()
        composeRule.onNodeWithTag("permission_allow").assertIsDisplayed()
    }

    @Test
    fun theCardAsksAboutThisDeviceWithAllThreeAnswers() {
        showCard(request(setOf(LOCAL_DEVICE), host = "example.com"))
        composeRule.onNodeWithText("example.com wants to").assertIsDisplayed()
        composeRule.onNodeWithText("Connect to apps and services on this device").assertIsDisplayed()
        composeRule.onNodeWithText("Allow this time").assertIsDisplayed()
    }

    @Test
    fun theLocalNetworkKindsHaveTheirOwnOutlinedIcons() {
        assertEquals(Icons.Outlined.Router, permissionIcon(setOf(LOCAL_NETWORK)))
        assertEquals(Icons.Outlined.Devices, permissionIcon(setOf(LOCAL_DEVICE)))
    }

    @Test
    fun aPortedHostIsShownWithItsPort() {
        showCard(request(setOf(LOCATION), host = "192.168.1.20:8080"))
        composeRule.onNodeWithText("192.168.1.20:8080 wants to").assertIsDisplayed()
    }

    // --- allow once ---

    @Test
    fun allowThisTimeIsShownOnlyWhenOffered() {
        showCard(request(setOf(LOCATION), offersAllowOnce = true))
        composeRule.onNodeWithTag("permission_allow_once").assertIsDisplayed()
        composeRule.onNodeWithTag("permission_block").assertIsDisplayed()
        composeRule.onNodeWithTag("permission_allow").assertIsDisplayed()
    }

    @Test
    fun noAllowThisTimeForNotifications() {
        showCard(request(setOf(NOTIFICATIONS)))
        composeRule.onNodeWithTag("permission_allow").assertIsDisplayed()
        composeRule.onNodeWithTag("permission_allow_once").assertDoesNotExist()
        composeRule.onNodeWithText("Allow this time").assertDoesNotExist()
    }

    // --- the half second ---

    private fun tapAnswerBeforeAndAfterTheDelay(tag: String, expected: PermissionAnswer) {
        composeRule.mainClock.autoAdvance = false
        showCard(request(setOf(LOCATION), id = "r9"))
        drawFrame()
        composeRule.mainClock.advanceTimeBy(100)

        composeRule.onNodeWithTag(tag).performClick()
        composeRule.mainClock.advanceTimeBy(350)
        composeRule.onNodeWithTag(tag).performClick()
        assertTrue("$tag answered inside the first half second: $answers", answers.isEmpty())

        composeRule.mainClock.advanceTimeBy(PermissionActionDelayMillis + 50)
        composeRule.onNodeWithTag(tag).performClick()
        assertEquals(listOf("r9" to expected), answers)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun blockIgnoresTapsForHalfASecondThenWorks() =
        tapAnswerBeforeAndAfterTheDelay("permission_block", PermissionAnswer.BLOCK)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun allowThisTimeIgnoresTapsForHalfASecondThenWorks() =
        tapAnswerBeforeAndAfterTheDelay("permission_allow_once", PermissionAnswer.ALLOW_ONCE)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun allowIgnoresTapsForHalfASecondThenWorks() =
        tapAnswerBeforeAndAfterTheDelay("permission_allow", PermissionAnswer.ALLOW)

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun oneOfManyFastTapsDoesNotAnswer() {
        composeRule.mainClock.autoAdvance = false
        showCard(request(setOf(LOCATION), id = "fast"))
        drawFrame()
        // The page has a game to tap as fast as you can, and asks in the middle of it
        repeat(20) {
            composeRule.mainClock.advanceTimeBy(100)
            composeRule.onNodeWithTag("permission_allow").performClick()
        }
        assertTrue("one of the taps answered: $answers", answers.isEmpty())

        composeRule.mainClock.advanceTimeBy(PermissionActionDelayMillis + 50)
        composeRule.onNodeWithTag("permission_allow").performClick()
        assertEquals(listOf("fast" to PermissionAnswer.ALLOW), answers)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aPressThatBeganInTheFirstHalfSecondDoesNotAnswerHoweverLongItIsHeld() {
        composeRule.mainClock.autoAdvance = false
        showCard(request(setOf(LOCATION), id = "held"))
        fun hold(after: Long) {
            runFrames(after)
            composeRule.onNodeWithTag("permission_allow").performTouchInput { down(center) }
            runFrames(PermissionActionDelayMillis * 2)
            composeRule.onNodeWithTag("permission_allow").performTouchInput { up() }
        }
        hold(after = 200)
        assertTrue("a press begun too early answered as it ended: $answers", answers.isEmpty())

        // As after any tap that came too early, the half second starts again
        hold(after = PermissionActionDelayMillis + 50)
        assertEquals("begun in time, it may take as long as it likes", listOf("held" to PermissionAnswer.ALLOW), answers)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aKeyPressedInTheFirstHalfSecondDoesNotAnswerHoweverLongItIsHeld() {
        composeRule.mainClock.autoAdvance = false
        showCard(request(setOf(LOCATION), id = "key"))
        // A button takes no focus while the window is used by touch
        composeRule.runOnIdle { inputModes!!.requestInputMode(InputMode.Keyboard) }
        composeRule.onNodeWithTag("permission_allow").requestFocus().assertIsFocused()
        fun hold(after: Long, millis: Long) {
            runFrames(after)
            // Held as on a keyboard: the key repeats after half a second
            composeRule.onNodeWithTag("permission_allow").performKeyInput {
                keyDown(Key.Enter)
                advanceEventTime(millis)
                keyUp(Key.Enter)
            }
        }
        hold(after = 250, millis = 50)
        assertTrue("a key pressed too early answered: $answers", answers.isEmpty())

        // More than half a second after the card came up, but not after that key
        hold(after = 300, millis = 1_000)
        assertTrue("a key pressed too early answered as it was let go: $answers", answers.isEmpty())

        hold(after = 50, millis = 1_000)
        assertEquals("pressed in time, once", listOf("key" to PermissionAnswer.ALLOW), answers)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aPressCutOffByAnotherDensityLeavesTheAnswersToAScreenReader() {
        composeRule.mainClock.autoAdvance = false
        var scale by mutableStateOf(1f)
        composeRule.setContent {
            CompositionLocalProvider(LocalDensity provides Density(scale)) {
                RemBrowseTheme {
                    PermissionPromptCard(request = request(id = "cut"), onAnswer = { id, answer -> answers += id to answer })
                }
            }
        }
        val allow = composeRule.onNodeWithTag("permission_allow")
        runFrames(PermissionActionDelayMillis * 2)
        allow.performTouchInput { down(center) }
        runFrames(50)
        // As when the interface size changes, or the window goes to another display
        scale = 1.25f
        runFrames(PermissionActionDelayMillis * 2)
        composeRule.onNodeWithTag("permission_allow").performTouchInput { cancel() }
        assertTrue("nothing was let go on an answer: $answers", answers.isEmpty())

        runFrames(PermissionActionDelayMillis * 2)
        allow.performSemanticsAction(SemanticsActions.OnClick)
        assertEquals(listOf("cut" to PermissionAnswer.ALLOW), answers)
    }

    @Test
    fun theDelayIsHalfASecond() {
        assertEquals(500L, PermissionActionDelayMillis)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aNewRequestInTheSameCardStartsTheHalfSecondAgain() {
        composeRule.mainClock.autoAdvance = false
        var current by mutableStateOf(request(setOf(LOCATION), id = "first"))
        composeRule.setContent {
            RemBrowseTheme {
                PermissionPromptCard(request = current, onAnswer = { id, answer -> answers += id to answer })
            }
        }
        drawFrame()
        composeRule.mainClock.advanceTimeBy(PermissionActionDelayMillis + 100)
        composeRule.onNodeWithTag("permission_allow").performClick()
        assertEquals(listOf("first" to PermissionAnswer.ALLOW), answers)

        current = request(setOf(CAMERA), id = "second")
        // Let the crossfade from the first request finish, so only one card is left to tap
        runFrames(300)
        composeRule.onNodeWithTag("permission_allow").performClick()
        runFrames(100)
        composeRule.onNodeWithTag("permission_allow").performClick()
        assertEquals("the second request answered too early", 1, answers.size)

        runFrames(PermissionActionDelayMillis + 50)
        composeRule.onNodeWithTag("permission_allow").performClick()
        assertEquals("second" to PermissionAnswer.ALLOW, answers.last())
    }

    /** Tells the window that another one came in front of it, or has gone again: Android does, Robolectric doesn't. */
    private fun setInFront(isInFront: Boolean) = composeRule.runOnUiThread {
        ReflectionHelpers.callInstanceMethod<Unit>(
            composeRule.activity.window.decorView.viewTreeObserver, "dispatchOnWindowFocusChange",
            ReflectionHelpers.ClassParameter.from(Boolean::class.javaPrimitiveType, isInFront)
        )
    }

    /** A page opens its list to choose from while the card is up: the double tap that closes it goes on to the card. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun theHalfSecondStartsWhenAWindowInFrontOfTheCardHasGone() {
        composeRule.mainClock.autoAdvance = false
        showCard(request())
        val allow = composeRule.onNodeWithTag("permission_allow")
        runFrames(PermissionActionDelayMillis + 100)
        setInFront(false)
        runFrames(2_000)
        setInFront(true)
        runFrames(120)
        allow.performClick()
        runFrames(PermissionActionDelayMillis - 100)
        allow.performClick()
        assertEquals("a tap meant for the window in front answered", emptyList<Any>(), answers)

        runFrames(PermissionActionDelayMillis + 50)
        allow.performClick()
        assertEquals(listOf("r1" to PermissionAnswer.ALLOW), answers)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aCardThatCameUpBehindAWindowWaitsUntilThatHasGone() {
        composeRule.mainClock.autoAdvance = false
        setInFront(false)
        showCard(request())
        setInFront(false)
        val allow = composeRule.onNodeWithTag("permission_allow")
        runFrames(2_000)
        allow.performClick()
        setInFront(true)
        runFrames(120)
        allow.performClick()
        assertEquals(emptyList<Any>(), answers)

        runFrames(PermissionActionDelayMillis + 50)
        allow.performClick()
        assertEquals(listOf("r1" to PermissionAnswer.ALLOW), answers)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aPressGoingOnWhenAWindowComesInFrontDoesNotAnswer() {
        composeRule.mainClock.autoAdvance = false
        showCard(request())
        val allow = composeRule.onNodeWithTag("permission_allow")
        runFrames(PermissionActionDelayMillis + 100)
        allow.performTouchInput { down(center) }
        setInFront(false)
        runFrames(50)
        setInFront(true)
        runFrames(PermissionActionDelayMillis + 100)
        allow.performTouchInput { up() }
        assertEquals(emptyList<Any>(), answers)

        runFrames(PermissionActionDelayMillis + 100)
        allow.performClick()
        assertEquals(listOf("r1" to PermissionAnswer.ALLOW), answers)
    }

    /**
     * What lies over the panes without taking the focus covers a part of them, and may stay: the card
     * beside it answers. But the second tap of a double tap that closes it goes on to the card.
     */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun theHalfSecondStartsAnewWhenSomethingWithoutTheFocusHasGone() {
        composeRule.mainClock.autoAdvance = false
        val things = listOf<Pair<String, @Composable BoxScope.(isThere: Boolean) -> Unit>>(
            "a notice" to { if (it) NoticeSnackbar(testTag = "notice", dismissLabel = "Dismiss", onDismiss = {}) { Text("Saved") } },
            "a menu on a text field" to {
                if (it) RemDropdownMenu(expanded = true, onDismissRequest = {}, properties = PopupProperties(focusable = false)) { Text("Copy") }
            },
            "the address bar's list" to {
                if (it) AddressBarSuggestionsPopup(
                    rows = listOf(PaletteCommand("page", "Tide tables", Icons.Outlined.Router) {}),
                    highlighted = null, width = 200.dp, anchorInset = 0.dp, onRun = {}, onDismiss = {}
                )
            },
            // These slide away, and are seen long after they went
            "the saved logins" to { isThere ->
                val field = LoginField("tab-1", "https://web.example.org")
                PasswordSuggestionsOverlay(
                    LoginSuggestions(field, listOf(SavedLogin("id", field.origin, "alice", changedMillis = 0))).takeIf { isThere },
                    PagePasswordActions(onChoose = {}, onCloseSuggestions = {}, onSave = { _, _ -> }, onNeverSave = {}, onNotNow = {})
                )
            }
        )
        var shown by mutableStateOf<(@Composable BoxScope.(Boolean) -> Unit)?>(null)
        var isThere by mutableStateOf(true)
        var asked by mutableStateOf(request())
        composeRule.setContent {
            RemBrowseTheme {
                Box(Modifier.fillMaxSize()) {
                    PermissionPromptCard(asked, onAnswer = { id, answer -> answers += id to answer }, onReturnFocus = {})
                    shown?.invoke(this, isThere)
                }
            }
        }
        fun allow() = composeRule.onNodeWithTag("permission_allow").performSemanticsAction(SemanticsActions.OnClick)
        things.forEach { (what, thing) ->
            answers.clear()
            composeRule.runOnUiThread {
                asked = request(id = what)
                shown = thing
                isThere = true
            }
            runFrames(PermissionActionDelayMillis + 500)
            allow()
            assertEquals("Beside $what", listOf(what to PermissionAnswer.ALLOW), answers)

            composeRule.runOnUiThread { isThere = false }
            runFrames(120)
            allow()
            assertEquals("Right after $what", 1, answers.size)
            runFrames(PermissionActionDelayMillis + 50)
            allow()
            assertEquals("Half a second after $what", 2, answers.size)
        }
    }

    /** The address bar's list closes at a press elsewhere. On the card that press is an answer, not the end of a double tap. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aPressOnTheCard_answers_thoughItClosedWhatLayBesideIt() {
        composeRule.mainClock.autoAdvance = false
        var isOpen by mutableStateOf(true)
        composeRule.setContent {
            RemBrowseTheme {
                Box(Modifier.fillMaxSize()) {
                    PermissionPromptCard(request(), onAnswer = { id, answer -> answers += id to answer }, onReturnFocus = {})
                    if (isOpen) NoticeSnackbar(testTag = "notice", dismissLabel = "Dismiss", onDismiss = {}, modifier = Modifier.align(Alignment.BottomEnd)) { Text("Saved") }
                }
            }
        }
        val allow = composeRule.onNodeWithTag("permission_allow")
        runFrames(PermissionActionDelayMillis + 500)
        allow.performTouchInput { down(center) }
        isOpen = false
        runFrames(100)
        composeRule.onNodeWithTag("notice").assertDoesNotExist()
        allow.performTouchInput { up() }
        assertEquals(listOf("r1" to PermissionAnswer.ALLOW), answers)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun theHalfSecondStartsWhenTheCardIsFirstDrawnNotWhenItIsComposed() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            RemBrowseTheme {
                PermissionPromptCard(request = request(setOf(LOCATION), id = "late"), onAnswer = { id, answer -> answers += id to answer })
            }
        }
        // Composed and laid out (so it can be hit), but no frame drawn yet: no screen shows it
        composeRule.mainClock.advanceTimeBy(PermissionActionDelayMillis * 2)
        composeRule.onNodeWithTag("permission_allow").performClick()
        assertTrue("answered before it was ever drawn: $answers", answers.isEmpty())

        runFrames(200)
        composeRule.onNodeWithTag("permission_allow").performClick()
        assertTrue("answered inside the first half second on screen: $answers", answers.isEmpty())

        runFrames(PermissionActionDelayMillis + 50)
        composeRule.onNodeWithTag("permission_allow").performClick()
        assertEquals(listOf("late" to PermissionAnswer.ALLOW), answers)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aCardThatJumpsUnderThePointerStartsTheHalfSecondAgain() {
        composeRule.mainClock.autoAdvance = false
        var top by mutableStateOf(0.dp)
        composeRule.setContent {
            RemBrowseTheme {
                Box(Modifier.size(600.dp)) {
                    PermissionPromptCard(
                        request = request(setOf(LOCATION), id = "moved"),
                        onAnswer = { id, answer -> answers += id to answer },
                        modifier = Modifier.offset { IntOffset(0, top.roundToPx()) }
                    )
                }
            }
        }
        drawFrame()
        // Long past the half second: it would take a tap here, if it stayed put
        composeRule.mainClock.advanceTimeBy(PermissionActionDelayMillis * 2)

        top = 120.dp
        composeRule.mainClock.advanceTimeBy(100)
        composeRule.onNodeWithTag("permission_allow").performClick()
        composeRule.mainClock.advanceTimeBy(250)
        composeRule.onNodeWithTag("permission_allow").performClick()
        assertTrue("answered inside half a second of moving: $answers", answers.isEmpty())

        composeRule.mainClock.advanceTimeBy(PermissionActionDelayMillis + 50)
        composeRule.onNodeWithTag("permission_allow").performClick()
        assertEquals(listOf("moved" to PermissionAnswer.ALLOW), answers)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aMoveOfAPixelOrTwoDoesNotStartTheWaitAgain() {
        composeRule.mainClock.autoAdvance = false
        var top by mutableStateOf(0.dp)
        composeRule.setContent {
            RemBrowseTheme {
                Box(Modifier.size(600.dp)) {
                    PermissionPromptCard(
                        request = request(setOf(LOCATION), id = "nudged"),
                        onAnswer = { id, answer -> answers += id to answer },
                        modifier = Modifier.offset { IntOffset(0, top.roundToPx()) }
                    )
                }
            }
        }
        drawFrame()
        composeRule.mainClock.advanceTimeBy(PermissionActionDelayMillis * 2)

        top = 2.dp
        composeRule.mainClock.advanceTimeBy(50)
        composeRule.onNodeWithTag("permission_allow").performClick()
        assertEquals(listOf("nudged" to PermissionAnswer.ALLOW), answers)
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun theFindBarOpeningAboveTheCardStartsTheHalfSecondAgain() {
        composeRule.mainClock.autoAdvance = false
        var findBarOpen by mutableStateOf(false)
        composeRule.setContent {
            RemBrowseTheme {
                // Too narrow for the card beside the find bar, so the card moves down below it
                Box(Modifier.size(600.dp)) {
                    PermissionPromptOverlay(
                        request = request(setOf(CAMERA), id = "under-find"),
                        findBarOpen = findBarOpen,
                        onAnswer = { id, answer -> answers += id to answer }
                    )
                }
            }
        }
        runFrames(PermissionActionDelayMillis * 2)

        findBarOpen = true
        // The card slides down for a moment; the wait starts again from where it settles
        runFrames(400)
        composeRule.onNodeWithTag("permission_allow").performClick()
        assertTrue("answered just after moving below the find bar: $answers", answers.isEmpty())

        runFrames(PermissionActionDelayMillis + 50)
        composeRule.onNodeWithTag("permission_allow").performClick()
        assertEquals(listOf("under-find" to PermissionAnswer.ALLOW), answers)
    }

    // --- dismissing ---

    @Test
    fun theCloseButtonDismissesAtOnce() {
        composeRule.mainClock.autoAdvance = false
        showCard(request())
        composeRule.mainClock.advanceTimeBy(50)

        composeRule.onNodeWithTag("permission_dismiss").performClick()

        assertEquals(listOf("r1" to PermissionAnswer.DISMISS), answers)
    }

    @Test
    fun escapeDismissesWhileFocusIsInTheCardAndFocusGoesBackToThePage() {
        showCard(request())
        composeRule.onNodeWithTag("permission_allow").requestFocus()

        composeRule.onNodeWithTag("permission_allow").performKeyInput { pressKey(Key.Escape) }

        assertEquals(listOf("r1" to PermissionAnswer.DISMISS), answers)
        assertEquals(1, focusReturns)
    }

    @Test
    fun escapeIsTakenOncePerPress() {
        showCard(request())
        composeRule.onNodeWithTag("permission_block").requestFocus()
        composeRule.onNodeWithTag("permission_block").performKeyInput { pressKey(Key.Escape) }
        assertEquals(1, answers.size)
    }

    @Test
    fun otherKeysDoNotAnswer() {
        showCard(request())
        composeRule.onNodeWithTag("permission_allow").requestFocus()
        composeRule.onNodeWithTag("permission_allow").performKeyInput { pressKey(Key.A) }
        assertTrue(answers.isEmpty())
    }

    // --- the overlay in a pane ---

    @Test
    fun theOverlayShowsTheRequestAndShowsNothingWithoutOne() {
        var shown by mutableStateOf<PermissionRequest?>(request(setOf(NOTIFICATIONS)))
        composeRule.setContent {
            RemBrowseTheme {
                Box(Modifier.fillMaxSize()) {
                    PermissionPromptOverlay(
                        request = shown,
                        findBarOpen = false,
                        onAnswer = { id, answer -> answers += id to answer }
                    )
                }
            }
        }
        composeRule.onNodeWithTag("permission_prompt").assertIsDisplayed()

        shown = null
        composeRule.waitForIdle()
        composeRule.mainClock.advanceTimeBy(1_000)
        composeRule.onNodeWithTag("permission_prompt").assertDoesNotExist()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun whereTheAnswersScrollAlong_theyWaitAnewOnceInSight_andThenStayThere() {
        composeRule.mainClock.autoAdvance = false
        composeRule.setContent {
            RemBrowseTheme {
                // What the keyboard leaves of a page on a phone held sideways
                Box(Modifier.size(580.dp, 90.dp)) {
                    PermissionPromptOverlay(request(), findBarOpen = false, onAnswer = { id, answer -> answers += id to answer })
                }
            }
        }
        runFrames(PermissionActionDelayMillis + 700)
        val allow = composeRule.onNodeWithTag("permission_allow")
        allow.assertIsNotDisplayed()
        // A finger brings them in sight, bit by bit
        fun inSight() = allow.fetchSemanticsNode().let { it.boundsInRoot.height >= it.size.height - 1 }
        repeat(8) {
            if (inSight()) return@repeat
            composeRule.onNodeWithTag("permission_prompt").performTouchInput { swipeUp() }
            runFrames(300)
        }
        assertTrue(inSight())
        allow.performClick()
        assertTrue("The tap was on its way as the answer came under it", answers.isEmpty())
        runFrames(PermissionActionDelayMillis + 300)
        allow.performClick()
        assertEquals(listOf("r1" to PermissionAnswer.ALLOW), answers)
    }

    // --- in the whole screen ---

    private val chrome = BrowserChromeState()

    /** The whole screen with a page from meet.example.org in it: the engine, and the page's tab. */
    private fun showScreen(): Pair<FakeBrowserEngine, String> {
        val engine = FakeBrowserEngine()
        val browserVm = BrowserViewModel(engine, FakeBrowserStateRepository())
        val extVm = ExtensionsViewModel(FakeExtensionManager(), FakeAmoApiClient(), uiScope)
        val downloadsVm = DownloadsViewModel(
            storage = FakeDownloadStorage(),
            history = FakeDownloadHistoryStore(),
            scope = uiScope,
            ioDispatcher = Dispatchers.Unconfined
        )
        composeRule.setContent {
            CompositionLocalProvider(LocalSiteIconsEnabled provides false) {
                RemBrowseTheme {
                    RemBrowseScreen(
                        browserViewModel = browserVm,
                        extensionsViewModel = extVm,
                        downloadsViewModel = downloadsVm,
                        versionName = "test",
                        onPickLocalXpi = {},
                        chrome = chrome,
                        paneViewport = { _, modifier -> Box(modifier) },
                        extensionPopupContent = { Box(it) }
                    )
                }
            }
        }
        val tab = browserVm.uiState.value.activeTabId!!
        composeRule.runOnUiThread {
            browserVm.navigatePane(0, "https://meet.example.org/")
            engine.sessions.getValue(tab).simulatePageLoad("https://meet.example.org/", "Meet", canGoBack = false)
        }
        composeRule.waitForIdle()
        return engine to tab
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun aSitesRequestAppearsInItsPaneAndAnAnswerReachesTheEngine() {
        val (engine, tab) = showScreen()
        composeRule.onNodeWithTag("permission_prompt").assertDoesNotExist()

        val ask = engine.simulatePermissionRequest(tab, "https://meet.example.org", setOf(CAMERA, MICROPHONE))
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("permission_prompt").assertIsDisplayed()
        composeRule.onNodeWithText("meet.example.org wants to").assertIsDisplayed()

        drawFrame()
        composeRule.mainClock.advanceTimeBy(PermissionActionDelayMillis + 200)
        composeRule.onNodeWithTag("permission_allow").performClick()
        composeRule.waitForIdle()

        assertEquals(PermissionAnswer.ALLOW, ask.answer)
        composeRule.onNodeWithTag("permission_prompt").assertDoesNotExist()
    }

    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    fun fastTapsOnThePageBesideTheCardKeepItsAnswersWaiting() {
        val (engine, tab) = showScreen()
        composeRule.mainClock.autoAdvance = false
        val ask = engine.simulatePermissionRequest(tab, "https://meet.example.org", setOf(CAMERA, MICROPHONE))
        // The card slides in while the game under it goes on
        runFrames(400)
        val pane = composeRule.onNodeWithTag("browser_pane_0")
        val inPane = pane.fetchSemanticsNode().boundsInRoot.topLeft
        val card = composeRule.onNodeWithTag("permission_prompt").fetchSemanticsNode().boundsInRoot
        val allow = composeRule.onNodeWithTag("permission_allow").fetchSemanticsNode().boundsInRoot
        fun tap(at: Offset) = pane.performTouchInput { click(at - inPane) }

        repeat(8) {
            // On the page right below the card, and on the card above its answers
            tap(Offset(allow.center.x, card.bottom + 6f))
            runFrames(100)
            tap(Offset(allow.center.x, allow.top - 6f))
            runFrames(100)
        }
        tap(allow.center)
        runFrames(100)
        assertNull("a tap among others answered", ask.answer)

        runFrames(PermissionActionDelayMillis + 50)
        tap(allow.center)
        runFrames(100)
        assertEquals(PermissionAnswer.ALLOW, ask.answer)
    }

    /** A tab chosen there with a double tap: the second tap goes on to what comes up behind it. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w700dp-h800dp-port-mdpi")
    fun theHalfSecondStartsWhenWhatLiesOverThePanesHasGone() {
        val (engine, tab) = showScreen()
        composeRule.mainClock.autoAdvance = false
        var asked = 0
        listOf<Pair<String, (Boolean) -> Unit>>(
            "the tab switcher" to { chrome.showTabSwitcher = it },
            "the rail over the page" to { chrome.tabRailOverlayOpen = it }
        ).forEach { (what, show) ->
            val ask = engine.simulatePermissionRequest(tab, "https://meet${asked++}.example.org", setOf(CAMERA))
            runFrames(1_500)
            composeRule.runOnUiThread { show(true) }
            runFrames(2_000)
            composeRule.runOnUiThread { show(false) }
            // The card's own button, wherever something else on its way out may still be
            fun choose() = composeRule.onNodeWithTag("permission_allow").performSemanticsAction(SemanticsActions.OnClick)
            runFrames(120)
            choose()
            runFrames(100)
            assertNull(what, ask.answer)
            runFrames(PermissionActionDelayMillis + 50)
            choose()
            runFrames(500)
            assertEquals(what, PermissionAnswer.ALLOW, ask.answer)
        }
    }

    /** Under the page nobody sees them: they go, or its question would wait for as long as they are open. */
    @Test
    @GraphicsMode(GraphicsMode.Mode.NATIVE)
    @Config(qualifiers = "w700dp-h800dp-port-mdpi")
    fun aFullscreenPagesQuestion_doesNotWaitForWhatWasOpenOverThePanes() {
        val (engine, tab) = showScreen()
        composeRule.mainClock.autoAdvance = false
        // Another permission each time: an answer is remembered
        listOf<Triple<String, SitePermissionKind, () -> Unit>>(
            Triple("the tab switcher", CAMERA) { chrome.showTabSwitcher = true },
            Triple("the rail over the page", MICROPHONE) { chrome.tabRailOverlayOpen = true }
        ).forEach { (what, kind, open) ->
            composeRule.runOnUiThread(open)
            runFrames(500)
            composeRule.runOnUiThread { engine.sessions.getValue(tab).simulateFullScreen(true) }
            runFrames(100)
            val ask = engine.simulatePermissionRequest(tab, "https://meet.example.org", setOf(kind))
            runFrames(1_500)
            composeRule.onNodeWithTag("permission_allow").performClick()
            runFrames(500)
            assertEquals(what, PermissionAnswer.ALLOW, ask.answer)
            composeRule.runOnUiThread { engine.sessions.getValue(tab).simulateFullScreen(false) }
            runFrames(500)
            assertFalse("$what has gone", chrome.isOverPanes)
        }
    }
}
