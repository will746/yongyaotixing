package com.imm.yongyaotixing.alarm

import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.ReminderSettings
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.data.model.SlotReminderType
import com.imm.yongyaotixing.data.model.TakingProgress
import java.time.LocalDate
import java.time.ZoneId

internal val SlotReminderType.hasFinalNotice: Boolean
    get() = this == SlotReminderType.FULL_SCREEN || this == SlotReminderType.ALARM

internal const val FINAL_NOTICE_SECONDS = 10
internal const val FINAL_NOTICE_MILLIS = FINAL_NOTICE_SECONDS * 1_000L
private val SlotConfig.countdownLeadMillis get() = resolvedEarlyMinutes() * 60_000L

/** 第一条与悬浮球共用时段的提前量，响铃前的预告始终独立排程。 */
internal fun SlotConfig.noticeOffsetsMillis(type: SlotReminderType): List<Long> = buildList {
    if (type == SlotReminderType.OFF) return@buildList
    if (earlyReminderEnabled) add(countdownLeadMillis)
    if (type.hasFinalNotice) add(FINAL_NOTICE_MILLIS)
}

/** 一次提醒用时段和计划时刻标识；提前提醒与正点闹钟共享同一个截止时间。 */
internal data class ReminderPlan(
    val slot: SlotConfig,
    val date: LocalDate,
    val dueAt: Long,
    val type: SlotReminderType,
    val count: Int
) {
    val key get() = "${slot.code}@$dueAt"
    val leadMillis get() = slot.countdownLeadMillis

    fun remainingSeconds(now: Long): Int =
        ((dueAt - now).coerceAtLeast(0L) + 999L).div(1000L).toInt()

    fun inCountdown(now: Long) = slot.earlyReminderEnabled && now >= dueAt - leadMillis && now < dueAt

    fun inFinalNoticeWindow(now: Long) = type.hasFinalNotice && now in (dueAt - FINAL_NOTICE_MILLIS) until dueAt

    fun noticeMessage(now: Long): String? {
        val time = slot.formattedTime().removePrefix("0")
        return when {
            now >= dueAt -> "您设置的 $time 用药时间到了，该吃药啦～"
            inFinalNoticeWindow(now) -> "马上就到 $time 啦，记得按时吃药哦～"
            inCountdown(now) -> "您设置了 $time 的吃药提醒，该准备吃药了哦～"
            else -> null
        }
    }

    fun canStartTaking(now: Long) = now >= dueAt || inCountdown(now)

    /** 隐藏提前提醒只影响这一项倒计时。系统闹钟与胶囊同时到点时仅响一次。 */
    fun shouldDeliver(now: Long, hiddenKey: String?, lastAlertAt: Long, snooze: Boolean): Boolean =
        if (now < dueAt) !snooze && inCountdown(now) && hiddenKey != key
        else snooze || lastAlertAt != dueAt

    companion object {
        fun dueTime(slot: SlotConfig, date: LocalDate, zone: ZoneId = ZoneId.systemDefault()): Long =
            date.atTime(slot.hour, slot.minute).atZone(zone).toInstant().toEpochMilli()

        fun resolve(
            slot: SlotConfig,
            date: LocalDate,
            firstCode: String?,
            medications: List<Medication>,
            settings: ReminderSettings,
            taken: Set<String>,
            zone: ZoneId = ZoneId.systemDefault(),
            skipped: Set<String> = emptySet()
        ): ReminderPlan? {
            val type = slot.effectiveReminderType(settings.resolvedDefaultType())
            if (!settings.masterEnabled || type == SlotReminderType.OFF) return null
            val queue = TakingProgress.queueForSlot(medications, slot.code, firstCode, date.toString())
            val progress = TakingProgress(taken = taken, skipped = skipped)
            val count = queue.count { progress.isPending(it) }
            if (count == 0) return null
            val due = dueTime(slot, date, zone)
            return ReminderPlan(slot, date, due, type, count)
        }
    }
}

internal fun countdownText(seconds: Int): String =
    "${(seconds / 60).toString().padStart(2, '0')}:${(seconds % 60).toString().padStart(2, '0')}"
