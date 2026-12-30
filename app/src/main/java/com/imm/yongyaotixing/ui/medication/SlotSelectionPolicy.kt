package com.imm.yongyaotixing.ui.medication

import com.imm.yongyaotixing.data.model.Medication
import com.imm.yongyaotixing.data.model.SlotConfig
import com.imm.yongyaotixing.data.model.SlotReminderType
import java.time.LocalDateTime

object SlotSelectionPolicy {
    // 上一顿已服完时，节点前后目标可能相同。到点仍要从手动浏览的 Tab 切回来。
    data class Target(
        val slot: SlotConfig,
        val reminderReached: Boolean,
        val tomorrowMeds: List<Medication> = emptyList()
    )

    private fun Medication.dueAt(slot: SlotConfig, date: String, firstCode: String?) =
        (slot.code in slots || (slots.isEmpty() && slot.code == firstCode)) && isDueOn(date)

    /** 完成栏只指向当前页之后仍待服用的时段，已完成的记录仍可通过顶部标签查看。 */
    fun nextStage(
        configs: List<SlotConfig>,
        medications: List<Medication>,
        selected: SlotConfig,
        todayIso: String,
        tomorrowPreview: SlotConfig?,
        completedCodes: Set<String>
    ): SlotConfig? {
        val firstCode = configs.firstOrNull()?.code
        return configs.asSequence()
            .filter { it.totalMinutes() > selected.totalMinutes() && it.code !in completedCodes }
            .filter { slot -> medications.any { it.dueAt(slot, todayIso, firstCode) } }
            .minByOrNull { it.totalMinutes() }
            ?: tomorrowPreview?.takeUnless { it.code == selected.code }
    }

    fun forSchedule(
        configs: List<SlotConfig>,
        medications: List<Medication>,
        completedCodes: Set<String>,
        now: LocalDateTime,
        defaultType: SlotReminderType
    ): Target? {
        val firstCode = configs.firstOrNull()?.code
        val nowMinutes = now.hour * 60 + now.minute
        val today = now.toLocalDate().toString()
        val tomorrow = now.toLocalDate().plusDays(1).toString()

        // 跨日提前提醒定位到明天的计划，打卡进度与今天同一时段分开。
        for (slot in configs) {
            if (slot.reminderStartMinutes(defaultType) + SlotConfig.MINUTES_PER_DAY > nowMinutes) continue
            val due = medications.filter { it.dueAt(slot, tomorrow, firstCode) }
            if (due.isNotEmpty()) return Target(slot, reminderReached = true, tomorrowMeds = due)
        }
        val active = configs.filter { slot -> medications.any { it.dueAt(slot, today, firstCode) } }
        val slot = pickForCurrentTime(active, completedCodes, nowMinutes, defaultType) ?: return null
        return Target(slot, reminderReached = slot.reminderStartMinutes(defaultType) <= nowMinutes)
    }

    /** 优先向后找待服时段。全天完成后按计划时间定位到最后一顿，与打卡顺序无关。 */
    fun pickForCurrentTime(
        slots: List<SlotConfig>,
        completedCodes: Set<String>,
        nowMinutes: Int,
        defaultType: SlotReminderType = SlotReminderType.FULL_SCREEN
    ): SlotConfig? {
        val sorted = slots.sortedBy { it.totalMinutes() }
        val current = sorted.indexOfLast { it.reminderStartMinutes(defaultType) <= nowMinutes }
        return sorted.asSequence()
            .drop(current.coerceAtLeast(0))
            .firstOrNull { it.code !in completedCodes }
            ?: sorted.firstOrNull { it.code !in completedCodes }
            ?: sorted.lastOrNull()
    }
}
