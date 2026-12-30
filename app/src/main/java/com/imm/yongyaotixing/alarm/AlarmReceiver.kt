package com.imm.yongyaotixing.alarm

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.imm.yongyaotixing.data.repository.LocalStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class AlarmReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val code = intent.getStringExtra("slot_code") ?: return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val timer = intent.getBooleanExtra("timer_fallback", false)
                val snooze = intent.getBooleanExtra("is_snooze", false)
                val early = intent.getBooleanExtra("is_early_reminder", false)
                val id = if (snooze) AlarmScheduler.getSnoozeRequestCode(code)
                    else intent.getIntExtra("request_code",
                        AlarmScheduler.getSlotRequestCode(code, early || intent.action == ReminderDelivery.HIDE_COUNTDOWN))
                val finalNotice = early && id == AlarmScheduler.getFinalNoticeRequestCode(code)
                val action = intent.action
                if (action != null || timer) {
                    ReminderTrace.record(context, "received ${action?.substringAfterLast('.') ?: "timer"} #$id")
                } else {
                    ReminderTrace.received(context, id, when {
                        snooze -> "snooze"
                        finalNotice -> "finalNotice"
                        early -> "early"
                        else -> "due"
                    })
                }
                val storage = LocalStorage(context)
                val plan = ReminderDelivery.resolve(storage, intent)
                if (plan != null && intent.action == ReminderDelivery.HIDE_COUNTDOWN) {
                    ReminderDelivery.dismiss(context, plan, early = true)
                    return@launch
                }
                if (plan != null && intent.action == ReminderDelivery.SNOOZE) {
                    if (ReminderDelivery.dismiss(context, plan, early = false)) {
                        AlarmScheduler.scheduleSnooze(context, plan)
                    }
                    return@launch
                }
                val now = System.currentTimeMillis()
                if (plan == null) {
                    ReminderTrace.record(context, "inactive #$id")
                    ReminderDelivery.clear(context, code, intent.getLongExtra("due_at", 0L))
                } else if (now >= plan.dueAt) {
                    ReminderDelivery.deliver(context, plan, snooze)
                } else if (finalNotice && plan.inFinalNoticeWindow(now)) {
                    // 先更新已有通知，不等全部时段重排。未开启倒计时时直接发预告。
                    if (plan.inCountdown(now)) ReminderDelivery.refreshNotice(context, plan)
                    else ReminderDelivery.deliver(context, plan)
                }
                // 悬浮球由 scheduleAll 中的 sync 统一启动，避免同一个窗口启动两遍。
                // 计时器和系统闹钟可能同时到达，只由系统广播续排。
                if (!timer) {
                    AlarmScheduler.scheduleAll(
                        context, storage.getMedications(), storage.getSlotConfigs(), storage.getReminderSettings()
                    )
                    AlarmScheduler.refreshAllWidgets(context)
                }
            } finally {
                pending.finish()
            }
        }
    }
}
