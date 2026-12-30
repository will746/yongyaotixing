package com.imm.yongyaotixing

import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.data.model.SlotReminderType
import com.imm.yongyaotixing.ui.medication.SlotSelectionPolicy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.LocalDateTime

class SlotTimingTest {
    private val morning = SlotConfig("morning", 8, 0)
    private val noon = SlotConfig("noon", 13, 0)
    private val evening = SlotConfig("evening", 20, 0)
    private val slots = listOf(evening, morning, noon)

    @Test
    fun pendingSlotStaysUntilTheNextConfiguredNotification() {
        for (lead in listOf(15, 30, 45)) {
            val next = noon.copy(earlyReminderMinutes = lead)
            val pair = listOf(next, morning)
            val start = 13 * 60 - lead
            assertEquals(morning, SlotSelectionPolicy.pickForCurrentTime(pair, emptySet(), start - 1))
            assertEquals(next, SlotSelectionPolicy.pickForCurrentTime(pair, emptySet(), start))
        }
        assertEquals(noon, SlotSelectionPolicy.pickForCurrentTime(slots, emptySet(), 16 * 60))
        assertEquals(evening, SlotSelectionPolicy.pickForCurrentTime(slots, emptySet(), 23 * 60 + 59))
    }

    @Test
    fun completedSlotsAdvanceImmediatelyAndSkipEarlierMissedDoses() {
        assertEquals(noon, SlotSelectionPolicy.pickForCurrentTime(slots, setOf("morning"), 8 * 60))
        assertEquals(evening, SlotSelectionPolicy.pickForCurrentTime(slots, setOf("noon"), 12 * 60 + 30))
        val completed = setOf("morning", "noon")
        assertEquals(evening, SlotSelectionPolicy.pickForCurrentTime(slots, completed, 9 * 60))
        assertEquals(noon, SlotSelectionPolicy.pickForCurrentTime(slots, setOf("morning", "evening"), 22 * 60))
        assertEquals(evening, SlotSelectionPolicy.pickForCurrentTime(slots, completed + "evening", 22 * 60))
        assertEquals(morning, SlotSelectionPolicy.pickForCurrentTime(slots, emptySet(), 3 * 60))
        assertNull(SlotSelectionPolicy.pickForCurrentTime(emptyList(), emptySet(), 0))
    }

    @Test
    fun allDoneSelectsLatestScheduledDoseEvenWhenMorningWasCheckedLast() {
        val bedtime = SlotConfig("bedtime", 22, 30)
        val daily = Medication(slots = slots.map { it.code })
        val done = linkedSetOf(evening.code, noon.code, morning.code)
        fun target(hour: Int, completed: Set<String>) = SlotSelectionPolicy.forSchedule(
            slots + bedtime, listOf(daily), completed,
            LocalDateTime.of(2026, 12, 14, hour, 0), SlotReminderType.ALARM
        )?.slot

        assertEquals(evening, target(14, done))
        assertEquals(evening, target(23, done))
        assertEquals(noon, target(23, done - noon.code))
    }

    @Test
    fun notificationStillChangesTargetStateWhenPreviousDoseWasDone() {
        val med = Medication(slots = listOf(morning.code, noon.code))
        val start = LocalDateTime.of(2026, 12, 14, 12, 30)
        fun target(now: LocalDateTime) = SlotSelectionPolicy.forSchedule(
            listOf(morning, noon), listOf(med), setOf(morning.code), now, SlotReminderType.ALARM
        )
        assertEquals(SlotSelectionPolicy.Target(noon, reminderReached = false), target(start.minusMinutes(1)))
        assertEquals(SlotSelectionPolicy.Target(noon, reminderReached = true), target(start))
    }

    @Test
    fun disabledAdvanceNotificationSwitchesAtDoseTime() {
        for (next in listOf(noon.copy(earlyReminderEnabled = false), noon.copy(reminderEnabled = false),
            noon.copy(reminderType = SlotReminderType.OFF))) {
            val pair = listOf(morning, next)
            assertEquals(morning, SlotSelectionPolicy.pickForCurrentTime(pair, emptySet(), 12 * 60 + 59))
            assertEquals(next, SlotSelectionPolicy.pickForCurrentTime(pair, emptySet(), 13 * 60))
        }
        assertEquals(13 * 60, noon.reminderStartMinutes(SlotReminderType.OFF))
        assertEquals(12 * 60 + 30, noon.copy(earlyReminderMinutes = 0).reminderStartMinutes())
    }

    @Test
    fun rejectsDuplicatesIntersectionsAndTouchingButAllowsOneMinuteGap() {
        val next = SlotConfig("next", 8, 30)
        assertEquals(morning, next.copy(minute = 0).findReminderConflict(slots))
        assertEquals(morning, next.copy(minute = 20).findReminderConflict(slots))
        assertEquals(morning, next.findReminderConflict(slots))
        assertEquals(next, morning.findReminderConflict(listOf(next)))
        assertNull(next.copy(minute = 31).findReminderConflict(slots))
        assertNull(next.copy(earlyReminderMinutes = 15).findReminderConflict(slots))
        assertNull(next.copy(minute = 1, earlyReminderEnabled = false).findReminderConflict(slots))
        assertNull(morning.copy(label = "早饭后").findReminderConflict(slots))
    }

    @Test
    fun nextStageFollowsTheSelectedTabWithoutGoingBackwards() {
        val daily = Medication(slots = slots.map { it.code })
        fun next(selected: SlotConfig, preview: SlotConfig? = null) =
            SlotSelectionPolicy.nextStage(slots, listOf(daily), selected, "2026-12-14", preview, setOf(selected.code))

        assertEquals(noon, next(morning))
        assertEquals(evening, next(noon))
        assertNull(next(evening))
        val midnight = SlotConfig("midnight", 0, 15)
        assertEquals(midnight, next(evening, midnight))
        assertNull(next(evening, evening))
    }

    @Test
    fun completionBarSkipsCompletedSlotsAndRespondsToCorrections() {
        val daily = Medication(slots = slots.map { it.code })
        fun next(completed: Set<String>, preview: SlotConfig? = null) =
            SlotSelectionPolicy.nextStage(slots, listOf(daily), morning, "2026-12-14", preview, completed)

        val done = setOf(morning.code, noon.code)
        assertEquals(evening, next(done))
        assertEquals(noon, next(done - noon.code))
        assertNull(next(done + evening.code))

        // 今天同一时段打过卡，不影响已经到提醒节点的明日预览。
        val midnight = SlotConfig("midnight", 0, 10)
        assertEquals(midnight, next(done + evening.code + midnight.code, midnight))
    }

    @Test
    fun nextStageSkipsEmptyPausedAndOffDaySlotsButIncludesOptionalSlots() {
        val today = "2026-12-14" // 周一
        val daily = Medication(slots = listOf(morning.code, evening.code))
        val lunch = Medication(slots = listOf(noon.code))
        val excluded = listOf(
            lunch.pauseForDay(today),
            lunch.copy(weekdays = listOf(2))
        )
        for (meds in listOf(listOf(daily), listOf(daily) + excluded)) {
            assertEquals(evening, SlotSelectionPolicy.nextStage(slots, meds, morning, today, null, setOf(morning.code)))
        }
        val withOptionalLunch = listOf(daily, lunch.copy(isConditional = true))
        assertEquals(noon, SlotSelectionPolicy.nextStage(slots, withOptionalLunch, morning, today, null, setOf(morning.code)))
    }

    @Test
    fun midnightReminderBelongsToTomorrowAndChecksBothDays() {
        val midnight = SlotConfig("midnight", 0, 10)
        val late = SlotConfig("late", 23, 40, earlyReminderEnabled = false)
        assertEquals(late, midnight.findReminderConflict(listOf(late)))
        assertEquals(midnight, late.findReminderConflict(listOf(midnight)))
        assertNull(midnight.findReminderConflict(listOf(late.copy(minute = 39))))

        val daily = Medication(slots = listOf(midnight.code, evening.code))
        val start = LocalDateTime.of(2026, 12, 14, 23, 40)
        fun target(now: LocalDateTime) = SlotSelectionPolicy.forSchedule(
            listOf(midnight, evening), listOf(daily), setOf(midnight.code), now, SlotReminderType.ALARM
        )
        assertEquals(evening, target(start.minusMinutes(1))?.slot)
        assertEquals(midnight, target(start)?.slot)
        assertEquals(listOf(daily), target(start)?.tomorrowMeds)
    }

    @Test
    fun tomorrowPreviewChecksWeekdayAndIncludesOptionalMedication() {
        val midnight = SlotConfig("midnight", 0, 10)
        val monday = Medication(slots = listOf(midnight.code), weekdays = listOf(1))
        val tuesday = monday.copy(weekdays = listOf(2))
        val beforeMidnight = LocalDateTime.of(2026, 12, 14, 23, 55) // 周一
        fun target(vararg meds: Medication) = SlotSelectionPolicy.forSchedule(
            listOf(midnight), meds.toList(), emptySet(), beforeMidnight, SlotReminderType.ALARM
        )
        assertEquals(emptyList<Medication>(), target(monday)?.tomorrowMeds)
        assertEquals(listOf(tuesday), target(tuesday)?.tomorrowMeds)
        val optionalTuesday = tuesday.copy(isConditional = true)
        assertEquals(listOf(optionalTuesday), target(optionalTuesday)?.tomorrowMeds)
    }

    @Test
    fun suggestInitialTime_avoidsConflictsWithExistingSlots() {
        assertEquals(9 to 0, SlotConfig.suggestInitialTime(emptyList()))

        val with900 = listOf(SlotConfig("m", 9, 0))
        assertEquals(13 to 30, SlotConfig.suggestInitialTime(with900))

        // 08:30 会与默认 09:00（提前 30 分钟开始于 08:30）在边界重叠，应自动跳过 09:00
        val with830 = listOf(SlotConfig("m", 8, 30))
        assertEquals(13 to 30, SlotConfig.suggestInitialTime(with830))

        val (suggestedHour, suggestedMinute) = SlotConfig.suggestInitialTime(slots)
        val probe = SlotConfig("probe", suggestedHour, suggestedMinute)
        assertNull(probe.findReminderConflict(slots))
    }

    @Test
    fun takingWindowOpensAtReminderStartOrExactDoseTime() {
        val date = LocalDate.of(2026, 12, 15)
        assertFalse(evening.isTakingWindowOpen(date, LocalDateTime.of(2026, 12, 15, 19, 29)))
        assertTrue(evening.isTakingWindowOpen(date, LocalDateTime.of(2026, 12, 15, 19, 30)))
        assertTrue(evening.isTakingWindowOpen(date, LocalDateTime.of(2026, 12, 15, 20, 0)))
        assertTrue(evening.isTakingWindowOpen(date, LocalDateTime.of(2026, 12, 15, 21, 30)))

        val noEarly = evening.copy(earlyReminderEnabled = false)
        assertFalse(noEarly.isTakingWindowOpen(date, LocalDateTime.of(2026, 12, 15, 19, 59)))
        assertTrue(noEarly.isTakingWindowOpen(date, LocalDateTime.of(2026, 12, 15, 20, 0)))

        assertFalse(evening.isTakingWindowOpen(date, LocalDateTime.of(2026, 12, 15, 19, 59), SlotReminderType.OFF))
        assertTrue(evening.isTakingWindowOpen(date, LocalDateTime.of(2026, 12, 15, 20, 0), SlotReminderType.OFF))

        val midnight = SlotConfig("midnight", 0, 10)
        val tomorrowDate = LocalDate.of(2026, 12, 16)
        assertFalse(midnight.isTakingWindowOpen(tomorrowDate, LocalDateTime.of(2026, 12, 15, 23, 39)))
        assertTrue(midnight.isTakingWindowOpen(tomorrowDate, LocalDateTime.of(2026, 12, 15, 23, 40)))
    }
}
