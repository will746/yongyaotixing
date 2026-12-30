package com.imm.yongyaotixing.data.model

import java.time.LocalDate
import java.time.YearMonth
import java.time.temporal.ChronoUnit

internal data class MedicationCalendar(
    val monthLogs: Map<Int, List<ReminderLog>>,
    val completedDays: Set<Int>,
    val passedDays: Long,
    val completedCount: Int
) {
    val completionRate: Int get() = if (passedDays == 0L) 0 else (completedCount * 100L / passedDays).toInt()
}

internal fun ReminderLog.isTakenRecord() =
    action == ReminderAction.TAKEN && (totalCount > 0 || medicationId.isNotBlank())

// 日志变化时才解析日期。翻月只读取该月的日期和截至当月的达标天数。
internal class MedicationHistory(logs: List<ReminderLog>, private val today: LocalDate) {
    private val byDate = mutableMapOf<LocalDate, MutableList<ReminderLog>>()
    private val firstDose: LocalDate?
    private val complete: List<LocalDate>

    init {
        for (log in logs) {
            if (!log.isTakenRecord()) continue
            val date = runCatching { LocalDate.parse(log.resolvedDateIso()) }.getOrNull() ?: continue
            if (date <= today) byDate.getOrPut(date) { mutableListOf() }.add(log)
        }
        firstDose = byDate.keys.minOrNull()
        complete = byDate.filterValues { day -> day.all { it.dayComplete == true } }.keys.sorted()
    }

    fun calendar(month: YearMonth): MedicationCalendar {
        val end = minOf(today, month.atEndOfMonth())
        val start = firstDose
        if (start == null || start > end || month.atDay(1) > today) {
            return MedicationCalendar(emptyMap(), emptySet(), 0L, 0)
        }
        val monthLogs = mutableMapOf<Int, List<ReminderLog>>()
        val completedDays = mutableSetOf<Int>()
        for (day in 1..end.dayOfMonth) {
            val date = month.atDay(day)
            monthLogs[day] = byDate[date] ?: continue
            if (complete.binarySearch(date) >= 0) completedDays.add(day)
        }
        // 三项统计使用同一时段：首次实际服药日到今天，翻看往月时截至该月末。
        val index = complete.binarySearch(end)
        return MedicationCalendar(
            monthLogs = monthLogs,
            completedDays = completedDays,
            passedDays = ChronoUnit.DAYS.between(start, end) + 1,
            completedCount = if (index >= 0) index + 1 else -index - 1
        )
    }
}
