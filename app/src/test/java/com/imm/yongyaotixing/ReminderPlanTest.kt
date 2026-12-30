package com.imm.yongyaotixing

import com.imm.yongyaotixing.alarm.AlarmScheduler
import com.imm.yongyaotixing.alarm.ReminderPlan
import com.imm.yongyaotixing.alarm.countdownText
import com.imm.yongyaotixing.alarm.noticeOffsetsMillis
import com.imm.yongyaotixing.data.model.DoseKey
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.ReminderSettings
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.data.model.SlotReminderType
import com.imm.yongyaotixing.data.model.TakingProgress
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate
import java.time.ZoneId

class ReminderPlanTest {
    private val date = LocalDate.of(2026, 12, 14)
    private val zone = ZoneId.of("Asia/Shanghai")
    private val slot = SlotConfig("morning", 8, 30)
    private val first = Medication(id = "a", slots = listOf(slot.code))

    private fun plan(
        config: SlotConfig = slot,
        medications: List<Medication> = listOf(first),
        settings: ReminderSettings = ReminderSettings(),
        taken: Set<String> = emptySet(),
        day: LocalDate = date,
        skipped: Set<String> = emptySet()
    ) = ReminderPlan.resolve(config, day, slot.code, medications, settings, taken, zone, skipped)

    @Test fun notificationCopyUsesPlannedTimeWithoutOffsetsNamesOrReminderMode() {
        for (type in listOf(SlotReminderType.FULL_SCREEN, SlotReminderType.ALARM)) {
            val config = slot.copy(label = "私人时段", earlyReminderMinutes = 23, reminderType = type)
            val dose = requireNotNull(plan(config, listOf(first.copy(name = "私人药名"), first.copy(id = "b"))))
            assertEquals(listOf(23 * 60_000L, 10_000L), config.noticeOffsetsMillis(type))
            assertNull(dose.noticeMessage(dose.dueAt - 23 * 60_000L - 1))
            for (offset in listOf(23 * 60_000L, 60_000L, 10_001L)) {
                assertEquals("您设置了 8:30 的吃药提醒，该准备吃药了哦～", dose.noticeMessage(dose.dueAt - offset))
            }
            val finalMessage = "马上就到 8:30 啦，记得按时吃药哦～"
            assertEquals(finalMessage, dose.noticeMessage(dose.dueAt - 10_000L))
            assertEquals(finalMessage, dose.noticeMessage(dose.dueAt - 1L))
            assertEquals("您设置的 8:30 用药时间到了，该吃药啦～", dose.noticeMessage(dose.dueAt))
            assertEquals(dose.noticeMessage(dose.dueAt), dose.noticeMessage(dose.dueAt + 60_000L))
        }
    }

    @Test fun openingTimeInReminderCopyIsTheDoseTimeIncludingAcrossMidnight() {
        for ((hour, minute, text) in listOf(Triple(0, 5, "0:05"), Triple(8, 0, "8:00"), Triple(20, 30, "20:30"))) {
            val dose = requireNotNull(plan(slot.copy(hour = hour, minute = minute)))
            for (offset in listOf(dose.leadMillis, 10_000L, 0L)) {
                val body = requireNotNull(dose.noticeMessage(dose.dueAt - offset))
                assertTrue(body.contains(text))
                assertFalse(body.contains("提前") || body.contains("分钟") || body.contains("秒"))
            }
        }
    }

    @Suppress("DEPRECATION")
    @Test fun oneMinuteLeadIsIndependentOfFinalNoticeAndLegacyFloatingUpgradesToAlarm() {
        val config = slot.copy(earlyReminderMinutes = 1)
        assertEquals(listOf(60_000L, 10_000L), config.noticeOffsetsMillis(SlotReminderType.ALARM))
        assertEquals(listOf(60_000L, 10_000L), config.noticeOffsetsMillis(SlotReminderType.FULL_SCREEN))
        assertTrue(slot.noticeOffsetsMillis(SlotReminderType.OFF).isEmpty())
        val upgraded = requireNotNull(plan(config.copy(reminderType = SlotReminderType.FLOATING)))
        assertEquals(SlotReminderType.ALARM, upgraded.type)
        assertEquals("马上就到 8:30 啦，记得按时吃药哦～", upgraded.noticeMessage(upgraded.dueAt - 10_000L))
    }

    @Test fun finalNoticeWithoutCountdownDoesNotStartTakingEarly() {
        val config = slot.copy(earlyReminderEnabled = false)
        assertTrue(config.noticeOffsetsMillis(SlotReminderType.OFF).isEmpty())
        for (type in listOf(SlotReminderType.ALARM, SlotReminderType.FULL_SCREEN)) {
            val dose = requireNotNull(plan(config.copy(reminderType = type)))
            assertEquals(listOf(10_000L), config.noticeOffsetsMillis(type))
            assertNull(dose.noticeMessage(dose.dueAt - 10_001L))
            assertNotNull(dose.noticeMessage(dose.dueAt - 10_000L))
            assertFalse(dose.canStartTaking(dose.dueAt - 10_000L))
        }
    }

    @Test fun midnightNoticeIsForTheUpcomingDoseAndHasItsOwnAlarmIdentity() {
        val config = slot.copy(hour = 0, minute = 0)
        val tomorrow = date.plusDays(1)
        val dose = requireNotNull(plan(config, day = tomorrow))
        val at235950 = date.atTime(23, 59, 50).atZone(zone).toInstant().toEpochMilli()
        assertFalse(dose.inFinalNoticeWindow(at235950 - 1))
        assertTrue(dose.inFinalNoticeWindow(at235950))
        assertNull(plan(config, taken = setOf(first.id), day = tomorrow))
        val code = config.code
        assertEquals(4, setOf(
            AlarmScheduler.getSlotRequestCode(code, true), AlarmScheduler.getFinalNoticeRequestCode(code),
            AlarmScheduler.getSlotRequestCode(code, false), AlarmScheduler.getSnoozeRequestCode(code)
        ).size)
    }

    @Test fun finalAlarmIsScheduledAt235950UsingMidnightDoseRecords() {
        val local = ZoneId.systemDefault()
        val expected = date.atTime(23, 59, 50).atZone(local).toInstant().toEpochMilli()
        val before = expected - 1
        val tomorrow = date.plusDays(1)
        val trigger = AlarmScheduler.nextActiveTrigger(0, 0, 10_000L, listOf(first), before) { day ->
            assertEquals(tomorrow.toString(), day)
            emptySet()
        }
        assertEquals(expected, trigger)
        val skipped = AlarmScheduler.nextActiveTrigger(0, 0, 10_000L, listOf(first), before) { day ->
            if (day == tomorrow.toString()) setOf(first.id) else emptySet()
        }
        assertEquals(tomorrow.atTime(23, 59, 50).atZone(local).toInstant().toEpochMilli(), skipped)
    }

    @Test fun scheduledNoticesUseTheSelectedCountdownAndAnIndependentTenSecondOffset() {
        val due = date.atTime(8, 30).atZone(ZoneId.systemDefault()).toInstant().toEpochMilli()
        for (minutes in 1..60) {
            val config = slot.copy(earlyReminderMinutes = minutes)
            val offsets = config.noticeOffsetsMillis(SlotReminderType.ALARM)
            val triggers = offsets.map {
                AlarmScheduler.nextActiveTrigger(8, 30, it, listOf(first), due - 3_600_001L)
            }
            assertEquals(listOf(due - minutes * 60_000L, due - 10_000L), triggers)
        }
    }

    @Test fun countdownUsesDeadlineInsteadOfServiceStartOrTickCount() {
        for (minutes in listOf(15, 30, 45)) {
            val reminder = requireNotNull(plan(slot.copy(earlyReminderMinutes = minutes)))
            val start = reminder.dueAt - minutes * 60_000L
            assertFalse(reminder.inCountdown(start - 1))
            assertTrue(reminder.inCountdown(start))
            assertEquals("$minutes:00", countdownText(reminder.remainingSeconds(start)))
            assertEquals("${minutes - 10}:00".padStart(5, '0'), countdownText(reminder.remainingSeconds(start + 600_000L)))
            assertEquals(1, reminder.remainingSeconds(reminder.dueAt - 1))
            assertFalse(reminder.inCountdown(reminder.dueAt))
            assertEquals(0, reminder.remainingSeconds(reminder.dueAt + 7000))
        }
    }

    @Test fun takingWindowStartsAtTheConfiguredBoundaryAndIncludesTheDueTime() {
        for (minutes in SlotConfig.EARLY_REMINDER_OPTIONS) {
            val dose = requireNotNull(plan(slot.copy(earlyReminderMinutes = minutes)))
            val start = dose.dueAt - minutes * 60_000L
            assertFalse(dose.canStartTaking(start - 1))
            assertTrue(dose.canStartTaking(start))
            assertTrue(dose.canStartTaking(dose.dueAt - 1))
            assertTrue(dose.canStartTaking(dose.dueAt))
            assertTrue(dose.canStartTaking(dose.dueAt + 60_000))
        }
        val noCountdown = requireNotNull(plan(slot.copy(earlyReminderEnabled = false)))
        assertFalse(noCountdown.canStartTaking(noCountdown.dueAt - 1))
        assertTrue(noCountdown.canStartTaking(noCountdown.dueAt))
    }

    @Test fun startingEarlyDoesNotMarkDosesOrSuppressTheAlarmUntilAllDosesAreHandled() {
        val meds = listOf(first, first.copy(id = "b"), first.copy(id = "c", isConditional = true))
        val dose = requireNotNull(plan(medications = meds))
        assertTrue(dose.canStartTaking(dose.dueAt - 600_000))
        assertEquals(3, dose.count)
        val partial = requireNotNull(plan(medications = meds, taken = setOf("a")))
        assertTrue(partial.shouldDeliver(dose.dueAt, null, 0L, false))
        assertEquals(1, plan(medications = meds, taken = setOf("a", "b"))?.count)
        assertNull(plan(medications = meds, taken = setOf("a", "b"), skipped = setOf("c")))
    }

    @Test fun anEarlyMidnightDoseIsIndependentOfThePreviousDayAndStaysDoneAfterMidnight() {
        val midnight = slot.copy(hour = 0, minute = 10)
        val nextDay = date.plusDays(1)
        val todayKey = DoseKey(date.toString(), midnight.code)
        val nextKey = DoseKey(nextDay.toString(), midnight.code)
        val progress = mutableMapOf(todayKey to TakingProgress(taken = setOf("a")))
        val next = requireNotNull(plan(midnight, day = nextDay, taken = progress[nextKey]?.taken.orEmpty()))
        assertTrue(next.canStartTaking(date.atTime(23, 50).atZone(zone).toInstant().toEpochMilli()))
        progress[nextKey] = TakingProgress(taken = setOf("a"), skipped = setOf("as-needed"))
        assertTrue(progress.getValue(todayKey).skipped.isEmpty())
        assertNull(plan(midnight, day = nextDay, taken = progress.getValue(nextKey).taken))
    }

    @Test fun acrossMidnightUsesTheActualDoseDay() {
        val nextDay = date.plusDays(1)
        val time = slot.copy(hour = 0, minute = 10)
        val tue = first.copy(weekdays = listOf(2))
        assertNull(plan(time, listOf(tue)))
        val reminder = requireNotNull(plan(time, listOf(tue), day = nextDay))
        val start = date.atTime(23, 40).atZone(zone).toInstant().toEpochMilli()
        assertTrue(reminder.inCountdown(start))
        assertEquals("30:00", countdownText(reminder.remainingSeconds(start)))
        assertEquals("00:10", reminder.slot.formattedTime())
    }

    @Test fun disabledAdvanceStillHasADueAlarmAndAllModesUseTheSameDeadline() {
        val normal = requireNotNull(plan())
        for (type in listOf(SlotReminderType.ALARM, SlotReminderType.FULL_SCREEN)) {
            val reminder = requireNotNull(plan(slot.copy(earlyReminderEnabled = false, reminderType = type)))
            assertEquals(type, reminder.type)
            assertEquals(normal.dueAt, reminder.dueAt)
            assertFalse(reminder.inCountdown(normal.dueAt - 1000))
        }
        assertNull(plan(slot.copy(reminderEnabled = false)))
        assertNull(plan(settings = ReminderSettings(masterEnabled = false)))
        assertNull(plan(slot.copy(reminderType = SlotReminderType.OFF)))
    }

    @Test fun masterDisabledBlocksAllSlotTypesAndEarlyCountdowns() {
        val muted = ReminderSettings(masterEnabled = false)
        for (type in listOf(SlotReminderType.FULL_SCREEN, SlotReminderType.ALARM)) {
            for (early in listOf(true, false)) {
                val cfg = slot.copy(
                    reminderEnabled = true,
                    earlyReminderEnabled = early,
                    reminderType = type
                )
                assertNull(plan(cfg, settings = muted))
            }
        }
    }

    @Test fun countsAllPendingRequiredAndOptionalDosesInThisSlot() {
        val meds = listOf(
            first, first.copy(id = "b", slots = emptyList()),
            first.copy(id = "conditional", isConditional = true),
            first.copy(id = "other", slots = listOf("night")),
            first.copy(id = "paused").pauseForDay(date.toString())
        )
        assertEquals(3, plan(medications = meds)?.count)
        assertEquals(2, plan(medications = meds, taken = setOf("a"))?.count)
        assertEquals(1, plan(medications = meds, taken = setOf("a", "b"))?.count)
        assertNull(plan(medications = meds, taken = setOf("a", "b"), skipped = setOf("conditional")))
        assertNull(plan(medications = meds, taken = setOf("a", "b", "conditional")))

        // 纯按需药时段也按用户配置触发提醒，处理完后才结束
        val optionalOnly = listOf(first.copy(id = "prn_only", isConditional = true))
        assertEquals(1, plan(medications = optionalOnly)?.count)
        assertNull(plan(medications = optionalOnly, skipped = setOf("prn_only")))
    }

    @Test fun hidingTheCountdownDoesNotSilenceTheAlarmOrTheNextDay() {
        val today = requireNotNull(plan())
        val tomorrow = requireNotNull(plan(day = date.plusDays(1)))
        assertFalse(today.shouldDeliver(today.dueAt - 1, today.key, 0L, false))
        assertTrue(today.shouldDeliver(today.dueAt, today.key, 0L, false))
        assertTrue(tomorrow.shouldDeliver(tomorrow.dueAt - 1, today.key, today.dueAt, false))
    }

    @Test fun systemAlarmAndTimerOnlyAlertOnceUnlessSnoozed() {
        val dose = requireNotNull(plan())
        assertFalse(dose.shouldDeliver(dose.dueAt + 30, null, dose.dueAt, false))
        assertTrue(dose.shouldDeliver(dose.dueAt + 600_000, null, dose.dueAt, true))
        assertFalse(dose.shouldDeliver(dose.dueAt - 1, null, 0L, true))
    }

    @Test fun dismissalIsScopedToTheSlotAndScheduledOccurrence() {
        val occurrence = requireNotNull(plan())
        assertEquals(occurrence.key, plan(slot.copy(earlyReminderMinutes = 45))?.key)
        assertNotEquals(occurrence.key, plan(day = date.plusDays(1))?.key)
        assertNotEquals(occurrence.key, plan(slot.copy(minute = 40))?.key)
    }

    @Test fun completedSlotCancelsCurrentStageAndSchedulesNextDayForBothAlarmModes() {
        assertTrue(AlarmScheduler.usesAlarmClock(SlotReminderType.ALARM, isEarly = false))
        assertTrue(AlarmScheduler.usesAlarmClock(SlotReminderType.FULL_SCREEN, isEarly = false))
        assertFalse(AlarmScheduler.usesAlarmClock(SlotReminderType.ALARM, isEarly = true))
        assertFalse(AlarmScheduler.usesAlarmClock(SlotReminderType.FULL_SCREEN, isEarly = true))

        val required = first.copy(id = "req")
        val optional = first.copy(id = "prn", isConditional = true)
        val meds = listOf(required, optional)
        val local = ZoneId.systemDefault()
        val dueToday = date.atTime(slot.hour, slot.minute).atZone(local).toInstant().toEpochMilli()
        val dueTomorrow = date.plusDays(1).atTime(slot.hour, slot.minute).atZone(local).toInstant().toEpochMilli()
        val duringCountdown = dueToday - 15 * 60_000L

        // 未完成前仍有待提醒计划，当日到点闹钟为今天。
        assertNotNull(plan(medications = meds, taken = setOf(required.id)))
        assertEquals(
            dueToday,
            AlarmScheduler.nextActiveTrigger(slot.hour, slot.minute, 0L, meds, duringCountdown) { day ->
                if (day == date.toString()) setOf(required.id) else emptySet()
            }
        )

        // 当日药品在提前提醒阶段全部处理完毕（含按需跳过）后，当前提醒立即终止并排程到次日。
        assertNull(plan(medications = meds, taken = setOf(required.id), skipped = setOf(optional.id)))
        assertEquals(
            dueTomorrow,
            AlarmScheduler.nextActiveTrigger(slot.hour, slot.minute, 0L, meds, duringCountdown) { day ->
                if (day == date.toString()) setOf(required.id, optional.id) else emptySet()
            }
        )
    }
}
