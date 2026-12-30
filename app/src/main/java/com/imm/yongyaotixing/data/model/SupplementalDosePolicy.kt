package com.imm.yongyaotixing.data.model

import java.time.LocalDateTime

/**
 * 当前时间阶段已完成过一轮服药后，因动态下发或新增药单导致本阶段再次出现待服药物时的提醒数据。
 */
data class SupplementalDosePrompt(
    val dateIso: String,
    val slot: SlotConfig,
    val pendingMedications: List<Medication>
)

object SupplementalDosePolicy {
    /**
     * 触发条件：
     * 1. 当前处于某个已开启的服药时间阶段，且尚未到达下一个时间阶段；
     * 2. 该时间阶段今天已经完成过一次服药（completedSnapshotBySlot 非空）；
     * 3. 当前发现该时间阶段仍有待服用的药物（pendingMedications 非空）；
     * 4. 当前时间阶段今天尚未弹出过补服提醒（每个阶段最多提醒一次）。
     */
    internal fun evaluate(
        slotConfigs: List<SlotConfig>,
        medications: List<Medication>,
        progressByDose: Map<DoseKey, TakingProgress>,
        completedSnapshotBySlot: Map<String, Set<String>>,
        remindedSlots: Set<String>,
        now: LocalDateTime,
        defaultReminderType: SlotReminderType
    ): SupplementalDosePrompt? {
        if (slotConfigs.isEmpty() || medications.isEmpty()) return null
        val todayDate = now.toLocalDate()
        val todayIso = todayDate.toString()
        val sortedSlots = slotConfigs.sortedBy { it.totalMinutes() }
        val firstSlotCode = sortedSlots.firstOrNull()?.code

        // 定位当前所处且尚未进入下一阶段的时段
        val currentStage = sortedSlots.lastOrNull { slot ->
            slot.isTakingWindowOpen(todayDate, now, defaultReminderType) ||
                completedSnapshotBySlot[slot.code].orEmpty().isNotEmpty()
        } ?: return null

        if (currentStage.code in remindedSlots) return null
        if (completedSnapshotBySlot[currentStage.code].orEmpty().isEmpty()) return null

        val queue = TakingProgress.queueForSlot(
            meds = medications,
            slotCode = currentStage.code,
            firstCode = firstSlotCode,
            dateIso = todayIso
        )
        if (queue.isEmpty()) return null

        val progress = progressByDose[DoseKey(todayIso, currentStage.code)] ?: TakingProgress()
        val pendingMeds = queue.filter { progress.isPending(it) }
        if (pendingMeds.isEmpty()) return null

        return SupplementalDosePrompt(
            dateIso = todayIso,
            slot = currentStage,
            pendingMedications = pendingMeds
        )
    }
}
