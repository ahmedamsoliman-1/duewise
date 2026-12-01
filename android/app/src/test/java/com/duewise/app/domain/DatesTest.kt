package com.duewise.app.domain

import com.google.common.truth.Truth.assertThat
import org.junit.Test
import java.time.LocalDate

class DatesTest {
    private val today = LocalDate.of(2026, 11, 30)

    @Test
    fun taskStatusMatchesCalendarDayBoundaries() {
        assertThat(calculateTaskStatus("2026-11-29", today = today)).isEqualTo("overdue")
        assertThat(calculateTaskStatus("2026-11-30", today = today)).isEqualTo("due soon")
        assertThat(calculateTaskStatus("2026-12-07", today = today)).isEqualTo("due soon")
        assertThat(calculateTaskStatus("2026-12-08", today = today)).isEqualTo("upcoming")
        assertThat(calculateTaskStatus("2026-11-01", completed = true, today = today)).isEqualTo("completed")
    }

    @Test
    fun taskStatusDoesNotTrustMalformedDates() {
        assertThat(calculateTaskStatus("not-a-date", today = today)).isEqualTo("upcoming")
        assertThat(isIsoDate("2026-02-30")).isFalse()
        assertThat(isIsoDate("2026-02-28")).isTrue()
    }

    @Test
    fun recurrenceUsesJavaTimeClamping() {
        assertThat(nextOccurrenceDate("2026-01-31", "monthly")).isEqualTo("2026-02-28")
        assertThat(nextOccurrenceDate("2024-02-29", "yearly")).isEqualTo("2025-02-28")
        assertThat(nextOccurrenceDate("2026-11-30", "weekly")).isEqualTo("2026-12-07")
        assertThat(nextOccurrenceDate("2026-11-30", "none")).isEqualTo("2026-11-30")
    }

    @Test
    fun recurrenceEndMatchesWebBoundary() {
        assertThat(shouldCreateNextOccurrence("2026-11-30", "monthly", "2026-11-30")).isTrue()
        assertThat(shouldCreateNextOccurrence("2026-11-30", "monthly", "2026-11-29")).isFalse()
        assertThat(shouldCreateNextOccurrence("2026-11-30", "none", null)).isFalse()
    }

    @Test
    fun datePickerAndReminderOffsetsStayCalendarOnly() {
        assertThat(pickerMillisToIso(localDateToPickerMillis(today))).isEqualTo("2026-11-30")
        assertThat(shiftIsoDate("2026-11-30", -7)).isEqualTo("2026-11-23")
        assertThat(shiftIsoDate("2026-12-01", -1)).isEqualTo("2026-11-30")
    }
}
