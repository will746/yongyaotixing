package com.imm.yongyaotixing.alarm

import android.app.AlarmManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import com.imm.yongyaotixing.data.repository.LocalStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

class BootReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val action = intent.action ?: return
        val shouldReschedule = action == Intent.ACTION_BOOT_COMPLETED ||
            action == "android.intent.action.QUICKBOOT_POWERON" ||
            action == Intent.ACTION_MY_PACKAGE_REPLACED ||
            action == Intent.ACTION_TIME_CHANGED ||
            action == AlarmManager.ACTION_SCHEDULE_EXACT_ALARM_PERMISSION_STATE_CHANGED ||
            action == Intent.ACTION_TIMEZONE_CHANGED

        if (!shouldReschedule) return
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                val storage = LocalStorage(context)
                ReminderTrace.record(context, "reschedule ${action.substringAfterLast('.')}")
                AlarmScheduler.scheduleAll(
                    context = context,
                    medications = storage.getMedications(),
                    slotConfigs = storage.getSlotConfigs(),
                    reminderSettings = storage.getReminderSettings()
                )
                AlarmScheduler.refreshAllWidgets(context)
            } finally {
                pending.finish()
            }
        }
    }
}
