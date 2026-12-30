package com.imm.yongyaotixing.widget

import com.imm.yongyaotixing.data.model.DailyChecklist

internal data class WidgetSlot(val time: String, val done: Boolean, val partial: Boolean = false)

internal data class WidgetSchedule(val slots: List<WidgetSlot>, val extraCount: Int) {
    companion object {
        fun from(checklist: DailyChecklist): WidgetSchedule {
            val today = checklist.sections.mapNotNull { section ->
                val progress = section.progress
                // 若本次全部药品都已明确标记无需服用，既不催服，也不冒充已服用。
                if (section.queue.all { it.id in progress.skipped }) {
                    return@mapNotNull null
                }
                WidgetSlot(
                    section.slot.formattedTime(), section.allTaken,
                    partial = !section.allTaken && section.takenCount > 0
                )
            }
            if (today.size <= 4) return WidgetSchedule(today, 0)

            // 第四格留给其余时段的数量。优先展示待服时段，仍按计划时间排列。
            val visible = today.indices.sortedBy { today[it].done }.take(3).sorted()
            return WidgetSchedule(visible.map { today[it] }, today.size - visible.size)
        }
    }
}
