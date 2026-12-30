package com.imm.yongyaotixing

import com.google.gson.Gson
import com.imm.yongyaotixing.alarm.ReminderPlan
import com.imm.yongyaotixing.alarm.countdownText
import com.imm.yongyaotixing.data.model.BackupCodec
import com.imm.yongyaotixing.data.model.HomeLayoutMode
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.ReminderSettings
import com.imm.yongyaotixing.data.model.SlotConfig
import org.junit.Assert.*
import org.junit.Test
import java.time.LocalDate

class ReminderLeadTest {
    private val morning = SlotConfig("morning", 8, 30)

    @Test fun presetsAreShortcutsAndAllSixtyMinutesAreValid() {
        assertEquals(listOf(15, 30, 60), SlotConfig.EARLY_REMINDER_OPTIONS)
        assertEquals(30, morning.resolvedEarlyMinutes())
        val alarms = listOf(morning, SlotConfig("afternoon", 16, 0), SlotConfig("night", 0, 5))
        for (alarm in alarms) {
            // 按输入的闹钟时间独立生成预期值，避免与通知共用格式化逻辑。
            val expectedTime = "${alarm.hour}:${alarm.minute.toString().padStart(2, '0')}"
            for (lead in 1..60) {
                val slot = alarm.copy(earlyReminderMinutes = lead)
                assertEquals(lead, slot.resolvedEarlyMinutes())
                assertEquals(alarm.totalMinutes() - lead, slot.reminderStartMinutes())
                val plan = requireNotNull(ReminderPlan.resolve(
                    slot, LocalDate.of(2026, 12, 15), slot.code, listOf(Medication(slots = listOf(slot.code))),
                    ReminderSettings(), emptySet()
                ))
                val start = plan.dueAt - lead * 60_000L
                assertFalse(plan.canStartTaking(start - 1))
                assertTrue(plan.canStartTaking(start))
                assertEquals("您设置了 $expectedTime 的吃药提醒，该准备吃药了哦～", plan.noticeMessage(start))
                assertEquals("马上就到 $expectedTime 啦，记得按时吃药哦～", plan.noticeMessage(plan.dueAt - 10_000L))
                assertEquals(lead.toString().padStart(2, '0') + ":00", countdownText(plan.remainingSeconds(start)))
            }
        }
        for (invalid in listOf(-1, 0, 61, 120)) {
            assertEquals(30, morning.copy(earlyReminderMinutes = invalid).resolvedEarlyMinutes())
        }
    }

    @Test fun customMinutesSurviveBackupIncludingTheFormer45MinutePreset() {
        val gson = Gson()
        val minutes = listOf(1, 7, 15, 30, 37, 45, 59, 60)
        val slots = minutes.mapIndexed { i, lead ->
            morning.copy(code = "slot$i", hour = i * 2, earlyReminderMinutes = lead)
        }
        val json = BackupCodec.encodeCompact(
            gson, slots, emptyList(), HomeLayoutMode.GRID, emptyList(), emptyList()
        )
        assertEquals(minutes, BackupCodec.decode(gson, json).slotConfigs.map { it.earlyReminderMinutes })
    }

    @Test fun exactMinuteAndCrossDayConflictsRespectTheSelectedLead() {
        val previous = SlotConfig("previous", 7, 53)
        assertEquals(previous, morning.copy(earlyReminderMinutes = 37).findReminderConflict(listOf(previous)))
        assertNull(morning.copy(earlyReminderMinutes = 36).findReminderConflict(listOf(previous)))
        val late = SlotConfig("late", 23, 10)
        val midnight = SlotConfig("midnight", 0, 10, earlyReminderMinutes = 60)
        assertEquals(late, midnight.findReminderConflict(listOf(late)))
        assertNull(midnight.copy(earlyReminderMinutes = 59).findReminderConflict(listOf(late)))
        assertNull(midnight.copy(earlyReminderEnabled = false).findReminderConflict(listOf(late)))
    }
}
