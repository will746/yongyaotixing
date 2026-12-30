package com.imm.yongyaotixing.alarm

import android.app.AlarmManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.os.Build
import android.util.Log
import com.imm.yongyaotixing.MainActivity
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.ReminderSettings
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.data.model.SlotReminderType
import com.imm.yongyaotixing.data.model.TimeSlot
import com.imm.yongyaotixing.data.repository.LocalStorage
import com.imm.yongyaotixing.widget.MedicationWidget
import java.util.Calendar
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

object AlarmScheduler {

    const val EARLY_REMINDER_MINUTES = SlotConfig.DEFAULT_EARLY_REMINDER_MINUTES
    const val DEFAULT_SNOOZE_MINUTES = 10

    /**
     * 按总控开关与「时段板块」统一调度闹钟提醒
     */
    @Synchronized
    fun scheduleAll(
        context: Context,
        medications: List<Medication>,
        slotConfigs: List<SlotConfig> = emptyList(),
        reminderSettings: ReminderSettings = ReminderSettings(),
        extraCancelCodes: Set<String> = emptySet()
    ) {
        val storage = LocalStorage(context)
        val previouslyScheduled = storage.getScheduledSlotCodes() + extraCancelCodes +
            TimeSlot.ALL_PRESETS.map { it.code } + slotConfigs.map { it.code }
        val defaultType = reminderSettings.resolvedDefaultType()
        val activeMeds = medications.filter { it.enabled || it.pausedOnDateIso != null }
        val scheduledCodes = mutableSetOf<String>()
        val firstCode = slotConfigs.firstOrNull()?.code
        val handledByDate = mutableMapOf<String, Map<String, Set<String>>>()

        // 同一个 PendingIntent 由 AlarmManager 原位替换。先排正点，避免提前提醒重排时先撤销正点闹钟。
        val enabledSlots = if (reminderSettings.masterEnabled) slotConfigs else emptyList()
        for (cfg in enabledSlots) {
            val type = cfg.effectiveReminderType(defaultType)
            if (type == SlotReminderType.OFF) continue
            val slotMeds = activeMeds.filter { cfg.code in it.slots || (it.slots.isEmpty() && cfg.code == firstCode) }
            if (slotMeds.isEmpty()) continue
            fun handled(date: String) = handledByDate.getOrPut(date) {
                val taken = storage.getTakenMedIds(date)
                val skipped = storage.getSkippedMedIds(date)
                (taken.keys + skipped.keys).associateWith { key -> taken[key].orEmpty() + skipped[key].orEmpty() }
            }[cfg.code].orEmpty()
            scheduledCodes.add(cfg.code)
            scheduleSlotAlarm(context, cfg, slotMeds, type, 0L, ::handled)
            val notices = cfg.noticeOffsetsMillis(type)
            for (offsetMillis in notices) {
                scheduleSlotAlarm(context, cfg, slotMeds, type, offsetMillis, ::handled)
            }
            if (!cfg.earlyReminderEnabled) cancel(context, getSlotRequestCode(cfg.code, true))
            if (!type.hasFinalNotice) cancel(context, getFinalNoticeRequestCode(cfg.code))
        }
        for (code in previouslyScheduled - scheduledCodes) {
            cancel(context, getSlotRequestCode(code, true))
            cancel(context, getSlotRequestCode(code, false))
            cancel(context, getFinalNoticeRequestCode(code))
            cancel(context, getSnoozeRequestCode(code))
        }
        storage.saveScheduledSlotCodes(scheduledCodes)
        ReminderDelivery.sync(context, storage, slotConfigs, medications, reminderSettings)
    }

    /**
     * 计算某时段的下一次触发时间戳（纯函数，便于单元测试）
     */
    fun computeNextTriggerMillis(
        hour: Int,
        minute: Int,
        isEarly: Boolean,
        nowMillis: Long = System.currentTimeMillis(),
        earlyMinutes: Int = EARLY_REMINDER_MINUTES
    ): Long {
        val calendar = Calendar.getInstance().apply {
            timeInMillis = nowMillis
            set(Calendar.HOUR_OF_DAY, hour)
            set(Calendar.MINUTE, minute)
            set(Calendar.SECOND, 0)
            set(Calendar.MILLISECOND, 0)
            if (isEarly) add(Calendar.MINUTE, -earlyMinutes)
            while (timeInMillis <= nowMillis) {
                add(Calendar.DAY_OF_YEAR, 1)
            }
        }
        return calendar.timeInMillis
    }

    /** 提前提醒按实际服药日期判断；当天暂停时直接排到次日。 */
    fun computeNextActiveTriggerMillis(
        hour: Int,
        minute: Int,
        isEarly: Boolean,
        medications: List<Medication>,
        nowMillis: Long = System.currentTimeMillis(),
        earlyMinutes: Int = EARLY_REMINDER_MINUTES,
        takenOn: (String) -> Set<String> = { emptySet() }
    ): Long = nextActiveTrigger(
        hour, minute, if (isEarly) earlyMinutes * 60_000L else 0L, medications, nowMillis, takenOn
    )

    internal fun nextActiveTrigger(
        hour: Int,
        minute: Int,
        offsetMillis: Long,
        medications: List<Medication>,
        nowMillis: Long = System.currentTimeMillis(),
        takenOn: (String) -> Set<String> = { emptySet() }
    ): Long {
        // 先找下一次服药，再减去偏移。午夜前的通知仍按次日的服药记录判断。
        var due = computeNextTriggerMillis(hour, minute, isEarly = false, nowMillis = nowMillis + offsetMillis)
        repeat(8) {
            val doseDate = doseDateIso(due, false, 0)
            val taken = takenOn(doseDate)
            if (medications.any { med -> med.id !in taken && med.isDueOn(doseDate) }) return due - offsetMillis
            due = Calendar.getInstance().apply {
                timeInMillis = due
                add(Calendar.DAY_OF_YEAR, 1)
            }.timeInMillis
        }
        return due - offsetMillis
    }

    fun doseDateIso(triggerMillis: Long, isEarly: Boolean, earlyMinutes: Int): String {
        val doseMillis = triggerMillis + if (isEarly) earlyMinutes * 60_000L else 0L
        return SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(doseMillis))
    }

    private fun scheduleSlotAlarm(
        context: Context,
        config: SlotConfig,
        meds: List<Medication>,
        reminderType: SlotReminderType,
        offsetMillis: Long,
        takenOn: (String) -> Set<String>
    ) {
        val isEarly = offsetMillis > 0L
        val requestCode = if (offsetMillis == FINAL_NOTICE_MILLIS) getFinalNoticeRequestCode(config.code)
            else getSlotRequestCode(config.code, isEarly)
        val triggerAtMillis = nextActiveTrigger(
            config.hour, config.minute, offsetMillis, meds, takenOn = takenOn
        )
        val dueAt = triggerAtMillis + offsetMillis
        val doseDate = doseDateIso(dueAt, false, 0)
        val taken = takenOn(doseDate)
        if (meds.none { it.id !in taken && it.isDueOn(doseDate) }) {
            cancel(context, requestCode)
            return
        }
        val intent = Intent(context, AlarmReceiver::class.java).apply {
            addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            putExtra("slot_code", config.code)
            putExtra("dose_date_iso", doseDate)
            putExtra("due_at", dueAt)
            putExtra("is_early_reminder", isEarly)
            putExtra("is_snooze", false)
            putExtra("request_code", requestCode)
        }

        val pendingIntent = PendingIntent.getBroadcast(
            context,
            requestCode,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        schedule(context, triggerAtMillis, pendingIntent, config.code, requestCode, reminderType, isEarly)
    }

    /**
     * 稍后提醒（贪睡）：默认 10 分钟后再次触发该时段提醒
     */
    internal fun scheduleSnooze(context: Context, plan: ReminderPlan) {
        val intent = Intent(context, AlarmReceiver::class.java).forDose(plan)
            .addFlags(Intent.FLAG_RECEIVER_FOREGROUND)
            .putExtra("is_snooze", true)
        val pending = PendingIntent.getBroadcast(
            context, getSnoozeRequestCode(plan.slot.code), intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
        schedule(
            context, System.currentTimeMillis() + DEFAULT_SNOOZE_MINUTES * 60_000L, pending,
            plan.slot.code, getSnoozeRequestCode(plan.slot.code), plan.type, isEarly = false
        )
    }

    internal fun usesAlarmClock(type: SlotReminderType, isEarly: Boolean): Boolean =
        !isEarly && type.hasFinalNotice

    private fun schedule(
        context: Context,
        trigger: Long,
        operation: PendingIntent,
        code: String,
        requestCode: Int,
        type: SlotReminderType,
        isEarly: Boolean
    ) {
        val manager = context.getSystemService(AlarmManager::class.java)
        val exact = Build.VERSION.SDK_INT < Build.VERSION_CODES.S || manager.canScheduleExactAlarms()
        if (exact && usesAlarmClock(type, isEarly)) {
            // 系统“下一次闹钟”只打开对应时段，不直接启动服药或写入打卡记录。
            val show = PendingIntent.getActivity(
                context, requestCode,
                Intent(context, MainActivity::class.java).apply {
                    action = "com.imm.yongyaotixing.VIEW_ALARM"
                    flags = Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
                    putExtra("slot_code", code)
                },
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            try {
                manager.setAlarmClock(AlarmManager.AlarmClockInfo(trigger, show), operation)
                ReminderTrace.scheduled(context, requestCode, trigger, "alarmClock")
                return
            } catch (failure: SecurityException) {
                Log.w("DoseAlarm", "Alarm clock denied, trying exact wakeup", failure)
            }
        }
        if (exact) {
            try {
                manager.setExactAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, operation)
                ReminderTrace.scheduled(context, requestCode, trigger, "exact")
                return
            } catch (failure: SecurityException) {
                // 权限可能在检查与注册之间被撤销。
                Log.w("DoseAlarm", "Exact alarm denied, using inexact wakeup", failure)
            }
        }
        manager.setAndAllowWhileIdle(AlarmManager.RTC_WAKEUP, trigger, operation)
        ReminderTrace.scheduled(context, requestCode, trigger, "inexact")
    }

    internal fun cancelSnooze(context: Context, code: String) = cancel(context, getSnoozeRequestCode(code))

    private fun cancel(context: Context, requestCode: Int) {
        val pending = PendingIntent.getBroadcast(
            context, requestCode, Intent(context, AlarmReceiver::class.java),
            PendingIntent.FLAG_NO_CREATE or PendingIntent.FLAG_IMMUTABLE
        ) ?: return
        context.getSystemService(AlarmManager::class.java).cancel(pending)
        pending.cancel()
        ReminderTrace.cancelled(context, requestCode)
    }

    fun refreshAllWidgets(context: Context) {
        runCatching { MedicationWidget.refreshAll(context.applicationContext) }
            .onFailure { Log.w("AlarmScheduler", "小部件更新失败", it) }
    }

    fun getSlotRequestCode(code: String, isEarly: Boolean): Int {
        val base = 6000 + (code.hashCode() and 0x3FFF) * 3
        return if (isEarly) base else base + 1
    }

    fun getSnoozeRequestCode(code: String): Int {
        return 6000 + (code.hashCode() and 0x3FFF) * 3 + 2
    }

    // 沿用原一分钟预告的身份，重排时直接替换旧闹钟。
    internal fun getFinalNoticeRequestCode(code: String): Int = 60_000 + (code.hashCode() and 0x3FFF)
}
