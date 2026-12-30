package com.imm.yongyaotixing.data.model

import androidx.compose.runtime.Immutable
import java.time.LocalDate
import java.time.LocalDateTime
import java.util.UUID
import java.text.SimpleDateFormat
import java.util.Calendar
import java.util.Locale

enum class TimeSlot(
    val code: String,
    val label: String,
    val timeDesc: String,
    val defaultHour: Int,
    val defaultMinute: Int,
    val order: Int,
    val icon: String
) {
    MORNING("morning", "早晨", "09:00", 9, 0, 1, "🌅"),
    NOON("noon", "中午", "13:30", 13, 30, 2, "☀️"),
    EVENING("evening", "晚上", "20:30", 20, 30, 3, "🌙"),
    BEDTIME("bedtime", "睡前", "21:30", 21, 30, 4, "💤");

    companion object {
        val ALL_PRESETS = listOf(MORNING, NOON, EVENING, BEDTIME)
        fun fromCode(code: String): TimeSlot = entries.find { it.code == code } ?: MORNING
    }
}

enum class ReminderMode {
    STRONG, // 强提醒：全屏闹钟
    WEAK    // 弱提醒：悬浮球
}

/**
 * 时段级独立提醒方案：支持全局统一默认，也支持按不同时间段分别配置不同方式
 */
enum class SlotReminderType(
    val title: String,
    val shortTitle: String,
    val desc: String
) {
    FULL_SCREEN("全屏提醒", "全屏提醒", "亮屏弹出全屏引导并响铃"),
    ALARM("闹钟提醒", "闹钟提醒", "响铃和弹窗提醒"),
    @Deprecated("静默提醒已移除，旧配置会自动平滑升级为闹钟提醒")
    FLOATING("闹钟提醒", "闹钟提醒", "响铃和弹窗提醒"),
    OFF("不提醒", "不提醒", "该时段不触发任何提醒")
}

enum class HomeLayoutMode {
    GRID,   // 2 列网格
    LIST    // 单列列表
}

/**
 * 全局用药提醒默认配置（用于全时段统一生效，亦作为新建时段的默认提醒方案）
 */
@Immutable
data class ReminderSettings(
    val masterEnabled: Boolean = true,
    val mode: ReminderMode = ReminderMode.STRONG,
    val defaultReminderType: SlotReminderType? = null
) {
    fun resolvedDefaultType(): SlotReminderType {
        @Suppress("USELESS_ELVIS", "DEPRECATION")
        val explicit = defaultReminderType
        return when (explicit) {
            SlotReminderType.FLOATING -> SlotReminderType.ALARM
            null -> if (mode == ReminderMode.WEAK) SlotReminderType.ALARM else SlotReminderType.FULL_SCREEN
            else -> explicit
        }
    }
}

/**
 * 时段板块提醒配置（支持用户增删改名称、精确时间与该时段独立提醒方式）
 */
@Immutable
data class SlotConfig(
    val code: String,
    val hour: Int,
    val minute: Int,
    val reminderEnabled: Boolean = true,
    val earlyReminderEnabled: Boolean = true,
    val label: String = "",
    val reminderType: SlotReminderType? = null,
    val earlyReminderMinutes: Int = DEFAULT_EARLY_REMINDER_MINUTES
) {
    fun effectiveReminderType(defaultType: SlotReminderType = SlotReminderType.FULL_SCREEN): SlotReminderType {
        if (!reminderEnabled) return SlotReminderType.OFF
        @Suppress("USELESS_ELVIS", "DEPRECATION")
        val raw = reminderType ?: defaultType
        return if (raw == SlotReminderType.FLOATING) SlotReminderType.ALARM else raw
    }

    fun resolvedEarlyMinutes(): Int =
        validEarlyMinutes(earlyReminderMinutes)

    /** 相对服药日零点的分钟数，负值表示前一天就开始提醒。 */
    fun reminderStartMinutes(defaultType: SlotReminderType = SlotReminderType.FULL_SCREEN): Int {
        val early = earlyReminderEnabled && effectiveReminderType(defaultType) != SlotReminderType.OFF
        return totalMinutes() - if (early) resolvedEarlyMinutes() else 0
    }

    /** 当前时刻是否已进入该服用日对应时段的可服药/提醒时间节点（含提前提醒窗口）。 */
    fun isTakingWindowOpen(
        doseDate: LocalDate,
        now: LocalDateTime,
        defaultType: SlotReminderType = SlotReminderType.FULL_SCREEN
    ): Boolean {
        val dueAt = doseDate.atTime(hour, minute)
        val early = earlyReminderEnabled && effectiveReminderType(defaultType) != SlotReminderType.OFF
        val startAt = if (early) dueAt.minusMinutes(resolvedEarlyMinutes().toLong()) else dueAt
        return !now.isBefore(startAt)
    }

    /** 提前通知至正点为闭区间。跨午夜时，将另一个正点平移一天再比较。 */
    fun findReminderConflict(
        slots: List<SlotConfig>,
        defaultType: SlotReminderType = SlotReminderType.FULL_SCREEN
    ): SlotConfig? {
        val start = reminderStartMinutes(defaultType)
        val end = totalMinutes()
        return slots.firstOrNull { other ->
            if (other.code == code) return@firstOrNull false
            val otherStart = other.reminderStartMinutes(defaultType)
            val otherEnd = other.totalMinutes()
            (start <= otherEnd && otherStart <= end) ||
                start + MINUTES_PER_DAY <= otherEnd || otherStart + MINUTES_PER_DAY <= end
        }
    }

    fun displayLabel(): String {
        @Suppress("USELESS_ELVIS")
        val safeLabel = (label as String?).orEmpty()
        return if (safeLabel.isNotBlank()) safeLabel else TimeSlot.entries.find { it.code == code }?.label ?: "自定义"
    }

    fun formattedTime(): String =
        "${hour.toString().padStart(2, '0')}:${minute.toString().padStart(2, '0')}"

    fun totalMinutes(): Int = hour * 60 + minute

    companion object {
        const val MINUTES_PER_DAY = 24 * 60
        const val DEFAULT_EARLY_REMINDER_MINUTES = 30
        val EARLY_REMINDER_OPTIONS = listOf(15, 30, 60)
        val EARLY_REMINDER_RANGE = 1..60

        fun validEarlyMinutes(minutes: Int): Int =
            if (minutes in EARLY_REMINDER_RANGE) minutes else DEFAULT_EARLY_REMINDER_MINUTES

        fun defaults(): List<SlotConfig> = TimeSlot.ALL_PRESETS.map {
            SlotConfig(
                code = it.code,
                hour = it.defaultHour,
                minute = it.defaultMinute,
                reminderEnabled = true,
                earlyReminderEnabled = true,
                label = it.label
            )
        }

        fun resolveLabel(code: String, configs: List<SlotConfig>): String {
            return configs.find { it.code == code }?.displayLabel()
                ?: TimeSlot.entries.find { it.code == code }?.label
                ?: "自定义"
        }

        /**
         * 为新增服药时间推荐首个不与现有时段重叠的默认时刻：
         * 优先从常用服药时刻中挑选，若全部冲突再按 30/15/1 分钟步长遍历全天。
         */
        fun suggestInitialTime(
            existingSlots: List<SlotConfig>,
            defaultType: SlotReminderType = SlotReminderType.FULL_SCREEN,
            earlyMinutes: Int = DEFAULT_EARLY_REMINDER_MINUTES
        ): Pair<Int, Int> {
            val resolvedEarly = validEarlyMinutes(earlyMinutes)
            fun isFree(hour: Int, minute: Int): Boolean {
                val probe = SlotConfig(
                    code = "__suggest__",
                    hour = hour,
                    minute = minute,
                    reminderEnabled = true,
                    earlyReminderEnabled = true,
                    earlyReminderMinutes = resolvedEarly
                )
                return probe.findReminderConflict(existingSlots, defaultType) == null
            }
            val preferred = listOf(
                9 to 0, 13 to 30, 20 to 30,
                7 to 0, 11 to 0, 15 to 30, 18 to 0, 22 to 0,
                10 to 0, 16 to 30, 21 to 30,
                6 to 0, 8 to 0, 12 to 0, 14 to 30, 19 to 0, 23 to 0
            )
            preferred.firstOrNull { (h, m) -> isFree(h, m) }?.let { return it }
            for (step in listOf(30, 15, 1)) {
                for (total in 0 until MINUTES_PER_DAY step step) {
                    val h = total / 60
                    val m = total % 60
                    if (isFree(h, m)) return h to m
                }
            }
            return 9 to 0
        }
    }
}

/**
 * 推荐服药频次基准时间段（一天一次/两次/三次）：
 * - 若用户已有时间段落在对应大时段窗口内（重叠），默认优先复用用户的配置，绝不重复创建；
 * - 若不重叠，则自动采用 App 推荐时间段（早晨 09:00 / 中午 13:30 / 晚上 20:30）。
 */
enum class RecommendedSlotPreset(
    val defaultLabel: String,
    val defaultHour: Int,
    val defaultMinute: Int,
    val windowStartMinutes: Int,
    val windowEndMinutes: Int,
    val excludedLabelKeywords: List<String> = emptyList()
) {
    MORNING("早晨", 9, 0, 6 * 60, 10 * 60 + 59, listOf("起床", "空腹")),
    NOON("中午", 13, 30, 11 * 60, 15 * 60 + 59),
    EVENING("晚上", 20, 30, 17 * 60, 21 * 60 + 45, listOf("睡前"));

    val targetMinutes: Int get() = defaultHour * 60 + defaultMinute

    fun findOverlappingSlot(
        existing: List<SlotConfig>,
        alreadyPickedCodes: Set<String> = emptySet()
    ): SlotConfig? {
        val candidates = existing.filter { !alreadyPickedCodes.contains(it.code) }
        candidates.firstOrNull { it.hour == defaultHour && it.minute == defaultMinute }?.let { return it }
        return candidates
            .filter { cfg ->
                val m = cfg.totalMinutes()
                val label = cfg.displayLabel()
                m in windowStartMinutes..windowEndMinutes &&
                    excludedLabelKeywords.none { kw -> label.contains(kw) }
            }
            .minByOrNull { kotlin.math.abs(it.totalMinutes() - targetMinutes) }
    }
}

data class MedicationSchedule(
    val timeHour: Int = 8,
    val timeMinute: Int = 0,
    val label: String = "早饭后"
)

@Immutable
data class Medication(
    val id: String = UUID.randomUUID().toString(),
    val name: String = "",
    val category: String = "基础疾病",       // 药瓶分类
    val purpose: String = "",               // 功效 (如 "降血压", "降血糖")
    // 包装形状。硬塑翻盖盒沿用 large_bottle 键，兼容既有记录和备份。
    val packageType: String = "small_box",
    val pillType: String = packageType,     // 兼容历史 JSON 字段
    val iconEmoji: String = "💊",
    val appearanceDesc: String = "",
    val dosageValue: Float = 1f,
    val dosageUnit: String = "片",
    val isConditional: Boolean = false,     // false=必吃, true=按情况吃
    val timesPerDay: Int = 1,
    val slots: List<String> = listOf("morning"),
    val schedules: List<MedicationSchedule> = listOf(MedicationSchedule()),
    val enabled: Boolean = true,            // true=正常服用, false=本阶段停用
    val pauseReason: String = "",           // 停用说明 (如 "血压稳定后暂缓 / 医生建议停用")
    val sortOrder: Int = 0,                 // 顺序吃药推荐排列序号
    val color: String = "#1677FF",
    val notes: String = "",
    val imagePath: String = "",             // 兼容历史 JSON 字段（已精简不再使用）
    val dosagePerTime: Float = dosageValue, // 兼容历史 JSON 字段
    val unit: String = dosageUnit,          // 兼容历史 JSON 字段
    val manufacturer: String? = null,       // 可选厂家；旧版 JSON 无此字段时为 null
    val pausedOnDateIso: String? = null,    // 仅当天暂停；旧数据 null 表示长期停用
    val weekdays: List<Int>? = null         // ISO 周一=1 … 周日=7；null 表示每天
) {
    fun isEnabledOn(dateIso: String): Boolean = enabled ||
        (pausedOnDateIso != null && pausedOnDateIso != dateIso)

    fun isScheduledOn(dateIso: String): Boolean {
        val selectedDays = weekdays?.filter { it in 1..7 }.orEmpty()
        if (selectedDays.isEmpty()) return true
        val date = runCatching {
            SimpleDateFormat("yyyy-MM-dd", Locale.US).apply { isLenient = false }.parse(dateIso)
        }.getOrNull() ?: return false
        val weekday = Calendar.getInstance().apply { time = date }.get(Calendar.DAY_OF_WEEK)
        val isoWeekday = (weekday + 5) % 7 + 1
        return isoWeekday in selectedDays
    }

    fun isDueOn(dateIso: String): Boolean = isEnabledOn(dateIso) && isScheduledOn(dateIso)

    fun pauseForDay(dateIso: String): Medication = copy(
        enabled = false,
        pauseReason = "今天暂停使用，明天自动恢复服用",
        pausedOnDateIso = dateIso
    )

    fun formattedDosage(): String {
        val v = if (dosageValue % 1 == 0f) dosageValue.toInt().toString() else dosageValue.toString()
        return "$v$dosageUnit"
    }

    /** 解析多选所属分类（兼容单选旧数据与「、」分隔的多选分类） */
    fun categoryList(): List<String> = category
        .split('、', ',', '，')
        .map { it.trim() }
        .filter { it.isNotEmpty() }
        .distinct()
}

/**
 * 纯本地离线备份数据结构（导出/导入 JSON，不依赖网络）
 */
data class AppBackupData(
    val version: Int = 1,
    val exportedAt: Long = System.currentTimeMillis(),
    val medications: List<Medication> = emptyList(),
    val slotConfigs: List<SlotConfig> = emptyList(),
    val reminderSettings: ReminderSettings = ReminderSettings(),
    val homeLayoutMode: HomeLayoutMode = HomeLayoutMode.GRID,
    val reviews: List<Review> = emptyList(),
    val reminderLogs: List<ReminderLog> = emptyList()
)

data class BackupImportSummary(
    val medicationCount: Int,
    val slotCount: Int,
    val reviewCount: Int,
    val logCount: Int
)
