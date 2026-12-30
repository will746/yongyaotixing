package com.imm.yongyaotixing

import com.imm.yongyaotixing.data.model.DailyChecklist
import com.imm.yongyaotixing.data.model.DoseAnswer
import com.imm.yongyaotixing.data.model.DoseKey
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.data.model.TakingProgress
import com.imm.yongyaotixing.widget.WidgetSchedule
import com.imm.yongyaotixing.widget.WidgetSlot
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class WidgetScheduleTest {
    private val date = "2026-12-15"
    private val morning = SlotConfig("breakfast", 7, 5)
    private val noon = SlotConfig("lunch", 12, 45, reminderEnabled = false)
    private val evening = SlotConfig("dinner", 19, 20)
    private val slots = listOf(evening, morning, noon)
    private val daily = Medication(id = "daily", slots = slots.map { it.code })
    private val extra = Medication(id = "extra", slots = listOf(noon.code))
    private val optional = extra.copy(id = "optional", isConditional = true)
    private val taken = TakingProgress(taken = setOf(daily.id))

    private fun schedule(
        meds: List<Medication>,
        records: Map<DoseKey, TakingProgress> = emptyMap(),
        configs: List<SlotConfig> = slots
    ) = WidgetSchedule.from(DailyChecklist(date, configs, meds, records))

    @Test fun realTimesAreSortedAndPartialDosesStayPending() {
        val records = slots.associate { DoseKey(date, it.code) to taken }
        assertEquals(
            listOf(WidgetSlot("07:05", true), WidgetSlot("12:45", false, partial = true), WidgetSlot("19:20", true)),
            schedule(listOf(daily, extra), records).slots
        )
    }

    @Test fun optionalReviewAndUndoUseHomeCompletionRules() {
        val queue = listOf(extra, optional)
        val key = DoseKey(date, noon.code)
        fun state(progress: TakingProgress) = schedule(queue, mapOf(key to progress)).slots.single().done
        val partial = TakingProgress(taken = setOf(extra.id))
        val reviewed = partial.confirmNotNeeded(queue, setOf(optional.id))
        assertEquals(false, state(partial))
        assertEquals(true, state(reviewed))
        assertEquals(false, state(reviewed.answer(extra, DoseAnswer.PENDING)))
        assertEquals(true, state(partial.answer(optional, DoseAnswer.TAKEN)))
    }

    @Test fun noFalseDoseForSkippedOnlyOrPausedMedicine() {
        val key = DoseKey(date, noon.code)
        val skipped = TakingProgress(skipped = setOf(optional.id))
        assertTrue(schedule(listOf(optional, daily.pauseForDay(date)), mapOf(key to skipped)).slots.isEmpty())
        val regularSkipped = TakingProgress(skipped = setOf(extra.id))
        assertTrue(schedule(listOf(extra), mapOf(key to regularSkipped)).slots.isEmpty())
        assertTrue(schedule(emptyList()).slots.isEmpty())
        assertTrue(schedule(listOf(daily.copy(enabled = false))).slots.isEmpty())
        assertEquals(WidgetSlot("12:45", false), schedule(listOf(extra)).slots.single())
        assertTrue(schedule(listOf(extra.copy(weekdays = listOf(1)))).slots.isEmpty())
    }

    @Test fun earlyRecordForTomorrowDoesNotChangeToday() {
        val progress = mapOf(DoseKey("2026-12-16", morning.code) to taken)
        val meds = listOf(daily.copy(slots = emptyList()))
        assertEquals(WidgetSlot("07:05", false), schedule(meds, progress).slots.single())
        val next = WidgetSchedule.from(DailyChecklist("2026-12-16", slots, meds, progress))
        assertEquals(WidgetSlot("07:05", true), next.slots.single())
    }

    @Test fun fourSlotsFitAndOverflowKeepsPendingTimesVisible() {
        val four = slots + SlotConfig("bed", 22, 0)
        val five = four + SlotConfig("other", 14, 15)
        val meds = listOf(daily.copy(slots = five.map { it.code }))
        val records = slots.associate { DoseKey(date, it.code) to taken }
        val strip = schedule(meds, records, four)
        assertEquals(4, strip.slots.size)
        assertEquals(0, strip.extraCount)
        val overflow = schedule(meds, records, five)
        assertEquals(listOf("07:05", "14:15", "22:00"), overflow.slots.map { it.time })
        assertEquals(2, overflow.extraCount)
    }
}
