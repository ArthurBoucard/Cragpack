package app.cragpack.domain.format

import kotlinx.datetime.LocalDate
import kotlinx.datetime.TimeZone
import kotlinx.datetime.toLocalDateTime
import kotlin.time.Instant

/**
 * Words and marks numbers and dates are written with in the app's language: short month and weekday names ("Apr",
 * "Sat" / "avr.", "sam."; weekdays Monday first), byte units ("KB" / "Ko") and the decimal mark.
 */
class FormatNames(val months: List<String>, val weekdays: List<String>, val bytes: List<String>, val decimal: String) {
    companion object {
        // ponytail: one global, set by App() from the string resources before any screen composes (the language is
        // global too). Pass names explicitly if two languages are ever on screen at once.
        var current = FormatNames(
            listOf("Jan", "Feb", "Mar", "Apr", "May", "Jun", "Jul", "Aug", "Sep", "Oct", "Nov", "Dec"),
            listOf("Mon", "Tue", "Wed", "Thu", "Fri", "Sat", "Sun"),
            listOf("KB", "MB", "GB"),
            ".",
        )
    }
}

private fun LocalDate.mon() = FormatNames.current.months[month.ordinal]

/** "17–21 Apr", "28 Apr – 3 May", "30 Dec 2026 – 2 Jan 2027". */
fun formatDateRange(start: LocalDate, end: LocalDate): String = when {
    start.year != end.year -> "${start.day} ${start.mon()} ${start.year} – ${end.day} ${end.mon()} ${end.year}"
    start.month != end.month -> "${start.day} ${start.mon()} – ${end.day} ${end.mon()}"
    start == end -> "${start.day} ${start.mon()}"
    else -> "${start.day}–${end.day} ${end.mon()}"
}

/** "Sat 17 Apr" for date fields. */
fun formatDayShort(date: LocalDate): String =
    "${weekdayName(date)} ${date.day} ${date.mon()}"

/** "Oct", or "Oct 2025" when not this year. */
fun formatMonth(date: LocalDate, today: LocalDate): String =
    if (date.year == today.year) date.mon() else "${date.mon()} ${date.year}"

/** "Oct 2026": the share card, which outlives the year. */
fun formatMonthYear(date: LocalDate): String = "${date.mon()} ${date.year}"

/** "Sun". */
fun weekdayName(date: LocalDate): String = FormatNames.current.weekdays[date.dayOfWeek.ordinal]

/** "Sun 18" for trip log headers: the trip's dates are already on screen. */
fun formatWeekday(date: LocalDate): String = "${weekdayName(date)} ${date.day}"

/** "2 Apr", or "2 Apr 2025" when not this year: logbook entries. */
fun formatDay(date: LocalDate, today: LocalDate): String =
    if (date.year == today.year) "${date.day} ${date.mon()}" else "${date.day} ${date.mon()} ${date.year}"

/** "10:42", on this phone's clock. */
fun formatTime(epochMillis: Long): String =
    Instant.fromEpochMilliseconds(epochMillis).toLocalDateTime(TimeZone.currentSystemDefault())
        .let { "${it.hour.toString().padStart(2, '0')}:${it.minute.toString().padStart(2, '0')}" }
