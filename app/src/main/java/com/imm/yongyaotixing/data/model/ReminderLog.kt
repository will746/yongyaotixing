package com.imm.yongyaotixing.data.model

import androidx.compose.runtime.Immutable
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Date
import java.util.Locale
import java.util.UUID

enum class ReminderAction {
    TAKEN, SKIPPED
}

@Immutable
data class ReminderLog(
    val id: String = UUID.randomUUID().toString(),
    val date: String = "",          // 兼容旧字段：旧版存展示文案，新版以 dateIso/timestamp 为准
    val dateIso: String = "",       // 标准 ISO 日期 (如 "2026-12-09")，供日历和统计稳定解析
    val timeStr: String = "",       // 打卡时间 (如 "08:02")
    val slotCode: String = "morning",
    val slotLabel: String = "早晨服药",
    val totalCount: Int = 0,
    val hasPrnTaken: Boolean = false,
    val summary: String = "",
    val timestamp: Long = System.currentTimeMillis(),
    val medicationId: String = "",
    val medicationName: String = "",
    val scheduledTime: String = "",
    val action: ReminderAction = ReminderAction.TAKEN,
    val actualTime: String = "",
    // 记录当日方案下的结果，历史记录不按今天的方案反推。
    val dayComplete: Boolean? = null,
    val slotComplete: Boolean? = null
) {
    // 旧版只存全天结果，只有全天已完成时才能据此确定本时段已完成。
    val showCompletedSlot: Boolean get() = slotComplete ?: (dayComplete == true)


    /**
     * 解析标准 yyyy-MM-dd 日期，兼容旧版无 dateIso 的历史日志
     */
    fun resolvedDateIso(): String {
        @Suppress("USELESS_ELVIS")
        val iso = (dateIso as String?) ?: ""
        if (ISO_DATE_REGEX.matches(iso)) return iso

        @Suppress("USELESS_ELVIS")
        val legacyDate = (date as String?) ?: ""
        if (ISO_DATE_REGEX.matches(legacyDate)) return legacyDate

        if (timestamp > 0L) {
            return formatIsoDate(timestamp)
        }
        return ""
    }

    /**
     * 动态计算面向用户的日期标签（今天/昨天/前天/M月d日），解决隔天后仍显示“今天”的问题
     */
    fun displayDateLabel(nowMillis: Long = System.currentTimeMillis()): String {
        val iso = resolvedDateIso()
        val parsedDate = parseIsoDate(iso) ?: if (timestamp > 0L) Date(timestamp) else null
        if (parsedDate != null) {
            val todayIso = formatIsoDate(nowMillis)
            val yesterdayCal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.DAY_OF_YEAR, -1)
            }
            val dayBeforeCal = Calendar.getInstance().apply {
                timeInMillis = nowMillis
                add(Calendar.DAY_OF_YEAR, -2)
            }
            val nowCal = Calendar.getInstance().apply { timeInMillis = nowMillis }
            val logCal = Calendar.getInstance().apply { time = parsedDate }
            val mdLabel = SimpleDateFormat("M月d日", Locale.CHINA).format(parsedDate)
            val logIso = formatIsoDate(parsedDate.time)

            return when {
                logIso == todayIso -> "今天 · $mdLabel"
                logIso == formatIsoDate(yesterdayCal.timeInMillis) -> "昨天 · $mdLabel"
                logIso == formatIsoDate(dayBeforeCal.timeInMillis) -> "前天 · $mdLabel"
                logCal.get(Calendar.YEAR) != nowCal.get(Calendar.YEAR) ->
                    SimpleDateFormat("yyyy年M月d日", Locale.CHINA).format(parsedDate)
                else -> mdLabel
            }
        }
        @Suppress("USELESS_ELVIS")
        return (date as String?).orEmpty().ifBlank { "历史记录" }
    }

    companion object {
        private val ISO_DATE_REGEX = Regex("""^\d{4}-\d{2}-\d{2}$""")

        fun formatIsoDate(timeMillis: Long): String =
            SimpleDateFormat("yyyy-MM-dd", Locale.US).format(Date(timeMillis))

        fun parseIsoDate(iso: String): Date? {
            if (!ISO_DATE_REGEX.matches(iso)) return null
            return runCatching {
                SimpleDateFormat("yyyy-MM-dd", Locale.US).apply {
                    isLenient = false
                }.parse(iso)
            }.getOrNull()
        }
    }
}
