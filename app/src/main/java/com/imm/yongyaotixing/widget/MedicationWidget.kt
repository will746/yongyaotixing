package com.imm.yongyaotixing.widget

import android.app.AlarmManager
import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.Bundle
import android.util.Log
import android.view.View
import android.widget.RemoteViews
import com.imm.yongyaotixing.MainActivity
import com.imm.yongyaotixing.R
import com.imm.yongyaotixing.data.model.DailyChecklist
import com.imm.yongyaotixing.data.repository.LocalStorage
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import java.time.LocalDate
import java.time.ZoneId

class MedicationWidget : AppWidgetProvider() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == DAY_CHANGED) refreshAsync(context)
        else super.onReceive(context, intent)
    }

    override fun onUpdate(context: Context, manager: AppWidgetManager, ids: IntArray) {
        refreshAsync(context)
    }

    override fun onAppWidgetOptionsChanged(
        context: Context,
        manager: AppWidgetManager,
        appWidgetId: Int,
        newOptions: Bundle
    ) {
        refreshAsync(context)
    }

    private fun refreshAsync(context: Context) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                refreshAll(context.applicationContext)
            } catch (e: Exception) {
                Log.w(TAG, "小部件更新失败", e)
            } finally {
                pending.finish()
            }
        }
    }

    override fun onDisabled(context: Context) {
        context.getSystemService(AlarmManager::class.java)?.cancel(dayChangeIntent(context))
    }

    companion object {
        private const val TAG = "MedicationWidget"
        private const val DAY_CHANGED = "com.imm.yongyaotixing.WIDGET_DAY_CHANGED"

        private fun dayChangeIntent(context: Context): PendingIntent =
            PendingIntent.getBroadcast(
                context, 0, Intent(context, MedicationWidget::class.java).setAction(DAY_CHANGED),
                PendingIntent.FLAG_IMMUTABLE
            )

        /** 各刷新入口在 IO 线程串行读取最新记录，避免较早的快照覆盖撤销或确认。 */
        @Synchronized
        internal fun refreshAll(context: Context) {
            val manager = AppWidgetManager.getInstance(context)
            val ids = manager.getAppWidgetIds(ComponentName(context, MedicationWidget::class.java))
            if (ids.isEmpty()) return

            val storage = LocalStorage(context)
            val date = storage.todayKey()
            val schedule = WidgetSchedule.from(
                DailyChecklist(date, storage.getSlotConfigs(), storage.getMedications(), storage.getDoseProgress(date))
            )
            val openApp = PendingIntent.getActivity(
                context, 0, Intent(context, MainActivity::class.java),
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
            )
            val empty = schedule.slots.isEmpty()
            ids.forEach { id ->
                val width = manager.getAppWidgetOptions(id).getInt(AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH)
                val compact = schedule.slots.size == 4 || width in 1..309
                val views = RemoteViews(context.packageName, R.layout.widget_medication)
                views.setOnClickPendingIntent(R.id.widget_root, openApp)
                views.removeAllViews(R.id.widget_slots)
                views.setViewVisibility(R.id.widget_slots, if (empty) View.GONE else View.VISIBLE)
                views.setViewVisibility(R.id.widget_empty, if (empty) View.VISIBLE else View.GONE)
                if (empty) views.setTextViewText(R.id.widget_empty, context.getString(R.string.widget_empty))
                schedule.slots.forEach { slot ->
                    views.addView(R.id.widget_slots, slotViews(context, slot, compact))
                }
                if (schedule.extraCount > 0) {
                    views.setTextViewText(R.id.widget_more, context.getString(R.string.widget_more, schedule.extraCount))
                    views.setContentDescription(R.id.widget_more, context.getString(R.string.widget_more_label, schedule.extraCount))
                }
                views.setViewVisibility(R.id.widget_more, if (schedule.extraCount > 0) View.VISIBLE else View.GONE)
                manager.updateAppWidget(id, views)
            }

            // 即使关闭了服药提醒也需要换日。非唤醒、非精确闹钟，不发通知或响铃。
            val midnight = LocalDate.parse(date).plusDays(1).atStartOfDay(ZoneId.systemDefault())
            context.getSystemService(AlarmManager::class.java)?.set(
                AlarmManager.RTC, midnight.toInstant().toEpochMilli(), dayChangeIntent(context)
            )
        }

        private fun slotViews(context: Context, slot: WidgetSlot, compact: Boolean): RemoteViews {
            val layout = if (slot.done) R.layout.widget_slot_done else R.layout.widget_slot_pending
            return RemoteViews(context.packageName, layout).apply {
                setTextViewText(R.id.widget_time, slot.time)
                setTextViewText(R.id.widget_time_small, slot.time)
                setViewVisibility(R.id.widget_time, if (compact) View.GONE else View.VISIBLE)
                setViewVisibility(R.id.widget_time_small, if (compact) View.VISIBLE else View.GONE)
                setViewVisibility(R.id.widget_icon, if (compact) View.GONE else View.VISIBLE)
                setViewVisibility(R.id.widget_icon_small, if (compact) View.VISIBLE else View.GONE)
                val icon = when {
                    slot.done -> R.drawable.ic_slot_sun
                    slot.partial -> R.drawable.ic_slot_sun_partial
                    else -> R.drawable.widget_pill
                }
                setImageViewResource(R.id.widget_icon, icon)
                setImageViewResource(R.id.widget_icon_small, icon)
                val state = when {
                    slot.done -> context.getString(R.string.widget_done)
                    slot.partial -> context.getString(R.string.widget_partial)
                    else -> context.getString(R.string.widget_pending)
                }
                setContentDescription(R.id.widget_slot_root, "${slot.time} $state")
            }
        }
    }
}
