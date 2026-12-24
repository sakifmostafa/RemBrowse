package com.rembrowser.rembrowse.ui

import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performImeAction
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTextReplacement
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.ui.components.ColorPromptDialog
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import org.junit.Assert.assertEquals
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** A page's colour field on a phone-sized window, held upright and sideways. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h720dp-port-xhdpi")
class ColorPromptUiTest {

    @get:Rule
    val rule = createComposeRule()

    private val answers = mutableListOf<String?>()

    private fun ask(value: String?, suggestions: List<String> = emptyList()) = rule.setContent {
        RemBrowseTheme {
            ColorPromptDialog(value, suggestions, onChosen = { answers += it }, onDismiss = { answers += null })
        }
    }

    @Test
    fun aColour_isChosenFromTheUsualOnes() {
        ask("#000000")
        rule.onNodeWithContentDescription("Black").assertIsSelected()
        rule.onNodeWithContentDescription("Blue").performClick()
        rule.onNodeWithTag("color_prompt_hex").assertTextContains("#1e88e5")
        rule.onNodeWithText("OK").performClick()
        assertEquals(listOf<String?>("#1e88e5"), answers)
    }

    @Test
    fun thePagesOwnColours_areOfferedInTheirPlace() {
        ask("#123456", listOf("#ABCDEF", "#123456", "nonsense", "#abcdef"))
        rule.onNodeWithContentDescription("Black").assertDoesNotExist()
        rule.onNodeWithContentDescription("#123456").assertIsSelected()
        rule.onNodeWithContentDescription("#abcdef").performClick()
        rule.onNodeWithText("OK").performClick()
        assertEquals(listOf<String?>("#abcdef"), answers)
    }

    @Test
    fun aValue_canBeTyped_andOneHalfTypedIsNoAnswer() {
        ask("#000000")
        val hex = rule.onNodeWithTag("color_prompt_hex")
        hex.performTextReplacement("ff80")
        rule.onNodeWithText("OK").assertIsNotEnabled()
        hex.performImeAction()
        assertEquals(emptyList<String?>(), answers)
        hex.performTextReplacement("ff8000")
        rule.onNodeWithText("OK").assertIsEnabled()
        hex.performImeAction()
        assertEquals(listOf<String?>("#ff8000"), answers)
    }

    @Test
    fun theSliders_moveOneThingAtATime_andKeepTheHueThroughBlack() {
        ask("#ff8000")
        val brightness = rule.onNodeWithTag("color_prompt_brightness").performScrollTo()
        brightness.performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        rule.onNodeWithTag("color_prompt_hex").assertTextContains("#000000")
        brightness.performSemanticsAction(SemanticsActions.SetProgress) { it(1f) }
        rule.onNodeWithTag("color_prompt_hex").assertTextContains("#ff8000")
        rule.onNodeWithTag("color_prompt_saturation").performSemanticsAction(SemanticsActions.SetProgress) { it(0f) }
        rule.onNodeWithTag("color_prompt_hex").assertTextContains("#ffffff")
    }

    @Test
    @Config(qualifiers = "w720dp-h360dp-land-xhdpi")
    fun onAPhoneHeldSideways_theButtonsStayInReach_andTheRestScrolls() {
        ask("#ff8000")
        rule.onNodeWithText("OK").assertIsDisplayed()
        rule.onNodeWithTag("color_prompt_brightness").performScrollTo().assertIsDisplayed()
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(listOf<String?>(null), answers)
    }
}
