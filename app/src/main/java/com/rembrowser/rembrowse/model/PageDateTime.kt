package com.rembrowser.rembrowse.model

import java.time.DateTimeException
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.time.YearMonth
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.time.temporal.IsoFields

/** The kinds of date and time field a page can have: `<input type="date">` and its relatives. */
enum class DateTimeKind {
    DATE,
    MONTH,
    WEEK,
    TIME,
    DATE_TIME;

    val hasDate: Boolean get() = this != TIME
    val hasTime: Boolean get() = this == TIME || this == DATE_TIME
}

/**
 * What a page's date or time field holds, and how the page writes it: HTML has one form for each
 * [DateTimeKind], whatever the language of the page or the device (`2026-12-24`, `2026-12`,
 * `2026-W52`, `18:30`, `2026-12-24T18:30`). A month is kept as its first day and a week as its
 * Monday, so each kind is a date, a time, or both.
 */
data class PageDateTime(val date: LocalDate? = null, val time: LocalTime? = null) {

    /** The text the page's field takes for [kind], or null while a part of it is missing. */
    fun toFieldValue(kind: DateTimeKind): String? {
        if (kind.hasDate && date == null) return null
        if (kind.hasTime && time == null) return null
        return when (kind) {
            DateTimeKind.DATE -> date.toString()
            DateTimeKind.MONTH -> YearMonth.from(date).toString()
            DateTimeKind.WEEK -> "%04d-W%02d".format(
                java.util.Locale.ROOT,
                date!!.get(IsoFields.WEEK_BASED_YEAR),
                date.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)
            )
            DateTimeKind.TIME -> timeText(time!!)
            DateTimeKind.DATE_TIME -> "${date}T${timeText(time!!)}"
        }
    }

    companion object {
        private val MINUTES = DateTimeFormatter.ofPattern("HH:mm")

        /** Seconds only when there are any: a field with whole minutes is written `18:30`. */
        private fun timeText(time: LocalTime): String =
            if (time.second == 0 && time.nano == 0) time.format(MINUTES) else time.truncatedTo(ChronoUnit.MILLIS).toString()

        /** Reads [value] as a field of [kind] writes it. Empty, or null for a part, when it doesn't say. */
        fun parse(kind: DateTimeKind, value: String?): PageDateTime {
            val text = value?.trim().orEmpty()
            if (text.isEmpty()) return PageDateTime()
            val read = try {
                when (kind) {
                    DateTimeKind.DATE -> PageDateTime(date = LocalDate.parse(text))
                    DateTimeKind.MONTH -> PageDateTime(date = YearMonth.parse(text).atDay(1))
                    DateTimeKind.WEEK -> PageDateTime(date = mondayOf(text))
                    DateTimeKind.TIME -> PageDateTime(time = LocalTime.parse(text))
                    DateTimeKind.DATE_TIME -> LocalDateTime.parse(text.replace(' ', 'T')).let { PageDateTime(it.toLocalDate(), it.toLocalTime()) }
                }
            } catch (e: DateTimeParseException) {
                PageDateTime()
            } catch (e: DateTimeException) {
                PageDateTime()
            }
            // The page writes these, and can write a year (+999999999) no calendar can show
            return if (read.date == null || read.date.year in YEARS) read else PageDateTime()
        }

        private val YEARS = 1..9999

        private fun mondayOf(week: String): LocalDate {
            val match = WEEK.matchEntire(week) ?: throw DateTimeException("Not a week: $week")
            val (year, number) = match.destructured
            // The 4th of January is always in the first week
            val inFirstWeek = LocalDate.of(year.toInt(), 1, 4)
            val inWeek = inFirstWeek.with(IsoFields.WEEK_OF_WEEK_BASED_YEAR, number.toLong())
            // Week 53 of a year with 52 is taken for the first of the next one
            if (inWeek.get(IsoFields.WEEK_BASED_YEAR) != year.toInt()) throw DateTimeException("No such week: $week")
            return inWeek.minusDays(inWeek.dayOfWeek.value - 1L)
        }

        private val WEEK = Regex("""(\d{4})-W(\d{2})""")
    }
}

/**
 * A page's question for a date or time: what its field holds, and the limits the page set.
 * [step] is the field's `step` attribute as written: seconds for a time, days for a date.
 */
data class DateTimeRequest(
    val kind: DateTimeKind,
    val value: String? = null,
    val min: String? = null,
    val max: String? = null,
    val step: String? = null
) {
    val initial: PageDateTime get() = PageDateTime.parse(kind, value)
    private val earliest: PageDateTime get() = PageDateTime.parse(kind, min)
    private val latest: PageDateTime get() = PageDateTime.parse(kind, max)

    /** The days that can be chosen at all, for a calendar. Both ends can be open. */
    val firstDay: LocalDate? get() = earliest.date
    val lastDay: LocalDate? get() = latest.date?.let { if (kind == DateTimeKind.MONTH) YearMonth.from(it).atEndOfMonth() else if (kind == DateTimeKind.WEEK) it.plusDays(6) else it }

    fun allowsDay(day: LocalDate): Boolean = (firstDay?.let { day >= it } ?: true) && (lastDay?.let { day <= it } ?: true)

    /** Whether the page wants seconds: its step is not a whole number of minutes, or its value has some. */
    val wantsSeconds: Boolean
        get() {
            if (!kind.hasTime) return false
            val seconds = step?.trim()?.toDoubleOrNull()
            return (seconds != null && seconds > 0 && seconds % 60 != 0.0) || (initial.time?.second ?: 0) != 0
        }

    /**
     * Whether [chosen] is within the page's limits. A time field's limits can lie the other way
     * round (from 22:00 to 06:00), which then reaches over midnight.
     */
    fun allows(chosen: PageDateTime): Boolean = when (kind) {
        DateTimeKind.TIME -> {
            val time = chosen.time
            val from = earliest.time
            val to = latest.time
            when {
                time == null -> false
                from != null && to != null && from > to -> time >= from || time <= to
                else -> (from == null || time >= from) && (to == null || time <= to)
            }
        }
        DateTimeKind.DATE_TIME -> {
            val at = chosen.date?.let { day -> chosen.time?.let { day.atTime(it) } }
            val from = earliest.date?.atTime(earliest.time)
            val to = latest.date?.atTime(latest.time)
            at != null && (from == null || at >= from) && (to == null || at <= to)
        }
        else -> chosen.date?.let(::allowsDay) == true
    }
}
