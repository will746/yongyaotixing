package com.imm.yongyaotixing

import com.imm.yongyaotixing.data.model.ReminderLog
import com.imm.yongyaotixing.data.model.ReminderAction
import com.imm.yongyaotixing.data.model.MedicationHistory
import java.time.LocalDate
import java.time.YearMonth
import org.junit.Assert.*
import org.junit.Test

class MedicationCalendarTest {
    private fun log(iso: String, done: Boolean) = ReminderLog(dateIso = iso, totalCount = 1, dayComplete = done)
    private val today = LocalDate.parse("2026-12-25")
    private val month = YearMonth.from(today)

    @Test fun firstDoseIsDayOneAndTheFaceDependsOnAllSlots() {
        val first = log("2026-12-25", false)
        val partial = MedicationHistory(listOf(first), today).calendar(month)
        assertEquals(1L, partial.passedDays)
        assertEquals(setOf(25), partial.monthLogs.keys)
        assertTrue(partial.completedDays.isEmpty())
        val full = MedicationHistory(List(3) { first.copy(dayComplete = true) }, today).calendar(month)
        assertEquals(setOf(25), full.completedDays)
        assertEquals(1, full.completedCount)
        assertEquals(100, full.completionRate)
    }

    @Test fun missedDaysCountButHaveNoFaceAndPreviousMonthsCarryOver() {
        val logs = listOf(log("2026-12-24", false), log("2026-11-30", true), log("2026-12-25", true))
        val history = MedicationHistory(logs, today)
        val current = history.calendar(month)
        assertEquals(26L, current.passedDays)
        assertEquals(2, current.completedCount)
        assertEquals(setOf(24, 25), current.monthLogs.keys)
        assertEquals(setOf(25), current.completedDays)
        val previous = history.calendar(month.minusMonths(1))
        assertEquals(1L, previous.passedDays)
        assertEquals(1, previous.completedCount)
        assertEquals(0L, history.calendar(month.minusMonths(2)).passedDays)
    }

    @Test fun leapDayAndMonthWithoutDosesStillCountFromTheFirstDose() {
        val history = MedicationHistory(
            listOf(log("2024-02-29", true), log("2024-04-01", false)), LocalDate.parse("2024-04-02")
        )
        val march = history.calendar(YearMonth.of(2024, 3))
        assertEquals(32L, march.passedDays)
        assertEquals(1, march.completedCount)
        assertTrue(march.monthLogs.isEmpty())
        assertTrue(march.completedDays.isEmpty())
        assertEquals(34L, history.calendar(YearMonth.of(2024, 4)).passedDays)
        assertEquals(0L, history.calendar(YearMonth.of(2024, 5)).passedDays)
        assertEquals(setOf(29), history.calendar(YearMonth.of(2024, 2)).completedDays)
    }

    @Test fun skippedEmptyInvalidAndFutureRecordsCannotStartTheCounter() {
        val empty = log("2026-12-01", false)
        val logs = listOf(empty.copy(action = ReminderAction.SKIPPED), empty.copy(totalCount = 0),
            log("2026-11-31", true), log("2026-12-26", true))
        for (records in listOf(logs, emptyList())) {
            val calendar = MedicationHistory(records, today).calendar(month)
            assertEquals(0L, calendar.passedDays)
            assertTrue(calendar.monthLogs.isEmpty())
            assertEquals(0, calendar.completionRate)
        }
    }
}
