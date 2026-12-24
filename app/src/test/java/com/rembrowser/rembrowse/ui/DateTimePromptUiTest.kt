package com.rembrowser.rembrowse.ui

import android.provider.Settings
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertIsSelected
import androidx.compose.ui.test.hasSetTextAction
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performTextReplacement
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.rembrowser.rembrowse.model.DateTimeKind
import com.rembrowser.rembrowse.model.DateTimeRequest
import com.rembrowser.rembrowse.ui.components.DateTimePromptDialog
import com.rembrowser.rembrowse.ui.theme.RemBrowseTheme
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** A page's date and time fields on a phone-sized window, held upright and sideways. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [34], qualifiers = "w360dp-h720dp-port-xhdpi")
class DateTimePromptUiTest {

    @get:Rule
    val rule = createComposeRule()

    private val answers = mutableListOf<String?>()

    @Before
    fun use24Hours() {
        val context = ApplicationProvider.getApplicationContext<android.content.Context>()
        Settings.System.putString(context.contentResolver, Settings.System.TIME_12_24, "24")
    }

    private fun ask(request: DateTimeRequest) = rule.setContent {
        RemBrowseTheme {
            DateTimePromptDialog(request = request, onChosen = { answers += it }, onDismiss = { answers += null })
        }
    }

    @Test
    fun aDay_isChosenOnTheCalendar() {
        ask(DateTimeRequest(DateTimeKind.DATE, value = "2026-12-24"))
        rule.onNodeWithText("Dec 24, 2026").assertIsDisplayed()
        rule.onNodeWithText("Friday, December 25, 2026").performClick()
        rule.onNodeWithText("Dec 25, 2026").assertIsDisplayed()
        rule.onNodeWithText("OK").performClick()
        assertEquals(listOf<String?>("2026-12-25"), answers)
    }

    @Test
    fun aDay_outsideThePagesLimits_cantBeChosen() {
        ask(DateTimeRequest(DateTimeKind.DATE, value = "2026-12-24", min = "2026-12-20", max = "2026-12-28"))
        rule.onNodeWithText("Tuesday, December 29, 2026").assertIsNotEnabled()
        rule.onNodeWithText("Monday, December 28, 2026").assertIsEnabled()
    }

    @Test
    fun anEmptyField_offersNoClear_andNoAnswerBeforeADayIsChosen() {
        ask(DateTimeRequest(DateTimeKind.DATE, min = "2026-12-20", max = "2026-12-28"))
        rule.onNodeWithText("OK").assertIsNotEnabled()
        rule.onNodeWithText("Clear").assertDoesNotExist()
        rule.onNodeWithText("Cancel").performClick()
        assertEquals(listOf<String?>(null), answers)
    }

    @Test
    fun aFilledField_canBeCleared() {
        ask(DateTimeRequest(DateTimeKind.DATE, value = "2026-12-24"))
        rule.onNodeWithText("Clear").performClick()
        assertEquals(listOf<String?>(""), answers)
    }

    @Test
    fun aWeek_isChosenByAnyOfItsDays() {
        ask(DateTimeRequest(DateTimeKind.WEEK, value = "2026-W52"))
        rule.onNodeWithText("Week 52, 2026").assertIsDisplayed()
        rule.onNodeWithText("Thursday, December 31, 2026").performClick()
        rule.onNodeWithText("Week 53, 2026").assertIsDisplayed()
        rule.onNodeWithText("OK").performClick()
        assertEquals(listOf<String?>("2026-W53"), answers)
    }

    @Test
    fun aMonth_isChosenInOneTap_withinTheLimits() {
        ask(DateTimeRequest(DateTimeKind.MONTH, value = "2026-12", min = "2026-03", max = "2027-02"))
        rule.onNodeWithContentDescription("December 2026").assertIsSelected()
        rule.onNodeWithContentDescription("February 2026").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Year before").assertIsNotEnabled()
        rule.onNodeWithContentDescription("Year after").performClick()
        rule.onNodeWithContentDescription("March 2027").assertIsNotEnabled()
        rule.onNodeWithContentDescription("February 2027").performClick()
        assertEquals(listOf<String?>("2027-02"), answers)
    }

    @Test
    @Config(qualifiers = "w720dp-h360dp-land-xhdpi")
    fun aTime_isTypedOnAPhoneHeldSideways_andHeldToTheLimits() {
        ask(DateTimeRequest(DateTimeKind.TIME, value = "18:30", max = "19:00"))
        rule.onNode(hasSetTextAction() and androidx.compose.ui.test.hasText("18")).performTextReplacement("20")
        rule.onNodeWithText("OK").assertIsNotEnabled()
        assertEquals(1, rule.onAllNodesWithText("This page takes", substring = true).fetchSemanticsNodes().size)
        rule.onNode(hasSetTextAction() and androidx.compose.ui.test.hasText("20")).performTextReplacement("17")
        rule.onNodeWithText("OK").performClick()
        assertEquals(listOf<String?>("17:30"), answers)
    }

    @Test
    fun seconds_areAskedFor_whenThePageCountsThem() {
        ask(DateTimeRequest(DateTimeKind.TIME, value = "18:30:05", step = "1"))
        rule.onNodeWithTag("time_prompt_seconds").performTextReplacement("75")
        rule.onNodeWithText("OK").assertIsNotEnabled()
        rule.onNodeWithTag("time_prompt_seconds").performTextReplacement("40")
        rule.onNodeWithText("OK").performClick()
        assertEquals(listOf<String?>("18:30:40"), answers)
    }

    @Test
    fun aDateWithATime_isAskedForInTwoSteps_andTheDayCanBeChangedAgain() {
        ask(DateTimeRequest(DateTimeKind.DATE_TIME, value = "2026-12-24T18:30"))
        rule.onNodeWithText("Friday, December 25, 2026").performClick()
        rule.onNodeWithText("Next").performClick()
        rule.onNodeWithText("Back").performClick()
        rule.onNodeWithText("Dec 25, 2026").assertIsDisplayed()
        rule.onNodeWithText("Saturday, December 26, 2026").performClick()
        rule.onNodeWithText("Next").performClick()
        rule.onNodeWithText("OK").performClick()
        assertEquals(listOf<String?>("2026-12-26T18:30"), answers)
    }

    @Test
    @Config(qualifiers = "w720dp-h360dp-land-xhdpi")
    fun onAPhoneHeldSideways_theButtonsStayInReach() {
        ask(DateTimeRequest(DateTimeKind.DATE, value = "2026-12-24"))
        rule.onNodeWithText("OK").assertIsDisplayed()
        rule.onNodeWithText("Cancel").assertIsDisplayed()
    }
}
