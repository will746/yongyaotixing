package com.imm.yongyaotixing.data.model

import java.time.LocalDate

data class DiscomfortStreak(
    val dates: List<String> = emptyList(),
    val lastPromptedDateIso: String? = null
) {
    val consecutiveDays: Int get() = dates.size
    val lastDateIso: String? get() = dates.lastOrNull()
}

data class DiscomfortPausePrompt(
    val medication: Medication,
    val consecutiveDays: Int
)

object DiscomfortStreakPolicy {
    const val PROMPT_THRESHOLD_DAYS = 3

    /**
     * 记录指定日期的一次「不需要服」：
     * - 同日多次点击保持幂等（不重复累加天数）；
     * - 与上次记录日期相连（次日）则追加连续天数；
     * - 中断超过 1 天或无记录则清空旧记录并从当天重新计数。
     */
    fun recordSkipDay(previous: DiscomfortStreak?, dateIso: String): DiscomfortStreak {
        val today = LocalDate.parse(dateIso)
        val cleanPrev = previous?.dates.orEmpty()
            .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
            .distinct()
            .sorted()
        val last = cleanPrev.lastOrNull()
        val nextDates = when {
            last == null -> listOf(dateIso)
            last == today -> cleanPrev.map { it.toString() }
            last.plusDays(1) == today -> (cleanPrev + today).map { it.toString() }
            else -> listOf(dateIso)
        }
        val keepPrompted = if (last == today || (last != null && last.plusDays(1) == today)) {
            previous?.lastPromptedDateIso
        } else null
        return DiscomfortStreak(dates = nextDates, lastPromptedDateIso = keepPrompted)
    }

    /** 撤销当天所有「不需要服」时，仅回退当天记录；若已空则返回 null 彻底清空。 */
    fun unrecordSkipDay(previous: DiscomfortStreak?, dateIso: String): DiscomfortStreak? {
        if (previous == null) return null
        val remaining = previous.dates.filterNot { it == dateIso }
        return if (remaining.isEmpty()) null else previous.copy(dates = remaining)
    }

    /** 清理已中断（距上次跳过已间隔超过 1 天）或药品已删除的记录。 */
    fun pruneBroken(
        streaks: Map<String, DiscomfortStreak>,
        todayIso: String,
        validMedIds: Set<String>
    ): Map<String, DiscomfortStreak> {
        val today = LocalDate.parse(todayIso)
        return buildMap {
            for ((medId, streak) in streaks) {
                if (medId !in validMedIds) continue
                val parsed = streak.dates
                    .mapNotNull { runCatching { LocalDate.parse(it) }.getOrNull() }
                    .distinct()
                    .sorted()
                val last = parsed.lastOrNull() ?: continue
                if (!last.plusDays(1).isBefore(today) && !last.isAfter(today)) {
                    put(medId, streak.copy(dates = parsed.map { it.toString() }))
                }
            }
        }
    }

    /**
     * 连续记录满 3 天及以上后，在第 4 天（即最后记录日的次日）服药时弹出停用引导；
     * 同一天内已提示过不再重复打扰。
     */
    fun shouldPromptOnTaking(streak: DiscomfortStreak?, todayIso: String): Boolean {
        if (streak == null || streak.consecutiveDays < PROMPT_THRESHOLD_DAYS) return false
        if (streak.lastPromptedDateIso == todayIso) return false
        val last = streak.lastDateIso?.let { runCatching { LocalDate.parse(it) }.getOrNull() } ?: return false
        val today = LocalDate.parse(todayIso)
        return last.plusDays(1) == today
    }

    fun markPrompted(streak: DiscomfortStreak, todayIso: String): DiscomfortStreak =
        streak.copy(lastPromptedDateIso = todayIso)
}
