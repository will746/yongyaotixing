package com.imm.yongyaotixing.data.model

internal data class ChecklistSection(
    val slot: SlotConfig,
    val queue: List<Medication>,
    val progress: TakingProgress,
    val stopped: List<Medication>
) {
    val regular = queue.filterNot { it.isConditional }
    val optional = queue.filter { it.isConditional }
    val takenCount = queue.count { it.id in progress.taken } + stopped.count { it.id in progress.taken }
    val allTaken = takenCount > 0 && queue.all {
        it.id in progress.taken || it.id in progress.skipped
    }
}

/** 每次计划单独列出，全天的“种”按药品 ID 去重。 */
internal class DailyChecklist(
    val dateIso: String,
    slots: List<SlotConfig>,
    medications: List<Medication>,
    progressByDose: Map<DoseKey, TakingProgress>
) {
    val sections: List<ChecklistSection>
    val takenCount: Int
    val dayComplete: Boolean
        get() = takenCount > 0 && sections.all { it.queue.isEmpty() || it.allTaken }

    fun withCompletion(log: ReminderLog): ReminderLog {
        if (log.dateIso != dateIso) return log
        val done = sections.firstOrNull { it.slot.code == log.slotCode }?.allTaken ?: log.slotComplete
        if (log.dayComplete == dayComplete && log.slotComplete == done) return log
        return log.copy(dayComplete = dayComplete, slotComplete = done)
    }

    init {
        val ordered = slots.sortedBy { it.totalMinutes() }
        val firstCode = ordered.firstOrNull()?.code
        val takenIds = mutableSetOf<String>()
        val inactive = medications.filterNot { it.isEnabledOn(dateIso) }.sortedBy { it.sortOrder }
        sections = ordered.mapNotNull { slot ->
            val queue = TakingProgress.queueForSlot(medications, slot.code, firstCode, dateIso)
            val stopped = inactive.filter {
                slot.code in it.slots || (it.slots.isEmpty() && slot.code == firstCode)
            }
            if (queue.isEmpty() && stopped.isEmpty()) return@mapNotNull null
            val progress = progressByDose[DoseKey(dateIso, slot.code)] ?: TakingProgress()
            progress.takenFrom(queue).mapTo(takenIds) { it.id }
            stopped.filter { it.id in progress.taken }.mapTo(takenIds) { it.id }
            ChecklistSection(slot, queue, progress, stopped)
        }
        takenCount = takenIds.size
    }
}
