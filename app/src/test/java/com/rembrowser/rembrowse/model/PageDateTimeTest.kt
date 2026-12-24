package com.rembrowser.rembrowse.model

import java.time.LocalDate
import java.time.LocalTime
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class PageDateTimeTest {

    private fun roundTrip(kind: DateTimeKind, value: String) =
        assertEquals(value, PageDateTime.parse(kind, value).toFieldValue(kind))

    @Test
    fun everyKind_isReadAndWrittenAsHtmlWritesIt() {
        roundTrip(DateTimeKind.DATE, "2026-12-24")
        roundTrip(DateTimeKind.MONTH, "2026-02")
        roundTrip(DateTimeKind.WEEK, "2026-W52")
        roundTrip(DateTimeKind.TIME, "00:00")
        roundTrip(DateTimeKind.TIME, "18:30")
        roundTrip(DateTimeKind.TIME, "18:30:05")
        roundTrip(DateTimeKind.DATE_TIME, "2026-12-24T18:30")
        assertEquals("2026-12-24T18:30", PageDateTime.parse(DateTimeKind.DATE_TIME, "2026-12-24 18:30").toFieldValue(DateTimeKind.DATE_TIME))
    }

    @Test
    fun weeks_followTheIsoYear_atTheTurnOfTheYear() {
        // 2026 has 53 weeks; its last one reaches into January 2027
        assertEquals(LocalDate.of(2026, 12, 28), PageDateTime.parse(DateTimeKind.WEEK, "2026-W53").date)
        assertEquals("2026-W53", PageDateTime(date = LocalDate.of(2027, 1, 2)).toFieldValue(DateTimeKind.WEEK))
        assertEquals(LocalDate.of(2027, 1, 4), PageDateTime.parse(DateTimeKind.WEEK, "2027-W01").date)
        assertEquals("2025-W01", PageDateTime(date = LocalDate.of(2024, 12, 30)).toFieldValue(DateTimeKind.WEEK))
        // 2027 has no week 53
        assertNull(PageDateTime.parse(DateTimeKind.WEEK, "2027-W53").date)
    }

    @Test
    fun whatIsNoDate_isTakenAsAnEmptyField() {
        for (kind in DateTimeKind.entries) {
            for (value in listOf(null, "", " ", "soon", "2026-13-41", "2026-W99", "25:61", "2026-02-30")) {
                assertEquals("$kind $value", PageDateTime(), PageDateTime.parse(kind, value))
            }
        }
        assertNull(PageDateTime(date = LocalDate.of(2026, 12, 24)).toFieldValue(DateTimeKind.DATE_TIME))
        assertNull(PageDateTime(time = LocalTime.NOON).toFieldValue(DateTimeKind.DATE))
    }

    @Test
    fun days_outsideThePagesLimits_cantBeChosen() {
        val stay = DateTimeRequest(DateTimeKind.DATE, min = "2026-12-24", max = "2026-12-31")
        assertFalse(stay.allowsDay(LocalDate.of(2026, 12, 23)))
        assertTrue(stay.allowsDay(LocalDate.of(2026, 12, 24)))
        assertTrue(stay.allowsDay(LocalDate.of(2026, 12, 31)))
        assertFalse(stay.allowsDay(LocalDate.of(2027, 1, 1)))
        assertTrue(DateTimeRequest(DateTimeKind.DATE).allowsDay(LocalDate.of(1900, 1, 1)))
        // A month and a week are allowed to their last day
        assertTrue(DateTimeRequest(DateTimeKind.MONTH, max = "2026-02").allowsDay(LocalDate.of(2026, 2, 28)))
        assertFalse(DateTimeRequest(DateTimeKind.MONTH, max = "2026-02").allowsDay(LocalDate.of(2026, 3, 1)))
        assertTrue(DateTimeRequest(DateTimeKind.WEEK, max = "2026-W52").allowsDay(LocalDate.of(2026, 12, 27)))
        assertFalse(DateTimeRequest(DateTimeKind.WEEK, max = "2026-W52").allowsDay(LocalDate.of(2026, 12, 28)))
    }

    @Test
    fun times_areHeldToThePagesLimits_alsoOverMidnight() {
        fun time(text: String) = PageDateTime.parse(DateTimeKind.TIME, text)
        val office = DateTimeRequest(DateTimeKind.TIME, min = "09:00", max = "17:30")
        assertTrue(office.allows(time("09:00")))
        assertTrue(office.allows(time("17:30")))
        assertFalse(office.allows(time("17:31")))
        val night = DateTimeRequest(DateTimeKind.TIME, min = "22:00", max = "06:00")
        assertTrue(night.allows(time("23:15")))
        assertTrue(night.allows(time("05:59")))
        assertFalse(night.allows(time("12:00")))
        val meeting = DateTimeRequest(DateTimeKind.DATE_TIME, min = "2026-12-24T18:00")
        assertFalse(meeting.allows(PageDateTime.parse(DateTimeKind.DATE_TIME, "2026-12-24T17:59")))
        assertTrue(meeting.allows(PageDateTime.parse(DateTimeKind.DATE_TIME, "2026-12-25T08:00")))
        assertFalse(meeting.allows(PageDateTime(date = LocalDate.of(2026, 12, 25))))
    }

    @Test
    fun seconds_areAskedForOnlyWhenThePageUsesThem() {
        assertFalse(DateTimeRequest(DateTimeKind.TIME, value = "18:30").wantsSeconds)
        assertFalse(DateTimeRequest(DateTimeKind.TIME, value = "18:30", step = "900").wantsSeconds)
        assertTrue(DateTimeRequest(DateTimeKind.TIME, value = "18:30", step = "1").wantsSeconds)
        assertTrue(DateTimeRequest(DateTimeKind.TIME, value = "18:30:05").wantsSeconds)
        assertFalse(DateTimeRequest(DateTimeKind.DATE, step = "1").wantsSeconds)
        assertFalse(DateTimeRequest(DateTimeKind.TIME, step = "any").wantsSeconds)
    }

    @Test
    fun aYearNoCalendarShows_isNoDate() {
        for (year in listOf("+999999999", "-999999999", "0000", "+10000")) {
            assertEquals(year, PageDateTime(), PageDateTime.parse(DateTimeKind.DATE, "$year-01-01"))
            assertEquals(year, PageDateTime(), PageDateTime.parse(DateTimeKind.MONTH, "$year-01"))
            assertEquals(year, PageDateTime(), PageDateTime.parse(DateTimeKind.DATE_TIME, "$year-01-01T10:00"))
        }
        assertEquals(9999, PageDateTime.parse(DateTimeKind.DATE, "9999-12-31").date?.year)
    }
}
