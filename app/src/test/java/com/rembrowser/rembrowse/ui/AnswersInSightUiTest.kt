package com.rembrowser.rembrowse.ui

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.input.InputModeManager
import androidx.compose.ui.input.key.Key
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.SemanticsProperties
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.ExperimentalTestApi
import androidx.compose.ui.test.SemanticsMatcher
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsFocused
import androidx.compose.ui.test.assertIsNotDisplayed
import androidx.compose.ui.test.getBoundsInRoot
import androidx.compose.ui.test.getUnclippedBoundsInRoot
import androidx.compose.ui.test.hasAnyDescendant
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performKeyInput
import androidx.compose.ui.test.pressKey
import androidx.compose.ui.test.requestFocus
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.height
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.ui.components.AlertDialog
import com.rembrowser.rembrowse.ui.components.AnswersInSight
import com.rembrowser.rembrowse.ui.components.PrimaryDialogButton
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/**
 * A question with more to read than there is room for, with a keyboard: the one attached, which has
 * to reach the rest of it, and the one on the screen, which takes most of the room. What the
 * question looks like in low windows is in LowWindowsUiTest.
 */
@OptIn(ExperimentalTestApi::class)
@RunWith(AndroidJUnit4::class)
// Text measured as on a device
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [34], qualifiers = "w640dp-h360dp-land-mdpi")
class AnswersInSightUiTest {

    @get:Rule
    val composeRule = createComposeRule()

    private val long = List(40) { "Line $it of what the page has to say." }.joinToString("\n")
    private lateinit var inputModes: InputModeManager

    private fun show(content: @Composable () -> Unit) {
        composeRule.setContent { RemBrowseTheme { inputModes = LocalInputModeManager.current; content() } }
        composeRule.runOnUiThread { assertTrue(inputModes.requestInputMode(InputMode.Keyboard)) }
        composeRule.waitForIdle()
    }

    private fun showDialog(title: String = "A question", text: @Composable () -> Unit = { Text(long, Modifier.testTag("text")) }) = show {
        AlertDialog(
            onDismissRequest = {},
            confirmButton = { PrimaryDialogButton("OK", modifier = Modifier.testTag("ok")) {} },
            title = { Text(title, Modifier.testTag("title")) },
            text = {
                // A dialog is a window of its own, with a mode of its own
                inputModes = LocalInputModeManager.current
                text()
            }
        )
    }

    /** How far the scroll area around [tag] is scrolled, and how far it can be. */
    private fun scrolled(tag: String): Pair<Float, Float> {
        val area = SemanticsMatcher.keyIsDefined(SemanticsProperties.VerticalScrollAxisRange) and hasAnyDescendant(hasTestTag(tag))
        val range = composeRule.onNode(area).fetchSemanticsNode().config.getOrNull(SemanticsProperties.VerticalScrollAxisRange)!!
        return range.value() to range.maxValue()
    }

    private fun press(key: Key, on: String) {
        composeRule.onNodeWithTag(on).performKeyInput { pressKey(key) }
        composeRule.waitForIdle()
    }

    @Test
    fun aLongText_scrollsWithTheKeys_fromTheButtonUnderIt() {
        showDialog()
        composeRule.onNodeWithTag("ok").requestFocus()
        val (start, end) = scrolled("text")
        assertEquals(0f, start, 0f)
        press(Key.DirectionDown, on = "ok")
        val line = scrolled("text").first
        assertTrue("$line", line in 40f..80f)
        press(Key.PageDown, on = "ok")
        val page = scrolled("text").first - line
        assertTrue("$page, more than a line and less than there is in sight", page > line && page < composeRule.onNodeWithTag("ok").getBoundsInRoot().top.value)
        press(Key.MoveEnd, on = "ok")
        assertEquals(end, scrolled("text").first, 0.5f)
        press(Key.PageUp, on = "ok")
        assertEquals(end - page, scrolled("text").first, 0.5f)
        press(Key.DirectionUp, on = "ok")
        assertEquals(end - page - line, scrolled("text").first, 0.5f)
        press(Key.MoveHome, on = "ok")
        assertEquals(0f, scrolled("text").first, 0f)
        composeRule.onNodeWithTag("ok").assertIsFocused()
    }

    /** Too low for a text above the buttons: both scroll as one, and the keys have to lead back as well. */
    @Test
    fun aQuestionThatScrollsWithItsAnswers_goesBothWaysWithTheKeys() {
        show { LowQuestion(80.dp, evidence = null) }
        composeRule.onNodeWithTag("ok").requestFocus()
        for (down in listOf(Key.DirectionDown, Key.PageDown, Key.MoveEnd)) {
            press(Key.MoveHome, on = "ok")
            assertEquals(0f, textTop(), 0.5f)
            press(down, on = "ok")
            assertTrue("$down", textTop() < 0f)
        }
        composeRule.onNodeWithTag("ok").assertIsDisplayed()
    }

    /** As a server's key does in a pane that gets wider: it goes from above the answers to beside them. */
    @Test
    fun theKeys_forgetWhatIsNoLongerAboveTheAnswers() {
        var room by mutableStateOf(140.dp)
        var hasKey by mutableStateOf(true)
        show { LowQuestion(room, evidence = if (hasKey) ({ Box(Modifier.size(200.dp, 80.dp).testTag("key")) }) else null) }
        composeRule.onNodeWithTag("ok").requestFocus()
        composeRule.onNodeWithTag("key").assertIsNotDisplayed()
        composeRule.runOnUiThread {
            hasKey = false
            room = 80.dp
        }
        composeRule.waitForIdle()
        press(Key.MoveHome, on = "ok")
        assertEquals(0f, textTop(), 0.5f)
        press(Key.DirectionDown, on = "ok")
        assertTrue(textTop() < 0f)
    }

    private fun textTop() = composeRule.onNodeWithTag("text").getUnclippedBoundsInRoot().top.value

    @Composable
    private fun LowQuestion(room: Dp, evidence: (@Composable () -> Unit)?) = Box(Modifier.height(room)) {
        AnswersInSight(question = { Text(long, Modifier.testTag("text")) }, evidence = evidence) {
            PrimaryDialogButton("OK", modifier = Modifier.testTag("ok")) {}
        }
    }

    @Test
    fun theTitle_staysAboveTheTextThatScrolls() {
        showDialog()
        composeRule.onNodeWithTag("ok").requestFocus()
        press(Key.MoveEnd, on = "ok")
        composeRule.onNodeWithTag("title").assertIsDisplayed()
    }

    @Test
    @Config(fontScale = 2f)
    fun aTitleThatLeavesTheTextNoRoom_scrollsAlongWithIt() {
        showDialog(title = "A question from a site, with a long title that says what it is about")
        composeRule.onNodeWithTag("title").assertIsDisplayed()
        composeRule.onNodeWithTag("ok").requestFocus()
        press(Key.MoveEnd, on = "ok")
        composeRule.onNodeWithTag("title").assertIsNotDisplayed()
        composeRule.onNodeWithTag("ok").assertIsDisplayed()
        press(Key.MoveHome, on = "ok")
        composeRule.onNodeWithTag("title").assertIsDisplayed()
    }

    @Test
    fun theUpArrow_goesToWhatIsToBePressedAboveTheButtons() {
        showDialog {
            Column {
                Text(long, Modifier.testTag("text"))
                TextButton(onClick = {}, modifier = Modifier.testTag("more")) { Text("More about it") }
            }
        }
        composeRule.onNodeWithTag("ok").requestFocus()
        press(Key.DirectionUp, on = "ok")
        composeRule.onNodeWithTag("more").assertIsFocused().assertIsDisplayed()
    }

    @Test
    fun whatTheAnswerHangsOn_staysInSightWithIt_whileThatLeavesSomethingOfTheQuestion() {
        var room by mutableStateOf(200.dp)
        show {
            Box(Modifier.height(room)) {
                AnswersInSight(
                    question = { Text(long, Modifier.testTag("text")) },
                    evidence = { Box(Modifier.size(200.dp, 80.dp).testTag("key")) }
                ) { PrimaryDialogButton("Connect", modifier = Modifier.testTag("connect")) {} }
            }
        }
        composeRule.onNodeWithTag("connect").requestFocus()
        listOf("text", "key", "connect").forEach { composeRule.onNodeWithTag(it).assertIsDisplayed() }
        assertEquals(80f, composeRule.onNodeWithTag("key").getBoundsInRoot().height.value, 0.5f)

        // Not two lines of the question any more: the key goes to its end, and the answer stays
        composeRule.runOnUiThread { room = 140.dp }
        composeRule.waitForIdle()
        composeRule.onNodeWithTag("text").assertIsDisplayed()
        composeRule.onNodeWithTag("key").assertIsNotDisplayed()
        composeRule.onNodeWithTag("connect").assertIsDisplayed()
        press(Key.MoveEnd, on = "connect")
        assertEquals(80f, composeRule.onNodeWithTag("key").getBoundsInRoot().height.value, 0.5f)
        composeRule.onNodeWithTag("connect").assertIsDisplayed()
    }

    @Test
    fun aFieldWithTheFocus_staysInSight_asTheOnScreenKeyboardTakesTheRoom() {
        var room by mutableStateOf(600.dp)
        show {
            Box(Modifier.height(room)) {
                AnswersInSight(question = {
                    Spacer(Modifier.height(200.dp))
                    OutlinedTextField("", {}, label = { Text("Password") }, modifier = Modifier.testTag("field"))
                    Spacer(Modifier.height(100.dp))
                }) { PrimaryDialogButton("Connect", modifier = Modifier.testTag("connect")) {} }
            }
        }
        composeRule.onNodeWithTag("field").requestFocus()
        // Room for the answers as well; then for little but the field
        for (left in listOf(200.dp, 80.dp, 600.dp, 80.dp)) {
            composeRule.runOnUiThread { room = left }
            composeRule.waitForIdle()
            val field = composeRule.onNodeWithTag("field")
            field.assertIsFocused()
            val whole = with(composeRule.density) { field.fetchSemanticsNode().size.height.toDp() }
            assertEquals("$left", whole.value, field.getBoundsInRoot().height.value, 1f)
            if (left > 100.dp) composeRule.onNodeWithTag("connect").assertIsDisplayed()
        }
    }
}
