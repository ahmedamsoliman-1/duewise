package com.duewise.app.domain

import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.format.DateTimeParseException
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Calendar-only date behavior shared by forms and task cards. */
val ISO_DATE: DateTimeFormatter = DateTimeFormatter.ISO_LOCAL_DATE

fun isoDateOrNull(value: String?): LocalDate? = try {
    value?.trim()?.takeUnless { it.isEmpty() }?.let(LocalDate::parse)
} catch (_: DateTimeParseException) {
    null
}

fun isIsoDate(value: String): Boolean = isoDateOrNull(value) != null && ISO_DATE.format(isoDateOrNull(value)) == value.trim()

fun calculateTaskStatus(dueDate: String, completed: Boolean = false, today: LocalDate = LocalDate.now()): String {
    if (completed) return "completed"
    val due = isoDateOrNull(dueDate) ?: return "upcoming"
    val days = ChronoUnit.DAYS.between(today, due)
    return when {
        days < 0 -> "overdue"
        days <= 7 -> "due soon"
        else -> "upcoming"
    }
}

fun daysUntil(date: String, today: LocalDate = LocalDate.now()): Long? =
    isoDateOrNull(date)?.let { ChronoUnit.DAYS.between(today, it) }

fun dueLabel(date: String, today: LocalDate = LocalDate.now()): String = when (val days = daysUntil(date, today)) {
    null -> date
    0L -> "Due today"
    1L -> "Due tomorrow"
    in Long.MIN_VALUE..-1L -> "${-days}d overdue"
    else -> "Due in ${days}d"
}

fun shiftIsoDate(date: String, days: Long): String? =
    isoDateOrNull(date)?.plusDays(days)?.format(ISO_DATE)

fun nextOccurrenceDate(currentDate: String, interval: String): String {
    val current = isoDateOrNull(currentDate) ?: return currentDate
    return when (interval) {
        "weekly" -> current.plusWeeks(1)
        "monthly" -> current.plusMonths(1)
        "yearly" -> current.plusYears(1)
        else -> current
    }.format(ISO_DATE)
}

fun shouldCreateNextOccurrence(currentDate: String, interval: String, recurrenceEndDate: String? = null): Boolean {
    if (interval == "none") return false
    val current = isoDateOrNull(currentDate) ?: return false
    val end = recurrenceEndDate?.let(::isoDateOrNull)
    return end == null || !end.isBefore(current)
}

fun friendlyDate(value: String?): String {
    val date = isoDateOrNull(value) ?: return value?.takeIf { it.isNotBlank() } ?: "Not set"
    return date.format(DateTimeFormatter.ofPattern("d MMM yyyy", Locale.getDefault()))
}

fun monthLabel(value: String): String = isoDateOrNull(value)
    ?.format(DateTimeFormatter.ofPattern("MMMM yyyy", Locale.getDefault()))
    ?: "Undated"

fun relativeTime(value: String?, now: Instant = Instant.now(), zone: ZoneId = ZoneId.systemDefault()): String {
    val instant = runCatching { Instant.parse(value) }.getOrNull() ?: return "Just now"
    val seconds = ChronoUnit.SECONDS.between(instant, now)
    if (seconds < 60) return "Just now"
    val minutes = seconds / 60
    if (minutes < 60) return "${minutes}m ago"
    val hours = minutes / 60
    if (hours < 24 && instant.atZone(zone).toLocalDate() == now.atZone(zone).toLocalDate()) return "${hours}h ago"
    val date = instant.atZone(zone).toLocalDate()
    val days = ChronoUnit.DAYS.between(date, now.atZone(zone).toLocalDate())
    if (days == 1L) return "Yesterday"
    if (days in 2..6) return "${days}d ago"
    val sameYear = date.year == now.atZone(zone).year
    val pattern = if (sameYear) "d MMM, HH:mm" else "d MMM yyyy, HH:mm"
    return instant.atZone(zone).format(DateTimeFormatter.ofPattern(pattern, Locale.getDefault()))
}

fun localDateToPickerMillis(date: LocalDate): Long =
    date.atStartOfDay(ZoneId.of("UTC")).toInstant().toEpochMilli()

fun pickerMillisToIso(milliseconds: Long): String =
    Instant.ofEpochMilli(milliseconds).atZone(ZoneId.of("UTC")).toLocalDate().format(ISO_DATE)
