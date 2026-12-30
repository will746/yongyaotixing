package com.imm.yongyaotixing

import com.google.gson.GsonBuilder
import com.imm.yongyaotixing.alarm.AlarmScheduler
import com.imm.yongyaotixing.data.model.AppBackupData
import com.imm.yongyaotixing.data.model.BackupCodec
import com.imm.yongyaotixing.data.model.HomeLayoutMode
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.RecommendedSlotPreset
import com.imm.yongyaotixing.data.model.ReminderLog
import com.imm.yongyaotixing.data.model.ReminderMode
import com.imm.yongyaotixing.data.model.ReminderSettings
import com.imm.yongyaotixing.data.model.Review
import com.imm.yongyaotixing.data.model.ReviewItem
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.data.model.SlotReminderType
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.util.Calendar

class CoreLogicUnitTest {

    @Test
    fun alarmClock_onlyForAudibleDueReminders() {
        for (type in SlotReminderType.values()) {
            assertFalse(AlarmScheduler.usesAlarmClock(type, isEarly = true))
        }
        assertTrue(AlarmScheduler.usesAlarmClock(SlotReminderType.ALARM, isEarly = false))
        assertTrue(AlarmScheduler.usesAlarmClock(SlotReminderType.FULL_SCREEN, isEarly = false))
        assertFalse(AlarmScheduler.usesAlarmClock(SlotReminderType.OFF, isEarly = false))
    }

    @Test
    fun noonAlarm_skipsOnlyFullyTakenDoseAndReturnsAfterUndo() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 15, 12, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val meds = listOf(Medication(id = "a"), Medication(id = "b"))
        fun next(early: Boolean, taken: Set<String>) = AlarmScheduler.computeNextActiveTriggerMillis(
            13, 0, early, meds, now.timeInMillis, earlyMinutes = 30
        ) { date -> if (date == "2026-12-15") taken else emptySet() }
        for (early in listOf(true, false)) {
            val expected = (now.clone() as Calendar).apply { add(Calendar.MINUTE, if (early) 30 else 60) }
            assertEquals(expected.timeInMillis, next(early, emptySet()))
            assertEquals("2026-12-16", AlarmScheduler.doseDateIso(next(early, setOf("a", "b")), early, 30))
            assertEquals(expected.timeInMillis, next(early, setOf("a")))
        }
    }

    @Test
    fun takenAfterMidnightDose_skipsCountdownOnPreviousEvening() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 15, 23, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val next = AlarmScheduler.computeNextActiveTriggerMillis(
            0, 15, true, listOf(Medication(id = "a")), now.timeInMillis, earlyMinutes = 30
        ) { date -> if (date == "2026-12-16") setOf("a") else emptySet() }
        assertEquals("2026-12-16", AlarmScheduler.doseDateIso(next, false, 0))
        assertEquals("2026-12-17", AlarmScheduler.doseDateIso(next, true, 30))
    }

    @Test
    fun dailyPause_onlyBlocksTheSelectedDayAndTomorrowAlarmReturns() {
        val med = Medication(name = "甲泼尼龙片").pauseForDay("2026-12-11")
        assertFalse(med.isEnabledOn("2026-12-11"))
        assertTrue(med.isEnabledOn("2026-12-12"))
        assertFalse(Medication(enabled = false).isEnabledOn("2026-12-12"))

        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 11, 7, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val next = AlarmScheduler.computeNextActiveTriggerMillis(
            hour = 8, minute = 0, isEarly = false,
            medications = listOf(med), nowMillis = now.timeInMillis
        )
        assertEquals("2026-12-12", AlarmScheduler.doseDateIso(next, false, 0))
    }

    @Test
    fun dailyPause_earlyReminderUsesDoseDateAcrossMidnight() {
        val med = Medication(name = "甲泼尼龙片").pauseForDay("2026-12-11")
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 11, 23, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val next = AlarmScheduler.computeNextActiveTriggerMillis(
            hour = 0, minute = 15, isEarly = true,
            medications = listOf(med), nowMillis = now.timeInMillis, earlyMinutes = 30
        )
        assertEquals("2026-12-12", AlarmScheduler.doseDateIso(next, true, 30))
        assertEquals("2026-12-11", AlarmScheduler.doseDateIso(next, false, 0))
    }

    @Test
    fun weeklyMedication_onlyDueOnSelectedWeekdays() {
        val med = Medication(name = "周期用药", weekdays = listOf(1, 3, 5))
        assertTrue(med.isDueOn("2026-12-07")) // 周一
        assertFalse(med.isDueOn("2026-12-08")) // 周二
        assertTrue(med.isDueOn("2026-12-09")) // 周三
        assertTrue(med.isDueOn("2026-12-11")) // 周五
        assertFalse(med.isDueOn("2026-12-12")) // 周六
        assertTrue(Medication().isDueOn("2026-12-08")) // 旧数据仍每天服用
        val paused = med.pauseForDay("2026-12-07")
        assertFalse(paused.isDueOn("2026-12-07"))
        assertTrue(paused.isDueOn("2026-12-09"))
    }

    @Test
    fun weeklyMedication_nextAlarmSkipsUnselectedDays() {
        val med = Medication(name = "每周一服用", weekdays = listOf(1))
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 7, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val next = AlarmScheduler.computeNextActiveTriggerMillis(
            hour = 8, minute = 0, isEarly = false,
            medications = listOf(med), nowMillis = now.timeInMillis
        )
        assertEquals("2026-12-14", AlarmScheduler.doseDateIso(next, false, 0))
    }

    @Test
    fun weeklyMedication_earlyReminderFollowsDoseWeekdayAcrossMidnight() {
        val med = Medication(name = "周一零点服用", weekdays = listOf(1))
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 6, 22, 0, 0) // 周日
            set(Calendar.MILLISECOND, 0)
        }
        val next = AlarmScheduler.computeNextActiveTriggerMillis(
            hour = 0, minute = 15, isEarly = true,
            medications = listOf(med), nowMillis = now.timeInMillis, earlyMinutes = 30
        )
        assertEquals("2026-12-06", AlarmScheduler.doseDateIso(next, false, 0))
        assertEquals("2026-12-07", AlarmScheduler.doseDateIso(next, true, 30))
    }

    @Test
    fun reminderLog_resolvesIsoFromExplicitFieldAndTimestampFallback() {
        val cal = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 9, 8, 5, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val legacyLog = ReminderLog(
            date = "今天 · 12月09日",
            dateIso = "",
            timeStr = "08:05",
            timestamp = cal.timeInMillis
        )
        assertEquals("2026-12-09", legacyLog.resolvedDateIso())

        val newLog = ReminderLog(
            date = "12月9日",
            dateIso = "2026-12-09",
            timeStr = "08:05",
            timestamp = cal.timeInMillis
        )
        assertEquals("2026-12-09", newLog.resolvedDateIso())
    }

    @Test
    fun reminderLog_displayDateLabel_updatesDynamicallyAcrossDays() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 9, 10, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val yesterday = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 8, 8, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val dayBefore = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 7, 8, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }

        val todayLog = ReminderLog(dateIso = "2026-12-09", timestamp = now.timeInMillis)
        val yesterdayLog = ReminderLog(dateIso = "2026-12-08", timestamp = yesterday.timeInMillis)
        val dayBeforeLog = ReminderLog(dateIso = "2026-12-07", timestamp = dayBefore.timeInMillis)

        assertTrue(todayLog.displayDateLabel(now.timeInMillis).startsWith("今天 · "))
        assertTrue(yesterdayLog.displayDateLabel(now.timeInMillis).startsWith("昨天 · "))
        assertTrue(dayBeforeLog.displayDateLabel(now.timeInMillis).startsWith("前天 · "))
    }

    @Test
    fun alarmScheduler_earlyReminderDefaultsTo30MinutesBeforeSlot() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 9, 7, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val normalMillis = AlarmScheduler.computeNextTriggerMillis(8, 0, isEarly = false, nowMillis = now.timeInMillis)
        val earlyMillis = AlarmScheduler.computeNextTriggerMillis(8, 0, isEarly = true, nowMillis = now.timeInMillis)

        assertEquals(AlarmScheduler.EARLY_REMINDER_MINUTES * 60_000L, normalMillis - earlyMillis)
        assertEquals(30, AlarmScheduler.EARLY_REMINDER_MINUTES)
    }

    @Test
    fun alarmScheduler_pastTimeRollsOverToTomorrow() {
        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 9, 9, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val nextMillis = AlarmScheduler.computeNextTriggerMillis(8, 0, isEarly = false, nowMillis = now.timeInMillis)
        val nextCal = Calendar.getInstance().apply { timeInMillis = nextMillis }

        assertEquals(10, nextCal.get(Calendar.DAY_OF_MONTH))
        assertEquals(8, nextCal.get(Calendar.HOUR_OF_DAY))
        assertEquals(0, nextCal.get(Calendar.MINUTE))
    }

    @Test
    fun alarmScheduler_requestCodesAreDistinctForEarlyNormalAndSnooze() {
        val code = "slot_custom_1"
        val early = AlarmScheduler.getSlotRequestCode(code, isEarly = true)
        val normal = AlarmScheduler.getSlotRequestCode(code, isEarly = false)
        val snooze = AlarmScheduler.getSnoozeRequestCode(code)

        assertNotEquals(early, normal)
        assertNotEquals(normal, snooze)
        assertNotEquals(early, snooze)
    }

    @Test
    fun medicationAndSlotFormattingWorks() {
        val medWhole = Medication(name = "氨氯地平", dosageValue = 1f, dosageUnit = "片")
        val medHalf = Medication(name = "美托洛尔", dosageValue = 0.5f, dosageUnit = "片")
        assertEquals("1片", medWhole.formattedDosage())
        assertEquals("0.5片", medHalf.formattedDosage())

        val slot = SlotConfig(code = "morning", hour = 8, minute = 5, label = "早晨")
        assertEquals("08:05", slot.formattedTime())
        assertEquals(485, slot.totalMinutes())
    }

    @Suppress("DEPRECATION")
    @Test
    fun slotReminderType_resolvesDefaultsOverridesAndUpgradesLegacyWeakSettings() {
        val legacyStrong = ReminderSettings(mode = ReminderMode.STRONG, defaultReminderType = null)
        val legacyWeak = ReminderSettings(mode = ReminderMode.WEAK, defaultReminderType = null)
        val explicitAlarm = ReminderSettings(mode = ReminderMode.STRONG, defaultReminderType = SlotReminderType.ALARM)

        assertEquals(SlotReminderType.FULL_SCREEN, legacyStrong.resolvedDefaultType())
        assertEquals(SlotReminderType.ALARM, legacyWeak.resolvedDefaultType())
        assertEquals(SlotReminderType.ALARM, explicitAlarm.resolvedDefaultType())

        val inheritSlot = SlotConfig(code = "morning", hour = 8, minute = 0, reminderEnabled = true, reminderType = null)
        val legacyFloatingSlot = SlotConfig(code = "noon", hour = 12, minute = 30, reminderEnabled = true, reminderType = SlotReminderType.FLOATING)
        val mutedSlot = SlotConfig(code = "evening", hour = 18, minute = 30, reminderEnabled = false, reminderType = SlotReminderType.FULL_SCREEN)

        assertEquals(SlotReminderType.ALARM, inheritSlot.effectiveReminderType(explicitAlarm.resolvedDefaultType()))
        assertEquals(SlotReminderType.ALARM, legacyFloatingSlot.effectiveReminderType(explicitAlarm.resolvedDefaultType()))
        assertEquals(SlotReminderType.OFF, mutedSlot.effectiveReminderType(explicitAlarm.resolvedDefaultType()))

        val legacyZeroEarly = SlotConfig(code = "morning", hour = 8, minute = 0, earlyReminderMinutes = 0)
        val custom15Early = SlotConfig(code = "noon", hour = 12, minute = 30, earlyReminderMinutes = 15)
        val custom45Early = SlotConfig(code = "evening", hour = 18, minute = 30, earlyReminderMinutes = 45)
        assertEquals(30, legacyZeroEarly.resolvedEarlyMinutes())
        assertEquals(15, custom15Early.resolvedEarlyMinutes())
        assertEquals(45, custom45Early.resolvedEarlyMinutes())

        val now = Calendar.getInstance().apply {
            set(2026, Calendar.DECEMBER, 9, 7, 0, 0)
            set(Calendar.MILLISECOND, 0)
        }
        val normalMs = AlarmScheduler.computeNextTriggerMillis(8, 0, isEarly = false, nowMillis = now.timeInMillis)
        val early30Ms = AlarmScheduler.computeNextTriggerMillis(8, 0, isEarly = true, nowMillis = now.timeInMillis, earlyMinutes = 30)
        assertEquals(30 * 60_000L, normalMs - early30Ms)
    }

    @Test
    fun backupCodec_v2CompactTrimsRedundantFieldsAndRestoresLosslessly() {
        val gson = GsonBuilder().setPrettyPrinting().create()
        @Suppress("DEPRECATION")
        val legacyType = SlotReminderType.FLOATING
        val slots = listOf(
            SlotConfig(
                code = "morning",
                hour = 8,
                minute = 0,
                reminderEnabled = true,
                earlyReminderEnabled = true,
                label = "早晨",
                reminderType = SlotReminderType.FULL_SCREEN,
                earlyReminderMinutes = 15
            ),
            SlotConfig(
                code = "bedtime",
                hour = 22,
                minute = 0,
                reminderEnabled = true,
                earlyReminderEnabled = false,
                label = "睡前",
                reminderType = legacyType,
                earlyReminderMinutes = 30
            )
        )
        val meds = listOf(
            Medication(
                id = "med_1",
                name = "氨氯地平",
                category = "降压药",
                purpose = "控制血压",
                packageType = "small_box",
                pillType = "legacy_pill",
                dosageValue = 1f,
                dosageUnit = "片",
                isConditional = false,
                timesPerDay = 1,
                slots = listOf("morning"),
                enabled = true,
                pauseReason = "不应导出",
                sortOrder = 1,
                color = "#1677FF",
                notes = "",
                appearanceDesc = "白色圆片",
                iconEmoji = "💊",
                imagePath = "/tmp/old.jpg",
                dosagePerTime = 1f,
                unit = "片",
                manufacturer = "示例制药厂",
                weekdays = listOf(1, 3, 5)
            ),
            Medication(
                id = "med_2",
                name = "布洛芬",
                category = "止痛药",
                purpose = "",
                packageType = "big_bottle",
                dosageValue = 0.5f,
                dosageUnit = "粒",
                isConditional = true,
                slots = listOf("morning", "bedtime"),
                enabled = false,
                pauseReason = "医生建议暂停",
                sortOrder = 2,
                color = "#10B981",
                notes = "饭后温水送服"
            )
        )
        val reviews = listOf(
            Review(
                id = "rev_1",
                date = "2026-12-01",
                hospital = "协和医院",
                department = "",
                doctor = "张医生",
                items = listOf(
                    ReviewItem(name = "谷丙转氨酶 ALT", value = "22", unit = "U/L", referenceRange = "0-40"),
                    ReviewItem(name = "血红蛋白", value = "135", unit = "", referenceRange = "")
                ),
                notes = ""
            )
        )
        val logs = listOf(
            ReminderLog(
                id = "log_1",
                date = "今天 · 12月09日",
                dateIso = "2026-12-09",
                timeStr = "08:05",
                slotCode = "morning",
                slotLabel = "早晨",
                totalCount = 1,
                hasPrnTaken = false,
                summary = "氨氯地平 1片",
                timestamp = 1796774700000L
            )
        )

        val json = BackupCodec.encodeCompact(
            gson = gson,
            slotConfigs = slots,
            medications = meds,
            homeLayoutMode = HomeLayoutMode.LIST,
            reviews = reviews,
            reminderLogs = logs,
            exportedAt = 1796775000000L
        )

        // 1. 验证已升级至 version 2 且彻底裁剪历史/冗余/空字段
        assertTrue(json.contains("\"version\": 2"))
        assertFalse(json.contains("\"pillType\""))
        assertFalse(json.contains("\"imagePath\""))
        assertFalse(json.contains("\"schedules\""))
        assertFalse(json.contains("\"dosagePerTime\""))
        assertFalse(json.contains("\"appearanceDesc\""))
        assertFalse(json.contains("\"iconEmoji\""))
        assertFalse(json.contains("\"timesPerDay\""))
        assertFalse(json.contains("\"reminderSettings\""))
        assertFalse(json.contains("\"scheduledTime\""))
        assertFalse(json.contains("\"actualTime\""))
        assertFalse(json.contains("\"hasPrnTaken\""))
        assertFalse(json.contains("不应导出"))
        assertFalse(json.contains("\"department\""))
        assertFalse(json.contains("\"conditionRule\""))

        // 2. 验证解码无损恢复全部业务数据
        val restored = BackupCodec.decode(gson, json)
        assertEquals(HomeLayoutMode.LIST, restored.homeLayoutMode)
        assertEquals(2, restored.slotConfigs.size)
        assertEquals(SlotReminderType.FULL_SCREEN, restored.slotConfigs[0].reminderType)
        assertEquals(SlotReminderType.ALARM, restored.slotConfigs[1].reminderType)
        assertEquals(30, restored.slotConfigs[1].earlyReminderMinutes)
        assertEquals(false, restored.slotConfigs[1].earlyReminderEnabled)

        assertEquals(2, restored.medications.size)
        assertEquals("氨氯地平", restored.medications[0].name)
        assertEquals("示例制药厂", restored.medications[0].manufacturer)
        assertEquals(listOf(1, 3, 5), restored.medications[0].weekdays)
        assertEquals(null, restored.medications[1].weekdays)
        assertFalse(json.contains("\"manufacturer\": null"))
        assertEquals("", restored.medications[0].pauseReason)
        assertEquals("医生建议暂停", restored.medications[1].pauseReason)
        assertEquals(2, restored.medications[1].timesPerDay)

        assertEquals(1, restored.reviews.size)
        assertEquals("协和医院", restored.reviews[0].hospital)
        assertEquals(2, restored.reviews[0].items.size)
        assertEquals("U/L", restored.reviews[0].items[0].unit)

        assertEquals(1, restored.reminderLogs.size)
        assertEquals("2026-12-09", restored.reminderLogs[0].resolvedDateIso())
        assertEquals("氨氯地平 1片", restored.reminderLogs[0].summary)
        assertFalse(restored.reminderLogs[0].hasPrnTaken)
    }

    @Test
    fun backupCodec_stillDecodesLegacyV1Backup() {
        val gson = GsonBuilder().create()
        val legacy = AppBackupData(
            version = 1,
            slotConfigs = listOf(SlotConfig(code = "morning", hour = 8, minute = 0, label = "早晨")),
            medications = listOf(Medication(id = "m1", name = "阿司匹林", slots = listOf("morning"))),
            reminderSettings = ReminderSettings(mode = ReminderMode.STRONG, defaultReminderType = SlotReminderType.ALARM),
            homeLayoutMode = HomeLayoutMode.GRID,
            reviews = emptyList(),
            reminderLogs = emptyList()
        )
        val v1Json = gson.toJson(legacy)
        val restored = BackupCodec.decode(gson, v1Json)

        assertEquals(1, restored.slotConfigs.size)
        assertEquals("阿司匹林", restored.medications.first().name)
        assertEquals(SlotReminderType.ALARM, restored.reminderSettings.resolvedDefaultType())
    }

    @Test
    fun recommendedSlotPreset_reusesOverlappingUserSlotsAndSkipsSpecialSlots() {
        assertEquals(9 * 60, RecommendedSlotPreset.MORNING.targetMinutes)
        assertEquals(13 * 60 + 30, RecommendedSlotPreset.NOON.targetMinutes)
        assertEquals(20 * 60 + 30, RecommendedSlotPreset.EVENING.targetMinutes)

        // 用户自己配了 5 个时间段（含起床前与睡前）
        val userSlots = listOf(
            SlotConfig(code = "s_wake", hour = 6, minute = 30, label = "起床前"),
            SlotConfig(code = "s_breakfast", hour = 7, minute = 30, label = "早餐后"),
            SlotConfig(code = "s_lunch", hour = 12, minute = 0, label = "午饭"),
            SlotConfig(code = "s_dinner", hour = 19, minute = 0, label = "晚饭"),
            SlotConfig(code = "s_sleep", hour = 22, minute = 0, label = "睡前")
        )

        // 重叠时优先复用用户自己的早/中/晚时段，绝不误选起床前和睡前
        assertEquals("s_breakfast", RecommendedSlotPreset.MORNING.findOverlappingSlot(userSlots)?.code)
        assertEquals("s_lunch", RecommendedSlotPreset.NOON.findOverlappingSlot(userSlots)?.code)
        assertEquals("s_dinner", RecommendedSlotPreset.EVENING.findOverlappingSlot(userSlots)?.code)

        // 仅配了起床前与睡前（与 08:00/13:00/20:30 不重叠）时返回 null，交由 App 补建推荐时段
        val onlySpecial = listOf(
            SlotConfig(code = "s_wake", hour = 6, minute = 30, label = "起床前"),
            SlotConfig(code = "s_sleep", hour = 22, minute = 0, label = "睡前")
        )
        assertEquals(null, RecommendedSlotPreset.MORNING.findOverlappingSlot(onlySpecial))
        assertEquals(null, RecommendedSlotPreset.NOON.findOverlappingSlot(onlySpecial))
        assertEquals(null, RecommendedSlotPreset.EVENING.findOverlappingSlot(onlySpecial))
    }
}
