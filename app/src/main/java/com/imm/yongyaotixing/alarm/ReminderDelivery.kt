package com.imm.yongyaotixing.alarm

import android.app.KeyguardManager
import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.media.AudioAttributes
import android.media.RingtoneManager
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import com.imm.yongyaotixing.MainActivity
import com.imm.yongyaotixing.R
import com.imm.yongyaotixing.data.model.DoseKey
import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.ReminderSettings
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.data.model.SlotReminderType
import com.imm.yongyaotixing.data.repository.LocalStorage
import com.imm.yongyaotixing.ui.alarm.AlarmActivity
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId

internal fun Intent.forDose(plan: ReminderPlan) = apply {
    putExtra("slot_code", plan.slot.code)
    putExtra("dose_date_iso", plan.date.toString())
    putExtra("due_at", plan.dueAt)
}

// 仅携带本次提醒的标识，用于收起面板或停止响铃，不传入服药指令。
internal fun Context.openReminderAppIntent(plan: ReminderPlan) =
    Intent(this, MainActivity::class.java).apply {
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        putExtra("slot_code", plan.slot.code)
        putExtra("due_at", plan.dueAt)
    }

// 「去吃药」唯一操作按钮专属跳转：携带 ACTION_TAKE_MEDICATION 直达对应服药时段（不自动打卡）。
internal fun Context.openTakeMedicationIntent(plan: ReminderPlan) =
    Intent(this, MainActivity::class.java).apply {
        action = ReminderDelivery.ACTION_TAKE_MEDICATION
        flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
        putExtra("slot_code", plan.slot.code)
        putExtra("due_at", plan.dueAt)
    }

/** 所有入口共用一次提醒的状态。关闭倒计时不取消正点闹钟，关闭正点提醒不修改服药进度。 */
internal object ReminderDelivery {
    val fullScreenKey = MutableStateFlow<String?>(null)
    private val collapseCountdown = MutableSharedFlow<Long>(extraBufferCapacity = 1)
    val countdownCollapses: kotlinx.coroutines.flow.SharedFlow<Long> = collapseCountdown
    private val dismissEvents = MutableSharedFlow<String>(extraBufferCapacity = 4)
    val dismissedSlots: kotlinx.coroutines.flow.SharedFlow<String> = dismissEvents
    val guidedDose = MutableStateFlow<DoseKey?>(null)
    const val ACTION_TAKE_MEDICATION = "com.imm.yongyaotixing.TAKE_MEDICATION"
    const val HIDE_COUNTDOWN = "com.imm.yongyaotixing.HIDE_COUNTDOWN"
    const val SNOOZE = "com.imm.yongyaotixing.SNOOZE"
    private const val ALARM = "medication_alarm_high_priority"
    private const val FINAL_NOTICE = "medication_upcoming_notice"
    private const val COUNTDOWN = "medication_countdown_island"
    private const val FLAGS = PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
    private fun prefs(context: Context) = context.getSharedPreferences("dose_reminders", Context.MODE_PRIVATE)
    private fun manager(context: Context) = context.getSystemService(NotificationManager::class.java)
    fun notificationId(plan: ReminderPlan) = AlarmScheduler.getSlotRequestCode(plan.slot.code, false)

    fun resolve(storage: LocalStorage, intent: Intent): ReminderPlan? {
        val slots = storage.getSlotConfigs()
        val slot = slots.find { it.code == intent.getStringExtra("slot_code") } ?: return null
        val today = LocalDate.now()
        val date = runCatching { LocalDate.parse(intent.getStringExtra("dose_date_iso") ?: today.toString()) }
            .getOrNull() ?: return null
        if (date != today && date != today.plusDays(1)) return null
        val dateIso = date.toString()
        val taken = storage.getTakenMedIds(dateIso)[slot.code].orEmpty()
        val skipped = storage.getSkippedMedIds(dateIso)[slot.code].orEmpty()
        val plan = ReminderPlan.resolve(
            slot, date, slots.firstOrNull()?.code, storage.getMedications(), storage.getReminderSettings(), taken,
            skipped = skipped
        ) ?: return null
        return plan.takeIf { it.dueAt == intent.getLongExtra("due_at", it.dueAt) }
    }

    // 在提前窗口内新建、编辑、重启或刚授予悬浮权限时，从真实剩余时间接续。
    @Synchronized
    fun sync(
        context: Context, storage: LocalStorage, slots: List<SlotConfig>,
        medications: List<Medication>, settings: ReminderSettings
    ) {
        if (!settings.masterEnabled) {
            clearAll(context, slots)
            return
        }
        val now = System.currentTimeMillis()
        val zone = ZoneId.systemDefault()
        val today = Instant.ofEpochMilli(now).atZone(zone).toLocalDate()
        val store = prefs(context)
        val activeCode = store.getString("code", null)
        val activeAt = store.getLong("due", 0L)
        val activeSlot = slots.find { it.code == activeCode }
        fun plan(slot: SlotConfig, date: LocalDate): ReminderPlan? {
            val dateIso = date.toString()
            return ReminderPlan.resolve(
                slot, date, slots.firstOrNull()?.code, medications, settings,
                storage.getTakenMedIds(dateIso)[slot.code].orEmpty(), zone,
                storage.getSkippedMedIds(dateIso)[slot.code].orEmpty()
            )
        }
        if (activeCode != null) {
            val date = Instant.ofEpochMilli(activeAt).atZone(zone).toLocalDate()
            val active = activeSlot?.let { plan(it, date) }
            if (active == null || active.dueAt != activeAt || date < today ||
                (now < activeAt && !active.inCountdown(now) && !active.inFinalNoticeWindow(now)) ||
                active.type.name != store.getString("type", null)
            ) {
                clear(context, activeCode, activeAt)
            } else if (now >= activeAt && store.getBoolean("early", false)) {
                deliver(context, active)
            }
        }
        for (slot in slots) {
            val type = slot.effectiveReminderType(settings.resolvedDefaultType())
            val leadMillis = slot.noticeOffsetsMillis(type).firstOrNull() ?: continue
            val time = today.atTime(slot.hour, slot.minute).atZone(zone)
            val next = if (time.toInstant().toEpochMilli() <= now) time.plusDays(1) else time
            if (next.toInstant().toEpochMilli() - now > leadMillis) continue
            val early = plan(slot, next.toLocalDate()) ?: continue
            if (early.inCountdown(now) || early.inFinalNoticeWindow(now)) deliver(context, early)
        }
    }

    // 胶囊计时与系统广播都可能先到，切换文案时只更新一次原通知。
    @Synchronized
    fun refreshNotice(context: Context, plan: ReminderPlan) {
        val now = System.currentTimeMillis()
        if (now >= plan.dueAt || !isActive(context, plan.slot.code, plan.dueAt, early = true)) return
        val store = prefs(context)
        val finalNotice = plan.inFinalNoticeWindow(now)
        if (store.getBoolean("finalNotice", false) == finalNotice) return
        store.edit().putBoolean("finalNotice", finalNotice).apply()
        post(context, plan, early = true)
    }

    @Synchronized
    fun deliver(context: Context, plan: ReminderPlan, snooze: Boolean = false) {
        val now = System.currentTimeMillis()
        val early = now < plan.dueAt
        val store = prefs(context)
        val code = plan.slot.code
        val finalNotice = plan.inFinalNoticeWindow(now)
        val hidden = store.getString("hidden", null)
        // 关闭或未启用倒计时也能收到最后 10 秒的通知，不重新拉起悬浮球。
        val noticeOnly = finalNotice && (!plan.inCountdown(now) || hidden == plan.key)
        if (noticeOnly) {
            if (snooze || store.getString("hiddenFinalNotice", null) == plan.key) return
        } else if (!plan.shouldDeliver(now, hidden, store.getLong("rang_$code", 0L), snooze)) return
        val overlay = !noticeOnly && Settings.canDrawOverlays(context)
        if (early) {
            if (store.getLong("due", 0L) == plan.dueAt && store.getString("code", null) == code &&
                store.getBoolean("overlay", false) == overlay &&
                store.getInt("lead", -1) == plan.slot.resolvedEarlyMinutes() &&
                (!overlay || FloatingReminderService.runningKey == plan.key)) {
                // 只更新原通知，不重建用户正在拖动或已经展开的悬浮窗。
                refreshNotice(context, plan)
                return
            }
        }
        val previous = store.getString("code", null)
        // 稍后提醒不能覆盖下一时段的倒计时或正点提醒。
        if (snooze && previous != null && previous != code) return
        if (previous != null && (previous != code || store.getLong("due", 0L) != plan.dueAt)) {
            clear(context, previous)
        }
        store.edit().putString("code", code).putLong("due", plan.dueAt)
            .putString("type", plan.type.name).putBoolean("early", early)
            .putBoolean("minimized", false)
            .putBoolean("overlay", overlay).putBoolean("finalNotice", finalNotice)
            .putInt("lead", plan.slot.resolvedEarlyMinutes())
            .apply { if (!early) putLong("rang_$code", plan.dueAt) }.apply()

        val nm = manager(context)
        val wantsFullScreen = !early && plan.type == SlotReminderType.FULL_SCREEN
        val canFullScreenIntent = Build.VERSION.SDK_INT < 34 || nm.canUseFullScreenIntent()
        val fullNotification = wantsFullScreen && canFullScreenIntent
        val unlocked = context.getSystemService(PowerManager::class.java).isInteractive &&
            !context.getSystemService(KeyguardManager::class.java).isKeyguardLocked
        val showOverlay = overlay && (!wantsFullScreen || unlocked)
        val service = Intent(context, FloatingReminderService::class.java).forDose(plan)
            .putExtra("early", early).putExtra("full", wantsFullScreen)
        val shown = if (showOverlay) {
            runCatching { ContextCompat.startForegroundService(context, service) }
                .onFailure { ReminderTrace.record(context, "service failed ${it.javaClass.simpleName}") }
                .getOrNull() != null
        } else {
            context.stopService(service)
            false
        }
        if (!shown) {
            // 锁屏全屏意图需要新的投递，先清理同一 ID 的预告，避免被当成静默更新。
            if (wantsFullScreen) nm.cancel(notificationId(plan))
            post(context, plan, early, fullNotification)
            if (wantsFullScreen && unlocked && MainActivity.isVisible) {
                runCatching {
                    context.startActivity(Intent(context, AlarmActivity::class.java).forDose(plan)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP))
                }
            }
        }
    }

    fun isActive(context: Context, code: String, dueAt: Long, early: Boolean): Boolean {
        val store = prefs(context)
        return store.getString("code", null) == code && store.getLong("due", 0L) == dueAt &&
            store.getBoolean("early", false) == early
    }

    /** 打开 App 只处理匹配的提醒，提前打开不影响倒计时或正点闹钟。 */
    @Synchronized
    fun onAppOpened(context: Context, code: String, dueAt: Long) {
        when {
            isActive(context, code, dueAt, early = true) -> collapseCountdown.tryEmit(dueAt)
            isActive(context, code, dueAt, early = false) -> clear(context, code, dueAt)
        }
    }

    fun isMinimized(context: Context) = prefs(context).getBoolean("minimized", false)

    // 收起正点提醒时停止持续响铃，保留同一次提醒。重投服务也不能重新响铃或展开。
    @Synchronized
    fun collapseToPill(context: Context, plan: ReminderPlan) {
        if (!isActive(context, plan.slot.code, plan.dueAt, false) || isMinimized(context)) return
        prefs(context).edit().putBoolean("minimized", true).apply()
        manager(context).cancel(notificationId(plan))
        val started = Settings.canDrawOverlays(context) && runCatching {
            val service = Intent(context, FloatingReminderService::class.java).forDose(plan)
            ContextCompat.startForegroundService(context, service)
        }.onFailure {
            ReminderTrace.record(context, "collapse failed ${it.javaClass.simpleName}")
        }.getOrNull() != null
        if (!started) clear(context, plan.slot.code, plan.dueAt)
    }

    @Synchronized
    fun dismiss(context: Context, plan: ReminderPlan, early: Boolean): Boolean {
        if (!isActive(context, plan.slot.code, plan.dueAt, early)) return false
        if (early) {
            val edit = prefs(context).edit().putString("hidden", plan.key)
            if (plan.inFinalNoticeWindow(System.currentTimeMillis())) edit.putString("hiddenFinalNotice", plan.key)
            edit.apply()
        }
        clear(context, plan.slot.code, plan.dueAt)
        return true
    }

    @Synchronized
    fun clear(context: Context, code: String, dueAt: Long = 0L) {
        val store = prefs(context)
        val matchesActive = store.getString("code", null) == code &&
            (dueAt == 0L || store.getLong("due", 0L) == dueAt)
        val runningKey = FloatingReminderService.runningKey
        val matchesRunning = runningKey != null &&
            (runningKey == "$code@$dueAt" || (dueAt == 0L && runningKey.startsWith("$code@")))
        if (matchesActive) {
            store.edit().remove("code").remove("due").apply()
        }
        if (matchesActive || matchesRunning) {
            context.stopService(Intent(context, FloatingReminderService::class.java))
            dismissEvents.tryEmit(code)
        }
        manager(context).cancel(AlarmScheduler.getSlotRequestCode(code, true))
        manager(context).cancel(AlarmScheduler.getSlotRequestCode(code, false))
        manager(context).cancel(AlarmScheduler.getFinalNoticeRequestCode(code))
    }

    @Synchronized
    internal fun clearAll(context: Context, slots: List<SlotConfig>) {
        val store = prefs(context)
        val activeCode = store.getString("code", null)
        store.edit().remove("code").remove("due").apply()
        context.stopService(Intent(context, FloatingReminderService::class.java))
        val targetCodes = buildSet {
            activeCode?.let(::add)
            slots.forEach { add(it.code) }
        }
        val nm = manager(context)
        for (code in targetCodes) {
            dismissEvents.tryEmit(code)
            nm.cancel(AlarmScheduler.getSlotRequestCode(code, true))
            nm.cancel(AlarmScheduler.getSlotRequestCode(code, false))
            nm.cancel(AlarmScheduler.getFinalNoticeRequestCode(code))
        }
    }

    fun notification(context: Context, plan: ReminderPlan, early: Boolean, full: Boolean = false): Notification {
        val quiet = !early && isMinimized(context)
        val audible = !early && !quiet && plan.type != SlotReminderType.OFF
        val now = System.currentTimeMillis()
        val upcoming = early && plan.inFinalNoticeWindow(now)
        val channel = when {
            audible -> ALARM
            upcoming -> FINAL_NOTICE
            else -> COUNTDOWN
        }
        val nm = manager(context)
        if (nm.getNotificationChannel(channel) == null) {
            nm.createNotificationChannel(NotificationChannel(
                channel,
                when (channel) {
                    ALARM -> "用药闹钟"
                    FINAL_NOTICE -> "临近用药提醒"
                    else -> "用药倒计时与超级岛"
                },
                if (audible || upcoming) NotificationManager.IMPORTANCE_HIGH else NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                enableVibration(audible)
                if (audible) {
                    val audio = AudioAttributes.Builder().setUsage(AudioAttributes.USAGE_ALARM).build()
                    setSound(RingtoneManager.getDefaultUri(RingtoneManager.TYPE_ALARM), audio)
                } else if (!upcoming) {
                    setSound(null, null)
                    setShowBadge(false)
                }
            })
        }
        val id = notificationId(plan)
        val open = context.openReminderAppIntent(plan)
        val takeMedPendingIntent = PendingIntent.getActivity(
            context, id + 100_000, context.openTakeMedicationIntent(plan), FLAGS
        )
        val timeLabel = plan.slot.formattedTime().removePrefix("0")
        val isCountdown = early && plan.dueAt > now
        val message = plan.noticeMessage(now)
        val builder = NotificationCompat.Builder(context, channel)
            .setSmallIcon(R.drawable.ic_medication)
            .setForegroundServiceBehavior(NotificationCompat.FOREGROUND_SERVICE_IMMEDIATE)
            .setContentTitle(if (isCountdown) "吃药提醒 · $timeLabel" else "该吃药啦 · $timeLabel")
            .setContentText(message)
            .setStyle(NotificationCompat.BigTextStyle().bigText(message))
            .setWhen(plan.dueAt)
            .setShowWhen(true)
            .setUsesChronometer(isCountdown)
            .setChronometerCountDown(isCountdown)
            .setContentIntent(PendingIntent.getActivity(context, id, open, FLAGS))
            .addAction(
                NotificationCompat.Action.Builder(
                    R.drawable.ic_medication,
                    HyperOsIslandHelper.ACTION_TAKE_MED_LABEL,
                    takeMedPendingIntent
                ).build()
            )
            .setOngoing(early || quiet)
            .setAutoCancel(!early && !quiet)
            // 最后 10 秒更新同一条通知，允许再次弹出，但不提前启动持续闹铃。
            .setOnlyAlertOnce(!audible && !upcoming)
        HyperOsIslandHelper.attachToNotification(
            context = context,
            builder = builder,
            plan = plan,
            early = early,
            nowMillis = now,
            upcoming = upcoming,
            quiet = quiet,
            takeMedPendingIntent = takeMedPendingIntent
        )
        if (upcoming) builder.setCategory(NotificationCompat.CATEGORY_REMINDER).setPriority(NotificationCompat.PRIORITY_HIGH)
        if (audible) builder.setCategory(NotificationCompat.CATEGORY_ALARM).setPriority(NotificationCompat.PRIORITY_MAX)
        if (quiet) builder.setSilent(true)
        if (full && !quiet) {
            val screen = Intent(context, AlarmActivity::class.java).forDose(plan).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
            }
            builder.setFullScreenIntent(PendingIntent.getActivity(context, id, screen, FLAGS), true)
        }
        return builder.build().apply {
            if (audible) flags = flags or Notification.FLAG_INSISTENT
        }
    }

    fun post(context: Context, plan: ReminderPlan, early: Boolean, full: Boolean = false) {
        val nm = manager(context)
        val id = notificationId(plan)
        if (!nm.areNotificationsEnabled()) {
            ReminderTrace.record(context, "notifications disabled #$id")
            return
        }
        try {
            nm.notify(id, notification(context, plan, early, full))
            ReminderTrace.record(context, "notification #$id full=$full")
        } catch (failure: SecurityException) {
            ReminderTrace.record(context, "notification denied #$id")
        }
    }
}
