package com.rembrowser.rembrowse.ui.components

import android.text.format.DateFormat
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.RowScope
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowLeft
import androidx.compose.material.icons.automirrored.outlined.KeyboardArrowRight
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DisplayMode
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TimeInput
import androidx.compose.material3.TimePicker
import androidx.compose.material3.TimePickerDialogDefaults
import androidx.compose.material3.TimePickerDisplayMode
import androidx.compose.material3.Typography
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.material3.rememberTimePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.layout.layout
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.rembrowser.rembrowse.model.DateTimeKind
import com.rembrowser.rembrowse.model.DateTimeRequest
import com.rembrowser.rembrowse.model.PageDateTime
import com.rembrowser.rembrowse.ui.theme.screenSizeDp
import java.time.Instant
import java.time.LocalDate
import java.time.LocalTime
import java.time.Month
import java.time.YearMonth
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle
import java.time.format.TextStyle
import java.time.temporal.IsoFields
import kotlin.math.roundToInt

/** Below this window height the calendar has no room, and a date is typed (a phone held sideways). */
private val CalendarMinHeight: Dp = 560.dp

/**
 * The question behind a page's date and time fields (`<input type="date">`, `month`, `week`,
 * `time`, `datetime-local`). The engine leaves choosing to the browser: without this, such a
 * field could not be filled in at all, as on a flight or hotel search.
 *
 * Material's calendar and clock, held to the page's limits. A date with a time is asked for in
 * two steps. [onChosen] gets the text the field takes, empty to clear it.
 */
@Composable
internal fun DateTimePromptDialog(request: DateTimeRequest, onChosen: (String) -> Unit, onDismiss: () -> Unit) {
    val initial = request.initial
    var day by remember(request) { mutableStateOf(initial.date) }
    var choosingTime by remember(request) { mutableStateOf(!request.kind.hasDate) }
    val clear = if (request.value.isNullOrBlank()) null else ({ onChosen("") })
    fun choose(chosen: PageDateTime) {
        chosen.toFieldValue(request.kind)?.let(onChosen)
    }
    when {
        choosingTime -> TimeStep(
            request = request,
            day = day,
            initial = initial.time,
            onTime = { time -> choose(PageDateTime(day, time)) },
            onBack = if (request.kind.hasDate) ({ choosingTime = false }) else null,
            onClear = clear,
            onDismiss = onDismiss
        )
        request.kind == DateTimeKind.MONTH -> MonthStep(
            request = request,
            initial = day,
            onMonth = { month -> choose(PageDateTime(month.atDay(1))) },
            onClear = clear,
            onDismiss = onDismiss
        )
        else -> DayStep(
            request = request,
            initial = day,
            onDay = { chosen ->
                day = chosen
                if (request.kind.hasTime) choosingTime = true else choose(PageDateTime(chosen))
            },
            onClear = clear,
            onDismiss = onDismiss
        )
    }
}

private fun LocalDate.utcMillis(): Long = atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()

private fun dayOf(utcMillis: Long): LocalDate = Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()

/** The day to open the calendar on when the field is empty: today, or the nearest one allowed. */
private fun DateTimeRequest.dayToStartFrom(today: LocalDate = LocalDate.now()): LocalDate {
    val first = firstDay
    val last = lastDay
    return when {
        first != null && today < first -> first
        last != null && today > last -> last
        else -> today
    }
}

/** The years on offer: Material's own, and those of the page's limits and of what its field holds. */
private fun DateTimeRequest.years(vararg days: LocalDate?): IntRange {
    val named = (days.toList() + firstDay + lastDay).filterNotNull().map { it.year.coerceIn(1, 9999) }
    val usual = DatePickerDefaults.YearRange
    val first = if (firstDay != null) firstDay!!.year.coerceIn(1, 9999) else minOf(usual.first, named.minOrNull() ?: usual.first)
    val last = if (lastDay != null) lastDay!!.year.coerceIn(1, 9999) else maxOf(usual.last, named.maxOrNull() ?: usual.last)
    return minOf(first, named.minOrNull() ?: first)..maxOf(last, named.maxOrNull() ?: last)
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DayStep(
    request: DateTimeRequest,
    initial: LocalDate?,
    onDay: (LocalDate) -> Unit,
    onClear: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val roomForCalendar = screenSizeDp().height >= CalendarMinHeight
    val years = remember(request) { request.years(initial, request.dayToStartFrom()) }
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial?.utcMillis(),
        initialDisplayedMonthMillis = (initial ?: request.dayToStartFrom()).utcMillis(),
        yearRange = years,
        initialDisplayMode = if (roomForCalendar) DisplayMode.Picker else DisplayMode.Input,
        selectableDates = remember(request) {
            object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long): Boolean = request.allowsDay(dayOf(utcTimeMillis))
                override fun isSelectableYear(year: Int): Boolean =
                    (request.firstDay?.let { year >= it.year } ?: true) && (request.lastDay?.let { year <= it.year } ?: true)
            }
        }
    )
    val chosen = state.selectedDateMillis?.let(::dayOf)?.takeIf(request::allowsDay)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        modifier = Modifier.testTag("date_prompt").shrunkToFit(),
        confirmButton = {
            PrimaryDialogButton(if (request.kind.hasTime) "Next" else "OK", enabled = chosen != null) { chosen?.let(onDay) }
        },
        dismissButton = { ClearAndCancel(onClear, onDismiss) }
    ) {
        TouchpadAsMouseInDialog()
        val week = request.kind == DateTimeKind.WEEK
        DatePicker(
            state = state,
            // A six-week month is taller than some windows
            modifier = Modifier.verticalScroll(rememberScrollState()),
            title = {
                Text(
                    text = if (week) "Choose a week" else "Choose a date",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(start = 24.dp, end = 12.dp, top = 16.dp)
                )
            },
            headline = {
                Text(
                    text = when {
                        chosen == null -> if (week) "No week" else "No date"
                        week -> weekName(chosen)
                        else -> chosen.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))
                    },
                    style = MaterialTheme.typography.headlineMedium,
                    modifier = Modifier
                        .padding(start = 24.dp, end = 12.dp, bottom = 12.dp)
                        .semantics { liveRegion = LiveRegionMode.Polite }
                )
            }
        )
    }
}

/**
 * Material's calendar takes its 360dp even in a narrower window, which cuts it off at both sides.
 * There it is drawn as much smaller as it needs to be.
 */
private fun Modifier.shrunkToFit(): Modifier = layout { measurable, constraints ->
    val scale = constraints.maxWidth / 360.dp.toPx()
    if (scale >= 1f) {
        val whole = measurable.measure(constraints)
        layout(whole.width, whole.height) { whole.place(0, 0) }
    } else {
        fun room(most: Int) = if (most == Constraints.Infinity) most else (most / scale).roundToInt()
        val whole = measurable.measure(Constraints(maxWidth = room(constraints.maxWidth), maxHeight = room(constraints.maxHeight)))
        layout((whole.width * scale).roundToInt(), (whole.height * scale).roundToInt()) {
            whole.placeWithLayer(0, 0) {
                scaleX = scale
                scaleY = scale
                transformOrigin = TransformOrigin(0f, 0f)
            }
        }
    }
}

private fun weekName(day: LocalDate): String =
    "Week ${day.get(IsoFields.WEEK_OF_WEEK_BASED_YEAR)}, ${day.get(IsoFields.WEEK_BASED_YEAR)}"

/** The twelve months of a year; choosing one is the answer, as in a page's list of options. */
@Composable
private fun MonthStep(
    request: DateTimeRequest,
    initial: LocalDate?,
    onMonth: (YearMonth) -> Unit,
    onClear: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    var year by remember(request) { mutableIntStateOf((initial ?: request.dayToStartFrom()).year) }
    val current = initial?.let(YearMonth::from)
    val locale = LocalConfiguration.current.locales[0]
    fun allowed(month: YearMonth) = request.allowsDay(month.atDay(1)) || request.allowsDay(month.atEndOfMonth())
    RemDialog(title = "Choose a month", onDismiss = onDismiss, maxWidth = 360.dp, testTag = "month_prompt") {
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            RemIconButton(
                icon = Icons.AutoMirrored.Outlined.KeyboardArrowLeft,
                label = "Year before",
                onClick = { year-- },
                enabled = request.firstDay?.let { year > it.year } ?: (year > 1)
            )
            Text(
                text = year.toString(),
                style = MaterialTheme.typography.titleMedium,
                textAlign = TextAlign.Center,
                modifier = Modifier.weight(1f).semantics { liveRegion = LiveRegionMode.Polite }
            )
            RemIconButton(
                icon = Icons.AutoMirrored.Outlined.KeyboardArrowRight,
                label = "Year after",
                onClick = { year++ },
                enabled = request.lastDay?.let { year < it.year } ?: (year < 9999)
            )
        }
        Column(
            modifier = Modifier
                .weight(1f, fill = false)
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 4.dp)
        ) {
            Month.entries.chunked(3).forEach { quarter ->
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    quarter.forEach { month ->
                        val yearMonth = YearMonth.of(year, month)
                        FilterChip(
                            selected = yearMonth == current,
                            onClick = { onMonth(yearMonth) },
                            enabled = allowed(yearMonth),
                            label = {
                                Text(
                                    text = month.getDisplayName(TextStyle.SHORT_STANDALONE, locale),
                                    textAlign = TextAlign.Center,
                                    maxLines = 1,
                                    modifier = Modifier.fillMaxWidth()
                                )
                            },
                            modifier = Modifier
                                .weight(1f)
                                .heightIn(min = 48.dp)
                                .semantics { contentDescription = "${month.getDisplayName(TextStyle.FULL_STANDALONE, locale)} $year" }
                        )
                    }
                }
            }
        }
        Row(
            modifier = Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 8.dp),
            horizontalArrangement = Arrangement.End
        ) { ClearAndCancel(onClear, onDismiss) }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeStep(
    request: DateTimeRequest,
    /** The day chosen before, for a date with a time: the limits can hold for that day only. */
    day: LocalDate?,
    initial: LocalTime?,
    onTime: (LocalTime) -> Unit,
    onBack: (() -> Unit)?,
    onClear: (() -> Unit)?,
    onDismiss: () -> Unit
) {
    val context = LocalContext.current
    val start = remember(request) { initial ?: request.timeToStartFrom(day) }
    val state = rememberTimePickerState(
        initialHour = start.hour,
        initialMinute = start.minute,
        is24Hour = remember(context) { DateFormat.is24HourFormat(context) }
    )
    var seconds by remember(request) { mutableStateOf(start.second.toString().padStart(2, '0')) }
    val second = if (request.wantsSeconds) seconds.toIntOrNull()?.takeIf { it in 0..59 } else 0
    val time = second?.let { LocalTime.of(state.hour, state.minute, it) }
    val allowed = time != null && request.allows(PageDateTime(day, time))

    val roomForClock = screenSizeDp().height >= CalendarMinHeight
    var clock by remember(request) { mutableStateOf(roomForClock) }
    TimeDialog(
        onDismiss = onDismiss,
        buttons = {
            if (roomForClock) {
                TimePickerDialogDefaults.DisplayModeToggle(
                    onDisplayModeChange = { clock = !clock },
                    displayMode = if (clock) TimePickerDisplayMode.Picker else TimePickerDisplayMode.Input
                )
            }
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.End), modifier = Modifier.weight(1f)) {
                if (onBack != null) TextButton(onClick = onBack) { Text("Back") }
                if (onClear != null) TextButton(onClick = onClear) { Text("Clear") }
                TextButton(onClick = onDismiss) { Text("Cancel") }
                PrimaryDialogButton("OK", enabled = allowed) { if (time != null) onTime(time) }
            }
        }
    ) {
        TouchpadAsMouseInDialog()
        Text(
            text = "Choose a time",
            style = MaterialTheme.typography.labelLarge,
            modifier = Modifier.padding(bottom = 20.dp)
        )
        // Material's clock is laid out for its own large text styles; RemBrowse's are the start
        // page's, whose digits it would cut off
        val digits = remember { Typography() }
        MaterialTheme(
            typography = MaterialTheme.typography.copy(displayLarge = digits.displayLarge, displayMedium = digits.displayMedium)
        ) {
            if (clock && roomForClock) TimePicker(state = state) else TimeInput(state = state)
        }
        if (request.wantsSeconds) {
            OutlinedTextField(
                value = seconds,
                onValueChange = { typed -> if (typed.length <= 2 && typed.all(Char::isDigit)) seconds = typed },
                label = { Text("Seconds") },
                singleLine = true,
                isError = second == null,
                keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number),
                modifier = Modifier
                    .width(120.dp * LocalDensity.current.fontScale)
                    .padding(bottom = 8.dp)
                    .testTag("time_prompt_seconds")
            )
        }
        if (time != null && !allowed) {
            Text(
                text = request.timeLimits(),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(bottom = 8.dp).semantics { liveRegion = LiveRegionMode.Polite }
            )
        }
    }
}

/**
 * Material's dialog for a clock, but one that scrolls in a low window, with its [buttons] in sight.
 * Material's own pushes them out of it, and gives them no more width than the clock's, which with
 * large text, or with "Back" among them, leaves none for "OK".
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TimeDialog(
    onDismiss: () -> Unit,
    buttons: @Composable RowScope.() -> Unit,
    content: @Composable ColumnScope.() -> Unit
) {
    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(
            shape = TimePickerDialogDefaults.shape,
            color = TimePickerDialogDefaults.containerColor,
            modifier = Modifier.testTag("time_prompt")
        ) {
            val scroll = rememberScrollState()
            // As wide as the clock, or as the buttons beside each other
            Column(modifier = Modifier.width(IntrinsicSize.Max)) {
                Column(
                    modifier = Modifier
                        .weight(1f, fill = false)
                        .linesWhereCut(scroll)
                        .verticalScroll(scroll)
                        .padding(start = 24.dp, top = 24.dp, end = 24.dp),
                    content = content
                )
                Row(modifier = Modifier.padding(start = 24.dp, end = 24.dp, bottom = 24.dp), content = buttons)
            }
        }
    }
}

/** What to show when the field is empty: the hour now, or the first time the page allows. */
private fun DateTimeRequest.timeToStartFrom(day: LocalDate?, now: LocalTime = LocalTime.now()): LocalTime {
    val thisHour = LocalTime.of(now.hour, 0)
    if (allows(PageDateTime(day, thisHour))) return thisHour
    return PageDateTime.parse(kind, min).time ?: thisHour
}

private fun DateTimeRequest.timeLimits(): String {
    val style = if (kind == DateTimeKind.TIME) DateTimeFormatter.ofLocalizedTime(FormatStyle.SHORT) else DateTimeFormatter.ofLocalizedDateTime(FormatStyle.MEDIUM, FormatStyle.SHORT)
    fun text(limit: String?): String? {
        val value = PageDateTime.parse(kind, limit)
        val time = value.time ?: return null
        return if (kind == DateTimeKind.TIME) time.format(style) else value.date?.atTime(time)?.format(style)
    }
    val from = text(min)
    val to = text(max)
    return when {
        from != null && to != null -> "This page takes $from to $to."
        from != null -> "This page takes $from or later."
        else -> "This page takes $to or earlier."
    }
}

@Composable
private fun ClearAndCancel(onClear: (() -> Unit)?, onDismiss: () -> Unit) {
    Row {
        if (onClear != null) {
            TextButton(onClick = onClear) { Text("Clear") }
            Spacer(modifier = Modifier.width(4.dp))
        }
        TextButton(onClick = onDismiss) { Text("Cancel") }
    }
}
