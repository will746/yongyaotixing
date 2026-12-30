package com.imm.yongyaotixing.data.model

/** 跨午夜的提前打卡归属计划日，同一时段连续两天的记录互不覆盖。 */
internal data class DoseKey(val dateIso: String, val slotCode: String)

enum class DoseAnswer { TAKEN, NOT_NEEDED, PENDING }

/** 点击完成时的时段与实际服用记录，不随首页切换时段而变化；二次补服时区分之前已吃过与本次刚吃的药。 */
internal data class CompletedDose(
    val slot: SlotConfig,
    val medications: List<Medication>,
    val previouslyTakenIds: Set<String> = emptySet()
) {
    val newlyTakenMedications: List<Medication>
        get() = medications.filter { it.id !in previouslyTakenIds }

    val previouslyTakenMedications: List<Medication>
        get() = medications.filter { it.id in previouslyTakenIds }

    val hasSecondPassSplit: Boolean
        get() = previouslyTakenMedications.isNotEmpty()
}

/** 同一天同一时段内的决定。只有明确服用的药品才打勾、进入已服清单。 */
data class TakingProgress(
    val taken: Set<String> = emptySet(),
    val skipped: Set<String> = emptySet()
) {
    fun answer(med: Medication, answer: DoseAnswer): TakingProgress = when (answer) {
        DoseAnswer.TAKEN -> TakingProgress(taken + med.id, skipped - med.id)
        DoseAnswer.NOT_NEEDED -> if (med.id !in taken) {
            copy(skipped = skipped + med.id)
        } else this
        DoseAnswer.PENDING -> TakingProgress(taken - med.id, skipped - med.id)
    }

    fun isPending(med: Medication): Boolean =
        med.id !in taken && med.id !in skipped

    /** 服药引导只在本时段必吃药全部打卡后开放按需药清单。 */
    internal fun canReviewOptional(queue: List<Medication>): Boolean =
        queue.any { it.isConditional } && queue.none { !it.isConditional && isPending(it) }

    /** 只确认本次展示过、且保存时仍属于该时段的待确认按需药。 */
    fun confirmNotNeeded(queue: List<Medication>, reviewedIds: Set<String>): TakingProgress {
        val ids = queue.filter { it.isConditional && it.id in reviewedIds && isPending(it) }
            .map { it.id }
        return if (ids.isEmpty()) this else copy(skipped = skipped + ids)
    }

    /** 所有必吃药已服用、所有按需药都已明确处理，才可打开清单结束页。 */
    fun finishReview(queue: List<Medication>, uncheckedIds: Set<String>): TakingProgress? {
        if (queue.isEmpty()) return null
        val result = confirmNotNeeded(queue, uncheckedIds)
        return result.takeIf { it.nextIndex(queue) == null }
    }

    /** 手动翻页后沿当前位置向后走，走到末尾再回到前面未处理的药。 */
    fun nextPendingAfter(cards: List<Medication>, currentId: String): Int? {
        val current = cards.indexOfFirst { it.id == currentId }
        return (current + 1 until cards.size).firstOrNull { isPending(cards[it]) }
            ?: (0 until current).firstOrNull { isPending(cards[it]) }
    }

    fun nextIndex(queue: List<Medication>): Int? {
        val required = queue.indexOfFirst { !it.isConditional && isPending(it) }
        if (required >= 0) return required
        return queue.indexOfFirst { it.isConditional && isPending(it) }
            .takeIf { it >= 0 }
    }

    fun isComplete(queue: List<Medication>): Boolean =
        nextIndex(queue) == null && queue.any { it.id in taken }

    internal fun takenFrom(queue: List<Medication>): List<Medication> =
        queue.filter { it.id in taken }

    companion object {
        fun queueForSlot(
            meds: List<Medication>,
            slotCode: String,
            firstCode: String?,
            dateIso: String
        ): List<Medication> = ordered(meds.filter {
            (slotCode in it.slots || (it.slots.isEmpty() && slotCode == firstCode)) && it.isDueOn(dateIso)
        })

        fun ordered(meds: List<Medication>): List<Medication> =
            meds.sortedWith(compareBy<Medication> { it.isConditional }.thenBy { it.sortOrder })
    }
}
