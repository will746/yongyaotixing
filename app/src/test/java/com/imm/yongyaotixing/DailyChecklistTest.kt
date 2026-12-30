package com.imm.yongyaotixing

import com.imm.yongyaotixing.data.model.DailyChecklist
import com.imm.yongyaotixing.data.model.DoseKey
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.ReminderLog
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.data.model.TakingProgress
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class DailyChecklistTest {
    private val day = "2026-12-15"
    private val morning = SlotConfig("morning", 8, 30)
    private val noon = SlotConfig("lunch", 13, 0)
    private val evening = SlotConfig("custom", 20, 30)
    private val slots = listOf(evening, morning, noon)
    private val repeated = Medication(id = "a", slots = slots.map { it.code })
    private val optional = Medication(id = "b", slots = listOf(noon.code), isConditional = true)

    @Test fun repeatedMedicineHasIndependentRowsButCountsOnceAcrossTheDay() {
        val progress = mapOf(
            DoseKey(day, morning.code) to TakingProgress(taken = setOf("a")),
            DoseKey(day, noon.code) to TakingProgress(taken = setOf("a"), skipped = setOf("b")),
            DoseKey("2026-12-16", evening.code) to TakingProgress(taken = setOf("a"))
        )
        val list = DailyChecklist(day, slots, listOf(optional, repeated), progress)
        assertEquals(listOf(morning, noon, evening), list.sections.map { it.slot })
        assertEquals(listOf(repeated, optional), list.sections[1].queue)
        assertEquals(listOf(1, 1, 0), list.sections.map { it.takenCount })
        assertEquals(listOf(repeated), list.sections[1].regular)
        assertEquals(listOf(optional), list.sections[1].optional)
        assertTrue(list.sections[0].optional.isEmpty())
        assertEquals(listOf(true, true, false), list.sections.map { it.progress.isComplete(it.queue) })
        assertEquals(1, list.takenCount)
    }

    @Test fun onlyCountsTakenMedicinesInTheirOwnSlotAndDate() {
        val records = mapOf(
            DoseKey(day, morning.code) to TakingProgress(taken = setOf("b", "removed")),
            DoseKey(day, noon.code) to TakingProgress(taken = setOf("a", "b"))
        )
        val meds = listOf(repeated, optional)
        val checklist = DailyChecklist(day, slots, meds, records)
        assertEquals(2, checklist.takenCount)
        assertEquals(listOf(0, 2, 0), checklist.sections.map { it.takenCount })
        assertEquals(0, DailyChecklist("2026-12-16", slots, meds, records).takenCount)
        assertEquals(0, DailyChecklist(day, slots, meds, records.minus(DoseKey(day, noon.code))).takenCount)
    }

    @Test fun optionalOnlySlotOmitsRegularRowsAndCountsOnlyConfirmedDoses() {
        val taken = optional.copy(id = "taken", sortOrder = 1)
        val pending = optional.copy(id = "pending", sortOrder = 2)
        val skipped = optional.copy(id = "skipped", sortOrder = 3)
        val records = mapOf(DoseKey(day, noon.code) to TakingProgress(
            taken = setOf(taken.id), skipped = setOf(skipped.id)
        ))
        val section = DailyChecklist(day, slots, listOf(skipped, taken, pending), records).sections.single()
        assertTrue(section.regular.isEmpty())
        assertEquals(listOf(taken, pending, skipped), section.optional)
        assertEquals(1, section.takenCount)
    }

    @Test fun followsTheHomeScheduleIncludingTheFallbackForUnassignedMedicines() {
        val unassigned = repeated.copy(slots = emptyList())
        val meds = listOf(unassigned, optional.pauseForDay(day), repeated.copy(id = "c", weekdays = listOf(1)))
        val list = DailyChecklist(day, slots, meds, emptyMap())
        assertEquals(listOf(morning, noon), list.sections.map { it.slot })
        assertEquals(listOf(unassigned), list.sections.first().queue)
        assertEquals(listOf(optional.pauseForDay(day)), list.sections.last().stopped)
        assertTrue(list.sections.last().queue.isEmpty())
        assertTrue(DailyChecklist(day, emptyList(), meds, emptyMap()).sections.isEmpty())
    }

    @Test fun onlyFinishedMealsCountForTheDayAndUndoReopensIt() {
        val all = slots.associate { DoseKey(day, it.code) to TakingProgress(taken = setOf("a")) }
        val key = DoseKey(day, noon.code)
        val meds = listOf(repeated, optional)
        assertEquals(false, DailyChecklist(day, slots, meds, emptyMap()).dayComplete)
        assertEquals(false, DailyChecklist(day, slots, meds, all).dayComplete)
        val finished = all + (key to TakingProgress(taken = setOf("a"), skipped = setOf("b")))
        assertTrue(DailyChecklist(day, slots, meds, finished).dayComplete)
        assertEquals(false, DailyChecklist(day, slots, meds, finished - key).dayComplete)
    }

    @Test fun stoppedOnlySlotHasNoPendingDoseAndKeepsEarlierIntake() {
        val stopped = repeated.copy(enabled = false)
        val progress = mapOf(DoseKey(day, morning.code) to TakingProgress(taken = setOf("a")))
        val list = DailyChecklist(day, slots, listOf(stopped), progress)
        assertTrue(list.sections.all { it.stopped == listOf(stopped) && it.queue.isEmpty() })
        assertEquals(listOf(1, 0, 0), list.sections.map { it.takenCount })
        assertEquals(1, list.takenCount)
        assertEquals(false, DailyChecklist(day, slots, listOf(stopped), emptyMap()).dayComplete)
        assertEquals(false, DailyChecklist(day, slots, listOf(repeated), progress).dayComplete)
    }

    @Test fun morningStaysBrightWhenOtherMealsAreNotFinished() {
        val morningLog = ReminderLog(dateIso = day, slotCode = morning.code, totalCount = 1)
        val morningOnly = mapOf(DoseKey(day, morning.code) to TakingProgress(taken = setOf("a")))
        val partial = DailyChecklist(day, slots, listOf(repeated), morningOnly)
        val updated = partial.withCompletion(morningLog)
        assertTrue(updated.showCompletedSlot)
        assertEquals(false, updated.dayComplete)
        val full = DailyChecklist(day, slots, listOf(repeated),
            slots.associate { DoseKey(day, it.code) to TakingProgress(taken = setOf("a")) })
        val finished = full.withCompletion(updated)
        assertEquals(true, finished.dayComplete)
        assertEquals(updated, partial.withCompletion(finished))
        val otherDate = finished.copy(dateIso = "2026-12-14")
        assertEquals(otherDate, partial.withCompletion(otherDate))
        assertTrue(morningLog.copy(dayComplete = true).showCompletedSlot)
        assertEquals(false, morningLog.showCompletedSlot)
    }

    @Test fun regularMedicationSkippedCountsAsDoneWhenSiblingTaken() {
        val otherRegular = repeated.copy(id = "r2")
        val slot = listOf(morning)
        val mixed = mapOf(DoseKey(day, morning.code) to TakingProgress(taken = setOf("a"), skipped = setOf("r2")))
        val checklist = DailyChecklist(day, slot, listOf(repeated, otherRegular), mixed)
        assertTrue(checklist.sections.single().allTaken)
        assertTrue(checklist.dayComplete)

        val allSkipped = mapOf(DoseKey(day, morning.code) to TakingProgress(skipped = setOf("a", "r2")))
        val skippedOnlyChecklist = DailyChecklist(day, slot, listOf(repeated, otherRegular), allSkipped)
        assertEquals(false, skippedOnlyChecklist.sections.single().allTaken)
        assertEquals(false, skippedOnlyChecklist.dayComplete)
    }
}
